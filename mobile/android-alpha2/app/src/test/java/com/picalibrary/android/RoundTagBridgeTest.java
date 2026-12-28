package com.picalibrary.android;
import android.app.Application;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class)
public final class RoundTagBridgeTest {
    @Test public void countWorksNotSpellingAndKeepJMOut(){
        ReaderRoundPlanner.Profile taste=new ReaderRoundPlanner.Profile();
        taste.add("one","book1",true,false,false,Arrays.asList("眼鏡","眼镜","female:glasses","language:english","artist:glasses"));
        assertEquals(1,taste.support.size());
        assertEquals(1,taste.fit(Arrays.asList("glasses","眼鏡","眼镜")));
        assertEquals(0,taste.fit(Arrays.asList("character:glasses","group:眼镜","language:glasses")));
        taste.add("two","book2",true,false,false,Collections.singletonList("ＦＥＭＡＬＥ：ＧＬＡＳＳＥＳ"));
        assertEquals(2,taste.fit(Collections.singletonList("眼镜")));
        assertEquals("L:眼镜",taste.focus(Collections.emptyList()));
        UnifiedCatalogStore.Entry a=new UnifiedCatalogStore.Entry("pica1"),b=new UnifiedCatalogStore.Entry("eh:2"),jm=new UnifiedCatalogStore.Entry("jm:3");
        a.favorite=b.favorite=jm.favorite=true;
        a.tags.addAll(Arrays.asList("眼鏡","眼镜"));b.tags.add("female:glasses");jm.tags.add("glasses");
        List<NextRoundChoice.Tag> all=NextRoundChoice.tags(Arrays.asList(a,b,jm),Collections.emptySet());
        assertEquals(1,all.size());assertEquals(2,all.get(0).count);
        assertEquals("眼镜",all.get(0).name);
    }
    @Test public void sessionMatchesAliasesButNotNamedEntitiesOrPersistedControl(){
        PicaClient.Comic book=new PicaClient.Comic("eh:2","Sky","Test","","","",Arrays.asList("female:glasses","character:sci-fi"),Collections.emptyList(),true,false,0,0,0,0);
        assertTrue(RecommendationPolicyStore.matchesTarget(book,"TAG","眼鏡"));
        assertFalse(RecommendationPolicyStore.matchesTarget(book,"TAG","male:glasses"));
        assertFalse(RecommendationPolicyStore.matchesTarget(book,"TAG","科幻"));
        assertFalse(RecommendationPolicyStore.matchesTarget(book,"FANDOM","眼镜"));
        assertFalse(RecommendationPolicyStore.matches(book,"TAG","眼镜"));
        assertTrue(RecommendationPolicyStore.matches(book,"TAG","female:glasses"));
    }
    @Test public void creatorIsNotTopicEvenWithARegistryHit() throws Exception{
        MobileTagRegistry reg=MobileTagRegistry.load(RuntimeEnvironment.getApplication());
        for(String ns:Arrays.asList("artist","group","language","reclass","cosplayer")){
            UnifiedInterestResolver.Signal s=UnifiedInterestResolver.resolveEhTag(new EhSemanticStore.Tag(ns,"眼镜"),reg,null);
            assertFalse(s.eligible);
        }
        assertEquals("FANDOM_CHARACTER",UnifiedInterestResolver.resolveEhTag(new EhSemanticStore.Tag("character","眼镜"),reg,null).facet);
    }
}
