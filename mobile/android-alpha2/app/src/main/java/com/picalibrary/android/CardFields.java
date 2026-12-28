package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;

final class CardFields {
    static final int AUTHOR=1,TAGS=2,SOURCE=4;
    static int supported(int mode){
        return mode==UnifiedComicCollectionAdapter.MODE_GRID_SMALL?AUTHOR:AUTHOR|TAGS|SOURCE;
    }
    private static String key(int mode){return "cardFields.v1."+UnifiedComicCollectionAdapter.normalizeMode(mode);}
    static int read(SharedPreferences prefs,int mode){
        int allowed=supported(mode);
        return prefs.getInt(key(mode),allowed)&allowed;
    }
    static void save(SharedPreferences prefs,int mode,int fields){
        prefs.edit().putInt(key(mode),fields&supported(mode)).apply();
    }
    static String label(Activity a){return LocalizedText.ui(a,"卡片信息","Card details","カード情報");}
    static void choose(Activity a,SharedPreferences prefs,int mode,String layout,Runnable update){
        String author=LocalizedText.ui(a,"作者","Author","作者");
        String[] labels=supported(mode)==AUTHOR?new String[]{author}:new String[]{
            author,LocalizedText.ui(a,"标签","Tags","タグ"),LocalizedText.ui(a,"来源与下载状态","Source and downloads","配信元・ダウンロード")};
        boolean[] checked=new boolean[labels.length];
        int fields=read(prefs,mode);
        for(int i=0;i<labels.length;i++)checked[i]=(fields&(1<<i))!=0;
        new AlertDialog.Builder(a).setTitle(label(a)+" · "+layout)
            .setMultiChoiceItems(labels,checked,(d,i,yes)->checked[i]=yes)
            .setNeutralButton(LocalizedText.ui(a,"恢复默认","Reset","初期設定"),(d,i)->{
                save(prefs,mode,supported(mode));update.run();
            })
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(LocalizedText.ui(a,"应用","Apply","適用"),(d,i)->{
                int selected=0;
                for(int j=0;j<checked.length;j++)if(checked[j])selected|=1<<j;
                save(prefs,mode,selected);update.run();
            }).show();
    }
}
