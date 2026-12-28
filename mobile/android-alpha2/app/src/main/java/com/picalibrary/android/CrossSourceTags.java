package com.picalibrary.android;

import java.util.*;
import org.picalibrary.sources.JmTags;

/** Page-only index. Translation is presentation, never evidence of identity. */
final class CrossSourceTags {
    static final class Group {
        final String key,label;
        final Set<String> ids=new LinkedHashSet<>();
        Group(String k,String name){key=k;label=name;}
    }
    final Map<String,Group> groups=new LinkedHashMap<>();
    final Map<String,List<String>> labels=new LinkedHashMap<>();
    private final MobileTagRegistry dictionary;
    CrossSourceTags(MobileTagRegistry dictionary){this.dictionary=dictionary;}
    private void add(String id,String key,String label){
        if(label.trim().isEmpty())return;
        Group g=groups.computeIfAbsent(key,k->new Group(k,label));
        if(g.ids.add(id))labels.computeIfAbsent(id,k->new ArrayList<>()).add(label);
    }
    void addTag(String id,String provider,String ns,String value,String translation){
        if(value==null||value.trim().isEmpty())return;
        String raw=value.trim();
        if("eh".equals(provider)){
            // Old flat entries and structured EH records must resolve identically,
            // even if a full-width colon prevented the upstream parser splitting it.
            int split=TagVocabulary.namespaceSeparator(raw);
            if((ns==null||ns.isEmpty())&&split>0){
                ns=raw.substring(0,split);
                raw=raw.substring(split+1).trim();
            }
            ns=MobileTagRegistry.normalize(ns);
            if("language".equals(ns)||"reclass".equals(ns))return;
        }
        List<String> clean=JmTags.from(Collections.singletonList(raw),true).display;
        if(clean.isEmpty())return;
        String spelling=clean.get(0);
        boolean topic=TagVocabulary.topic(ns);
        String common=topic?TagVocabulary.lookup(spelling):null;
        if(common!=null){
            add(id,"topic:"+common,common);
            return;
        }
        MobileTagRegistry.Resolved r=dictionary==null?null:dictionary.resolve(spelling);
        // A registry ALIAS may target an entity, or have no target row at all.
        // Neither an entity name nor a missing facet proves a shared topic.
        if(topic&&r!=null&&r.resolved&&!r.safetyBlocked()&&!r.canonicalKey.isEmpty()
                &&!r.canonicalLabel.isEmpty()&&!r.facet.isEmpty()&&!"ENTITY".equals(r.resolutionType)
                &&!r.facet.startsWith("FANDOM_")&&!"UNRESOLVED".equals(r.recommendationRole)){
            String known=TagVocabulary.lookup(r.canonicalLabel);
            if(known!=null)add(id,"topic:"+known,known);
            else add(id,"shared:"+r.facet+":"+MobileTagRegistry.normalize(r.canonicalKey),r.canonicalLabel);
            return;
        }
        String display=translation==null||translation.trim().isEmpty()?spelling:translation;
        add(id,provider+":"+ns+":"+MobileTagRegistry.normalize(spelling),ns.isEmpty()?display:ns+":"+display);
    }
    void index(UnifiedCatalogStore.Entry entry,EhSemanticStore.Snapshot semantics,EhTagTranslationStore translations){
        String provider=JmNative.isComic(entry.id)||"jm".equalsIgnoreCase(entry.providerId)?"jm":
                ("eh".equalsIgnoreCase(entry.providerId)||"exh".equalsIgnoreCase(entry.providerId)||EhClient.isEhId(entry.id))?"eh":"pica";
        EhSemanticStore.Record record=semantics==null?null:semantics.byComicId.get(entry.id);
        if("eh".equals(provider)&&record!=null&&!record.rawTags.isEmpty()){
            for(EhSemanticStore.Tag t:record.rawTags){
                addTag(entry.id,provider,t.namespace,t.value,translations==null?null:translations.display(t.namespace,t.value));
            }
        }else for(String raw:entry.tags){
            addTag(entry.id,provider,"",raw,null);
        }
    }
    List<Group> sorted(){
        List<Group> out=new ArrayList<>(groups.values());
        out.sort((a,b)->Integer.compare(b.ids.size(),a.ids.size()));
        return out;
    }
}
