package com.picalibrary.android;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.util.Collections;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.picalibrary.sources.JmTags;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public final class JmOnlineBoundaryTest {
    private String coverHost(){
        return io.github.jukomu.jmcomic.core.constant.JmConstants.DEFAULT_IMAGE_DOMAINS.get(0);
    }
    @Test public void coverOnlyAcceptsSdkImageHostsAndMatchingAlbum(){
        String url="https://"+coverHost()+"/media/albums/17.jpg";
        assertTrue(JmCover.accepts("jm:17",url));
        for(String invalid:Arrays.asList(url+"?other",url+"#fragment",url.replace("https","http"),
                url.replace("17.jpg","18.jpg"),url.replace(coverHost(),"localhost"),
                url.replace(coverHost(),coverHost()+".invalid"),url.replace("https://","https://name@"),
                url.replace("albums/","albums/../"),url.replace(coverHost(),coverHost()+":1234")))
            assertFalse(JmCover.accepts("jm:17",invalid));
        assertFalse(JmCover.accepts("17",url));
    }
    @Test public void coverRequestsCoalesceAndRetiredSessionCannotPublish()throws Exception{
        JmNative.close();
        long epoch=JmNative.epoch();
        java.util.Map<String,Object> row=new java.util.HashMap<>();
        row.put("comicId","jm:17");row.put("providerId","jm");
        row.put("coverUrl","https://"+coverHost()+"/media/albums/17.jpg");
        java.lang.reflect.Method retain=JmNative.class.getDeclaredMethod("retain",org.picalibrary.sources.JmSource.class,java.util.Map.class);
        retain.setAccessible(true);retain.invoke(null,JmNative.source(),row);
        assertTrue(android.text.TextUtils.isEmpty(JmNative.entry("jm:17").picaCoverUrl));
        java.util.concurrent.CountDownLatch started=new java.util.concurrent.CountDownLatch(1),release=new java.util.concurrent.CountDownLatch(1);
        android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(16,16,android.graphics.Bitmap.Config.ARGB_8888);
        try{
            java.util.concurrent.CompletableFuture<android.graphics.Bitmap> first=JmCover.request("jm:17",epoch,url->{
                started.countDown();
                try{release.await(6,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException ignored){}
                return image;
            });
            assertTrue(started.await(4,java.util.concurrent.TimeUnit.SECONDS));
            assertSame(first,JmCover.request("jm:17",epoch,url->null));
            JmNative.close();release.countDown();
            assertNull(first.get(4,java.util.concurrent.TimeUnit.SECONDS));
            assertNull(JmCover.request("jm:17",epoch,url->image).get());
        }finally{release.countDown();JmNative.close();}
    }
    @Test public void coverRejectsOversizeBodyBeforeDecode()throws Exception{
        assertNull(JmCover.decode(new java.io.ByteArrayInputStream(new byte[3*1024*1024+1])));
    }
    private java.util.Map<String,Object> fixture(boolean detail,boolean known,String... labels){
        java.util.Map<String,Object> row=new java.util.HashMap<>(),meta=new java.util.HashMap<>();
        row.put("comicId","jm:17");row.put("providerId","jm");
        row.put("title",detail?"Complete title":"Summary");row.put("author",detail?"Complete author":"");
        row.put("tags",Arrays.asList(labels));row.put("providerMetadata",meta);
        meta.put("metadataCompleteness",detail?"DETAIL":"SUMMARY");
        meta.put("tagsAvailability",known?"KNOWN":"PENDING");meta.put("rawTags",Arrays.asList(labels));
        return row;
    }
    @Test public void jmTagPreviewAndProviderFilter(){
        UnifiedCatalogStore.Entry item=new UnifiedCatalogStore.Entry("jm:17","book","QA");
        item.tags.addAll(Arrays.asList("眼鏡","glasses","校园","校園","cosplay"));
        assertEquals("眼镜 · 校园 · 角色扮演",TagVocabulary.preview(item.tags,3));
        assertTrue(TagVocabulary.matchesAlias("眼镜","glasses"));
        UnifiedLibraryFilter.Spec spec=new UnifiedLibraryFilter.Spec();
        spec.providers.add(UnifiedLibraryFilter.Provider.JM);
        assertEquals(1,UnifiedLibraryFilter.apply(Collections.singletonList(item),spec).size());
    }
    @Test public void threeSourceAliasSearchAndFiltersAreConsistent(){
        java.util.List<UnifiedCatalogStore.Entry> items=new java.util.ArrayList<>();
        CrossSourceTags index=new CrossSourceTags(null);
        for(String provider:Arrays.asList("pica","eh","jm")){
            UnifiedCatalogStore.Entry item=new UnifiedCatalogStore.Entry(provider+":17","sample","author");
            item.providerId=provider;
            item.tags.add(provider.equals("pica")?"眼鏡":provider.equals("eh")?"female:glasses":"眼镜");
            if(provider.equals("jm"))item.tags.add("GLASSES");
            items.add(item);index.index(item,null,null);
        }
        assertEquals(1,index.groups.size());
        assertEquals(3,index.sorted().get(0).ids.size());
        assertEquals(1,TagVocabulary.labels(items.get(2).tags).size());
        UnifiedLibraryFilter.SearchIndex search=new UnifiedLibraryFilter.SearchIndex(items);
        for(String name:Arrays.asList("眼镜","眼鏡","glasses")){
            assertEquals(3,search.search(items,name).size());
            assertEquals(3,UnifiedLibraryFilter.searchWithin(items,name).size());
            UnifiedLibraryFilter.Spec spec=new UnifiedLibraryFilter.Spec();
            spec.tags.add(name);
            assertEquals(3,UnifiedLibraryFilter.apply(items,spec).size());
        }
        assertEquals("artist:glasses",TagVocabulary.label("artist:glasses"));
        assertEquals("眼鏡",items.get(0).tags.get(0));
    }
    @Test public void threeSourceTopicsShareOnlyVerifiedIdentities()throws Exception{
        CrossSourceTags index=new CrossSourceTags(MobileTagRegistry.load(RuntimeEnvironment.getApplication()));
        index.addTag("a","pica","","角色扮演",null);
        index.addTag("b","eh","other","cosplay","另一种显示");
        index.addTag("jm:17","jm","","ＣＯＳＰＬＡＹ",null);
        index.addTag("jm:17","jm","","角色扮演",null);
        assertEquals(1,index.groups.size());
        assertEquals(3,index.sorted().get(0).ids.size());
        assertEquals("角色扮演",index.sorted().get(0).label);
        index.addTag("creator","eh","artist","cosplay","角色扮演");
        index.addTag("unbound","eh","other","unknown-qa","角色扮演");
        index.addTag("jm:18","jm","","unknown-qa",null);
        assertEquals(4,index.groups.size());
        assertEquals(3,index.sorted().get(0).ids.size());
    }
    @Test public void sharedDictionaryGroupsJmAliasesWithoutChangingSourceFacts()throws Exception{
        JmNative.close();
        try{
            java.lang.reflect.Method retain=JmNative.class.getDeclaredMethod("retain",org.picalibrary.sources.JmSource.class,java.util.Map.class);
            retain.setAccessible(true);
            java.util.Map<String,Object> row=fixture(true,true,"cosplay","角色扮演","Unique-Unknown-QA");
            retain.invoke(null,JmNative.source(),row);
            JmNative.bridgeTags(RuntimeEnvironment.getApplication(),Collections.singletonList("jm:17"));
            assertEquals(Arrays.asList("角色扮演","Unique-Unknown-QA"),JmNative.entry("jm:17").tags);
            assertEquals(Arrays.asList("cosplay","角色扮演","Unique-Unknown-QA"),row.get("tags"));
            assertTrue(JmNative.tagsKnown("jm:17"));
            retain.invoke(null,JmNative.source(),fixture(true,true));
            assertTrue(JmNative.tagsKnown("jm:17"));
            assertTrue(JmNative.entry("jm:17").tags.isEmpty());
        }finally{JmNative.close();}
        assertFalse(JmNative.tagsKnown("jm:17"));
    }
    @Test public void pendingIsNotAnExplicitTagRemoval(){
        java.util.Map<String,Object> prior=fixture(true,true,"校园");
        prior.put("coverUrl","https://"+coverHost()+"/media/albums/17.jpg");
        java.util.Map<String,Object> row=JmNative.merge(prior,fixture(false,false));
        assertEquals("Complete title",row.get("title"));
        row=JmNative.merge(row,fixture(true,false));
        assertEquals(prior.get("coverUrl"),row.get("coverUrl"));
        assertEquals(prior.get("tags"),row.get("tags"));
        assertEquals(Collections.emptyList(),JmNative.merge(row,fixture(true,true)).get("tags"));
    }
    @Test public void detailReturnUpdatesOriginalCardAndSessionExitClearsIt() throws Exception {
        Intent selection=new Intent(RuntimeEnvironment.getApplication(),PicaBrowseActivity.class).putExtra("sourceMode","jm");
        try(ActivityController<PicaBrowseActivity> controller=Robolectric.buildActivity(PicaBrowseActivity.class,selection).setup()){
            PicaBrowseActivity a=controller.get();
            java.lang.reflect.Method retain=JmNative.class.getDeclaredMethod("retain",org.picalibrary.sources.JmSource.class,java.util.Map.class);
            retain.setAccessible(true);retain.invoke(null,JmNative.source(),fixture(false,false));
            java.lang.reflect.Method prepare=PicaBrowseActivity.class.getDeclaredMethod("prepareRenderState",java.util.List.class,String.class,int.class);
            prepare.setAccessible(true);Object state=prepare.invoke(a,Collections.singletonList("jm:17"),"JM",1);
            java.lang.reflect.Method show=PicaBrowseActivity.class.getDeclaredMethod("showIds",state.getClass(),boolean.class);
            show.setAccessible(true);show.invoke(a,state,false);
            java.lang.reflect.Field field=PicaBrowseActivity.class.getDeclaredField("results");
            field.setAccessible(true);ViewGroup results=(ViewGroup)field.get(a);
            View card=results.getChildAt(0);assertTrue(has(card,"标签待补全"));
            assertTrue(card.performClick());controller.pause();
            retain.invoke(null,JmNative.source(),fixture(true,true,"校园"));controller.resume();
            assertSame(card,results.getChildAt(0));assertTrue(has(card,"校园"));
            assertTrue(has(card,"Complete title"));assertTrue(has(card,"Complete author"));
            assertFalse(has(card,"标签待补全"));
            card.performClick();controller.pause();JmNative.close();controller.resume();
            assertNull(card.getParent());
        } finally {JmNative.close();}
    }
    @Test public void jmIsAnIndependentOnlineSourceNotARecommendationSource(){
        assertSame(SourceCapabilities.JM,SourceCapabilities.byId("jm"));
        assertTrue(SourceCapabilities.JM.optionalCapability());
        assertFalse(SourceCapabilities.JM.baseRecommendationSource);
        assertTrue(SourceCapabilities.PICA.baseRecommendationSource);
        assertTrue(SourceCapabilities.EH.baseRecommendationSource);
        assertTrue(SourceCapabilities.JM.supportsBrowse);
        assertTrue(JmNative.isComic("jm:17"));
        assertFalse(JmNative.isComic("eh:17:1234567890"));
    }
    @Test public void noJmReaderEventEntersLocalOrImportedEvidence() throws Exception {
        Context context=RuntimeEnvironment.getApplication();
        String prefs="recommendation-evidence-v1";
        context.getSharedPreferences(prefs,Context.MODE_PRIVATE).edit().clear().commit();
        RecommendationEvidenceStore.recordReaderComplete(context,"jm:17","Fixture",Arrays.asList("校园"),Collections.emptyList());
        RecommendationEvidenceStore.recordDetailOpen(context,"jm:17","Fixture",Arrays.asList("校园"),Collections.emptyList());
        RecommendationEvidenceStore.importSynced(context,new JSONArray().put(new JSONObject()
            .put("eventId","fixture-jm").put("eventType","reader_complete").put("comicId","jm:17")));
        assertEquals("[]",context.getSharedPreferences(prefs,Context.MODE_PRIVATE).getString("events","[]"));
        RecommendationEvidenceStore.recordReaderComplete(context,"pica-fixture","Fixture",Arrays.asList("校园"),Collections.emptyList());
        assertTrue(context.getSharedPreferences(prefs,Context.MODE_PRIVATE).getString("events","[]").contains("pica-fixture"));
    }
    private JSONObject evidence(String id,String provider) throws Exception {
        return new JSONObject().put("eventId","evt-"+id).put("eventType","reader_complete")
            .put("comicId",id).put("providerId",provider).put("sentiment","like")
            .put("author","fixture-"+id).put("dirty",true).put("occurredAt",java.time.Instant.now().toString());
    }
    @Test public void providerOnlyJmIsNotImportedAsEvidence() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        JSONArray payload=new JSONArray().put(evidence("opaque"," JmComic ")).put(evidence("keep","pica"));
        RecommendationEvidenceStore.importSynced(c,payload);
        assertEquals(1,RecommendationEvidenceStore.recentCount(c));
        assertTrue(c.getSharedPreferences("recommendation-evidence-v1",0).getString("events","").contains("evt-keep"));
    }
    @Test public void providerOnlyJmIsNotImportedAsFeedback() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        RecommendationFeedbackStore.importSynced(c,new JSONArray().put(evidence("opaque","JM"))
            .put(evidence("jm:17","")).put(evidence("keep","eh")));
        assertFalse(RecommendationFeedbackStore.isLiked(c,"opaque"));
        assertFalse(RecommendationFeedbackStore.isLiked(c,"jm:17"));
        assertTrue(RecommendationFeedbackStore.isLiked(c,"keep"));
    }
    @Test public void oldJmRowsRemainStoredButNeverRankOrUpload() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        String raw=new JSONArray().put(evidence("opaque","jm")).put(evidence("JM:17","")).put(evidence("keep","pica")).toString();
        c.getSharedPreferences("recommendation-evidence-v1",0).edit().putString("events",raw).commit();
        c.getSharedPreferences("recommendation-feedback-v1",0).edit()
            .putString("sentiment:jm:17","like").putBoolean("dirty:jm:17",true)
            .putString("sentiment:keep","like").putBoolean("dirty:keep",true).commit();
        JSONArray events=RecommendationEvidenceStore.dirtyPayload(c),feedback=RecommendationFeedbackStore.dirtyPayload(c);
        assertEquals(1,events.length());
        assertEquals("keep",events.getJSONObject(0).getString("comicId"));
        assertEquals(1,feedback.length());
        assertEquals("keep",feedback.getJSONObject(0).getString("comicId"));
        assertEquals(1,RecommendationEvidenceStore.recentCount(c));
        assertEquals(raw,c.getSharedPreferences("recommendation-evidence-v1",0).getString("events",""));
        assertTrue(c.getSharedPreferences("recommendation-feedback-v1",0).getBoolean("dirty:jm:17",false));
    }
    @Test public void acknowledgeLeavesUnsentAndLateEvidencePending() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        android.content.SharedPreferences prefs=c.getSharedPreferences("recommendation-evidence-v1",0);
        prefs.edit().putString("events",new JSONArray().put(evidence("legacy","jm")).put(evidence("keep","eh")).toString()).commit();
        JSONArray sent=RecommendationEvidenceStore.dirtyPayload(c);
        assertEquals(1,sent.length());
        RecommendationEvidenceStore.recordReaderComplete(c,"late","Other",Collections.emptyList(),Collections.emptyList());
        JSONObject response=new JSONObject().put("acknowledgedMutationId","batch1");
        RecommendationPolicyStore.acknowledge(c,response,"batch1",new JSONArray(),sent);
        JSONArray pending=RecommendationEvidenceStore.dirtyPayload(c);
        assertEquals(1,pending.length());
        assertEquals("late",pending.getJSONObject(0).getString("comicId"));
        JSONArray stored=new JSONArray(prefs.getString("events",""));
        assertTrue(stored.getJSONObject(0).getBoolean("dirty"));
        assertFalse(stored.getJSONObject(1).getBoolean("dirty"));
        assertTrue(stored.getJSONObject(2).getBoolean("dirty"));
        assertEquals(2,RecommendationEvidenceStore.recentCount(c));
    }
    @Test public void compiledPhoneUsesSharedJmNormalization(){
        JmTags tags=JmTags.from(Arrays.asList("　校園 ","校园","ＳＦ","sf"),true);
        assertEquals(Arrays.asList("校园","SF"),tags.display);
        assertEquals("　校園 ",tags.raw.get(0));
        assertFalse(JmTags.from(Collections.emptyList(),false).known);
    }
    @Test public void nativeOnlineScreenRendersJmAsPassiveBeforeSearch(){
        Intent selection=new Intent(RuntimeEnvironment.getApplication(),PicaBrowseActivity.class)
                .putExtra("sourceMode","jm");
        try(ActivityController<PicaBrowseActivity> activity=Robolectric.buildActivity(PicaBrowseActivity.class,selection).setup()){
            View root=activity.get().getWindow().getDecorView();
            assertTrue(has(root,"JM（测试）"));
            assertTrue(has(root,"不参与推荐"));
        }
    }
    @Test public void downloadSearchMatchesTitleOrAuthorNotInternalId(){
        PhoneDownloadStore.Comic book=new PhoneDownloadStore.Comic("hidden-901","Rain 雨夜","Sky Studio",Collections.emptyList());
        assertTrue(DownloadsActivity.matches(book,"  RAIN "));
        assertTrue(DownloadsActivity.matches(book,"雨夜"));
        assertTrue(DownloadsActivity.matches(book,"sky"));
        assertTrue(DownloadsActivity.matches(book," "));
        assertFalse(DownloadsActivity.matches(book,"hidden-901"));
    }
    @Test public void storageSeparatesTasksAndOfflineLibrary(){
        try(ActivityController<StorageHubActivity> activity=Robolectric.buildActivity(StorageHubActivity.class).setup()){
            View root=activity.get().getWindow().getDecorView();
            assertTrue(has(root,"手机下载"));
            assertTrue(has(root,"后台任务"));
            assertTrue(has(root,"存储设置"));
        }
    }
    private static boolean has(View root,String text){
        if(root instanceof TextView&&String.valueOf(((TextView)root).getText()).contains(text))return true;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++)if(has(group.getChildAt(i),text))return true;
        }
        return false;
    }
}
