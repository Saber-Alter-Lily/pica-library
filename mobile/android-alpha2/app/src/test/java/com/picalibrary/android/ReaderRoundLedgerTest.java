package com.picalibrary.android;

import android.content.Context;
import android.app.Activity;
import android.widget.FrameLayout;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** App-private SQLite and atomic snapshot integration. All titles/IDs are synthetic. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=32,shadows=Api32WindowAudio.class)
public class ReaderRoundLedgerTest {
    @Test public void explicitCacheOnlyDoesNotRequireOrSelectNetwork(){
        androidx.work.OneTimeWorkRequest task=NativeRecommendationJobs.cachedRequest();
        assertTrue(task.getWorkSpec().input.getBoolean(NativeRecommendationJobs.LOCAL_ONLY,false));
        assertEquals(androidx.work.NetworkType.NOT_REQUIRED,task.getWorkSpec().constraints.getRequiredNetworkType());
        assertFalse(task.getTags().contains(AndroidTaskResources.PROVIDER_NETWORK));
        assertFalse(NativeRecommendationJobs.request(false).getWorkSpec().input.getBoolean(NativeRecommendationJobs.LOCAL_ONLY,true));
    }
    @Test public void legacyLikesRecoverOnlyDisplayedUnambiguousItemsWithoutChangingSync() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        NativeRecommendationStore.Snapshot round=new NativeRecommendationStore.Snapshot();
        round.cycleId="old-round";
        List<NativeRecommendationStore.Item> page=new ArrayList<>();
        for(String id:Arrays.asList("left","right","duplicate","pending","down","jm:5","foreign","untouched","new")){
            if(!id.equals("pending"))round.displayedIds.add(id);
            if(!id.equals("untouched"))RecommendationFeedbackStore.setSentiment(c,id,id.equals("down")?"dislike":"like");
            page.add(memoryItem(id,"same"));
        }
        page.add(new NativeRecommendationStore.Item("duplicate","Title","Other","","","",0));
        round.batches.add(page);
        UnifiedCatalogStore.Snapshot catalog=new UnifiedCatalogStore.Snapshot();
        UnifiedCatalogStore.Entry foreign=new UnifiedCatalogStore.Entry("foreign","Book","Name");
        foreign.providerId="JMComic";catalog.byId.put(foreign.id,foreign);
        PortableRecommendationPackageStore.Snapshot portable=new PortableRecommendationPackageStore.Snapshot();
        seedSyncedLike(portable,"new","pica","newer");
        Set<String> before=new HashSet<>(),after=new HashSet<>();
        org.json.JSONArray payload=RecommendationFeedbackStore.dirtyPayload(c);
        for(int i=0;i<payload.length();i++)before.add(payload.getJSONObject(i).toString());
        assertEquals(3,RecommendationFeedbackStore.rememberLegacyLikes(c,round,catalog,portable));
        assertEquals(0,RecommendationFeedbackStore.rememberLegacyLikes(c,round,catalog,portable));
        payload=RecommendationFeedbackStore.dirtyPayload(c);
        for(int i=0;i<payload.length();i++)after.add(payload.getJSONObject(i).toString());
        assertEquals(before,after);
        for(String id:Arrays.asList("duplicate","pending","down","jm:5","foreign","untouched"))
            assertNull(id,RecommendationFeedbackStore.likedIdentity(c,id));
        assertEquals("newer",RecommendationFeedbackStore.likedIdentity(c,"new").work);
        assertEquals("artist",RecommendationFeedbackStore.likedIdentity(c,"new").author);
        ReaderRoundPlanner.Profile profile=NativeRecommendationEngine.readerProfile(c,catalog,
                new PortableRecommendationPackageStore.Snapshot(),new org.json.JSONObject());
        assertTrue(profile.familiar.isEmpty());
        assertEquals(Collections.singleton("work:same"),profile.likedWorks.get("saved artist"));
        assertTrue(RecommendationFeedbackStore.undo(c,"left","like"));
        assertNull(RecommendationFeedbackStore.likedIdentity(c,"left"));
        assertEquals(0,RecommendationFeedbackStore.rememberLegacyLikes(c,round,catalog,portable));
    }
    private static NativeRecommendationStore.Item memoryItem(String id,String work){
        return NativeRecommendationStore.withWork(work,new NativeRecommendationStore.Item(
                id,"Private title","Saved Artist","","","",1));
    }
    @Test public void likesSurviveMissingReservoirWithoutReplayingPrivateMetadata() throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        PortableRecommendationPackageStore.Snapshot empty=new PortableRecommendationPackageStore.Snapshot();
        UnifiedCatalogStore.Snapshot local=new UnifiedCatalogStore.Snapshot();
        org.json.JSONObject policy=new org.json.JSONObject();
        for(String id:Arrays.asList("qa-left","eh:qa-right","jm:qa-excluded"))
            RecommendationFeedbackStore.setItemSentiment(c,memoryItem(id,id.startsWith("jm:")?"other":"same"),"like");
        assertNull(RecommendationFeedbackStore.likedIdentity(c,"jm:qa-excluded"));
        ReaderRoundPlanner.Profile p=NativeRecommendationEngine.readerProfile(c,local,empty,policy);
        assertTrue(p.familiar.isEmpty());
        assertEquals(Collections.singleton("work:same"),p.likedWorks.get("saved artist"));
        RecommendationFeedbackStore.setItemSentiment(c,memoryItem("qa-two","next"),"like");
        p=NativeRecommendationEngine.readerProfile(c,local,empty,policy);
        assertEquals(Collections.singleton("saved artist"),p.familiar);
        assertTrue(p.support.isEmpty());
        String payload=RecommendationFeedbackStore.dirtyPayload(c).toString();
        assertFalse(payload.contains("saved artist"));assertFalse(payload.contains("Private title"));assertFalse(payload.contains("same"));
        assertTrue(RecommendationFeedbackStore.undo(c,"qa-two","like"));
        assertNull(RecommendationFeedbackStore.likedIdentity(c,"qa-two"));
        assertTrue(NativeRecommendationEngine.readerProfile(c,local,empty,policy).familiar.isEmpty());
    }
    @Test public void newerBindingAndCatalogWinOverRememberedLikeAndUndoRestoresIt() throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        NativeRecommendationStore.Item item=memoryItem("qa-prior","old-id");
        RecommendationFeedbackStore.setItemSentiment(c,item,"like");
        RecommendationFeedbackStore.forUpload(c);
        RecommendationFeedbackStore.setItemSentiment(c,item,"dislike");
        assertNull(RecommendationFeedbackStore.likedIdentity(c,item.comicId));
        assertTrue(RecommendationFeedbackStore.undo(c,item.comicId,"dislike"));
        assertEquals("old-id",RecommendationFeedbackStore.likedIdentity(c,item.comicId).work);
        PortableRecommendationPackageStore.Snapshot portable=new PortableRecommendationPackageStore.Snapshot();
        seedSyncedLike(portable,item.comicId,"pica","corrected");
        UnifiedCatalogStore.Snapshot catalog=new UnifiedCatalogStore.Snapshot();
        catalog.byId.put(item.comicId,new UnifiedCatalogStore.Entry(item.comicId,"Title","Correct Artist"));
        ReaderRoundPlanner.Profile result=NativeRecommendationEngine.readerProfile(c,catalog,portable,new org.json.JSONObject());
        assertEquals(Collections.singleton("correct artist"),result.likedWorks.keySet());
        assertEquals(Collections.singleton("work:corrected"),result.likedWorks.get("correct artist"));
    }
    private static void seedSyncedLike(PortableRecommendationPackageStore.Snapshot p,String id,String provider,String work){
        PortableRecommendationPackageStore.Candidate row=new PortableRecommendationPackageStore.Candidate(
            id,provider,id,"Alias","Ａrtist","",Collections.singletonList("topic-"+id),
            Collections.emptyList(),1,0,0,1,false,0,0,"");
        p.candidates.add(row);p.candidateById.put(id,row);
        p.identityByComic.put(id,new PortableRecommendationPackageStore.Identity(id,work,"","","","MANUAL_CONFIRMED",1,"v1"));
    }
    @Test public void syncedLikesCountDifferentWorksNotEditionsAndRespectUndo() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        UnifiedCatalogStore.Snapshot local=new UnifiedCatalogStore.Snapshot();
        PortableRecommendationPackageStore.Snapshot p=new PortableRecommendationPackageStore.Snapshot();
        org.json.JSONObject policy=new org.json.JSONObject();
        String a="eh:qaA",b="eh:qaB",edition="qaEdition",jm="qaIsolated";
        seedSyncedLike(p,a,"eh","book1");seedSyncedLike(p,edition,"pica","book1");
        seedSyncedLike(p,b,"eh","book2");seedSyncedLike(p,jm,"JMComic","book3");
        assertTrue(NativeRecommendationEngine.readerProfile(c,local,p,policy).support.isEmpty());
        RecommendationFeedbackStore.setSentiment(c,a,"like");
        RecommendationFeedbackStore.setSentiment(c,edition,"like");
        RecommendationFeedbackStore.setSentiment(c,jm,"like");
        ReaderRoundPlanner.Profile first=NativeRecommendationEngine.readerProfile(c,local,p,policy);
        assertTrue(first.familiar.isEmpty());assertEquals(1,first.likedWorks.get("artist").size());
        assertEquals(2,first.support.size());
        local.byId.put(edition,new UnifiedCatalogStore.Entry(edition,"Same","unknown"));
        RecommendationFeedbackStore.setSentiment(c,b,"like");
        policy.put("tasteExcludedComicIds",new org.json.JSONArray().put(b));
        ReaderRoundPlanner.Profile next=NativeRecommendationEngine.readerProfile(c,local,p,policy);
        assertEquals(Collections.singleton("artist"),next.familiar);
        assertEquals(2,next.likedWorks.get("artist").size());assertEquals(1,next.support.size());
        assertTrue(RecommendationFeedbackStore.undo(c,b,"like"));
        assertTrue(NativeRecommendationEngine.readerProfile(c,local,p,policy).familiar.isEmpty());
        assertEquals(1,local.byId.size());
    }
    @Test public void oneLikedSyncedAuthorRestsTwoFullRoundsNotTwoPages(){
        Context c=RuntimeEnvironment.getApplication();
        PortableRecommendationPackageStore.Snapshot p=new PortableRecommendationPackageStore.Snapshot();
        seedSyncedLike(p,"eh:oneLike","eh","first");
        RecommendationFeedbackStore.setSentiment(c,"eh:oneLike","like");
        ReaderRoundPlanner.Profile profile=NativeRecommendationEngine.readerProfile(c,new UnifiedCatalogStore.Snapshot(),p,new org.json.JSONObject());
        assertTrue(profile.familiar.isEmpty());
        ReaderRoundPlanner.Pick candidate=new ReaderRoundPlanner.Pick("next","work:second","Artist","eh",false,false,1,false,50,1,null);
        for(int round=2;round<=4;round++){
            List<List<ReaderRoundPlanner.Pick>> pages=ReaderRoundPlanner.plan(Collections.singletonList(candidate),
                profile.familiar,Collections.emptySet(),Collections.emptySet(),Collections.singletonMap("artist",1),round);
            assertEquals(round==4?1:0,pages.size());
        }
    }
    @Test public void hiddenAuthorMatchesOnlySuggestRevealWhenVisibleHitsAreEmpty(){
        AuthorWorksActivity.TitleIndex index=new AuthorWorksActivity.TitleIndex();
        List<UnifiedCatalogStore.Entry> known=Arrays.asList(
            new UnifiedCatalogStore.Entry("a","海风 ＡＢＣ","X"),
            new UnifiedCatalogStore.Entry("b","海风 abc 特辑","X"),
            new UnifiedCatalogStore.Entry("c","海风","X"));
        String[] terms={"海风","abc"};
        assertEquals(2,index.hiddenMatches(Collections.emptyList(),known,terms));
        assertEquals(0,index.hiddenMatches(known,known,terms));
        assertEquals(0,index.hiddenMatches(Collections.emptyList(),known,new String[]{"无匹配"}));
        assertEquals(0,index.hiddenMatches(Collections.emptyList(),Collections.emptyList(),terms));
        assertEquals(0,index.hiddenMatches(Collections.emptyList(),known,new String[0]));
    }
    @Test public void statusOnlyChangesReuseAuthorListUntilScopeOrCatalogChanges(){
        AuthorWorksActivity.WorkRevision r=new AuthorWorksActivity.WorkRevision();
        assertTrue(r.changed(1,0,"all",false,false));
        for(int i=0;i<20;i++)assertFalse(r.changed(1,0,"all",false,false));
        assertTrue(r.changed(1,0,"pica",false,false));
        assertTrue(r.changed(1,0,"pica",true,false));
        assertTrue(r.changed(1,0,"pica",true,true));
        assertTrue(r.changed(2,0,"pica",true,true));
        assertFalse(r.changed(2,0,"pica",true,true));
    }
    @Test public void manualAndRecommendationSeenChangesInvalidateAuthorList(){
        Context c=RuntimeEnvironment.getApplication();
        String id="qa-author-"+UUID.randomUUID();
        AuthorWorksActivity.WorkRevision r=new AuthorWorksActivity.WorkRevision();
        assertTrue(r.changed(1,PersonalReadingMarks.seenRevision(),"all",false,false));
        PersonalReadingMarks.setSeen(c,id,true);
        assertTrue(r.changed(1,PersonalReadingMarks.seenRevision(),"all",false,false));
        PersonalReadingMarks.mirrorRecommendation(c,id,false);
        assertFalse(r.changed(1,PersonalReadingMarks.seenRevision(),"all",false,false));
        PersonalReadingMarks.setSeen(c,id,false);
        assertTrue(r.changed(1,PersonalReadingMarks.seenRevision(),"all",false,false));
        PersonalReadingMarks.mirrorRecommendation(c,id,true);
        assertTrue(r.changed(1,PersonalReadingMarks.seenRevision(),"all",false,false));
        PersonalReadingMarks.mirrorRecommendation(c,id,false);
        assertTrue(r.changed(1,PersonalReadingMarks.seenRevision(),"all",false,false));
    }
    @Test public void authorSearchReturnsToBookAfterInsertsAndSeenChanges(){
        List<UnifiedCatalogStore.Entry> books=new ArrayList<>();
        for(String id:Arrays.asList("a","b","c","d","e"))books.add(new UnifiedCatalogStore.Entry(id,"Same","X"));
        Set<String> none=Collections.emptySet();
        android.os.Bundle anchor=AuthorWorksActivity.anchor(1,-37,books,none);
        books.add(0,new UnifiedCatalogStore.Entry("new","Same","X"));
        assertEquals(2,AuthorWorksActivity.locate(anchor,books,none));
        books.add(books.remove(2));
        assertEquals(2,AuthorWorksActivity.locate(anchor,books,Collections.singleton("b")));
        books.remove(2);
        assertEquals("d",books.get(AuthorWorksActivity.locate(anchor,books,Collections.singleton("b"))).id);
        assertEquals(-37,anchor.getInt("offset"));
        assertEquals(-1,AuthorWorksActivity.locate(anchor,Collections.emptyList(),none));
    }
    @Test public void authorTopShowsNewArrivalsUnlessPartlyScrolled(){
        List<UnifiedCatalogStore.Entry> books=new ArrayList<>();
        books.add(new UnifiedCatalogStore.Entry("a","A","X"));
        Set<String> none=Collections.emptySet();
        android.os.Bundle top=AuthorWorksActivity.anchor(0,0,books,none);
        android.os.Bundle partial=AuthorWorksActivity.anchor(0,-78,books,none);
        books.add(0,new UnifiedCatalogStore.Entry("new","B","X"));
        assertEquals(0,AuthorWorksActivity.locate(top,books,none));
        assertEquals(1,AuthorWorksActivity.locate(partial,books,none));
    }
    @Test public void prefetchTransfersToVisibleReadersWithoutDuplicateOrEarlyCancel() throws Exception {
        java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch allow=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger shown=new java.util.concurrent.atomic.AtomicInteger();
        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
        android.graphics.Bitmap.createBitmap(12,18,android.graphics.Bitmap.Config.ARGB_8888)
                .compress(android.graphics.Bitmap.CompressFormat.PNG,100,bytes);
        ReaderSource fake=(ReaderSource)java.lang.reflect.Proxy.newProxyInstance(
            ReaderSource.class.getClassLoader(),new Class<?>[]{ReaderSource.class},(proxy,method,args)->{
                if(method.getName().equals("scope"))return "mock-handoff";
                if(!method.getName().equals("image"))throw new AssertionError(method.getName());
                calls.incrementAndGet();
                return new java.net.HttpURLConnection(new java.net.URL("https://example.invalid/")){
                    volatile boolean stopped;
                    public void connect(){}
                    public boolean usingProxy(){return false;}
                    public void disconnect(){stopped=true;}
                    public int getResponseCode(){
                        entered.countDown();
                        try{allow.await(10,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException e){return 503;}
                        return stopped?503:200;
                    }
                    public java.io.InputStream getInputStream(){return new java.io.ByteArrayInputStream(bytes.toByteArray());}
                };
            });
        ReaderImages.Callback cb=new ReaderImages.Callback(){
            public void complete(android.graphics.Bitmap b){shown.incrementAndGet();b.recycle();}
            public void failed(){fail("lost shared page");}
        };
        try(ReaderImages images=new ReaderImages(RuntimeEnvironment.getApplication(),fake)){
            String page="sample-"+UUID.randomUUID();
            images.prefetch(Collections.singletonList(page));
            assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));
            ReaderImages.Request one=images.load(page,100,cb),two=images.load(page,160,cb);
            images.prefetch(Collections.emptyList());
            one.cancel();allow.countDown();
            two.future.get(8,java.util.concurrent.TimeUnit.SECONDS);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(1,calls.get());assertEquals(1,shown.get());
        }finally{allow.countDown();}
    }
    @Test public void slidingPrefetchKeepsOverlapAndCancelsOldDownloads() throws Exception {
        java.util.concurrent.CountDownLatch started=new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.CountDownLatch third=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch stopped=new java.util.concurrent.CountDownLatch(3);
        List<String> calls=Collections.synchronizedList(new ArrayList<>());
        ReaderSource fake=(ReaderSource)java.lang.reflect.Proxy.newProxyInstance(
            ReaderSource.class.getClassLoader(),new Class<?>[]{ReaderSource.class},(proxy,method,args)->{
                if(method.getName().equals("scope"))return "mock-prefetch";
                if(!method.getName().equals("image"))throw new AssertionError(method.getName());
                String path=(String)args[0];calls.add(path);
                return new java.net.HttpURLConnection(new java.net.URL("https://example.invalid/")){
                    final java.util.concurrent.CountDownLatch stop=new java.util.concurrent.CountDownLatch(1);
                    public void connect(){}
                    public boolean usingProxy(){return false;}
                    public synchronized void disconnect(){if(stop.getCount()>0){stop.countDown();stopped.countDown();}}
                    public int getResponseCode(){
                        if(path.equals("third"))third.countDown();else started.countDown();
                        try{stop.await(15,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException ignored){}
                        return 503;
                    }
                };
            });
        try(ReaderImages images=new ReaderImages(RuntimeEnvironment.getApplication(),fake)){
            images.prefetch(Arrays.asList("first","second","second","file:///local.png"));
            assertTrue(started.await(5,java.util.concurrent.TimeUnit.SECONDS));
            images.prefetch(Arrays.asList("second","third"));
            assertTrue(third.await(5,java.util.concurrent.TimeUnit.SECONDS));
            images.prefetch(Collections.emptyList());
            assertTrue(stopped.await(5,java.util.concurrent.TimeUnit.SECONDS));
            Collections.sort(calls);
            assertEquals(Arrays.asList("first","second","third"),calls);
        }
    }
    @Test public void pendingReturnSurvivesRecreationAndFailedRetry(){
        ReaderJumpTrail trail=new ReaderJumpTrail();
        trail.remember(new PersonalReadingMarks.Bookmark("","phone","87","",87,2,""));
        trail.remember(new PersonalReadingMarks.Bookmark("","phone","120","",120,2,""));
        trail.beginReturn(trail.previous("phone","1",0));
        for(int i=0;i<2;i++){
            android.os.Bundle state=new android.os.Bundle();trail.save(state);
            trail=new ReaderJumpTrail();trail.restore(state,"phone");
            assertEquals("120",trail.previous("phone","1",0).chapter);
        }
        trail.loaded("phone","120",2);
        assertEquals("87",trail.previous("phone","120",1).chapter);
    }
    @Test public void wrongPageOrSupersededReturnDoesNotConsumeTrail(){
        ReaderJumpTrail trail=new ReaderJumpTrail();
        PersonalReadingMarks.Bookmark mark=new PersonalReadingMarks.Bookmark("","phone","87","",87,2,"");
        trail.remember(mark);trail.beginReturn(mark);trail.loaded("phone","87",1);
        assertSame(mark,trail.previous("phone","87",1));
        trail.beginReturn(mark);trail.beginReturn(null);trail.loaded("phone","87",2);
        assertSame(mark,trail.previous("phone","87",1));
    }
    @Test public void quickReturnChecksAvailableChapterNotDestinationPageCount(){
        PersonalReadingMarks.Bookmark p=new PersonalReadingMarks.Bookmark("","phone","87","",87,2,"");
        assertSame(p,ReaderActivity.quickTarget(p,"120",0,1,id->id.equals("87")));
        assertNull(ReaderActivity.quickTarget(p,"120",0,1,id->false));
        assertNull(ReaderActivity.quickTarget(p,"120",0,0,id->true));
        assertNull(ReaderActivity.quickTarget(p,"87",2,3,id->true));
        assertNull(ReaderActivity.quickTarget(p,"87",0,2,id->true));
        assertSame(p,ReaderActivity.quickTarget(p,"87",0,3,id->false));
    }
    @Test public void authorIndexKeepsCurrentOrderScopeAndReplacedMetadata(){
        List<UnifiedCatalogStore.Entry> books=new ArrayList<>();
        AuthorWorksActivity.TitleIndex idx=new AuthorWorksActivity.TitleIndex();
        for(int i=0;i<1945;i++){
            UnifiedCatalogStore.Entry e=new UnifiedCatalogStore.Entry("b"+i,"海风 "+i,"作者");
            e.alternateTitles.add("ＴＲＡＩＮ");
            if(i%5==0)e.tags.add("旅行");
            books.add(e);
            assertSame(idx.fields(e),idx.fields(e));
        }
        Collections.reverse(books);
        for(String key:new String[]{"train 旅行","海风 67","作者","旅行 00","missing"}){
            String[] parts=key.split(" ");
            List<UnifiedCatalogStore.Entry> expected=new ArrayList<>();
            for(UnifiedCatalogStore.Entry e:books)if(AuthorWorksActivity.matches(e,parts))expected.add(e);
            assertEquals(expected,idx.search(books,parts));
        }
        assertEquals(2,idx.search(books.subList(0,10),new String[]{"旅行"}).size());
        UnifiedCatalogStore.Entry replacement=new UnifiedCatalogStore.Entry("b0","新题目","作者");
        assertTrue(idx.search(Collections.singletonList(replacement),new String[]{"train"}).isEmpty());
        assertEquals(1,idx.search(Collections.singletonList(replacement),new String[]{"新题目"}).size());
    }
    @Test public void libraryCurvesFollowAppliedThemeAndClassicPreviewMatchesUi(){
        Context c=RuntimeEnvironment.getApplication();
        android.content.SharedPreferences pref=c.getSharedPreferences("qa-tide-v1",0);
        for(int r:new int[]{8,16,24}){
            pref.edit().putInt("ink",1).putInt("curve",r).apply();
            assertEquals(r,TideTheme.collectionRadius(c));
        }
        pref.edit().clear().apply();
        assertEquals(14,TideTheme.collectionRadius(c));
        Ui.applyTheme(c);
        TideTheme.Base p=TideTheme.previewColors(0,2,ThemeStore.isDark(c));
        assertEquals(Ui.BG,p.bg);assertEquals(Ui.SURFACE,p.surface);
        assertEquals(Ui.TEXT,p.text);assertEquals(Ui.MUTED,p.muted);
    }
    @Test public void mixedCatalogDoesNotTeachUnverifiedSourceAuthorsOrTopics() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        UnifiedCatalogStore.Snapshot catalog=new UnifiedCatalogStore.Snapshot();
        for(String id:new String[]{"pica-book","eh:book"," JM:42 ","imported"}){
            UnifiedCatalogStore.Entry e=new UnifiedCatalogStore.Entry(id,"Title","artist-"+id.trim());
            e.favorite=true;e.tags.add("topic-"+id.trim());
            if(id.equals("imported"))e.providerId=" JMComic ";
            catalog.byId.put(id,e);
        }
        org.json.JSONObject policy=new org.json.JSONObject();
        ReaderRoundPlanner.Profile profile=NativeRecommendationEngine.readerProfile(c,catalog,
            new PortableRecommendationPackageStore.Snapshot(),policy);
        assertEquals(new HashSet<>(Arrays.asList("artist-pica-book","artist-eh:book")),profile.familiar);
        assertEquals(2,profile.support.size());
        assertEquals(2,NextRoundChoice.tags(catalog.entries(),Collections.emptySet()).size());
        String inferred=RecommendationLocalProfile.inferred(c,catalog,policy).toString();
        assertTrue(inferred.contains("artist-pica-book"));assertTrue(inferred.contains("artist-eh:book"));
        assertFalse(inferred.contains("imported"));assertFalse(inferred.toLowerCase(Locale.ROOT).contains("jm:42"));
        assertEquals(4,catalog.entries().size());
    }
    @Test public void manualReadInDetailAppliesToCachedRoundsNotPageReceipts(){
        Context c=RuntimeEnvironment.getApplication();
        NativeRecommendationStore.Snapshot s=new NativeRecommendationStore.Snapshot();
        s.cycleId="cache157";s.readerOrdinal=2;
        for(String id:new String[]{"origin","eh:translation","keep","JM:3","ordinary","last"})
            s.batches.add(Collections.singletonList(NativeRecommendationStore.withWork(
                id.equals("origin")||id.equals("eh:translation")?"verified":"",
                new NativeRecommendationStore.Item(id,"Book","artist","","","",1))));
        s.displayedIds.add("keep");
        PersonalReadingMarks.setSeen(c,"origin",true);
        NativeRecommendationStore.save(c,s);
        NativeRecommendationStore.Snapshot v=RecommendationPolicyStore.applyLocalPolicy(c,NativeRecommendationStore.load(c));
        assertEquals(6,v.batches.size());assertEquals(3,v.candidateCount);
        assertTrue(v.current().isEmpty());assertEquals(2,RecommendationPolicyStore.adjacent(v,1));
        assertEquals("keep",v.batches.get(2).get(0).comicId);
        assertEquals(1,NativeRecommendationStore.load(c).current().size());
        s.readerOrdinal=0;
        assertEquals(3,RecommendationPolicyStore.applyLocalPolicy(c,s).candidateCount);
        PersonalReadingMarks.setSeen(c,"origin",false);
        assertEquals(5,RecommendationPolicyStore.applyLocalPolicy(c,s).candidateCount);
    }

    @Test public void cacheUsesVerifiedEditionsAndRespectsRevokedLinks(){
        PortableRecommendationPackageStore.Snapshot catalog=new PortableRecommendationPackageStore.Snapshot();
        for(String id:new String[]{"outside","confirmed","suggested"})
            catalog.identityByComic.put(id,new PortableRecommendationPackageStore.Identity(
                    id,"w","title",id,"",id.equals("suggested")?"SUGGESTED":"MANUAL_CONFIRMED",1,"fixture"));
        RecommendationPolicyStore.CachedExclusions hidden=new RecommendationPolicyStore.CachedExclusions(
            Collections.singleton("outside"),catalog,new NativeRecommendationStore.Snapshot());
        assertTrue(hidden.excludes(new NativeRecommendationStore.Item("confirmed","title","a","","","",1)));
        assertFalse(hidden.excludes(NativeRecommendationStore.withWork("w",
            new NativeRecommendationStore.Item("suggested","title","a","","","",1))));
    }
    @Test public void cardFieldsArePerLayoutAndCompactNeverShowsLongMetadata(){
        android.content.SharedPreferences p=RuntimeEnvironment.getApplication().getSharedPreferences("card-test",0);
        for(int mode:new int[]{0,2,3})assertEquals(7,CardFields.read(p,mode));
        assertEquals(1,CardFields.read(p,5));
        CardFields.save(p,3,CardFields.TAGS);
        CardFields.save(p,5,CardFields.SOURCE|CardFields.TAGS);
        assertEquals(0,CardFields.read(p,5));assertEquals(2,CardFields.read(p,3));
        assertEquals(7,CardFields.read(p,2));assertEquals(7,CardFields.read(p,0));
        CardFields.save(p,3,CardFields.supported(3));
        assertEquals(7,CardFields.read(p,3));
    }
    @Test public void oldFavoritesPagesDoNotSkipPartialOrWrap(){
        for(int size:new int[]{0,1,5,6,7,12,13,360,1945}){
            OldFavorites.Pages pages=new OldFavorites.Pages(size);
            assertFalse(pages.previous());
            int covered=0;
            do{
                assertEquals(covered,pages.start);
                assertTrue(pages.end()-pages.start<=6);
                covered=pages.end();
            }while(pages.next());
            assertEquals(size,covered);assertFalse(pages.next());
            while(pages.previous())assertEquals(6,pages.end()-pages.start);
            assertEquals(0,pages.start);
        }
    }
    @Test public void oldFavoritesUseCurrentScopeWithoutReorderingOrRepeating(){
        List<UnifiedCatalogStore.Entry> books=new ArrayList<>();
        for(int i=-1;i<=65;i++){
            UnifiedCatalogStore.Entry b=new UnifiedCatalogStore.Entry("test"+i);
            b.favoriteRank=i;b.favorite=i!=65;books.add(b);
        }
        books.add(books.get(10));
        List<UnifiedCatalogStore.Entry> deck=OldFavorites.deck(books,Collections.singleton("test64"),new Random(13));
        assertEquals(65,deck.size());assertEquals(-1,books.get(0).favoriteRank);
        assertEquals(-1,deck.get(64).favoriteRank);
        Set<String> ids=new HashSet<>();
        for(int i=0;i<deck.size();i++){
            assertTrue(ids.add(deck.get(i).id));assertTrue(deck.get(i).favoriteRank<64);
            if(i<30)assertTrue(deck.get(i).favoriteRank>=34);
        }
    }
    @Test public void quickTagsCountDistinctFavoritesAndKeepNewerRequests(){
        Context c=RuntimeEnvironment.getApplication();
        UnifiedCatalogStore.Entry one=new UnifiedCatalogStore.Entry("one"),two=new UnifiedCatalogStore.Entry("two"),
            jm=new UnifiedCatalogStore.Entry("jm:3"),other=new UnifiedCatalogStore.Entry("other");
        one.favorite=two.favorite=jm.favorite=true;
        one.tags.addAll(Arrays.asList("Ｓｔａｒ","star","Moon","blocked"));
        two.tags.add("Star");jm.tags.add("Moon");other.tags.add("Moon");
        List<NextRoundChoice.Tag> tags=NextRoundChoice.tags(Arrays.asList(one,two,jm,other),Collections.singleton("blocked"));
        assertEquals(2,tags.size());assertEquals("star",tags.get(0).key);
        assertEquals(2,tags.get(0).count);assertEquals(1,tags.get(1).count);
        RecommendationPolicyStore.setLocalSessionIntent(c,"TAG","rain","Rain");
        String token=RecommendationPolicyStore.targetToken(RecommendationPolicyStore.snapshot(c).optJSONObject("sessionIntent"));
        RecommendationPolicyStore.setLocalSessionIntent(c,"TAG","moon","Moon");
        RecommendationPolicyStore.consumeTarget(c,token);
        assertEquals("moon",RecommendationPolicyStore.snapshot(c).optJSONObject("sessionIntent").optString("key"));
    }
    private static android.app.AlertDialog itemMenu(){
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        return org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    }
    private static void chooseItem(int index){
        android.widget.ListView list=itemMenu().getListView();
        list.performItemClick(null,index,list.getAdapter().getItemId(index));
    }
    @Test public void groupedActionsProtectUnknownAuthorsAndRequireConfirmation(){
        try(ActivityController<Activity> ctl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctl.get();
            UnifiedCatalogStore.Entry unknown=new UnifiedCatalogStore.Entry("unknown-menu","Book","未知作者");
            RecommendationItemControlDialog.show(a,unknown,null);
            assertEquals(2,itemMenu().getListView().getCount());
            itemMenu().dismiss();
            UnifiedCatalogStore.Entry known=new UnifiedCatalogStore.Entry("known-menu","Book","Ｓｔｕｄｉｏ １５１");
            RecommendationItemControlDialog.show(a,known,null);
            assertEquals(4,itemMenu().getListView().getCount());
            chooseItem(2);
            chooseItem(3);
            assertEquals(0,RecommendationPolicyStore.controls(a).length());
            itemMenu().getButton(-2).performClick();
            assertEquals(4,itemMenu().getListView().getCount());
            assertEquals(0,RecommendationPolicyStore.controls(a).length());
            chooseItem(3);
            itemMenu().getButton(-1).performClick();
            itemMenu();
            assertEquals("BLOCK",RecommendationPolicyStore.controls(a).optJSONObject(0).optString("direction"));
            RecommendationItemControlDialog.show(a,known,null);
            assertEquals(3,itemMenu().getListView().getCount());
            chooseItem(1);
            assertEquals(2,itemMenu().getListView().getCount());
            chooseItem(1);
            assertEquals(0,RecommendationPolicyStore.controls(a).length());
        }
    }
    @Test public void seekPreviewNeverFetchesOnMissAndBoundsVeryTallImages()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        PhoneDownloadReaderSource source=new PhoneDownloadReaderSource(c);
        try(ReaderImages pages=new ReaderImages(c,source)){
            assertNull(pages.cachedPreview("https://example.invalid/uncached-image"));
            assertNull(pages.cachedPreview("file:///missing/preview.jpg"));
            assertNull(pages.cachedPreview("content://not-a-local-file/123"));
            assertTrue(32000/ReaderImages.previewSample(400,32000)<=384);
            assertEquals(1,ReaderImages.previewSample(160,240));
        }
    }
    @Test public void previewRejectsOtherSourcesAndBrokenPageSequences(){
        PhoneDownloadStore.Chapter ch=new PhoneDownloadStore.Chapter("ch","",1,Arrays.asList(
            new PhoneDownloadStore.Page(0,"file:///inside.png"),new PhoneDownloadStore.Page(2,"file:///gap.png"),
            new PhoneDownloadStore.Page(2,"https://example.invalid/remote")));
        PhoneDownloadStore.Comic book=new PhoneDownloadStore.Comic("w","","",Collections.singletonList(ch));
        PersonalReadingMarks.Bookmark mark=new PersonalReadingMarks.Bookmark("b","phone","ch","",1,0,"");
        assertEquals("file:///inside.png",BookmarkPreviews.localPage(book,"w",mark));
        assertNull(BookmarkPreviews.localPage(book,"other",mark));
        for(int i:new int[]{1,2,3})assertNull(BookmarkPreviews.localPage(book,"w",
            new PersonalReadingMarks.Bookmark("b","phone","ch","",1,i,"")));
        assertNull(BookmarkPreviews.localPage(book,"w",new PersonalReadingMarks.Bookmark("b","pica","ch","",1,0,"")));
        assertTrue(30000/BookmarkPreviews.sample(1000,30000)<=160);
    }
    @Test public void previewDoesNotSealFeedbackAndUndoLeavesNoSignal()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        RecommendationFeedbackStore.setSentiment(c,"mistake","dislike");
        RecommendationFeedbackStore.setReasons(c,"mistake","dislike",Arrays.asList("author"));
        assertEquals(1,RecommendationPolicyStore.previewPayload(c).getJSONArray("feedback").length());
        assertTrue(RecommendationFeedbackStore.undo(c,"mistake","dislike"));
        assertFalse(RecommendationFeedbackStore.feedbackIds(c).contains("mistake"));
        assertTrue(RecommendationFeedbackStore.reasons(c,"mistake").isEmpty());
        assertEquals(0,RecommendationFeedbackStore.dirtyPayload(c).length());
    }
    @Test public void delayedReceiptCannotEraseNewLocalPolicy()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        RecommendationPolicyStore.suppress(c,"first",true);
        String sent=RecommendationFeedbackStore.forUpload(c).getString("mutationId");
        RecommendationPolicyStore.suppress(c,"first",false);
        RecommendationPolicyStore.setTasteExcluded(c,"second",true);
        RecommendationPolicyStore.setLocalControl(c,"TAG","sky","Sky","MORE","PERSISTENT");
        String current=RecommendationPolicyStore.previewPayload(c).getString("mutationId");
        assertFalse(sent.equals(current));
        org.json.JSONObject old=new org.json.JSONObject().put("acknowledgedMutationId",sent)
            .put("snapshot",new org.json.JSONObject().put("revision",1));
        RecommendationPolicyStore.acknowledge(c,old,sent);
        org.json.JSONObject next=RecommendationFeedbackStore.forUpload(c);
        assertEquals(current,next.getString("mutationId"));
        assertEquals("first",next.getJSONArray("clearSuppressComicIds").getString(0));
        assertEquals("second",next.getJSONArray("tasteExcludedComicIds").getString(0));
        assertEquals(1,next.getJSONArray("controls").length());
        assertEquals(1,RecommendationPolicyStore.controls(c).length());
        RecommendationPolicyStore.acknowledge(c,new org.json.JSONObject().put("acknowledgedMutationId",current)
            .put("snapshot",new org.json.JSONObject().put("revision",2)),current);
        assertFalse(RecommendationPolicyStore.hasPendingPortableChanges(c));
        RecommendationPolicyStore.acknowledge(c,old,sent);
        assertEquals(2,RecommendationPolicyStore.revision(c));
    }
    @Test public void cleanUploadCanAcceptSnapshotButNotAfterNewEdit()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        String key=RecommendationFeedbackStore.forUpload(c).getString("mutationId");
        RecommendationPolicyStore.acknowledge(c,new org.json.JSONObject().put("acknowledgedMutationId",key)
            .put("snapshot",new org.json.JSONObject().put("revision",7)),key);
        assertEquals(7,RecommendationPolicyStore.revision(c));
        key=RecommendationFeedbackStore.forUpload(c).getString("mutationId");
        RecommendationPolicyStore.suppress(c,"local",true);
        RecommendationPolicyStore.acknowledge(c,new org.json.JSONObject().put("acknowledgedMutationId",key)
            .put("snapshot",new org.json.JSONObject().put("revision",8)),key);
        assertEquals("local",RecommendationPolicyStore.snapshot(c).getJSONArray("hardSuppressComicIds").getString(0));
        assertTrue(RecommendationPolicyStore.hasPendingPortableChanges(c));
    }
    @Test public void oldDesktopReceiptPreservesNewFeedbackAndUndoRestoresPriorReasons()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        RecommendationFeedbackStore.setSentiment(c,"book","like");
        RecommendationFeedbackStore.setReasons(c,"book","like",Arrays.asList("topic"));
        org.json.JSONObject payload=RecommendationFeedbackStore.forUpload(c);
        assertFalse(RecommendationFeedbackStore.undo(c,"book","like"));
        RecommendationFeedbackStore.setSentiment(c,"book","dislike");
        RecommendationFeedbackStore.setSentiment(c,"another","like");
        String key=payload.getString("mutationId");
        RecommendationPolicyStore.acknowledge(c,new org.json.JSONObject().put("acknowledgedMutationId",key),key,payload.getJSONArray("feedback"));
        assertEquals(2,RecommendationFeedbackStore.dirtyPayload(c).length());
        assertTrue(RecommendationFeedbackStore.undo(c,"book","dislike"));
        assertTrue(RecommendationFeedbackStore.isLiked(c,"book"));
        assertTrue(RecommendationFeedbackStore.reasons(c,"book").contains("topic"));
        assertEquals(1,RecommendationFeedbackStore.dirtyPayload(c).length());
        assertTrue(RecommendationFeedbackStore.undo(c,"another","like"));
        assertEquals(0,RecommendationFeedbackStore.dirtyPayload(c).length());
    }
    @Test public void laterIsIndependentAndRestorableByExactSource(){
        Context c=RuntimeEnvironment.getApplication();
        UnifiedCatalogStore.Entry one=new UnifiedCatalogStore.Entry("a:later","Spring","Studio");
        UnifiedCatalogStore.Entry two=new UnifiedCatalogStore.Entry("b:later","Spring","Studio");
        one.tags.add("晴天");
        ReadLater.set(c,one,true);ReadLater.set(c,two,true);ReadLater.set(c,one,true);
        assertEquals(2,ReadLater.rows(c).size());
        assertTrue(ReadLater.rows(c).stream().anyMatch(r->r.matches("晴天 Spring studio")));
        assertFalse(ReaderRoundLedger.get(c).shown().contains(one.id));
        assertFalse(PersonalReadingMarks.seen(c,one.id));
        assertFalse(one.favorite);
        ReadLater.set(c,one,false);
        assertEquals(1,ReadLater.rows(c).size());
        assertEquals(two.id,ReadLater.rows(c).get(0).book.id);
        ReadLater.set(c,two,false);
    }
    @Test public void historyIsBoundedSearchableAndIndependentOfExclusion(){
        Context c=RuntimeEnvironment.getApplication();
        RecommendationHistory h=RecommendationHistory.get(c);
        h.getWritableDatabase().delete("recent",null,null);
        NativeRecommendationStore.Snapshot s=new NativeRecommendationStore.Snapshot();
        s.cycleId="lookup";s.readerOrdinal=17;
        List<NativeRecommendationStore.Item> page=new ArrayList<>();
        for(int p=0;p<51;p++){
            page.clear();s.batchIndex=p%6;
            for(int i=0;i<12;i++)page.add(new NativeRecommendationStore.Item("h"+p+"-"+i,"Star "+i,"Blue Studio","","","",0,Arrays.asList("星空"),Collections.emptyList()));
            h.remember(s,page,1000L+p);
        }
        s.batchIndex=5;
        h.remember(s,page,5000L);
        List<RecommendationHistory.Row> rows=h.recent();
        assertEquals(600,rows.size());
        assertEquals("h50-0",rows.get(0).book.id);
        assertEquals(3,rows.get(0).page);
        assertEquals("h1-11",rows.get(599).book.id);
        assertTrue(rows.get(0).matches("#17 星空 blue STAR"));
        assertFalse(rows.get(0).matches("#1"));
        assertFalse(ReaderRoundLedger.get(c).shown().contains("h50-0"));
    }
    @Test public void libraryAnchorIncludesTheGapAboveTheCard(){
        Context c=RuntimeEnvironment.getApplication();
        androidx.recyclerview.widget.RecyclerView list=new androidx.recyclerview.widget.RecyclerView(c);
        list.setPadding(0,10,0,0);
        androidx.recyclerview.widget.LinearLayoutManager lm=new androidx.recyclerview.widget.GridLayoutManager(c,3);
        list.setLayoutManager(lm);
        android.view.View tile=new android.view.View(c);
        androidx.recyclerview.widget.RecyclerView.LayoutParams lp=new androidx.recyclerview.widget.RecyclerView.LayoutParams(120,350);
        lp.setMargins(14,14,14,14);tile.setLayoutParams(lp);
        for(int top:new int[]{0,-143}){
            int saved=top;
            for(int i=0;i<8;i++){
                int y=list.getPaddingTop()+saved+lp.topMargin;
                tile.layout(14,y,134,y+350);
                saved=HomeActivity.collectionOffset(list,lm,tile);
                assertEquals(top,saved);
            }
        }
    }
    @Test public void noUnseenKeepsVisibleRoundAndOnlyNotifiesOnce() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        int[] reloads={0};
        RecommendationProgressPanel panel=new RecommendationProgressPanel(c,()->reloads[0]++);
        java.lang.reflect.Method apply=RecommendationProgressPanel.class.getDeclaredMethod(
                "apply",RecommendationProgressPanel.State.class);
        apply.setAccessible(true);
        RecommendationProgressPanel.State exhausted=RecommendationProgressPanel.completed(
            new androidx.work.Data.Builder().putBoolean(NativeRecommendationWorker.KEY_NO_UNSEEN,true)
                .putString(NativeRecommendationWorker.KEY_PHASE,"no new matches").build());
        int start=org.robolectric.shadows.ShadowToast.shownToastCount();
        apply.invoke(panel,exhausted);
        assertEquals(start,org.robolectric.shadows.ShadowToast.shownToastCount());
        panel.begin();apply.invoke(panel,exhausted);apply.invoke(panel,exhausted);
        assertEquals(start+1,org.robolectric.shadows.ShadowToast.shownToastCount());
        assertEquals(android.view.View.GONE,panel.getVisibility());assertEquals(0,reloads[0]);
        panel.begin();apply.invoke(panel,RecommendationProgressPanel.completed(androidx.work.Data.EMPTY));
        assertEquals(1,reloads[0]);
        panel.begin();apply.invoke(panel,new RecommendationProgressPanel.State(false,true,false,"","error",0,0));
        assertEquals(android.view.View.VISIBLE,panel.getVisibility());
    }
    @Test @Config(shadows=AndroidRename.class)
    public void offlineReservoirBuildsSixPagesAndKeepsOldRoundOnExhaustion() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        UnifiedCatalogStore.Snapshot books=new UnifiedCatalogStore.Snapshot();
        UnifiedCatalogStore.Entry jm=new UnifiedCatalogStore.Entry("jm:157","test","hidden");
        jm.favorite=true;jm.picaFavorite=true;jm.tags.add("not-a-seed");
        books.byId.put(jm.id,jm);
        UnifiedCatalogStore.save(c,books);
        org.json.JSONArray rows=new org.json.JSONArray(),bindings=new org.json.JSONArray();
        for(int i=0;i<74;i++){
            String id="offline-fixture-"+i;
            rows.put(new org.json.JSONObject().put("comicId",id).put("title","Rain "+i)
                .put("author","offline artist "+i).put("providerId","pica")
                .put("tags",new org.json.JSONArray().put("rain")).put("pagesCount",12));
            if(i<2)bindings.put(new org.json.JSONObject().put("comicId",id)
                .put("workId","offline-original").put("bindingStatus","MANUAL_CONFIRMED"));
        }
        rows.put(new org.json.JSONObject().put("comicId","jm:456").put("providerId","pica"));
        rows.put(new org.json.JSONObject().put("comicId","other-id").put("providerId"," JMComic "));
        PortableRecommendationPackageStore.save(c,new org.json.JSONObject()
            .put("foundation",new org.json.JSONObject().put("identityBindings",bindings))
            .put("reservoir",new org.json.JSONObject().put("generation","offline-test").put("candidates",rows)));
        assertEquals(74,PortableRecommendationPackageStore.load(c).candidates.size());
        PersonalReadingMarks.setSeen(c,"offline-fixture-0",true);
        RecommendationPolicyStore.setLocalSessionIntent(c,"TAG","rain","Rain");
        List<String> phases=new ArrayList<>();
        NativeRecommendationStore.Snapshot result=NativeRecommendationEngine.build(c,
                (phase,done,total)->phases.add(phase),()->{},true);
        assertFalse(phases.toString(),phases.stream().anyMatch(p->p.contains("Pica")));
        assertEquals(0,result.favoriteCount);
        assertTrue(UnifiedCatalogStore.load(c).byId.containsKey("jm:157"));
        assertEquals(6,result.batches.size());
        assertEquals("DEFAULT",RecommendationPolicyStore.snapshot(c).getJSONObject("sessionIntent").getString("mode"));
        Set<String> picked=new HashSet<>();
        for(List<NativeRecommendationStore.Item> page:result.batches){
            assertEquals(12,page.size());
            for(NativeRecommendationStore.Item item:page)assertTrue(picked.add(item.comicId));
            NativeRecommendationStore.acknowledgePage(c,result,page);
        }
        assertFalse(picked.contains("offline-fixture-0"));
        assertFalse(picked.contains("offline-fixture-1"));
        RecommendationPolicyStore.setLocalSessionIntent(c,"TAG","rain","Rain");
        try{NativeRecommendationEngine.build(c,(phase,done,total)->{},()->{},true);fail("Repeated works");}
        catch(NativeRecommendationEngine.NoUnseenWorks expected){}
        assertEquals("rain",RecommendationPolicyStore.snapshot(c).getJSONObject("sessionIntent").getString("key"));
        assertEquals(result.cycleId,NativeRecommendationStore.load(c).cycleId);
        assertEquals(72,NativeRecommendationStore.load(c).displayedIds.size());
    }
    @Test public void manualSeenFiltersOnlyConfirmedEditionsWithoutCreatingFeedback() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        ReaderRoundLedger db=ReaderRoundLedger.get(c);
        PortableRecommendationPackageStore.Snapshot catalog=new PortableRecommendationPackageStore.Snapshot();
        for(String id:new String[]{"first","eh:translation","similar"}){
            String status=id.equals("similar")?"SUGGESTED":"MANUAL_CONFIRMED";
            catalog.identityByComic.put(id,new PortableRecommendationPackageStore.Identity(
                    id,"work1","same title",id,"",status,1,"fixture"));
        }
        List<ReaderRoundPlanner.Pick> choices=new ArrayList<>();
        for(String id:new String[]{"first","eh:translation","similar","another"}){
            choices.add(new ReaderRoundPlanner.Pick(id,ReaderRoundPlanner.work(id,catalog.workId(id)),
                    "artist"+id,id.startsWith("eh:")?"eh":"pica",true,true,2,false,100,1,null));
        }
        org.json.JSONObject policy=new org.json.JSONObject();
        Map<String,?> before=c.getSharedPreferences("recommendation-policy-v5",0).getAll();
        Set<String> priorShown=db.shown(),priorWorks=db.shownWorks();
        Map<String,Integer> priorClocks=db.clocks();
        Set<String> baseline=NativeRecommendationEngine.seenExclusions(c,db,catalog,policy);
        assertFalse(baseline.contains("work:work1"));
        PersonalReadingMarks.setSeen(c,"first",true);
        Set<String> excluded=NativeRecommendationEngine.seenExclusions(c,db,catalog,policy);
        Set<String> picked=new HashSet<>();
        for(List<ReaderRoundPlanner.Pick> page:ReaderRoundPlanner.plan(choices,Collections.emptySet(),
                Collections.emptySet(),excluded,db.clocks(),1))
            for(ReaderRoundPlanner.Pick pick:page)picked.add(pick.id);
        assertEquals(new HashSet<>(Arrays.asList("similar","another")),picked);
        assertEquals(priorShown,db.shown());assertEquals(priorClocks,db.clocks());
        assertEquals(priorWorks,db.shownWorks());
        assertEquals(before,c.getSharedPreferences("recommendation-policy-v5",0).getAll());
        PersonalReadingMarks.setSeen(c,"first",false);
        assertEquals(baseline,NativeRecommendationEngine.seenExclusions(c,db,catalog,policy));
        policy.put("seenComicIds",new org.json.JSONArray().put("first"));
        assertTrue(NativeRecommendationEngine.seenExclusions(c,db,catalog,policy).contains("work:work1"));
        assertFalse(PersonalReadingMarks.seen(c,"first"));
    }
    public static class ReceiptActivity extends Activity{
        boolean focused;
        @Override public boolean hasWindowFocus(){return focused;}
    }
    // Windows File.renameTo cannot replace the target as Android rename(2) does.
    // Replace only the filesystem primitive for this host test.
    @org.robolectric.annotation.Implements(android.util.AtomicFile.class)
    public static class AndroidRename {
        @org.robolectric.annotation.Implementation
        protected static void rename(java.io.File source,java.io.File target) throws java.io.IOException {
            java.nio.file.Files.move(source.toPath(),target.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        }
    }
    @Test public void undoOnlyRemovesMarksCreatedByThisRecommendation(){
        Context c=RuntimeEnvironment.getApplication();
        String id="mark-origin-139";
        RecommendationPolicyStore.setItemDisposition(c,id,"already_seen",true,0);
        RecommendationPolicyStore.setItemDisposition(c,id,"already_seen",true,0);
        assertTrue(PersonalReadingMarks.seenWorks(c).contains(id));
        RecommendationPolicyStore.setItemDisposition(c,id,"already_seen",false,0);
        assertFalse(PersonalReadingMarks.seen(c,id));
        RecommendationPolicyStore.setItemDisposition(c,id,"already_seen",true,0);
        PersonalReadingMarks.setSeen(c,id,false);
        assertTrue(RecommendationPolicyStore.dispositionActive(c,id,"already_seen"));
        PersonalReadingMarks.setSeen(c,id,true);
        RecommendationPolicyStore.setItemDisposition(c,id,"already_seen",false,0);
        assertTrue(PersonalReadingMarks.seen(c,id));
        assertFalse(RecommendationPolicyStore.dispositionActive(c,id,"already_seen"));
        PersonalReadingMarks.setSeen(c,id,false);
        RecommendationPolicyStore.setItemDisposition(c,id,"temporary",true,30);
        assertFalse(PersonalReadingMarks.seen(c,id));
    }

    @Test @Config(shadows=AndroidRename.class)
    public void explicitEyeMarksLibraryAndUndoPreservesPreexistingPersonalMark() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        OnboardingStore.setAutoShow(c,false);
        NativeRecommendationStore.Snapshot s=new NativeRecommendationStore.Snapshot();
        s.readerOrdinal=4;s.cycleId="fixture-eye";
        List<NativeRecommendationStore.Item> batch=new ArrayList<>();
        for(String id:new String[]{"new-eye","existing-eye","untouched"})
            batch.add(new NativeRecommendationStore.Item(id,id,id,"","","",1));
        s.batches.add(batch);NativeRecommendationStore.save(c,s);
        PersonalReadingMarks.setSeen(c,"before-render",true);
        batch.add(new NativeRecommendationStore.Item("before-render","Old","Old","","","",1));
        NativeRecommendationStore.save(c,s);
        android.content.Intent intent=new android.content.Intent(c,HomeActivity.class).putExtra("tab",1);
        try(ActivityController<HomeActivity> ctl=Robolectric.buildActivity(HomeActivity.class,intent).setup()){
            android.view.View root=ctl.get().getWindow().getDecorView();
            assertNull(root.findViewWithTag("mark-seen:before-render"));
            assertTrue(PersonalReadingMarks.seen(c,"before-render"));
            // A different screen can mark this work after binding, before the click.
            PersonalReadingMarks.setSeen(c,"existing-eye",true);
            android.view.ViewGroup strip=(android.view.ViewGroup)root.findViewWithTag("mark-seen:new-eye").getParent();
            assertEquals(4,strip.getChildCount());
            for(int i=0;i<4;i++){
                android.widget.ImageButton button=(android.widget.ImageButton)strip.getChildAt(i);
                assertNotNull(button.getDrawable());
                assertTrue(button.getContentDescription().length()>0);
                assertEquals(button.getContentDescription(),button.getTooltipText());
                assertEquals(Ui.dp(c,48),button.getLayoutParams().height);
                assertTrue(button.isClickable());
            }
            for(String id:new String[]{"new-eye","existing-eye"}){
                assertTrue(root.findViewWithTag("mark-seen:"+id).performClick());
                assertTrue(PersonalReadingMarks.seen(c,id));
                assertTrue(RecommendationPolicyStore.dispositionActive(c,id,"already_seen"));
            }
            for(String id:new String[]{"new-eye","existing-eye"}){
                assertTrue(root.findViewWithTag("undo-seen:"+id).performClick());
                assertFalse(RecommendationPolicyStore.dispositionActive(c,id,"already_seen"));
                assertEquals(id.equals("existing-eye"),PersonalReadingMarks.seen(c,id));
            }
            assertFalse(PersonalReadingMarks.seen(c,"untouched"));
        }
    }
    @Config(shadows=AndroidRename.class)
    @Test public void skipEmptyPagesWithoutMovingBooksOrLosingReceipts(){
        Context c=RuntimeEnvironment.getApplication();
        NativeRecommendationStore.Snapshot s=new NativeRecommendationStore.Snapshot();
        s.cycleId="skip-138";s.readerOrdinal=31;
        for(int i=0;i<6;i++)s.batches.add(Collections.singletonList(new NativeRecommendationStore.Item(
                "skipbook"+i,"Book "+i,"author"+i,"","","",1)));
        NativeRecommendationStore.save(c,s);
        NativeRecommendationStore.acknowledgePage(c,s,s.current());
        for(int i:new int[]{1,2,4,5})RecommendationPolicyStore.setItemDisposition(c,"skipbook"+i,"already_seen",true,0);
        NativeRecommendationStore.Snapshot visible=RecommendationPolicyStore.moveVisibleBatch(c,1,s.cycleId);
        assertEquals(3,visible.batchIndex);assertEquals(6,visible.batches.size());
        assertEquals("skipbook3",visible.current().get(0).comicId);
        assertEquals(0,RecommendationPolicyStore.adjacent(visible,1));
        assertEquals(0,RecommendationPolicyStore.moveVisibleBatch(c,-1).batchIndex);
        assertNull(RecommendationPolicyStore.moveVisibleBatch(c,1,"old-round"));
        NativeRecommendationStore.Snapshot saved=NativeRecommendationStore.load(c);
        assertEquals(0,saved.batchIndex);assertTrue(saved.displayedIds.contains("skipbook0"));
        assertEquals("skipbook1",saved.batches.get(1).get(0).comicId);
        RecommendationPolicyStore.setItemDisposition(c,"skipbook3","already_seen",true,0);
        assertEquals(0,RecommendationPolicyStore.moveVisibleBatch(c,1).batchIndex);
        RecommendationPolicyStore.setItemDisposition(c,"skipbook0","already_seen",true,0);
        assertTrue(RecommendationPolicyStore.moveVisibleBatch(c,-1).current().isEmpty());
    }

    @Config(shadows=AndroidRename.class)
    @Test public void footerAdvancesOnePageReturnsToTopAndWrapsWithoutRegenerating() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        OnboardingStore.setAutoShow(c,false);
        NativeRecommendationStore.Snapshot s=new NativeRecommendationStore.Snapshot();
        s.readerOrdinal=7;s.cycleId="fixture-footer";
        for(int i=0;i<6;i++){
            List<NativeRecommendationStore.Item> batch=new ArrayList<>();
            for(int j=0;j<12;j++)batch.add(new NativeRecommendationStore.Item(
                    "qa-page-"+i+"-"+j,"title "+j,"author "+i+"-"+j,"","","",1));
            s.batches.add(batch);
        }
        NativeRecommendationStore.save(c,s);
        RecommendationPolicyStore.moveVisibleBatch(c,1);
        java.io.File file=MobileStoragePaths.dataFile(c,"native-recommendation-v3.json");
        assertEquals("direct move: pending file="+new java.io.File(file+".new").exists()+" index="+
                new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(file.toPath()),"UTF-8")).optInt("batchIndex"),
                1,NativeRecommendationStore.load(c).batchIndex);
        RecommendationPolicyStore.moveVisibleBatch(c,-1);
        android.content.Intent intent=new android.content.Intent(c,HomeActivity.class).putExtra("tab",1);
        try(ActivityController<HomeActivity> ctl=Robolectric.buildActivity(HomeActivity.class,intent).setup()){
            HomeActivity home=ctl.get();
            android.widget.ScrollView scroll=(android.widget.ScrollView)DetailPagingUiTest.get(home,"activeScroll");
            int[] offsets=(int[])DetailPagingUiTest.get(home,"tabScrollY");
            assertNull(scroll.findViewWithTag("recommend-pica-setup"));
            android.view.View build=scroll.findViewWithTag(AndroidOnboarding.RECOMMEND_BUILD);
            assertNotNull(build);
            build.performClick();
            android.app.AlertDialog chooser=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            assertEquals(2,chooser.getListView().getAdapter().getCount());
            chooser.cancel();
            assertNull(org.robolectric.Shadows.shadowOf(home).getNextStartedActivity());
            assertEquals("fixture-footer",NativeRecommendationStore.load(c).cycleId);
            for(int i=0;i<6;i++){
                scroll.measure(android.view.View.MeasureSpec.makeMeasureSpec(900,1073741824),
                        android.view.View.MeasureSpec.makeMeasureSpec(800,1073741824));
                scroll.layout(0,0,900,800);scroll.scrollTo(0,10000);
                assertTrue(scroll.getScrollY()>0);offsets[1]=scroll.getScrollY();
                android.view.View tab=home.getWindow().getDecorView().findViewWithTag("pica-tour-nav-1");
                assertTrue(tab.performClick());
                assertSame(scroll,DetailPagingUiTest.get(home,"activeScroll"));
                assertEquals(0,scroll.getScrollY());
                assertEquals(0,offsets[1]);
                assertEquals(i,NativeRecommendationStore.load(home).batchIndex);
                assertNull(org.robolectric.Shadows.shadowOf(home).getNextStartedActivity());
                scroll.scrollTo(0,10000);
                offsets[1]=scroll.getScrollY();
                android.widget.Button end=scroll.findViewWithTag("recommend-page-end");
                assertNotNull(end);assertTrue(end.getText().toString().contains(String.valueOf((i+1)%6+1)));
                android.widget.LinearLayout list=(android.widget.LinearLayout)end.getParent();
                assertEquals(13,list.getChildCount());assertSame(end,list.getChildAt(12));
                assertEquals(i,NativeRecommendationStore.load(home).batchIndex);
                end.performClick();
                NativeRecommendationStore.Snapshot ui=(NativeRecommendationStore.Snapshot)DetailPagingUiTest.get(home,"recommendationVisibleSnapshot");
                assertEquals("page after first click: "+ui.cycleId+" size="+ui.batches.size(),(i+1)%6,ui.batchIndex);
                assertEquals("saved from activity",(i+1)%6,NativeRecommendationStore.load(home).batchIndex);
                end.performClick();
                assertEquals(0,scroll.getScrollY());assertEquals(0,offsets[1]);
                NativeRecommendationStore.Snapshot next=NativeRecommendationStore.load(c);
                assertEquals((i+1)%6,next.batchIndex);assertEquals("fixture-footer",next.cycleId);
                assertEquals(7,next.readerOrdinal);assertEquals(6,next.batches.size());
                assertEquals("qa-page-"+next.batchIndex+"-0",next.current().get(0).comicId);
            }
        }
    }
    // Robolectric does not own a real compositor window. Drive its visibility separately
    // from focus so an attached view in a hidden window cannot record an impression.
    private static final class ReceiptWindow extends FrameLayout {
        int reportedVisibility = android.view.View.GONE;
        ReceiptWindow(Context c){super(c);}
        @Override public int getWindowVisibility(){return reportedVisibility;}
    }
    // Trigger the real listener list synchronously in Robolectric; the framework dispatch helper can be hidden in SDK stubs.
    private static void draw(FrameLayout v)throws Exception{
        android.view.ViewTreeObserver.class.getDeclaredMethod("dispatchOnDraw").invoke(v.getViewTreeObserver());
    }
    @Test @Config(sdk=35) public void backgroundAndReplacedPagesDoNotCountButTheForegroundPageDoes() throws Exception{
        ActivityController<ReceiptActivity> ctl=Robolectric.buildActivity(ReceiptActivity.class).setup().visible();
        ReceiptActivity a=ctl.get();ReceiptWindow container=new ReceiptWindow(a);a.setContentView(container);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue("content is attached",container.isAttachedToWindow());assertTrue("content is shown",container.isShown());
        container.reportedVisibility=android.view.View.VISIBLE;
        NativeRecommendationStore.Snapshot snapshot=new NativeRecommendationStore.Snapshot();
        snapshot.cycleId="test-draw";snapshot.readerOrdinal=1;
        snapshot.batches.add(Collections.singletonList(new NativeRecommendationStore.Item("draw-book","synthetic","test","","","",0)));
        NativeRecommendationStore.save(a,snapshot);ReaderRoundLedger db=ReaderRoundLedger.get(a);
        try{
            a.focused=true;RecommendationPageReceipt.afterDraw(a,container,snapshot,()->false);
            draw(container);RecommendationPageReceipt.flush();assertFalse(db.shown().contains("draw-book"));
            a.focused=false;RecommendationPageReceipt.afterDraw(a,container,snapshot,()->true);
            draw(container);RecommendationPageReceipt.flush();assertFalse(db.shown().contains("draw-book"));
            a.focused=true;container.reportedVisibility=android.view.View.GONE;
            draw(container);RecommendationPageReceipt.flush();assertFalse(db.shown().contains("draw-book"));
            container.reportedVisibility=android.view.View.VISIBLE;
            draw(container);RecommendationPageReceipt.flush();assertTrue(db.shown().contains("draw-book"));
        }finally{ctl.pause().stop().destroy();}
    }
    @Test public void preparingLoadingAndPagingAreNotImpressionsButActualReceiptsPersist(){
        Context c=RuntimeEnvironment.getApplication();ReaderRoundLedger db=ReaderRoundLedger.get(c);
        NativeRecommendationStore.Snapshot s=new NativeRecommendationStore.Snapshot();s.readerOrdinal=4;s.cycleId="synthetic-round";
        NativeRecommendationStore.Item first=NativeRecommendationStore.withWork("test-w",new NativeRecommendationStore.Item("test-a","first","Test Author","", "", "",1));
        NativeRecommendationStore.Item second=new NativeRecommendationStore.Item("test-b","second","Other author","", "", "",1);
        s.batches.add(Collections.singletonList(first));s.batches.add(Collections.singletonList(second));s.creatorQueries.put("test author",4);
        NativeRecommendationStore.save(c,s);NativeRecommendationStore.Snapshot reopened=NativeRecommendationStore.load(c);
        assertEquals("test-w",reopened.current().get(0).confirmedWorkId);assertEquals(Integer.valueOf(4),reopened.creatorQueries.get("test author"));
        NativeRecommendationStore.nextBatch(c);NativeRecommendationStore.previousBatch(c);assertFalse(db.shown().contains("test-a"));assertFalse(db.shown().contains("test-b"));
        NativeRecommendationStore.acknowledgePage(c,reopened,reopened.current());db.close();
        assertTrue(db.shown().contains("test-a"));assertTrue(db.shownWorks().contains("work:test-w"));assertFalse(db.shown().contains("test-b"));
        db.presented(1,Collections.singletonList(first));assertEquals(Integer.valueOf(4),db.clocks().get("test author"));
    }
    @Test public void returningImmediatelyShowsNextUnreadEvenAfterReaderDestruction() throws Exception {
        Context context=RuntimeEnvironment.getApplication();
        ReaderRoundLedger db=ReaderRoundLedger.get(context);
        String author="test chapter sequence";
        db.follow(author);
        long t=db.subscriptionSince(author);
        for(int n:new int[]{7,9,10})
            db.observe(author,"test",Collections.singletonList(
                    new ReaderRoundLedger.Observation("series","test",n,t-1)),true,t+n);
        ReaderSubscriptionsActivity.Group initial=new ReaderSubscriptionsActivity.Group();
        for(ReaderRoundLedger.Entry e:db.inbox())initial.add(e);
        assertEquals(8,initial.first().chapter);
        assertEquals(3,initial.chapters.size());
        ActivityController<Activity> reader=Robolectric.buildActivity(Activity.class).setup();
        ReaderRoundLedger.pageDisplayed(reader.get(),"series",8);
        reader.pause().stop().destroy();
        java.util.concurrent.FutureTask<List<ReaderRoundLedger.Entry>> reload =
                new java.util.concurrent.FutureTask<>(db::inbox);
        ReaderRoundLedger.subscriptionIo.execute(reload);
        ReaderSubscriptionsActivity.Group after=new ReaderSubscriptionsActivity.Group();
        for(ReaderRoundLedger.Entry row:reload.get(5,java.util.concurrent.TimeUnit.SECONDS))after.add(row);
        assertEquals(9,after.first().chapter);
        assertEquals(Arrays.asList(9,10),new ArrayList<>(after.chapters.keySet()));
        db.unfollow(author);
    }
    @Test public void oldSerialRemainsUnreadUntilItsUpdatedChapterIsOpened(){
        Context context=RuntimeEnvironment.getApplication();ReaderRoundLedger db=ReaderRoundLedger.get(context);
        String author="synthetic serial author";db.follow(author);long t=db.subscriptionSince(author);
        ReaderRoundLedger.Observation old=new ReaderRoundLedger.Observation("serial","serial",7,t-1);
        db.observe(author,"test",Collections.singletonList(old),true,t);assertTrue(db.inbox().isEmpty());
        db.observe(author,"test",Arrays.asList(new ReaderRoundLedger.Observation("serial","alt title",9,t-1),
            new ReaderRoundLedger.Observation("new","new",2,t+1)),true,t+2);db.close();
        assertEquals(3,db.inbox().size());assertEquals(3,db.inbox().size()); // opening the list is not reading
        db.openedChapter("serial",7);assertEquals(3,db.inbox().size());
        db.openedChapter("serial",8);assertEquals(2,db.inbox().size());
        db.openedChapter("new",1);assertEquals(1,db.inbox().size());assertEquals(9,db.inbox().get(0).chapter);
        db.dismiss(db.inbox().get(0));db.observe(author,"test",Collections.singletonList(new ReaderRoundLedger.Observation("serial","renamed",9,t-1)),true,t+3);
        assertTrue(db.inbox().isEmpty());db.unfollow(author);assertFalse(db.following().containsKey(author));
        db.observe(author,"test",Collections.singletonList(old),true,t+4);assertTrue(db.inbox().isEmpty());
    }
}
