package com.picalibrary.android;

import android.app.*;
import android.content.Context;
import android.widget.*;
import java.util.*;
import java.util.concurrent.Executor;
import org.json.JSONObject;

/** Select a single next-round target; never reshuffle the open pages. */
final class NextRoundChoice {
    private NextRoundChoice(){}
    static String label(Context c){
        JSONObject target=RecommendationPolicyStore.snapshot(c).optJSONObject("sessionIntent");
        String base=LocalizedText.ui(c,"本次想看","Next round","次に読みたい");
        return target!=null&&"TARGET".equals(target.optString("mode"))?
            base+" · "+target.optString("label",target.optString("key")):base;
    }
    static final class Tag {
        final String name,key;
        int count;
        Tag(String value){name=TagVocabulary.label(value.trim());key=TagVocabulary.tasteKey(name);}
    }
    static List<Tag> tags(Collection<UnifiedCatalogStore.Entry> books,Set<String> omit){
        Map<String,Tag> pool=new LinkedHashMap<>();
        for(UnifiedCatalogStore.Entry book:books){
            if(!book.favorite||RecommendationSources.experimental(book))continue;
            Set<String> found=new HashSet<>();
            for(String value:book.tags){
                String key=TagVocabulary.tasteKey(value);
                if(key.isEmpty()||omit.contains(key)||!found.add(key))continue;
                pool.computeIfAbsent(key,k->new Tag(value)).count++;
            }
        }
        List<Tag> sorted=new ArrayList<>(pool.values());
        sorted.sort(Comparator.comparingInt((Tag t)->t.count).reversed().thenComparing(t->t.key));
        return sorted;
    }
    static void show(Activity a,Executor worker){
        LinearLayout panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Ui.dp(a,18);panel.setPadding(pad,pad/2,pad,0);
        TextView hint=Ui.rawText(a,LocalizedText.ui(a,"只在下次生成时优先，不改变当前页和长期偏好。","Applies to the next new round only.","次の生成にのみ反映。現在のページや長期設定は変わりません。"),13,Ui.MUTED,false);
        panel.addView(hint);
        EditText query=new EditText(a);query.setSingleLine(true);Ui.styleField(query,a);
        query.setHint(LocalizedText.ui(a,"查找收藏标签，或输入新标签","Search or enter a tag","タグを検索・入力"));
        query.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(64)});
        panel.addView(query);
        ListView list=new ListView(a);
        panel.addView(list,new LinearLayout.LayoutParams(-1,Ui.dp(a,Math.max(100,Math.min(315,a.getResources().getConfiguration().screenHeightDp-296)))));
        AlertDialog.Builder builder=new AlertDialog.Builder(a).setTitle(label(a)).setView(panel)
            .setNegativeButton(android.R.string.cancel,null);
        JSONObject target=RecommendationPolicyStore.snapshot(a).optJSONObject("sessionIntent");
        if(target!=null&&"TARGET".equals(target.optString("mode")))builder.setNeutralButton(
            LocalizedText.ui(a,"清除选择","Clear","解除"),(d,w)->RecommendationPolicyStore.clearLocalSessionIntent(a));
        AlertDialog dialog=builder.show();
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        ArrayList<Tag> all=new ArrayList<>(),matches=new ArrayList<>();
        ArrayAdapter<String> labels=new ArrayAdapter<>(a,android.R.layout.simple_list_item_1);
        list.setAdapter(labels);
        Set<String> omit=new HashSet<>();
        org.json.JSONArray rules=RecommendationPolicyStore.controls(a);
        for(int i=0;i<rules.length();i++){
            JSONObject row=rules.optJSONObject(i);
            if(row!=null&&"BLOCK".equals(row.optString("direction"))&&
                ("TAG".equals(row.optString("targetType"))||"FANDOM".equals(row.optString("targetType"))))
                omit.add(TagVocabulary.tasteKey(row.optString("key")));
        }
        Runnable filter=()->{
            String raw=query.getText().toString().trim(),key=TagVocabulary.tasteKey(raw);
            matches.clear();
            Tag exact=null;
            for(Tag tag:all){
                if(tag.key.equals(key))exact=tag;
                else if(matches.size()<60&&(tag.key.contains(key)||TagVocabulary.matchesAlias(tag.name,raw)))matches.add(tag);
            }
            boolean blocked=omit.contains(key);
            if(!key.isEmpty()&&!blocked)matches.add(0,exact!=null?exact:new Tag(raw));
            labels.setNotifyOnChange(false);labels.clear();
            for(Tag tag:matches)labels.add(tag.count>0?tag.name+"   ·   "+tag.count:
                LocalizedText.ui(a,"使用标签「"+tag.name+"」","Use tag: "+tag.name,"タグ「"+tag.name+"」を使う"));
            labels.notifyDataSetChanged();
            list.setSelection(0);
            hint.setText(blocked?LocalizedText.ui(a,"该标签已屏蔽，不会覆盖屏蔽规则。","Tag blocked. Your block is kept.","ブロック中のタグです。"):
                LocalizedText.ui(a,"仅下轮优先 · 数字为收藏本数","Next round only · Counts are favorites","次回のみ優先 · 数字はお気に入りの冊数"));
        };
        list.setOnItemClickListener((parent,view,i,id)->{
            if(i<0||i>=matches.size())return;
            Tag chosen=matches.get(i);
            RecommendationPolicyStore.setLocalSessionIntent(a,"TAG",chosen.key,chosen.name);
            dialog.dismiss();
            Toast.makeText(a,LocalizedText.ui(a,"生成下一轮时优先「"+chosen.name+"」","Next round: "+chosen.name,
                "次回は「"+chosen.name+"」を優先"),Toast.LENGTH_SHORT).show();
        });
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){filter.run();}
        });
        worker.execute(()->{
            List<Tag> sorted=tags(UnifiedCatalogStore.load(a).byId.values(),omit);
            a.runOnUiThread(()->{
                if(!dialog.isShowing()||a.isFinishing()||a.isDestroyed())return;
                all.addAll(sorted);filter.run();
                if(sorted.isEmpty()&&query.length()==0)hint.setText(LocalizedText.ui(a,"还没有收藏标签，可输入标签，仅下轮优先。","Enter a tag for the next round.","次回優先したいタグを入力してください。"));
            });
        });
    }
}
