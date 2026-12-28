package com.picalibrary.android;

import io.github.jukomu.jmcomic.api.enums.*;
import org.picalibrary.sources.JmSource;
import java.util.Map;

/** Immutable snapshot: next page and retry use the same selection as the first page. */
final class JmDiscovery {
    static final JmDiscovery DEFAULT=new JmDiscovery(SearchMainTag.SITE_SEARCH,OrderBy.LATEST,TimeOption.ALL,Category.ALL,"");
    final SearchMainTag target;
    final OrderBy order;
    final TimeOption time;
    final Category category;
    final String label;
    private JmDiscovery(SearchMainTag target,OrderBy order,TimeOption time,Category category,String label){
        this.target=target;this.order=order;this.time=time;this.category=category;this.label=label;
    }
    static JmDiscovery ranked(OrderBy order,TimeOption time,String label){
        return new JmDiscovery(SearchMainTag.SITE_SEARCH,order,time,Category.ALL,label);
    }
    static JmDiscovery section(Category category,String label){
        return new JmDiscovery(SearchMainTag.SITE_SEARCH,OrderBy.LATEST,TimeOption.ALL,category,label);
    }
    static JmDiscovery search(SearchMainTag target,String label){
        return new JmDiscovery(target,OrderBy.LATEST,TimeOption.ALL,Category.ALL,label);
    }
    Map<String,Object> fetch(JmSource source,String text,int page)throws Exception{
        return source.search(text,page,target,order,time,category);
    }
}
