package org.picalibrary.sources;

import io.github.jukomu.jmcomic.api.client.JmClient;
import io.github.jukomu.jmcomic.api.enums.Category;
import io.github.jukomu.jmcomic.api.enums.OrderBy;
import io.github.jukomu.jmcomic.api.enums.TimeOption;
import io.github.jukomu.jmcomic.api.enums.SearchMainTag;
import io.github.jukomu.jmcomic.api.model.*;
import io.github.jukomu.jmcomic.core.JmComic;
import io.github.jukomu.jmcomic.core.client.AbstractJmClient;
import io.github.jukomu.jmcomic.core.constant.JmConstants;
import io.github.jukomu.jmcomic.core.config.JmConfiguration;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CancellationException;
import java.util.function.LongSupplier;

/** Thin shared adapter over the maintained MIT SDK. No provider protocol is reimplemented here. */
public final class JmSource implements AutoCloseable {
    public static final String SDK_VERSION="v1.1.12";
    private volatile JmClient client;
    private final Object lifecycle=new Object();
    private volatile boolean revoked;
    private CompletableFuture<? extends JmClient> initializing;
    private String accountId="",accountName="";
    private String proxyHost="";private int proxyPort;
    private final Map<String,JmImage> imageLocators=new LinkedHashMap<>();

    // One album's metadata per adapter, never chapter pages or image bytes. Both
    // entry points already serialize SDK calls; peers reuse the first successful
    // response. Revocation must not wait on that monitor or on network I/O.
    private static final long ALBUM_TTL_NANOS=TimeUnit.SECONDS.toNanos(30);
    private final LongSupplier clock;
    private volatile JmAlbum recentAlbum;
    private long albumReceivedAt;

    public JmSource() { clock=System::nanoTime; }
    public JmSource(JmClient client) { this(client,System::nanoTime); }
    JmSource(JmClient client,LongSupplier clock) {
        this.client=Objects.requireNonNull(client);
        this.clock=Objects.requireNonNull(clock);
    }

    private JmClient client() throws Exception {
        if(revoked)throw new CancellationException("JM source was disabled");
        JmConfiguration.Builder configuration=new JmConfiguration.Builder()
                .timeout(Duration.ofSeconds(12)).imageTimeout(Duration.ofSeconds(20))
                .retryTimes(1).downloadThreadPoolSize(2).cacheSize(8*1024*1024)
                .closeTimeoutMs(1500);
        if(!proxyHost.isEmpty())configuration.proxy(proxyHost,proxyPort);
        if(client==null){
            CompletableFuture<? extends JmClient> pending;
            synchronized(lifecycle){
                if(revoked)throw new CancellationException("JM source was disabled");
                pending=JmComic.newApiClientAsync(configuration.build());initializing=pending;
            }
            JmClient ready;
            try{ready=pending.get(45,TimeUnit.SECONDS);}catch(Exception error){pending.cancel(true);throw error;}
            synchronized(lifecycle){
                initializing=null;
                if(revoked){closeClient(ready);throw new CancellationException("JM source was disabled");}
                client=ready;
            }
        }
        if(revoked)throw new CancellationException("JM source was disabled");
        return client;
    }

    /** Permanent revocation, intentionally NOT synchronized on a running SDK request.
     * SDK v1.1.12 close cancels OkHttp calls/probes; cancelled initialization closes its SDK.
     * Call off the UI thread. Re-enabling creates a new adapter, never revives old results. */
    public void revoke(){
        JmClient active;CompletableFuture<? extends JmClient> pending;
        synchronized(lifecycle){revoked=true;recentAlbum=null;active=client;pending=initializing;}
        if(pending!=null)pending.cancel(true);
        closeClient(active);
    }
    private static void closeClient(JmClient value){if(value instanceof AbstractJmClient)((AbstractJmClient)value).close();else if(value instanceof AutoCloseable)try{((AutoCloseable)value).close();}catch(Exception ignored){}}

    public synchronized void configureProxy(String host,int port){
        String value=clean(host);if(value.length()>253||(!value.isEmpty()&&(port<1||port>65535)))throw new IllegalArgumentException("无效的 JM 代理");
        if(!value.equals(proxyHost)||port!=proxyPort){close();proxyHost=value;proxyPort=port;}
    }

    public static String imageContentType(byte[] bytes){
        if(bytes.length>=8&&bytes[0]==(byte)0x89&&bytes[1]=='P'&&bytes[2]=='N'&&bytes[3]=='G')return "image/png";
        if(bytes.length>=12&&bytes[0]=='R'&&bytes[1]=='I'&&bytes[2]=='F'&&bytes[3]=='F'&&bytes[8]=='W'&&bytes[9]=='E'&&bytes[10]=='B'&&bytes[11]=='P')return "image/webp";
        if(bytes.length>=6&&bytes[0]=='G'&&bytes[1]=='I'&&bytes[2]=='F')return "image/gif";
        return "image/jpeg";
    }

    public synchronized Map<String,Object> status(){return map("configured",!accountId.isEmpty(),"accountId",accountId,"username",accountName,"sdkVersion",SDK_VERSION);}

    public synchronized Map<String,Object> login(String username,String password) throws Exception {
        if(username==null||username.trim().isEmpty()||password==null||password.isEmpty())throw new IllegalArgumentException("JM 用户名和密码不能为空");
        // Discard the previous identity before trying another account; failed login cannot retain it.
        accountId="";accountName="";imageLocators.clear();recentAlbum=null;
        if(client instanceof AbstractJmClient)((AbstractJmClient)client).setCookies(Collections.emptyList());
        JmUserInfo user=client().login(username,password);
        if(user==null||clean(user.uid()).isEmpty()||clean(user.username()).isEmpty())throw new IllegalStateException("JM 未返回已验证的账号身份");
        accountId=user.uid();accountName=user.username();return status();
    }

    public synchronized Map<String,Object> favorites(int folder,int page) throws Exception {
        if(accountId.isEmpty())throw new IllegalStateException("请先登录本机 JM 账号");
        checkPage(page);if(folder<0)throw new IllegalArgumentException("无效的收藏夹");
        JmFavoritePage result=client().getFavorites(new FavoriteQuery.Builder().folderId(folder).page(page).build());
        if(result==null||result.currentPage()!=page||result.folderId()!=folder||result.totalItems()<0||result.totalPages()<0)throw new IllegalStateException("JM 收藏分页响应不完整");
        List<Map<String,Object>> items=new ArrayList<>();
        for(JmAlbumMeta item:nonNull(result.content()))items.add(summary(item));
        return map("accountId",accountId,"username",accountName,"page",page,"folderId",folder,"total",result.totalItems(),"pages",result.totalPages(),"folders",result.folderList()==null?Collections.emptyMap():result.folderList(),"items",items);
    }

    public synchronized Map<String,Object> search(String keyword,int page) throws Exception {
        return search(keyword,page,SearchMainTag.SITE_SEARCH,OrderBy.LATEST,TimeOption.ALL,Category.ALL);
    }
    public synchronized Map<String,Object> search(String keyword,int page,SearchMainTag target,
            OrderBy order,TimeOption time,Category category) throws Exception {
        checkPage(page);String query=clean(keyword);
        if(query.length()>160)throw new IllegalArgumentException("搜索词过长");
        if(query.isEmpty()&&target!=SearchMainTag.SITE_SEARCH)throw new IllegalArgumentException("请先输入搜索词");
        SearchQuery input=new SearchQuery.Builder().text(query).page(page).mainTag(target)
                .orderBy(order).time(time).category(category).build();
        JmSearchPage result=query.isEmpty()?client().getCategories(input):client().search(input);
        List<Map<String,Object>> items=new ArrayList<>();for(JmAlbumMeta item:nonNull(result.content()))items.add(summary(item));
        return map("page",result.currentPage(),"pages",result.totalPages(),"total",result.totalItems(),"items",items);
    }

    private JmAlbum snapshot(String comicId) throws Exception {
        String id=remote(comicId,"jm:");
        synchronized(lifecycle){
            if(revoked)throw new CancellationException("JM source was disabled");
            if(recentAlbum!=null&&id.equals(recentAlbum.id())&&clock.getAsLong()-albumReceivedAt<ALBUM_TTL_NANOS)
                return recentAlbum;
            recentAlbum=null;
        }
        JmAlbum fetched=client().getAlbum(id);
        if(fetched==null||!id.equals(fetched.id()))throw new IllegalStateException("JM 返回了不同作品");
        synchronized(lifecycle){
            if(revoked)throw new CancellationException("JM source was disabled");
            albumReceivedAt=clock.getAsLong();
            return recentAlbum=fetched;
        }
    }

    public synchronized Map<String,Object> details(String comicId) throws Exception {
        JmAlbum value=snapshot(comicId);
        try{return album(value);}
        catch(RuntimeException invalid){recentAlbum=null;throw invalid;}
    }

    public synchronized List<Map<String,Object>> episodes(String comicId) throws Exception {
        JmAlbum album=snapshot(comicId);
        try{
            List<Map<String,Object>> out=new ArrayList<>();
            List<JmPhotoMeta> chapters=album.photoMetas();
            if(chapters==null||chapters.isEmpty())chapters=Collections.singletonList(new JmPhotoMeta(album.id(),album.title(),1));
            for(JmPhotoMeta photo:chapters)out.add(map("id","jm-chapter:"+numeric(photo.id()),"title",clean(photo.title()),"order",photo.sortOrder(),"updated_at",""));
            return out;
        }catch(RuntimeException invalid){
            // Retry must not replay a malformed chapter list for the rest of the TTL.
            recentAlbum=null;throw invalid;
        }
    }

    public synchronized List<Map<String,Object>> pages(String episodeId) throws Exception {
        JmPhoto photo=client().getPhoto(remote(episodeId,"jm-chapter:"));List<Map<String,Object>> out=new ArrayList<>();int position=0;
        for(JmImage image:nonNull(photo.images())){
            String locator="jm-page:"+numeric(photo.id())+":"+(++position);imageLocators.put(locator,image);
            out.add(map("id",locator,"name",clean(image.getFilename()),"url",locator,"path",locator,"fileServer","","epTitle",clean(photo.title()),"media",map("originalName",clean(image.getFilename()),"path",locator,"fileServer","")));
        }
        // Only locators obtained from this SDK session may be fetched; no arbitrary URL input.
        while(imageLocators.size()>3000)imageLocators.remove(imageLocators.keySet().iterator().next());
        return out;
    }

    public synchronized byte[] image(String locator,int maxBytes) throws Exception {
        if(maxBytes<1||maxBytes>20*1024*1024)throw new IllegalArgumentException("图片大小限制无效");
        JmImage image=imageLocators.get(locator);if(image==null)throw new IllegalStateException("页面已过期，请重新打开章节");
        byte[] bytes=client().fetchImageBytes(image);if(bytes==null||bytes.length==0||bytes.length>maxBytes)throw new IllegalStateException("JM 图片为空或超出大小限制");return bytes;
    }

    public synchronized void close(){
        accountId="";accountName="";imageLocators.clear();recentAlbum=null;
        closeClient(client);client=null;
    }

    /** Resolve an already returned album's public jacket with the existing SDK.
     * Pure string formatting: no client creation, network I/O, account or page locator.
     * Keep this lock-free: the Android session owner can invoke it while retaining rows. */
    public String albumJacket(String comicId){
        JmClient ready=client;
        if(revoked||!(ready instanceof AbstractJmClient))return "";
        String id=remote(comicId,"jm:");
        List<String> domains=JmConstants.DEFAULT_IMAGE_DOMAINS;
        if(domains==null||domains.isEmpty())return "";
        // The SDK's two-argument overload consults the API domain manager. Pin the
        // documented image-domain overload instead and validate again at the caller.
        return ((AbstractJmClient)ready).getAlbumCoverUrl(id,domains.get(0),"");
    }

    private static Map<String,Object> summary(JmAlbumMeta item){
        Map<String,Object> out=base(item.id(),item.title(),item.authors(),item.tags(),item.description(),item.image(),false);
        out.put("categories",categories(item.category(),item.subCategory()));return out;
    }
    private static Map<String,Object> album(JmAlbum item){
        Map<String,Object> out=base(item.id(),item.title(),item.authors(),item.tags(),item.description(),item.image(),true);
        out.put("pagesCount",item.pageCount());out.put("epsCount",item.photoMetas()==null?1:item.photoMetas().size());out.put("categories",categories(item.category(),item.subCategory()));
        @SuppressWarnings("unchecked") Map<String,Object> metadata=(Map<String,Object>)out.get("providerMetadata");
        metadata.putAll(map("works",new ArrayList<>(nonNull(item.works())),"characters",new ArrayList<>(nonNull(item.actors())),"remoteFavorite",item.isFavorite()));return out;
    }
    private static Map<String,Object> base(String id,String title,List<String> authors,List<String> tags,String description,String cover,boolean detail){
        String remote=numeric(id);List<String> safeAuthors=new ArrayList<>(nonNull(authors));JmTags normalized=JmTags.from(tags,detail);
        Map<String,Object> out=map("providerId","jm","providerRemoteId",remote,"comicId","jm:"+remote,"title",clean(title),"alternateTitles",Collections.emptyList(),"author",String.join(" / ",safeAuthors),"authors",safeAuthors,"circle",null,"description",clean(description),"chineseTeam","","categories",Collections.emptyList(),"tags",normalized.display,"canonicalTags",Collections.emptyList(),"completionStatus","UNKNOWN","providerMetadata",map("metadataCompleteness",detail?"DETAIL":"SUMMARY","tagsAvailability",normalized.known?"KNOWN":"PENDING","rawTags",normalized.raw,"tagCleanupVersion",1,"sdkVersion",SDK_VERSION));
        if(cover!=null&&cover.startsWith("https://"))out.put("coverUrl",cover);return out;
    }
    private static List<String> categories(JmCategoryMeta... values){List<String> out=new ArrayList<>();for(JmCategoryMeta value:values)if(value!=null&&!clean(value.title()).isEmpty())out.add(value.title());return out;}
    private static void checkPage(int page){if(page<1||page>10000)throw new IllegalArgumentException("无效的页码");}
    private static String remote(String id,String prefix){if(id==null||!id.startsWith(prefix))throw new IllegalArgumentException("无效的 JM 标识");return numeric(id.substring(prefix.length()));}
    private static String numeric(String id){if(id==null||!id.matches("[1-9][0-9]{0,14}"))throw new IllegalArgumentException("无效的 JM 作品或章节标识");return id;}
    private static String clean(String value){return value==null?"":value.trim();}
    private static <T> List<T> nonNull(List<T> value){return value==null?Collections.emptyList():value;}
    public static Map<String,Object> map(Object... values){Map<String,Object> out=new LinkedHashMap<>();for(int i=0;i<values.length;i+=2)out.put((String)values[i],values[i+1]);return out;}
}
