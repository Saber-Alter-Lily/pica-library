package com.picalibrary.android;

import android.app.AlertDialog;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static com.picalibrary.android.DetailPagingUiTest.call;
import static com.picalibrary.android.DetailPagingUiTest.get;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN")
public final class JmPageTagsTest {
    private static void retain(String id,boolean known,String... tags)throws Exception{
        Map<String,Object> row=new HashMap<>(),meta=new HashMap<>();
        row.put("comicId",id);row.put("providerId","jm");row.put("title","QA "+id);
        row.put("authors",Arrays.asList("QA1","QA2"));row.put("author","QA1 / QA2");
        row.put("categories",Collections.singletonList("QA"));
        row.put("tags",Arrays.asList(tags));row.put("providerMetadata",meta);
        meta.put("metadataCompleteness",known?"DETAIL":"SUMMARY");
        meta.put("tagsAvailability",known?"KNOWN":"PENDING");meta.put("rawTags",Arrays.asList(tags));
        Method retain=JmNative.class.getDeclaredMethod("retain",org.picalibrary.sources.JmSource.class,Map.class);
        retain.setAccessible(true);retain.invoke(null,JmNative.source(),row);
    }
    private static ActivityController<PicaBrowseActivity> start(){
        Intent intent=new Intent(RuntimeEnvironment.getApplication(),PicaBrowseActivity.class).putExtra("sourceMode","jm");
        return Robolectric.buildActivity(PicaBrowseActivity.class,intent).setup();
    }
    private static Object state(PicaBrowseActivity a,String... ids)throws Exception{
        return call(a,"prepareRenderState",Arrays.asList(ids),"JM",2);
    }
    private static ListView menu(TextView status){
        assertTrue(status.performClick());
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());return dialog.getListView();
    }
    private static int index(ListView list,String name){
        for(int i=0;i<list.getCount();i++)if(name.equals(list.getItemAtPosition(i).toString()))return i;
        return -1;
    }
    private static void select(ListView list,String name){
        int pos=index(list,name);assertTrue(name,pos>=0);
        assertTrue(list.performItemClick(null,pos,list.getItemIdAtPosition(pos)));
    }
    @Test public void detailSearchUsesOnlyOriginalTermsAndRemainsInsideCurrentJmSession()throws Exception{
        JmNative.close();
        try(ActivityController<PicaBrowseActivity> controller=start()){
            retain("jm:17",true,"校園","glasses");
            JmNative.bridgeTags(RuntimeEnvironment.getApplication(),Collections.singletonList("jm:17"));
            UnifiedComicDetailActivity detail=Robolectric.buildActivity(UnifiedComicDetailActivity.class).get();
            Ui.applyWindow(detail);
            DetailPagingUiTest.put(detail,"entry",JmNative.entry("jm:17"));
            PicaBrowseActivity browse=controller.get();
            TextView author=new TextView(detail);
            call(detail,"bindJmLookup",author,true);
            select(menu(author),"QA2");
            Intent request=org.robolectric.Shadows.shadowOf(detail).getNextStartedActivity();
            assertEquals(PicaBrowseActivity.class.getName(),request.getComponent().getClassName());
            assertEquals("jm",request.getStringExtra("sourceMode"));
            assertEquals(true,call(browse,"applyJmLookup",request));
            assertEquals("QA2",((TextView)get(browse,"search")).getText().toString());
            assertEquals("AUTHOR",((JmDiscovery)get(browse,"jmSearch")).target.name());
            TextView tags=new TextView(detail);tags.setText("校园 · 眼镜");
            call(detail,"bindJmLookup",tags,false);
            ListView list=menu(tags);
            assertEquals(2,list.getCount());assertEquals(-1,index(list,"校园"));
            select(list,"校園");
            request=org.robolectric.Shadows.shadowOf(detail).getNextStartedActivity();
            assertEquals(true,call(browse,"applyJmLookup",request));
            assertEquals("校園",((TextView)get(browse,"search")).getText().toString());
            assertEquals("TAG",((JmDiscovery)get(browse,"jmSearch")).target.name());
            assertEquals(false,call(browse,"applyJmLookup",new Intent(request).putExtra("jmTerm","校园")));
            DetailPagingUiTest.put(browse,"sourceMode","eh");
            assertEquals(false,call(browse,"applyJmLookup",request));
            DetailPagingUiTest.put(browse,"sourceMode","jm");
            list=menu(tags);JmNative.close();select(list,"glasses");
            assertNull(org.robolectric.Shadows.shadowOf(detail).getNextStartedActivity());
            assertEquals(false,call(browse,"applyJmLookup",request));
            retain("jm:17",false);
            call(detail,"bindJmLookup",tags,false);assertFalse(tags.isClickable());
        }finally{JmNative.close();}
    }
    @Test public void canonicalTagsFilterExistingCardsAndDetailReplacesPending()throws Exception{
        JmNative.close();
        try(ActivityController<PicaBrowseActivity> controller=start()){
            PicaBrowseActivity a=controller.get();
            retain("jm:17",true,"glasses","眼鏡");retain("jm:18",true,"眼镜");retain("jm:19",false);
            call(a,"showIds",state(a,"jm:17","jm:18","jm:19"),false);
            ViewGroup rows=(ViewGroup)get(a,"results");TextView status=(TextView)get(a,"status");
            View first=rows.getChildAt(0),third=rows.getChildAt(2);
            Object generation=get(a,"generation");
            ListView list=menu(status);
            assertEquals(3,list.getCount());assertTrue(index(list,"分类 · QA · 3")>=0);
            select(list,"眼镜 · 2");
            assertEquals(View.VISIBLE,first.getVisibility());assertEquals(View.VISIBLE,rows.getChildAt(1).getVisibility());
            assertEquals(View.GONE,third.getVisibility());assertTrue(status.getText().toString().endsWith("×"));
            assertTrue(status.performClick());assertEquals(View.VISIBLE,third.getVisibility());
            select(menu(status),"标签待补全 · 1");assertEquals(View.GONE,first.getVisibility());
            assertTrue(third.performClick());controller.pause();retain("jm:19",true,"glasses");controller.resume();
            assertSame(first,rows.getChildAt(0));assertSame(third,rows.getChildAt(2));
            assertEquals(View.VISIBLE,first.getVisibility());assertEquals(generation,get(a,"generation"));
            list=menu(status);assertEquals(-1,index(list,"标签待补全 · 1"));
            select(list,"眼镜 · 3");assertEquals(View.VISIBLE,third.getVisibility());
        }finally{JmNative.close();}
    }
    @Test public void pageChangeDoesNotCarryFilterAndAnExpiredDialogCannotRevealResults()throws Exception{
        JmNative.close();
        try(ActivityController<PicaBrowseActivity> controller=start()){
            PicaBrowseActivity a=controller.get();
            retain("jm:17",true,"glasses");retain("jm:18",false);retain("jm:19",true,"cosplay");
            call(a,"showIds",state(a,"jm:17","jm:18"),false);
            ViewGroup rows=(ViewGroup)get(a,"results");TextView status=(TextView)get(a,"status");
            select(menu(status),"眼镜 · 1");
            a.turnPage(1,()->{});call(a,"finishPage",call(a,"listBusy"),state(a,"jm:19","jm:18"));
            assertEquals(2,get(a,"shownPage"));assertEquals(View.VISIBLE,rows.getChildAt(1).getVisibility());
            ListView list=menu(status);assertEquals(-1,index(list,"眼镜 · 1"));select(list,"角色扮演 · 1");
            a.turnPage(-1,()->{});call(a,"finishPage",call(a,"listBusy"),state(a,"jm:17","jm:18"));
            assertEquals(1,get(a,"shownPage"));assertEquals(View.VISIBLE,rows.getChildAt(1).getVisibility());
            list=menu(status);JmNative.close();select(list,"眼镜 · 1");assertEquals(0,rows.getChildCount());
        }finally{JmNative.close();}
    }
}
