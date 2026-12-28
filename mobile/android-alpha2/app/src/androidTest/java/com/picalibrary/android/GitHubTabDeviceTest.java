package com.picalibrary.android;

import android.accessibilityservice.AccessibilityService;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** MuMu QA only. No device code request, no clipboard reads/writes, no browser fields inspected. */
@RunWith(AndroidJUnit4.class)
public class GitHubTabDeviceTest {
    private final Instrumentation runner=InstrumentationRegistry.getInstrumentation();
    private static final String URL="https://github.com/login/device";
    private static final String QA="com.picalibrary.android.jmqa";
    private static TextView find(View v,String text){
        if(v instanceof TextView&&((TextView)v).getText().toString().contains(text))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                TextView hit=find(g.getChildAt(i),text);if(hit!=null)return hit;
            }
        }
        return null;
    }
    // Inspect just the focused activity class, never page contents.
    private String focus()throws IOException{
        ParcelFileDescriptor p=runner.getUiAutomation().executeShellCommand("dumpsys window");
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(p)))){
            String line;
            while((line=reader.readLine())!=null)if(line.contains("mCurrentFocus=")){
                if(line.contains(QA+"/"))return "qa";
                if(line.contains("com.android.chromium/")){
                    if(line.contains("CustomTab"))return "tab";
                    return "browser";
                }
            }
        }
        return "other";
    }
    private boolean waitFor(String kind)throws Exception{
        for(int i=0;i<16;i++){SystemClock.sleep(250);if(kind.equals(focus()))return true;}
        return false;
    }
    @Test public void separateBrowserTabReturnsToSameChallenge()throws Exception{
        Assume.assumeTrue(QA.equals(runner.getTargetContext().getPackageName()));
        Assume.assumeTrue("yes".equals(InstrumentationRegistry.getArguments().getString("qaBrowserTab")));
        ThemePackActivity.Challenge c=new ThemePackActivity.Challenge();
        c.manual=true;
        runner.runOnMainSync(()->ThemePackActivity.activeChallenge=c);
        try(ActivityScenario<ThemePackActivity> screen=ActivityScenario.launch(ThemePackActivity.class)){
            screen.onActivity(a->{
                c.deadline(SystemClock.elapsedRealtime()+90000);
                c.code("FAKE-QA00",URL);
                Intent i=a.verificationIntent(URL);
                assertEquals("com.android.chromium",i.getPackage());
                assertEquals(URL,i.getDataString());
                assertFalse(i.getExtras().toString().contains(c.code));
                TextView manual=find(a.getWindow().getDecorView(),"打开 GitHub");
                assertNotNull(manual);
                assertTrue(manual.performClick());
            });
            if(!waitFor("tab"))fail("No Custom Tab. Focus class category: "+focus());
            SystemClock.sleep(500);
            assertEquals("tab",focus());
            assertTrue(runner.getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK));
            assertTrue("Did not return to QA",waitFor("qa"));
            screen.onActivity(a->{
                assertSame(c,ThemePackActivity.activeChallenge);
                assertNotNull(find(a.getWindow().getDecorView(),"FAKE-QA00"));
                c.cancel();assertNull(ThemePackActivity.activeChallenge);
            });
            Bundle evidence=new Bundle();
            evidence.putString("stream","\nGITHUB_QA customTab=true returned=true challengeKept=true cancelled=true actualAuth=false\n");
            runner.sendStatus(0,evidence);
        }finally{runner.runOnMainSync(c::cancel);}
    }
}
