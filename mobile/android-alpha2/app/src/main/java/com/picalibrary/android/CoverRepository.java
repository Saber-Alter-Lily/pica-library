package com.picalibrary.android;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.ColorDrawable;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One cover cache for Desktop/WebDAV/Pica/E-H. A version key includes the comic identity,
 * current provider locators and stable catalog timestamp, so metadata/cover changes do
 * not reuse an older bitmap forever while unchanged sources still share one copy.
 */
final class CoverRepository {
    private static final String ROOT="cover-cache-v2";
    private static final int MEMORY_BYTES=72*1024*1024;
    private static final ExecutorService POOL=Executors.newFixedThreadPool(5);
    // A hot disk hit must not queue behind five slow remote covers.
    private static final ExecutorService LOCAL=Executors.newFixedThreadPool(2);
    private static final ConcurrentHashMap<String,CompletableFuture<Bitmap>> IN_FLIGHT=new ConcurrentHashMap<>();
    private static final LruCache<String,Bitmap> MEMORY=new LruCache<String,Bitmap>(MEMORY_BYTES){
        @Override protected int sizeOf(String key,Bitmap value){return value.getByteCount();}
    };
    private CoverRepository(){}

    private static File dir(Context context){return MobileStoragePaths.cacheDir(context,ROOT);}
    private static String value(String s){return s==null?"":s;}
    private static String key(UnifiedCatalogStore.Entry entry){return ReaderPolicy.hash(value(entry.id)+"\n"+value(entry.desktopCoverPath)+"\n"+value(entry.remoteCoverPath)+"\n"+value(entry.picaCoverUrl)+"\n"+value(entry.ehCoverUrl)+"\n"+value(entry.updatedAt));}
    private static final int PREVIEW_EDGE=768;
    private static final LruCache<String,String> REFRESHED=new LruCache<>(512);
    private static final Set<Bitmap> SCALED=Collections.newSetFromMap(new WeakHashMap<Bitmap,Boolean>());
    // Refresh aliases belong to the lookup path, never to the catalog identity.
    private static String lookupKey(UnifiedCatalogStore.Entry entry){
        String current=key(entry);
        String replacement=REFRESHED.get(current);
        return replacement==null?current:replacement;
    }
    static String publishRefresh(UnifiedCatalogStore.Entry entry,UnifiedCatalogStore.Entry refreshed){
        String original=key(entry);
        if(refreshed==null||!entry.id.equals(refreshed.id)||JmNative.isComic(entry.id))return original;
        String fresh=key(refreshed);
        if(!original.equals(fresh))REFRESHED.put(original,fresh);
        return fresh;
    }
    private static Bitmap preview(Bitmap bitmap){
        int w=bitmap.getWidth(),h=bitmap.getHeight(),longest=Math.max(w,h);
        if(longest<=PREVIEW_EDGE)return bitmap;
        float scale=(float)PREVIEW_EDGE/longest;
        Bitmap small=Bitmap.createScaledBitmap(bitmap,Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)),true);
        synchronized(MEMORY){SCALED.add(small);}
        return small;
    }
    private static File disk(Context context,String cacheKey){return new File(dir(context),cacheKey);}
    private static Bitmap memory(String cacheKey){synchronized(MEMORY){return MEMORY.get(cacheKey);}}
    private static void remember(String cacheKey,Bitmap bitmap){
        if(cacheKey==null||cacheKey.isEmpty()||bitmap==null)return;
        Bitmap small=preview(bitmap);
        synchronized(MEMORY){MEMORY.put(cacheKey,small);}
    }
    static Bitmap diskHit(Context context,String cacheKey,boolean forDisplay){
        File file=disk(context,cacheKey);
        if(!file.isFile())return null;
        BitmapFactory.Options opts=new BitmapFactory.Options();
        if(forDisplay){
            opts.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(file.getPath(),opts);
            opts.inJustDecodeBounds=false;
            opts.inSampleSize=1;
            while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>=2*PREVIEW_EDGE)opts.inSampleSize*=2;
        }
        Bitmap bitmap=BitmapFactory.decodeFile(file.getPath(),opts);
        if(bitmap==null){file.delete();return null;}
        file.setLastModified(System.currentTimeMillis());
        if(opts.inSampleSize>1)synchronized(MEMORY){SCALED.add(bitmap);}
        Bitmap small=preview(bitmap);
        remember(cacheKey,small);
        return forDisplay?small:bitmap;
    }

    static Bitmap cacheNow(Context context,UnifiedCatalogStore.Entry entry){
        return resolve(context,entry,false);
    }
    private static Bitmap resolve(Context context,UnifiedCatalogStore.Entry entry,boolean forDisplay){
        // JM is session-only. Generic prefetch and disk cache must not use it.
        if(entry!=null&&JmNative.isComic(entry.id))return null;
        if(entry==null||entry.id==null||entry.id.isEmpty())return null;
        String cacheKey=lookupKey(entry);
        Bitmap hit=memory(cacheKey);
        // CoverIdentityHash must not see an array reduced for a recycled card.
        if(hit!=null)synchronized(MEMORY){if(forDisplay||!SCALED.contains(hit))return hit;}
        hit=diskHit(context,cacheKey,forDisplay);
        if(hit!=null)return hit;
        Bitmap bitmap=null;
        if(entry.desktopCoverPath!=null&&!entry.desktopCoverPath.isEmpty()&&BridgeStore.paired(context)){
            try{bitmap=BridgeClient.bitmap(context,entry.desktopCoverPath);}catch(Exception ignored){}
        }
        if(bitmap==null&&entry.remoteCoverPath!=null&&!entry.remoteCoverPath.isEmpty()&&RemoteConfigStore.load(context).configured()){
            HttpURLConnection c=null;try{c=new RemoteLibraryClient(context).open(entry.remoteCoverPath,"image/*");bitmap=decode(c,32L*1024*1024);}catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
        }
        if(bitmap==null&&entry.ehCoverUrl!=null&&!entry.ehCoverUrl.isEmpty()){
            HttpURLConnection c=null;try{c=new EhClient(context).thumbnail(entry.ehCoverUrl);bitmap=decode(c,32L*1024*1024);}catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
        }
        if(bitmap==null&&entry.picaCoverUrl!=null&&!entry.picaCoverUrl.isEmpty()){
            HttpURLConnection c=null;try{c=new PicaClient(context).media(entry.picaCoverUrl);bitmap=decode(c,32L*1024*1024);}catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
        }
        if(bitmap==null&&EhClient.isEhId(entry.id)){
            try{EhClient client=new EhClient(context);EhClient.Comic comic=client.comic(entry.id);UnifiedCatalogStore.Entry refreshed=UnifiedEhCatalogSync.merge(context,comic);if(!comic.coverUrl.isEmpty()){HttpURLConnection c=null;try{c=client.thumbnail(comic.coverUrl);bitmap=decode(c,32L*1024*1024);}finally{if(c!=null)c.disconnect();}}if(bitmap!=null)cacheKey=publishRefresh(entry,refreshed);}catch(Exception ignored){}
        }
        if(bitmap==null&&!EhClient.isEhId(entry.id)&&PicaClient.available(context)){
            try{PicaClient client=new PicaClient(context);PicaClient.Comic comic=client.comic(entry.id);if(comic!=null&&!comic.id.isEmpty()){UnifiedCatalogStore.Entry refreshed=UnifiedPicaCatalogSync.merge(context,comic);if(!comic.coverUrl.isEmpty()){HttpURLConnection c=null;try{c=client.media(comic.coverUrl);bitmap=decode(c,32L*1024*1024);}finally{if(c!=null)c.disconnect();}}if(bitmap!=null)cacheKey=publishRefresh(entry,refreshed);}}catch(Exception ignored){}
        }
        if(bitmap==null)return null;
        Bitmap small=preview(bitmap);
        remember(cacheKey,small);
        save(context,cacheKey,bitmap);
        return forDisplay?small:bitmap;
    }

    static boolean prefetchDesktop(Context context,String comicId,String path){
        if(comicId==null||comicId.isEmpty()||path==null||path.isEmpty())return false;UnifiedCatalogStore.Entry entry=UnifiedCatalogStore.load(context).byId.get(comicId);if(entry==null)entry=new UnifiedCatalogStore.Entry(comicId,"","");entry.desktopCoverPath=path;String cacheKey=lookupKey(entry);if(memory(cacheKey)!=null||disk(context,cacheKey).isFile())return true;
        try{Bitmap bitmap=BridgeClient.bitmap(context,path);if(bitmap==null)return false;remember(cacheKey,bitmap);save(context,cacheKey,bitmap);return true;}catch(Exception e){return false;}
    }

    private static CompletableFuture<Bitmap> loadFuture(Context context,UnifiedCatalogStore.Entry entry){
        String cacheKey=lookupKey(entry);Context app=context.getApplicationContext();
        // Publish the promise before starting I/O. A fast disk hit can finish inline
        // during callback registration; never remove a key inside its own map computation.
        CompletableFuture<Bitmap> mine=new CompletableFuture<>();
        CompletableFuture<Bitmap> pending=IN_FLIGHT.putIfAbsent(cacheKey,mine);
        if(pending!=null)return pending;
        try{
            LOCAL.execute(()->{
                try{
                    Bitmap cached=memory(cacheKey);
                    if(cached==null)cached=diskHit(app,cacheKey,true);
                    if(cached!=null){
                        mine.complete(cached);
                        IN_FLIGHT.remove(cacheKey,mine);
                        return;
                    }
                    POOL.execute(()->{
                        try{mine.complete(resolve(app,entry,true));}
                        catch(Throwable failure){mine.completeExceptionally(failure);}
                        finally{IN_FLIGHT.remove(cacheKey,mine);}
                    });
                }catch(Throwable failure){
                    IN_FLIGHT.remove(cacheKey,mine);
                    mine.completeExceptionally(failure);
                }
            });
        }catch(RuntimeException failure){IN_FLIGHT.remove(cacheKey,mine);mine.completeExceptionally(failure);}
        return mine;
    }

    static void load(Activity activity,ImageView target,UnifiedCatalogStore.Entry entry,int placeholderColor){
        if(entry==null||entry.id==null||entry.id.isEmpty()){target.setImageDrawable(new ColorDrawable(placeholderColor));return;}
        String cacheKey=lookupKey(entry);
        Bitmap hit=memory(cacheKey);if(hit!=null){target.setImageBitmap(hit);return;}
        TitleCoverDrawable cover=new TitleCoverDrawable(entry.title,entry.id);
        target.setImageDrawable(cover);
        if(JmNative.isComic(entry.id)){
            JmCover.bind(activity,target,cover,entry.id);
            return;
        }
        bindCard(activity,target,cover,entry,CoverRepository::loadFuture);
    }

    interface CardLoader { CompletableFuture<Bitmap> load(Context context,UnifiedCatalogStore.Entry entry); }
    static void bindCard(Activity activity,ImageView view,TitleCoverDrawable cover,
                         UnifiedCatalogStore.Entry entry,CardLoader loader){
        WeakReference<Activity> host=new WeakReference<>(activity);
        WeakReference<ImageView> ref=new WeakReference<>(view);
        cover.onVisibleDraw(view,()->attemptCard(host,ref,cover,entry,loader,0));
    }
    private static void attemptCard(WeakReference<Activity> host,WeakReference<ImageView> ref,
                                    TitleCoverDrawable cover,UnifiedCatalogStore.Entry entry,
                                    CardLoader loader,int retry){
        Activity owner=host.get();
        ImageView view=ref.get();
        if(owner==null||owner.isFinishing()||owner.isDestroyed()||view==null||view.getDrawable()!=cover)return;
        if(!TitleCoverDrawable.visible(view)){
            cover.onVisibleDraw(view,()->attemptCard(host,ref,cover,entry,loader,retry));
            return;
        }
        loader.load(owner.getApplicationContext(),entry).whenComplete((bitmap,failure)->{
            ImageView current=ref.get();
            if(current==null)return;
            current.post(()->{
                Activity a=host.get();
                if(a==null||a.isFinishing()||a.isDestroyed()||current.getDrawable()!=cover)return;
                if(bitmap!=null)applyIfCurrent(current,cover,bitmap);
                else if(retry<2&&!(failure instanceof Error)){
                    current.postDelayed(()->attemptCard(host,ref,cover,entry,loader,retry+1),
                            retry==0?400L:1600L);
                }else if(!(failure instanceof Error)){
                    // Keep the exhausted retry count. loadFuture still checks memory
                    // and disk before any network I/O, including on this last chance.
                    cover.onVisibleReturn(current,()->attemptCard(host,ref,cover,entry,loader,retry));
                }
            });
        });
    }

    static void applyIfCurrent(ImageView target,TitleCoverDrawable pending,Bitmap bitmap){
        if(target.getDrawable()==pending)target.setImageBitmap(bitmap);
    }

    static void prefetch(Context context,UnifiedCatalogStore.Entry entry){if(entry==null||entry.id==null||entry.id.isEmpty())return;String cacheKey=lookupKey(entry);if(memory(cacheKey)!=null||disk(context,cacheKey).isFile())return;loadFuture(context,entry);}

    private static Bitmap decode(HttpURLConnection c,long limit) throws Exception {int status=c.getResponseCode();if(status<200||status>=300)throw new IOException("cover HTTP "+status);String type=String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);if(!type.startsWith("image/"))throw new IOException("cover is not an image");try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[16384];int n;while((n=in.read(b))>0){if(out.size()+n>limit)throw new IOException("cover too large");out.write(b,0,n);}byte[] data=out.toByteArray();Bitmap bitmap=BitmapFactory.decodeByteArray(data,0,data.length);if(bitmap==null)throw new IOException("invalid cover");return bitmap;}}
    private static synchronized void trim(Context context,File active){
        long limit=StorageSettings.coverLimitBytes(context);
        if(limit==Long.MAX_VALUE)return;
        File[] files=dir(context).listFiles();
        if(files==null)return;
        long total=0;
        List<File> candidates=new ArrayList<>();
        for(File file:files){
            if(!file.isFile()||file.getName().endsWith(".tmp"))continue;
            total+=file.length();
            if(!file.equals(active))candidates.add(file);
        }
        if(total<=limit)return;
        candidates.sort(Comparator.comparingLong(File::lastModified));
        for(File file:candidates){
            if(total<=limit)break;
            long size=file.length();
            if(file.delete())total-=size;
        }
    }
    private static void save(Context context,String cacheKey,Bitmap bitmap){
        File target=disk(context,cacheKey),tmp=null;
        try{
            tmp=File.createTempFile("cover-",".tmp",target.getParentFile());
            try(OutputStream out=new FileOutputStream(tmp)){
                if(!bitmap.compress(Bitmap.CompressFormat.JPEG,88,out))throw new IOException("compress failed");
            }
            if(!tmp.renameTo(target))throw new IOException("rename failed");
            trim(context,target);
        }catch(Exception ignored){if(tmp!=null)tmp.delete();}
    }
    static long diskBytes(Context context){File[] files=dir(context).listFiles();long total=0;if(files!=null)for(File f:files)if(f.isFile())total+=f.length();return total;}
    static int memoryBytes(){synchronized(MEMORY){return MEMORY.size();}}
    static void trimMemory(){synchronized(MEMORY){MEMORY.evictAll();}JmCover.trim();}
    static void clear(Context context){REFRESHED.evictAll();File[] files=dir(context).listFiles();if(files!=null)for(File f:files)f.delete();trimMemory();}
}
