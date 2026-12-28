package com.picalibrary.android;
import java.util.*;

public final class LibrarySearchReplay {
    public static void main(String[] args){
        for(int size:new int[]{1945,5000}){
            List<UnifiedCatalogStore.Entry> pool=new ArrayList<>();
            for(int i=0;i<size;i++){
                UnifiedCatalogStore.Entry e=new UnifiedCatalogStore.Entry("qa"+i);
                e.title="Vol."+i+" · 海上列车 "+(i%7==0?"Blue Moon":"Morning Sky");
                e.author="Studio "+(i%283);e.canonicalAuthor="青空工作室"+(i%283);
                for(int j=0;j<10;j++)e.tags.add("Tag"+((i*31+j)%500));
                e.tags.add(i%3==0?"校园":"悬疑");e.categories.add("Adventure");e.categories.add("科幻");
                pool.add(e);
            }
            String[] terms={"B","bl","Blue","Blue ","Blue M","blue moon","blue mo","bl","","青空工作室28","悬疑","科幻","TAG499","adventure","noMatch","海上列车"};
            long start=System.nanoTime();
            UnifiedLibraryFilter.SearchIndex index=new UnifiedLibraryFilter.SearchIndex(pool);
            long setup=System.nanoTime()-start;
            long[] elapsed=new long[terms.length*5];
            long hash=1;
            for(int r=-2;r<5;r++)for(int n=0;n<terms.length;n++){
                start=System.nanoTime();
                List<UnifiedCatalogStore.Entry> matches=index.search(pool,terms[n]);
                long ns=System.nanoTime()-start;
                if(r>=0)elapsed[r*terms.length+n]=ns;
                for(UnifiedCatalogStore.Entry item:matches)hash=31*hash+item.id.hashCode();
            }
            Arrays.sort(elapsed);
            System.out.printf(Locale.ROOT,"size=%d setup=%.2fms median=%.3fms p95=%.3fms max=%.3fms hash=%d%n",size,setup/1e6,elapsed[39]/1e6,elapsed[75]/1e6,elapsed[79]/1e6,hash);
            Collections.reverse(pool);
            for(String term:terms)if(!index.search(pool,term).equals(UnifiedLibraryFilter.searchWithin(pool,term)))
                throw new AssertionError("order or content mismatch: "+term);
        }
    }
}
