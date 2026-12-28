package com.picalibrary.android;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Looper;
import android.widget.ImageView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CoverReuseTest {
    private static void drawPending(TitleCoverDrawable cover){
        ImageView view=(ImageView)cover.getCallback();
        assertSame(cover,view.getDrawable());
        view.getViewTreeObserver().dispatchOnPreDraw();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private static void awayAndBack(ImageView view,TitleCoverDrawable cover){
        view.setVisibility(android.view.View.INVISIBLE);
        drawPending(cover);
        view.setVisibility(android.view.View.VISIBLE);
        drawPending(cover);
    }
    @Test public void exhaustedRankingCardsRecoverOnlyOnceOnActualReturn(){
        try(var ctrl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctrl.get();
            ImageView v=new ImageView(a);a.setContentView(v);
            for(String id:new String[]{"pica-sample","eh:22:abcdef1234","offline"}){
                TitleCoverDrawable cover=new TitleCoverDrawable("QA",id);
                v.setImageDrawable(cover);
                AtomicInteger calls=new AtomicInteger();
                Bitmap recovered=Bitmap.createBitmap(12,18,Bitmap.Config.ARGB_8888);
                CoverRepository.bindCard(a,v,cover,new UnifiedCatalogStore.Entry(id,"QA",""),(c,e)->
                    CompletableFuture.completedFuture(calls.incrementAndGet()>3&&!id.equals("offline")?recovered:null));
                drawPending(cover);
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(60,TimeUnit.SECONDS);
                for(int i=0;i<6;i++)drawPending(cover);
                assertEquals("No in-place polling",3,calls.get());
                awayAndBack(v,cover);
                if(id.equals("offline")){
                    for(int i=0;i<4;i++)awayAndBack(v,cover);
                    Shadows.shadowOf(Looper.getMainLooper()).idleFor(60,TimeUnit.SECONDS);
                    assertSame(cover,v.getDrawable());
                }else assertSame(recovered,((BitmapDrawable)v.getDrawable()).getBitmap());
                assertEquals("A failed recovery must not reset the retry budget",4,calls.get());
            }
        }
    }
    @Test public void jmReturnUsesOnlySameSessionCacheAfterRetryExhaustion()throws Exception{
        JmNative.close();
        try(var ctrl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctrl.get();
            ImageView v=new ImageView(a);a.setContentView(v);
            Field pending=JmCover.class.getDeclaredField("pending");pending.setAccessible(true);
            @SuppressWarnings("unchecked") Map<String,CompletableFuture<Bitmap>> queue=
                    (Map<String,CompletableFuture<Bitmap>>)pending.get(null);
            for(boolean retire:new boolean[]{false,true}){
                int number=retire?23:17;
                String id=retainJacket(number);
                long epoch=JmNative.epoch();
                String key=epoch+":"+JmNative.cover(id,epoch);
                TitleCoverDrawable cover=new TitleCoverDrawable("JM QA",id);
                v.setImageDrawable(cover);
                AtomicInteger downloads=new AtomicInteger();
                // Hold a failed coalesced result through all three attempts.
                synchronized(JmNative.class){queue.put(key,CompletableFuture.completedFuture(null));}
                JmCover.bind(a,v,cover,id,url->{downloads.incrementAndGet();return null;});
                drawPending(cover);
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(30,TimeUnit.SECONDS);
                synchronized(JmNative.class){queue.remove(key);}
                if(retire){JmNative.close();retainJacket(number);}
                Bitmap ready=Bitmap.createBitmap(16,24,Bitmap.Config.ARGB_8888);
                assertSame(ready,JmCover.request(id,JmNative.epoch(),url->ready).get(5,TimeUnit.SECONDS));
                drawPending(cover);
                assertSame(cover,v.getDrawable());
                awayAndBack(v,cover);
                if(retire)assertSame("The old row must not see a new session",cover,v.getDrawable());
                else assertSame(ready,((BitmapDrawable)v.getDrawable()).getBitmap());
                assertEquals(0,downloads.get());
            }
        }finally{JmNative.close();}
    }
    @Test public void cachedDisplayListCanScrollIntoViewWithoutDrawableRedraw(){
        try(var ctrl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctrl.get();
            android.widget.FrameLayout parent=new android.widget.FrameLayout(a);
            a.setContentView(parent);
            ImageView v=new ImageView(a);
            TitleCoverDrawable cover=new TitleCoverDrawable("QA038","cached");
            v.setImageDrawable(cover);
            AtomicInteger calls=new AtomicInteger();
            Bitmap good=Bitmap.createBitmap(32,48,Bitmap.Config.ARGB_8888);
            CoverRepository.bindCard(a,v,cover,new UnifiedCatalogStore.Entry("cached","QA038",""),
                (context,entry)->{calls.incrementAndGet();return CompletableFuture.completedFuture(good);});
            parent.addView(v,100,130);
            v.setVisibility(android.view.View.INVISIBLE);
            drawPending(cover);
            assertEquals(0,calls.get());
            parent.removeView(v);
            parent.addView(v,100,130);
            v.setVisibility(android.view.View.VISIBLE);
            // A frame with the same display list: deliberately never call Drawable.draw().
            drawPending(cover);
            assertSame(good,((BitmapDrawable)v.getDrawable()).getBitmap());
            v.getViewTreeObserver().dispatchOnPreDraw();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1,calls.get());
        }
    }
    @Test public void rankingMissWaitsForVisibleRowAndRecoversWithoutRebinding(){
        try(org.robolectric.android.controller.ActivityController<Activity> ctrl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctrl.get();
            ImageView v=new ImageView(a);a.setContentView(v);
            TitleCoverDrawable cover=new TitleCoverDrawable("QA","qa");
            v.setImageDrawable(cover);
            AtomicInteger calls=new AtomicInteger();
            Bitmap good=Bitmap.createBitmap(24,32,Bitmap.Config.ARGB_8888);
            CoverRepository.bindCard(a,v,cover,new UnifiedCatalogStore.Entry("qa","QA",""),
                (context,entry)->CompletableFuture.completedFuture(calls.incrementAndGet()==1?null:good));
            assertEquals(0,calls.get());
            drawPending(cover);
            assertEquals(1,calls.get());
            v.setVisibility(android.view.View.INVISIBLE);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(4,TimeUnit.SECONDS);
            assertEquals(1,calls.get());
            assertSame(cover,v.getDrawable());
            v.setVisibility(android.view.View.VISIBLE);
            drawPending(cover);
            assertEquals(2,calls.get());
            assertSame(good,((BitmapDrawable)v.getDrawable()).getBitmap());
        }
    }
    @Test public void staleBindingCannotOverwriteNewCoverOrRetryForever(){
        try(org.robolectric.android.controller.ActivityController<Activity> ctrl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctrl.get();
            ImageView v=new ImageView(a);a.setContentView(v);
            TitleCoverDrawable first=new TitleCoverDrawable("First","1");
            v.setImageDrawable(first);
            CompletableFuture<Bitmap> stale=new CompletableFuture<>();
            CoverRepository.bindCard(a,v,first,new UnifiedCatalogStore.Entry("1","First",""),(c,e)->stale);
            drawPending(first);
            TitleCoverDrawable second=new TitleCoverDrawable("Second","2");
            v.setImageDrawable(second);
            AtomicInteger calls=new AtomicInteger();
            CoverRepository.bindCard(a,v,second,new UnifiedCatalogStore.Entry("2","Second",""),(c,e)->{
                calls.incrementAndGet();
                CompletableFuture<Bitmap> failure=new CompletableFuture<>();
                failure.completeExceptionally(new java.io.IOException("simulated"));
                return failure;
            });
            drawPending(second);
            stale.complete(Bitmap.createBitmap(12,12,Bitmap.Config.ARGB_8888));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(60,TimeUnit.SECONDS);
            assertSame(second,v.getDrawable());
            assertEquals(3,calls.get());
            drawPending(second);
            assertEquals(3,calls.get());
        }
    }
    private static String retainJacket(int number)throws Exception{
        String id="jm:"+number;
        String url="https://"+io.github.jukomu.jmcomic.core.constant.JmConstants.DEFAULT_IMAGE_DOMAINS.get(0)+"/media/albums/"+number+".jpg";
        Map<String,Object> row=new HashMap<>();
        row.put("comicId",id);row.put("providerId","jm");row.put("coverUrl",url);
        Method retain=JmNative.class.getDeclaredMethod("retain",org.picalibrary.sources.JmSource.class,Map.class);
        retain.setAccessible(true);retain.invoke(null,JmNative.source(),row);
        return id;
    }
    private static byte[] encodedCover(){
        Bitmap seed=Bitmap.createBitmap(512,768,Bitmap.Config.ARGB_8888);
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        assertTrue(seed.compress(Bitmap.CompressFormat.PNG,100,out));
        return out.toByteArray();
    }
    @Test public void jmScrollbackSurvivesBitmapEvictionButNotTrimOrLogout()throws Exception{
        JmNative.close();
        try{
            long epoch=JmNative.epoch();
            byte[] bytes=encodedCover();
            AtomicInteger downloads=new AtomicInteger();
            JmCover.ByteFetch source=url->{downloads.incrementAndGet();return bytes;};
            String first=retainJacket(17);
            Bitmap shown=JmCover.requestBytes(first,epoch,source).get(5,TimeUnit.SECONDS);
            assertNotNull(shown);
            byte[] compact=JmCover.scrollBytes(shown,bytes);
            assertNotNull(compact);
            assertTrue(compact.length<=96*1024);
            System.out.println("Synthetic scroll: input="+bytes.length+" stored="+compact.length);
            for(int i=18;i<=26;i++)
                assertNotNull(JmCover.requestBytes(retainJacket(i),epoch,source).get(5,TimeUnit.SECONDS));
            Bitmap again=JmCover.requestBytes(first,epoch,source).get(5,TimeUnit.SECONDS);
            assertNotNull(again);
            assertNotSame("First bitmap must genuinely have been evicted",shown,again);
            assertEquals(10,downloads.get());
            CoverRepository.trimMemory();
            assertNotNull(JmCover.requestBytes(first,epoch,source).get(5,TimeUnit.SECONDS));
            assertEquals(11,downloads.get());
            JmNative.close();
            retainJacket(17);
            assertNull(JmCover.requestBytes(first,epoch,source).get(5,TimeUnit.SECONDS));
            assertNotNull(JmCover.requestBytes(first,JmNative.epoch(),source).get(5,TimeUnit.SECONDS));
            assertEquals(12,downloads.get());
        }finally{JmNative.close();}
    }
    @Test public void jmLateDownloadAfterClearCannotRefillEitherCache()throws Exception{
        JmNative.close();
        CountDownLatch started=new CountDownLatch(1),finish=new CountDownLatch(1);
        try{
            String id=retainJacket(17);
            long epoch=JmNative.epoch();
            byte[] bytes=encodedCover();
            CompletableFuture<Bitmap> late=JmCover.requestBytes(id,epoch,url->{
                started.countDown();
                try{if(!finish.await(8,TimeUnit.SECONDS))return null;}
                catch(InterruptedException interrupted){Thread.currentThread().interrupt();return null;}
                return bytes;
            });
            assertTrue(started.await(5,TimeUnit.SECONDS));
            CoverRepository.clear(RuntimeEnvironment.getApplication());
            finish.countDown();
            late.get(5,TimeUnit.SECONDS);
            AtomicInteger downloads=new AtomicInteger();
            assertNotNull(JmCover.requestBytes(id,epoch,url->{downloads.incrementAndGet();return bytes;}).get(5,TimeUnit.SECONDS));
            assertEquals(1,downloads.get());
        }finally{finish.countDown();JmNative.close();}
    }
    @Test public void refreshedLocatorServesOldCardWithoutTwoCopiesOrChangingIdentity()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        CoverRepository.clear(c);
        UnifiedCatalogStore.Entry first=new UnifiedCatalogStore.Entry("qa","book","A");
        UnifiedCatalogStore.Entry next=new UnifiedCatalogStore.Entry("qa","book","A");
        next.picaCoverUrl="qa-new";
        Method identity=CoverRepository.class.getDeclaredMethod("key",UnifiedCatalogStore.Entry.class);
        identity.setAccessible(true);
        String originalKey=(String)identity.invoke(null,first);
        String key=CoverRepository.publishRefresh(first,next);
        assertNotEquals(originalKey,key);
        assertEquals(originalKey,identity.invoke(null,first));
        assertEquals(key,identity.invoke(null,next));
        Method lookup=CoverRepository.class.getDeclaredMethod("lookupKey",UnifiedCatalogStore.Entry.class);
        lookup.setAccessible(true);
        assertEquals(key,lookup.invoke(null,first));
        assertEquals(key,lookup.invoke(null,next));
        UnifiedCatalogStore.Entry unrelated=new UnifiedCatalogStore.Entry("other","","");
        assertNotEquals(key,CoverRepository.publishRefresh(unrelated,next));
        Bitmap original=Bitmap.createBitmap(960,1440,Bitmap.Config.ARGB_8888);
        Method save=CoverRepository.class.getDeclaredMethod("save",Context.class,String.class,Bitmap.class);
        save.setAccessible(true);
        save.invoke(null,c,key,original);
        Bitmap display=CoverRepository.diskHit(c,key,true);
        assertNotNull(display);
        assertTrue(display.getHeight()<=768);
        Bitmap full=CoverRepository.cacheNow(c,first);
        assertNotNull(full);
        assertEquals(1440,full.getHeight());
        assertTrue(CoverRepository.memoryBytes()<=768*768*4);
        CoverRepository.clear(c);
        assertEquals(originalKey,lookup.invoke(null,first));
    }

    @Test public void jmSaturatedQueueRetriesOnlyCurrentVisibleBinding()throws Exception{
        JmNative.close();
        try(org.robolectric.android.controller.ActivityController<Activity> ctrl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctrl.get();
            String id=retainJacket(17);
            Field f=JmCover.class.getDeclaredField("pending");f.setAccessible(true);
            @SuppressWarnings("unchecked") Map<String,CompletableFuture<Bitmap>> queue=(Map<String,CompletableFuture<Bitmap>>)f.get(null);
            synchronized(JmNative.class){for(int i=0;i<48;i++)queue.put("qa"+i,new CompletableFuture<>());}
            ImageView v=new ImageView(a);a.setContentView(v);
            assertTrue(v.isAttachedToWindow());
            TitleCoverDrawable cover=new TitleCoverDrawable("QA",id);
            v.setImageDrawable(cover);
            AtomicInteger hits=new AtomicInteger();
            Bitmap good=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);
            JmCover.bind(a,v,cover,id,x->{hits.incrementAndGet();return good;});
            drawPending(cover);
            // Keep the queue full beyond the former 400 + 1600 ms retry window.
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(2500,TimeUnit.MILLISECONDS);
            assertEquals(0,hits.get());
            synchronized(JmNative.class){queue.clear();}
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(450,TimeUnit.MILLISECONDS);
            for(int i=0;i<100&&v.getDrawable()==cover;i++){
                Thread.sleep(10);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
            }
            assertEquals(1,hits.get());
            assertSame(good,((BitmapDrawable)v.getDrawable()).getBitmap());
        }finally{JmNative.close();}
    }
}
