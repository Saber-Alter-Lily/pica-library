package com.picalibrary.android;

import java.util.*;
import org.picalibrary.sources.JmSource;

/** Phone's user-invoked JM session. No desktop connection, catalogue write or credential persistence. */
final class JmNative {
    private static final LinkedHashMap<String, Map<String,Object>> METADATA = new LinkedHashMap<>();
    private static JmSource source = new JmSource();
    private static long epoch;
    private static String scope="jm-test-anonymous";

    private JmNative() {}
    static boolean isComic(String id){return id!=null&&id.matches("jm:[1-9][0-9]{0,14}");}
    static boolean isChapter(String id){return id!=null&&id.matches("jm-chapter:[1-9][0-9]{0,14}");}
    static synchronized long epoch(){return epoch;}
    static synchronized JmSource source(){return source;}
    static synchronized JmSource source(long expected){
        if(expected!=epoch)throw new IllegalStateException("JM 会话已切换，请重新打开章节");
        return source;
    }
    static synchronized String scope(){return scope;}

    static synchronized void close(){
        JmSource retired=source;
        source=new JmSource();epoch++;scope="jm-test-anonymous";
        METADATA.clear();
        JmCover.clear();
        retired.revoke();
    }

    static void login(String name,String password) throws Exception {
        if(name.trim().isEmpty()||name.length()>120||password.isEmpty()||password.length()>256)
            throw new IllegalArgumentException("请输入有效的 JM 用户名和密码");
        close();
        JmSource active=source();
        Map<String,Object> identity=active.login(name,password);
        synchronized(JmNative.class){
            if(active!=source)throw new IllegalStateException("JM 会话已切换");
            scope=ReaderPolicy.hash("jm-test\n"+str(identity.get("accountId")));
        }
    }

    static final class Page {
        final List<String> ids;
        final int pages;
        Page(List<String> ids,int pages){this.ids=ids;this.pages=pages;}
    }
    static Page browse(String query,int page,boolean favorites,JmDiscovery filter) throws Exception {
        JmSource active=source();
        Map<String,Object> response=favorites?active.favorites(0,page):filter.fetch(active,query,page);
        if(!(response.get("page") instanceof Number)||((Number)response.get("page")).intValue()!=page||
                !(response.get("pages") instanceof Number)||!(response.get("items") instanceof List))
            throw new IllegalStateException("JM 分页响应无效");
        List<?> rows=(List<?>)response.get("items");
        if(rows.size()>200)throw new IllegalStateException("JM 列表过大");
        Set<String> ids=new LinkedHashSet<>();
        for(Object row:rows)if(row instanceof Map)ids.add(retain(active,(Map<?,?>)row));
        return new Page(new ArrayList<>(ids),Math.max(1,Math.min(10000,((Number)response.get("pages")).intValue())));
    }
    static UnifiedCatalogStore.Entry details(String id,long expected) throws Exception {
        if(!isComic(id))throw new IllegalArgumentException("无效的 JM 作品");
        JmSource active=source(expected);
        Map<String,Object> detail=active.details(id);
        if(!id.equals(detail.get("comicId")))throw new IllegalStateException("JM 返回了不同作品");
        synchronized(JmNative.class){
            retain(active,detail);
            return entry(id);
        }
    }
    @SuppressWarnings("unchecked")
    private static synchronized String retain(JmSource active,Map<?,?> row) {
        if(active!=source)throw new IllegalStateException("JM 会话已切换");
        String id=str(row.get("comicId"));
        if(!isComic(id)||!"jm".equals(row.get("providerId")))throw new IllegalArgumentException("不是 JM 作品");
        Map<String,Object> prior=METADATA.get(id);
        Map<String,Object> merged=merge(prior,(Map<String,Object>)row);
        // Some SDK listings supply neither a full image URL nor any tag metadata.
        // Do not issue album detail requests or synthesize URLs from arbitrary text.
        if(!JmCover.accepts(id,str(merged.get("coverUrl")))){
            merged.remove("coverUrl");
            String jacket=active.albumJacket(id);
            if(JmCover.accepts(id,jacket))merged.put("coverUrl",jacket);
        }
        METADATA.remove(id);
        METADATA.put(id,merged);
        if(METADATA.size()>600)METADATA.remove(METADATA.keySet().iterator().next());
        return id;
    }
    @SuppressWarnings("unchecked")
    static Map<String,Object> merge(Map<String,Object> prior,Map<String,Object> incoming){
        if(prior==null)return new LinkedHashMap<>(incoming);
        String id=str(incoming.get("comicId"));
        if(!isComic(id)||!id.equals(prior.get("comicId")))throw new IllegalArgumentException("JM identity mismatch");
        boolean preferOld="DETAIL".equals(meta(prior,"metadataCompleteness"))
                &&!"DETAIL".equals(meta(incoming,"metadataCompleteness"));
        Map<String,Object> best=preferOld?prior:incoming,other=preferOld?incoming:prior;
        Map<String,Object> out=new LinkedHashMap<>(best);
        for(String field:Arrays.asList("title","author","description")){
            if(str(best.get(field)).trim().isEmpty()&&!str(other.get(field)).trim().isEmpty())
                out.put(field,other.get(field));
        }
        if(!JmCover.accepts(id,str(best.get("coverUrl")))&&JmCover.accepts(id,str(other.get("coverUrl"))))
            out.put("coverUrl",other.get("coverUrl"));
        // A missing tag list is not the same as an explicitly empty list.
        if(!"KNOWN".equals(meta(best,"tagsAvailability"))&&"KNOWN".equals(meta(other,"tagsAvailability"))){
            Map<String,Object> metadata=new LinkedHashMap<>();
            if(best.get("providerMetadata") instanceof Map)metadata.putAll((Map<String,Object>)best.get("providerMetadata"));
            Map<String,Object> from=(Map<String,Object>)other.get("providerMetadata");
            for(String key:Arrays.asList("tagsAvailability","rawTags","tagCleanupVersion"))metadata.put(key,from.get(key));
            out.put("providerMetadata",metadata);
            out.put("tags",other.get("tags"));
            out.remove("jmDisplayTags"); // Rebuild labels from the inherited provider terms.
        }
        return out;
    }
    private static String str(Object raw){return raw instanceof String?(String)raw:"";}
    private static String meta(Map<?,?> row,String key){
        Object metadata=row.get("providerMetadata");
        return metadata instanceof Map?str(((Map<?,?>)metadata).get(key)):"";
    }
    // Native spelling is authoritative. The SDK adapter's cleaned tags are a
    // fallback for older rows, not a reason to reverse-resolve a display name.
    private static List<String> providerTerms(Map<String,Object> row){
        Object metadata=row.get("providerMetadata");
        Object raw=metadata instanceof Map?((Map<?,?>)metadata).get("rawTags"):null;
        List<String> values=new ArrayList<>();
        addStrings(values,raw instanceof List?raw:row.get("tags"));
        return values;
    }
    static synchronized boolean indexTags(CrossSourceTags index,String id,long expected){
        if(expected!=epoch||!isComic(id)||!tagsKnown(id))return false;
        for(String term:providerTerms(METADATA.get(id)))index.addTag(id,"jm","",term,null);
        return true; // Explicitly empty differs from unknown/pending.
    }
    // Resolve only on browse/detail worker threads. Session rows retain provider
    // metadata and spelling; the shared dictionary never receives user evidence.
    static void bridgeTags(android.content.Context context,List<String> ids){
        long expected=epoch();
        MobileTagRegistry registry;
        try{registry=MobileTagRegistry.load(context);}catch(Exception unavailable){return;}
        for(String id:ids){
            Map<String,Object> row;
            synchronized(JmNative.class){
                if(expected!=epoch)return;
                row=METADATA.get(id);
            }
            if(row==null||!"KNOWN".equals(meta(row,"tagsAvailability")))continue;
            List<String> labels=displayTags(providerTerms(row),registry);
            synchronized(JmNative.class){
                if(expected!=epoch)return;
                if(row==METADATA.get(id))row.put("jmDisplayTags",labels);
            }
        }
    }
    static List<String> displayTags(List<String> tags,MobileTagRegistry registry){
        // Same grouping rules as the page, including source-local entities. A
        // preview must not turn a character or unresolved alias into a topic.
        CrossSourceTags preview=new CrossSourceTags(registry);
        for(String term:tags)preview.addTag("preview","jm","",term,null);
        return new ArrayList<>(preview.labels.getOrDefault("preview",Collections.emptyList()));
    }
    // Keep provider spelling for directed searches (e.g. 校園, not the UI alias 校园).
    // Never reconstruct names by splitting the displayed list, or search a description.
    static synchronized List<String> lookupTerms(String id,boolean authors,long expected){
        Map<String,Object> row=METADATA.get(id);
        if(expected!=epoch||row==null||!isComic(id))return Collections.emptyList();
        List<String> values=new ArrayList<>();
        if(authors){
            addStrings(values,row.get("authors"));
            if(values.isEmpty())values.add(str(row.get("author")));
        }else{
            if(!tagsKnown(id))return Collections.emptyList();
            Object metadata=row.get("providerMetadata");
            if(metadata instanceof Map)addStrings(values,((Map<?,?>)metadata).get("rawTags"));
        }
        Set<String> terms=new LinkedHashSet<>();
        for(String text:values){
            String term=text.replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
            if(!term.isEmpty()&&term.length()<=160)terms.add(term);
        }
        return new ArrayList<>(terms);
    }
    static synchronized boolean tagsKnown(String id){
        Map<String,Object> row=METADATA.get(id);
        return row!=null&&"KNOWN".equals(meta(row,"tagsAvailability"));
    }
    static synchronized String tagLine(String id) {
        Map<String,Object> row=METADATA.get(id);
        if(row!=null&&"KNOWN".equals(meta(row,"tagsAvailability"))){
            UnifiedCatalogStore.Entry entry=entry(id);
            return String.join(" · ",entry.tags);
        }
        return "标签待补全";
    }
    static synchronized UnifiedCatalogStore.Entry entry(String id){
        Map<String,Object> row=METADATA.get(id);
        if(row==null)return null;
        UnifiedCatalogStore.Entry entry=new UnifiedCatalogStore.Entry(id,str(row.get("title")),str(row.get("author")));
        entry.providerId="jm";entry.providerRemoteId=id.substring(3);entry.sourceBindings.add("jm");
        entry.description=str(row.get("description"));
        Object count=row.get("pagesCount");if(count instanceof Number)entry.knownPictures=Math.max(0,((Number)count).intValue());
        addStrings(entry.tags,row.containsKey("jmDisplayTags")?row.get("jmDisplayTags"):row.get("tags"));addStrings(entry.categories,row.get("categories"));
        return entry;
    }
    static synchronized String cover(String id,long expected){
        Map<String,Object> row=METADATA.get(id);
        return expected==epoch&&row!=null?str(row.get("coverUrl")):"";
    }
    private static void addStrings(List<String> out,Object values){
        if(values instanceof List)for(Object value:(List<?>)values)if(value instanceof String)out.add((String)value);
    }
}
