package com.picalibrary.android;

import android.app.Application;
import android.content.*;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.net.SocketTimeoutException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w360dp-h740dp")
public final class StarSheetTest {
    @org.robolectric.annotation.Implements(ClipboardManager.class)
    public static class RestrictedClipboard extends org.robolectric.shadows.ShadowClipboardManager {
        @org.robolectric.annotation.Implementation
        public void setPrimaryClip(ClipData clip){throw new SecurityException("No clipboard");}
    }
    @Test @Config(shadows=RestrictedClipboard.class)
    public void blockedClipboardLeavesCodeAvailableUntilManualOpen(){
        ThemePackActivity.Challenge c=new ThemePackActivity.Challenge();
        ThemePackActivity.activeChallenge=c;
        try(var screen=Robolectric.buildActivity(ThemePackActivity.class).setup()){
            c.code("COPY-TEST",URL);
            find(screen.get().getWindow().getDecorView(),"复制并打开 GitHub").performClick();
            assertNull(Shadows.shadowOf(screen.get()).getNextStartedActivity());
            screen.recreate();
            View root=screen.get().getWindow().getDecorView();
            assertNotNull(find(root,"COPY-TEST"));
            find(root,"打开 GitHub，手动输入").performClick();
            assertEquals(URL,Shadows.shadowOf(screen.get()).getNextStartedActivity().getDataString());
            c.cancel();
        }finally{ThemePackActivity.activeChallenge=null;}
    }

    @Test public void finalPollSurvivesExpiryAndCancelStillWorks(){
        ThemePackActivity.Challenge c=new ThemePackActivity.Challenge();
        ThemePackActivity.activeChallenge=c;
        try(var screen=Robolectric.buildActivity(ThemePackActivity.class).setup()){
            c.code("LAST-POLL",URL);
            c.polling(true);
            c.deadline(SystemClock.elapsedRealtime());
            View root=screen.get().getWindow().getDecorView();
            find(root,"复制并打开 GitHub").performClick();
            assertNull(Shadows.shadowOf(screen.get()).getNextStartedActivity());
            assertSame(c,ThemePackActivity.activeChallenge);
            assertFalse(c.cancelled());
            assertNull(find(root,"LAST-POLL"));
            c.verifying();
            screen.recreate();
            root=screen.get().getWindow().getDecorView();
            assertNotNull(find(root,"正在核验 GitHub 账号和 Star…"));
            assertNull(find(root,"复制验证码"));
            find(root,"取消验证").performClick();
            assertTrue(c.cancelled());
        }finally{ThemePackActivity.activeChallenge=null;}
    }
    private static final String URL="https://github.com/login/device";
    private static TextView find(View v,String text){
        if(v instanceof TextView && text.contentEquals(((TextView)v).getText()))return (TextView)v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
            TextView child=find(((ViewGroup)v).getChildAt(i),text);
            if(child!=null)return child;
        }
        return null;
    }
    @Test public void deviceRequestIsScopedAndCodeSurvivesNetworkFlaps(){
        ThemePackActivity.Challenge c=new ThemePackActivity.Challenge();
        ThemePackActivity.activeChallenge=c;
        try(org.robolectric.android.controller.ActivityController<ThemePackActivity> holder=Robolectric.buildActivity(ThemePackActivity.class).setup()){
            ThemePackActivity a=holder.get();
            View root=a.getWindow().getDecorView();
            c.deadline(SystemClock.elapsedRealtime()+120000);
            c.code("SAMP-LE01",URL);
            c.offline(true);
            assertTrue(find(root,"复制验证码").performClick());
            assertNotNull(find(root,"SAMP-LE01"));
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            assertTrue(a.getSystemService(ClipboardManager.class).getPrimaryClip().getDescription().getExtras()
                .getBoolean("android.content.extra.IS_SENSITIVE"));
            c.offline(false);
            find(root,"复制并打开 GitHub").performClick();
            Intent i=Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals(URL,i.getDataString());
            assertTrue(i.hasExtra("android.support.customtabs.extra.SESSION"));
            int h=i.getIntExtra("androidx.browser.customtabs.extra.INITIAL_ACTIVITY_HEIGHT_PX",0);
            int display=a.getResources().getDisplayMetrics().heightPixels;
            assertTrue(h>=display/2&&h<display);
            assertFalse(i.getExtras().toString().contains("SAMP-LE01"));
            assertThrows(IllegalArgumentException.class,()->a.verificationIntent("https://github.com/login/device?x=other"));
            find(root,"取消验证").performClick();
            assertTrue(c.cancelled());
            c.code("LATE-CODE",URL);
            assertNull(ThemePackActivity.activeChallenge);
            assertNull(find(root,"LATE-CODE"));
            assertNotNull(find(root,"开始验证"));
        }finally{ThemePackActivity.activeChallenge=null;}
    }
    @Test public void proofAndPackSignatureAreSeparate(){
        Context app=RuntimeEnvironment.getApplication();
        StarAccessStore.installAuthenticatedProof(app,"fixture",101);
        try{
            assertTrue(StarAccessStore.hasAccountProof(app));
            assertFalse(StarAccessStore.enabled(app));
            assertThrows(SecurityException.class,()->ThemePackStore.activate(app,"fixture"));
        }finally{StarAccessStore.clear(app);}
    }
    @Test public void slowDownAndTransientRetryKeepDeadline(){
        GitHubAccountAuth.Poll p=new GitHubAccountAuth.Poll(1000L,150,7);
        assertEquals(7000L,p.waitMillis(1000L));
        p.ready(true); assertEquals(12000L,p.delay);
        p.retry();assertEquals(24000L,p.delay);
        p.ready(false);assertEquals(12000L,p.delay);
        assertEquals(10L,p.waitMillis(150990L));
        assertEquals(0L,p.waitMillis(151000L));
        assertTrue(GitHubAccountAuth.transientFailure(new SocketTimeoutException()));
        assertFalse(GitHubAccountAuth.transientFailure(new javax.net.ssl.SSLException("bad certificate")));
    }
    @Test public void expiredCodeIsNeitherCopiedNorOpened(){
        ThemePackActivity.Challenge c=new ThemePackActivity.Challenge();
        ThemePackActivity.activeChallenge=c;
        try(org.robolectric.android.controller.ActivityController<ThemePackActivity> holder=Robolectric.buildActivity(ThemePackActivity.class).setup()){
            ThemePackActivity a=holder.get();
            View root=a.getWindow().getDecorView();
            c.code("TIME-0000",URL);
            c.deadline(SystemClock.elapsedRealtime());
            find(root,"复制并打开 GitHub").performClick();
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            assertNull(find(root,"TIME-0000"));
            assertNull(ThemePackActivity.activeChallenge);
            assertNotNull(find(root,"开始验证"));
        }finally{ThemePackActivity.activeChallenge=null;}
    }
}
