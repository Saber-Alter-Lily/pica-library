package com.picalibrary.android;

import android.content.Context;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import org.picalibrary.sources.JmSource;

final class JmReaderSource implements ReaderSource {
    private final long session = JmNative.epoch();
    private final String partition = JmNative.scope();
    private final Map<String,BridgeClient.ChapterItem> known=new LinkedHashMap<>();
    private String comic="";
    JmReaderSource(Context ignored){}
    public String kind(){return "jm";}
    public String scope(){return partition;}
    private JmSource live(){return JmNative.source(session);}
    public List<BridgeClient.ChapterItem> chapters(String id) throws Exception {
        if(!JmNative.isComic(id))throw new IllegalArgumentException("无效的 JM 作品");
        known.clear();comic=id;
        for(Map<String,Object> row:live().episodes(id)){
            String chapter=String.valueOf(row.get("id"));
            if(!JmNative.isChapter(chapter))throw new IllegalStateException("无效的 JM 章节");
            known.put(chapter,new BridgeClient.ChapterItem(chapter,String.valueOf(row.get("title")),((Number)row.get("order")).intValue(),1));
        }
        live();
        return new ArrayList<>(known.values());
    }
    public BridgeClient.ChapterData chapter(String id,String chapterId) throws Exception {
        if(!id.equals(comic)||!known.containsKey(chapterId))chapters(id);
        BridgeClient.ChapterItem selected=known.get(chapterId);
        if(selected==null)throw new IllegalArgumentException("此作品中不存在该章节");
        List<BridgeClient.PageItem> pages=new ArrayList<>();
        String prefix=chapterId.replace("jm-chapter:","jm-page:")+":";
        for(Map<String,Object> row:live().pages(chapterId)){
            String locator=String.valueOf(row.get("url"));int index=pages.size()+1;
            if(index>10000||!locator.equals(prefix+index))throw new IllegalStateException("JM 返回了不属于本章的页面");
            pages.add(new BridgeClient.PageItem(locator,locator,index));
        }
        live();
        if(pages.isEmpty())throw new IllegalStateException("JM 没有返回可读页面");
        return new BridgeClient.ChapterData(new BridgeClient.ChapterItem(chapterId,selected.title,selected.order,pages.size()),pages,0);
    }
    public HttpURLConnection image(String locator) throws Exception {
        byte[] bytes=live().image(locator,20*1024*1024);
        live();
        return new HttpURLConnection(new URL("https://jm-source.invalid/page")){
            public void disconnect(){}
            public boolean usingProxy(){return false;}
            public void connect(){}
            public InputStream getInputStream(){return new ByteArrayInputStream(bytes);}
            public int getResponseCode(){return 200;}
            public String getContentType(){return JmSource.imageContentType(bytes);}
            public int getContentLength(){return bytes.length;}
        };
    }
    public String recentChapter(String id){return "";}
    public void saveProgress(String id,String chapterId,int index){}
}
