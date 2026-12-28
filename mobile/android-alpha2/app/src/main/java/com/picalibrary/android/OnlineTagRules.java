package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.*;

/** Per-browse-session filters. Keep keys and labels, never previous page membership. */
final class OnlineTagRules {
    private static final class Rule {
        final String label;
        final boolean required;
        Rule(String label,boolean required){this.label=label;this.required=required;}
    }
    private final Map<String,Rule> selected=new LinkedHashMap<>();
    private int revision;

    boolean active(){return !selected.isEmpty();}
    int size(){return selected.size();}
    void clear(){selected.clear();revision++;}

    boolean matches(String comicId,CrossSourceTags tags,boolean pending){
        if(!active())return true;
        if(pending)return false;
        for(Map.Entry<String,Rule> e:selected.entrySet()){
            CrossSourceTags.Group g=tags.groups.get(e.getKey());
            boolean present=g!=null&&g.ids.contains(comicId);
            if(present!=e.getValue().required)return false;
        }
        return true;
    }

    private static String name(CrossSourceTags.Group g){
        String source=g.key.startsWith("eh:")?" · E-H":g.key.startsWith("jm:")?" · JM":
                g.key.startsWith("pica:")?" · Pica":"";
        return g.label+source;
    }

    void edit(Activity a,CrossSourceTags tags,Runnable onApplied){
        if(a.isFinishing()||a.isDestroyed())return;
        int opened=revision;
        Map<String,Rule> draft=new LinkedHashMap<>(selected);
        Map<String,String> names=new LinkedHashMap<>();
        selected.forEach((key,rule)->names.put(key,rule.label));
        for(CrossSourceTags.Group g:tags.sorted()){
            if(!g.key.startsWith("category:")&&!g.key.equals("pending"))names.put(g.key,name(g));
        }
        List<String> keys=new ArrayList<>(names.keySet());
        String title=LocalizedText.ui(a,"连续筛选","Keep filters","絞り込みを維持");
        String any=LocalizedText.ui(a,"不限","Any","指定なし");
        String must=LocalizedText.ui(a,"必须有","Require","必須");
        String skip=LocalizedText.ui(a,"排除","Exclude","除外");
        String info=LocalizedText.ui(a,"点击切换 · 翻页保留，跳过待补全作品",
                "Tap to cycle. Applies across pages; skips pending tags.",
                "タップで切替。次ページでも維持し、タグ未取得の作品は除外。");
        int pad=Ui.dp(a,16);
        LinearLayout header=new LinearLayout(a);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(Ui.SURFACE);
        header.setPadding(pad,pad,pad,Ui.dp(a,10));
        TextView heading=Ui.rawText(a,title,18,Ui.TEXT,true);
        header.addView(heading);
        header.addView(Ui.rawText(a,any+" → "+must+" → "+skip,14,Ui.PRIMARY,true));
        header.addView(Ui.rawText(a,info,12,Ui.MUTED,false));

        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return keys.size();}
            public String getItem(int i){return keys.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                String key=getItem(i);
                Rule r=draft.get(key);
                CrossSourceTags.Group g=tags.groups.get(key);
                TextView row=recycled==null?Ui.rawText(a,"",15,Ui.TEXT,false):(TextView)recycled;
                String mode=r==null?any:r.required?must:skip;
                int fill=r==null?Ui.SURFACE:r.required?Ui.PRIMARY_SOFT:Ui.BAD_SOFT;
                row.setText(mode+"    "+names.get(key)+" · "+(g==null?0:g.ids.size()));
                row.setTypeface(Typeface.DEFAULT,r==null?Typeface.NORMAL:Typeface.BOLD);
                row.setTextColor(Ui.readableInk(r==null?Ui.TEXT:r.required?Ui.PRIMARY:Ui.BAD,fill));
                row.setBackground(Ui.pressable(a,fill,0));
                row.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
                row.setMinHeight(Ui.dp(a,48));
                row.setPadding(pad,Ui.dp(a,8),pad,Ui.dp(a,8));
                return row;
            }
        };
        AlertDialog dialog=new AlertDialog.Builder(a,Ui.dark()?android.R.style.Theme_Material_Dialog_Alert:
                android.R.style.Theme_Material_Light_Dialog_Alert)
                .setCustomTitle(header).setAdapter(adapter,null)
                .setNeutralButton(LocalizedText.ui(a,"清空","Clear","クリア"),null)
                .setNegativeButton(LocalizedText.ui(a,"取消","Cancel","取消"),null)
                .setPositiveButton(LocalizedText.ui(a,"应用","Apply","適用"),(d,which)->{
                    if(revision!=opened||a.isFinishing()||a.isDestroyed())return;
                    clear();
                    selected.putAll(draft);
                    onApplied.run();
                }).show();
        Runnable refresh=()->{
            heading.setText(title+(draft.isEmpty()?"":" · "+draft.size()));
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(!draft.isEmpty());
            adapter.notifyDataSetChanged();
        };
        dialog.getListView().setOnItemClickListener((parent,view,i,id)->{
            String key=keys.get(i);
            Rule previous=draft.get(key);
            if(previous!=null&&!previous.required)draft.remove(key);
            else draft.put(key,new Rule(names.get(key),previous==null));
            refresh.run();
        });
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{draft.clear();refresh.run();});
        refresh.run();
    }
}
