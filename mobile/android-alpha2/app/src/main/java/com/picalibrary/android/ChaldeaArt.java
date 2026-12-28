package com.picalibrary.android;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;

/** Two static expressions per tab, shared bitmap, no separate gesture targets. */
final class ChaldeaArt extends Drawable {
    private static Bitmap sheet,friend;
    private static final int[] cuts={0,434,895,1308,1774};
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Rect src;
    private final Bitmap image;
    private static synchronized Bitmap load(Context c,boolean fou){
        Bitmap b=fou?friend:sheet;
        if(b==null){
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inSampleSize=fou?8:2;
            b=BitmapFactory.decodeResource(c.getResources(),fou?R.drawable.qa_chaldea_fou:R.drawable.qa_chaldea_tabs,o);
            if(fou)friend=b;else sheet=b;
        }
        return b;
    }
    ChaldeaArt(Context c,int index,boolean selected){
        image=load(c,false);
        int half=image.getHeight()/2;
        src=new Rect(cuts[index]*image.getWidth()/1774,selected?half:0,
                     cuts[index+1]*image.getWidth()/1774,selected?half*2:half);
        if(!selected){
            ColorMatrix m=new ColorMatrix();m.setSaturation(.42f);
            paint.setColorFilter(new ColorMatrixColorFilter(m));paint.setAlpha(185);
        }
    }
    public void draw(Canvas canvas){
        Rect r=getBounds();float s=Math.min(r.width()/(float)src.width(),r.height()/(float)src.height());
        float dx=src.width()*s/2;
        canvas.drawBitmap(image,src,new RectF(r.exactCenterX()-dx,r.bottom-src.height()*s,r.exactCenterX()+dx,r.bottom),paint);
    }
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    public void setAlpha(int a){paint.setAlpha(a);invalidateSelf();}
    public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}
    static void type(TextView v,int weight){
        if(android.os.Build.VERSION.SDK_INT>=28)v.setTypeface(Typeface.create(Typeface.SANS_SERIF,weight,false));
        else v.setTypeface(Typeface.SANS_SERIF,weight>=600?Typeface.BOLD:Typeface.NORMAL);
        v.setLetterSpacing(.025f);
    }
    static ImageView fou(Context c){
        ImageView v=new ImageView(c);
        v.setTag("chaldea-fou");v.setImageBitmap(load(c,true));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }
    // The busy flag remains immediate. Show Fou only for waits long enough to notice.
    static View busy(Context c){
        if(!MashTheme.illustrated(c))return new ProgressBar(c);
        LinearLayout row=new LinearLayout(c){
            final Runnable reveal=()->{if(isShown())getChildAt(0).setVisibility(VISIBLE);};
            @Override protected void onVisibilityChanged(View child,int visibility){
                super.onVisibilityChanged(child,visibility);
                if(getChildCount()<1||reveal==null)return;
                removeCallbacks(reveal);
                getChildAt(0).setVisibility(GONE);
                if(visibility==VISIBLE)postDelayed(reveal,300);
            }
            protected void onDetachedFromWindow(){removeCallbacks(reveal);super.onDetachedFromWindow();}
        };
        row.setGravity(Gravity.CENTER);
        row.addView(fou(c),Ui.dp(c,54),Ui.dp(c,46));
        ProgressBar wait=new ProgressBar(c);
        wait.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        row.addView(wait,Ui.dp(c,22),Ui.dp(c,22));
        row.setMinimumHeight(Ui.dp(c,46));
        return row;
    }
}
