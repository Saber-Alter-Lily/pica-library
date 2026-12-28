package com.picalibrary.android;

import android.app.AlertDialog;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import io.github.jukomu.jmcomic.api.client.JmClient;
import io.github.jukomu.jmcomic.api.model.JmSearchPage;
import io.github.jukomu.jmcomic.api.model.SearchQuery;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.picalibrary.sources.JmSource;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static com.picalibrary.android.DetailPagingUiTest.call;
import static com.picalibrary.android.DetailPagingUiTest.get;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN")
@LooperMode(LooperMode.Mode.PAUSED)
public final class JmFilterRetryTest {
    private static void retain(String id,String tag)throws Exception{
        Map<String,Object> row=new HashMap<>(),meta=new HashMap<>();
        row.put("comicId",id);row.put("providerId","jm");row.put("title","QA "+id);
        row.put("tags",Collections.singletonList(tag));row.put("providerMetadata",meta);
        meta.put("metadataCompleteness","DETAIL");meta.put("tagsAvailability","KNOWN");
        meta.put("rawTags",row.get("tags"));
        Method save=JmNative.class.getDeclaredMethod("retain",JmSource.class,Map.class);
        save.setAccessible(true);save.invoke(null,JmNative.source(),row);
    }
    private static void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private static void drain(PicaBrowseActivity screen)throws Exception{
        ((ExecutorService)get(screen,"worker")).submit(()->{}).get(8,TimeUnit.SECONDS);
        idle();
    }
    private static void choose(ListView list,String choice){
        for(int i=0;i<list.getCount();i++)if(choice.equals(list.getItemAtPosition(i))){
            assertTrue(list.performItemClick(null,i,list.getItemIdAtPosition(i)));return;
        }
        fail("Missing option: "+choice);
    }
    private static void cycleGlasses(TextView status,boolean editing){
        assertTrue(status.isClickable());
        assertTrue(status.performClick());
        AlertDialog menu=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(menu.isShowing());
        if(editing)choose(menu.getListView(),"修改连续筛选");
        else assertTrue(menu.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        idle();
        AlertDialog editor=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(editor.isShowing());
        choose(editor.getListView(),"topic:眼镜");
        assertTrue(editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        idle();
    }
    @Test public void pageFailureKeepsCurrentFilterEditableAndRetryStillTargetsSecondPage()throws Exception{
        JmNative.close();
        List<Integer> requests=new CopyOnWriteArrayList<>();
        JmClient fake=(JmClient)Proxy.newProxyInstance(JmClient.class.getClassLoader(),new Class<?>[]{JmClient.class},(proxy,method,args)->{
            if("close".equals(method.getName()))return null;
            if(!"getCategories".equals(method.getName())&&!"search".equals(method.getName()))
                throw new AssertionError(method.getName());
            int page=((SearchQuery)args[0]).getPage();
            requests.add(page);
            if(requests.size()==1)throw new IllegalStateException("offline");
            return new JmSearchPage(page,30,3,Collections.emptyList());
        });
        Field sdk=JmSource.class.getDeclaredField("client");
        sdk.setAccessible(true);sdk.set(JmNative.source(),fake);
        Intent intent=new Intent(RuntimeEnvironment.getApplication(),PicaBrowseActivity.class).putExtra("sourceMode","jm");
        try(ActivityController<PicaBrowseActivity> ctrl=Robolectric.buildActivity(PicaBrowseActivity.class,intent).setup()){
            PicaBrowseActivity a=ctrl.get();
            retain("jm:17","glasses");retain("jm:18","cosplay");
            Object firstPage=call(a,"prepareRenderState",Arrays.asList("jm:17","jm:18"),"JM",2);
            call(a,"showIds",firstPage,false);
            ViewGroup rows=(ViewGroup)get(a,"results");
            View first=rows.getChildAt(0),second=rows.getChildAt(1);
            TextView status=(TextView)get(a,"status");
            Button retry=(Button)get(a,"retry");
            cycleGlasses(status,false); // unrestricted -> required
            assertEquals(View.VISIBLE,first.getVisibility());
            assertEquals(View.GONE,second.getVisibility());
            ViewGroup nav=(ViewGroup)rows.getChildAt(rows.getChildCount()-1);
            assertTrue(nav.getChildAt(nav.getChildCount()-1).performClick());
            drain(a);
            assertEquals(Collections.singletonList(2),requests);
            assertEquals(1,get(a,"shownPage"));assertEquals(1,get(a,"page"));
            assertSame(first,rows.getChildAt(0));assertSame(second,rows.getChildAt(1));
            assertEquals(View.VISIBLE,first.getVisibility());
            assertEquals(View.GONE,second.getVisibility());
            assertEquals(View.VISIBLE,retry.getVisibility());
            assertTrue(retry.getText().toString().contains("2"));
            assertEquals(View.VISIBLE,status.getVisibility());
            assertTrue(status.getText().toString().contains("连续筛选"));
            cycleGlasses(status,true); // required -> excluded, on the same retained cards
            assertEquals(View.GONE,first.getVisibility());
            assertEquals(View.VISIBLE,second.getVisibility());
            assertEquals(View.VISIBLE,retry.getVisibility());
            assertTrue(retry.performClick());
            drain(a);
            assertEquals(Arrays.asList(2,2),requests);
            assertEquals(2,get(a,"shownPage"));
            assertEquals(View.GONE,retry.getVisibility());
            assertTrue(((OnlineTagRules)get(a,"tagRules")).active());
        }finally{JmNative.close();}
    }
}
