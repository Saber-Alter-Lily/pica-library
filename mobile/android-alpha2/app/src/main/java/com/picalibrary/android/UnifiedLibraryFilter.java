package com.picalibrary.android;

import java.util.*;

/** Pure, local filtering/faceting for the unified mobile library. */
final class UnifiedLibraryFilter {
    enum Location { PHONE, DESKTOP, WEBDAV, ONLINE }
    enum Provider { PICA, EH, EXH, JM }
    enum TagMode { ANY, ALL }
    enum Sort { FAVORITE_NEWEST, FAVORITE_OLDEST, LATEST, TITLE, AUTHOR, RANDOM }

    static final class Spec {
        String text="";
        final Set<Location> locations=new LinkedHashSet<>();
        final Set<Provider> providers=new LinkedHashSet<>();
        final Set<String> authors=new LinkedHashSet<>();
        final Set<String> tags=new LinkedHashSet<>();
        final Set<String> categories=new LinkedHashSet<>();
        /** Legacy persistence field. Current library membership is already favorite-centric. */
        boolean favoriteOnly;
        boolean shelfOnly, bookmarkedOnly;
        Boolean seen;
        Boolean finished;
        TagMode tagMode=TagMode.ANY;
        Sort sort=Sort.LATEST;
        LibraryShuffleOrder shuffle=LibraryShuffleOrder.EMPTY;

        Spec copy(){Spec next=new Spec();next.text=text;next.locations.addAll(locations);next.providers.addAll(providers);next.authors.addAll(authors);next.tags.addAll(tags);next.categories.addAll(categories);next.favoriteOnly=false;next.shelfOnly=shelfOnly;next.seen=seen;next.bookmarkedOnly=bookmarkedOnly;next.finished=finished;next.tagMode=tagMode;next.sort=sort;next.shuffle=shuffle;return next;}
        int activeCount(){int count=locations.isEmpty()?0:1;if(!providers.isEmpty())count++;if(shelfOnly)count++;if(seen!=null)count++;if(bookmarkedOnly)count++;if(finished!=null)count++;if(!authors.isEmpty())count++;if(!tags.isEmpty())count++;if(!categories.isEmpty())count++;return count;}
        void clear(){locations.clear();providers.clear();authors.clear();tags.clear();categories.clear();favoriteOnly=false;shelfOnly=false;seen=null;bookmarkedOnly=false;finished=null;tagMode=TagMode.ANY;}
    }

    static final class Facet {final String value;final int count;Facet(String value,int count){this.value=value;this.count=count;}}
    static final class Facets {
        final List<Facet> authors,tags,categories;
        final boolean hasJm;
        Facets(List<Facet> authors,List<Facet> tags,List<Facet> categories){this(authors,tags,categories,false);}
        Facets(List<Facet> authors,List<Facet> tags,List<Facet> categories,boolean hasJm){
            this.authors=authors;this.tags=tags;this.categories=categories;this.hasJm=hasJm;
        }
    }

    private UnifiedLibraryFilter(){}

    static List<UnifiedCatalogStore.Entry> apply(List<UnifiedCatalogStore.Entry> source,Spec spec){
        return apply(source,spec,Collections.emptySet(),Collections.emptySet());
    }
    static List<UnifiedCatalogStore.Entry> apply(List<UnifiedCatalogStore.Entry> source,Spec spec,
            Set<String> seen,Set<String> bookmarked){
        ArrayList<UnifiedCatalogStore.Entry> out=new ArrayList<>();String text=norm(spec.text);
        Set<String> selectedTags=new LinkedHashSet<>(TagVocabulary.labels(spec.tags));
        for(UnifiedCatalogStore.Entry item:source){
            if(!text.isEmpty()&&!contains(item,text))continue;
            if(!spec.locations.isEmpty()&&!locationMatch(item,spec.locations))continue;
            if(!spec.providers.isEmpty()&&!providerMatch(item,spec.providers))continue;
            if(spec.favoriteOnly&&!item.favorite)continue;
            if(spec.shelfOnly&&!item.inShelf)continue;
            if(spec.seen!=null && spec.seen!=seen.contains(item.id))continue;
            if(spec.bookmarkedOnly && !bookmarked.contains(item.id))continue;
            if(spec.finished!=null&&item.finished!=spec.finished.booleanValue())continue;
            if(!spec.authors.isEmpty()&&!spec.authors.contains(author(item)))continue;
            if(!spec.tags.isEmpty()&&!matches(TagVocabulary.labels(item.tags),selectedTags,spec.tagMode))continue;
            if(!matches(item.categories,spec.categories,TagMode.ANY))continue;
            out.add(item);
        }
        sortVisible(out,spec);return out;
    }
    static void sortVisible(List<UnifiedCatalogStore.Entry> out,Spec spec){
        if(spec.sort==Sort.RANDOM){spec.shuffle.sort(out,e->e.id);return;}
        Comparator<UnifiedCatalogStore.Entry> comparator;if(spec.sort==Sort.FAVORITE_NEWEST)comparator=Comparator.comparingInt(a->a.favoriteRank<0?Integer.MAX_VALUE:a.favoriteRank);else if(spec.sort==Sort.FAVORITE_OLDEST)comparator=(a,b)->Integer.compare(b.favoriteRank<0?Integer.MIN_VALUE:b.favoriteRank,a.favoriteRank<0?Integer.MIN_VALUE:a.favoriteRank);else if(spec.sort==Sort.TITLE)comparator=Comparator.comparing(a->norm(a.title));else if(spec.sort==Sort.AUTHOR)comparator=Comparator.comparing(a->norm(author(a)));else comparator=(a,b)->safe(b.updatedAt).compareTo(safe(a.updatedAt));out.sort(comparator.thenComparing(a->norm(a.title)).thenComparing(a->a.id));
    }

    static Facets facets(List<UnifiedCatalogStore.Entry> items){
        Map<String,Integer> authors=new HashMap<>(),tags=new HashMap<>(),categories=new HashMap<>();
        boolean hasJm=false;
        for(UnifiedCatalogStore.Entry item:items){
            if(!hasJm)hasJm="jm".equals(item.providerId)||item.sourceBindings.contains("jm")
                    ||(item.id.startsWith("jm:")&&JmNative.isComic(item.id));
            add(authors,author(item));
            for(String value:TagVocabulary.labels(item.tags))add(tags,value);
            for(String value:item.categories)add(categories,value);
        }
        return new Facets(facetList(authors),facetList(tags),facetList(categories),hasJm);
    }

    static String sortLabel(Sort sort){if(sort==Sort.FAVORITE_NEWEST)return "最近收藏";if(sort==Sort.FAVORITE_OLDEST)return "最早收藏";if(sort==Sort.TITLE)return "标题";if(sort==Sort.AUTHOR)return "作者";if(sort==Sort.RANDOM)return "随机排序";return "最近更新";}
    private static boolean locationMatch(UnifiedCatalogStore.Entry item,Set<Location> selected){for(Location source:selected){if(source==Location.PHONE&&item.phoneDownloaded)return true;if(source==Location.DESKTOP&&item.desktopDownloaded)return true;if(source==Location.WEBDAV&&item.remoteAvailable)return true;if(source==Location.ONLINE&&online(item))return true;}return false;}
    private static boolean online(UnifiedCatalogStore.Entry item){return item.picaAvailable||item.ehAvailable||item.sourceBindings.contains("pica")||item.sourceBindings.contains("eh")||item.sourceBindings.contains("exh")||item.sourceBindings.contains("jm");}
    private static boolean providerMatch(UnifiedCatalogStore.Entry item,Set<Provider> selected){
        if(JmNative.isComic(item.id)||"jm".equals(item.providerId))return selected.contains(Provider.JM);
        if(selected.contains(Provider.JM)&&item.sourceBindings.contains("jm"))return true;
        for(Provider provider:selected){
            if(provider==Provider.PICA&&(item.picaAvailable||item.sourceBindings.contains("pica")))return true;
            if(provider==Provider.EH&&(item.sourceBindings.contains("eh")||(item.ehAvailable&&!item.sourceBindings.contains("exh"))))return true;
            if(provider==Provider.EXH&&item.sourceBindings.contains("exh"))return true;
        }
        return false;
    }
    /** Scoped to one library snapshot. Lookups follow the current list order, including shuffle. */
    static final class SearchIndex {
        private final Map<UnifiedCatalogStore.Entry,String> keys;
        SearchIndex(List<UnifiedCatalogStore.Entry> snapshot){
            keys=new IdentityHashMap<>(snapshot.size());
            for(UnifiedCatalogStore.Entry e:snapshot){
                if(Thread.currentThread().isInterrupted())break;
                StringBuilder b=new StringBuilder(128);
                b.append(norm(e.title)).append((char)0).append(norm(e.author)).append((char)0).append(norm(e.canonicalAuthor));
                for(String tag:e.tags){
                    b.append((char)0).append(norm(tag));
                    for(String alias:TagVocabulary.searchTerms(tag))b.append((char)0).append(norm(alias));
                }
                for(String category:e.categories)b.append((char)0).append(norm(category));
                keys.put(e,b.toString());
            }
        }
        List<UnifiedCatalogStore.Entry> search(List<UnifiedCatalogStore.Entry> pool,String raw){
            String term=norm(raw);
            if(term.isEmpty())return new ArrayList<>(pool);
            if(term.indexOf(0)>=0)return searchWithin(pool,raw);
            List<UnifiedCatalogStore.Entry> results=new ArrayList<>();
            for(UnifiedCatalogStore.Entry e:pool){
                String key=keys.get(e);
                if(key==null?contains(e,term):key.contains(term))results.add(e);
            }
            return results;
        }
    }
    static List<UnifiedCatalogStore.Entry> searchWithin(List<UnifiedCatalogStore.Entry> pool,String raw){
        String term=norm(raw);
        if(term.isEmpty())return new ArrayList<>(pool);
        List<UnifiedCatalogStore.Entry> results=new ArrayList<>();
        for(UnifiedCatalogStore.Entry entry:pool)if(contains(entry,term))results.add(entry);
        return results;
    }
    private static boolean contains(UnifiedCatalogStore.Entry item,String text){if(norm(item.title).contains(text)||norm(item.author).contains(text)||norm(item.canonicalAuthor).contains(text))return true;for(String value:item.tags){if(norm(value).contains(text))return true;for(String alias:TagVocabulary.searchTerms(value))if(norm(alias).contains(text))return true;}for(String value:item.categories)if(norm(value).contains(text))return true;return false;}
    private static boolean matches(List<String> actual,Set<String> wanted,TagMode mode){if(wanted.isEmpty())return true;Set<String> values=new HashSet<>(actual);if(mode==TagMode.ALL)return values.containsAll(wanted);for(String value:wanted)if(values.contains(value))return true;return false;}
    private static String author(UnifiedCatalogStore.Entry item){return safe(item.canonicalAuthor).isEmpty()?safe(item.author):item.canonicalAuthor;}
    private static void add(Map<String,Integer> counts,String value){if(value==null||value.trim().isEmpty())return;counts.put(value,counts.getOrDefault(value,0)+1);}
    private static List<Facet> facetList(Map<String,Integer> counts){ArrayList<Facet> out=new ArrayList<>();for(Map.Entry<String,Integer> item:counts.entrySet())out.add(new Facet(item.getKey(),item.getValue()));out.sort((a,b)->{int count=Integer.compare(b.count,a.count);return count!=0?count:a.value.compareToIgnoreCase(b.value);});return out;}
    private static String norm(String value){return safe(value).trim().toLowerCase(Locale.ROOT);}
    private static String safe(String value){return value==null?"":value;}
}
