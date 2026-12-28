package com.picalibrary.android;

import java.util.Locale;

/** Online availability does not enable a source in recommendation inputs. */
final class RecommendationSources {
    private RecommendationSources(){}
    static boolean experimental(String id,String provider){
        if(id!=null&&id.trim().regionMatches(true,0,"jm:",0,3))return true;
        String name=provider==null?"":provider.trim().toLowerCase(Locale.ROOT);
        return name.equals("jm")||name.equals("jmcomic");
    }
    static boolean experimentalRow(org.json.JSONObject row){
        return experimental(row.optString("comicId",""),row.optString("providerId",""));
    }
    static boolean experimental(UnifiedCatalogStore.Entry e){
        return experimental(e.id,e.providerId);
    }
}
