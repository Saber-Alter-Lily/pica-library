package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.TouchDelegate;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Process palette + compact widget primitives. ThemeStore owns persistence; this class owns rendering tokens. */
final class Ui {
    static int BG,SURFACE,NAV,PRIMARY,PRIMARY_SOFT,TEXT,MUTED,GOOD,GOOD_SOFT,WARN,WARN_SOFT,BAD,BAD_SOFT,ACTION,OUTLINE,PLACEHOLDER,FAVORITE;
    private static boolean dark;

    static { applyPalette(false); }
    private Ui(){}

    static void applyTheme(Context c){dark=ThemeStore.isDark(c);applyPalette(dark);TideTheme.apply(c,dark);MashTheme.apply(c,dark);ThemePackStore.applyToUi(c,dark);}
    static int contrastInk(int fill){return Color.luminance(fill)>.179?Color.BLACK:Color.WHITE;}
    static int onPrimary(){return contrastInk(PRIMARY);}
    // Keep the requested hue whenever possible. This only changes rendered ink, not the stored pack.
    static int readableInk(int preferred,int background){
        int fill=opaque(background);
        if(androidx.core.graphics.ColorUtils.calculateContrast(preferred,fill)>=4.5)return preferred;
        int end=contrastInk(fill),low=0,high=256;
        while(high-low>1){
            int mid=(high+low)/2;
            int candidate=androidx.core.graphics.ColorUtils.blendARGB(preferred,end,mid/256f);
            if(androidx.core.graphics.ColorUtils.calculateContrast(candidate,fill)>=4.5)high=mid;
            else low=mid;
        }
        return androidx.core.graphics.ColorUtils.blendARGB(preferred,end,high/256f);
    }
    static int favoriteInk(boolean saved){return readableInk(saved?FAVORITE:MUTED,ACTION);}
    static int actionRadius(Context c){return Math.min(TideTheme.active(c)?20:12,ThemePackStore.cardRadiusDp(c));}
    static boolean dark(){return dark;}
    static void applyWindow(Activity a){applyTheme(a);TideTheme.controls(a);Drawable themeBackground=ThemePackStore.backgroundDrawable(a);a.getWindow().getDecorView().setBackground(themeBackground!=null?themeBackground:new ColorDrawable(opaque(BG)));a.getWindow().setStatusBarColor(opaque(BG));a.getWindow().setNavigationBarColor(opaque(BG));int flags=View.SYSTEM_UI_FLAG_LAYOUT_STABLE;if(!dark)flags|=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;a.getWindow().getDecorView().setSystemUiVisibility(flags);}
    private static int opaque(int color){return Color.rgb(Color.red(color),Color.green(color),Color.blue(color));}

    private static void applyPalette(boolean night){
        TideTheme.Base classic=TideTheme.previewColors(0,0,night);
        BG=classic.bg;SURFACE=classic.surface;NAV=classic.nav;ACTION=classic.action;
        TEXT=classic.text;MUTED=classic.muted;
        if(night){
            PRIMARY=Color.rgb(208,188,255);PRIMARY_SOFT=Color.rgb(79,55,139);
            GOOD=Color.rgb(143,213,171);GOOD_SOFT=Color.rgb(24,58,40);WARN=Color.rgb(255,184,108);WARN_SOFT=Color.rgb(74,45,10);BAD=Color.rgb(255,180,171);BAD_SOFT=Color.rgb(96,20,16);
            OUTLINE=Color.rgb(73,69,79);PLACEHOLDER=Color.rgb(49,45,54);FAVORITE=Color.rgb(255,202,40);
        }else{
            PRIMARY=Color.rgb(103,80,164);PRIMARY_SOFT=Color.rgb(234,221,255);
            GOOD=Color.rgb(38,116,80);GOOD_SOFT=Color.rgb(217,240,226);WARN=Color.rgb(160,90,0);WARN_SOFT=Color.rgb(255,240,214);BAD=Color.rgb(179,38,30);BAD_SOFT=Color.rgb(249,222,220);
            OUTLINE=Color.rgb(121,116,126);PLACEHOLDER=Color.rgb(235,232,239);FAVORITE=Color.rgb(143,82,0);
        }
    }

    static int dp(Context c,int value){return (int)(value*c.getResources().getDisplayMetrics().density+0.5f);}
    static GradientDrawable rounded(int color,float radiusDp,Context c){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,(int)radiusDp));return d;}
    static GradientDrawable outlined(int fill,int stroke,float radiusDp,Context c){GradientDrawable d=rounded(fill,radiusDp,c);d.setStroke(dp(c,1),stroke);return d;}
    static TextView text(Context c,String s,float sp,int color,boolean bold){return textInternal(c,LocalizedText.ui(c,s),sp,color,bold);}
    static TextView rawText(Context c,String s,float sp,int color,boolean bold){return textInternal(c,s,sp,color,bold);}
    private static TextView textInternal(Context c,String s,float sp,int color,boolean bold){TextView v=new TextView(c);v.setText(s);v.setTextSize(sp);v.setTextColor(color);v.setTypeface(Typeface.DEFAULT,bold?Typeface.BOLD:Typeface.NORMAL);v.setLineSpacing(0,1.08f);return v;}
    static LinearLayout card(Context c){int radius=ThemePackStore.cardRadiusDp(c);LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(c,18),dp(c,16),dp(c,18),dp(c,16));l.setBackground(rounded(SURFACE,radius,c));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(dp(c,12),dp(c,7),dp(c,12),dp(c,7));l.setLayoutParams(p);return l;}
    static TextView pill(Context c,String label,int bg,int fg){TextView v=text(c,label,12,fg,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(c,10),dp(c,5),dp(c,10),dp(c,5));v.setBackground(rounded(bg,14,c));return v;}
    static void stylePill(TextView v,Context c,String label,int bg,int fg){v.setText(LocalizedText.ui(c,label));v.setTextColor(fg);v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);v.setBackground(rounded(bg,14,c));v.setPadding(dp(c,10),dp(c,5),dp(c,10),dp(c,5));}
    static Drawable pressable(Context c,int fill,int radius){
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        ReaderMenu menu=c instanceof ReaderActivity?ReaderMenu.of(c):null;
        states.addState(new int[]{-android.R.attr.state_enabled},rounded(menu==null?SURFACE:menu.surface,radius,c));
        states.addState(new int[]{android.R.attr.state_focused},outlined(fill,menu==null?PRIMARY:menu.accent,radius,c));
        states.addState(new int[]{},rounded(fill,radius,c));
        int ink=(PRIMARY & 0x00ffffff)|0x37000000;
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ink),states,rounded(Color.WHITE,radius,c));
    }
    private static android.content.res.ColorStateList actionText(){
        return new android.content.res.ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{MUTED,PRIMARY});
    }
    static Button button(Context c,String label,View.OnClickListener action,boolean compact){Button b=new Button(c);b.setText(LocalizedText.ui(c,label));b.setAllCaps(false);ReaderMenu menu=c instanceof ReaderActivity?ReaderMenu.of(c):null;
        b.setTextColor(menu!=null&&menu.override?new android.content.res.ColorStateList(
            new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{menu.muted,menu.accent}):actionText());b.setTextSize(compact?13f:14f);b.setMinWidth(dp(c,48));b.setMinimumWidth(dp(c,48));b.setMinHeight(dp(c,compact?44:48));b.setMinimumHeight(dp(c,compact?44:48));b.setStateListAnimator(null);b.setBackground(new android.graphics.drawable.InsetDrawable(pressable(c,menu==null?ACTION:menu.action,actionRadius(c)),dp(c,1)));b.setPadding(dp(c,compact?10:14),dp(c,7),dp(c,compact?10:14),dp(c,7));b.setOnClickListener(action);return b;}
    static Button foldHeader(Context c,String label,boolean primary,View.OnClickListener action){
        Button b=new Button(c);b.setText(LocalizedText.ui(c,label));b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);b.setOnClickListener(action);
        if(primary){
            b.setTextSize(14.5f);b.setTextColor(TEXT);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
            b.setMinHeight(dp(c,44));b.setMinimumHeight(dp(c,44));b.setPadding(dp(c,12),dp(c,7),dp(c,12),dp(c,7));
            b.setBackground(rounded(PRIMARY_SOFT,Math.min(12,ThemePackStore.cardRadiusDp(c)),c));
        }else{
            b.setTextSize(12.5f);b.setTextColor(MUTED);b.setTypeface(Typeface.DEFAULT,Typeface.NORMAL);
            b.setMinHeight(dp(c,38));b.setMinimumHeight(dp(c,38));b.setPadding(dp(c,16),dp(c,5),dp(c,10),dp(c,5));
            b.setBackground(outlined(SURFACE,OUTLINE,Math.min(10,ThemePackStore.cardRadiusDp(c)),c));
        }
        return b;
    }
    static Button infoButton(Context c,String title,String message){
        String localizedTitle=LocalizedText.ui(c,title), localizedMessage=LocalizedText.ui(c,message);
        Button b=new Button(c);b.setText("!");b.setAllCaps(false);b.setTextSize(10f);b.setTextColor(MUTED);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);int size=dp(c,24);b.setLayoutParams(new LinearLayout.LayoutParams(size,size));b.setPadding(0,0,0,0);b.setGravity(Gravity.CENTER);b.setBackground(outlined(SURFACE,OUTLINE,12,c));b.setContentDescription(c.getString(R.string.info_description,localizedTitle));b.setOnClickListener(v->new AlertDialog.Builder(c).setTitle(localizedTitle).setMessage(localizedMessage).setPositiveButton(R.string.common_ok,null).show());return b;
    }
    static LinearLayout headingWithInfo(Context c,String title,float sp,String help){
        LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);row.addView(text(c,title,sp,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));if(help!=null&&!help.trim().isEmpty()){LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(c,24),dp(c,24));hp.setMargins(dp(c,6),0,0,0);Button info=infoButton(c,title,help);info.setLayoutParams(hp);row.addView(info);row.post(()->{Rect hit=new Rect();info.getHitRect(hit);int extra=dp(c,12);hit.inset(-extra,-extra);row.setTouchDelegate(new TouchDelegate(hit,info));});}return row;
    }

    static ImageButton iconButton(Context c,int icon,String description,View.OnClickListener action){ImageButton b=new ImageButton(c);int size=dp(c,48);b.setLayoutParams(new LinearLayout.LayoutParams(size,size));b.setMinimumWidth(0);b.setMinimumHeight(0);b.setImageResource(icon);b.setColorFilter(PRIMARY);b.setBackground(pressable(c,ACTION,12));b.setPadding(dp(c,12),dp(c,12),dp(c,12),dp(c,12));b.setContentDescription(LocalizedText.ui(c,description));b.setScaleType(ImageButton.ScaleType.CENTER_INSIDE);b.setOnClickListener(action);return b;}
    static void styleField(EditText e,Context c){e.setTextColor(TEXT);e.setHintTextColor(MUTED);int r=Math.min(12,ThemePackStore.cardRadiusDp(c));android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();bg.addState(new int[]{android.R.attr.state_focused},outlined(SURFACE,PRIMARY,r,c));bg.addState(new int[]{},outlined(SURFACE,OUTLINE,r,c));e.setBackground(bg);e.setPadding(dp(c,12),dp(c,8),dp(c,12),dp(c,8));e.setMinHeight(dp(c,48));}
    static void gap(LinearLayout parent,Context c,int dp){View v=new View(c);v.setLayoutParams(parent.getOrientation()==LinearLayout.HORIZONTAL?new LinearLayout.LayoutParams(Ui.dp(c,dp),1):new LinearLayout.LayoutParams(1,Ui.dp(c,dp)));parent.addView(v);}
}
