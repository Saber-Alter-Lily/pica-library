package com.picalibrary.android;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;
import com.google.gson.Gson;
import io.github.jukomu.jmcomic.api.client.JmClient;
import io.github.jukomu.jmcomic.api.model.JmAlbum;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.picalibrary.sources.JmSource;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static com.picalibrary.android.DetailPagingUiTest.call;
import static com.picalibrary.android.DetailPagingUiTest.get;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w360dp-h740dp")
public class JmPageFillTest {
    private ActivityController<PicaBrowseActivity> screen;
    private PicaBrowseActivity activity;
    private TextView status;
    private final List<String> calls=new CopyOnWriteArrayList<>();
    private final CountDownLatch started=new CountDownLatch(1),resume=new CountDownLatch(1);
    private volatile boolean pause,failFirst;

    @Before public void setup()throws Exception{
        JmNative.close();
        JmClient fake=(JmClient)Proxy.newProxyInstance(JmClient.class.getClassLoader(),new Class<?>[]{JmClient.class},(proxy,method,args)->{
            if("close".equals(method.getName()))return null;
            if(!"getAlbum".equals(method.getName()))throw new AssertionError(method.getName());
            String id=(String)args[0];calls.add(id);started.countDown();
            if(pause)assertTrue(resume.await(8,TimeUnit.SECONDS));
            if(failFirst&&calls.size()==1)throw new IllegalStateException("offline");
            String words=id.equals("12")?"[]":"[\"眼鏡\",\"glasses\"]";
            return new Gson().fromJson("{\"id\":\""+id+"\",\"title\":\"Sample "+id+"\",\"authors\":[\"QA\"],\"tags\":"+words+"}",JmAlbum.class);
        });
        Field sdk=JmSource.class.getDeclaredField("client");
        sdk.setAccessible(true);sdk.set(JmNative.source(),fake);
        screen=Robolectric.buildActivity(PicaBrowseActivity.class,new Intent(RuntimeEnvironment.getApplication(),PicaBrowseActivity.class)
                .putExtra("sourceMode","jm")).setup();
        activity=screen.get();
        status=(TextView)get(activity,"status");
        for(int i=10;i<=18;i++){
            String id="jm:"+i;
            List<String> tags=i==10?Collections.singletonList("glasses"):Collections.emptyList();
            Map<String,Object> row=new HashMap<>(),meta=new HashMap<>();
            row.put("comicId",id);row.put("providerId","jm");row.put("title","Sample "+i);
            row.put("tags",tags);row.put("providerMetadata",meta);
            meta.put("metadataCompleteness","SUMMARY");meta.put("tagsAvailability",tags.isEmpty()?"PENDING":"KNOWN");meta.put("rawTags",tags);
            Method retain=JmNative.class.getDeclaredMethod("retain",JmSource.class,Map.class);
            retain.setAccessible(true);retain.invoke(null,JmNative.source(),row);
        }
        Object page=call(activity,"prepareRenderState",Arrays.asList("jm:10","jm:11","jm:12","jm:13","jm:14","jm:15","jm:16"),"JM",2);
        call(activity,"showIds",page,false);
    }
    @After public void stop(){
        resume.countDown();
        if(screen!=null)screen.close();
        JmNative.close();
    }
    private void drain()throws Exception{
        ((ExecutorService)get(activity,"worker")).submit(()->{}).get(12,TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private AlertDialog menu(){
        assertTrue(status.performClick());
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());return dialog;
    }
    private void fill(int n){
        android.widget.Button button=menu().getButton(AlertDialog.BUTTON_NEUTRAL);
        assertEquals("补齐 "+n+" 本",button.getText().toString());
        assertTrue(button.performClick());
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private void fillPage(){
        ListView options=menu().getListView();
        assertEquals("逐本补齐 · 6 本（可停止）",options.getItemAtPosition(0));
        options.performItemClick(null,0,0);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    @Test public void wholePageOptInSkipsKnownAndKeepsFilter()throws Exception{
        menu().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        AlertDialog edit=ShadowAlertDialog.getLatestAlertDialog();
        edit.getListView().performItemClick(null,0,0);
        edit.getButton(AlertDialog.BUTTON_POSITIVE).performClick();drain();
        assertTrue(calls.isEmpty());
        fillPage();drain();
        assertEquals(Arrays.asList("11","12","13","14","15","16"),calls);
        assertTrue(((OnlineTagRules)get(activity,"tagRules")).active());
        Map<?,?> rows=(Map<?,?>)get(activity,"pageCards");
        assertEquals(View.GONE,((View)rows.get("jm:12")).getVisibility());
        assertEquals(View.VISIBLE,((View)rows.get("jm:16")).getVisibility());
        assertNull(get(activity,"tagRun"));
    }
    @Test public void wholePageStopsWhenLeavingScreen()throws Exception{
        pause=true;fillPage();assertTrue(started.await(3,TimeUnit.SECONDS));
        screen.pause();resume.countDown();drain();
        assertEquals(Collections.singletonList("11"),calls);
        assertNull(get(activity,"tagRun"));
        screen.resume();
    }
    @Test public void wholePageFailureStopsAndOffersSmallRetry()throws Exception{
        failFirst=true;fillPage();drain();
        assertEquals(Collections.singletonList("11"),calls);
        assertNull(get(activity,"tagRun"));
        fill(5);drain();
        assertEquals(Arrays.asList("11","12","13","14","15","16"),calls);
    }
    @Test public void userActionOnlyFiveUnknownsPerTapAndNoCardRebind()throws Exception{
        drain();assertTrue(calls.isEmpty());
        Map<?,?> rows=(Map<?,?>)get(activity,"pageCards");
        Object first=rows.get("jm:11");
        fill(5);drain();
        assertEquals(Arrays.asList("11","12","13","14","15"),calls);
        assertSame(first,rows.get("jm:11"));
        assertTrue(JmNative.tagsKnown("jm:12"));
        assertFalse(JmNative.tagsKnown("jm:16"));
        fill(1);drain();assertEquals(6,calls.size());
        assertEquals("16",calls.get(5));
        assertTrue(JmNative.tagsKnown("jm:16"));
        assertNull(get(activity,"tagRun"));
    }
    @Test public void networkErrorStopsAndDoesNotStarveUntriedEntries()throws Exception{
        failFirst=true;fill(5);drain();
        assertEquals(Collections.singletonList("11"),calls);
        assertFalse(JmNative.tagsKnown("jm:11"));
        fill(5);drain();
        assertEquals(Arrays.asList("11","12","13","14","15","16"),calls);
        fill(1);drain();
        assertEquals("11",calls.get(6));assertTrue(JmNative.tagsKnown("jm:11"));
    }
    @Test public void userCanStopWithoutStartingAnotherFetch()throws Exception{
        pause=true;fill(5);
        assertTrue(started.await(3,TimeUnit.SECONDS));
        assertTrue(status.getText().toString().contains("停止"));
        assertTrue(status.performClick());resume.countDown();drain();
        assertEquals(Collections.singletonList("11"),calls);
        assertNull(get(activity,"tagRun"));
    }
    @Test public void allUnknownPageOffersBoundedFetchInsteadOfFalseEmptyState()throws Exception{
        menu().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        AlertDialog edit=ShadowAlertDialog.getLatestAlertDialog();
        ListView list=edit.getListView();
        assertEquals("topic:眼镜",list.getItemAtPosition(0));
        list.performItemClick(null,0,0);
        edit.getButton(AlertDialog.BUTTON_POSITIVE).performClick();drain();
        activity.turnPage(1,()->{});
        int token=(int)call(activity,"listBusy");
        call(activity,"finishPage",token,call(activity,"prepareRenderState",Arrays.asList("jm:12","jm:13"),"JM",2));
        android.view.ViewGroup empty=(android.view.ViewGroup)get(activity,"noTagResults");
        assertEquals(View.VISIBLE,empty.getVisibility());
        assertTrue(((TextView)empty.getChildAt(0)).getText().toString().contains("还没取到"));
        assertTrue(calls.isEmpty());
        assertTrue(empty.getChildAt(1).performClick());drain();
        assertEquals(Arrays.asList("12","13"),calls);
        assertEquals(View.GONE,empty.getVisibility());
        Map<?,?> rows=(Map<?,?>)get(activity,"pageCards");
        assertEquals(View.VISIBLE,((View)rows.get("jm:13")).getVisibility());
        assertEquals(View.GONE,((View)rows.get("jm:12")).getVisibility());
        activity.turnPage(-1,()->{});
        int back=(int)call(activity,"listBusy");
        call(activity,"finishPage",back,call(activity,"prepareRenderState",Collections.singletonList("jm:12"),"JM",2));
        android.view.ViewGroup noMatch=(android.view.ViewGroup)get(activity,"noTagResults");
        assertTrue(((TextView)noMatch.getChildAt(0)).getText().toString().contains("没有符合"));
        assertTrue(noMatch.getChildAt(1).performClick());
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());
    }
    @Test public void requiredTagSurvivesPagingAndPendingCannotBeAssumedToMatch()throws Exception{
        menu().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        AlertDialog edit=ShadowAlertDialog.getLatestAlertDialog();
        ListView list=edit.getListView();
        assertEquals("topic:眼镜",list.getItemAtPosition(0));list.performItemClick(null,0,0);
        edit.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        Map<?,?> rows=(Map<?,?>)get(activity,"pageCards");
        assertEquals(View.GONE,((View)rows.get("jm:11")).getVisibility());
        fill(5);drain();
        assertEquals(View.VISIBLE,((View)rows.get("jm:11")).getVisibility());
        assertEquals(View.GONE,((View)rows.get("jm:12")).getVisibility());
        activity.turnPage(1,()->{});
        int token=(int)call(activity,"listBusy");
        call(activity,"finishPage",token,call(activity,"prepareRenderState",Arrays.asList("jm:11","jm:12","jm:18"),"JM",2));
        assertEquals(View.VISIBLE,((View)rows.get("jm:11")).getVisibility());
        assertEquals(View.GONE,((View)rows.get("jm:12")).getVisibility());
        assertEquals(View.GONE,((View)rows.get("jm:18")).getVisibility());
        call(activity,"listBusy");
        assertFalse(((OnlineTagRules)get(activity,"tagRules")).active());
    }
}
