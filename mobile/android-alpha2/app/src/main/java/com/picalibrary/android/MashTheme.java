package com.picalibrary.android;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** An opt-in local theme for the mobile app. No imported pack or reading state is edited. */
final class MashTheme {
    private MashTheme(){}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("jm-mash-v1",0);}
    static boolean available(Context c){return "com.picalibrary.android".equals(c.getPackageName()) || "com.picalibrary.android.jmqa".equals(c.getPackageName()) || "com.picalibrary.android.dev".equals(c.getPackageName());}
    static boolean active(Context c){
        return available(c)&&prefs(c).getBoolean("enabled",false)&&ThemePackStore.activeId(c).isEmpty();
    }
    static boolean illustrated(Context c){return active(c)&&!prefs(c).getBoolean("quiet",false);}
    static String key(Context c){return active(c)?(illustrated(c)?"chaldea":"shield"):"base";}
    static void apply(Context c,boolean night){
        if(!active(c))return;
        Ui.BG=night?0xff151525:0xfff6f4fa;
        Ui.NAV=night?0xff1d1d31:0xfffffbff;
        Ui.SURFACE=night?0xff23233a:0xffffffff;
        Ui.ACTION=night?0xff32304b:0xffeeeaf7;
        Ui.TEXT=night?0xfff7f2ff:0xff292543;
        Ui.MUTED=night?0xffc4bdd7:0xff605871;
        Ui.PRIMARY=night?0xffe5c3f7:0xff614781;
        Ui.PRIMARY_SOFT=night?0xff463556:0xfff3e1f1;
        Ui.OUTLINE=night?0xff847d9d:0xff8f85a5;
        Ui.PLACEHOLDER=night?0xff37334c:0xffe9e6f3;
        Ui.FAVORITE=night?0xffffbdd5:0xff8e355e;
    }
    private static String t(Context c,String zh,String en,String ja){return LocalizedText.ui(c,zh,en,ja);}
    private static int dp(Context c,int value){return Ui.dp(c,value);}

    // The existing toolbar owns all taps and reflows naturally on smaller screens.
    static void library(TextView title,LinearLayout actions,int width){
        Context c=title.getContext();
        if(!active(c))return;
        title.setTextSize(22);
        ChaldeaArt.type(title,680);
        for(int i=0;i<actions.getChildCount();i++){
            Button b=(Button)actions.getChildAt(i);
            b.setTextColor(Ui.PRIMARY);
            b.setMinHeight(dp(c,48));
        }
        actions.measure(0,0);
    }
    private static final android.util.LruCache<Integer,android.graphics.Bitmap> books=new android.util.LruCache<>(3);
    private static android.graphics.drawable.Drawable book(Context c,int size){
        // Reuse sampled pixels, never a mutable view-bound Drawable.
        android.graphics.BitmapFactory.Options opt=new android.graphics.BitmapFactory.Options();
        int target=dp(c,size);
        opt.inSampleSize=1;
        while(1200/(opt.inSampleSize*2)>=target)opt.inSampleSize*=2;
        android.graphics.Bitmap image=books.get(opt.inSampleSize);
        if(image==null){
            image=android.graphics.BitmapFactory.decodeResource(c.getResources(),R.drawable.qa_mash_bookmark,opt);
            if(image!=null)books.put(opt.inSampleSize,image);
        }
        android.graphics.drawable.BitmapDrawable result=new android.graphics.drawable.BitmapDrawable(c.getResources(),image);
        result.setFilterBitmap(true);
        return result;
    }
    static void bookmarkEmpty(LinearLayout parent){
        Context c=parent.getContext();
        Configuration config=c.getResources().getConfiguration();
        if(!illustrated(c)||config.screenHeightDp<580||config.fontScale>1.25f)return;
        ImageView note=new ImageView(c);
        note.setTag("mash-note");
        note.setImageDrawable(book(c,88));
        note.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(c,88),dp(c,88));
        lp.gravity=Gravity.CENTER_HORIZONTAL;lp.topMargin=dp(c,8);
        parent.addView(note,lp);
    }
    static void empty(LinearLayout parent){
        Context c=parent.getContext();
        if(!illustrated(c)||c.getResources().getConfiguration().screenHeightDp<580)return;
        ImageView friend=new ImageView(c);
        friend.setImageResource(R.drawable.qa_mash_fou);
        friend.setScaleType(ImageView.ScaleType.FIT_CENTER);
        friend.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        friend.setTag("mash-fou");
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(c,90),dp(c,84));
        lp.gravity=Gravity.CENTER_HORIZONTAL;lp.setMargins(0,dp(c,8),0,dp(c,6));
        parent.addView(friend,lp);
    }

    static void preview(LinearLayout content,boolean night){
        FrameLayout slot=content.findViewWithTag("mash-preview");
        if(slot==null)return;
        Context c=content.getContext();
        boolean art=!prefs(c).getBoolean("quiet",false);
        int ink=night?0xffe5c3f7:0xff614781;
        LinearLayout sample=new LinearLayout(c);
        sample.setGravity(Gravity.CENTER_VERTICAL);
        sample.setPadding(dp(c,14),dp(c,10),dp(c,14),dp(c,10));
        sample.setBackground(Ui.rounded(night?0xff23233a:0xfff3eef9,18,c));
        LinearLayout legend=new LinearLayout(c);
        legend.setOrientation(LinearLayout.VERTICAL);
        legend.addView(Ui.rawText(c,t(c,"迦勒底的日常","Mash · Reading break","マシュ · カルデアの日常"),16,ink,true));
        Ui.gap(legend,c,5);
        legend.addView(Ui.rawText(c,art?t(c,"角色导航 · 芙芙加载 · 缎带书签","Portraits · Fou · Bookmarks","キャラナビ · フォウ · しおり"):t(c,"线稿导航 · 插画已收起","Line icons · Art hidden","線画ナビ · イラスト非表示"),12,night?0xffc4bdd7:0xff605871,false));
        sample.addView(legend,new LinearLayout.LayoutParams(0,-2,1));
        if(art){
            sample.setOrientation(LinearLayout.VERTICAL);
            legend.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
            LinearLayout tabs=new LinearLayout(c);
            for(int i=0;i<4;i++){
                ImageView v=new ImageView(c);v.setImageDrawable(new ChaldeaArt(c,i,true));
                v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                tabs.addView(v,new LinearLayout.LayoutParams(0,dp(c,44),1));
            }
            Ui.gap(sample,c,8);sample.addView(tabs,new LinearLayout.LayoutParams(-1,-2));
        }
        slot.removeAllViews();slot.addView(sample,new FrameLayout.LayoutParams(-1,-2));
    }
    static void editor(Activity a,LinearLayout content,Runnable refresh){
        if(!available(a))return;
        boolean enabled=active(a),quiet=prefs(a).getBoolean("quiet",false);
        boolean night=ThemeStore.isDark(a);
        int width=Math.min(428,Math.max(260,a.getResources().getConfiguration().screenWidthDp-28));
        FrameLayout slot=new FrameLayout(a);
        slot.setTag("mash-preview");
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(dp(a,width),-2);
        size.gravity=Gravity.CENTER_HORIZONTAL;
        content.addView(slot,size);preview(content,night);
        Ui.gap(content,a,6);
        LinearLayout controls=new LinearLayout(a);
        Button toggle=Ui.button(a,enabled?t(a,"停用装扮","Restore palette","元の配色に戻す"):t(a,"启用迦勒底","Use Mash","マシュに変更"),v->{
            if(!enabled)ThemePackStore.deactivate(a);
            prefs(a).edit().putBoolean("enabled",!enabled).apply();
            refresh.run();
        },true);
        toggle.setTag("mash-toggle");
        if(!enabled){toggle.setBackground(Ui.pressable(a,night?0xffe5c3f7:0xff614781,14));toggle.setTextColor(night?0xff261936:0xffffffff);}
        if(enabled){
            Button art=Ui.button(a,quiet?t(a,"显示插画","Show art","イラスト表示"):t(a,"收起插画","Hide art","イラスト非表示"),v->{
                prefs(a).edit().putBoolean("quiet",!quiet).apply();
                refresh.run();
            },true);
            art.setTag("mash-art");controls.addView(art,new LinearLayout.LayoutParams(0,-2,1));
            Ui.gap(controls,a,8);
        }
        controls.addView(toggle,new LinearLayout.LayoutParams(0,-2,1));
        content.addView(controls);Ui.gap(content,a,14);
    }
}
