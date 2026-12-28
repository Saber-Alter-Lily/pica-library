package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.os.Looper;
import android.widget.ListView;
import android.widget.TextView;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w320dp-h640dp")
public class OnlineTagRulesTest {
    private final OnlineTagRules rules=new OnlineTagRules();
    private final CrossSourceTags tags=new CrossSourceTags(null);
    private ActivityController<Activity> controller;
    private int applied;
    @Before public void setup(){
        controller=Robolectric.buildActivity(Activity.class).setup();
        group("topic:first","A","one","two","three");
        group("topic:second","B","two","three");
        group("topic:third","C","three");
        group("eh:artist:first","A","other");
        group("category:qa","QA","one");
        group("pending","pending","four");
    }
    @After public void close(){controller.close();}
    private void group(String key,String name,String... ids){
        CrossSourceTags.Group group=new CrossSourceTags.Group(key,name);
        Collections.addAll(group.ids,ids);
        tags.groups.put(key,group);
    }
    private AlertDialog edit(CrossSourceTags page){
        rules.edit(controller.get(),page,()->applied++);
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(d.isShowing());
        return d;
    }
    private static void tap(AlertDialog d,String key){
        ListView list=d.getListView();
        for(int i=0;i<list.getCount();i++)if(key.equals(list.getItemAtPosition(i))){
            assertTrue(list.performItemClick(null,i,i));
            assertTrue(d.isShowing());
            return;
        }
        fail("No rule for "+key);
    }
    private static void click(AlertDialog d,int which){
        assertTrue(d.getButton(which).performClick());
        // AlertDialog posts its listener and dismissal to the main thread.
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private static void apply(AlertDialog d){click(d,AlertDialog.BUTTON_POSITIVE);}
    @Test public void combineRequiredKeysExcludeAnyAndRejectPending(){
        assertTrue(rules.matches("one",tags,true));
        AlertDialog d=edit(tags);
        assertEquals(4,d.getListView().getCount());
        tap(d,"topic:first");tap(d,"topic:second");tap(d,"topic:third");tap(d,"topic:third");
        assertFalse(rules.active());
        apply(d);
        assertEquals(1,applied);
        assertEquals(3,rules.size());
        assertFalse(rules.matches("one",tags,false));
        assertTrue(rules.matches("two",tags,false));
        assertFalse(rules.matches("three",tags,false));
        assertFalse(rules.matches("two",tags,true));
    }
    @Test public void matchesByKeyNotLabelAndMissingRulesRemainEditable(){
        AlertDialog d=edit(tags);tap(d,"topic:first");apply(d);
        assertFalse(rules.matches("other",tags,false));
        CrossSourceTags page=new CrossSourceTags(null);
        assertFalse(rules.matches("other",page,false));
        d=edit(page);
        assertEquals("topic:first",d.getListView().getItemAtPosition(0));
        tap(d,"topic:first");apply(d);
        assertTrue(rules.matches("other",page,false));
        assertFalse(rules.matches("other",page,true));
        assertFalse(rules.matches("one",tags,false));
        d=edit(page);tap(d,"topic:first");apply(d);
        assertFalse(rules.active());assertTrue(rules.matches("other",page,true));
    }
    @Test public void cancellingClearAndStaleDraftCannotChangeRules(){
        AlertDialog d=edit(tags);tap(d,"topic:first");apply(d);
        d=edit(tags);click(d,AlertDialog.BUTTON_NEUTRAL);
        assertTrue(d.isShowing());click(d,AlertDialog.BUTTON_NEGATIVE);
        assertEquals(1,applied);assertEquals(1,rules.size());
        d=edit(tags);click(d,AlertDialog.BUTTON_NEUTRAL);apply(d);
        assertEquals(2,applied);assertFalse(rules.active());
        d=edit(tags);tap(d,"topic:second");rules.clear();apply(d);
        assertFalse(rules.active());assertEquals(2,applied);
    }
    @Test public void labelsUseAppLanguageAndRecycledRowsResetState(){
        for(String language:new String[]{"en","ja","zh-CN"}){
            LocaleStore.set(controller.get(),language);
            AlertDialog d=edit(tags);
            ListView list=d.getListView();
            tap(d,"topic:first");
            TextView row=(TextView)list.getAdapter().getView(0,null,list);
            assertTrue(row.getText().toString().startsWith(LocalizedText.ui(controller.get(),"必须有","Require","必須")));
            list.getAdapter().getView(1,row,list);
            assertTrue(row.getText().toString().startsWith(LocalizedText.ui(controller.get(),"不限","Any","指定なし")));
            d.cancel();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }
}
