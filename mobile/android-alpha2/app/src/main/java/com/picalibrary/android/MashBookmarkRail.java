package com.picalibrary.android;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.List;
import java.util.Objects;

/** A visual layer only. SeekBar keeps its full drag area and the reader owns all page changes. */
final class MashBookmarkRail extends Drawable {
    static final int ROSE=0xffff94aa;
    static final int CRIMSON=0xffa73352;
    private final SeekBar bar;
    private final Path ribbon=flag();
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float unit;
    private final int[] positions=new int[PersonalReadingMarks.MAX_BOOKMARKS];
    private int count,pages;
    private String source,chapter;
    private List<PersonalReadingMarks.Bookmark> snapshot;

    MashBookmarkRail(SeekBar bar){
        this.bar=bar;
        unit=bar.getResources().getDisplayMetrics().density;
        ink.setColor(ROSE);
    }

    // Bookmarks are read as a new snapshot on a mutation or resume, never on a page turn.
    void bind(List<PersonalReadingMarks.Bookmark> marks,String kind,String episode,int total){
        if(snapshot==marks&&pages==total&&Objects.equals(source,kind)&&Objects.equals(chapter,episode))return;
        snapshot=marks;source=kind;chapter=episode;pages=total;count=0;
        if(total>1&&episode!=null)for(PersonalReadingMarks.Bookmark mark:marks){
            if(mark.source.equals(kind)&&mark.chapter.equals(episode)&&mark.page>=0&&mark.page<total)
                positions[count++]=mark.page;
            if(count==positions.length)break;
        }
        invalidateSelf();
    }
    private static Path flag(){
        Path path=new Path();
        path.moveTo(0,0);path.lineTo(8,0);path.lineTo(8,12);
        path.lineTo(4,9);path.lineTo(0,12);path.close();
        return path;
    }
    static void titleFlag(TextView title,boolean dark){
        ShapeDrawable badge=new ShapeDrawable(new PathShape(flag(),8,12));
        badge.getPaint().setColor(dark?ROSE:CRIMSON);
        badge.setBounds(0,0,Ui.dp(title.getContext(),8),Ui.dp(title.getContext(),12));
        title.setCompoundDrawablesRelative(badge,null,null,null);
        title.setCompoundDrawablePadding(Ui.dp(title.getContext(),6));
    }
    @Override public void draw(Canvas canvas){
        if(count==0)return;
        // The shield's 10dp offset is half its width. Keep the silk above the thumb.
        float left=bar.getPaddingLeft();
        float span=bar.getWidth()-left-bar.getPaddingRight();
        if(span<=0)return;
        boolean rtl=bar.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
        float scale=unit*.625f;
        float y=Math.max(0,bar.getHeight()*.5f-unit*18.5f);
        for(int i=0;i<count;i++){
            float t=(float)positions[i]/(pages-1);
            float center=left+(rtl?1f-t:t)*span;
            int save=canvas.save();
            canvas.translate(center-4*scale,y);canvas.scale(scale,scale);
            canvas.drawPath(ribbon,ink);canvas.restoreToCount(save);
        }
    }
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    @Override public void setAlpha(int value){ink.setAlpha(value);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){ink.setColorFilter(filter);invalidateSelf();}
}
