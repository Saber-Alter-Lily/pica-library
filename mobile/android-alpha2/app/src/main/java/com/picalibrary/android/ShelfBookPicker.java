package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.*;
import java.util.*;

final class ShelfBookPicker {
    interface Save { void add(List<UnifiedCatalogStore.Entry> entries); }

    static List<UnifiedCatalogStore.Entry> available(ShelfStore.Shelf target,List<UnifiedCatalogStore.Entry> catalog){
        Set<String> present=new HashSet<>();
        for(ShelfStore.Item item:target.activeItems())present.add(item.comicId);
        List<UnifiedCatalogStore.Entry> out=new ArrayList<>();
        for(UnifiedCatalogStore.Entry entry:catalog)
            if(entry.favorite&&present.add(entry.id))out.add(entry);
        return out;
    }

    static void show(Activity a,ShelfStore.Shelf target,Save save){
        List<UnifiedCatalogStore.Entry> options=available(target,UnifiedCatalogStore.load(a).entries());
        if(options.isEmpty()){
            Toast.makeText(a,LocalizedText.ui(a,"书库里没有可添加的新作品","No more library books to add","追加できる作品がありません"),Toast.LENGTH_SHORT).show();
            return;
        }
        showChoices(a,target.name,options,save);
    }

    static void showChoices(Activity a,String name,List<UnifiedCatalogStore.Entry> options,Save save){
        LinearLayout panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(a,16),Ui.dp(a,8),Ui.dp(a,16),0);
        EditText search=new EditText(a);search.setSingleLine(true);Ui.styleField(search,a);
        search.setHint(LocalizedText.ui(a,"搜索书名或作者","Title or author","タイトル・作者"));
        panel.addView(search);
        TextView empty=Ui.text(a,LocalizedText.ui(a,"没有匹配的作品","No matches","該当なし"),14,Ui.MUTED,false);
        panel.addView(empty);
        ListView list=new ListView(a){
            @Override protected void onMeasure(int width,int height){
                int limit=Math.min(Ui.dp(a,320),a.getResources().getDisplayMetrics().heightPixels/2);
                if(MeasureSpec.getMode(height)!=MeasureSpec.UNSPECIFIED)limit=Math.min(limit,MeasureSpec.getSize(height));
                super.onMeasure(width,MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST));
            }
        };list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        panel.addView(list,new LinearLayout.LayoutParams(-1,-2));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(a,android.R.layout.simple_list_item_multiple_choice);
        list.setAdapter(adapter);
        List<UnifiedCatalogStore.Entry> visible=new ArrayList<>();
        Map<String,UnifiedCatalogStore.Entry> chosen=new LinkedHashMap<>();
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(LocalizedText.ui(a,"加入 · ","Add to ","追加 · ")+name)
            .setView(panel).setNegativeButton(LocalizedText.ui("取消"),null)
            .setPositiveButton(LocalizedText.ui(a,"加入","Add","追加"),null).create();
        Runnable update=()->{
            Button button=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            button.setEnabled(!chosen.isEmpty());
            button.setText(LocalizedText.ui(a,"加入","Add","追加")+" · "+chosen.size());
        };
        Runnable filter=()->{
            String needle=search.getText().toString().trim().toLowerCase(Locale.ROOT);
            visible.clear();list.clearChoices();
            List<String> labels=new ArrayList<>();
            for(UnifiedCatalogStore.Entry book:options){
                String label=book.title+" · "+book.displayAuthor();
                if(!label.toLowerCase(Locale.ROOT).contains(needle))continue;
                visible.add(book);labels.add(label);
            }
            adapter.setNotifyOnChange(false);adapter.clear();adapter.addAll(labels);adapter.notifyDataSetChanged();
            for(int i=0;i<visible.size();i++)if(chosen.containsKey(visible.get(i).id))list.setItemChecked(i,true);
            list.setSelection(0);
            empty.setVisibility(visible.isEmpty()?View.VISIBLE:View.GONE);
        };
        list.setOnItemClickListener((parent,v,index,id)->{
            UnifiedCatalogStore.Entry book=visible.get(index);
            if(list.isItemChecked(index))chosen.put(book.id,book);else chosen.remove(book.id);
            update.run();
        });
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int x,int y,int z){}
            public void onTextChanged(CharSequence s,int x,int y,int z){}
            public void afterTextChanged(android.text.Editable s){filter.run();}
        });
        dialog.show();filter.run();update.run();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(chosen.isEmpty())return;
            try{save.add(new ArrayList<>(chosen.values()));dialog.dismiss();}
            catch(IllegalStateException|IllegalArgumentException e){Toast.makeText(a,e.getMessage(),Toast.LENGTH_LONG).show();}
        });
    }
}
