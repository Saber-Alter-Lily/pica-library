package com.picalibrary.android;

import java.util.*;

/** Explicit reading/filter and round-planning aliases. Never infer identity from arbitrary translations. */
final class TagVocabulary {
    private static final Map<String,String> index=new HashMap<>();
    private static final Map<String,List<String>> forms=new HashMap<>();
    static {
        group("角色扮演","cosplay");
        group("眼镜","眼鏡","glasses");
        group("校园","校園","school setting");
        group("悬疑","懸疑");
        group("冒险","冒險","adventure");
        group("科幻","science fiction","sci-fi");
        group("奇幻","fantasy");
        group("日常","slice of life");
        group("喜剧","喜劇","comedy");
        group("恐怖","horror");
        group("推理");
        group("运动","運動","sports");
        group("音乐","音樂","music");
        group("全彩","彩色","full color","full colour");
        group("黑白","black and white");
        group("马尾","馬尾","ponytail");
        group("双马尾","雙馬尾","twintails","twin tails");
        group("短发","短髮","short hair");
        group("长发","長髮","long hair");
        group("卷发","捲髮","卷髮","curly hair");
        group("猫耳","貓耳","cat ears");
        group("兔耳","bunny ears","rabbit ears");
        group("机器人","機器人","robot");
        group("吸血鬼","vampire");
        group("精灵","精靈");
        group("魔法少女","magical girl");
        group("女仆","女僕","maid");
        group("和服","kimono");
        group("西装","西裝");
        group("围巾","圍巾","scarf");
        group("手套","gloves");
    }
    // Positive taste is per work and topic, never per spelling or translated display name.
    static String tasteKey(String raw){
        String text=MobileTagRegistry.normalize(raw);
        int colon=text.indexOf(':');
        if(colon>0){
            String ns=text.substring(0,colon).trim();
            if("language".equals(ns)||"reclass".equals(ns)||"artist".equals(ns)
                    ||"group".equals(ns)||"cosplayer".equals(ns))return "";
        }
        String alias=colon>0?label(text):index.get(text);
        return alias==null||alias.equals(text)?text:MobileTagRegistry.normalize(alias);
    }
    static boolean matchesIntent(Collection<String> values,String requested){
        if(values==null||requested==null)return false;
        String key=tasteKey(requested);
        // An explicitly namespaced control must retain its original scope.
        if(key.isEmpty()||namespaceSeparator(requested)>=0)return false;
        for(String value:values)if(key.equals(tasteKey(value)))return true;
        return false;
    }
    private static void group(String label,String... aliases){
        List<String> list=new ArrayList<>();list.add(label);Collections.addAll(list,aliases);
        for(String value:list)if(index.put(MobileTagRegistry.normalize(value),label)!=null)throw new IllegalArgumentException(value);
        forms.put(label,Collections.unmodifiableList(list));
    }
    static boolean topic(String ns){
        return ns.isEmpty()||"female".equals(ns)||"male".equals(ns)||"mixed".equals(ns)||"other".equals(ns)||"location".equals(ns);
    }
    static String lookup(String value){return index.get(MobileTagRegistry.normalize(value));}
    // Split only on the first namespace separator, keeping the provider's original
    // spelling and case for unresolved values (including names containing colons).
    static int namespaceSeparator(String raw){
        int ascii=raw.indexOf(':'),wide=raw.indexOf('：');
        return ascii<0?wide:wide<0?ascii:Math.min(ascii,wide);
    }
    static String label(String value){
        if(value==null)return "";
        int colon=namespaceSeparator(value);
        if(colon>0){
            String namespace=MobileTagRegistry.normalize(value.substring(0,colon));
            if(namespace.isEmpty()||!topic(namespace))return value;
        }
        String known=lookup(colon>0?value.substring(colon+1):value);
        return known==null?value:known;
    }
    static String preview(List<String> values,int limit){
        Set<String> distinct=new LinkedHashSet<>();
        for(String value:values){
            String text=label(value);
            if(!text.isEmpty())distinct.add(text);
            if(distinct.size()>=limit)break;
        }
        return String.join(" · ",distinct);
    }
    static boolean matchesAlias(String value,String query){
        String normalized=MobileTagRegistry.normalize(query);
        if(normalized.isEmpty())return false;
        for(String term:searchTerms(value))if(MobileTagRegistry.normalize(term).contains(normalized))return true;
        return false;
    }
    static List<String> labels(Collection<String> tags){
        Set<String> all=new LinkedHashSet<>();
        for(String t:tags)all.add(label(t));
        return new ArrayList<>(all);
    }
    static List<String> searchTerms(String raw){
        List<String> known=forms.get(label(raw));
        return known==null?Collections.singletonList(raw):known;
    }
}
