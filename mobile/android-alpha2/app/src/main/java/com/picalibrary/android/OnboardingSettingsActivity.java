package com.picalibrary.android;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** Manual onboarding replay and automatic-prompt preference. */
public final class OnboardingSettingsActivity extends LocaleAwareActivity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        Ui.applyWindow(this);
        render();
    }

    private String t(String zh,String en,String ja){return LocalizedText.ui(this,zh,en,ja);}
    private void tip(LinearLayout content,String name,String explanation){
        LinearLayout panel=SettingsRow.panel(this,null);
        android.widget.TextView title=Ui.text(this,"＋  "+name,15,Ui.TEXT,true);
        android.widget.TextView body=Ui.text(this,explanation,14,Ui.MUTED,false);
        body.setLineSpacing(Ui.dp(this,3),1f);
        body.setPadding(0,Ui.dp(this,9),0,0);
        body.setVisibility(android.view.View.GONE);
        panel.addView(title);panel.addView(body);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setFocusable(true);
        panel.setBackground(Ui.pressable(this,Ui.SURFACE,14));
        panel.setOnClickListener(v->{
            boolean expand=body.getVisibility()!=android.view.View.VISIBLE;
            body.setVisibility(expand?android.view.View.VISIBLE:android.view.View.GONE);
            title.setText((expand?"−  ":"＋  ")+name);
        });
        content.addView(panel);
    }

    private void render(){
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Ui.BG);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(0,i.getSystemWindowInsetTop(),0,i.getSystemWindowInsetBottom());return i;});
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(Ui.dp(this,8),Ui.dp(this,6),Ui.dp(this,8),Ui.dp(this,4));
        bar.addView(Ui.button(this,getString(R.string.common_back),v->finish(),true));
        bar.addView(Ui.text(this,getString(R.string.onboarding_settings_title),22,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        root.addView(bar);

        ScrollView scroll=new ScrollView(this);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(Ui.dp(this,14),Ui.dp(this,8),Ui.dp(this,14),Ui.dp(this,24));

        tip(content,t("给短篇加书签","Bookmark a story","短編にしおりを付ける"),
            t("轻点画面中央 → 书签 → 添加当前页。点书签旁的「…」可以改名。下次从详情页打开书签，点名字就能跳回。书签只保存在这台设备上。",
              "Tap the center → Bookmarks → Add current page. Rename it with … and reopen it from the book details. Bookmarks stay on this device.",
              "画面中央 → しおりから現在のページを追加。「…」で名前を変更し、作品詳細から戻れます。しおりはこの端末のみです。"));
        tip(content,t("跳页与返回原位","Jump and return","ページ移動と元の位置"),
            t("点底部页码，输入本章页数范围内的数字。跳错了，再点页码就能返回。用目录跨章后，重新打开章节可回到原页。退出阅读器后临时返回位置会清除。",
              "Tap the page number to jump within a chapter. Tap it again to go back. For chapter jumps, reopen Chapters to return. This shortcut resets when you exit the reader.",
              "下のページ番号で章内を移動し、もう一度タップすると戻れます。別の章に移動したら目次から元の位置へ。リーダーを閉じるとリセットされます。"));
        tip(content,t("看过、收藏和阅读进度","Seen, favorites and progress","既読・お気に入り・読書位置"),
            t("「看过」由你在详情页手动标记或取消，不会自动收藏。续读位置会随阅读更新。想找新作品时，点作者名，再选「待发现」查看未标记看过、也未收藏的作品。",
              "Mark or unmark a book as seen in its details. This does not favorite it. Reading progress updates separately. On an author page, filter for works neither marked seen nor favorited.",
              "既読は作品詳細で手動で切り替えます。お気に入りや読書位置とは別です。作者ページでは既読でもお気に入りでもない作品を絞り込めます。"));
        LinearLayout info=SettingsRow.panel(this,null);
        info.addView(Ui.text(this,getString(R.string.onboarding_settings_help),13,Ui.MUTED,false));
        content.addView(info);

        content.addView(SettingsRow.row(this,t("日常使用","Daily guide","基本ガイド"),
                t("书库、订阅与推荐","Library, updates and picks","本棚・更新・おすすめ"),v->guide(false)));
        content.addView(SettingsRow.row(this,t("高级功能","Advanced guide","応用ガイド"),
                t("连接、画像与画风","Pairing, profile and style","接続・好み・画風"),v->guide(true)));

        CheckBox automatic=new CheckBox(this);
        automatic.setText(getString(R.string.onboarding_auto));
        automatic.setTextColor(Ui.TEXT);
        automatic.setChecked(OnboardingStore.autoShow(this));
        automatic.setPadding(Ui.dp(this,12),Ui.dp(this,12),Ui.dp(this,12),Ui.dp(this,12));
        automatic.setOnCheckedChangeListener((button,checked)->OnboardingStore.setAutoShow(this,checked));
        LinearLayout box=SettingsRow.panel(this,null);box.addView(automatic);content.addView(box);

        scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);root.requestApplyInsets();
    }
    private void guide(boolean advanced){
        Intent intent=new Intent(this,HomeActivity.class);
        intent.putExtra("startOnboarding",true);
        intent.putExtra("advancedGuide",advanced);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }
}
