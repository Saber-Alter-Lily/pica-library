package com.picalibrary.android;

import android.content.Context;
import java.net.URLEncoder;
import org.json.*;

/** Pulls authenticated Star proof and data-only theme packs. Active theme remains device-local. */
final class ThemePackSync {
    private ThemePackSync(){}
    static final class NotVerified extends Exception {}
    interface Read {String text(Context c,String path,int limit)throws Exception;}
    // Validate this response, not the previous proof already on the device.
    static JSONObject fetchProof(Context c)throws Exception {
        return fetchProof(c,BridgeBinaryClient::text);
    }
    static JSONObject fetchProof(Context c,Read reader)throws Exception {
        if(!BridgeStore.paired(c))throw new IllegalStateException("尚未配对 Desktop");
        JSONObject star=new JSONObject(reader.text(c,"/mobile/v1/star-access",64*1024));
        if(Boolean.FALSE.equals(star.opt("unlocked")))throw new NotVerified();
        Object id=star.opt("githubUserId");
        if(!Boolean.TRUE.equals(star.opt("unlocked"))||star.optInt("schema")!=2
                ||!"github-account-device-flow".equals(star.optString("authMethod"))
                ||!(star.opt("githubUser") instanceof String)
                ||!star.optString("githubUser","").matches("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?")
                ||!(id instanceof Integer||id instanceof Long)||star.optLong("githubUserId",0L)<=0
                ||star.optLong("githubUserId")>9007199254740991L)
            throw new JSONException("Invalid desktop proof");
        java.time.Instant.parse(star.getString("verifiedAt"));
        return star;
    }
    // The periodic worker may bootstrap a missing proof. Manual account sync ends
    // after proof installation, and manual pack downloads never replace a proof.
    static int sync(Context c) throws Exception {
        if(!StarAccessStore.hasAccountProof(c))StarAccessStore.installSyncedProof(c,fetchProof(c));
        return syncPacks(c);
    }
    static int syncPacks(Context c) throws Exception {
        if(!BridgeStore.paired(c))throw new IllegalStateException("尚未配对 Desktop");
        if(!StarAccessStore.enabled(c))throw new SecurityException("请先使用 GitHub 账号验证 Star，或从已配对电脑同步已验证凭证");
        String activeBefore=ThemePackStore.activeId(c);
        JSONObject root=new JSONObject(BridgeBinaryClient.text(c,"/mobile/v1/themes",512*1024));
        JSONArray packs=root.optJSONArray("packs");int installed=0;
        if(packs!=null)for(int i=0;i<packs.length();i++){
            JSONObject p=packs.optJSONObject(i);if(p==null)continue;String id=p.optString("id","").trim();if(id.isEmpty())continue;
            byte[] zip=BridgeBinaryClient.get(c,"/mobile/v1/themes/"+URLEncoder.encode(id,"UTF-8").replace("+","%20"),24*1024*1024);
            ThemePackStore.install(c,zip);installed++;
        }
        // Deliberately ignore Desktop activeThemeId. Theme packs are shared,
        // but Desktop and Android each own their local active-theme selection.
        if(!activeBefore.isEmpty()){
            try{ThemePackStore.activate(c,activeBefore);}catch(Exception ignored){}
        }
        Ui.applyTheme(c);return installed;
    }
}
