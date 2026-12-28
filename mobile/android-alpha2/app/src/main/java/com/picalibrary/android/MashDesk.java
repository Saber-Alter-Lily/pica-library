package com.picalibrary.android;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.*;

/** Small marks on existing controls. Never takes over their listeners or tap targets. */
final class MashDesk {
    private MashDesk(){}
    private static final int GLASSES=0, FILTER=1, SORT=2, BELL=3, UNREAD=4;
    static void search(EditText edit){
        Context c=edit.getContext();
        if(!MashTheme.active(c))return;
        int line=Ui.dark()?0xff484662:0xffdfd9ef;
        StateListDrawable shape=new StateListDrawable();
        shape.addState(new int[]{android.R.attr.state_focused},Ui.outlined(Ui.SURFACE,Ui.PRIMARY,18,c));
        shape.addState(new int[]{},Ui.outlined(Ui.SURFACE,line,18,c));
        edit.setBackground(shape);
        edit.setPadding(Ui.dp(c,15),Ui.dp(c,8),Ui.dp(c,12),Ui.dp(c,8));
        edit.setTextSize(15);
        mark(edit,GLASSES,23);
        edit.setCompoundDrawablePadding(Ui.dp(c,10));
    }
    private static void mark(TextView v,int kind,int size){
        int px=Ui.dp(v.getContext(),size);
        Symbol icon=new Symbol(kind,v);
        icon.setBounds(0,0,px,px);
        v.setCompoundDrawablesRelative(icon,null,null,null);
        v.setCompoundDrawablePadding(Ui.dp(v.getContext(),5));
    }
    private static boolean roomy(Context c){
        android.content.res.Configuration cfg=c.getResources().getConfiguration();
        return cfg.screenWidthDp>=350*Math.max(1f,cfg.fontScale)&&cfg.screenHeightDp>=520
                &&"zh".equals(cfg.getLocales().get(0).getLanguage());
    }
    static void tools(LinearLayout row,Button filter,Button sort,Button updates,boolean active){
        Context c=row.getContext();
        if(!MashTheme.active(c))return;
        row.setBackground(Ui.rounded(Ui.SURFACE,16,c));
        row.setPadding(Ui.dp(c,2),0,Ui.dp(c,2),0);
        for(Button b:new Button[]{filter,sort,updates}){
            b.setPadding(Ui.dp(c,3),Ui.dp(c,6),Ui.dp(c,3),Ui.dp(c,6));
            b.setTextColor(Ui.TEXT);
            b.setBackground(Ui.pressable(c,Color.TRANSPARENT,14));
        }
        if(active){
            filter.setTextColor(Ui.PRIMARY);
            filter.setBackground(Ui.pressable(c,Ui.PRIMARY_SOFT,14));
        }
        if(roomy(c)){
            if(!active)mark(filter,FILTER,16);
            mark(sort,SORT,16);
            mark(updates,BELL,16);
        }
    }
    static void updates(Button b,boolean unread){
        Context c=b.getContext();
        if(!MashTheme.active(c))return;
        b.setTextColor(unread?Ui.FAVORITE:Ui.TEXT);
        if(roomy(c)&&(!unread||c.getResources().getConfiguration().screenWidthDp>=402))
            mark(b,unread?UNREAD:BELL,16);
        else b.setCompoundDrawablesRelative(null,null,null,null);
    }
    static void counter(TextView label){
        Context c=label.getContext();
        if(!MashTheme.active(c))return;
        label.setTextSize(12);
        label.setPadding(0,Ui.dp(c,6),Ui.dp(c,3),Ui.dp(c,3));
        label.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        label.setBackground(new Rule(label));
    }
    private abstract static class Ink extends Drawable {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Ink(){p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
        @Override public void setAlpha(int a){p.setAlpha(a);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private static final class Symbol extends Ink {
        final int kind;
        final Path bell=new Path();
        final TextView owner;
        Symbol(int k,TextView view){
            owner=view;
            kind=k;
            if(k==BELL||k==UNREAD){
                bell.moveTo(4,17);bell.cubicTo(8,13,3,4,12,4);
                bell.cubicTo(21,4,16,13,20,17);bell.close();
            }
        }
        @Override public boolean isStateful(){return kind==GLASSES;}
        private boolean focus;
        @Override protected boolean onStateChange(int[] states){
            boolean now=false;
            for(int s:states)if(s==android.R.attr.state_focused)now=true;
            if(focus==now)return false;
            focus=now;invalidateSelf();return true;
        }
        @Override public void draw(Canvas g){
            Rect b=getBounds();g.save();g.translate(b.left,b.top);
            // Compound drawables otherwise sit at the far edge of a weighted Button.
            // Offset only the drawing, leaving the full button tappable.
            android.text.Layout l=owner.getLayout();
            if(owner instanceof Button&&l!=null&&l.getLineCount()==1
                    &&owner.getLayoutDirection()==android.view.View.LAYOUT_DIRECTION_LTR)
                g.translate(Math.max(0,l.getLineLeft(0)),0);
            g.scale(b.width()/24f,b.height()/24f);
            p.setColor(kind==UNREAD||focus?Ui.FAVORITE:Ui.PRIMARY);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(kind==GLASSES?1.65f:1.9f);
            switch(kind){
                case GLASSES:
                    g.drawRoundRect(2,9,10,16,2.8f,2.8f,p);
                    g.drawRoundRect(14,9,22,16,2.8f,2.8f,p);
                    g.drawLine(10,11.5f,14,11.5f,p);
                    g.drawLine(1,8,2.5f,10,p);g.drawLine(23,8,21.5f,10,p);
                    if(focus){g.drawLine(17,13,18.7f,11.3f,p);}
                    break;
                case SORT:
                    g.drawLine(8,4,8,20,p);g.drawLine(4,8,8,4,p);
                    g.drawLine(16,4,16,20,p);g.drawLine(16,20,20,16,p);break;
                case FILTER:
                    g.drawLine(3,7,7,7,p);g.drawCircle(9.5f,7,2.5f,p);g.drawLine(12,7,21,7,p);
                    g.drawLine(3,17,12,17,p);g.drawCircle(14.5f,17,2.5f,p);g.drawLine(17,17,21,17,p);break;
                default:
                    g.drawPath(bell,p);g.drawLine(12,2,12,4,p);
                    g.drawArc(9,15,15,21,35,110,false,p);
                    if(kind==UNREAD){p.setStyle(Paint.Style.FILL);g.drawCircle(19,5,3,p);}
            }
            g.restore();
        }
    }
    static void pages(TextView label,int index,int total){
        if(!MashTheme.active(label.getContext()))return;
        boolean show=total>1&&total<=12&&index>=0&&index<total;
        label.setPadding(0,0,0,show?Ui.dp(label.getContext(),8):0);
        label.setBackground(show?new Orbit(label,index,total):null);
    }
    private static final class Orbit extends Ink {
        final int selected,total;
        final float u;
        final TextView host;
        Orbit(TextView host,int selected,int total){
            this.host=host;this.selected=selected;this.total=total;
            u=host.getResources().getDisplayMetrics().density;
        }
        @Override public void draw(Canvas g){
            Rect b=getBounds();
            android.text.Layout l=host.getLayout();
            if(l==null||l.getHeight()+9*u>b.height())return;
            float step=Math.min(11*u,(b.width()-10*u)/(total-1));
            if(step<6*u)return;
            float start=b.exactCenterX()-step*(total-1)/2f;
            float y=b.bottom-4.5f*u;
            p.setColor(Ui.OUTLINE);p.setStrokeWidth(.5f*u);
            g.drawLine(start,y,start+(total-1)*step,y,p);
            for(int i=0;i<total;i++){
                float x=start+i*step;
                if(i!=selected){g.drawCircle(x,y,1.4f*u,p);continue;}
                g.save();g.rotate(45,x,y);
                p.setColor(Ui.FAVORITE);g.drawRect(x-2.3f*u,y-2.3f*u,x+2.3f*u,y+2.3f*u,p);
                p.setColor(Ui.OUTLINE);g.restore();
            }
        }
    }
    private static final class Rule extends Ink {
        final TextView label;
        final float u;
        Rule(TextView v){label=v;u=v.getResources().getDisplayMetrics().density;}
        @Override public void draw(Canvas g){
            android.text.Layout layout=label.getLayout();
            if(layout==null||layout.getLineCount()!=1||label.getLayoutDirection()==android.view.View.LAYOUT_DIRECTION_RTL)return;
            float y=getBounds().exactCenterY()+1.5f*u;
            float end=getBounds().width()-layout.getLineWidth(0)-18*u;
            if(end<50*u)return;
            p.setColor(Ui.dark()?0xff504966:0xffd8cee7);p.setStrokeWidth(.75f*u);
            g.drawLine(4*u,y,end,y,p);
            p.setColor(Ui.PRIMARY);g.save();g.rotate(45,12*u,y);
            g.drawRect(10*u,y-2*u,14*u,y+2*u,p);g.restore();
            p.setColor(Ui.FAVORITE);g.drawCircle(21*u,y,1.3f*u,p);
        }
    }
}
