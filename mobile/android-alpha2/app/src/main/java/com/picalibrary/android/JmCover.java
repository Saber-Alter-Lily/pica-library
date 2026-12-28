package com.picalibrary.android;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;
import io.github.jukomu.jmcomic.core.constant.JmConstants;
import java.io.*;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;

/** Public album jackets only. No account headers, cookies, redirects or disk cache. */
final class JmCover {
    private static final int LIMIT=3*1024*1024;
    // Split the existing 8 MiB budget. Keep more than a few decoded jackets'
    // worth of scrollback without writing JM bytes to the shared disk cache.
    private static final int SCROLLBACK_BYTES=2*1024*1024;
    private static final LruCache<String,Bitmap> CACHE=new LruCache<String,Bitmap>(8*1024*1024-SCROLLBACK_BYTES){
        @Override protected int sizeOf(String key,Bitmap image){return image.getByteCount();}
    };
    private static final LruCache<String,byte[]> SCROLLBACK=new LruCache<String,byte[]>(SCROLLBACK_BYTES){
        @Override protected int sizeOf(String key,byte[] bytes){return Math.max(8192,bytes.length);}
    };
    private static long generation;
    private static final Map<String,CompletableFuture<Bitmap>> pending=new HashMap<>();
    // A full queue is not a failed transfer. Give it longer than the 9s HTTP
    // deadline without starting additional downloads or polling indefinitely.
    private static final CompletableFuture<Bitmap> BUSY=CompletableFuture.completedFuture(null);
    private static final int MAX_QUEUE_WAITS=10;
    private static final ExecutorService workers=Executors.newFixedThreadPool(2);
    private static final ExecutorService decoder=Executors.newSingleThreadExecutor();
    private static final class Network {
        static final OkHttpClient client=new OkHttpClient.Builder().followRedirects(false)
            .followSslRedirects(false).retryOnConnectionFailure(false).callTimeout(9,TimeUnit.SECONDS).build();
    }
    static boolean accepts(String id,String url){
        if(!JmNative.isComic(id)||url==null||url.length()>384)return false;
        try{
            URI u=URI.create(url);
            String host=u.getHost();
            if(host==null||!"https".equals(u.getScheme())||!host.equals(u.getRawAuthority())
                    ||!JmConstants.DEFAULT_IMAGE_DOMAINS.contains(host)
                    ||u.getRawFragment()!=null||u.getRawQuery()!=null)return false;
            String base="/media/albums/"+id.substring(3);
            String path=u.getRawPath();
            return (base+".jpg").equals(path)||(base+"_3x4.jpg").equals(path)||(base+"_square.jpg").equals(path);
        }catch(IllegalArgumentException e){return false;}
    }
    static void trim(){
        synchronized(JmNative.class){
            generation++;
            CACHE.evictAll();
            SCROLLBACK.evictAll();
        }
    }
    // Called with the JM session lock held.
    static void clear(){
        trim();
        if(!pending.isEmpty())Network.client.dispatcher().cancelAll();
        pending.clear();
    }
    static void bind(Activity a,ImageView view,TitleCoverDrawable cover,String id){
        bind(a,view,cover,id,null);
    }
    static void bind(Activity a,ImageView view,TitleCoverDrawable cover,String id,Fetch fetch){
        long epoch=JmNative.epoch();
        String url=JmNative.cover(id,epoch);
        if(!accepts(id,url))return;
        Bitmap hit=CACHE.get(epoch+":"+url);
        if(hit!=null){view.setImageBitmap(hit);return;}
        WeakReference<ImageView> ref=new WeakReference<>(view);
        WeakReference<Activity> host=new WeakReference<>(a);
        cover.onVisibleDraw(view,()->attempt(host,ref,cover,id,epoch,url,fetch,0,0));
    }
    private static void attempt(WeakReference<Activity> host,WeakReference<ImageView> ref,
            TitleCoverDrawable cover,String id,long epoch,String url,Fetch fetch,int retry,int waits){
        Activity a=host.get();
        ImageView target=ref.get();
        if(a==null||a.isDestroyed()||a.isFinishing()||target==null||target.getDrawable()!=cover
                ||!url.equals(JmNative.cover(id,epoch)))return;
        if(!TitleCoverDrawable.visible(target)){
            cover.onVisibleDraw(target,()->attempt(host,ref,cover,id,epoch,url,fetch,retry,waits));
            return;
        }
        CompletableFuture<Bitmap> pendingImage=fetch==null?requestBytes(id,epoch,JmCover::download):request(id,epoch,fetch);
        if(pendingImage==BUSY){
            if(waits<MAX_QUEUE_WAITS)target.postDelayed(
                    ()->attempt(host,ref,cover,id,epoch,url,fetch,retry,waits+1),Math.min(2000L,400L<<waits));
            else cover.onVisibleReturn(target,()->attempt(host,ref,cover,id,epoch,url,fetch,2,MAX_QUEUE_WAITS));
            return;
        }
        pendingImage.thenAccept(image->{
            ImageView current=ref.get();
            if(current==null)return;
            current.post(()->{
                Activity owner=host.get();
                if(owner==null||owner.isDestroyed()||owner.isFinishing()||current.getDrawable()!=cover
                        ||!url.equals(JmNative.cover(id,epoch)))return;
                if(image!=null)CoverRepository.applyIfCurrent(current,cover,image);
                else if(retry<2){
                    final Runnable again=()->attempt(host,ref,cover,id,epoch,url,fetch,retry+1,waits);
                    current.postDelayed(again,retry==0?400L:1600L);
                }else cover.onVisibleReturn(current,()->attempt(host,ref,cover,id,epoch,url,fetch,retry,MAX_QUEUE_WAITS));
            });
        });
    }
    interface Fetch { Bitmap read(String url)throws IOException; }
    interface ByteFetch { byte[] read(String url)throws IOException; }
    static CompletableFuture<Bitmap> request(String id,long epoch,Fetch fetch){
        return request(id,epoch,fetch,null);
    }
    static CompletableFuture<Bitmap> requestBytes(String id,long epoch,ByteFetch source){
        return request(id,epoch,null,source);
    }
    private static CompletableFuture<Bitmap> request(String id,long epoch,Fetch fetch,ByteFetch source){
        synchronized(JmNative.class){
            String url=JmNative.cover(id,epoch);
            if(!accepts(id,url))return CompletableFuture.completedFuture(null);
            String key=epoch+":"+url;
            Bitmap hit=CACHE.get(key);
            if(hit!=null)return CompletableFuture.completedFuture(hit);
            if(pending.containsKey(key))return pending.get(key);
            boolean local=SCROLLBACK.get(key)!=null;
            // Keep a narrow lane for local hits even while the network queue is full.
            if(pending.size()>=(local?56:48))return BUSY;
            CompletableFuture<Bitmap> task=new CompletableFuture<>();
            pending.put(key,task);
            long started=generation;
            (local?decoder:workers).execute(()->{
                Bitmap result=null;
                byte[] bytes=null;
                try{
                    if(url.equals(JmNative.cover(id,epoch))){
                        // Never capture large buffers in queued jobs. A local hit evicted
                        // while waiting follows the ordinary visible-card retry path.
                        if(local)bytes=SCROLLBACK.get(key);
                        else if(source!=null)bytes=source.read(url);
                        else result=fetch.read(url);
                        if(bytes!=null&&bytes.length>0&&bytes.length<=LIMIT)result=decodeBytes(bytes);
                        if(!local&&result!=null&&bytes!=null)bytes=scrollBytes(result,bytes);
                    }
                }catch(Exception ignored){
                    // The title jacket remains visible.
                }finally{
                    synchronized(JmNative.class){
                        pending.remove(key,task);
                        if(!url.equals(JmNative.cover(id,epoch)))result=null;
                        if(result!=null&&started==generation){
                            CACHE.put(key,result);
                            if(!local&&bytes!=null&&bytes.length<=SCROLLBACK_BYTES)SCROLLBACK.put(key,bytes);
                        }
                    }
                    task.complete(result);
                }
            });
            return task;
        }
    }
    private static byte[] download(String url)throws IOException{
        Request req=new Request.Builder().url(url).header("Accept","image/jpeg,image/webp,image/png").build();
        try(Response response=Network.client.newCall(req).execute()){
            ResponseBody body=response.body();
            if(response.code()!=200||body==null||body.contentLength()>LIMIT)return null;
            MediaType type=body.contentType();
            if(type==null||!"image".equals(type.type()))return null;
            return readBounded(body.byteStream());
        }
    }
    static Bitmap decode(InputStream stream)throws IOException{
        byte[] bytes=readBounded(stream);
        return bytes==null?null:decodeBytes(bytes);
    }
    private static byte[] readBounded(InputStream stream)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];
        int n;
        while((n=stream.read(buffer))!=-1){
            if(n+out.size()>LIMIT)return null;
            out.write(buffer,0,n);
        }
        return out.toByteArray();
    }
    // Oversized originals must not push a whole page out of the 2 MiB session cache.
    // Encode only in a worker, never under the session lock or on the UI thread.
    static byte[] scrollBytes(Bitmap image,byte[] original){
        final int perCover=96*1024;
        if(original.length<=perCover)return original;
        int w=image.getWidth(),h=image.getHeight();
        float ratio=Math.min(1f,480f/Math.max(w,h));
        Bitmap small=Bitmap.createScaledBitmap(image,Math.max(1,Math.round(w*ratio)),Math.max(1,Math.round(h*ratio)),true);
        try{
            ByteArrayOutputStream out=new ByteArrayOutputStream(32768);
            if(!small.compress(Bitmap.CompressFormat.JPEG,82,out))return null;
            if(out.size()>perCover){
                out.reset();
                if(!small.compress(Bitmap.CompressFormat.JPEG,60,out))return null;
            }
            return out.size()>0&&out.size()<=perCover?out.toByteArray():null;
        }finally{if(small!=image)small.recycle();}
    }
    private static Bitmap decodeBytes(byte[] bytes){
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
        int w=opts.outWidth,h=opts.outHeight;
        if(w<=0||h<=0||w>8192||h>8192||(long)w*h>16000000)return null;
        opts.inJustDecodeBounds=false;
        opts.inSampleSize=1;
        while(Math.max(w,h)/opts.inSampleSize>768)opts.inSampleSize*=2;
        return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
    }
}
