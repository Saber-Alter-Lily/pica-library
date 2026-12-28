package com.picalibrary.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.widget.ImageView;
import java.util.concurrent.*;

/** Session-only previews. Never use provider, WebDAV or LAN readers to populate a sheet. */
final class BookmarkPreviews {
    private final ExecutorService queue=Executors.newSingleThreadExecutor();
    private PhoneDownloadStore.Comic comic;
    private boolean resolved;
    static String localPage(PhoneDownloadStore.Comic book,String work,PersonalReadingMarks.Bookmark m){
        if(book==null||!work.equals(book.id)||!"phone".equals(m.source)||m.page<0)return null;
        for(PhoneDownloadStore.Chapter chapter:book.chapters){
            if(!m.chapter.equals(chapter.id))continue;
            if(m.page>=chapter.pages.size())return null;
            PhoneDownloadStore.Page p=chapter.pages.get(m.page);
            return p.position==m.page&&p.uri!=null&&p.uri.startsWith("file:///")?p.uri:null;
        }
        return null;
    }
    static int sample(int w,int h){
        int n=1;
        while(Math.max(w,h)/n>160)n*=2;
        return n;
    }
    private final java.util.ArrayDeque<ImageView> visible=new java.util.ArrayDeque<>();
    void close(){queue.shutdownNow();visible.clear();}
    ImageView tile(Context context,String work,PersonalReadingMarks.Bookmark mark){
        ImageView tile=new ImageView(context){
            boolean requested;
            @Override protected void onDraw(android.graphics.Canvas canvas){
                super.onDraw(canvas);
                if(!requested&&getDrawable()==null&&!queue.isShutdown()){
                    requested=true;load(this,work,mark);
                }
            }
            @Override public void setImageBitmap(Bitmap bitmap){
                super.setImageBitmap(bitmap);requested=bitmap!=null;
            }
        };
        tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tile.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.setBackgroundColor(Ui.PLACEHOLDER);
        return tile;
    }
    private void hide(ImageView v){
        new android.os.Handler(android.os.Looper.getMainLooper()).post(()->v.setVisibility(android.view.View.GONE));
    }
    void load(ImageView target,String work,PersonalReadingMarks.Bookmark mark){
        if(queue.isShutdown())return;
        Context context=target.getContext().getApplicationContext();
        queue.execute(()->{
            try{
                if(!resolved){comic=PhoneDownloadStore.comic(context,work);resolved=true;}
                String value=localPage(comic,work,mark);
                if(queue.isShutdown())return;
                if(value==null){hide(target);return;}
                String path=Uri.parse(value).getPath();
                BitmapFactory.Options options=new BitmapFactory.Options();
                options.inJustDecodeBounds=true;
                BitmapFactory.decodeFile(path,options);
                if(queue.isShutdown())return;
                if(options.outWidth<1||options.outHeight<1){hide(target);return;}
                options.inSampleSize=sample(options.outWidth,options.outHeight);
                options.inJustDecodeBounds=false;
                Bitmap image=BitmapFactory.decodeFile(path,options);
                if(image==null){hide(target);return;}
                if(!queue.isShutdown())new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                    if(queue.isShutdown())return;
                    if(!target.isAttachedToWindow()){target.setImageBitmap(null);return;}
                    while(visible.size()>=24)visible.removeFirst().setImageBitmap(null);
                    visible.addLast(target);
                    target.setImageBitmap(image);
                    target.setVisibility(android.view.View.VISIBLE);
                });
            }catch(RuntimeException ignored){hide(target);}
        });
    }
}
