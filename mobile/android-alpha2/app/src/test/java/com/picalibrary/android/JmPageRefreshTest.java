package com.picalibrary.android;

import android.app.Application;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static com.picalibrary.android.DetailPagingUiTest.call;
import static com.picalibrary.android.DetailPagingUiTest.get;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN")
@LooperMode(LooperMode.Mode.PAUSED)
public final class JmPageRefreshTest {
    private static final String ID="jm:17";
    @Before public void isolate(){JmNative.close();}
    @After public void close(){JmNative.close();}

    private static void retain(String title,boolean known)throws Exception{
        Map<String,Object> row=new HashMap<>(),meta=new HashMap<>();
        row.put("comicId",ID);row.put("providerId","jm");row.put("title",title);row.put("author","QA");
        row.put("coverUrl","https://"+io.github.jukomu.jmcomic.core.constant.JmConstants.DEFAULT_IMAGE_DOMAINS.get(0)+"/media/albums/17.jpg");
        row.put("tags",known?Collections.singletonList("眼镜"):Collections.emptyList());
        row.put("providerMetadata",meta);
        meta.put("metadataCompleteness",known?"DETAIL":"SUMMARY");
        meta.put("tagsAvailability",known?"KNOWN":"PENDING");meta.put("rawTags",row.get("tags"));
        Method save=JmNative.class.getDeclaredMethod("retain",org.picalibrary.sources.JmSource.class,Map.class);
        save.setAccessible(true);save.invoke(null,JmNative.source(),row);
    }
    private static ActivityController<PicaBrowseActivity> start(){
        Intent intent=new Intent(RuntimeEnvironment.getApplication(),PicaBrowseActivity.class).putExtra("sourceMode","jm");
        return Robolectric.buildActivity(PicaBrowseActivity.class,intent).setup();
    }
    private static View show(PicaBrowseActivity a,Bitmap displayed)throws Exception{
        // Inject the actual bitmap cache hit before binding. No provider I/O, even on a buggy rebind.
        assertSame(displayed,JmCover.request(ID,JmNative.epoch(),url->displayed).get(5,TimeUnit.SECONDS));
        Object state=call(a,"prepareRenderState",Collections.singletonList(ID),"QA",1);
        call(a,"showIds",state,false);
        View first=((ViewGroup)get(a,"results")).getChildAt(0);
        assertSame(displayed,bitmap(first));
        return first;
    }
    private static Bitmap bitmap(View card){
        ViewGroup row=(ViewGroup)((ViewGroup)card).getChildAt(0);
        ImageView cover=(ImageView)row.getChildAt(0);
        assertTrue(cover.getDrawable() instanceof BitmapDrawable);
        return ((BitmapDrawable)cover.getDrawable()).getBitmap();
    }
    private static boolean contains(View view,String text){
        if(view instanceof TextView)return text.contentEquals(((TextView)view).getText());
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)if(contains(group.getChildAt(i),text))return true;
        }
        return false;
    }

    @Test public void lateEhDictionaryCallbackDoesNotReplaceJmRowsOrConsumePendingDetail()throws Exception{
        try(ActivityController<PicaBrowseActivity> ctrl=start()){
            PicaBrowseActivity a=ctrl.get();
            retain("QA",false);
            Bitmap displayed=Bitmap.createBitmap(32,48,Bitmap.Config.ARGB_8888);
            View first=show(a,displayed);
            assertTrue(contains(first,"标签待补全"));
            assertTrue(first.performClick());
            Object pending=get(a,"pendingJmRefresh");
            assertNotNull(pending);
            ctrl.pause();
            // The dictionary job was launched on a previous route and completed while in details.
            call(a,"refreshLastRenderedIds");
            ((ExecutorService)get(a,"worker")).submit(()->{}).get(5,TimeUnit.SECONDS);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertSame(pending,get(a,"pendingJmRefresh"));
            assertSame(first,((ViewGroup)get(a,"results")).getChildAt(0));
            retain("QA",true);
            ctrl.resume();
            assertTrue(contains(first,"眼镜"));
            assertFalse(contains(first,"标签待补全"));
            assertSame(displayed,bitmap(first));
        }
    }

    @Test public void titleCorrectionDoesNotReplaceAnAlreadyDisplayedCoverWithASmallerCacheHit()throws Exception{
        try(ActivityController<PicaBrowseActivity> ctrl=start()){
            PicaBrowseActivity a=ctrl.get();
            retain("Short title",true);
            Bitmap displayed=Bitmap.createBitmap(64,96,Bitmap.Config.ARGB_8888);
            View first=show(a,displayed);
            assertTrue(contains(first,"Short title"));
            assertTrue(first.performClick());
            ctrl.pause();
            // The view still holds the larger bitmap after LRU churn; the same URL now
            // has only a smaller preview in memory. A needless rebind is observable.
            JmCover.trim();
            Bitmap smaller=Bitmap.createBitmap(16,24,Bitmap.Config.ARGB_8888);
            assertSame(smaller,JmCover.request(ID,JmNative.epoch(),url->smaller).get(5,TimeUnit.SECONDS));
            retain("Full title",true);
            ctrl.resume();
            assertSame(first,((ViewGroup)get(a,"results")).getChildAt(0));
            assertTrue(contains(first,"Full title"));
            assertFalse(contains(first,"Short title"));
            assertSame(displayed,bitmap(first));
        }
    }
}
