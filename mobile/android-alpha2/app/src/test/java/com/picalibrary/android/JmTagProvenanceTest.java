package com.picalibrary.android;

import java.lang.reflect.Method;
import java.util.*;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.picalibrary.sources.JmSource;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public final class JmTagProvenanceTest {
    private long epoch;
    private MobileTagRegistry registry;

    @Before public void setup()throws Exception{
        JmNative.close();
        epoch=JmNative.epoch();
        registry=MobileTagRegistry.load(RuntimeEnvironment.getApplication());
    }
    @After public void tearDown(){JmNative.close();}

    private static Map<String,Object> row(String id,boolean detail,boolean known,String... raw){
        Map<String,Object> row=new LinkedHashMap<>(),metadata=new LinkedHashMap<>();
        row.put("comicId",id);row.put("providerId","jm");row.put("title",detail?"Full":"Brief");
        row.put("tags",Arrays.asList(raw));row.put("providerMetadata",metadata);
        metadata.put("metadataCompleteness",detail?"DETAIL":"SUMMARY");
        metadata.put("tagsAvailability",known?"KNOWN":"PENDING");metadata.put("rawTags",Arrays.asList(raw));
        return row;
    }
    private static void retain(Map<String,Object> row)throws Exception{
        Method retain=JmNative.class.getDeclaredMethod("retain",JmSource.class,Map.class);
        retain.setAccessible(true);retain.invoke(null,JmNative.source(),row);
    }

    @Test public void sameDisplayNameCannotManufactureATopicOrMergeEntities()throws Exception{
        String original="FGO: 馬修",display="Fate / Grand Order: 馬修";
        assertTrue(registry.resolve(original).facet.startsWith("FANDOM_"));
        Map<String,Object> first=row("jm:17",true,true,original);
        // Reproduce a row enriched by an older display bridge. Neither visible
        // label below is evidence of a provider tag.
        first.put("jmDisplayTags",Arrays.asList(display,"眼镜"));
        retain(first);retain(row("jm:18",true,true,display));
        assertEquals(Arrays.asList(display,"眼镜"),JmNative.entry("jm:17").tags);
        CrossSourceTags index=new CrossSourceTags(registry);
        assertTrue(JmNative.indexTags(index,"jm:17",epoch));
        assertTrue(JmNative.indexTags(index,"jm:18",epoch));
        index.addTag("pica:9","pica","",original,null);
        index.addTag("eh:8","eh","character",original,display);
        index.addTag("pica:7","pica","","眼镜",null);
        assertEquals(Collections.singleton("jm:17"),index.groups.get("jm::fgo: 馬修").ids);
        assertEquals(Collections.singleton("jm:18"),index.groups.get("jm::fate / grand order: 馬修").ids);
        assertEquals(Collections.singleton("pica:7"),index.groups.get("topic:眼镜").ids);
        assertEquals(5,index.groups.size());
        JmNative.bridgeTags(RuntimeEnvironment.getApplication(),Collections.singletonList("jm:17"));
        assertEquals(Collections.singletonList(original),JmNative.entry("jm:17").tags);
        assertEquals(Collections.singletonList(original),JmNative.lookupTerms("jm:17",false,epoch));
    }

    @Test public void detailSurvivesSummaryAndTopicsStillBridgeOncePerComic()throws Exception{
        retain(row("jm:17",true,true,"glasses","眼鏡","校園"));
        JmNative.bridgeTags(RuntimeEnvironment.getApplication(),Collections.singletonList("jm:17"));
        retain(row("jm:17",false,true,"冒险"));
        CrossSourceTags index=new CrossSourceTags(registry);
        assertTrue(JmNative.indexTags(index,"jm:17",epoch));
        index.addTag("pica:2","pica","","眼镜",null);
        index.addTag("eh:3","eh","female","GLASSES",null);
        assertEquals(3,index.groups.get("topic:眼镜").ids.size());
        assertEquals(Arrays.asList("眼镜","校园"),index.labels.get("jm:17"));
        assertEquals(Arrays.asList("glasses","眼鏡","校園"),JmNative.lookupTerms("jm:17",false,epoch));
        assertEquals("Full",JmNative.entry("jm:17").title);
        assertFalse(index.groups.containsKey("topic:冒险"));
    }

    @Test public void unknownEmptyAndSupersededSessionsAreDistinct()throws Exception{
        CrossSourceTags index=new CrossSourceTags(registry);
        retain(row("jm:17",false,false));
        assertFalse(JmNative.indexTags(index,"jm:17",epoch));
        retain(row("jm:17",true,true));
        retain(row("jm:17",false,true,"glasses"));
        assertTrue(JmNative.indexTags(index,"jm:17",epoch));
        assertTrue(index.groups.isEmpty());
        JmNative.close();retain(row("jm:17",true,true,"glasses"));
        assertFalse(JmNative.indexTags(index,"jm:17",epoch));
        assertFalse(JmNative.indexTags(index,"jm:18",JmNative.epoch()));
        assertTrue(index.groups.isEmpty());
        assertTrue(JmNative.indexTags(index,"jm:17",JmNative.epoch()));
        assertEquals(Collections.singleton("jm:17"),index.groups.get("topic:眼镜").ids);
    }
}
