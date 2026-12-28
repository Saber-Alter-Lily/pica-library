package com.picalibrary.android;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w320dp-h640dp")
public final class PersonalReadingToolsTest {
    @Test public void authorReturnDoesNotChaseNewlySeenAnchor(){
        UnifiedCatalogStore.Entry a=new UnifiedCatalogStore.Entry("a","A","X"),
            b=new UnifiedCatalogStore.Entry("b","B","X"),c=new UnifiedCatalogStore.Entry("c","C","X");
        java.util.List<UnifiedCatalogStore.Entry> old=java.util.Arrays.asList(a,b,c);
        java.util.Set<String> none=java.util.Collections.emptySet(),seen=java.util.Collections.singleton("b");
        assertEquals(1,AuthorWorksActivity.returnPosition(1,old,none,java.util.Arrays.asList(a,c,b),seen));
        assertEquals(1,AuthorWorksActivity.returnPosition(1,old,none,java.util.Arrays.asList(a,c),seen));
        assertEquals(2,AuthorWorksActivity.returnPosition(1,old,none,java.util.Arrays.asList(c,a,b),none));
        assertEquals(-1,AuthorWorksActivity.returnPosition(1,old,none,java.util.Collections.emptyList(),none));
    }
    @Test public void appearanceDraftSurvivesRotationButDoesNotWriteUntilApplied(){
        try(org.robolectric.android.controller.ActivityController<AppearanceActivity> holder=
                Robolectric.buildActivity(AppearanceActivity.class).setup()){
            AppearanceActivity a=holder.get();View root=a.getWindow().getDecorView();
            int[] original=TideTheme.current(a);
            find(root,"霞光").performClick();find(root,"底色与圆角").performClick();
            root.findViewWithTag("base1").performClick();root.findViewWithTag("curve24").performClick();find(root,"深色").performClick();
            assertArrayEquals(original,TideTheme.current(a));
            android.os.Bundle state=new android.os.Bundle();
            holder.pause().saveInstanceState(state);
            assertArrayEquals(new int[]{2,24,2,1},state.getIntArray("preview"));
            assertTrue(state.getBoolean("details"));
            try(org.robolectric.android.controller.ActivityController<AppearanceActivity> restored=
                    Robolectric.buildActivity(AppearanceActivity.class).create(state).start().resume().visible()){
                View view=restored.get().getWindow().getDecorView();
                assertTrue(find(view,"霞光").isSelected());
                assertTrue(view.findViewWithTag("curve24").isSelected());
                assertTrue(view.findViewWithTag("base1").isSelected());
                assertTrue(find(view,"底色与圆角").getText().toString().contains("暖纸 · 圆润"));
                find(view,"撤销").performClick();assertArrayEquals(original,TideTheme.current(a));
                assertTrue(find(view,TideTheme.label(a,original[0])).isSelected());
            }
        }
    }
    @Test public void legacyCopyDoesNotCreateASecondChapter(){
        ReadingHistoryStore.Session local=new ReadingHistoryStore.Session("phone"),old=new ReadingHistoryStore.Session("legacy");
        local.sourceKind="phone";old.sourceKind="legacy";old.legacySnapshot=true;
        local.chapterId=old.chapterId="chapter1";local.lastPage=old.lastPage=2;
        assertEquals(Collections.singletonList(local),HistoryActivity.recentChapters(Arrays.asList(old,local)));
        old.lastPage=3;
        assertEquals(2,HistoryActivity.recentChapters(Arrays.asList(local,old)).size());
        assertEquals(Collections.singletonList(old),HistoryActivity.recentChapters(Collections.singletonList(old)));
    }
    @Test public void allInkTideSurfacesSupportTextAndAllThreeAccents(){
        for(boolean night:new boolean[]{false,true})for(int base=0;base<3;base++){
            TideTheme.Base p=TideTheme.colors(base,night);
            for(int fill:new int[]{p.bg,p.nav,p.action,p.surface}){
                for(int ink:new int[]{p.text,p.muted,TideTheme.ink(1,night),TideTheme.ink(2,night),TideTheme.ink(3,night)})
                    assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(ink,fill)>=4.5);
            }
        }
        assertEquals(0xff000000,TideTheme.colors(2,true).bg);
        assertEquals(0xffffffff,TideTheme.colors(2,false).bg);
    }
    @Test public void counterOnlyReturnsToAnotherAvailablePageInTheSameChapter(){
        ReaderJumpTrail trail=new ReaderJumpTrail();
        PersonalReadingMarks.Bookmark a=new PersonalReadingMarks.Bookmark("","phone","c87","87",87,2,"");
        trail.remember(a);
        assertSame(a,ReaderActivity.counterTarget(trail.previous("phone","c87",0),"c87",0,3));
        assertNull(ReaderActivity.counterTarget(a,"c87",2,3));
        assertNull(ReaderActivity.counterTarget(a,"c88",0,3));
        assertNull(ReaderActivity.counterTarget(a,"c87",0,2));
        trail.arrived(a);
        assertNull(ReaderActivity.counterTarget(trail.previous("phone","c87",0),"c87",0,3));
    }
    @Test public void bookmarkToolbarFollowsExactSourceChapterAndPage(){
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        Button b=new Button(a);
        List<PersonalReadingMarks.Bookmark> marks=Collections.singletonList(
            new PersonalReadingMarks.Bookmark("one","phone","c87","87",87,2,""));
        assertTrue(ReaderActivity.markedAt(marks,"phone","c87",2));
        assertFalse(ReaderActivity.markedAt(marks,"remote","c87",2));
        assertFalse(ReaderActivity.markedAt(marks,"phone","c88",2));
        assertFalse(ReaderActivity.markedAt(marks,"phone","c87",1));
        ReaderActivity.styleBookmark(b,true);
        assertTrue(b.isSelected());assertTrue(b.getContentDescription().toString().contains("已标记"));
        ReaderActivity.styleBookmark(b,false);
        assertFalse(b.isSelected());assertTrue(b.getContentDescription().toString().contains("长按"));
    }
    @Test public void chapterAndFavoriteInkKeepHueUnlessContrastFails(){
        for(int fill:new int[]{0xffe7e4ea,0xff2b2730,0xff797979,0xff777777,0xff00857e,0xfffff0d6,0xff242424}){
            for(int ink:new int[]{0xffe8aa00,0xff8f5200,0xffffca28,fill,0xff000000,0xffffffff,0xff85e1d1}){
                int adjusted=Ui.readableInk(ink,fill);
                assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(adjusted,fill)>=4.5);
                if(androidx.core.graphics.ColorUtils.calculateContrast(ink,fill)>=4.5)assertEquals(ink,adjusted);
            }
        }
        int old=Ui.ACTION;
        try{
            for(int fill:new int[]{0xffe7e4ea,0xff2b2730,Ui.FAVORITE,Ui.MUTED}){
                Ui.ACTION=fill;
                for(boolean saved:new boolean[]{true,false})
                    assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(Ui.favoriteInk(saved),fill)>=4.5);
            }
        }finally{Ui.ACTION=old;}
    }
    @Test public void tidePaletteKeepsLabelsLegible(){
        for(boolean night:new boolean[]{false,true})for(int i=1;i<=3;i++){
            int ink=TideTheme.ink(i,night),soft=TideTheme.shade(i,night);
            for(int other:new int[]{soft,Ui.contrastInk(ink)}){
                double a=android.graphics.Color.luminance(ink),b=android.graphics.Color.luminance(other);
                assertTrue((Math.max(a,b)+.05)/(Math.min(a,b)+.05)>=4.5);
            }
        }
    }
    @Test public void directoryReturnsToLastOtherReadableChapterAfterScrubbing(){
        ReaderJumpTrail t=new ReaderJumpTrail();
        t.remember(new PersonalReadingMarks.Bookmark("","phone","87","87",87,2,""));
        t.remember(new PersonalReadingMarks.Bookmark("","phone","missing","lost",88,1,""));
        for(int p=0;p<28;p++)t.remember(new PersonalReadingMarks.Bookmark("","phone","120","120",120,p,""));
        android.os.Bundle state=new android.os.Bundle();t.save(state);
        ReaderJumpTrail after=new ReaderJumpTrail();after.restore(state,"phone");
        assertNull(after.previousChapter("remote","120",id->true));
        assertNull(after.previousChapter("phone","120",id->false));
        assertEquals("missing",after.previousChapter("phone","120",id->true).chapter);
        PersonalReadingMarks.Bookmark back=after.previousChapter("phone","120",id->!"missing".equals(id));
        assertTrue(back.at("phone","87",2));
        assertTrue(after.previous("phone","120",28).at("phone","120",27));
        after.arrived(back);
        assertNull(after.previous("phone","87",2));
    }
    @Test public void nestedJumpsSurviveRecreationAndReturnWithoutBouncing(){
        ReaderJumpTrail trail=new ReaderJumpTrail();
        trail.remember(new PersonalReadingMarks.Bookmark("","phone","87","87",87,2,""));
        trail.remember(new PersonalReadingMarks.Bookmark("","phone","1","1",1,0,""));
        android.os.Bundle saved=new android.os.Bundle();
        trail.save(saved);
        ReaderJumpTrail restored=new ReaderJumpTrail();restored.restore(saved,"phone");
        assertNull(restored.previous("remote","120",2));
        PersonalReadingMarks.Bookmark first=restored.previous("phone","120",2);
        assertTrue(first.at("phone","1",0));
        assertSame(first,restored.previous("phone","120",2));
        restored.arrived(first);
        PersonalReadingMarks.Bookmark second=restored.previous("phone","1",0);
        assertTrue(second.at("phone","87",2));restored.arrived(second);
        assertNull(restored.previous("phone","87",2));
    }
    @Test public void jumpTrailBoundsAndSkipsCurrentLocation(){
        ReaderJumpTrail t=new ReaderJumpTrail();
        for(int i=0;i<25;i++)for(int n=0;n<2;n++)
            t.remember(new PersonalReadingMarks.Bookmark("","phone","1","1",1,i,""));
        for(int i=23;i>=13;i--){
            PersonalReadingMarks.Bookmark p=t.previous("phone","1",i+1);
            assertEquals(i,p.page);t.arrived(p);
        }
        assertNull(t.previous("phone","1",13));
    }
    @Test public void staleSettingsReplyCannotUndoLocalReaderChoice(){
        Context a=org.robolectric.RuntimeEnvironment.getApplication();
        ReaderSettingsStore.Snapshot sent=ReaderSettingsStore.saveLocal(a,0,true);
        ReaderSettingsStore.Snapshot newer=ReaderSettingsStore.saveLocal(a,2,false);
        RemoteLibraryClient.ReaderSettings reply=new RemoteLibraryClient.ReaderSettings(1,true,"2099-01-01T00:00:00Z","device");
        assertEquals(2,ReaderSettingsStore.applyRemote(a,sent,reply).mode);
        assertFalse(ReaderSettingsStore.local(a).keepOn);
        assertEquals(newer.updatedAt,ReaderSettingsStore.local(a).updatedAt);
        assertEquals(1,ReaderSettingsStore.applyRemote(a,newer,reply).mode);
        assertTrue(ReaderSettingsStore.local(a).keepOn);
    }
    @Test public void tideControlsAndDialogsFollowPaletteAndReset(){
        try(org.robolectric.android.controller.ActivityController<Activity> c=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=c.get();
            int original=accent(a);
            android.content.SharedPreferences inks=a.getSharedPreferences("qa-tide-v1",0);
            android.content.SharedPreferences mode=a.getSharedPreferences("appearance-v1",0);
            for(boolean night:new boolean[]{false,true})for(int i=1;i<=3;i++){
                mode.edit().putString("mode",night?"dark":"light").apply();
                inks.edit().putInt("ink",i).apply();
                TideTheme.controls(a);
                assertEquals(TideTheme.ink(i,night),accent(a));
                for(int radius:new int[]{8,16,24})for(int base=0;base<3;base++){
                    inks.edit().putInt("curve",radius).putInt("base",base).apply();
                    TideTheme.controls(a);
                    Context dialog=new android.app.AlertDialog.Builder(a).getContext();
                    assertEquals(TideTheme.ink(i,night),accent(dialog));
                    android.util.TypedValue v=new android.util.TypedValue();
                    assertTrue(dialog.getTheme().resolveAttribute(R.attr.tideCurve,v,true));
                    assertEquals(Ui.dp(a,radius),v.getDimension(a.getResources().getDisplayMetrics()),1f);
                    assertTrue(dialog.getTheme().resolveAttribute(android.R.attr.windowBackground,v,true));
                    assertEquals(R.drawable.tide_dialog,v.resourceId);
                    assertNotNull(dialog.getDrawable(v.resourceId));
                    assertTrue(dialog.getTheme().resolveAttribute(R.attr.tidePanel,v,true));
                    assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(TideTheme.ink(i,night),v.data)>=4.5);
                    TideTheme.Base expected=TideTheme.colors(base,night);
                    assertEquals(expected.surface,v.data);
                    assertTrue(dialog.getTheme().resolveAttribute(android.R.attr.textColorPrimary,v,true));
                    assertEquals(expected.text,v.data);
                    assertTrue(dialog.getTheme().resolveAttribute(android.R.attr.textColorSecondary,v,true));
                    assertEquals(expected.muted,v.data);
                }
            }
            mode.edit().remove("mode").apply();
            inks.edit().remove("ink").remove("curve").remove("base").apply();TideTheme.controls(a);
            assertEquals(original,accent(a));
        }
    }
    private static int accent(Context c){
        android.util.TypedValue value=new android.util.TypedValue();
        assertTrue(c.getTheme().resolveAttribute(android.R.attr.colorAccent,value,true));
        return value.data;
    }
    @Test public void equallyRelevantFamiliarAuthorsRotateBeforeSecondAppearance(){
        List<ReaderRoundPlanner.Pick> input=new ArrayList<>();
        Set<String> known=new java.util.HashSet<>();
        for(int i=0;i<36;i++){
            String by="author"+i;known.add(by);
            for(int n=0;n<2;n++){
                String id=by+"-"+n;
                input.add(new ReaderRoundPlanner.Pick(id,id,by,"pica",false,true,4,false,10,1-i*.0001,i<6?1d:0d));
            }
            String fresh="new"+i;
            input.add(new ReaderRoundPlanner.Pick(fresh,fresh,fresh,"pica",false,true,4,false,10,1,null));
        }
        List<List<ReaderRoundPlanner.Pick>> pages=ReaderRoundPlanner.plan(input,known,Collections.emptySet(),Collections.emptySet(),Collections.emptyMap(),1);
        Set<String> seen=new java.util.HashSet<>();assertEquals(6,pages.size());
        for(List<ReaderRoundPlanner.Pick> page:pages){
            assertEquals(12,page.size());int familiar=0;
            for(ReaderRoundPlanner.Pick p:page){assertTrue(seen.add(p.author));if(known.contains(p.author))familiar++;}
            assertEquals(6,familiar);
        }
    }
    @Test public void fiveThousandIndexedMarksKeepExactMatches(){
        java.util.List<ReadingBookmarkSheet.SearchKey> rows=new java.util.ArrayList<>();
        for(int book=0;book<50;book++)for(int i=1;i<=100;i++){
            String label="story "+book+" part "+i;
            PersonalReadingMarks.Bookmark m=new PersonalReadingMarks.Bookmark("b"+book+"-"+i,"phone","c"+i,"Chapter "+i,i,2,label);
            rows.add(new ReadingBookmarkSheet.SearchKey(m,label+" phone",label));
        }
        for(String q:new String[]{"#087","87:03","phone ８７：３","#8","@03","9999","@30","desktop 87:3"}){
            ReadingBookmarkSheet.Search filter=new ReadingBookmarkSheet.Search(q);
            long count=rows.stream().filter(filter::matches).count();
            assertEquals(q,q.equals("@03")?5000:q.equals("9999")||q.equals("@30")||q.startsWith("desktop")?0:50,count);
        }
    }
    @Test public void crossBookNumbersRespectFieldAndBoundaries(){
        try(org.robolectric.android.controller.ActivityController<HistoryActivity> c=Robolectric.buildActivity(HistoryActivity.class).setup()){
            BookmarkIndex index=new BookmarkIndex(c.get());
            List<BookmarkIndex.Row> rows=Arrays.asList(
                new BookmarkIndex.Row("a","第 ７ 站","Group 42",new PersonalReadingMarks.Bookmark("a","phone","a87","",87,2,"夏夜"),"手机"),
                new BookmarkIndex.Row("b","第 77 站","Group 420",new PersonalReadingMarks.Bookmark("b","desktop","b87","",87,2,"夏夜"),"电脑"));
            for(String q:new String[]{"7","第 7 站","42","group 42","手机 ８７：３","Phone #87:3","电脑 87 : 3","夏夜 7 87:3"}){
                assertEquals(q,1,index.filter(rows,q));
                assertEquals(q,q.contains("电脑")?"b":"a",index.getItem(0).work);
            }
            for(String q:new String[]{"#7","@7","@42","8","夏夜 87:2","phone 7:3","phone 87:30"})
                assertEquals(q,0,index.filter(rows,q));
            assertEquals(2,index.filter(rows,"夏夜 87:3"));
            assertEquals(2,index.filter(rows,"87 3"));
        }
    }
    @Test public void bookmarkLookupKeepsWorkAndExactPageOnReuse(){
        try(org.robolectric.android.controller.ActivityController<HistoryActivity> c=Robolectric.buildActivity(HistoryActivity.class).setup()){
            HistoryActivity a=c.get();
            BookmarkIndex index=new BookmarkIndex(a);
            List<BookmarkIndex.Row> rows=Arrays.asList(
                new BookmarkIndex.Row("alpha","First","Studio",new PersonalReadingMarks.Bookmark("a","phone","a8","",8,2,"Garden")),
                new BookmarkIndex.Row("beta","Second","River",new PersonalReadingMarks.Bookmark("b","desktop","b87","",87,2,"Garden")));
            assertEquals(2,index.filter(rows,"garden"));
            View first=index.getView(0,null,null);
            assertEquals(1,index.filter(rows,"River garden"));
            assertEquals(0,index.filter(rows,"87:2"));
            assertEquals(1,index.filter(rows,"87:3"));
            View next=index.getView(0,first,null);
            assertSame(first,next);next.performClick();
            Intent i=org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals("beta",i.getStringExtra("comicId"));
            assertEquals("b87",i.getStringExtra("episodeId"));
            assertEquals("desktop",i.getStringExtra("source"));
            assertEquals(2,i.getIntExtra("detailStartPage",-1));
            assertTrue(i.getBooleanExtra("exactBookmarkPage",false));
        }
    }
    @Test public void historyScopePreservesItsOwnDatesAndQuery() throws Exception {
        try(org.robolectric.android.controller.ActivityController<HistoryActivity> c=Robolectric.buildActivity(HistoryActivity.class).setup()){
            HistoryActivity a=c.get();
            Field q=HistoryActivity.class.getDeclaredField("query");q.setAccessible(true);
            Field day=HistoryActivity.class.getDeclaredField("exactDate");day.setAccessible(true);
            java.time.LocalDate d=java.time.LocalDate.of(2026,1,3);
            q.set(a,"#87");day.set(a,d);
            a.selectScope(2);
            assertEquals("",q.get(a));assertNull(day.get(a));
            q.set(a,"#1");
            a.selectScope(1);
            assertEquals("",q.get(a));
            a.selectScope(0);
            assertEquals("#87",q.get(a));assertEquals(d,day.get(a));
            a.selectScope(2);
            assertEquals("#1",q.get(a));assertNull(day.get(a));
        }
    }
    @Test public void combinedHistoryDoesNotInventProgress() throws Exception {
        try(org.robolectric.android.controller.ActivityController<HistoryActivity> c=Robolectric.buildActivity(HistoryActivity.class).setup()){
            HistoryActivity a=c.get();
            ReadingHistoryStore.Snapshot history=new ReadingHistoryStore.Snapshot();
            ReadingHistoryStore.Session s=new ReadingHistoryStore.Session("read");
            s.comicId="one";s.title="First";s.lastReadAt="2026-01-02T00:00:00+08:00";
            s.sourceKind="phone";s.chapterOrder=87;history.byId.put(s.sessionId,s);
            java.text.DateFormat fmt=new java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.ROOT);
            long now=System.currentTimeMillis();
            Object[] values={history,new UnifiedCatalogStore.Snapshot(),ReadingHistoryStore.Range.ALL,1,Arrays.asList(
                new RecommendationHistory.Row(new UnifiedCatalogStore.Entry("one","First","A"),"",1,1,now-1,fmt),
                new RecommendationHistory.Row(new UnifiedCatalogStore.Entry("two","Second","B"),"",3,2,now,fmt))};
            int n=0;
            for(String name:new String[]{"historySnapshot","catalogSnapshot","range","scope","picks"}){
                Field f=HistoryActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(a,values[n++]);
            }
            Method render=HistoryActivity.class.getDeclaredMethod("renderList");render.setAccessible(true);render.invoke(a);
            Field field=HistoryActivity.class.getDeclaredField("viewport");field.setAccessible(true);
            android.widget.ListView list=(android.widget.ListView)field.get(a);
            android.widget.ListAdapter adapter=list.getAdapter();
            assertEquals(2,adapter.getCount());
            View row=adapter.getView(0,null,list);
            assertNotNull(find(row,"Second"));
            assertEquals(View.GONE,((View)find(row,"继续阅读").getParent()).getVisibility());
            row=adapter.getView(1,row,list);
            assertNotNull(find(row,"First"));
            assertEquals(View.VISIBLE,((View)find(row,"继续阅读").getParent()).getVisibility());
            Field q=HistoryActivity.class.getDeclaredField("query");q.setAccessible(true);q.set(a,"#87");
            render.invoke(a);assertEquals(1,adapter.getCount());
            assertNotNull(find(adapter.getView(0,row,list),"First"));
            List<RecommendationHistory.Row> picks=new ArrayList<>();
            long noon=java.time.LocalDate.now().atTime(12,0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
            for(int i=0;i<72;i++)picks.add(new RecommendationHistory.Row(
                new UnifiedCatalogStore.Entry("id"+i,"Moon "+i,"A"),"",7,i/12+1,noon-i,fmt));
            Field data=HistoryActivity.class.getDeclaredField("picks");data.setAccessible(true);data.set(a,picks);
            q.set(a,"");render.invoke(a);
            assertEquals(2,adapter.getCount());
            int bundle=adapter.getItemViewType(0)==1?0:1;
            assertEquals(1,adapter.getItemViewType(bundle));
            assertEquals(0,adapter.getItemViewType(1-bundle));
            assertNotNull(adapter.getView(bundle,null,list));
            q.set(a,"Moon");render.invoke(a);
            assertEquals(72,adapter.getCount());
            assertEquals(0,adapter.getItemViewType(0));
        }
    }
    @Test public void longHistoryReusesCardAndRetargetsButtons() throws Exception {
        try(org.robolectric.android.controller.ActivityController<HistoryActivity> c=Robolectric.buildActivity(HistoryActivity.class).setup()){
            HistoryActivity a=c.get();
            ReadingHistoryStore.Snapshot history=new ReadingHistoryStore.Snapshot();
            for(int i=0;i<5000;i++){
                ReadingHistoryStore.Session s=new ReadingHistoryStore.Session("session"+i);
                s.comicId="comic"+Math.max(1,i);s.chapterId="chapter"+i;s.title="Title_"+i;
                s.sourceKind="phone";s.lastReadAt="2026-01-01T00:00:00Z";s.legacySnapshot=i==0;
                history.byId.put(s.sessionId,s);
            }
            for(String name:new String[]{"historySnapshot","catalogSnapshot","range"}){
                Field f=HistoryActivity.class.getDeclaredField(name);f.setAccessible(true);
                f.set(a,name.equals("historySnapshot")?history:name.equals("range")?ReadingHistoryStore.Range.ALL:new UnifiedCatalogStore.Snapshot());
            }
            Method render=HistoryActivity.class.getDeclaredMethod("renderList");render.setAccessible(true);render.invoke(a);
            Field field=HistoryActivity.class.getDeclaredField("viewport");field.setAccessible(true);
            android.widget.ListView list=(android.widget.ListView)field.get(a);
            android.widget.ListAdapter adapter=list.getAdapter();
            assertEquals(4999,adapter.getCount());assertTrue(list.getChildCount()<20);
            View first=adapter.getView(0,null,list);
            assertEquals(View.VISIBLE,find(first,"章节记录").getVisibility());
            assertEquals(View.VISIBLE,find(first,"旧记录").getVisibility());
            View last=adapter.getView(4998,first,list);
            assertSame(first,last);assertNotNull(find(last,"Title_4999"));
            assertEquals(View.GONE,find(last,"章节记录").getVisibility());
            assertEquals(View.GONE,find(last,"旧记录").getVisibility());
            assertNull(find(last,"详情"));
            ((View)find(last,"Title_4999").getParent().getParent().getParent()).performClick();
            assertEquals("comic4999",org.robolectric.Shadows.shadowOf(a).getNextStartedActivity().getStringExtra("comicId"));
        }
    }
    @Test public void historyRestoresDateAndQueryOnRecreation(){
        android.os.Bundle state=new android.os.Bundle();
        state.putString("search","#87");state.putString("range","ALL");
        state.putLong("date",java.time.LocalDate.of(2026,12,27).toEpochDay());
        try(org.robolectric.android.controller.ActivityController<HistoryActivity> holder=Robolectric.buildActivity(HistoryActivity.class).create(state).start().resume().visible()){
            View root=holder.get().getWindow().getDecorView();
            assertNotNull(find(root,"× #87"));assertNotNull(find(root,"12/27"));
            android.os.Bundle next=new android.os.Bundle();
            holder.pause().saveInstanceState(next);
            assertEquals("ALL",next.getString("range"));assertEquals("#87",next.getString("search"));
            assertEquals(state.getLong("date"),next.getLong("date"));
        }
    }
    @Test public void historyNumericSearchUsesChapterBoundariesAndVisibleNumber(){
        ReadingHistoryStore.Session s=new ReadingHistoryStore.Session("test");
        s.title="Garden";s.author="Studio";
        for(String q:Arrays.asList("8","#8","第 ８ 章","garden Chapter 8","CH. 008","第8話")){
            s.chapterOrder=8;s.chapterTitle="8";
            assertTrue(q,ReadingHistoryStore.search(q).test(s));
            for(int n:new int[]{18,80,87,88,108}){
                s.chapterOrder=n;s.chapterTitle="第 "+n+" 章";
                assertFalse(q,ReadingHistoryStore.search(q).test(s));
            }
            s.chapterOrder=9;s.chapterTitle="Chapter 008: Spring";
            assertTrue(q,ReadingHistoryStore.search(q).test(s));
            assertFalse(ReadingHistoryStore.search("#9").test(s));
        }
        s.title="Studio 8";s.chapterTitle="Summer";
        assertTrue(ReadingHistoryStore.search("8").test(s));
        assertFalse(ReadingHistoryStore.search("#8").test(s));
    }
    @Test public void historySearchReturnsMatchingChapterNotLatestOfSameWork(){
        ReadingHistoryStore.Session old=new ReadingHistoryStore.Session("a"),recent=new ReadingHistoryStore.Session("b");
        old.title=recent.title="Sky";old.author=recent.author="Rain";
        old.chapterOrder=87;old.chapterTitle="雪夜";
        recent.chapterOrder=187;recent.chapterTitle="第 187 章";
        for(String query:Arrays.asList("ＳＫＹ　#８７","Rain 第 87 章","雪夜","第87话")){
            assertTrue(ReadingHistoryStore.search(query).test(old));
            assertFalse(ReadingHistoryStore.search(query).test(recent));
        }
    }
    @Test public void historyNeverReplacesMissingChapterWithFirstDownloaded(){
        ReadingHistoryStore.Session s=new ReadingHistoryStore.Session("s");
        s.comicId="book";s.chapterId="c88";s.sourceKind="phone";s.lastPage=1;
        List<PhoneDownloadStore.Page> pages=Arrays.asList(new PhoneDownloadStore.Page(0,"a"),new PhoneDownloadStore.Page(1,"b"));
        PhoneDownloadStore.Comic book=new PhoneDownloadStore.Comic("book","title","author",
                Collections.singletonList(new PhoneDownloadStore.Chapter("c1","First",1,pages)));
        assertFalse(HistoryActivity.indexedPosition(book,s));
        s.chapterId="c1";assertTrue(HistoryActivity.indexedPosition(book,s));
        Intent i=HistoryActivity.historyIntent(context(),s);
        assertEquals("c1",i.getStringExtra("episodeId"));assertEquals(1,i.getIntExtra("detailStartPage",-1));
        assertTrue(i.getBooleanExtra("detailExactChapter",false));
        assertTrue(i.getBooleanExtra("exactBookmarkPage",false));
        s.lastPage=2;assertFalse(HistoryActivity.indexedPosition(book,s));
    }
    @Test public void historyDoesNotMergeDifferentCopiesOrReorderByChapterNumber(){
        ReadingHistoryStore.Session a=new ReadingHistoryStore.Session("a"),b=new ReadingHistoryStore.Session("b"),
                old=new ReadingHistoryStore.Session("old"),other=new ReadingHistoryStore.Session("other");
        a.chapterId=b.chapterId=old.chapterId="c88";other.chapterId="c1";
        a.sourceKind=old.sourceKind=other.sourceKind="phone";b.sourceKind="desktop";
        a.lastPage=3;b.lastPage=9;old.lastPage=2;
        assertEquals(Arrays.asList(a,b,other),HistoryActivity.recentChapters(Arrays.asList(a,b,old,other)));
    }
    @Test public void ribbonUsesChapterIdentityAndEditionWithoutStealingTap(){
        try(org.robolectric.android.controller.ActivityController<Activity> holder=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=holder.get();Ui.applyWindow(a);
            List<PersonalReadingMarks.Bookmark> marks=Arrays.asList(
                new PersonalReadingMarks.Bookmark("m1","phone","id-2","第二章",2,1,""),
                new PersonalReadingMarks.Bookmark("m2","phone","id-2","第二章",2,4,""),
                new PersonalReadingMarks.Bookmark("m3","desktop","id-1","第一章",1,0,""));
            Set<String> phone=ChapterRibbon.chapters(marks,"phone");
            assertEquals(Collections.singleton("id-2"),phone);
            List<BridgeClient.ChapterItem> chapters=Arrays.asList(
                new BridgeClient.ChapterItem("id-1","第一章",1,6),
                new BridgeClient.ChapterItem("id-2","第二章",2,6));
            AtomicReference<String> picked=new AtomicReference<>();
            ReaderChapterSheet.show(a,chapters,0,picked::set,()->{},null,null,phone);
            View panel=ShadowDialog.getLatestDialog().getWindow().getDecorView();
            Button b=(Button)find(panel,"二");
            assertTrue(b.getForeground() instanceof ChapterRibbon);
            assertTrue(b.getContentDescription().toString().contains("有书签"));
            assertNull(find(panel,"一").getForeground());
            ChapterRibbon.bind(b,"第二章",false);
            assertNull(b.getForeground());assertEquals("第二章",b.getContentDescription());
            b.performClick();assertEquals("id-2",picked.get());
        }
    }
    @Test public void authorSearchCombinesAliasTitleAndTagsWithoutUsingDescription(){
        UnifiedCatalogStore.Entry e=new UnifiedCatalogStore.Entry("fixture","夜行列车 Ａ","作者");
        e.alternateTitles.add("Night Express");e.tags.add("悬疑");e.description="海岛";
        String key=AuthorWorksActivity.normalize("  ＥＸＰＲＥＳＳ　悬疑  列车 ");
        assertTrue(AuthorWorksActivity.matches(e,key.split("\\s+")));
        assertFalse(AuthorWorksActivity.matches(e,new String[]{"悬疑","海岛"}));
        assertFalse(AuthorWorksActivity.matches(e,new String[]{"作者"}));
        assertTrue(AuthorWorksActivity.matches(e,new String[]{"列车 a"}));
    }
    @Test public void hideOnlyAnExactAuthorRepeat(){
        assertTrue(AuthorWorksActivity.sameByline(" ＡＢＣ ", "abc"));
        assertFalse(AuthorWorksActivity.sameByline("ABC & D", "ABC"));
        assertFalse(AuthorWorksActivity.sameByline("ABC", "ABC studio"));
        assertFalse(AuthorWorksActivity.sameByline("", ""));
    }
    @Test public void backClosesAuthorSearchBeforeLeavingAuthor(){
        try(org.robolectric.android.controller.ActivityController<AuthorWorksActivity> c=
                Robolectric.buildActivity(AuthorWorksActivity.class).setup()){
            AuthorWorksActivity a=c.get();
            Field f=AuthorWorksActivity.class.getDeclaredField("find");f.setAccessible(true);
            ((Button)f.get(a)).performClick();
            Field q=AuthorWorksActivity.class.getDeclaredField("query");q.setAccessible(true);
            android.widget.EditText input=(android.widget.EditText)q.get(a);
            assertEquals(View.VISIBLE,input.getVisibility());input.setText("列车");
            a.onBackPressed();assertFalse(a.isFinishing());assertEquals(0,input.length());
            assertEquals(View.GONE,input.getVisibility());
            a.onBackPressed();assertTrue(a.isFinishing());
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private Context context() { return RuntimeEnvironment.getApplication(); }

    @Test public void marksFilterIntersectsLocalBookmarksAndPersistsWithoutChangingOrder(){
        android.content.Context c=context();
        UnifiedCatalogStore.Entry a=new UnifiedCatalogStore.Entry("filter-1","Rain","A");
        UnifiedCatalogStore.Entry b=new UnifiedCatalogStore.Entry("filter-2","Snow","B");
        java.util.List<UnifiedCatalogStore.Entry> books=java.util.Arrays.asList(a,b);
        PersonalReadingMarks.setSeen(c,a.id,true);
        PersonalReadingMarks.add(c,b.id,"phone","episode","Winter",1,8);
        UnifiedLibraryFilter.Spec s=new UnifiedLibraryFilter.Spec();
        s.seen=true;s.bookmarkedOnly=true;s.sort=UnifiedLibraryFilter.Sort.AUTHOR;
        assertTrue(PersonalReadingMarks.filterLibrary(c,books,s).isEmpty());
        s.seen=false;
        android.content.SharedPreferences p=c.getSharedPreferences("qa-filter-63",0);
        UnifiedFilterStore.save(p,s);
        s=UnifiedFilterStore.load(p).copy();
        assertEquals(2,s.activeCount());
        assertEquals(java.util.Collections.singletonList(b),PersonalReadingMarks.filterLibrary(c,books,s));
        s.clear();
        assertEquals(0,s.activeCount());
        assertEquals(UnifiedLibraryFilter.Sort.AUTHOR,s.sort);
        assertEquals(books,PersonalReadingMarks.filterLibrary(c,books,s));
    }

    @Test public void separateBookmarksDeduplicateAndPreserveAutomaticProgress() {
        Context context = context();
        String work = "fixture-personal-reading";
        context.getSharedPreferences("reader-bookmarks-v1",0).edit().putString("automatic","keep").commit();
        PersonalReadingMarks.Bookmark first=PersonalReadingMarks.add(context,work,"pica","ch1","开头",1,2);
        PersonalReadingMarks.Bookmark second=PersonalReadingMarks.add(context,work,"pica","ch1","开头",1,36);
        assertNotNull(first);
        assertNotEquals(first.id,second.id);
        assertEquals(second.id,PersonalReadingMarks.add(context,work,"pica","ch1","开头",1,36).id);
        PersonalReadingMarks.rename(context,work,second.id,"  短篇二开头 ");
        List<PersonalReadingMarks.Bookmark> saved=PersonalReadingMarks.bookmarks(context,work);
        assertEquals(2,saved.size());
        assertEquals("短篇二开头",saved.get(1).label);
        assertEquals(36,saved.get(1).page);
        PersonalReadingMarks.setSeen(context,work,true);
        PersonalReadingMarks.remove(context,work,first.id);
        assertTrue(PersonalReadingMarks.seen(context,work));
        assertFalse(PersonalReadingMarks.seen(context,"other"));
        assertEquals(1,PersonalReadingMarks.bookmarks(context,work).size());
        assertEquals("keep",context.getSharedPreferences("reader-bookmarks-v1",0).getString("automatic",""));
        PersonalReadingMarks.setSeen(context,work,false);
        assertFalse(PersonalReadingMarks.seen(context,work));
        assertEquals(1,PersonalReadingMarks.bookmarks(context,work).size());
    }

    @Test public void jumpRequiresOriginalChapterAndActualPage() {
        PersonalReadingMarks.Bookmark mark=PersonalReadingMarks.add(context(),"jm:47","jm","jm-chapter:8","第二章",2,1);
        Intent jump=ReaderActivity.bookmarkIntent(context(),"jm:47","QA","Author",mark);
        assertEquals("jm",jump.getStringExtra("source"));
        assertEquals("jm-chapter:8",jump.getStringExtra("episodeId"));
        assertEquals(1,jump.getIntExtra("detailStartPage",-1));
        assertTrue(jump.getBooleanExtra("exactBookmarkPage",false));
        assertTrue(jump.getBooleanExtra("detailExactChapter",false));
        BridgeClient.ChapterItem episode=new BridgeClient.ChapterItem(mark.chapter,"第二章",2,2);
        BridgeClient.PageItem page=new BridgeClient.PageItem("a","fixture",1);
        BridgeClient.ChapterData data=new BridgeClient.ChapterData(episode,Arrays.asList(page,page),0);
        assertTrue(ReaderActivity.bookmarkTargetAvailable(data,mark.chapter,1));
        assertFalse(ReaderActivity.bookmarkTargetAvailable(data,mark.chapter,2));
        assertFalse(ReaderActivity.bookmarkTargetAvailable(data,"wrong",1));
        assertFalse(ReaderActivity.bookmarkTargetAvailable(data,mark.chapter,-1));
    }

    @Test public void reopeningShowsExactPageAndCanReturnWithoutCreatingAnotherBookmark() {
        try (org.robolectric.android.controller.ActivityController<Activity> holder=
                Robolectric.buildActivity(Activity.class).setup()) {
            Activity a=holder.get();
            Ui.applyWindow(a);
            String work="qa-return";
            PersonalReadingMarks.Bookmark mark=PersonalReadingMarks.add(a,work,"phone","one","开头",1,8);
            PersonalReadingMarks.Bookmark other=new PersonalReadingMarks.Bookmark("","phone","two","结尾",2,8,"");
            AtomicReference<PersonalReadingMarks.Bookmark> opened=new AtomicReference<>();
            ReadingBookmarkSheet.show(a,work,opened::set,()->mark,null,null,mark,other);
            View panel=ShadowDialog.getLatestDialog().getWindow().getDecorView();
            assertTrue(find(panel,"已加书签 · 命名").isEnabled());
            assertTrue(find(panel,"回到跳转前").performClick());
            assertSame(other,opened.get());
            ReadingBookmarkSheet.show(a,work,opened::set,()->null,null,null,other,null);
            View second=ShadowDialog.getLatestDialog().getWindow().getDecorView();
            assertTrue(find(second,"添加当前页").isEnabled());
            assertEquals(1,PersonalReadingMarks.bookmarks(a,work).size());
            ShadowDialog.getLatestDialog().dismiss();
        }
    }

    @Test public void numberOnlyChaptersKeepRealNamesIntact(){
        assertEquals("一",ReaderChapterSheet.number("第一章"));
        assertEquals("87",ReaderChapterSheet.number("第 87 话"));
        assertEquals("９",ReaderChapterSheet.number("第９話"));
        assertNull(ReaderChapterSheet.number("第 87 话 雪夜"));
        assertNull(ReaderChapterSheet.number("番外篇"));
    }

    @Test public void longBookOpensOnCurrentGroupAndResolvesRealIds(){
        try (org.robolectric.android.controller.ActivityController<Activity> holder=
                Robolectric.buildActivity(Activity.class).setup()) {
            Activity a=holder.get(); Ui.applyWindow(a);
            List<BridgeClient.ChapterItem> chapters=new java.util.ArrayList<>();
            for(int n=1;n<=120;n++)chapters.add(new BridgeClient.ChapterItem("key-"+(n+1000),"第 "+n+" 章",n,3));
            AtomicReference<String> picked=new AtomicReference<>();
            ReaderChapterSheet.show(a,chapters,86,picked::set,()->{});
            Dialog dialog=ShadowDialog.getLatestDialog();
            View panel=dialog.getWindow().getDecorView();
            assertTrue(find(panel,"81–100").isSelected());
            assertNotNull(find(panel,"88"));
            find(panel,"21–40").performClick();
            assertNull(find(panel,"88"));
            find(panel,"定位当前").performClick();
            find(panel,"88").performClick();
            assertEquals("key-1088",picked.get());
            assertFalse(dialog.isShowing());
            chapters.set(86,new BridgeClient.ChapterItem("special","雪夜",87,3));
            ReaderChapterSheet.show(a,chapters,86,picked::set,()->{});
            View root=ShadowDialog.getLatestDialog().getWindow().getDecorView();
            assertTrue(find(root,"雪夜").isSelected());
            find(root,"雪夜").performClick();
            assertEquals("key-1088",picked.get());
        }
    }

    @Test public void directoryReturnIsDistinctFromGroupSelectionAndChapterOpen(){
        try(org.robolectric.android.controller.ActivityController<Activity> holder=
                Robolectric.buildActivity(Activity.class).setup()){
            Activity a=holder.get(); Ui.applyWindow(a);
            List<BridgeClient.ChapterItem> list=new java.util.ArrayList<>();
            for(int n=1;n<=120;n++)list.add(new BridgeClient.ChapterItem("id-"+n,"第 "+n+" 章",n,3));
            PersonalReadingMarks.Bookmark back=new PersonalReadingMarks.Bookmark("","phone","id-87","第 87 章",87,2,"");
            AtomicReference<String> picked=new AtomicReference<>();
            ReaderChapterSheet.show(a,list,119,picked::set,()->{},back,()->picked.set("restored"));
            Dialog dialog=ShadowDialog.getLatestDialog();
            View panel=dialog.getWindow().getDecorView();
            find(panel,"1–20").performClick();
            find(panel,"定位当前").performClick();
            assertNull(picked.get());
            assertTrue(find(panel,"101–120").isSelected());
            TextView current=chapterCell(panel,"第 120 章");
            assertNotNull(current);
            assertEquals("120",current.getText().toString());
            assertTrue(current.isSelected());
            find(panel,"↩ 回到 第 87 章 · 第 3 页").performClick();
            assertEquals("restored",picked.get());
            assertFalse(dialog.isShowing());
        }
    }

    @Test public void undoTwoBookmarkRemovalsInReverseOrder(){
        try(org.robolectric.android.controller.ActivityController<Activity> holder=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=holder.get();Ui.applyWindow(a);String work="multi-undo";
            PersonalReadingMarks.Bookmark first=PersonalReadingMarks.add(a,work,"phone","one","第一章",1,10);
            PersonalReadingMarks.rename(a,work,first.id,"Sky Blue");
            PersonalReadingMarks.Bookmark second=PersonalReadingMarks.add(a,work,"phone","two","第 87 章",87,2);
            ReadingBookmarkSheet.show(a,work,m->{},null,null,null);
            Dialog dialog=ShadowDialog.getLatestDialog();View root=dialog.getWindow().getDecorView();
            for(String id:new String[]{first.id,second.id}){
                assertTrue(root.findViewWithTag("manage-bookmark:"+id).performClick());
                android.app.AlertDialog menu=(android.app.AlertDialog)ShadowDialog.getLatestDialog();
                menu.getListView().performItemClick(null,1,1);
                android.app.AlertDialog confirm=(android.app.AlertDialog)ShadowDialog.getLatestDialog();
                confirm.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            }
            assertTrue(PersonalReadingMarks.bookmarks(a,work).isEmpty());
            View undo=root.findViewWithTag("undo-bookmark");
            assertTrue(undo.performClick());
            assertEquals(second.id,PersonalReadingMarks.bookmarks(a,work).get(0).id);
            assertTrue(undo.performClick());
            assertEquals(View.GONE,undo.getVisibility());
            assertEquals(2,PersonalReadingMarks.bookmarks(a,work).size());
            PersonalReadingMarks.Bookmark restored=PersonalReadingMarks.bookmarks(a,work).get(0);
            assertEquals(first.id,restored.id);assertEquals("Sky Blue",restored.label);
            assertEquals(10,restored.page);dialog.dismiss();
        }
    }

    @Test public void restoreKeepsIdentityButNeverReplacesNewerMark(){
        Context c=context();String work="undo-fixture";
        PersonalReadingMarks.Bookmark m=PersonalReadingMarks.add(c,work,"phone","ch","第87章",87,2);
        PersonalReadingMarks.rename(c,work,m.id,"Story");
        m=PersonalReadingMarks.bookmarks(c,work).get(0);
        PersonalReadingMarks.remove(c,work,m.id);
        assertTrue(PersonalReadingMarks.restore(c,work,m));
        assertEquals("Story",PersonalReadingMarks.bookmarks(c,work).get(0).label);
        assertEquals(m.id,PersonalReadingMarks.bookmarks(c,work).get(0).id);
        PersonalReadingMarks.remove(c,work,m.id);
        PersonalReadingMarks.Bookmark newer=PersonalReadingMarks.add(c,work,"phone","ch","第87章",87,2);
        assertFalse(PersonalReadingMarks.restore(c,work,m));
        assertEquals(newer.id,PersonalReadingMarks.bookmarks(c,work).get(0).id);
    }

    @Test public void findByLabelChapterAndPageWithoutChangingMarks(){
        try(org.robolectric.android.controller.ActivityController<Activity> holder=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=holder.get();Ui.applyWindow(a);String work="find-fixture";
            PersonalReadingMarks.Bookmark first=PersonalReadingMarks.add(a,work,"phone","one","第一章",1,10);
            PersonalReadingMarks.rename(a,work,first.id,"Sky Blue");
            PersonalReadingMarks.add(a,work,"phone","two","第 87 章",87,2);
            ReadingBookmarkSheet.show(a,work,m->{},null,null,null);
            Dialog dialog=ShadowDialog.getLatestDialog();View root=dialog.getWindow().getDecorView();
            assertTrue(find(root,"查找").performClick());
            android.widget.EditText input=locateInput(root);assertNotNull(input);
            input.setText("ＳＫＹblue");assertNotNull(find(root,"Sky Blue"));assertNull(find(root,"87 章"));
            input.setText("第87章");assertNull(find(root,"Sky Blue"));assertNotNull(find(root,"第 3 页"));
            input.setText("第11页");assertNotNull(find(root,"Sky Blue"));
            for(String q:Arrays.asList("8","7","第1页","#3","87 30","page 1")){
                input.setText(q);assertNotNull(q,find(root,"清空搜索"));
            }
            for(String q:Arrays.asList("#87","８７：３","87 3","Chapter 87 Page 3","第87章第3页","３ページ","p. 03","3")){
                input.setText(q);assertNotNull(q,find(root,"第 3 页"));assertNull(find(root,"Sky Blue"));
            }
            input.setText("zzzz");assertTrue(find(root,"清空搜索").performClick());
            assertNotNull(find(root,"Sky Blue"));assertNotNull(find(root,"87 章"));
            assertEquals(2,PersonalReadingMarks.bookmarks(a,work).size());dialog.dismiss();
        }
    }
    @Test public void longBookmarksFindExactChapterAndPageBeyondFirstChunk(){
        try(org.robolectric.android.controller.ActivityController<Activity> holder=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=holder.get();Ui.applyWindow(a);String work="long-sheet";
            for(int i=1;i<=40;i++)PersonalReadingMarks.add(a,work,"phone","ch"+i,"Chapter "+i,i,2);
            PersonalReadingMarks.add(a,work,"phone","ch40","Chapter 40",40,29);
            AtomicReference<PersonalReadingMarks.Bookmark> opened=new AtomicReference<>();
            ReadingBookmarkSheet.show(a,work,opened::set,null,null,null);
            Dialog dialog=ShadowDialog.getLatestDialog();View root=dialog.getWindow().getDecorView();
            View first=find(root,"Chapter 1 ·");
            assertNotNull(first);assertNull(find(root,"Chapter 40 ·"));
            find(root,"查找").performClick();
            android.widget.EditText input=locateInput(root);
            input.setText("４０　３");assertNotNull(find(root,"Chapter 40 · 第 3 页"));
            assertNull(find(root,"第 30 页"));assertNull(find(root,"Chapter 4 ·"));
            input.setText("");assertSame(first,find(root,"Chapter 1 ·"));
            input.setText("40 30");
            ((View)find(root,"第 30 页").getParent()).performClick();
            assertEquals(29,opened.get().page);assertEquals(40,opened.get().order);
        }
    }
    private static android.widget.EditText locateInput(View v){
        if(v instanceof android.widget.EditText)return (android.widget.EditText)v;
        if(v instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){android.widget.EditText found=locateInput(group.getChildAt(i));if(found!=null)return found;}
        }
        return null;
    }

    @Test public void shelfPickerKeepsHiddenSelectionsAndOnlyCommitsOnce() {
        try(org.robolectric.android.controller.ActivityController<Activity> holder=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=holder.get();Ui.applyWindow(a);
            UnifiedCatalogStore.Entry x=new UnifiedCatalogStore.Entry("a","Cloud","Studio");
            UnifiedCatalogStore.Entry y=new UnifiedCatalogStore.Entry("b","Rain","Sky");
            UnifiedCatalogStore.Entry z=new UnifiedCatalogStore.Entry("c","Sea","Sun");
            x.favorite=true;y.favorite=true;
            ShelfStore.Shelf shelf=new ShelfStore.Shelf("s","QA",new java.util.ArrayList<>());
            List<UnifiedCatalogStore.Entry> options=ShelfBookPicker.available(shelf,java.util.Arrays.asList(x,x,y,z));
            assertEquals(2,options.size());
            AtomicReference<List<UnifiedCatalogStore.Entry>> added=new AtomicReference<>();
            ShelfBookPicker.showChoices(a,"QA",options,added::set);
            android.app.AlertDialog dialog=(android.app.AlertDialog)ShadowDialog.getLatestDialog();
            android.widget.EditText input=locateInput(dialog.getWindow().getDecorView());
            android.widget.ListView list=(android.widget.ListView)((android.view.ViewGroup)input.getParent()).getChildAt(2);
            assertFalse(dialog.getButton(-1).isEnabled());
            list.setItemChecked(0,true);list.getOnItemClickListener().onItemClick(list,null,0,0);
            input.setText("sky");assertEquals(1,list.getCount());assertFalse(list.isItemChecked(0));
            list.setItemChecked(0,true);list.getOnItemClickListener().onItemClick(list,null,0,0);
            input.setText("");assertTrue(list.isItemChecked(0));assertTrue(list.isItemChecked(1));
            assertNull(added.get());dialog.getButton(-1).performClick();
            assertEquals(java.util.Arrays.asList(x,y),added.get());
        }
    }
    @Test public void authorFailureCooldownIsLocalAndManualRefreshBypassesIt(){
        String key="fixture:offline:one";
        AuthorWorksCache.rememberSuccess(key,10);
        AuthorWorksCache.rememberFailure(key,50);
        assertFalse(AuthorWorksCache.fresh(key,55));
        assertTrue(AuthorWorksCache.coolingDown(key,55,false));
        assertFalse(AuthorWorksCache.coolingDown(key,55,true));
        assertFalse(AuthorWorksCache.coolingDown("fixture:offline:two",55,false));
        assertFalse(AuthorWorksCache.coolingDown(key,49,false));
        assertFalse(AuthorWorksCache.coolingDown(key,50+AuthorWorksCache.RETRY_MS,false));
        AuthorWorksCache.rememberSuccess(key,100);
        assertFalse(AuthorWorksCache.coolingDown(key,101,false));
        assertTrue(AuthorWorksCache.fresh(key,101));
    }
    @Test public void authorPageCursorDoesNotWaitForCatalogIo() throws Exception {
        Field lock=AuthorWorksCache.class.getDeclaredField("CATALOG_LOCK");
        lock.setAccessible(true);
        java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
        try{
            AuthorWorksCache.recordPage("fixture:lock",1,1,3);
            synchronized(lock.get(null)){
                assertEquals(2,(int)worker.submit(()->AuthorWorksCache.pages("fixture:lock").next())
                    .get(2,java.util.concurrent.TimeUnit.SECONDS));
            }
        }finally{worker.shutdownNow();}
    }
    @Test public void authorPagesDoNotSkipOrCrossAccount(){
        String a="qa-A-cloud",b="qa-B-cloud";
        AuthorWorksCache.recordPage(a,1,1,3);
        AuthorWorksCache.recordPage(b,1,1,1);
        assertEquals(2,AuthorWorksCache.pages(a).next());
        assertEquals(0,AuthorWorksCache.pages(b).next());
        for(int[] request:new int[][]{{2,1},{3,3}}){
            try{AuthorWorksCache.recordPage(a,request[0],request[1],3);fail("invalid response");}
            catch(IllegalArgumentException expected){}
            assertEquals(2,AuthorWorksCache.pages(a).next());
        }
        AuthorWorksCache.recordPage(a,2,2,3);
        try{AuthorWorksCache.recordPage(a,2,2,3);fail("duplicate response");}
        catch(IllegalArgumentException expected){}
        assertEquals(3,AuthorWorksCache.pages(a).next());
        AuthorWorksCache.recordPage(a,3,3,3);assertEquals(0,AuthorWorksCache.pages(a).next());
        AuthorWorksCache.recordPage(a,1,1,4);assertEquals(2,AuthorWorksCache.pages(a).next());
    }
    @Test public void themedSheetAddsAndJumpsFromActualControls() {
        try (org.robolectric.android.controller.ActivityController<Activity> holder=
                Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=holder.get();
            Ui.applyWindow(activity);
            String work="fixture-sheet";
            AtomicReference<PersonalReadingMarks.Bookmark> opened=new AtomicReference<>();
            ReadingBookmarkSheet.show(activity,work,opened::set,() ->
                    PersonalReadingMarks.add(activity,work,"phone","chapter","合成目录",1,36),null,null);
            Dialog dialog=ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            View root=dialog.getWindow().getDecorView();
            TextView add=find(root,"添加当前页");
            assertNotNull(add);
            assertTrue(add.performClick());
            assertTrue(find(root,"已加书签 · 命名").performClick());
            Dialog edit=ShadowDialog.getLatestDialog();
            android.widget.EditText name=edit.getWindow().getDecorView().findViewWithTag("bookmark-name");
            name.setText("第二个短篇");
            name.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertFalse(edit.isShowing());
            assertEquals(1,PersonalReadingMarks.bookmarks(activity,work).size());
            assertEquals("第二个短篇",PersonalReadingMarks.bookmarks(activity,work).get(0).label);
            assertTrue(find(root,"已加书签 · 改名").performClick());
            Dialog second=ShadowDialog.getLatestDialog();
            android.widget.EditText again=second.getWindow().getDecorView().findViewWithTag("bookmark-name");
            assertEquals("第二个短篇",again.getText().toString());
            again.setText("不要保存");second.cancel();
            assertEquals("第二个短篇",PersonalReadingMarks.bookmarks(activity,work).get(0).label);
            assertNotNull(find(root,"第二个短篇"));
            TextView row=find(root,"第 37 页");
            assertNotNull(row);
            View target=(View)row.getParent();
            assertTrue(target.getMinimumHeight()>=Ui.dp(activity,48));
            assertTrue(target.performClick());
            assertNotNull(opened.get());
            assertEquals(36,opened.get().page);
            assertEquals("phone",opened.get().source);
            assertFalse(dialog.isShowing());
        }
    }

    @Test public void detailToggleIsReversibleAndVisibleInDenseGridWithoutCoverOverlay() throws Exception {
        UnifiedComicDetailActivity detail=Robolectric.buildActivity(UnifiedComicDetailActivity.class).get();
        Ui.applyWindow(detail);
        UnifiedCatalogStore.Entry entry=new UnifiedCatalogStore.Entry("fixture-dense-card","合成作品","作者");
        put(detail,"entry",entry);
        call(detail,"render");
        Button seen=(Button)get(detail,"seenAction");
        assertFalse(seen.isSelected());
        assertTrue(seen.performClick());
        assertTrue(seen.isSelected());
        assertTrue(seen.getText().toString().contains("已看过"));
        assertFalse(entry.favorite);

        UnifiedComicCollectionAdapter adapter=new UnifiedComicCollectionAdapter(detail,
                UnifiedComicCollectionAdapter.MODE_GRID_SMALL,Collections.singletonList(entry),null);
        UnifiedComicCollectionAdapter.Holder card=adapter.onCreateViewHolder(new LinearLayout(detail),
                UnifiedComicCollectionAdapter.MODE_GRID_SMALL);
        adapter.onBindViewHolder(card,0);
        assertSame(card.itemView,card.cover.getParent());
        assertNotSame(card.cover.getParent(),card.seen.getParent());
        assertEquals(View.VISIBLE,card.seen.getVisibility());
        assertTrue(seen.performClick());
        adapter.onBindViewHolder(card,0);
        assertEquals(View.GONE,card.seen.getVisibility());
        assertFalse(seen.isSelected());
    }

    @Test public void authorOrderingUsesEitherFavoriteOrSeenAndKeepsDateWithinGroups() {
        UnifiedCatalogStore.Entry newEarly=work("unknown-early","2025-01-01");
        UnifiedCatalogStore.Entry newLate=work("unknown-late","2026-01-01");
        UnifiedCatalogStore.Entry favorite=work("favorite","2026-11-01");
        favorite.ehFavorite=true;
        UnifiedCatalogStore.Entry seen=work("seen","2026-04-01");
        UnifiedCatalogStore.Entry both=work("both","2025-02-01");
        both.favorite=true;
        List<UnifiedCatalogStore.Entry> rows=new ArrayList<>(Arrays.asList(favorite,newEarly,both,seen,newLate));
        AuthorWorksCache.sort(rows,Set.of(seen.id,both.id));
        assertEquals(Arrays.asList(newLate,newEarly,favorite,seen,both),rows);
    }

    @Test public void authorLocalSnapshotIsReusedUntilCatalogChangesAndOnlineCacheHasTtl() throws Exception {
        Context context=context();
        UnifiedCatalogStore.Snapshot first=new UnifiedCatalogStore.Snapshot();
        first.byId.put("old",work("old","2025-01-01"));
        UnifiedCatalogStore.save(context,first);
        AuthorWorksCache.Snapshot warm=AuthorWorksCache.read(context);
        assertTrue(warm.catalog.byId.containsKey("old"));
        assertSame(warm,AuthorWorksCache.peek(context));
        assertSame(warm,AuthorWorksCache.read(context));
        // Android AtomicFile's rename-over-existing has different behavior on the Windows host.
        // Replay a successful write with the same size and mtime, the case requiring a revision signal.
        Path file=MobileStoragePaths.dataFile(context,"unified-catalog-v1.json").toPath();
        FileTime oldTime=Files.getLastModifiedTime(file);
        String original=new String(Files.readAllBytes(file),StandardCharsets.UTF_8);
        String replacement=original.replace("\"old\"","\"new\"");
        assertNotEquals(original,replacement);
        Files.write(file,replacement.getBytes(StandardCharsets.UTF_8));
        Files.setLastModifiedTime(file,oldTime);
        assertTrue(UnifiedCatalogStore.load(context).byId.containsKey("new"));
        assertSame(warm,AuthorWorksCache.read(context));
        AuthorWorksCache.dataChanged();
        AuthorWorksCache.Snapshot changed=AuthorWorksCache.read(context);
        assertNotSame(warm,changed);
        assertTrue(changed.catalog.byId.containsKey("new"));
        assertTrue(changed.sequence>warm.sequence);
        assertFalse(AuthorWorksCache.fresh("fixture:pica",100));
        AuthorWorksCache.rememberSuccess("fixture:pica",100);
        assertTrue(AuthorWorksCache.fresh("fixture:pica",101));
        assertFalse(AuthorWorksCache.fresh("fixture:eh",101));
        assertFalse(AuthorWorksCache.fresh("fixture:pica",100+AuthorWorksCache.ONLINE_TTL_MS));
    }

    private static UnifiedCatalogStore.Entry work(String id,String updated) {
        UnifiedCatalogStore.Entry row=new UnifiedCatalogStore.Entry(id,"Fixture "+id,"合成作者");
        row.updatedAt=updated;
        return row;
    }

    private static TextView chapterCell(View v,String title){
        if(v instanceof android.widget.Button && title.equals(v.getContentDescription()))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                TextView found=chapterCell(group.getChildAt(i),title);
                if(found!=null)return found;
            }
        }
        return null;
    }

    private static TextView find(View root,String part) {
        if (root instanceof TextView && ((TextView)root).getText().toString().contains(part)) return (TextView)root;
        if (root instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)root;
            for (int i=0;i<group.getChildCount();i++) {
                TextView found=find(group.getChildAt(i),part);
                if (found!=null) return found;
            }
        }
        return null;
    }

    private static void put(Object object,String name,Object value) throws Exception {
        Field field=object.getClass().getDeclaredField(name);field.setAccessible(true);field.set(object,value);
    }

    private static Object get(Object object,String name) throws Exception {
        Field field=object.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(object);
    }

    private static void call(Object object,String name) throws Exception {
        Method method=object.getClass().getDeclaredMethod(name);method.setAccessible(true);method.invoke(object);
    }
}
