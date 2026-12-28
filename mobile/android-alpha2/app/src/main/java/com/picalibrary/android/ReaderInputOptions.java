package com.picalibrary.android;

import android.app.*;
import android.content.*;
import android.view.View;
import android.widget.*;

final class ReaderInputOptions {
    private static SharedPreferences prefs(Context c){
        return c.getSharedPreferences("reader-input-local",Context.MODE_PRIVATE);
    }
    static int mapping(Context c,String key){return prefs(c).getInt(key,0);}
    private static String t(Context c,String zh,String en,String ja){return LocalizedText.ui(c,zh,en,ja);}
    static void show(Activity c){
        LinearLayout panel=new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Ui.dp(c,20);panel.setPadding(pad,0,pad,0);
        add(c,panel,"tap",t(c,"轻点屏幕","Tap screen","画面タップ"),new String[]{
            t(c,"左右翻页 · 跟随阅读方向","Sides · follow reading direction","左右 · 読書方向に従う"),
            t(c,"单手 · 上一页在上，下一页在下","One hand · top back, bottom next","片手 · 上で戻る、下で進む"),
            t(c,"只显示或隐藏工具栏","Toggle controls only","メニューのみ")});
        add(c,panel,"volume",t(c,"音量键","Volume keys","音量キー"),new String[]{
            t(c,"音量减翻下一页","Volume down advances","音量－で進む"),
            t(c,"音量加翻下一页","Volume up advances","音量＋で進む"),
            t(c,"调节系统音量","Adjust system volume","音量を調整")});
        ScrollView scroll=new ScrollView(c);scroll.addView(panel);
        new AlertDialog.Builder(c).setView(scroll).setPositiveButton(android.R.string.ok,null).show();
    }
    private static void add(Activity c,LinearLayout panel,String key,String title,String[] labels){
        TextView heading=Ui.rawText(c,title,15,ReaderMenu.of(c).accent,true);
        heading.setPadding(0,Ui.dp(c,14),0,Ui.dp(c,4));panel.addView(heading);
        RadioGroup group=new RadioGroup(c);panel.addView(group);
        for(int i=0;i<labels.length;i++){
            RadioButton button=new RadioButton(c);
            button.setId(View.generateViewId());button.setText(labels[i]);
            if(ReaderMenu.of(c).override)button.setTextColor(ReaderMenu.of(c).text);
            button.setPaddingRelative(Ui.dp(c,8),0,0,0);
            button.setMinHeight(Ui.dp(c,48));
            group.addView(button,new RadioGroup.LayoutParams(-1,-2));
            if(i==mapping(c,key))group.check(button.getId());
            final int choice=i;
            button.setOnClickListener(v->prefs(c).edit().putInt(key,choice).apply());
        }
    }
}
