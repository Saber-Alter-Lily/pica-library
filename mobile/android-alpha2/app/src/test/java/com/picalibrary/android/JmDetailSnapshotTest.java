package com.picalibrary.android;

import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import com.google.gson.Gson;
import io.github.jukomu.jmcomic.api.client.JmClient;
import io.github.jukomu.jmcomic.api.model.JmAlbum;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.picalibrary.sources.JmSource;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static com.picalibrary.android.DetailPagingUiTest.get;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN")
public final class JmDetailSnapshotTest {
    private static TextView matching(View view,String label){
        if(view instanceof TextView&&((TextView)view).getText().toString().contains(label))return (TextView)view;
        if(view instanceof ViewGroup){
            ViewGroup parent=(ViewGroup)view;
            for(int i=0;i<parent.getChildCount();i++){
                TextView match=matching(parent.getChildAt(i),label);
                if(match!=null)return match;
            }
        }
        return null;
    }
    private static TextView awaitVisible(UnifiedComicDetailActivity detail,String field,String text)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
        do {
            shadowOf(Looper.getMainLooper()).idle();
            TextView action=(TextView)get(detail,field);
            if(action!=null&&action.getVisibility()==View.VISIBLE&&action.isEnabled()
                    &&action.getText().toString().contains(text))return action;
            Thread.sleep(10);
        }while(System.nanoTime()<end);
        throw new AssertionError("Not ready: "+field+" "+text);
    }
    @Test public void malformedDirectoryKeepsTagsThenOneTapRetriesAndReaderReusesAlbum()throws Exception{
        JmNative.close();
        AtomicInteger requests=new AtomicInteger();
        JmClient fake=(JmClient)Proxy.newProxyInstance(JmClient.class.getClassLoader(),new Class<?>[]{JmClient.class},(proxy,method,args)->{
            if(!method.getName().equals("getAlbum"))throw new AssertionError(method.getName());
            assertEquals("17",args[0]);
            String chapter=requests.incrementAndGet()==1?"invalid":"42";
            return new Gson().fromJson("{\"id\":\"17\",\"title\":\"Fixture\",\"authors\":[\"QA Writer\"],"
                +"\"tags\":[\"glasses\"],\"photoMetas\":[{\"id\":\""+chapter+"\",\"title\":\"One\",\"sortOrder\":1}]}",JmAlbum.class);
        });
        Field sdk=JmSource.class.getDeclaredField("client");
        sdk.setAccessible(true);sdk.set(JmNative.source(),fake);
        Intent intent=new Intent(RuntimeEnvironment.getApplication(),UnifiedComicDetailActivity.class)
                .putExtra("comicId","jm:17").putExtra("title","Fixture");
        try(ActivityController<UnifiedComicDetailActivity> controller=Robolectric.buildActivity(UnifiedComicDetailActivity.class,intent).setup()){
            UnifiedComicDetailActivity detail=controller.get();
            TextView retry=awaitVisible(detail,"sourceDetails","重试目录");
            View root=detail.getWindow().getDecorView();
            assertTrue(matching(root,"QA Writer").isClickable());
            assertTrue(matching(root,"眼镜").isClickable());
            assertEquals(1,requests.get());assertTrue(retry.performClick());assertFalse(retry.isEnabled());
            awaitVisible(detail,"primaryRead","");
            JmReaderSource reader=new JmReaderSource(detail);
            assertEquals("jm-chapter:42",reader.chapters("jm:17").get(0).id);
            assertEquals(2,requests.get());
            JmNative.close();
            assertThrows(IllegalStateException.class,()->reader.chapters("jm:17"));
        }finally{JmNative.close();}
    }
}
