package com.picalibrary.android;

import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class,qualifiers="zh-rCN-w360dp-h740dp-mdpi")
public class MashBookmarkRailTest {
    private final Context context=RuntimeEnvironment.getApplication();
    private final SeekBar bar=new SeekBar(context);
    private final MashBookmarkRail rail=new MashBookmarkRail(bar);
    private static PersonalReadingMarks.Bookmark mark(String source,String chapter,int page){
        return new PersonalReadingMarks.Bookmark("id",source,chapter,"",1,page,"");
    }
    private List<Float> drawn(){
        List<Float> x=new ArrayList<>();
        rail.draw(new Canvas(){
            @Override public void translate(float dx,float dy){x.add(dx+2.5f);}
        });
        return x;
    }
    @Before public void layout(){
        bar.setPadding(10,0,20,0);
        bar.layout(0,0,330,38);
        bar.setForeground(rail);
    }
    @Test public void onlyExactChapterWithinRangeAtTrueTrackPositions(){
        List<PersonalReadingMarks.Bookmark> marks=Arrays.asList(
                mark("jm","a",0),mark("remote","a",1),mark("jm","a",1),
                mark("jm","b",3),mark("jm","a",4),mark("jm","a",5));
        rail.bind(marks,"jm","a",5);
        assertEquals(Arrays.asList(10f,85f,310f),drawn());
        rail.bind(marks,"jm",null,0);
        assertTrue(drawn().isEmpty());
        rail.bind(marks,"jm","b",5);
        assertEquals(Collections.singletonList(235f),drawn());
        rail.bind(marks,"remote","a",5);
        assertEquals(Collections.singletonList(85f),drawn());
        rail.bind(marks,"jm","a",1);
        assertTrue(drawn().isEmpty());
    }
    @Test public void addRemoveAndUndoUpdateOneRailWithoutChangingReaderPosition(){
        String work="mash-bookmarks-qa";
        bar.setMax(6);bar.setProgress(3);
        PersonalReadingMarks.Bookmark m=PersonalReadingMarks.add(context,work,"phone","b","",1,4);
        assertNotNull(m);
        rail.bind(PersonalReadingMarks.bookmarks(context,work),"phone","b",7);
        assertEquals(Collections.singletonList(210f),drawn());
        PersonalReadingMarks.remove(context,work,m.id);
        rail.bind(PersonalReadingMarks.bookmarks(context,work),"phone","b",7);
        assertTrue(drawn().isEmpty());
        assertTrue(PersonalReadingMarks.restore(context,work,m));
        rail.bind(PersonalReadingMarks.bookmarks(context,work),"phone","b",7);
        assertEquals(Collections.singletonList(210f),drawn());
        assertEquals(3,bar.getProgress());
        assertSame(rail,bar.getForeground());
    }
    @Test public void ribbonIsPartOfTheTitleNotAnExtraTapTarget(){
        TextView title=new TextView(context);
        title.setText("第 9 页");
        MashBookmarkRail.titleFlag(title,false);
        assertNotNull(title.getCompoundDrawablesRelative()[0]);
        assertEquals("第 9 页",title.getText().toString());
        assertFalse(title.isClickable());
    }
}
