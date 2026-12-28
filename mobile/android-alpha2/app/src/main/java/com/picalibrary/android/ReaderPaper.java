package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.ColorMatrixColorFilter;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;

/** Local, reversible image-only adjustments. The original bitmap and device brightness stay intact. */
final class ReaderPaper {
    private static final String FILE="reader-paper-local";
    final int dim,warm;
    final ColorMatrixColorFilter filter;
    ReaderPaper(int d,int w){
        dim=Math.min(70,Math.max(0,d));
        warm=Math.min(100,Math.max(0,w));
        filter=dim==0&&warm==0?null:new ColorMatrixColorFilter(matrix(dim,warm));
    }
    static float[] matrix(int dim,int warm){
        float r=1f-dim/100f,g=r*(1f-warm*.0012f),b=r*(1f-warm*.0032f);
        return new float[]{r,0,0,0,0, 0,g,0,0,0, 0,0,b,0,0, 0,0,0,1,0};
    }
    static ReaderPaper load(Context c){
        android.content.SharedPreferences p=c.getSharedPreferences(FILE,Context.MODE_PRIVATE);
        return new ReaderPaper(p.getInt("dim",0),p.getInt("warm",0));
    }
    void save(Context c){
        c.getSharedPreferences(FILE,Context.MODE_PRIVATE).edit().putInt("dim",dim).putInt("warm",warm).apply();
    }
    static String title(Context c){
        return LocalizedText.ui(c,"纸张与柔光","Page tone","紙色と明るさ");
    }
    static void show(Activity c,Consumer<ReaderPaper> apply,Runnable closed){
        ReaderPaper original=load(c);
        LinearLayout panel=new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Ui.dp(c,18);panel.setPadding(pad,pad,pad,Ui.dp(c,8));
        LinearLayout head=new LinearLayout(c);head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.rawText(c,title(c),18,ReaderMenu.of(c).text,true),new LinearLayout.LayoutParams(0,-2,1));
        Button reset=Ui.button(c,LocalizedText.ui(c,"原色","Original","原色"),v->{},true);
        head.addView(reset);panel.addView(head);
        String[] names={LocalizedText.ui(c,"调暗","Dim","暗さ"),LocalizedText.ui(c,"暖色","Warmth","暖かさ")};
        int[] values={original.dim,original.warm};
        SeekBar[] sliders=new SeekBar[2];
        for(int i=0;i<2;i++){
            final int index=i;
            TextView label=Ui.rawText(c,names[i]+" · "+values[i]+"%",14,ReaderMenu.of(c).text,false);
            panel.addView(label);
            SeekBar slider=new SeekBar(c);sliders[i]=slider;
            slider.setMax(i==0?70:100);slider.setProgress(values[i]);
            slider.setContentDescription(names[i]);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}
                public void onProgressChanged(SeekBar s,int value,boolean fromUser){
                    values[index]=value;
                    label.setText(names[index]+" · "+value+"%");
                    apply.accept(new ReaderPaper(values[0],values[1]));
                }
            });
            panel.addView(slider,new LinearLayout.LayoutParams(-1,Ui.dp(c,48)));
        }
        reset.setOnClickListener(v->{for(SeekBar slider:sliders)slider.setProgress(0);});
        Switch night=new Switch(c);
        night.setTag("reader-dark-menu");
        night.setMinHeight(Ui.dp(c,48));
        night.setText(LocalizedText.ui(c,"深色阅读菜单","Dark reader menus","読書メニューを暗くする"));
        night.setTextColor(ReaderMenu.of(c).text);
        night.setChecked(ReaderMenu.enabled(c));
        panel.addView(night,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(c);scroll.addView(panel);
        AlertDialog dialog=new AlertDialog.Builder(c).setView(scroll)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(LocalizedText.ui(c,"应用","Apply","適用"),(d,n)->{
                new ReaderPaper(values[0],values[1]).save(c);
                c.getSharedPreferences(FILE,0).edit().putBoolean("darkMenus",night.isChecked()).apply();
                if(c instanceof ReaderActivity)((ReaderActivity)c).menuPalette=null;
                TideTheme.controls(c);
            }).create();
        Window window=dialog.getWindow();
        window.setGravity(Gravity.BOTTOM);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        dialog.setOnDismissListener(d->{if(!c.isDestroyed()&&!c.isFinishing()){apply.accept(load(c));closed.run();}});
        dialog.show();
    }
}
