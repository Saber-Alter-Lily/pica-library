package com.picalibrary.android;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.*;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Explicit, offline MuMu fixture only. Capture the QA window, never the whole device screen. */
@RunWith(AndroidJUnit4.class)
@androidx.test.filters.SdkSuppress(minSdkVersion=29)
public class MashDressDeviceTest {
    private final Instrumentation runner=InstrumentationRegistry.getInstrumentation();
    private final Context app=runner.getTargetContext();
    private final List<Runnable> restore=new ArrayList<>();
    private SharedPreferences prefs(String file){return app.getSharedPreferences(file,Context.MODE_PRIVATE);}
    private void temporary(String file,String key,Object value){
        SharedPreferences p=prefs(file);
        Object before=p.getAll().get(key);
        restore.add(()->write(p,key,before));
        write(p,key,value);
    }
    private static void write(SharedPreferences p,String key,Object v){
        SharedPreferences.Editor e=p.edit();
        if(v==null)e.remove(key);
        else if(v instanceof Boolean)e.putBoolean(key,(Boolean)v);
        else if(v instanceof Long)e.putLong(key,(Long)v);
        else if(v instanceof Integer)e.putInt(key,(Integer)v);
        else e.putString(key,(String)v);
        e.apply();
    }
    private void fixtureOnly(){
        assertTrue("Only the four-book QA fixture is allowed",ThemePackStore.activeId(app).isEmpty()
                &&!BridgeStore.paired(app)&&!RemoteConfigStore.load(app).configured()
                &&!PicaClient.available(app)&&!EhClient.accountAvailable(app)
                &&ReaderRoundLedger.get(app).following().isEmpty());
        UnifiedCatalogStore.Snapshot s=UnifiedCatalogStore.load(app);
        assertEquals(4,s.byId.size());
        for(UnifiedCatalogStore.Entry item:s.entries()){
            assertTrue(item.id.startsWith("qatest"));
            assertTrue(item.ehCoverUrl.isEmpty()&&item.picaCoverUrl.isEmpty());
        }
        for(BridgeClient.ComicItem item:FavoriteCacheStore.load(app).items)assertTrue(s.byId.containsKey(item.id));
        EhFavoriteStore.Snapshot eh=EhFavoriteStore.load(app);
        assertTrue(eh.localIds.isEmpty()&&eh.remoteIds.isEmpty());
        for(PhoneDownloadStore.Comic item:PhoneDownloadStore.load(app).comics.values())assertTrue(s.byId.containsKey(item.id));
        for(ShelfStore.Shelf shelf:ShelfStore.load(app).shelves)
            for(ShelfStore.Item item:shelf.items)if(item.active())assertTrue(s.byId.containsKey(item.comicId));
    }
    private void save(String name,Bitmap bitmap)throws IOException{
        try(FileOutputStream stream=new FileOutputStream(new File(app.getCacheDir(),"dress197-"+name+".png"))){
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));
        }finally{bitmap.recycle();}
    }
    private <T extends Activity> void capture(ActivityScenario<T> screen,String name)throws Exception{
        runner.waitForIdleSync();
        SystemClock.sleep(500);
        AtomicReference<Bitmap> result=new AtomicReference<>();
        CountDownLatch done=new CountDownLatch(1);
        AtomicInteger status=new AtomicInteger(-1);
        screen.onActivity(activity->{
            assertTrue(activity.hasWindowFocus());
            Window window=activity.getWindow();
            View decor=window.getDecorView();
            Bitmap out=Bitmap.createBitmap(decor.getWidth(),decor.getHeight(),Bitmap.Config.ARGB_8888);
            result.set(out);
            PixelCopy.request(window,out,n->{status.set(n);done.countDown();},new Handler(Looper.getMainLooper()));
        });
        assertTrue(done.await(5,TimeUnit.SECONDS));
        assertEquals(PixelCopy.SUCCESS,status.get());
        save(name,result.get());
    }
    private void library(String which,boolean dark,boolean quiet)throws Exception{
        fixtureOnly();
        temporary("appearance-v1","mode",dark?"dark":"light");
        temporary("jm-mash-v1","quiet",quiet);
        try(ActivityScenario<HomeActivity> screen=ActivityScenario.launch(HomeActivity.class)){
            runner.waitForIdleSync();
            screen.onActivity(a->{
                View root=a.getWindow().getDecorView();
                assertEquals(dark,Ui.dark());
                assertTrue(MashTheme.active(a));
                assertEquals(!quiet,MashTheme.illustrated(a));
                TextView title=root.findViewWithTag("library-heading");
                assertNotNull(title);
                assertEquals("我的书库",title.getText().toString());
                assertNull(root.findViewWithTag("mash-archive"));
                assertNotNull(root.findViewWithTag("library-search"));
            });
            capture(screen,which);
            if("day".equals(which)){
                screen.onActivity(a->{
                    View filter=a.getWindow().getDecorView().findViewWithTag(AndroidOnboarding.FILTER);
                    assertTrue(filter.isShown()&&filter.performClick());
                });
                runner.waitForIdleSync();
                // Optional separate navigation lifecycle probe (v196), independent of the pack flow.
                if("yes".equals(InstrumentationRegistry.getArguments().getString("qaNavigation"))){
                    for(int id:new int[]{1,2,3,0}){
                        screen.onActivity(a->{
                            Button b=a.getWindow().getDecorView().findViewWithTag("pica-tour-nav-"+id);
                            assertTrue(b.isShown()&&b.performClick());
                        });
                        runner.waitForIdleSync();SystemClock.sleep(400);
                        screen.onActivity(a->{
                            Button b=a.getWindow().getDecorView().findViewWithTag("pica-tour-nav-"+id);
                            assertTrue(b.isShown()&&b.isSelected());
                            assertTrue(b.getCompoundDrawables()[1] instanceof ChaldeaArt);
                        });
                        if(id!=0)capture(screen,"tab"+id);
                    }
                    capture(screen,"returned");
                    screen.onActivity(Activity::finish);
                    runner.waitForIdleSync();
                    SystemClock.sleep(800);
                    assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED,screen.getState());
                }
                SystemClock.sleep(400);
                runner.runOnMainSync(()->{
                    for(View v:WindowInspector.getGlobalWindowViews()){
                        if(!app.getPackageName().equals(v.getContext().getPackageName())||!v.hasWindowFocus())continue;
                        Button cancel=v.findViewById(android.R.id.button2);
                        if(cancel!=null&&cancel.isShown()){
                            assertNotNull(v.findViewById(android.R.id.button1));
                            assertTrue(cancel.performClick());return;
                        }
                    }
                    fail("Library filter did not open");
                });
                runner.waitForIdleSync();

            }
        }
    }
    // Capture the actual empty bookmark dialog, without opening a book or writing a mark.
    private Bitmap emptyBookmark(){
        for(View root:WindowInspector.getGlobalWindowViews()){
            if(!app.getPackageName().equals(root.getContext().getPackageName())||!root.hasWindowFocus())continue;
            View note=root.findViewWithTag("mash-note");
            if(note==null||!note.isShown())continue;
            Bitmap image=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(image));
            return image;
        }
        throw new AssertionError("Empty bookmark dialog missing");
    }
    @Test public void inspectReadingTheme()throws Exception{
        Assume.assumeTrue("com.picalibrary.android.jmqa".equals(app.getPackageName()));
        Assume.assumeTrue("yes".equals(InstrumentationRegistry.getArguments().getString("qaDress")));
        fixtureOnly();
        assertEquals("zh-CN",LocaleStore.language(app));
        try{
            temporary("pica-onboarding-v1","autoShow",false);
            temporary("alpha81-ui","libraryRefreshed",true);
            temporary("updater-v1","latestVersionCode",-1);
            temporary("updater-v1","lastAutoCheckAt",System.currentTimeMillis());
            temporary("jm-mash-v1","enabled",true);
            temporary("jm-mash-v1","quiet",false);
            try(FileOutputStream file=new FileOutputStream(new File(app.getCacheDir(),"creator197.zip"))){
                ThemeCreator.kit(app,"请先询问我想要的主题、色彩和四个导航图标，再根据我的回答制作装扮包。",file);
            }
            try(ActivityScenario<ThemePackActivity> packs=ActivityScenario.launch(ThemePackActivity.class)){
                capture(packs,"packs");
                packs.onActivity(a->{
                    assertTrue(a.getWindow().getDecorView().findViewWithTag("mash-toggle").performClick());
                    assertFalse(MashTheme.active(a));
                });
                capture(packs,"off");
                packs.onActivity(a->{
                    assertTrue(a.getWindow().getDecorView().findViewWithTag("mash-toggle").performClick());
                    assertTrue(MashTheme.active(a));
                });
            }
            library("day",false,false);
            library("night",true,false);
            library("quiet",false,true);
            temporary("jm-mash-v1","quiet",false);
            try(ActivityScenario<AppearanceActivity> screen=ActivityScenario.launch(AppearanceActivity.class)){
                screen.onActivity(a->assertNull(a.getWindow().getDecorView().findViewWithTag("mash-toggle")));
                capture(screen,"preview");
                AtomicReference<Bitmap> sample=new AtomicReference<>();
                screen.onActivity(a->ReadingBookmarkSheet.show(a,"qatest:dress196-empty",mark->fail(),null,null,null));
                runner.waitForIdleSync();SystemClock.sleep(450);
                runner.runOnMainSync(()->sample.set(emptyBookmark()));
                save("bookmark-sample",sample.get());
                runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                runner.waitForIdleSync();
                screen.onActivity(a->{
                    LinearLayout stack=new LinearLayout(a);stack.setOrientation(LinearLayout.VERTICAL);
                    stack.setGravity(Gravity.CENTER);stack.setBackgroundColor(Ui.BG);
                    a.setContentView(stack);
                    for(int i=0;i<4;i++){
                        LinearLayout nav=ShellNavigation.build(a,i);
                        for(int j=0;j<4;j++){
                            Button b=(Button)nav.getChildAt(j);
                            assertEquals(i==j,b.isSelected());assertTrue(b.hasOnClickListeners());
                            assertTrue(b.getCompoundDrawables()[1] instanceof ChaldeaArt);
                        }
                        stack.addView(nav,new LinearLayout.LayoutParams(-1,-2));Ui.gap(stack,a,16);
                    }
                    View busy=ChaldeaArt.busy(a);busy.setTag("busy");
                    busy.setVisibility(View.GONE);stack.addView(busy,new LinearLayout.LayoutParams(-1,-2));
                    busy.setVisibility(View.VISIBLE);
                    assertFalse(busy.findViewWithTag("chaldea-fou").isShown());
                });
                capture(screen,"controls");
                screen.onActivity(a->{
                    View busy=a.getWindow().getDecorView().findViewWithTag("busy");
                    assertTrue(busy.findViewWithTag("chaldea-fou").isShown());
                    busy.setVisibility(View.GONE);
                    assertFalse(busy.findViewWithTag("chaldea-fou").isShown());
                });
            }
        }finally{
            Collections.reverse(restore);
            for(Runnable reset:restore)reset.run();
            runner.runOnMainSync(()->Ui.applyTheme(app));
        }
        Bundle evidence=new Bundle();
        evidence.putString("stream","\nDRESS_QA day night quiet preview noBanner filterOpened bookmarkDialog fourTabs delayedFou optInOnly\n");
        runner.sendStatus(0,evidence);
    }
}
