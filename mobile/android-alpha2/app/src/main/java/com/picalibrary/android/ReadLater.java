package com.picalibrary.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;
import java.util.*;
import org.json.JSONArray;

/** Explicit local queue. No favorite, recommendation or read-state side effects. */
final class ReadLater {
    private ReadLater(){}
    static SharedPreferences prefs(Context c){
        return c.getSharedPreferences("read-later-v1",Context.MODE_PRIVATE);
    }
    static String label(Context c){return LocalizedText.ui(c,"稍后阅读","Read later","あとで読む");}
    static String action(Context c,String id){
        return prefs(c).contains(id)?LocalizedText.ui(c,"从稍后阅读移除","Remove from Read later","あとで読むから削除"):
            LocalizedText.ui(c,"加入稍后阅读","Save for later","あとで読むに追加");
    }
    static void addAction(Context c,UnifiedCatalogStore.Entry e,List<String> names,List<Runnable> actions){
        if(e==null||e.id==null||e.id.trim().isEmpty())return;
        boolean add=!prefs(c).contains(e.id);
        names.add(action(c,e.id));actions.add(()->{
            set(c,e,add);
            Toast.makeText(c,add?LocalizedText.ui(c,"已加入稍后阅读","Saved for later","あとで読むに追加しました"):
                LocalizedText.ui(c,"已从稍后阅读移除","Removed from Read later","あとで読むから削除しました"),Toast.LENGTH_SHORT).show();
        });
    }
    static void set(Context c,UnifiedCatalogStore.Entry e,boolean add){
        SharedPreferences p=prefs(c);
        if(!add){p.edit().remove(e.id).apply();return;}
        if(p.contains(e.id))return;
        JSONArray value=new JSONArray().put(System.currentTimeMillis()).put(e.title).put(e.displayAuthor())
            .put(String.join(" ",e.tags)+" "+String.join(" ",e.categories));
        p.edit().putString(e.id,value.toString()).apply();
    }
    static List<RecommendationHistory.Row> rows(Context c){
        List<RecommendationHistory.Row> result=new ArrayList<>();
        java.text.DateFormat fmt=new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);
        for(Map.Entry<String,?> pair:prefs(c).getAll().entrySet()){
            try{
                JSONArray data=new JSONArray(String.valueOf(pair.getValue()));
                result.add(new RecommendationHistory.Row(new UnifiedCatalogStore.Entry(pair.getKey(),
                    data.getString(1),data.getString(2)),data.optString(3),0,0,data.getLong(0),fmt));
            }catch(org.json.JSONException ignored){}
        }
        result.sort((x,y)->Long.compare(y.stamp,x.stamp));
        return result;
    }
}
