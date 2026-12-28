package com.picalibrary.android;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;

public final class AppearanceActivity extends LocaleAwareActivity {
    private String key;
    private boolean accountVerified;
    private int[] draft;
    private android.view.View extras;
    private boolean expanded;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        draft=saved==null?null:saved.getIntArray("preview");
        expanded=saved!=null&&saved.getBoolean("details");
        render();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        if(draft!=null)out.putIntArray("preview",draft);
        if(extras!=null)out.putBoolean("details",extras.getVisibility()==android.view.View.VISIBLE);
    }
    @Override public void onResume(){
        super.onResume();
        if(!ThemeStore.effectiveKey(this).equals(key)){draft=null;render();}
        else if(accountVerified!=StarAccessStore.hasAccountProof(this)){
            expanded=extras!=null&&extras.getVisibility()==android.view.View.VISIBLE;
            render();
        }
    }
    private void render(){
        Ui.applyWindow(this);
        key=ThemeStore.effectiveKey(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(0,i.getSystemWindowInsetTop(),0,i.getSystemWindowInsetBottom());return i;
        });
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this,8),Ui.dp(this,6),Ui.dp(this,8),Ui.dp(this,4));
        bar.addView(Ui.button(this,"‹ 返回",v->finish(),true));Ui.gap(bar,this,8);
        bar.addView(Ui.text(this,"个性化",22,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));root.addView(bar);
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this,14),Ui.dp(this,12),Ui.dp(this,14),Ui.dp(this,24));
        scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        String pack=ThemePackStore.activeId(this);
        if(draft==null||draft.length!=4)draft=TideTheme.current(this);
        extras=TideTheme.editor(this,content,draft,pack.isEmpty()&&!MashTheme.active(this),expanded);
        accountVerified=StarAccessStore.hasAccountProof(this);
        String state=StarAccessStore.enabled(this)?LocalizedText.ui(this,"管理","Manage","管理"):
                accountVerified?LocalizedText.ui(this,"账号已验证","Account verified","確認済み"):"GitHub Star";
        if(MashTheme.active(this))state=LocalizedText.ui(this,"迦勒底的日常","Chaldea","カルデアの日常");
        else if(MashTheme.available(this)&&!accountVerified)state=LocalizedText.ui(this,"选择或制作","Choose or create","選択・作成");
        if(!pack.isEmpty())for(ThemePackStore.Pack p:ThemePackStore.list(this))if(pack.equals(p.id))state=p.name;
        Ui.gap(content,this,16);
        content.addView(SettingsRow.row(this,LocalizedText.ui(this,"装扮包","Theme packs","テーマパック"),state,
            v->startActivity(new Intent(this,ThemePackActivity.class))));
        setContentView(root);root.requestApplyInsets();
    }
}
