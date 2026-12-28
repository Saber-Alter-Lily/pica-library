package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.developer.spoti.vspoti.VSpotView;

/** Two-stage VSpot tour: persistent bottom navigation first, then stable Settings rows. */
final class AndroidOnboarding {
    static final String NAV_LIBRARY="pica-tour-nav-0";
    static final String NAV_RECOMMEND="pica-tour-nav-1";
    static final String NAV_ONLINE="pica-tour-nav-2";
    static final String NAV_SETTINGS="pica-tour-nav-3";
    static final String LIBRARY_SHELVES="pica-tour-library-shelves";
    static final String LIBRARY_REFRESH="pica-tour-library-refresh";
    static final String FILTER="pica-tour-library-filter";
    static final String UPDATES="pica-tour-library-updates";
    static final String RECOMMEND_BUILD="pica-tour-recommend-build";
    static final String RECOMMEND_PREFERENCES="pica-tour-recommend-preferences";
    static final String SETTINGS_RECOMMEND="pica-tour-settings-recommend";
    static final String SETTINGS_PAIR="pica-tour-settings-pair";
    static final String SETTINGS_LANGUAGE="pica-tour-settings-language";
    static final String SETTINGS_UPDATE="pica-tour-settings-update";
    static final String SETTINGS_HELP="pica-tour-settings-help";
    static final String REC_PROFILE="pica-tour-rec-profile";
    static final String REC_ADJUST="pica-tour-rec-adjust";
    static final String REC_SYNC="pica-tour-rec-sync";
    static final String REC_VISUAL_MODE="pica-tour-rec-visual-mode";
    static final String REC_VISUAL_STRENGTH="pica-tour-rec-visual-strength";

    private AndroidOnboarding(){}

    static void maybePrompt(HomeActivity activity){
        if(!OnboardingStore.shouldPrompt(activity))return;
        showWelcome(activity);
    }

    static void showWelcome(HomeActivity activity){
        if(activity.isFinishing()||activity.isDestroyed())return;
        CheckBox never=new CheckBox(activity);
        never.setText(activity.getString(R.string.onboarding_never));
        never.setTextColor(Ui.TEXT);
        int pad=Ui.dp(activity,8);
        never.setPadding(pad,pad,pad,pad);

        AlertDialog dialog=new AlertDialog.Builder(activity)
            .setTitle(R.string.onboarding_welcome_title)
            .setMessage(LocalizedText.ui(activity,"先了解书库、订阅和推荐。想看连接电脑或画风设置？到「设置 → 帮助与新手引导」选「高级功能」。","Explore your library, updates and recommendations. For pairing and visual style, open Settings → Help & Onboarding → Advanced guide.","本棚・更新・おすすめを紹介します。接続や画風は設定のヘルプから応用ガイドをご覧ください。"))
            .setView(never)
            .setNegativeButton(LocalizedText.ui(activity,"7 天后提醒","In 7 days","7日後に通知"),(d,w)->{
                if(never.isChecked())OnboardingStore.neverAuto(activity);
                else OnboardingStore.later(activity);
            })
            .setPositiveButton(R.string.onboarding_start,(d,w)->{
                if(never.isChecked())OnboardingStore.setAutoShow(activity,false);
                activity.startOnboardingTour();
            })
            .setOnCancelListener(d->{
                if(never.isChecked())OnboardingStore.neverAuto(activity);
                else OnboardingStore.later(activity);
            })
            .create();
        dialog.show();
        never.setOnCheckedChangeListener((view,checked)->dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                .setText(checked?LocalizedText.ui(activity,"关闭","Close","閉じる"):
                        LocalizedText.ui(activity,"7 天后提醒","In 7 days","7日後に通知")));
    }

    static void start(HomeActivity activity){
        activity.onboardingShowTab(0,()->showBottomTour(activity));
    }

    static void startAdvanced(HomeActivity activity){
        activity.onboardingShowTab(3,()->showSettingsTour(activity));
    }
    private static VSpotView.Style nextStyle(Activity activity){
        VSpotView.Style result=style(activity);
        result.doneButtonText=result.nextButtonText;
        return result;
    }
    private static VSpotView.Style style(Activity activity){
        VSpotView.Style style=new VSpotView.Style();
        style.overlayColor=0xD9000000;
        style.cardColor=Ui.SURFACE;
        style.cardStrokeColor=Ui.OUTLINE;
        style.titleColor=Ui.TEXT;
        style.contentColor=Ui.MUTED;
        style.accentColor=Ui.PRIMARY;
        style.stepBadgeColor=Ui.PRIMARY;
        style.stepBadgeTextColor=Ui.SURFACE;
        style.targetStrokeColor=Ui.PRIMARY;
        style.connectorColor=Ui.PRIMARY;
        style.targetPulseColor=0x446750A4;
        style.showPreviousButton=true;
        style.showSkipButton=true;
        // VSpot 4.0.0 hard-codes the accessibility phrase "Step x of y".
        // Hide its step indicator so non-English accessibility output stays localized.
        style.showStepIndicator=false;
        style.previousButtonText=activity.getString(R.string.onboarding_back);
        style.nextButtonText=activity.getString(R.string.onboarding_next);
        style.doneButtonText=activity.getString(R.string.onboarding_done);
        style.skipButtonText=activity.getString(R.string.onboarding_skip);
        style.maxMessageWidthDp=340;
        return style;
    }

    private static View target(Activity activity,String tag){
        return activity.getWindow().getDecorView().findViewWithTag(tag);
    }

    private static void retry(Activity activity,int attempt,Runnable action){
        if(activity.isDestroyed()||activity.isFinishing())return;
        if(attempt>=8){
            android.widget.Toast.makeText(activity,LocalizedText.ui(activity,"引导暂不可用，可从帮助页重试","Tour unavailable. Retry from Help.","ヘルプから再試行してください。"),android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        activity.getWindow().getDecorView().postDelayed(action,120);
    }
    private static boolean ready(View... views){
        if(views==null||views.length==0)return false;
        for(View view:views)if(view==null)return false;
        return true;
    }

    private static void showBottomTour(HomeActivity activity){
        showBottomTour(activity,0);
    }
    private static void showBottomTour(HomeActivity activity,int attempt){
        if(activity.isDestroyed()||activity.isFinishing())return;
        View library=target(activity,NAV_LIBRARY);
        View recommend=target(activity,NAV_RECOMMEND);
        View online=target(activity,NAV_ONLINE);
        View settings=target(activity,NAV_SETTINGS);
        if(!ready(library,recommend,online,settings)){
            retry(activity,attempt,()->showBottomTour(activity,attempt+1));
            return;
        }
        VSpotView tour=new VSpotView.Builder(activity)
            .setStyle(nextStyle(activity))
            .setDismissType(VSpotView.DismissType.NONE)
            .addStep(library,activity.getString(R.string.tour_library_title),activity.getString(R.string.tour_library_body))
            .addStep(recommend,activity.getString(R.string.tour_recommend_title),activity.getString(R.string.tour_recommend_body))
            .addStep(online,activity.getString(R.string.tour_online_title),LocalizedText.ui(activity,"在这里选择 Pica、E-H 或 JM。JM 暂时只供独立浏览，不参与推荐。","Choose Pica, E-H or JM. JM is for browsing only and does not feed recommendations.","Pica・E-H・JM を選べます。JM は個別閲覧のみで、おすすめには使いません。"))
            .addStep(settings,activity.getString(R.string.tour_settings_title),activity.getString(R.string.tour_settings_body))
            .setCallback(new VSpotView.Callback(){
                @Override public void onDismiss(View last,boolean completed,int index){
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    if(completed)activity.onboardingShowTab(0,()->showLibraryWorkflowTour(activity));
                    else handleSkip(activity);
                }
            })
            .build();
        tour.show();
    }

    private static void showLibraryWorkflowTour(HomeActivity activity){
        showLibraryWorkflowTour(activity,0);
    }
    private static void showLibraryWorkflowTour(HomeActivity activity,int attempt){
        if(activity.isDestroyed()||activity.isFinishing())return;
        View shelves=target(activity,LIBRARY_SHELVES);
        View refresh=target(activity,LIBRARY_REFRESH);
        View filter=target(activity,FILTER),updates=target(activity,UPDATES);
        if(!ready(shelves,refresh,filter,updates)){
            retry(activity,attempt,()->showLibraryWorkflowTour(activity,attempt+1));
            return;
        }
        new VSpotView.Builder(activity)
            .setStyle(nextStyle(activity))
            .setDismissType(VSpotView.DismissType.NONE)
            .addStep(filter,LocalizedText.ui(activity,"筛选书库","Filter the library","本棚を絞り込む"),LocalizedText.ui(activity,"可以只看有书签的作品，或按手动标记的「看过」筛选。筛选会保留，按钮上的数字表示已启用的条件数。","Find books with bookmarks or filter by your seen marks. The number shows active filters, which are remembered.","しおり付きや手動の既読で絞り込めます。条件は保存され、ボタンに件数が表示されます。"))
            .addStep(updates,activity.getString(R.string.library_subscription_updates),LocalizedText.ui(activity,"在作品详情页订阅作者，到这里查看新作和更新。打开新章或手动标为已看后，相应提醒就会移出。","Subscribe to an author in book details. Open a new chapter or mark its update read to clear that notice.","作品詳細で作者を購読し、ここで新作や更新を確認。新しい章を開くか既読にすると通知が消えます。"))
            .addStep(shelves,activity.getString(R.string.tour_shelf_workflow_title),activity.getString(R.string.tour_shelf_workflow_body))
            .addStep(refresh,LocalizedText.ui(activity,"更多操作","Library options","本棚の操作"),LocalizedText.ui(activity,"切换显示方式或手动刷新书库。","Change the view or refresh your library.","表示を切り替えたり、ライブラリを更新できます。"))
            .setCallback(new VSpotView.Callback(){
                @Override public void onDismiss(View last,boolean completed,int index){
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    if(completed)activity.onboardingShowTab(1,()->showRecommendationWorkflowTour(activity));
                    else handleSkip(activity);
                }
            }).build().show();
    }

    private static void showRecommendationWorkflowTour(HomeActivity activity){
        showRecommendationWorkflowTour(activity,0);
    }
    private static void showRecommendationWorkflowTour(HomeActivity activity,int attempt){
        if(activity.isDestroyed()||activity.isFinishing())return;
        View build=target(activity,RECOMMEND_BUILD);
        View preferences=target(activity,RECOMMEND_PREFERENCES);
        if(!ready(build,preferences)){
            retry(activity,attempt,()->showRecommendationWorkflowTour(activity,attempt+1));
            return;
        }
        new VSpotView.Builder(activity)
            .setStyle(style(activity))
            .setDismissType(VSpotView.DismissType.NONE)
            .addStep(build,build instanceof TextView?((TextView)build).getText().toString():activity.getString(R.string.tour_generate_recommend_title),target(activity,"recommend-pica-setup")!=null?LocalizedText.ui(activity,"连接电脑同步推荐，也可以直接登录 Pica。","Connect your computer or sign in to Pica.","パソコンに接続するか、Pica にログインします。"):!PicaClient.available(activity)&&!PortableRecommendationPackageStore.load(activity).available()?LocalizedText.ui(activity,"连接电脑同步或登录 Pica 后，可以生成新一轮。","Sync with a computer or sign in to Pica for a new round.","パソコンと同期するか、Pica にログインして候補を更新します。"):LocalizedText.ui(activity,"翻页只看本轮已有的书。想重新选书时，再点「生成新一轮」。","Page through the same round. Choose New round only when you want a fresh selection.","ページをめくると同じラウンドの続きが表示されます。選び直すときだけ新しいラウンドを生成します。"))
            .addStep(preferences,activity.getString(R.string.tour_adjust_recommend_title),activity.getString(R.string.tour_adjust_recommend_body))
            .setCallback(new VSpotView.Callback(){
                @Override public void onDismiss(View last,boolean completed,int index){
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    if(completed)OnboardingStore.complete(activity);
                    else handleSkip(activity);
                }
            }).build().show();
    }

    static void reveal(View target){
        if(target==null||target.getWidth()==0||target.getHeight()==0)return;
        int margin=Ui.dp(target.getContext(),12);
        android.graphics.Rect area=new android.graphics.Rect(0,-margin,target.getWidth(),target.getHeight()+margin);
        if(target.requestRectangleOnScreen(area,true)){
            // VSpot reads screen coordinates before onStepChanged. Trigger its global-layout refresh.
            target.requestLayout();
        }
    }
    private abstract static class ScrollTour extends VSpotView.Callback {
        @Override public void onStepChanged(View view,int index,VSpotView.Step step){reveal(view);}
    }
    private static void showSettingsTour(HomeActivity activity){
        showSettingsTour(activity,0);
    }
    private static void showSettingsTour(HomeActivity activity,int attempt){
        if(activity.isDestroyed()||activity.isFinishing())return;
        View recommend=target(activity,SETTINGS_RECOMMEND);
        View pair=target(activity,SETTINGS_PAIR);
        View language=target(activity,SETTINGS_LANGUAGE);
        View update=target(activity,SETTINGS_UPDATE);
        View help=target(activity,SETTINGS_HELP);
        if(!ready(recommend,pair,language,update,help)){
            retry(activity,attempt,()->showSettingsTour(activity,attempt+1));
            return;
        }
        VSpotView tour=new VSpotView.Builder(activity)
            .setStyle(nextStyle(activity))
            .setDismissType(VSpotView.DismissType.NONE)
            .addStep(recommend,activity.getString(R.string.tour_recommend_settings_title),activity.getString(R.string.tour_recommend_settings_body))
            .addStep(pair,activity.getString(R.string.tour_pair_title),activity.getString(R.string.tour_pair_body))
            .addStep(language,activity.getString(R.string.tour_language_title),activity.getString(R.string.tour_language_body))
            .addStep(update,activity.getString(R.string.tour_update_title),activity.getString(R.string.tour_update_body))
            .addStep(help,activity.getString(R.string.tour_help_title),activity.getString(R.string.tour_help_body))
            .setCallback(new ScrollTour(){
                @Override public void onDismiss(View last,boolean completed,int index){
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    if(completed){
                        Intent intent=new Intent(activity,RecommendationStyleActivity.class);
                        intent.putExtra("startDetailedOnboarding",true);
                        activity.startActivity(intent);
                    }else handleSkip(activity);
                }
            })
            .build();
        tour.show();
    }

    static void startRecommendationStyleTour(RecommendationStyleActivity activity){
        startRecommendationStyleTour(activity,0);
    }
    private static void startRecommendationStyleTour(RecommendationStyleActivity activity,int attempt){
        if(activity.isDestroyed()||activity.isFinishing())return;
        View profile=target(activity,REC_PROFILE),adjust=target(activity,REC_ADJUST),sync=target(activity,REC_SYNC),visualMode=target(activity,REC_VISUAL_MODE),visualStrength=target(activity,REC_VISUAL_STRENGTH);
        if(!ready(profile,adjust,sync,visualMode,visualStrength)){
            retry(activity,attempt,()->startRecommendationStyleTour(activity,attempt+1));
            return;
        }
        new VSpotView.Builder(activity)
            .setStyle(style(activity))
            .setDismissType(VSpotView.DismissType.NONE)
            .addStep(profile,activity.getString(R.string.tour_profile_title),activity.getString(R.string.tour_profile_body))
            .addStep(adjust,activity.getString(R.string.tour_manual_adjust_title),activity.getString(R.string.tour_manual_adjust_body))
            .addStep(sync,activity.getString(R.string.tour_recommend_sync_title),activity.getString(R.string.tour_recommend_sync_body))
            .addStep(visualMode,activity.getString(R.string.tour_visual_mode_title),activity.getString(R.string.tour_visual_mode_body))
            .addStep(visualStrength,activity.getString(R.string.tour_visual_strength_title),activity.getString(R.string.tour_visual_strength_body))
            .setCallback(new ScrollTour(){
                @Override public void onDismiss(View last,boolean completed,int index){
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    if(completed){
                        new AlertDialog.Builder(activity).setTitle(R.string.tour_complete_title).setMessage(R.string.tour_complete_body).setPositiveButton(R.string.common_ok,null).show();
                    }else handleSkip(activity);
                }
            }).build().show();
    }

    private static void handleSkip(Activity activity){
        OnboardingStore.skip(activity);
        new AlertDialog.Builder(activity)
            .setTitle(R.string.onboarding_skip)
            .setMessage(R.string.onboarding_skip_notice)
            .setPositiveButton(R.string.common_ok,null)
            .show();
    }
}
