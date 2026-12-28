package com.picalibrary.android;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.Instant;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Local latest-wins recommendation feedback. Optional reasons never gate sentiment. */
final class RecommendationFeedbackStore {
    private static final String PREFS="recommendation-feedback-v1";
    private static final String SENTIMENT="sentiment:";
    private static final String REASONS="reasons:";
    private static final String UPDATED="updated:";
    private static final String DIRTY="dirty:";
    private static final String ASK_REASONS="ask_optional_reasons";
    private RecommendationFeedbackStore(){}

    private static SharedPreferences prefs(Context context){return context.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    private static String cleanId(String comicId){return comicId==null?"":comicId.trim();}
    private static String cleanSentiment(String sentiment){String value=sentiment==null?"":sentiment.trim().toLowerCase(Locale.ROOT);if(!"like".equals(value)&&!"dislike".equals(value))throw new IllegalArgumentException("sentiment must be like or dislike");return value;}

    // The desktop protocol has no neutral sentiment. Only locally staged edits can be undone.
    private static final String UNDO="before:";
    static synchronized boolean canUndo(Context c,String id){
        return prefs(c).contains(UNDO+cleanId(id));
    }
    private static final String LIKED_IDENTITY="liked-identity:";
    static final class LikedIdentity {
        final String author,work;
        LikedIdentity(String author,String work){this.author=author;this.work=work;}
    }
    static synchronized LikedIdentity likedIdentity(Context c,String id){
        if(!isLiked(c,id)||RecommendationSources.experimental(id,null))return null;
        String raw=prefs(c).getString(LIKED_IDENTITY+cleanId(id),"");
        if(raw.isEmpty())return null;
        try{
            JSONArray row=new JSONArray(raw);
            return new LikedIdentity(row.getString(0),row.getString(1));
        }catch(org.json.JSONException invalid){return null;}
    }
    // Metadata only: no timestamps, dirty flags, upload payload or inference from impressions.
    static synchronized int rememberLegacyLikes(Context c,NativeRecommendationStore.Snapshot round,
            UnifiedCatalogStore.Snapshot catalog,PortableRecommendationPackageStore.Snapshot portable){
        if(round.cycleId.isEmpty()||round.displayedIds.isEmpty())return 0;
        SharedPreferences p=prefs(c);
        Map<String,String> identities=new HashMap<>();
        Set<String> ambiguous=new HashSet<>();
        for(List<NativeRecommendationStore.Item> page:round.batches)for(NativeRecommendationStore.Item item:page){
            String id=item.comicId;
            if(id==null||id.isEmpty()||!round.displayedIds.contains(id)||p.contains(LIKED_IDENTITY+id)||!isLiked(c,id))continue;
            UnifiedCatalogStore.Entry local=catalog.byId.get(id);
            PortableRecommendationPackageStore.Candidate remote=portable.candidateById.get(id);
            if((local!=null&&RecommendationSources.experimental(local))||
                    RecommendationSources.experimental(id,remote==null?null:remote.providerId))continue;
            String author=ReaderRoundPlanner.author(item.author);
            if(local!=null&&!ReaderRoundPlanner.author(local.displayAuthor()).isEmpty())
                author=ReaderRoundPlanner.author(local.displayAuthor());
            else if(remote!=null&&!ReaderRoundPlanner.author(remote.canonicalAuthor).isEmpty())
                author=ReaderRoundPlanner.author(remote.canonicalAuthor);
            String work=portable.identityByComic.containsKey(id)?portable.workId(id):item.confirmedWorkId;
            if(author.isEmpty()&&work.isEmpty())continue;
            String identity=new JSONArray().put(author).put(work).toString();
            String other=identities.putIfAbsent(id,identity);
            if(other!=null&&!other.equals(identity))ambiguous.add(id);
        }
        identities.keySet().removeAll(ambiguous);
        if(!identities.isEmpty()){
            SharedPreferences.Editor edit=p.edit();
            identities.forEach((id,value)->edit.putString(LIKED_IDENTITY+id,value));
            edit.apply();
        }
        return identities.size();
    }
    static synchronized void setItemSentiment(Context c,NativeRecommendationStore.Item item,String value){
        setSentiment(c,item.comicId,value,item);
    }
    static synchronized void setSentiment(Context context,String comicId,String sentiment){
        setSentiment(context,comicId,sentiment,null);
    }
    private static void setSentiment(Context context,String comicId,String sentiment,NativeRecommendationStore.Item item){
        String id=cleanId(comicId);if(id.isEmpty())throw new IllegalArgumentException("comic id is required");
        String value=cleanSentiment(sentiment);
        SharedPreferences p=prefs(context);
        if(value.equals(sentiment(context,id)))return;
        SharedPreferences.Editor edit=p.edit();
        if(!p.contains(UNDO+id)){
            JSONArray prior=new JSONArray().put(sentiment(context,id)).put(p.getString(UPDATED+id,""))
                .put(p.getBoolean(DIRTY+id,false)).put(new JSONArray(reasons(context,id))).put(p.getString(LIKED_IDENTITY+id,""));
            edit.putString(UNDO+id,prior.toString());
        }
        if("like".equals(value)&&item!=null&&!RecommendationSources.experimental(id,null)){
            String by=ReaderRoundPlanner.author(item.author);
            if(!by.isEmpty()||!item.confirmedWorkId.isEmpty())
                edit.putString(LIKED_IDENTITY+id,new JSONArray().put(by).put(item.confirmedWorkId).toString());
        }else edit.remove(LIKED_IDENTITY+id);
        edit.putString(SENTIMENT+id,value).putString(UPDATED+id,Instant.now().toString())
            .putBoolean(DIRTY+id,true).remove(REASONS+id).apply();
        RecommendationPolicyStore.markMutation(context);
    }
    static synchronized boolean undo(Context c,String comicId,String expected){
        String id=cleanId(comicId);SharedPreferences p=prefs(c);
        if(!canUndo(c,id)||!sentiment(c,id).equals(expected))return false;
        try{
            JSONArray prior=new JSONArray(p.getString(UNDO+id,""));
            SharedPreferences.Editor edit=p.edit().remove(UNDO+id).remove(DIRTY+id).remove(REASONS+id);
            String identity=prior.optString(4,"");
            if(identity.isEmpty())edit.remove(LIKED_IDENTITY+id);
            else edit.putString(LIKED_IDENTITY+id,identity);
            if(prior.getString(0).isEmpty())edit.remove(SENTIMENT+id).remove(UPDATED+id);
            else{
                edit.putString(SENTIMENT+id,prior.getString(0)).putString(UPDATED+id,prior.getString(1));
                if(prior.getBoolean(2))edit.putBoolean(DIRTY+id,true);
                Set<String> values=new LinkedHashSet<>();
                JSONArray reasons=prior.getJSONArray(3);
                for(int i=0;i<reasons.length();i++)values.add(reasons.getString(i));
                edit.putStringSet(REASONS+id,values);
            }
            edit.apply();RecommendationPolicyStore.markMutation(c);return true;
        }catch(org.json.JSONException invalid){return false;}
    }
    // Preview never consumes an undo. Freeze only the real upload; never hold this lock over HTTP.
    static synchronized JSONObject forUpload(Context c){
        JSONObject payload=RecommendationPolicyStore.syncPayload(c);
        JSONArray rows=payload.optJSONArray("feedback");
        SharedPreferences.Editor edit=prefs(c).edit();
        for(int i=0;rows!=null&&i<rows.length();i++)edit.remove(UNDO+rows.optJSONObject(i).optString("comicId"));
        edit.apply();return payload;
    }
    static synchronized void acknowledgeSent(Context c,JSONArray rows){
        if(rows==null)return;
        SharedPreferences p=prefs(c);SharedPreferences.Editor edit=p.edit();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            String id=row.optString("comicId"),stamp=row.optString("updatedAt");
            if(stamp.equals(p.getString(UPDATED+id,""))&&sentiment(c,id).equals(row.optString("sentiment"))){
                edit.remove(DIRTY+id);
            }else if(p.contains(UNDO+id)){
                try{
                    JSONArray prior=new JSONArray(p.getString(UNDO+id,""));
                    if(prior.getString(1).equals(stamp)&&prior.getString(0).equals(row.optString("sentiment"))){
                        prior.put(2,false);edit.putString(UNDO+id,prior.toString());
                    }
                }catch(org.json.JSONException ignored){}
            }
        }
        edit.apply();
    }
    static String sentiment(Context context,String comicId){return prefs(context).getString(SENTIMENT+cleanId(comicId),"");}
    static boolean recentlyLiked(Context c,String id){if(!isLiked(c,id))return false;try{return Instant.parse(prefs(c).getString(UPDATED+id,"")).isAfter(Instant.now().minusSeconds(30L*86400));}catch(Exception ignored){return false;}}
    static boolean isLiked(Context context,String comicId){return "like".equals(sentiment(context,comicId));}
    static boolean isDisliked(Context context,String comicId){return "dislike".equals(sentiment(context,comicId));}
    static boolean hasFeedback(Context context,String comicId){String value=sentiment(context,comicId);return "like".equals(value)||"dislike".equals(value);}
    static Set<String> feedbackIds(Context context){LinkedHashSet<String> ids=new LinkedHashSet<>();for(String key:prefs(context).getAll().keySet())if(key.startsWith(SENTIMENT)){String id=key.substring(SENTIMENT.length());if(!id.isEmpty()&&!RecommendationSources.experimental(id,null))ids.add(id);}return ids;}

    static synchronized void setReasons(Context context,String comicId,String sentiment,Collection<String> reasons){
        String id=cleanId(comicId);String current=RecommendationFeedbackStore.sentiment(context,id);String expected=cleanSentiment(sentiment);if(!expected.equals(current))return;
        LinkedHashSet<String> values=new LinkedHashSet<>();if(reasons!=null)for(String reason:reasons){String value=reason==null?"":reason.trim();if(!value.isEmpty())values.add(value);}prefs(context).edit().putStringSet(REASONS+id,values).putString(UPDATED+id,Instant.now().toString()).putBoolean(DIRTY+id,true).apply();
        RecommendationPolicyStore.markMutation(context);
    }
    static Set<String> reasons(Context context,String comicId){Set<String> stored=prefs(context).getStringSet(REASONS+cleanId(comicId),Collections.emptySet());return new LinkedHashSet<>(stored==null?Collections.emptySet():stored);}

    static synchronized JSONArray dirtyPayload(Context context){JSONArray out=new JSONArray();SharedPreferences p=prefs(context);for(String key:p.getAll().keySet()){if(!key.startsWith(DIRTY)||!p.getBoolean(key,false))continue;String id=key.substring(DIRTY.length());if(RecommendationSources.experimental(id,null))continue;String sentiment=RecommendationFeedbackStore.sentiment(context,id);if(!"like".equals(sentiment)&&!"dislike".equals(sentiment))continue;JSONObject row=new JSONObject();try{row.put("comicId",id);row.put("sentiment",sentiment);row.put("reasons",new JSONArray(RecommendationFeedbackStore.reasons(context,id)));row.put("updatedAt",p.getString(UPDATED+id,""));out.put(row);}catch(Exception ignored){}}return out;}
    static void clearDirty(Context context){SharedPreferences p=prefs(context);SharedPreferences.Editor edit=p.edit();for(String key:p.getAll().keySet())if(key.startsWith(DIRTY))edit.remove(key);edit.apply();}

    static synchronized void importSynced(Context context,JSONArray rows){
        if(rows==null)return;SharedPreferences p=prefs(context);SharedPreferences.Editor edit=p.edit();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            String id=cleanId(row.optString("comicId","")),value=row.optString("sentiment","").trim().toLowerCase(Locale.ROOT);
            if(id.isEmpty()||RecommendationSources.experimentalRow(row)||(!"like".equals(value)&&!"dislike".equals(value))||p.getBoolean(DIRTY+id,false))continue;
            String remoteAt=row.optString("occurredAt",""),localAt=p.getString(UPDATED+id,"");
            if(localAt!=null&&!localAt.isEmpty()&&!remoteAt.isEmpty()&&localAt.compareTo(remoteAt)>0)continue;
            LinkedHashSet<String> reasons=new LinkedHashSet<>();
            JSONArray raw=row.optJSONArray("reasons");if(raw!=null)for(int j=0;j<raw.length();j++){String reason=raw.optString(j,"").trim();if(!reason.isEmpty())reasons.add(reason);}
            if(!"like".equals(value))edit.remove(LIKED_IDENTITY+id);
            edit.putString(SENTIMENT+id,value).putString(UPDATED+id,remoteAt).putStringSet(REASONS+id,reasons).remove(DIRTY+id);
        }
        edit.apply();
    }

    static boolean askReasons(Context context){return prefs(context).getBoolean(ASK_REASONS,false);}
    static void setAskReasons(Context context,boolean enabled){prefs(context).edit().putBoolean(ASK_REASONS,enabled).apply();}
}
