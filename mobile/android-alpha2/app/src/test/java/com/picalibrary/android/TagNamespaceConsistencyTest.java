package com.picalibrary.android;

import android.app.Application;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,application=Application.class)
public final class TagNamespaceConsistencyTest {
    @Test public void flatAndStructuredEhShareOneTopicWithPicaAndJm(){
        String wide="ＦＥＭＡＬＥ：ＧＬＡＳＳＥＳ";
        UnifiedCatalogStore.Entry flat=new UnifiedCatalogStore.Entry("legacy-exh","flat","");
        flat.providerId="exh";
        flat.tags.addAll(Arrays.asList(" Female : GLASSES ",wide,"language:english","ＲＥＣＬＡＳＳ：test"));
        UnifiedCatalogStore.Entry rich=new UnifiedCatalogStore.Entry("eh:2:abcdef1234","rich","");
        rich.providerId="eh";
        EhSemanticStore.Snapshot snapshot=new EhSemanticStore.Snapshot();
        EhSemanticStore.Record record=new EhSemanticStore.Record(rich.id);
        record.rawTags.add(new EhSemanticStore.Tag("",wide));
        record.rawTags.add(new EhSemanticStore.Tag("female","glasses"));
        record.rawTags.add(new EhSemanticStore.Tag("language","english"));
        snapshot.byComicId.put(rich.id,record);
        CrossSourceTags page=new CrossSourceTags(null);
        page.index(flat,null,null);
        page.index(rich,snapshot,null);
        page.addTag("pica","pica","","眼鏡",null);
        page.addTag("jm:3","jm","","眼镜",null);
        assertEquals(1,page.groups.size());
        assertEquals(4,page.sorted().get(0).ids.size());
        assertEquals(Collections.singletonList("眼镜"),page.labels.get(flat.id));
        assertEquals(Collections.singletonList("眼镜"),page.labels.get(rich.id));
        assertEquals("眼镜",TagVocabulary.label(wide));
        assertTrue(TagVocabulary.matchesAlias("眼镜"," ＧＬＡＳＳＥＳ "));
        assertEquals(wide,flat.tags.get(1));
    }

    @Test public void creatorsAndUnknownColonNamesRemainProviderScoped(){
        String creator="ＡＲＴＩＳＴ：ＧＬＡＳＳＥＳ";
        assertEquals(creator,TagVocabulary.label(creator));
        assertFalse(TagVocabulary.matchesAlias(creator,"眼镜"));
        CrossSourceTags page=new CrossSourceTags(null);
        page.addTag("creator","eh","",creator,null);
        page.addTag("persona","eh","","character:group:glasses",null);
        page.addTag("ordinary","pica","","眼镜",null);
        assertEquals(3,page.groups.size());
        assertEquals(Collections.singleton("ordinary"),page.groups.get("topic:眼镜").ids);
        assertEquals(Collections.singleton("creator"),page.groups.get("eh:artist:glasses").ids);
        assertTrue(page.groups.containsKey("eh:character:group:glasses"));
    }
}
