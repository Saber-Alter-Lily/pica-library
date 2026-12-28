package com.picalibrary.android;

import android.app.Instrumentation;
import android.content.*;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.gson.Gson;
import io.github.jukomu.jmcomic.api.client.JmClient;
import io.github.jukomu.jmcomic.api.model.JmAlbum;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.*;
import org.junit.runner.RunWith;
import org.picalibrary.sources.JmSource;
import static org.junit.Assert.*;

/** Runs only in the separate JM QA application, never a production or Dev app. */
@RunWith(AndroidJUnit4.class)
@androidx.test.filters.SdkSuppress(minSdkVersion=29)
public final class OnlineTagsDeviceTest {
    private final Instrumentation runner=InstrumentationRegistry.getInstrumentation();
    private final Context app=runner.getTargetContext();
    private final String pkg="com.picalibrary.android.jmqa";
    @Before public void checkVariant(){Assume.assumeTrue(pkg.equals(app.getPackageName()));}

    private Object call(Object owner,String name,Object...args){
        try{
            for(Method m:owner.getClass().getDeclaredMethods())if(m.getName().equals(name)&&m.getParameterCount()==args.length){
                m.setAccessible(true);return m.invoke(owner,args);
            }
            throw new AssertionError(name);
        }catch(Exception e){throw new AssertionError(name,e);}
    }
    private Object field(Object owner,String name){
        try{Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);}
        catch(Exception e){throw new AssertionError(name,e);}
    }
    // MuMu can report the underlying activity as the active accessibility window
    // while an AlertDialog is focused. Inspect only the test process's focused decor.
    private View locate(View v,String text,android.graphics.Rect bounds){
        if(!v.isShown())return null;
        if(v instanceof TextView&&((TextView)v).getText().toString().replaceAll("\\s+","").contains(text)
                &&v.getGlobalVisibleRect(bounds))return v;
        if(v instanceof android.view.ViewGroup){
            android.view.ViewGroup parent=(android.view.ViewGroup)v;
            for(int i=0;i<parent.getChildCount();i++){
                View found=locate(parent.getChildAt(i),text,bounds);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private android.graphics.Point node(String text){
        long end=SystemClock.uptimeMillis()+5000;
        String expected=text.replaceAll("\\s+","");
        AtomicReference<android.graphics.Point> target=new AtomicReference<>();
        do{
            runner.waitForIdleSync();
            runner.runOnMainSync(()->{
                for(View root:android.view.inspector.WindowInspector.getGlobalWindowViews()){
                    if(!root.hasWindowFocus()||!pkg.equals(root.getContext().getPackageName()))continue;
                    View hit=locate(root,expected,new android.graphics.Rect());
                    if(hit==null)continue;
                    int[] pos=new int[2]; hit.getLocationOnScreen(pos);
                    target.set(new android.graphics.Point(pos[0]+hit.getWidth()/2,pos[1]+hit.getHeight()/2));
                    return;
                }
            });
            if(target.get()!=null)return target.get();
            SystemClock.sleep(80);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Missing QA label: "+text);
    }
    private void tap(String label){
        SystemClock.sleep(280);
        android.graphics.Point at=node(label);
        long start=SystemClock.uptimeMillis();
        for(int action:new int[]{android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP}){
            android.view.MotionEvent event=android.view.MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,at.x,at.y,0);
            try{runner.sendPointerSync(event);}finally{event.recycle();}
            SystemClock.sleep(48);
        }
        runner.waitForIdleSync();
    }
    private void capture(String name)throws Exception{
        if(!"yes".equals(InstrumentationRegistry.getArguments().getString("qaEvidence")))return;
        SystemClock.sleep(420);
        runner.waitForIdleSync();
        runner.runOnMainSync(()->assertTrue(android.view.inspector.WindowInspector.getGlobalWindowViews()
                .stream().anyMatch(root->root.hasWindowFocus()&&pkg.equals(root.getContext().getPackageName()))));
        Bitmap bitmap=runner.getUiAutomation().takeScreenshot();
        File target=new File(app.getCacheDir(),"jm191-"+name+".png");
        try(FileOutputStream out=new FileOutputStream(target)){
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{bitmap.recycle();}
    }
    private void seed(String id,String label,boolean pending,String... tags)throws Exception{
        Map<String,Object> row=new HashMap<>(),meta=new HashMap<>();
        row.put("comicId","jm:"+id);row.put("providerId","jm");row.put("title",label);
        row.put("author","QA");row.put("tags",Arrays.asList(tags));row.put("providerMetadata",meta);
        meta.put("tagsAvailability",pending?"PENDING":"KNOWN");meta.put("rawTags",Arrays.asList(tags));
        Method retain=JmNative.class.getDeclaredMethod("retain",JmSource.class,Map.class);
        retain.setAccessible(true);retain.invoke(null,JmNative.source(),row);
    }
    @Test public void fullPageIsExplicitStoppableAndResumesOnlyUnknowns()throws Exception{
        JmNative.close();
        Set<String> requests=java.util.concurrent.ConcurrentHashMap.newKeySet();
        AtomicInteger count=new AtomicInteger();
        JmClient fake=(JmClient)Proxy.newProxyInstance(JmClient.class.getClassLoader(),new Class<?>[]{JmClient.class},(proxy,method,args)->{
            if("close".equals(method.getName()))return null;
            assertEquals("getAlbum",method.getName());
            String id=(String)args[0];count.incrementAndGet();requests.add(id);
            return new Gson().fromJson("{\"id\":\""+id+"\",\"title\":\"星图 "+id+"\",\"tags\":[\"glasses\",\"眼鏡\"]}",JmAlbum.class);
        });
        Field client=JmSource.class.getDeclaredField("client");client.setAccessible(true);
        client.set(JmNative.source(),fake);
        List<String> ids=new ArrayList<>();
        for(int i=100;i<180;i++){seed(""+i,"星图 "+i,true);ids.add("jm:"+i);}
        Intent route=new Intent(app,PicaBrowseActivity.class).putExtra("sourceMode","jm").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try(ActivityScenario<PicaBrowseActivity> screen=ActivityScenario.launch(route)){
            AtomicReference<PicaBrowseActivity> ref=new AtomicReference<>();
            screen.onActivity(ref::set);
            Object page=call(ref.get(),"prepareRenderState",ids,"JM · 1 / 1",1);
            screen.onActivity(v->call(v,"showIds",page,false));
            tap("本页标签");node("逐本补齐");node("补齐 5 本");capture("page");
            assertEquals(0,count.get());
            tap("逐本补齐");tap("停止");node("本页标签");SystemClock.sleep(500);
            int paused=count.get();assertTrue(paused>0&&paused<80);
            SystemClock.sleep(550);assertEquals(paused,count.get());
            tap("本页标签");tap("逐本补齐");
            long end=SystemClock.elapsedRealtime()+45000;
            while(field(ref.get(),"tagRun")!=null&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(160);
            node("本页标签");tap("本页标签");node("眼镜 · 80");
            assertEquals(80,count.get());assertEquals(80,requests.size());
            android.os.Bundle b=new android.os.Bundle();
            b.putString("stream","\nJM_SYNTH rows=80 auto=0 paused="+paused+" total=80 unique=80 normalizedCount=80\n");
            runner.sendStatus(0,b);
            tap("取消");
        }finally{JmNative.close();}
    }
    @Test public void fillFilterPageAndClear()throws Exception{
        JmNative.close();
        AtomicInteger loaded=new AtomicInteger();
        JmClient fake=(JmClient)Proxy.newProxyInstance(JmClient.class.getClassLoader(),new Class<?>[]{JmClient.class},(proxy,method,args)->{
            if("close".equals(method.getName()))return null;
            assertEquals("getAlbum",method.getName());
            assertEquals("13",args[0]);loaded.incrementAndGet();
            return new Gson().fromJson("{\"id\":\"13\",\"title\":\"图书馆的午后\",\"authors\":[\"QA\"],\"tags\":[\"glasses\",\"校園\"]}",JmAlbum.class);
        });
        Field client=JmSource.class.getDeclaredField("client");client.setAccessible(true);
        client.set(JmNative.source(),fake);
        seed("11","天文台的日常",false,"眼鏡","日常");
        seed("12","星空探险",false,"科幻");
        seed("13","图书馆的午后",true);
        seed("14","雪原小记",false,"日常");
        seed("15","傍晚的书架",false,"glasses");
        Intent route=new Intent(app,PicaBrowseActivity.class).putExtra("sourceMode","jm").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try(ActivityScenario<PicaBrowseActivity> screen=ActivityScenario.launch(route)){
            AtomicReference<PicaBrowseActivity> ref=new AtomicReference<>();
            screen.onActivity(ref::set);
            PicaBrowseActivity a=ref.get();
            Object page=call(a,"prepareRenderState",Arrays.asList("jm:11","jm:12","jm:13"),"JM · 1 / 2",2);
            screen.onActivity(v->call(v,"showIds",page,false));
            tap("本页标签");
            node("补齐 1 本");
            assertEquals(0,loaded.get());
            capture("menu");
            tap("补齐 1 本");
            node("本页标签");
            assertEquals(1,loaded.get());
            tap("本页标签");tap("连续筛选");
            tap("眼镜");node("必须有    眼镜");
            capture("rules");
            tap("应用");node("2 / 3");
            capture("result");
            Object next=call(a,"prepareRenderState",Arrays.asList("jm:14","jm:15"),"JM · 2 / 2",2);
            screen.onActivity(v->{
                v.turnPage(1,()->{});
                int token=(int)call(v,"listBusy");call(v,"finishPage",token,next);
            });
            node("1 / 2");
            screen.onActivity(v->{
                Map<?,?> rows=(Map<?,?>)field(v,"pageCards");
                assertEquals(View.GONE,((View)rows.get("jm:14")).getVisibility());
                assertEquals(View.VISIBLE,((View)rows.get("jm:15")).getVisibility());
            });
            tap("连续筛选");tap("清除连续筛选");
            node("雪原小记");assertEquals(1,loaded.get());
        }finally{JmNative.close();}
    }
}
