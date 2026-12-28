package com.picalibrary.android;
import android.app.Application;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import androidx.core.graphics.ColorUtils;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w360dp-h720dp")
public class MashThemeTest {
    @Test public void creatorKitDoesNotApplyOrInstall()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        assertFalse(MashTheme.active(c));
        String key=ThemeStore.effectiveKey(c);
        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
        ThemeCreator.kit(c,"rainy night",bytes);
        java.util.Map<String,String> files=new java.util.HashMap<>();
        try(var z=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray()))){
            java.util.zip.ZipEntry e;
            while((e=z.getNextEntry())!=null)files.put(e.getName(),new String(z.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
        }
        assertEquals("rainy night",files.get("01_THEME_REQUEST.txt"));
        assertTrue(files.get("02_FIXED_AI_PROMPT.md").contains("nav-connect-selected.webp"));
        assertEquals("nav-connect",ThemePackStore.navBase(3));
        try{ThemePackStore.inspect(c,bytes.toByteArray());fail();}catch(IllegalArgumentException expected){}
        bytes.reset();
        try(var z=new java.util.zip.ZipOutputStream(bytes)){
            for(String k:files.keySet())if(k.startsWith("template/"))
                ThemeCreator.put(z,k.substring(9),files.get(k).replace("replace-with-stable-theme-id","rain-qa"));
        }
        assertEquals("rain-qa",ThemePackStore.inspect(c,bytes.toByteArray()).id);
        assertFalse(new java.io.File(c.getFilesDir(),"theme-packs-v1/rain-qa").exists());
        assertEquals(key,ThemeStore.effectiveKey(c));
        assertFalse(MashTheme.active(c));
    }
    @Test public void compactLibraryAndBookmarkUseSameOptOut(){
        Context c=RuntimeEnvironment.getApplication();
        org.junit.Assume.assumeTrue(MashTheme.available(c));
        android.content.SharedPreferences prefs=c.getSharedPreferences("jm-mash-v1",0);
        prefs.edit().putBoolean("enabled",true).putBoolean("quiet",false).apply();
        for(boolean quiet:new boolean[]{false,true}){
            prefs.edit().putBoolean("quiet",quiet).apply();
            LinearLayout row=new LinearLayout(c);
            android.widget.Button history=new android.widget.Button(c);
            row.addView(history);
            android.widget.TextView title=new android.widget.TextView(c);
            title.setText("我的书库");
            MashTheme.library(title,row,Ui.dp(c,360));
            assertNull(history.getCompoundDrawablesRelative()[0]);
            LinearLayout empty=new LinearLayout(c);
            MashTheme.bookmarkEmpty(empty);
            assertEquals(quiet,empty.findViewWithTag("mash-note")==null);
            android.widget.EditText input=new android.widget.EditText(c);
            MashDesk.search(input);
            assertNotNull(input.getCompoundDrawablesRelative()[0]);
            android.widget.TextView pages=new android.widget.TextView(c);
            MashDesk.pages(pages,1,3);
            assertNotNull(pages.getBackground());
            MashDesk.pages(pages,0,1);
            assertNull(pages.getBackground());
        }
        prefs.edit().putBoolean("enabled",false).apply();
        android.widget.EditText plain=new android.widget.EditText(c);
        MashDesk.search(plain);
        assertNull(plain.getCompoundDrawablesRelative()[0]);
    }
    @Test public void switchAndQuietModePreservePreviousPalette(){
        Context c=RuntimeEnvironment.getApplication();
        org.junit.Assume.assumeTrue(MashTheme.available(c));
        c.getSharedPreferences("qa-tide-v1",0).edit().putInt("ink",2).putInt("base",1).apply();
        String saved=ThemeStore.effectiveKey(c);
        try(org.robolectric.android.controller.ActivityController<ThemePackActivity> holder=Robolectric.buildActivity(ThemePackActivity.class).setup()){
            ThemePackActivity a=holder.get();
            View root=a.getWindow().getDecorView();
            assertFalse(MashTheme.active(c));
            assertTrue(root.findViewWithTag("mash-toggle").performClick());
            assertTrue(MashTheme.illustrated(c));
            assertFalse(TideTheme.active(c));
            assertNotEquals(saved,ThemeStore.effectiveKey(c));
            LinearLayout panel=new LinearLayout(a);
            MashTheme.empty(panel);
            assertNotNull(panel.findViewWithTag("mash-fou"));
            String full=ThemeStore.effectiveKey(c);
            root.findViewWithTag("mash-art").performClick();
            assertNotEquals(full,ThemeStore.effectiveKey(c));
            assertTrue(MashTheme.active(c));assertFalse(MashTheme.illustrated(c));
            panel.removeAllViews();MashTheme.empty(panel);assertEquals(0,panel.getChildCount());
            root.findViewWithTag("mash-toggle").performClick();
            assertEquals(saved,ThemeStore.effectiveKey(c));assertTrue(TideTheme.active(c));
            assertEquals(2,TideTheme.choice(c));assertEquals(1,TideTheme.base(c));
        }
    }
    @Test public void readableDayAndNight(){
        Context c=RuntimeEnvironment.getApplication();
        org.junit.Assume.assumeTrue(MashTheme.available(c));
        c.getSharedPreferences("jm-mash-v1",0).edit().putBoolean("enabled",true).apply();
        for(boolean night:new boolean[]{false,true}){
            MashTheme.apply(c,night);
            assertEquals(night?0xffe5c3f7:0xff614781,Ui.PRIMARY);
            for(int ink:new int[]{Ui.PRIMARY,Ui.TEXT,Ui.MUTED})
                for(int surface:new int[]{Ui.ACTION,Ui.NAV,Ui.BG,Ui.SURFACE,Ui.PRIMARY_SOFT})
                    assertTrue(ColorUtils.calculateContrast(ink,surface)>=4.5);
            assertEquals(Ui.dp(c,20),MashGlyph.thumb(c).getIntrinsicWidth());
        }
    }
}
