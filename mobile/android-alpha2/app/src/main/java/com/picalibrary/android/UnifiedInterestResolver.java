package com.picalibrary.android;

import java.util.*;

/** Provider-aware semantic bridge. Ranking identity never depends on translated display text. */
final class UnifiedInterestResolver {
    static final class Signal {
        final String key,label,facet,utility,observedLabel,providerCanonical;
        final boolean eligible;
        Signal(String key,String label,String facet,String utility,String observedLabel,String providerCanonical,boolean eligible){this.key=key;this.label=label;this.facet=facet;this.utility=utility;this.observedLabel=observedLabel;this.providerCanonical=providerCanonical;this.eligible=eligible;}
    }

    private UnifiedInterestResolver(){}

    static List<Signal> resolve(PicaClient.Comic comic,MobileTagRegistry registry,EhSemanticStore.Snapshot ehSemantics,EhTagTranslationStore translations){
        if(comic==null||RecommendationSources.experimental(comic.id,null))return Collections.emptyList();
        return comic.id!=null&&comic.id.startsWith("eh:")?resolveEh(comic,registry,ehSemantics,translations):resolvePica(comic,registry);
    }

    // A UI spelling is not necessarily the registry spelling. Only bridge an
    // unknown ordinary topic; an existing decision (including a hold) wins.
    static MobileTagRegistry.Resolved topic(String raw,MobileTagRegistry registry){
        MobileTagRegistry.Resolved direct=registry.resolve(raw);
        if(direct.resolved||direct.safetyBlocked()||!"OPEN_WORLD".equals(direct.resolutionType)
                ||TagVocabulary.lookup(raw)==null)return direct;
        MobileTagRegistry.Resolved found=null,hold=null;
        for(String alias:TagVocabulary.searchTerms(raw)){
            if(direct.normalizedTag.equals(MobileTagRegistry.normalize(alias)))continue;
            MobileTagRegistry.Resolved candidate=registry.resolve(alias);
            if(candidate.safetyBlocked())return candidate;
            if("AGE_AMBIGUOUS_REVIEW".equals(candidate.safetyStatus))hold=candidate;
            if(!candidate.primaryEligible()||candidate.facet.isEmpty()||candidate.facet.startsWith("FANDOM_")
                    ||"ENTITY".equals(candidate.resolutionType)||!"OK".equals(candidate.safetyStatus))continue;
            if(found!=null&&(!found.facet.equals(candidate.facet)||!found.canonicalKey.equals(candidate.canonicalKey)))
                return direct;
            found=candidate;
        }
        if(hold!=null)return hold;
        return found==null?direct:found;
    }

    static EhSemanticStore.Tag flatTag(String raw){
        int split=raw==null?-1:TagVocabulary.namespaceSeparator(raw);
        if(split<=0)return new EhSemanticStore.Tag("",raw);
        String namespace=MobileTagRegistry.normalize(raw.substring(0,split));
        // A literal colon may be part of an existing registry entity name.
        if(!TagVocabulary.topic(namespace)&&!Arrays.asList("artist","group","cosplayer","language",
                "reclass","parody","character","misc","temp").contains(namespace))
            return new EhSemanticStore.Tag("",raw);
        return new EhSemanticStore.Tag(namespace,raw.substring(split+1));
    }

    private static List<Signal> resolvePica(PicaClient.Comic comic,MobileTagRegistry registry){
        LinkedHashMap<String,Signal> out=new LinkedHashMap<>();
        for(String raw:comic.tags){
            MobileTagRegistry.Resolved r=topic(raw,registry);
            if(!r.primaryEligible())continue;
            Signal s=new Signal(r.canonicalKey,r.canonicalLabel,r.facet,r.retrievalUtility,raw,"pica:"+MobileTagRegistry.normalize(raw),true);
            out.putIfAbsent(s.facet+"\u0000"+s.key,s);
        }
        return new ArrayList<>(out.values());
    }

    private static List<Signal> resolveEh(PicaClient.Comic comic,MobileTagRegistry registry,EhSemanticStore.Snapshot semantics,EhTagTranslationStore translations){
        LinkedHashMap<String,Signal> out=new LinkedHashMap<>();EhSemanticStore.Record record=semantics==null?null:semantics.byComicId.get(comic.id);
        if(record==null||record.rawTags.isEmpty()){
            // Compatibility while old catalog rows are naturally backfilled by future E-H metadata refreshes.
            for(String raw:comic.tags){
                EhSemanticStore.Tag tag=flatTag(raw);
                if(!tag.namespace.isEmpty()){
                    Signal s=resolveEhTag(tag,registry,translations);
                    if(s!=null&&s.eligible)out.putIfAbsent(s.facet+"\u0000"+s.key,s);
                    continue;
                }
                MobileTagRegistry.Resolved r=topic(raw,registry);
                if(!r.primaryEligible())continue;
                Signal s=new Signal(r.canonicalKey,r.canonicalLabel,r.facet,r.retrievalUtility,raw,"eh-flat:"+MobileTagRegistry.normalize(raw),true);
                out.putIfAbsent(s.facet+"\u0000"+s.key,s);
            }
            return new ArrayList<>(out.values());
        }
        for(EhSemanticStore.Tag tag:record.rawTags){Signal signal=resolveEhTag(tag,registry,translations);if(signal==null||!signal.eligible)continue;out.putIfAbsent(signal.facet+"\u0000"+signal.key,signal);}return new ArrayList<>(out.values());
    }

    static Signal resolveEhTag(EhSemanticStore.Tag tag,MobileTagRegistry registry,EhTagTranslationStore translations){
        if(tag==null||tag.value.isEmpty())return null;
        if(tag.namespace.isEmpty())tag=flatTag(tag.value);
        if(tag.value.isEmpty())return null;
        String ns=MobileTagRegistry.normalize(tag.namespace),label=translations==null?tag.value:translations.display(ns,tag.value),key="eh:"+tag.canonical;
        // A creator, translation language or character sharing a topic's name isn't evidence of that topic.
        if(!TagVocabulary.topic(ns)&&!"parody".equals(ns)&&!"character".equals(ns))
            return new Signal(key,label,"PROFILE_ONLY","PROFILE_ONLY",tag.value,tag.canonical,false);
        MobileTagRegistry.Resolved bridged=TagVocabulary.topic(ns)?topic(tag.value,registry):registry.resolve(tag.value);
        if(bridged.safetyBlocked())return null;
        if("AGE_AMBIGUOUS_REVIEW".equals(bridged.safetyStatus)
                ||"WATCHLIST".equals(bridged.resolutionType)
                ||(bridged.resolved&&!bridged.primaryEligible()&&TagVocabulary.topic(ns)))
            return new Signal(key,label,"PROFILE_ONLY","PROFILE_ONLY",tag.value,tag.canonical,false);
        boolean compatible="character".equals(ns)?"FANDOM_CHARACTER".equals(bridged.facet):
                "parody".equals(ns)?"FANDOM_IP".equals(bridged.facet):!bridged.facet.startsWith("FANDOM_");
        if(compatible&&bridged.primaryEligible())return new Signal(bridged.canonicalKey,bridged.canonicalLabel,bridged.facet,bridged.retrievalUtility,tag.value,tag.canonical,true);
        if("parody".equals(ns))return new Signal(key,label,"FANDOM_IP","HIGH_PRECISION_ANCHOR",tag.value,tag.canonical,true);
        if("character".equals(ns))return new Signal(key,label,"FANDOM_CHARACTER","HIGH_PRECISION_ANCHOR",tag.value,tag.canonical,true);
        if("female".equals(ns)||"male".equals(ns)||"mixed".equals(ns)||"location".equals(ns)||"other".equals(ns))return new Signal(key,label,"SEMANTIC_TRAIT","CONJUNCTION_ANCHOR",tag.value,tag.canonical,true);

        return new Signal(key,label,"PROFILE_ONLY","PROFILE_ONLY",tag.value,tag.canonical,false);
    }
}
