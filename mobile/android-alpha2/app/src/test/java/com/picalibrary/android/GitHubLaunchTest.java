package com.picalibrary.android;

import android.app.Application;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Looper;
import android.view.*;
import android.widget.TextView;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w320dp-h640dp")
public class GitHubLaunchTest {
    private static final String DEVICE="https://github.com/login/device";
    private ActivityController<ThemePackActivity> screen;
    private ThemePackActivity.Challenge request;

    @Before public void setup(){
        request=new ThemePackActivity.Challenge();
        ThemePackActivity.activeChallenge=request;
        screen=Robolectric.buildActivity(ThemePackActivity.class).setup();
        request.code("DEMO-0000",DEVICE);
    }
    @After public void close(){
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(false);
        request.cancel();
        screen.close();
    }
    private static TextView find(View v,String match){
        if(v instanceof TextView&&((TextView)v).getText().toString().contains(match))return (TextView)v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
            TextView child=find(((ViewGroup)v).getChildAt(i),match);
            if(child!=null)return child;
        }
        return null;
    }
    private TextView label(String needle){
        TextView v=find(screen.get().getWindow().getDecorView(),needle);
        assertNotNull(needle,v);
        return v;
    }
    private Intent next(){return Shadows.shadowOf(screen.get()).getNextStartedActivity();}

    @Test public void returningFromBrowserSetupRequiresExplicitReopenAndKeepsCode(){
        TextView launch=label("复制并打开 GitHub");
        launch.performClick();
        launch.performClick(); // A delayed tap on the detached control.
        request.offline(true);
        label("复制并重新打开").performClick(); // A fast tap even after a redraw.
        assertEquals(DEVICE,next().getDataString());
        assertNull(next());
        screen.pause().resume();
        label("浏览器初始设置");
        label("DEMO-0000");
        assertNull(next());
        label("复制并重新打开").performClick();
        assertEquals(DEVICE,next().getDataString());
        assertNull(next());
        assertSame(request,ThemePackActivity.activeChallenge);
    }

    @Test public void missingBrowserLeavesInstructionsAcrossRotationAndAllowsRetry(){
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        label("复制并打开 GitHub").performClick();
        label("任意设备");label(DEVICE);
        request.offline(true);
        screen.recreate();
        label("任意设备");label("DEMO-0000");
        assertNull(next());
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(false);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1300L,TimeUnit.MILLISECONDS);
        assertTrue(label("复制并重试").isEnabled());
        label("复制并重试").performClick();
        assertEquals(DEVICE,next().getDataString());
        assertNull(find(screen.get().getWindow().getDecorView(),"任意设备"));
        label("DEMO-0000");
    }

    @Test public void defaultHttpsBrowserDoesNotNeedCustomTabs(){
        ResolveInfo browser=new ResolveInfo();
        browser.activityInfo=new ActivityInfo();
        browser.activityInfo.name="qa.defaultbrowser.Reader";
        browser.activityInfo.packageName="qa.defaultbrowser";
        browser.activityInfo.applicationInfo=new ApplicationInfo();
        browser.activityInfo.applicationInfo.packageName=browser.activityInfo.packageName;
        browser.isDefault=true;
        var pm=Shadows.shadowOf(screen.get().getPackageManager());
        Intent web=new Intent(Intent.ACTION_VIEW,Uri.parse("https://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE);
        pm.addResolveInfoForIntent(web,browser);
        Intent device=new Intent(Intent.ACTION_VIEW,Uri.parse(DEVICE)).addCategory(Intent.CATEGORY_BROWSABLE);
        pm.addResolveInfoForIntent(device.setPackage(browser.activityInfo.packageName),browser);
        assertEquals("qa.defaultbrowser",screen.get().verificationIntent(DEVICE).getPackage());
    }
}
