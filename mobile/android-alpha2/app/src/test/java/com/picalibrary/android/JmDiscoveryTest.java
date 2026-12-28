package com.picalibrary.android;

import io.github.jukomu.jmcomic.api.client.JmClient;
import io.github.jukomu.jmcomic.api.enums.Category;
import io.github.jukomu.jmcomic.api.enums.OrderBy;
import io.github.jukomu.jmcomic.api.enums.SearchMainTag;
import io.github.jukomu.jmcomic.api.enums.TimeOption;
import io.github.jukomu.jmcomic.api.model.JmSearchPage;
import io.github.jukomu.jmcomic.api.model.SearchQuery;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import org.picalibrary.sources.JmSource;
import static org.junit.Assert.*;

/** No host, credentials or SDK network client involved. Capture the actual SDK request. */
public class JmDiscoveryTest {
    private final List<SearchQuery> requests=new ArrayList<>();
    private final List<String> routes=new ArrayList<>();
    private final JmSource source=new JmSource((JmClient)Proxy.newProxyInstance(
            JmClient.class.getClassLoader(),new Class<?>[]{JmClient.class},(proxy,method,args)->{
                String route=method.getName();
                if(!route.equals("getCategories")&&!route.equals("search"))
                    throw new AssertionError("Unexpected JM call: "+route);
                SearchQuery input=(SearchQuery)args[0];
                routes.add(route);
                requests.add(input);
                return new JmSearchPage(input.getPage(),30,3,Collections.emptyList());
            }));

    @Test public void rankingKeepsOrderAndPeriodOnRetryAndNextPage()throws Exception{
        for(OrderBy order:Arrays.asList(OrderBy.MOST_VIEWED,OrderBy.MOST_LIKED)){
            for(TimeOption period:TimeOption.values()){
                JmDiscovery filter=JmDiscovery.ranked(order,period,"ranking");
                for(int page:new int[]{1,2,2,3}){
                    assertEquals(page,filter.fetch(source,"",page).get("page"));
                    int i=requests.size()-1;
                    assertEquals("getCategories",routes.get(i));
                    SearchQuery q=requests.get(i);
                    assertEquals(page,q.getPage());
                    assertSame(order,q.getOrderBy());
                    assertSame(period,q.getTimeOption());
                    assertSame(Category.ALL,q.getCategory());
                }
            }
        }
    }
    @Test public void categoryAndDefaultDoNotInheritSearchFilters()throws Exception{
        JmDiscovery.search(SearchMainTag.TAG,"tag").fetch(source,"travel",1);
        for(Category category:Category.values()){
            JmDiscovery filter=JmDiscovery.section(category,"category");
            filter.fetch(source,"",2);
            int i=requests.size()-1;
            SearchQuery q=requests.get(i);
            assertEquals("getCategories",routes.get(i));
            assertEquals(2,q.getPage());
            assertSame(category,q.getCategory());
            assertSame(SearchMainTag.SITE_SEARCH,q.getMainTag());
            assertSame(OrderBy.LATEST,q.getOrderBy());
            assertSame(TimeOption.ALL,q.getTimeOption());
        }
        JmDiscovery.DEFAULT.fetch(source,"travel",1);
        SearchQuery reset=requests.get(requests.size()-1);
        assertSame(SearchMainTag.SITE_SEARCH,reset.getMainTag());
        assertSame(Category.ALL,reset.getCategory());
        assertEquals("search",routes.get(routes.size()-1));
    }
    @Test public void targetedSearchUsesItsOwnRouteAndRejectsBlankInput()throws Exception{
        for(SearchMainTag target:Arrays.asList(SearchMainTag.AUTHOR,SearchMainTag.TAG)){
            JmDiscovery filter=JmDiscovery.search(target,"target");
            int before=requests.size();
            try{filter.fetch(source,"  ",1);fail("Empty targeted lookup must not turn into broad browsing");}
            catch(IllegalArgumentException expected){assertEquals(before,requests.size());}
            for(int page:new int[]{1,2}){
                filter.fetch(source,"  travel  ",page);
                int i=requests.size()-1;
                assertEquals("search",routes.get(i));
                assertEquals(page,requests.get(i).getPage());
                assertSame(target,requests.get(i).getMainTag());
                assertEquals("travel",requests.get(i).getSearchQuery());
            }
        }
    }
}
