package com.picalibrary.android;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w320dp-h640dp")
public final class StarProofSyncTest {
    private final Context app=RuntimeEnvironment.getApplication();
    private static JSONObject proof()throws Exception{
        return new JSONObject().put("schema",2).put("unlocked",true)
            .put("githubUser","demo-user").put("githubUserId",9876543210L)
            .put("verifiedAt","2026-01-05T00:00:00.000Z").put("authMethod","github-account-device-flow");
    }
    private static boolean has(View view,String text){
        if(view instanceof TextView&&((TextView)view).getText().toString().contains(text))return true;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)
            if(has(((ViewGroup)view).getChildAt(i),text))return true;
        return false;
    }
    private static boolean shows(Activity a,String text){return has(a.getWindow().getDecorView(),text);}
    @Before public void setup(){
        BridgeStore.save(app,"https://desktop.invalid","fixture","Test");
        StarAccessStore.clear(app);
    }
    @After public void reset(){
        ThemePackActivity.activeChallenge=null;
        BridgeStore.clear(app);StarAccessStore.clear(app);
    }

    @Test public void accountOnlyRequestsProofAndNeverUnlocksOfficialPacks()throws Exception{
        List<String> calls=new ArrayList<>();
        JSONObject result=ThemePackSync.fetchProof(app,(c,path,max)->{
            calls.add(path);assertEquals(64*1024,max);return proof().toString();
        });
        assertEquals(Collections.singletonList("/mobile/v1/star-access"),calls);
        try(var host=Robolectric.buildActivity(AppearanceActivity.class).setup()){
            assertFalse(shows(host.get(),"账号已验证"));
            host.pause();
            StarAccessStore.installSyncedProof(app,result);
            host.resume();
            assertTrue(shows(host.get(),"账号已验证"));
            assertEquals(9876543210L,StarAccessStore.userId(app));
            assertFalse(StarAccessStore.enabled(app));
            assertThrows(SecurityException.class,()->ThemePackSync.syncPacks(app));
        }
    }
    @Test public void oldProofCannotStandInForMissingOrMalformedDesktopResult()throws Exception{
        StarAccessStore.installAuthenticatedProof(app,"earlier",123);
        assertThrows(ThemePackSync.NotVerified.class,()->ThemePackSync.fetchProof(app,(c,p,m)->"{\"unlocked\":false}"));
        for(JSONObject invalid:new JSONObject[]{proof().put("schema",1),proof().put("githubUserId",3.5),
                proof().put("authMethod","public-name"),proof().put("githubUser","")})
            assertThrows(JSONException.class,()->ThemePackSync.fetchProof(app,(c,p,m)->invalid.toString()));
        assertEquals("earlier",StarAccessStore.user(app));
    }
    @Test public void negativeResultPersistsThroughRotationWithoutDisplayingSensitiveDetails(){
        StarAccessStore.installAuthenticatedProof(app,"earlier",123);
        ThemePackActivity.Challenge attempt=new ThemePackActivity.Challenge();
        ThemePackActivity.activeChallenge=attempt;
        try(var host=Robolectric.buildActivity(ThemePackActivity.class).setup()){
            attempt.done(false,"尚未 Star (private-fixture)");
            host.recreate();
            assertTrue(shows(host.get(),"已保留上次验证"));
            assertTrue(shows(host.get(),"本次账号尚未 Star"));
            assertFalse(shows(host.get(),"private-fixture"));
            assertFalse(shows(host.get(),"无需重复验证"));
        }
    }
    @Test public void failureWithDetachedHostCanBeReadAfterReturn(){
        ThemePackActivity.Challenge attempt=new ThemePackActivity.Challenge();
        ThemePackActivity.activeChallenge=attempt;
        attempt.done(false,"GitHub 登录授权已取消");
        try(var host=Robolectric.buildActivity(ThemePackActivity.class).setup()){
            assertTrue(shows(host.get(),"本次 GitHub 授权已取消"));
        }
    }
}
