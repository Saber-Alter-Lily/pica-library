package com.picalibrary.android;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Local base palette. Installed theme packs retain precedence and their own entitlement. */
final class TideTheme {
    private static final String PREF="qa-tide-v1";
    static int choice(Context c){return c.getSharedPreferences(PREF,0).getInt("ink",0);}
    static int corners(Context c){return c.getSharedPreferences(PREF,0).getInt("curve",16);}
    static int base(Context c){return Math.max(0,Math.min(2,c.getSharedPreferences(PREF,0).getInt("base",0)));}
    static String key(Context c){return choice(c)+":"+corners(c)+":"+base(c);}
    static final class Base {
        final int bg,nav,surface,action,text,muted;
        Base(int bg,int nav,int surface,int action,int text,int muted){
            this.bg=bg;this.nav=nav;this.surface=surface;this.action=action;this.text=text;this.muted=muted;
        }
    }
    static Base colors(int base,boolean night){
        if(base==1)return night
            ?new Base(0xff1b1613,0xff211b18,0xff2a221e,0xff3a302a,0xfffff1dc,0xffd5c0aa)
            :new Base(0xfff6eddc,0xfffff8eb,0xfffffaf0,0xfff1e4cf,0xff34271d,0xff665544);
        if(base==2)return night
            ?new Base(0xff000000,0xff000000,0xff141414,0xff272727,0xfffafafa,0xffc1c1c1)
            :new Base(0xffffffff,0xfffafafa,0xfff6f6f6,0xffededed,0xff191919,0xff555555);
        return night
            ?new Base(0xff0b151e,0xff101e29,0xff152532,0xff203341,0xffedf6f6,0xffb2c5cd)
            :new Base(0xfff6f6f1,0xfffdfdf9,0xffffffff,0xffeaf0ee,0xff152724,0xff526563);
    }
    static boolean active(Context c){return choice(c)>0&&!MashTheme.active(c)&&ThemePackStore.activeId(c).isEmpty();}
    static int collectionRadius(Context c){
        return active(c)||!ThemePackStore.activeId(c).isEmpty()?ThemePackStore.cardRadiusDp(c):14;
    }
    static Base previewColors(int ink,int base,boolean night){
        if(ink!=0)return colors(base,night);
        return night?new Base(0xff121116,0xff18151d,0xff1e1b23,0xff2b2730,0xfff4eff7,0xffc7c1cc)
            :new Base(0xfff6f4fa,0xfff3f1f5,0xffffffff,0xffe7e4ea,0xff201e24,0xff68636e);
    }
    static String label(Context c,int i){
        switch(i){
            case 1:return LocalizedText.ui(c,"青瓷","Jade","青磁");
            case 2:return LocalizedText.ui(c,"霞光","Rose","薄紅");
            case 3:return LocalizedText.ui(c,"琥珀","Amber","琥珀");
            default:return LocalizedText.ui(c,"原版","Classic","標準");
        }
    }
    static int ink(int i,boolean night){
        if(i==2)return night?0xffffb2c2:0xff942d51;
        if(i==3)return night?0xffffcd87:0xff854912;
        return night?0xff85e1d1:0xff006558;
    }
    static int shade(int i,boolean night){
        if(i==2)return night?0xff4e293f:0xffffe3eb;
        if(i==3)return night?0xff493523:0xffffecd0;
        return night?0xff133e43:0xffd9f3eb;
    }
    private static final java.util.WeakHashMap<Activity,Long> applied=new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<Activity,android.content.res.Resources.Theme> originalThemes=new java.util.WeakHashMap<>();
    static void controls(Activity a){
        int tone=active(a)?choice(a):0;
        boolean night=ThemeStore.isDark(a)||ReaderMenu.enabled(a);
        int style=tone==1?(night?R.style.TideJadeDark:R.style.TideJadeLight):
            tone==2?(night?R.style.TideRoseDark:R.style.TideRoseLight):
            tone==3?(night?R.style.TideAmberDark:R.style.TideAmberLight):ReaderMenu.enabled(a)&&!ThemeStore.isDark(a)?R.style.ReaderClassicDark:0;
        if(MashTheme.active(a))style=night?R.style.ChaldeaNight:R.style.ChaldeaDay;
        int curve=corners(a);
        int shape=curve==8?R.style.TideCrisp:curve==24?R.style.TideRound:R.style.TideSoft;
        int background=tone==0?0:base(a);
        int paper=background==1?(night?R.style.TideBasePaperDark:R.style.TideBasePaperLight)
                :background==2?(night?R.style.TideBaseMonoDark:R.style.TideBaseMonoLight)
                :(night?R.style.TideBaseMistDark:R.style.TideBaseMistLight);
        long key=style==0?0L:((long)style<<32)|((long)background<<8)|curve;
        if(applied.getOrDefault(a,0L)==key)return;
        android.content.res.Resources.Theme original=originalThemes.get(a);
        if(original==null){
            original=a.getResources().newTheme();original.setTo(a.getTheme());originalThemes.put(a,original);
        }else a.getTheme().setTo(original);
        if(style==0){applied.remove(a);originalThemes.remove(a);return;}
        a.getTheme().applyStyle(paper,true);
        a.getTheme().applyStyle(style,true);
        a.getTheme().applyStyle(shape,true);
        applied.put(a,key);
    }
    static void apply(Context c,boolean night){
        if(!active(c))return;
        int i=choice(c);
        int background=base(c);
        Base palette=colors(background,night);
        Ui.BG=palette.bg;Ui.NAV=palette.nav;Ui.SURFACE=palette.surface;Ui.ACTION=palette.action;
        Ui.OUTLINE=background==0?(night?0xff536c78:0xff839794):(night?0xff827b75:0xff857e77);
        Ui.TEXT=palette.text;Ui.MUTED=palette.muted;
        Ui.PLACEHOLDER=background==0?(night?0xff223948:0xffe3eae8):palette.action;
        Ui.PRIMARY=ink(i,night);Ui.PRIMARY_SOFT=shade(i,night);
        Ui.FAVORITE=night?0xffffcc80:0xff925002;
    }
    private static String t(Context c,String zh,String en,String ja){return LocalizedText.ui(c,zh,en,ja);}
    private static LinearLayout column(Context c){
        LinearLayout box=new LinearLayout(c);box.setOrientation(LinearLayout.VERTICAL);return box;
    }
    private static void equal(LinearLayout row,View v){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
        p.setMargins(Ui.dp(row.getContext(),2),0,Ui.dp(row.getContext(),2),0);row.addView(v,p);
    }
    static int[] current(Context c){
        String mode=ThemeStore.mode(c);
        return new int[]{choice(c),corners(c),"light".equals(mode)?1:"dark".equals(mode)?2:0,base(c)};
    }
    static View editor(Activity a,LinearLayout panel,int[] draft,boolean builtin,boolean open){
        int[] original=current(a);
        LinearLayout modes=new LinearLayout(a);panel.addView(modes);
        Ui.gap(panel,a,14);
        LinearLayout preview=column(a);
        int pad=Ui.dp(a,10);
        preview.setPadding(pad,pad,pad,pad);
        if(builtin)panel.addView(preview);
        LinearLayout swatches=new LinearLayout(a),shape=new LinearLayout(a);
        LinearLayout bases=new LinearLayout(a),extras=column(a);
        extras.setVisibility(open?View.VISIBLE:View.GONE);
        Button toggle=Ui.button(a,"",v->{},true);
        toggle.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        if(builtin){
            Ui.gap(panel,a,18);
            panel.addView(Ui.text(a,t(a,"墨潮 · 配色","Ink Tide · Palette","墨潮 · 配色"),14,Ui.MUTED,true));
            Ui.gap(panel,a,6);panel.addView(swatches);Ui.gap(panel,a,8);
            panel.addView(toggle,new LinearLayout.LayoutParams(-1,-2));panel.addView(extras);
            Ui.gap(extras,a,6);extras.addView(bases);Ui.gap(extras,a,6);extras.addView(shape);
        }
        LinearLayout actions=new LinearLayout(a);
        panel.addView(actions);
        actions.setPadding(0,Ui.dp(a,16),0,0);
        Button save=Ui.button(a,t(a,"应用","Apply","適用"),v->{
            if(builtin&&ThemePackStore.activeId(a).isEmpty())
                a.getSharedPreferences(PREF,0).edit().putInt("ink",draft[0]).putInt("curve",draft[1]).putInt("base",draft[3]).apply();
            if(original[2]!=draft[2])ThemeStore.setMode(a,ThemeStore.MODES[draft[2]]);
            a.recreate();
        },true);
        int[] radii={8,16,24};
        String[] names={t(a,"利落","Crisp","直線"),t(a,"柔和","Soft","柔らか"),t(a,"圆润","Round","丸み")};
        String[] modesText={t(a,"跟随系统","System","自動"),t(a,"浅色","Light","ライト"),t(a,"深色","Dark","ダーク")};
        Runnable paint=()->{
            boolean night=draft[2]==2||(draft[2]==0&&
                (android.content.res.Resources.getSystem().getConfiguration().uiMode&48)==32);
            MashTheme.preview(panel,night);
            int i=draft[0],radius=i==0?14:draft[1];
            int accent=i==0?(night?0xffd0bcff:0xff6750a4):ink(i,night);
            int soft=i==0?(night?0xff4f378b:0xffeaddff):shade(i,night);
            if(!builtin){accent=Ui.PRIMARY;soft=Ui.PRIMARY_SOFT;}
            preview.removeAllViews();
            Base p=previewColors(i,draft[3],night);
            preview.setBackground(Ui.outlined(p.bg,p.action,16,a));
            LinearLayout book=new LinearLayout(a);book.setGravity(Gravity.CENTER_VERTICAL);
            int inset=Ui.dp(a,12);
            book.setPadding(inset,inset,inset,inset);
            book.setBackground(Ui.rounded(p.surface,radius,a));
            book.setTag("theme-card-preview");
            ImageView jacket=new ImageView(a);
            jacket.setImageDrawable(new TitleCoverDrawable(t(a,"潮汐来信","Sea Letters","潮の便り"),"tide",soft,accent));
            book.addView(jacket,new LinearLayout.LayoutParams(Ui.dp(a,62),Ui.dp(a,89)));
            Ui.gap(book,a,14);
            LinearLayout details=column(a);
            details.addView(Ui.text(a,t(a,"效果预览  ·  62%","Preview  ·  62%","プレビュー  ·  62%"),11,accent,false));
            Ui.gap(details,a,4);
            details.addView(Ui.text(a,t(a,"潮汐来信","Sea Letters","潮の便り"),19,p.text,true));
            Ui.gap(details,a,5);
            details.addView(Ui.text(a,t(a,"第 8 章  ·  海岸线","Chapter 8  ·  Coastline","第8章  ·  海岸線"),13,p.muted,false));
            Ui.gap(details,a,10);
            android.widget.ProgressBar line=new android.widget.ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
            line.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
            line.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf((accent&0xffffff)|0x30000000));
            line.setProgress(62);details.addView(line,new LinearLayout.LayoutParams(-1,Ui.dp(a,6)));
            book.addView(details,new LinearLayout.LayoutParams(0,-2,1));preview.addView(book);
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            String[] tones={t(a,"原调","Default","標準色"),t(a,"暖纸","Paper","暖色紙"),
                night?t(a,"纯黑","Black","純黒"):t(a,"纯白","White","純白")};
            boolean expanded=extras.getVisibility()==View.VISIBLE;
            boolean custom=i!=0;
            toggle.setVisibility(custom?View.VISIBLE:View.GONE);
            extras.setVisibility(custom&&expanded?View.VISIBLE:View.GONE);
            toggle.setText(t(a,"底色与圆角","Base & corners","背景と角丸")+"    "+tones[draft[3]]+" · "+names[draft[1]==8?0:draft[1]==24?2:1]+(expanded?"  ▴":"  ▾"));
            for(int n=0;n<3;n++){
                Button b=(Button)bases.getChildAt(n);b.setText(tones[n]);
                mark(b,n==draft[3],accent,soft);
            }
            for(int n=0;n<3;n++)mark((Button)modes.getChildAt(n),n==draft[2],accent,soft);
            for(int n=0;n<4;n++){
                Button button=(Button)swatches.getChildAt(n);
                mark(button,n==i,accent,soft);
                int color=n==i?accent:n==0?(Ui.dark()?0xffd0bcff:0xff6750a4):ink(n,Ui.dark());
                android.text.SpannableString text=new android.text.SpannableString("● "+label(a,n));
                text.setSpan(new android.text.style.ForegroundColorSpan(color),0,1,0);
                button.setText(text);
            }
            for(int n=0;n<3;n++)mark((Button)shape.getChildAt(n),radii[n]==radius,accent,soft);
            actions.setVisibility(java.util.Arrays.equals(original,draft)?View.GONE:View.VISIBLE);
            save.setBackground(Ui.pressable(a,accent,12));save.setTextColor(Ui.contrastInk(accent));
        };
        for(int n=0;n<3;n++){
            int index=n;
            equal(modes,Ui.button(a,modesText[n],v->{draft[2]=index;paint.run();},true));
            equal(shape,Ui.button(a,names[n],v->{draft[1]=radii[index];paint.run();},true));
            equal(bases,Ui.button(a,"",v->{draft[3]=index;paint.run();},true));
            shape.getChildAt(n).setTag("curve"+radii[n]);bases.getChildAt(n).setTag("base"+n);
        }
        for(int n=0;n<4;n++){
            int index=n;
            Button b=Ui.button(a,label(a,n),v->{draft[0]=index;paint.run();},true);
            b.setPadding(0,0,0,0);
            b.setContentDescription(label(a,index));
            equal(swatches,b);
        }
        equal(actions,Ui.button(a,t(a,"撤销","Revert","元に戻す"),v->{
            System.arraycopy(original,0,draft,0,original.length);paint.run();
        },true));
        toggle.setOnClickListener(v->{extras.setVisibility(extras.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);paint.run();});
        equal(actions,save);paint.run();
        return extras;
    }
    private static void mark(Button b,boolean selected,int accent,int soft){
        b.setSelected(selected);b.setTextColor(selected?accent:Ui.MUTED);
        b.setTypeface(Typeface.DEFAULT,selected?Typeface.BOLD:Typeface.NORMAL);
        b.setBackground(selected?Ui.outlined(soft,accent,12,b.getContext()):Ui.pressable(b.getContext(),Ui.ACTION,12));
    }
}
