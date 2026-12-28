package com.picalibrary.android;

import android.content.Context;
import java.io.File;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** Reuse the existing persisted catalog; don't duplicate it or mix in user annotations. */
final class AuthorWorksCache {
    static final long ONLINE_TTL_MS = 10 * 60 * 1000L;
    private static final int MAX_RECENT_QUERIES = 128;
    private static final Object CATALOG_LOCK=new Object();
    static final long RETRY_MS=30_000L;
    private static final LinkedHashMap<String,Long> failures=new LinkedHashMap<>();
    private static final LinkedHashMap<String, Long> recent = new LinkedHashMap<>(16, 0.75f, true);
    private static final LinkedHashMap<String, Pages> pages = new LinkedHashMap<>();
    static final class Pages {
        final int loaded,total;
        Pages(int loaded,int total){this.loaded=loaded;this.total=total;}
        int next(){return loaded<total?loaded+1:0;}
    }
    static synchronized Pages pages(String key){return pages.get(key);}
    static synchronized void recordPage(String key,int requested,int actual,int total){
        Pages prior=pages.get(key);
        if(requested<1||requested!=actual||requested>1&&(prior==null||prior.next()!=requested))
            throw new IllegalArgumentException("Unexpected author page");
        pages.put(key,new Pages(actual,Math.max(actual,total)));
        if(pages.size()>MAX_RECENT_QUERIES)pages.remove(pages.keySet().iterator().next());
    }
    private static volatile Snapshot current;
    private static long sequence;
    private static final java.util.concurrent.atomic.AtomicLong writes = new java.util.concurrent.atomic.AtomicLong();

    static final class Snapshot {
        final Context app;
        final String revision;
        final long sequence;
        final UnifiedCatalogStore.Snapshot catalog;
        final AuthorConceptStore.Snapshot authors;

        Snapshot(Context app, String revision, long sequence, UnifiedCatalogStore.Snapshot catalog,
                AuthorConceptStore.Snapshot authors) {
            this.app = app;
            this.revision = revision;
            this.sequence = sequence;
            this.catalog = catalog;
            this.authors = authors;
        }
    }

    private AuthorWorksCache() {}

    /** Non-blocking warm read on the UI thread; the worker checks disk revisions afterwards. */
    static Snapshot peek(Context context) {
        Snapshot cached = current;
        return cached != null && cached.app == context.getApplicationContext() ? cached : null;
    }

    // The UI reads page cursors under the class monitor. Never hold it across disk I/O.
    static Snapshot read(Context context) {
        synchronized(CATALOG_LOCK){return readCatalog(context);}
    }

    private static Snapshot readCatalog(Context context) {
        Context app = context.getApplicationContext();
        File dataRoot = MobileStoragePaths.dataRoot(app);
        String revision = dataRoot.getAbsolutePath() + "\n"
                + stamp(new File(dataRoot, "unified-catalog-v1.json")) + "\n"
                + stamp(new File(dataRoot, "eh-semantics-v1.json")) + "\n" + writes.get();
        Snapshot cached = peek(app);
        if (cached != null && cached.revision.equals(revision)) return cached;
        UnifiedCatalogStore.Snapshot catalog = UnifiedCatalogStore.load(app);
        EhSemanticStore.Snapshot semantics = EhSemanticStore.load(app);
        current = new Snapshot(app, revision, ++sequence, catalog, AuthorConceptStore.build(catalog, semantics));
        return current;
    }

    private static String stamp(File file) {
        return file.lastModified()+":"+file.length();
    }

    static void dataChanged() { writes.incrementAndGet(); }

    static synchronized boolean fresh(String key, long now) {
        Long seen = recent.get(key);
        return seen != null && now >= seen && now-seen < ONLINE_TTL_MS;
    }

    static synchronized boolean coolingDown(String key,long now,boolean manual){
        Long since=failures.get(key);
        return !manual&&since!=null&&now>=since&&now-since<RETRY_MS;
    }

    static synchronized void rememberFailure(String key,long now){
        recent.remove(key);
        failures.remove(key);
        failures.put(key,now);
        if(failures.size()>MAX_RECENT_QUERIES)failures.remove(failures.keySet().iterator().next());
    }

    static synchronized void rememberSuccess(String key, long now) {
        failures.remove(key);
        recent.put(key, now);
        if (recent.size() > MAX_RECENT_QUERIES) recent.remove(recent.keySet().iterator().next());
    }

    static boolean known(UnifiedCatalogStore.Entry entry, Set<String> manuallySeen) {
        return entry.favorite || entry.picaFavorite || entry.localFavorite || entry.ehFavorite
                || manuallySeen.contains(entry.id);
    }

    static void sort(List<UnifiedCatalogStore.Entry> works, Set<String> manuallySeen) {
        works.sort(Comparator.<UnifiedCatalogStore.Entry, Boolean>comparing(e -> known(e, manuallySeen))
                .thenComparing(e -> e.updatedAt == null ? "" : e.updatedAt, Comparator.reverseOrder())
                .thenComparing(e -> e.id));
    }
}
