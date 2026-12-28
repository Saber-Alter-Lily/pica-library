package com.picalibrary.android;

import android.app.Application;
import android.content.*;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import java.util.concurrent.*;
import java.lang.reflect.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w320dp-h640dp")
public class MobileExperienceTest {
    private TextView find(View v,String label){
        if(v instanceof TextView && label.contentEquals(((TextView)v).getText()))return (TextView)v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
            TextView t=find(((ViewGroup)v).getChildAt(i),label);
            if(t!=null)return t;
        }
        return null;
    }
    @Test public void copyKeepsChallengeAcrossRecreationAndExpires(){
        ThemePackActivity.Challenge request=new ThemePackActivity.Challenge();
        ThemePackActivity.activeChallenge=request;
        try{
            org.robolectric.android.controller.ActivityController<ThemePackActivity> controller=Robolectric.buildActivity(ThemePackActivity.class).setup();
            request.code("TEST-1234","https://github.com/login/device");
            View root=controller.get().getWindow().getDecorView();
            find(root,"复制验证码").performClick();
            assertEquals("TEST-1234",controller.get().getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString());
            assertNotNull(find(root,"TEST-1234"));
            controller.recreate();
            root=controller.get().getWindow().getDecorView();
            assertNotNull(find(root,"TEST-1234"));
            find(root,"复制并打开 GitHub").performClick();
            Intent intent=Shadows.shadowOf(controller.get()).getNextStartedActivity();
            assertEquals("https://github.com/login/device",intent.getDataString());
            assertTrue(intent.hasExtra("android.support.customtabs.extra.SESSION"));
            request.done(false,"expired");
            assertNull(find(root,"TEST-1234"));
            assertNotNull(find(root,"开始验证"));
        }finally{ThemePackActivity.activeChallenge=null;}
    }
    @Test public void diskCoverBypassesBusyNetworkPool()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        UnifiedCatalogStore.Entry entry=new UnifiedCatalogStore.Entry("cache-qa","QA","author");
        Method key=CoverRepository.class.getDeclaredMethod("key",UnifiedCatalogStore.Entry.class);
        key.setAccessible(true);
        Method save=CoverRepository.class.getDeclaredMethod("save",Context.class,String.class,Bitmap.class);
        save.setAccessible(true);
        save.invoke(null,c,key.invoke(null,entry),Bitmap.createBitmap(32,48,Bitmap.Config.ARGB_8888));
        CoverRepository.trimMemory();
        Field workers=CoverRepository.class.getDeclaredField("POOL");workers.setAccessible(true);
        ExecutorService pool=(ExecutorService)workers.get(null);
        CountDownLatch started=new CountDownLatch(5),release=new CountDownLatch(1);
        try{
            for(int i=0;i<5;i++)pool.execute(()->{started.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException ex){Thread.currentThread().interrupt();}});
            assertTrue(started.await(3,TimeUnit.SECONDS));
            Method load=CoverRepository.class.getDeclaredMethod("loadFuture",Context.class,UnifiedCatalogStore.Entry.class);
            load.setAccessible(true);
            assertNotNull(((Future<?>)load.invoke(null,c,entry)).get(3,TimeUnit.SECONDS));
        }finally{release.countDown();}
    }
}
