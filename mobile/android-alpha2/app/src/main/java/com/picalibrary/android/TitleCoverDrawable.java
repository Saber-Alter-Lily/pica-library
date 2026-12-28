package com.picalibrary.android;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

/** Temporary book jacket, drawn at view size. Never persists or fetches a page. */
final class TitleCoverDrawable extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint ink=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final int base,accent;
    private final String title;
    private StaticLayout lines;
    // A hardware-accelerated list can reuse a display list while moving an
    // offscreen card into view, without calling Drawable.draw() a second time.
    // Watch the window's next visible frame instead. Never force a redraw loop.
    void onVisibleDraw(ImageView view,Runnable request){
        watchVisibility(view,request,false);
    }
    // A ranking row can outlive a temporary outage without ever being rebound.
    // Allow only one recovery per binding, and never just because another frame ran.
    private boolean recoveryUsed;
    void onVisibleReturn(ImageView view,Runnable request){
        if(recoveryUsed||view.getDrawable()!=this)return;
        recoveryUsed=true;
        watchVisibility(view,request,true);
    }
    private void watchVisibility(ImageView view,Runnable request,boolean waitForExit){
        if(view.getDrawable()!=this)return;
        final class Pending implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener {
            ViewTreeObserver tree;
            boolean left=!waitForExit||!visible(view);
            final Rect bounds=new Rect();
            void remove(){
                if(tree!=null&&tree.isAlive())tree.removeOnPreDrawListener(this);
                tree=null;
            }
            @Override public void onViewAttachedToWindow(View target){
                remove();
                if(view.getDrawable()!=TitleCoverDrawable.this){view.removeOnAttachStateChangeListener(this);return;}
                tree=view.getViewTreeObserver();
                tree.addOnPreDrawListener(this);
            }
            @Override public void onViewDetachedFromWindow(View target){left=true;remove();}
            @Override public boolean onPreDraw(){
                if(tree==null)return true;
                boolean matches=view.getDrawable()==TitleCoverDrawable.this;
                if(matches){
                    if(!visible(view,bounds)){left=true;return true;}
                    if(!left)return true;
                }
                remove();
                view.removeOnAttachStateChangeListener(this);
                if(matches)view.post(request);
                return true;
            }
        }
        Pending pending=new Pending();
        view.addOnAttachStateChangeListener(pending);
        if(view.isAttachedToWindow())pending.onViewAttachedToWindow(view);
        view.postInvalidateOnAnimation();
    }
    static boolean visible(ImageView view){
        return visible(view,new Rect());
    }
    private static boolean visible(ImageView view,Rect bounds){
        return view.isAttachedToWindow()&&view.isShown()
                &&(!view.isLaidOut()||view.getGlobalVisibleRect(bounds));
    }
    private int opacity=255;

    TitleCoverDrawable(String name,String id){
        this(name,id,Ui.SURFACE,Ui.PRIMARY);
    }
    TitleCoverDrawable(String name,String id,int paper,int color){
        title=name==null?"":name.trim();
        int seed=Math.floorMod(id.hashCode(),5);
        base=blend(paper,color,0.09f+seed*0.024f);
        accent=blend(paper,color,0.35f+seed*0.04f);
        ink.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        ink.setTextSize(title.length()<=5?47:36);
        ink.setColor(paper==Ui.SURFACE?Ui.TEXT:Ui.contrastInk(base));
    }
    private static int blend(int a,int b,float f){
        return Color.rgb(Math.round(Color.red(a)*(1-f)+Color.red(b)*f),
                Math.round(Color.green(a)*(1-f)+Color.green(b)*f),
                Math.round(Color.blue(a)*(1-f)+Color.blue(b)*f));
    }
    @Override public void draw(Canvas c){
        Rect bounds=getBounds();
        if(bounds.isEmpty())return;
        int checkpoint=c.save();
        c.translate(bounds.left,bounds.top);
        c.scale(bounds.width()/280f,bounds.height()/400f);
        paint.setColor(base);paint.setAlpha(opacity);
        c.drawRoundRect(0,0,280,400,12,12,paint);
        paint.setColor(accent);paint.setAlpha(opacity);
        c.drawRect(16,0,19,400,paint);
        c.drawRect(48,75,114,79,paint);
        c.drawRect(48,327,248,329,paint);
        c.drawRect(211,0,241,50,paint);
        paint.setColor(base);paint.setAlpha(opacity);
        c.save();c.rotate(45,226,56);
        c.drawRect(215,45,237,67,paint);c.restore();
        if(lines==null){
            String text=title.isEmpty()?"···":title;
            lines=StaticLayout.Builder.obtain(text,0,text.length(),ink,204)
                    .setIncludePad(false).setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build();
        }
        c.translate(46,199-lines.getHeight()/2f);lines.draw(c);
        c.restoreToCount(checkpoint);
    }
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    @Override public void setAlpha(int value){opacity=value;ink.setAlpha(value);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter value){paint.setColorFilter(value);ink.setColorFilter(value);invalidateSelf();}
}
