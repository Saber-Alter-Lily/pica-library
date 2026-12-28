package com.picalibrary.android;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.widget.Button;
import java.util.*;

/** Visual cue only: never intercepts the chapter's click or download long press. */
final class ChapterRibbon extends Drawable {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final float density;
    private final boolean rtl;
    private ChapterRibbon(Button cell){
        density=cell.getResources().getDisplayMetrics().density;
        rtl=cell.getLayoutDirection()==android.view.View.LAYOUT_DIRECTION_RTL;
        ReaderMenu palette=ReaderMenu.of(cell.getContext());
        int tint=MashTheme.active(cell.getContext())?(palette.override||Ui.dark()?MashBookmarkRail.ROSE:MashBookmarkRail.CRIMSON):palette.accent;
        ink.setColor(Ui.readableInk(tint,cell.isSelected()?palette.soft:palette.action));
    }
    static Set<String> chapters(List<PersonalReadingMarks.Bookmark> marks,String source){
        Set<String> result=new HashSet<>();
        for(PersonalReadingMarks.Bookmark mark:marks)if(mark.source.equals(source))result.add(mark.chapter);
        return result;
    }
    static void bind(Button cell,String description,boolean marked){
        cell.setForeground(marked?new ChapterRibbon(cell):null);
        cell.setContentDescription(description+(marked?LocalizedText.ui(cell.getContext(),
                " · 有书签"," · Bookmarked"," · しおりあり"):""));
    }
    @Override public void draw(Canvas c){
        Rect b=getBounds();
        float x=rtl?b.left+8*density:b.right-15*density;
        float y=b.top+3*density;
        path.reset();
        path.moveTo(x,y);
        path.lineTo(x+7*density,y);
        path.lineTo(x+7*density,y+10*density);
        path.lineTo(x+3.5f*density,y+7*density);
        path.lineTo(x,y+10*density);
        path.close();
        c.drawPath(path,ink);
    }
    @Override public void setAlpha(int alpha){ink.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){ink.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
