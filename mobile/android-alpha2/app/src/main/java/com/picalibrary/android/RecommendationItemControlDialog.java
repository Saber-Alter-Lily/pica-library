package com.picalibrary.android;

import android.app.*;
import android.content.Intent;
import android.widget.Toast;
import java.util.*;

/** Item-level recommendation semantics shared by recommendation cards and comic detail. */
final class RecommendationItemControlDialog {
    static void show(Activity activity,UnifiedCatalogStore.Entry entry,Runnable onChanged){
        if(activity==null||entry==null||entry.id==null||entry.id.isEmpty())return;
        new RecommendationItemControlDialog(activity,entry,onChanged).mainMenu();
    }

    private final Activity a;
    private final UnifiedCatalogStore.Entry book;
    private final Runnable onChanged;
    private final String author;
    private RecommendationItemControlDialog(Activity a,UnifiedCatalogStore.Entry book,Runnable changed){
        this.a=a;this.book=book;this.onChanged=changed;
        author=book.displayAuthor();
    }
    private String t(String zh,String en,String ja){return LocalizedText.ui(a,zh,en,ja);}
    private void done(String message){changed(a,onChanged,message);}
    private final class Menu {
        final List<String> names=new ArrayList<>();
        final List<Runnable> actions=new ArrayList<>();
        void add(String label,Runnable action){names.add(label);actions.add(action);}
        void show(String title, Runnable back){
            if(a.isFinishing()||a.isDestroyed())return;
            AlertDialog.Builder dialog=new AlertDialog.Builder(a).setTitle(title)
                .setItems(names.toArray(new String[0]),(d,i)->actions.get(i).run());
            if(back==null)dialog.setNegativeButton(t("关闭","Close","閉じる"),null);
            else dialog.setNegativeButton(t("返回","Back","戻る"),(d,w)->back.run())
                .setOnCancelListener(d->{if(!a.isChangingConfigurations())back.run();});
            dialog.show();
        }
    }
    private void mainMenu(){
        Menu menu=new Menu();
        ReadLater.addAction(a,book,menu.names,menu.actions);
        if(!ReaderRoundPlanner.author(author).isEmpty()){
            if(!authorBlocked(a,author))menu.add(t("本次想看此作者","Focus on this author","今回はこの作者を優先"),()->{
                RecommendationPolicyStore.setLocalSessionIntent(a,"AUTHOR",author,author);
                done(t("下一轮优先考虑此作者","Prioritized for the next round","次回はこの作者を優先します"));
            });
            menu.add(t("作者偏好…","Author preferences…","作者の設定…"),this::authors);
        }
        menu.add(t("作品状态与隐藏…","Work status & visibility…","作品の状態・非表示…"),this::work);
        menu.show(t("作品操作","Work options","作品の操作"),null);
    }
    private void authors(){
        Menu menu=new Menu();
        boolean blocked=authorBlocked(a,author);
        if(!blocked){
            menu.add(t("多推荐这位作者","Show more","もっと表示"),()->control("MORE",2,t("已提高作者偏好","Preference increased","優先度を上げました")));
            menu.add(t("少推荐这位作者","Show less","表示を減らす"),()->control("LESS",-2,t("已降低作者偏好","Preference reduced","優先度を下げました")));
        }
        menu.add(t("调整作者与标签…","Author & tags…","作者とタグを調整…"),()->
            a.startActivity(new Intent(a,RecommendationControlActivity.class).putExtra("query",author.trim())));
        if(blocked)menu.add(t("恢复推荐","Unblock","ブロック解除"),()->control("DEFAULT",null,t("已恢复推荐","Unblocked","解除しました")));
        else menu.add(t("屏蔽这位作者…","Block this author…","作者をブロック…"),this::confirmBlock);
        menu.show(author,this::mainMenu);
    }
    private void control(String direction,Integer delta,String message){
        RecommendationPolicyStore.setLocalControl(a,"AUTHOR",author,author,direction,"PERSISTENT",delta);
        done(message);
    }
    private void confirmBlock(){
        new AlertDialog.Builder(a).setTitle(t("屏蔽这位作者？","Block this author?","作者をブロックしますか？"))
            .setMessage(t("不再推荐「"+author+"」的作品。已有收藏不会删除。",
                "Stop recommending works by "+author+". Favorites are kept.",
                "「"+author+"」の作品をおすすめから除外します。お気に入りは残ります。"))
            .setPositiveButton(t("屏蔽","Block","ブロック"),(d,w)->control("BLOCK",null,t("已屏蔽此作者","Author blocked","ブロックしました")))
            .setNegativeButton(android.R.string.cancel,(d,w)->authors())
            .setOnCancelListener(d->{if(!a.isChangingConfigurations())authors();}).show();
    }
    private void work(){
        Menu menu=new Menu();
        if(book.favorite){
            boolean excluded=RecommendationPolicyStore.tasteExcluded(a,book.id);
            menu.add(excluded?t("恢复用于推荐口味","Use for recommendations","好みに反映する"):
                t("保留收藏，不计入口味","Keep favorite, ignore for taste","お気に入りを残し、好みから除外"),()->{
                    RecommendationPolicyStore.setTasteExcluded(a,book.id,!excluded);
                    done(excluded?t("已恢复参与推荐","Included again","好みに反映します"):t("收藏保留，已从口味排除","Favorite kept, excluded from taste","お気に入りを残し、好みから除外しました"));
                });
        }
        disposition(menu,"temporary",t("暂时隐藏 30 天","Hide for 30 days","30日間非表示"),t("取消暂时隐藏","Unhide","非表示を解除"));
        disposition(menu,"already_seen",t("标为已看过","Mark as read","既読にする"),t("取消已看过","Clear read mark","既読を解除"));
        disposition(menu,"already_owned",t("标为已拥有","Mark as owned","所持済みにする"),t("取消已拥有","Clear owned mark","所持済みを解除"));
        disposition(menu,"duplicate",t("标为重复上传","Mark as duplicate","重複にする"),t("取消重复标记","Clear duplicate mark","重複を解除"));
        menu.show(t("作品状态与隐藏","Work status & visibility","作品の状態・非表示"),this::mainMenu);
    }
    private void disposition(Menu menu,String kind,String add,String remove){
        boolean active=RecommendationPolicyStore.dispositionActive(a,book.id,kind);
        String action=active?remove:add;
        menu.add(action,()->{
            RecommendationPolicyStore.setItemDisposition(a,book.id,kind,!active,30);
            done("✓ "+action);
        });
    }

    private static boolean authorBlocked(Activity activity,String author){
        String wanted=normalize(author);
        org.json.JSONArray controls=RecommendationPolicyStore.controls(activity);
        for(int i=0;i<controls.length();i++){
            org.json.JSONObject row=controls.optJSONObject(i);if(row==null)continue;
            if("AUTHOR".equals(row.optString("targetType"))&&
                wanted.equals(normalize(row.optString("key")))&&
                "BLOCK".equals(row.optString("direction")))return true;
        }
        return false;
    }

    private static String normalize(String value){
        return ReaderRoundPlanner.normalize(value);
    }

    private static void changed(Activity activity,Runnable onChanged,String message){
        Toast.makeText(activity,message+LocalizedText.ui(activity," · 下次连接可同步"," · Sync on reconnect"," · 次回接続時に同期可能"),Toast.LENGTH_SHORT).show();
        if(onChanged!=null)onChanged.run();
    }
}
