package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Compact authenticated theme selector. Verification detail appears only during verification. */
public final class ThemePackActivity extends LocaleAwareActivity {
    private LinearLayout content;
    private final ThemeCreator creator=new ThemeCreator(this);
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result==RESULT_OK&&data!=null&&data.getData()!=null)creator.result(request,data.getData());
    }
    void refreshPacks(){Ui.applyWindow(this);render();}
    // Keep only a safe result category across host recreation, never the server response.
    private enum Issue { EXPIRED, DENIED, NO_STAR, NETWORK, NO_PROOF, SYNC, OTHER }
    private static Issue lastIssue;
    private TextView authStatus;

    @Override protected void onDestroy(){
        if(isFinishing()&&activeChallenge==null)lastIssue=null;
        super.onDestroy();
    }
    private static Issue issue(String message){
        if(message==null||message.isEmpty())return null;
        if(message.contains("尚未 Star"))return Issue.NO_STAR;
        if(message.contains("授权已取消"))return Issue.DENIED;
        if(message.contains("过期")||message.contains("expired")||message.contains("期限"))return Issue.EXPIRED;
        if(message.contains("无法连接")||message.contains("Cannot reach")||message.contains("接続できません"))return Issue.NETWORK;
        return Issue.OTHER;
    }
    private String explain(Issue cause){
        switch(cause){
            case NO_STAR:return t("本次账号尚未 Star，请在项目主页确认。","This account hasn’t starred the project. Check the project page.","このアカウントでは Star が未確認です。プロジェクトページをご確認ください。");
            case DENIED:return t("本次 GitHub 授权已取消。","GitHub authorization was cancelled.","GitHub 認証をキャンセルしました。");
            case EXPIRED:return t("验证码已过期，请重新开始。","Code expired. Start again.","有効期限が切れました。再度お試しください。");
            case NETWORK:return t("无法连接 GitHub，请检查网络后重试。","Cannot reach GitHub. Check your connection and retry.","GitHub に接続できません。接続を確認して再試行してください。");
            case NO_PROOF:return t("电脑尚未验证 GitHub Star。","GitHub Star is not verified on your desktop.","パソコンで GitHub Star の確認が必要です。");
            case SYNC:return t("账号同步失败，请检查电脑连接与配对。","Account sync failed. Check pairing and connection.","アカウントの同期に失敗しました。接続とペアリングをご確認ください。");
            default:return t("本次验证未通过，请重试。","Verification failed. Please try again.","今回の確認に失敗しました。再度お試しください。");
        }
    }

    @Override public void onCreate(Bundle saved){super.onCreate(saved);Ui.applyWindow(this);render();}
    @Override protected void onResume(){
        super.onResume();
        Ui.applyWindow(this);
        // Returning is not consent. Keep the same request; only a tap opens GitHub.
        if(activeChallenge!=null&&activeChallenge.opened)activeChallenge.nextLaunchAt=0;
        if(content!=null)renderList();
    }

    private void render(){LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Ui.BG);root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(0,i.getSystemWindowInsetTop(),0,i.getSystemWindowInsetBottom());return i;});LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(Ui.dp(this,8),Ui.dp(this,6),Ui.dp(this,8),Ui.dp(this,4));bar.addView(Ui.button(this,"‹ 返回",v->finish(),true));bar.addView(Ui.text(this,"主题",22,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));root.addView(bar);ScrollView scroll=new ScrollView(this);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(Ui.dp(this,14),Ui.dp(this,12),Ui.dp(this,14),Ui.dp(this,24));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);root.requestApplyInsets();renderList();}

    private String t(String zh,String en,String ja){return LocalizedText.ui(this,zh,en,ja);}
    private void renderList(){
        content.removeAllViews();
        authStatus=null;
        boolean unlocked=StarAccessStore.enabled(this);
        boolean proof=StarAccessStore.hasAccountProof(this);
        boolean previous=proof&&!unlocked&&(lastIssue!=null||activeChallenge!=null);
        String state=previous?t("已保留上次验证","Prior verification kept","前回の確認を保持"):
                proof?t("已验证","Verified","確認済み"):t("未验证","Not verified","未確認");
        if(activeChallenge==null){
            MashTheme.editor(this,content,this::refreshPacks);
            creator.rows(content);
        }
        content.addView(SettingsRow.row(this,"GitHub Star",state,null));
        if(!unlocked){
            if(activeChallenge!=null)showChallenge(activeChallenge);
            else {
                if(proof&&!previous)content.addView(Ui.rawText(this,t(
                        "账号已验证。正式装扮包需要官方签名版本，无需重复验证。",
                        "Account verified. Official packs require an officially signed build. No need to verify again.",
                        "アカウントは確認済みです。公式テーマには公式署名版が必要です。"),14,Ui.MUTED,false));
                else if(!proof&&!OfficialBuildGate.isOfficial(this))content.addView(Ui.rawText(this,t(
                        "测试版可以验证账号，正式装扮包需要官方签名版本。",
                        "You can verify here. Official packs require an officially signed build.",
                        "このテスト版ではアカウント確認のみ可能です。公式テーマには公式署名版が必要です。"),13,Ui.MUTED,false));
                Ui.gap(content,this,10);
                Button verify=Ui.button(this,proof?t("重新验证","Verify again","再確認"):"开始验证",v->startVerification((Button)v),false);
                if(!proof){
                    verify.setBackground(Ui.pressable(this,Ui.PRIMARY,Ui.actionRadius(this)));
                    verify.setTextColor(Ui.onPrimary());
                }
                content.addView(verify,new LinearLayout.LayoutParams(-1,-2));
            }
            authStatus=Ui.rawText(this,"",13,Ui.MUTED,false);
            authStatus.setVisibility(View.GONE);
            authStatus.setPadding(Ui.dp(this,4),Ui.dp(this,8),Ui.dp(this,4),0);
            content.addView(authStatus);
            if(activeChallenge==null)content.addView(SettingsRow.row(this,"验证方式","",v->showVerificationActions()));
            if(activeChallenge==null&&lastIssue!=null)showAuth(explain(lastIssue),Ui.BAD);
            return;
        }
        String active=ThemePackStore.activeId(this);
        for(ThemePackStore.Pack pack:ThemePackStore.list(this)){
            String label=pack.id.equals(active)?"使用中":"";
            content.addView(SettingsRow.row(this,pack.name,label,v->activate(pack)));
        }
        content.addView(SettingsRow.row(this,"主题操作","",v->showThemeActions(active)));
    }

    // Main-thread only. Retain the public challenge, not the Activity or the access token.
    static final class Challenge implements GitHubAccountAuth.Callback {
        String code="",uri="";
        long expiresAt=Long.MAX_VALUE;
        volatile boolean stopped,inFlight;
        boolean retrying,checking,manual,desktop;
        boolean opened,launchFailed;
        long nextLaunchAt;
        @Override public void polling(boolean active){inFlight=active;}
        @Override public void verifying(){
            if(activeChallenge!=this||checking)return;
            checking=true;retrying=false;
            code="";uri="";expiresAt=Long.MAX_VALUE;
            ThemePackActivity a=host.get();
            if(a!=null&&!a.isFinishing()&&!a.isDestroyed())a.renderList();
        }
        @Override public boolean cancelled(){return stopped;}
        @Override public void deadline(long until){expiresAt=until;}
        @Override public void offline(boolean retry){
            if(activeChallenge!=this||retry==retrying)return;
            retrying=retry;
            ThemePackActivity a=host.get();
            if(a!=null&&!a.isDestroyed()&&!a.isFinishing())a.renderList();
        }
        void cancel(){
            if(activeChallenge!=this)return;
            stopped=true;
            done(false,"");
        }
        java.lang.ref.WeakReference<ThemePackActivity> host=new java.lang.ref.WeakReference<>(null);
        public void code(String value,String url){
            if(activeChallenge!=this)return;
            code=value;uri=url;
            ThemePackActivity a=host.get();
            if(a!=null&&!a.isFinishing()&&!a.isDestroyed())a.renderList();
        }
        public void done(boolean ok,String message){
            finishWith(ok,ok?null:issue(message));
        }
        void finishWith(boolean ok,Issue result){
            if(activeChallenge!=this)return;
            stopped=true;
            lastIssue=result;
            activeChallenge=null;code="";uri="";
            ThemePackActivity a=host.get();host.clear();
            if(a==null||a.isFinishing()||a.isDestroyed())return;
            boolean unlocked=ok&&StarAccessStore.enabled(a);
            if(unlocked)Ui.applyTheme(a);
            a.renderList();
            if(ok)Toast.makeText(a,a.t("GitHub Star 已验证","GitHub Star verified","GitHub Star を確認しました"),Toast.LENGTH_SHORT).show();
        }
    }
    static Challenge activeChallenge;
    private void startVerification(Button button){
        if(activeChallenge!=null)return;
        lastIssue=null;
        activeChallenge=new Challenge();
        renderList();
        GitHubAccountAuth.start(this,activeChallenge);
    }
    private boolean valid(Challenge pending){
        if(activeChallenge!=pending||pending.stopped||pending.checking)return false;
        if(pending.expiresAt>android.os.SystemClock.elapsedRealtime())return true;
        // A final poll may already be exchanging an accepted code. Let it finish.
        if(pending.inFlight){pending.verifying();return false;}
        pending.done(false,t("验证码已过期，请重新开始。","Code expired. Start again.","有効期限が切れました。再度お試しください。"));
        return false;
    }
    private void showChallenge(Challenge pending){
        pending.host=new java.lang.ref.WeakReference<>(this);
        if(pending.desktop){
            content.addView(Ui.rawText(this,t("正在同步已验证账号…","Syncing verified account…","確認済みアカウントを同期中…"),14,Ui.MUTED,false));
        }else if(pending.checking){
            String status=pending.retrying
                ?t("网络不稳，正在重试核验，无需重新授权。","Retrying verification. No need to sign in again.","再確認中です。再認証は不要です。")
                :t("正在核验 GitHub 账号和 Star…","Checking your GitHub account and Star…","GitHub アカウントと Star を確認中…");
            content.addView(Ui.rawText(this,status,14,Ui.MUTED,false));
        }else if(pending.code.isEmpty()){
            content.addView(Ui.text(this,LocalizedText.ui("正在生成验证码…"),14,Ui.MUTED,false));
        }else{
            TextView code=Ui.rawText(this,pending.code,26,Ui.PRIMARY,true);
            code.setGravity(Gravity.CENTER);code.setLetterSpacing(.075f);
            code.setPadding(0,Ui.dp(this,8),0,Ui.dp(this,8));
            code.setBackground(Ui.rounded(Ui.PRIMARY_SOFT,14,this));
            code.setOnClickListener(v->{if(valid(pending))copyCode(pending.code);});
            content.addView(code,new LinearLayout.LayoutParams(-1,-2));
            TextView clock=Ui.rawText(this,"",13,pending.retrying?Ui.WARN:Ui.MUTED,false);
            clock.setGravity(Gravity.CENTER);
            clock.setPadding(0,Ui.dp(this,7),0,Ui.dp(this,9));
            content.addView(clock,new LinearLayout.LayoutParams(-1,-2));
            Runnable tick=new Runnable(){
                public void run(){
                    if(clock.getParent()!=content||pending.host.get()!=ThemePackActivity.this||activeChallenge!=pending)return;
                    if(!valid(pending))return;
                    long seconds=(pending.expiresAt-android.os.SystemClock.elapsedRealtime()+999L)/1000;
                    String progress=pending.retrying?t("网络不稳，正在重试","Reconnecting","再接続中"):
                        t("等待 GitHub 授权","Waiting for GitHub","GitHub の承認待ち");
                    clock.setText(progress+(pending.expiresAt==Long.MAX_VALUE?"":String.format(java.util.Locale.ROOT,"  ·  %d:%02d",seconds/60,seconds%60)));
                    if(pending.expiresAt!=Long.MAX_VALUE)clock.postDelayed(this,1000L);
                }
            };
            clock.post(tick);
            String action=pending.manual
                ?t("打开 GitHub，手动输入","Open GitHub and enter manually","GitHub を開いて手入力")
                :pending.launchFailed?t("复制并重试","Copy & retry","コピーして再試行")
                :pending.opened?t("复制并重新打开","Copy & reopen","コピーして再度開く")
                :t("复制并打开 GitHub","Copy & open GitHub","コピーして GitHub を開く");
            Button launch=Ui.button(this,action,v->{
                if(v.getParent()!=content||pending.host.get()!=this||isFinishing()||isDestroyed()
                        ||android.os.SystemClock.elapsedRealtime()<pending.nextLaunchAt||!valid(pending))return;
                if(!pending.manual&&!copyCode(pending.code))return;
                pending.nextLaunchAt=android.os.SystemClock.elapsedRealtime()+1200L;
                try{
                    startActivity(verificationIntent(pending.uri));
                    pending.opened=true;
                    pending.launchFailed=false;
                }
                catch(android.content.ActivityNotFoundException | SecurityException ex){
                    pending.opened=false;
                    pending.launchFailed=true;
                }
                if(activeChallenge==pending&&!isDestroyed()&&!isFinishing())renderList();
            },false);
            launch.setBackground(Ui.pressable(this,Ui.PRIMARY,Ui.actionRadius(this)));launch.setTextColor(Ui.onPrimary());
            content.addView(launch,new LinearLayout.LayoutParams(-1,-2));
            long delay=pending.nextLaunchAt-android.os.SystemClock.elapsedRealtime();
            if(delay>0){
                launch.setEnabled(false);
                launch.postDelayed(()->{
                    if(launch.getParent()==content&&pending.host.get()==this&&valid(pending))launch.setEnabled(true);
                },delay);
            }
            if(pending.manual)content.addView(Ui.rawText(this,
                t("复制失败，验证码仍在上方，可手动输入。","Copy failed. Enter the code above manually.","コピーできません。上のコードを入力してください。"),
                13,Ui.BAD,false));
            else Ui.gap(content,this,8);
            String hint=pending.launchFailed
                ?t("无法打开授权页。可在任意设备访问 https://github.com/login/device，输入上方验证码并授权。",
                    "Couldn’t open GitHub. On any device, visit https://github.com/login/device and enter the code above.",
                    "ページを開けません。別の端末でも https://github.com/login/device に上のコードを入力して認証できます。")
                :pending.opened
                ?t("已授权请稍候。若只看到浏览器初始设置，可重新打开，无需换码。",
                    "Already approved? Please wait. If you only saw browser setup, reopen with the same code.",
                    "承認済みならお待ちください。ブラウザの初期設定だけが表示された場合は、同じコードで再度開けます。")
                :t("在 GitHub 输入验证码并授权，返回后自动验证。","Enter the code on GitHub and approve. Verification is automatic.","GitHub でコードを入力して承認すると自動で確認します。");
            content.addView(Ui.rawText(this,hint,13,pending.launchFailed?Ui.BAD:Ui.MUTED,false));
        }
        Ui.gap(content,this,12);
        LinearLayout actions=new LinearLayout(this);
        if(!pending.code.isEmpty()){
            actions.addView(Ui.button(this,LocalizedText.ui("复制验证码"),v->{if(valid(pending))copyCode(pending.code);},true),
                new LinearLayout.LayoutParams(0,-2,1));
            Ui.gap(actions,this,8);
        }
        actions.addView(Ui.button(this,t("取消验证","Cancel","確認を中止"),v->pending.cancel(),true),
            new LinearLayout.LayoutParams(0,-2,1));
        content.addView(actions);
    }
    Intent verificationIntent(String uri){
        if(!"https://github.com/login/device".equals(uri))throw new IllegalArgumentException("GitHub verification URL");
        Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(uri)).addCategory(Intent.CATEGORY_BROWSABLE);
        Bundle options=new Bundle();
        options.putBinder("android.support.customtabs.extra.SESSION",null);
        options.putInt("android.support.customtabs.extra.TOOLBAR_COLOR",Ui.NAV);
        int height=getResources().getDisplayMetrics().heightPixels;
        int space=Ui.dp(this,222);
        if(height>=space*2)
            options.putInt("androidx.browser.customtabs.extra.INITIAL_ACTIVITY_HEIGHT_PX",Math.min(height-space,(int)(height*.67f)));
        intent.putExtras(options);
        // Use the user's browser, not a registered GitHub deep-link handler.
        android.content.pm.PackageManager pm=getPackageManager();
        Intent web=new Intent(Intent.ACTION_VIEW,Uri.parse("https://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE);
        android.content.pm.ResolveInfo browser=pm.resolveActivity(web,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
        if(browser!=null&&browser.activityInfo!=null){
            String pkg=browser.activityInfo.packageName;
            // A chooser is not a browser. Only pin the default when it is also
            // a real handler for generic HTTPS and the official device page.
            if(pkg!=null&&!"android".equals(pkg)){
                for(android.content.pm.ResolveInfo candidate:pm.queryIntentActivities(web,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)){
                    if(candidate.activityInfo==null||!pkg.equals(candidate.activityInfo.packageName)
                            ||!java.util.Objects.equals(browser.activityInfo.name,candidate.activityInfo.name))continue;
                    if(pm.resolveActivity(new Intent(intent).setPackage(pkg),android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)!=null)
                        intent.setPackage(pkg);
                    break;
                }
            }
        }
        return intent;
    }
    private void showVerificationActions(){
        java.util.ArrayList<String> labels=new java.util.ArrayList<>();
        labels.add(t("GitHub 项目主页","Project on GitHub","GitHub プロジェクト"));
        if(BridgeStore.paired(this))labels.add(t("从电脑同步已验证账号","Sync verified account from desktop","パソコンから確認済みアカウントを同期"));
        new AlertDialog.Builder(this).setTitle(LocalizedText.ui("验证方式"))
                .setItems(labels.toArray(new String[0]),(d,w)->{if(w==0)openProject();else syncAccount();})
                .setNegativeButton(LocalizedText.ui("取消"),null).show();
    }
    private void syncAccount(){
        if(activeChallenge!=null)return;
        lastIssue=null;
        Challenge pending=new Challenge();
        pending.desktop=true;
        activeChallenge=pending;
        renderList();
        android.content.Context app=getApplicationContext();
        new Thread(()->{
            try{
                org.json.JSONObject value=ThemePackSync.fetchProof(app);
                runOnUiThread(()->{
                    if(activeChallenge!=pending||pending.cancelled())return;
                    StarAccessStore.installSyncedProof(app,value);
                    pending.done(true,"");
                });
            }catch(Exception e){
                Issue result=e instanceof ThemePackSync.NotVerified?Issue.NO_PROOF:Issue.SYNC;
                runOnUiThread(()->pending.finishWith(false,result));
            }
        },"pica-account-proof-sync").start();
    }
    private void showThemeActions(String active){
        java.util.ArrayList<String> labels=new java.util.ArrayList<>();
        boolean paired=BridgeStore.paired(this);
        if(paired)labels.add(t("从电脑同步装扮包","Sync theme packs from desktop","パソコンからテーマを同期"));
        if(active!=null&&!active.isEmpty())labels.add(t("恢复默认外观","Restore default appearance","標準の外観に戻す"));
        if(labels.isEmpty()){Toast.makeText(this,LocalizedText.ui("没有可用操作"),Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this).setTitle(LocalizedText.ui("主题操作")).setItems(labels.toArray(new String[0]),(d,w)->{
            if(paired&&w==0)syncFromDesktop();
            else{ThemePackStore.deactivate(this);Ui.applyWindow(this);Toast.makeText(this,LocalizedText.ui("已恢复默认外观"),Toast.LENGTH_SHORT).show();recreate();}
        }).setNegativeButton(LocalizedText.ui("取消"),null).show();
    }
    private void activate(ThemePackStore.Pack pack){if(!StarAccessStore.enabled(this)){Toast.makeText(this,LocalizedText.ui("请先完成 GitHub 验证"),Toast.LENGTH_LONG).show();return;}ThemePackStore.activate(this,pack.id);Ui.applyWindow(this);Toast.makeText(this,LocalizedText.ui("已应用"),Toast.LENGTH_SHORT).show();recreate();}
    private void showAuth(String text,int color){if(authStatus==null)return;authStatus.setText(text);authStatus.setTextColor(color);authStatus.setVisibility(View.VISIBLE);}
    private boolean copyCode(String value){
        Challenge pending=activeChallenge;
        if(pending==null||!valid(pending)||!pending.code.equals(value))return false;
        try{
            ClipboardManager clipboard=getSystemService(ClipboardManager.class);
            if(clipboard==null)throw new IllegalStateException();
            ClipData clip=ClipData.newPlainText("GitHub device code",value);
            android.os.PersistableBundle flags=new android.os.PersistableBundle();
            flags.putBoolean("android.content.extra.IS_SENSITIVE",true);
            clip.getDescription().setExtras(flags);
            clipboard.setPrimaryClip(clip);
            if(android.os.Build.VERSION.SDK_INT<33)Toast.makeText(this,LocalizedText.ui("验证码已复制"),Toast.LENGTH_SHORT).show();
            if(pending.manual){pending.manual=false;renderList();}
            return true;
        }catch(RuntimeException ex){
            pending.manual=true;
            renderList();
            return false;
        }
    }
    private void openProject(){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(StarAccessStore.REPOSITORY_URL)));}catch(Exception e){Toast.makeText(this,LocalizedText.ui("无法打开 GitHub"),Toast.LENGTH_SHORT).show();}}
    private void syncFromDesktop(){
        Toast.makeText(this,LocalizedText.ui("正在同步…"),Toast.LENGTH_SHORT).show();
        new Thread(()->{
            try{
                int count=ThemePackSync.syncPacks(getApplicationContext());
                runOnUiThread(()->{
                    if(isFinishing()||isDestroyed())return;
                    Toast.makeText(this,t("已同步 "+count+" 个装扮包","Synced "+count+" theme packs",count+" 件のテーマを同期しました"),Toast.LENGTH_SHORT).show();
                    Ui.applyTheme(this);renderList();
                });
            }catch(Exception e){
                runOnUiThread(()->{
                    if(!isFinishing()&&!isDestroyed())Toast.makeText(this,t("装扮包同步失败，请检查电脑连接及授权。","Theme sync failed. Check desktop connection and access.","テーマ同期に失敗しました。接続と権限をご確認ください。"),Toast.LENGTH_LONG).show();
                });
            }
        },"pica-theme-pack-sync").start();
    }
}
