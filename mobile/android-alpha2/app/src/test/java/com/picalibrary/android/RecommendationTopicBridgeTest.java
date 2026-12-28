package com.picalibrary.android;

import android.app.Application;
import android.content.Context;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class)
public final class RecommendationTopicBridgeTest {
    private static PicaClient.Comic book(String id,String... tags){
        return new PicaClient.Comic(id,"Title","Author","","","",Arrays.asList(tags),
                Collections.emptyList(),true,true,1,1,0,0);
    }

    @Test public void aliasesResolveToOneFrozenKeyPerWorkAcrossBothProviders() throws Exception {
        MobileTagRegistry registry=MobileTagRegistry.load(RuntimeEnvironment.getApplication());
        MobileTagRegistry.Resolved authority=registry.resolve("眼鏡");
        assertTrue(authority.primaryEligible());
        for(PicaClient.Comic comic:Arrays.asList(
                book("one","glasses","眼镜","眼鏡"),
                book("eh:2","female:glasses","ＦＥＭＡＬＥ：ＧＬＡＳＳＥＳ","眼镜","artist:眼鏡"))){
            List<UnifiedInterestResolver.Signal> signals=UnifiedInterestResolver.resolve(comic,registry,null,null);
            assertEquals(1,signals.size());
            UnifiedInterestResolver.Signal signal=signals.get(0);
            assertEquals(authority.canonicalKey,signal.key);
            assertEquals(authority.facet,signal.facet);
            assertEquals("glasses",signal.observedLabel);
            assertEquals(comic.id.startsWith("eh:")?"female:glasses":"pica:glasses",signal.providerCanonical);
            assertEquals(TagVocabulary.tasteKey(signal.observedLabel),TagVocabulary.tasteKey(signal.label));
        }
        assertTrue(UnifiedInterestResolver.resolve(book(" JM:3 ","眼鏡"),registry,null,null).isEmpty());
    }

    @Test public void authorityAndEntityScopesOverrideSpelling() throws Exception {
        MobileTagRegistry registry=MobileTagRegistry.load(RuntimeEnvironment.getApplication());
        for(String raw:Arrays.asList("FGO","FGO: 馬修")){
            MobileTagRegistry.Resolved original=registry.resolve(raw);
            assertTrue(original.resolved);
            MobileTagRegistry.Resolved resolved=UnifiedInterestResolver.topic(raw,registry);
            assertEquals(original.canonicalKey,resolved.canonicalKey);
            assertEquals(original.facet,resolved.facet);
            assertEquals("",UnifiedInterestResolver.flatTag(raw).namespace);
        }
        for(String ns:Arrays.asList("artist","group","cosplayer","language","reclass")){
            assertTrue(UnifiedInterestResolver.resolve(book("eh:2",ns+":glasses"),registry,null,null).isEmpty());
        }
        for(String ns:Arrays.asList("character","parody")){
            UnifiedInterestResolver.Signal entity=UnifiedInterestResolver.resolveEhTag(
                    new EhSemanticStore.Tag(ns,"glasses"),registry,null);
            assertEquals("eh:"+ns+":glasses",entity.key);
            assertEquals(ns.equals("character")?"FANDOM_CHARACTER":"FANDOM_IP",entity.facet);
        }
        for(String raw:Arrays.asList("校園","school setting")){
            assertTrue(UnifiedInterestResolver.resolve(book("one",raw),registry,null,null).isEmpty());
            assertTrue(UnifiedInterestResolver.resolve(book("eh:2","female:"+raw),registry,null,null).isEmpty());
        }
    }

    private static JSONObject row(JSONArray rows,String type,String key) throws Exception {
        for(int i=0;i<rows.length();i++){
            JSONObject item=rows.getJSONObject(i);
            if(type.equals(item.getString("targetType"))&&key.equals(item.getString("key")))return item;
        }
        throw new AssertionError(type+":"+key+" missing in "+rows);
    }

    @Test public void profileCountsWorksNotSpellingsAndPreservesManualKeys() throws Exception {
        Context context=RuntimeEnvironment.getApplication();
        String gallery="eh:1:abcdef1234",creator="eh:2:abcdef1234";
        UnifiedCatalogStore.Snapshot catalog=new UnifiedCatalogStore.Snapshot();
        for(String id:Arrays.asList("one",gallery,creator,"jm:4","imported")){
            UnifiedCatalogStore.Entry e=new UnifiedCatalogStore.Entry(id,"Sample","Author");
            e.favorite=true;
            if(id.equals("imported"))e.providerId=" JMComic ";
            e.tags.add("glasses");
            if(id.equals("one"))e.tags.addAll(Arrays.asList("眼镜","眼鏡"));
            catalog.byId.put(id,e);
        }
        for(String id:Arrays.asList(gallery,creator)){
            List<String> raw=id.equals(gallery)?Arrays.asList("female:glasses","other:眼鏡","character:glasses")
                    :Collections.singletonList("artist:glasses");
            EhSemanticStore.merge(context,new EhClient.Comic(id,id.substring(3),"Title","","Author","","","","","UNKNOWN",
                    Collections.singletonList("glasses"),raw,Collections.emptyList(),1,0d,0L,0L,"eh"));
        }
        JSONObject control=new JSONObject().put("targetType","TAG").put("key","female:glasses").put("label","Exact");
        JSONObject policy=new JSONObject().put("controls",new JSONArray().put(control));
        String before=policy.toString();
        JSONArray rows=RecommendationLocalProfile.inferred(context,catalog,policy);
        JSONObject topic=row(rows,"TAG","眼鏡");
        assertEquals("眼镜",topic.getString("label"));
        assertEquals(2,topic.getInt("supportCount"));
        assertEquals(2d/3d,topic.getDouble("supportShare"),1e-6);
        assertEquals(1,row(rows,"TAG","eh:character:glasses").getInt("supportCount"));
        JSONObject exact=row(rows,"TAG","female:glasses");
        assertTrue(exact.getBoolean("manual"));
        assertEquals(0,exact.getInt("supportCount"));
        assertEquals(before,policy.toString());
        assertEquals(5,catalog.entries().size());
    }
}
