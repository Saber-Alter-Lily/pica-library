package com.picalibrary.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.regex.Pattern;

/** Local chapter chooser. Positions are used for grouping, never for resolving IDs. */
final class ReaderChapterSheet {
    interface Pick { void open(String id); }
    private static final int SIZE=20;
    private static final Pattern NUMBER=Pattern.compile(
            "(?iu)^(?:第\\s*|(?:ch(?:apter)?|ep(?:isode)?)[.\\s]*)?([0-9０-９]+|[零〇一二两三四五六七八九十百千万]+)\\s*(?:章|話|话|回|集|巻|卷)?$");
    static String number(String title){
        if(title==null)return null;
        java.util.regex.Matcher m=NUMBER.matcher(title.trim());
        return m.matches()?m.group(1):null;
    }

    private final Activity a;
    private final Dialog dialog;
    private final List<BridgeClient.ChapterItem> items;
    private final int current;
    private final Pick pick;
    private final LinearLayout rows;
    private final ScrollView scroll;
    private final HorizontalScrollView strip;
    private final LinearLayout tabs;
    private final boolean grid;
    private final Set<String> marked;

    static void show(Activity a,List<BridgeClient.ChapterItem> items,int current,Pick pick,Runnable close){
        show(a,items,current,pick,close,null,null);
    }
    static void show(Activity a,List<BridgeClient.ChapterItem> items,int current,Pick pick,Runnable close,
            PersonalReadingMarks.Bookmark back,Runnable restore){
        show(a,items,current,pick,close,back,restore,Collections.emptySet());
    }
    static void show(Activity a,List<BridgeClient.ChapterItem> items,int current,Pick pick,Runnable close,
            PersonalReadingMarks.Bookmark back,Runnable restore,Set<String> marked){
        if(items.isEmpty()){close.run();return;}
        new ReaderChapterSheet(a,new ArrayList<>(items),current,pick,close,back,restore,marked);
    }
    private int dp(int n){return Ui.dp(a,n);}
    private ReaderChapterSheet(Activity a,List<BridgeClient.ChapterItem> items,int current,Pick pick,Runnable close,
            PersonalReadingMarks.Bookmark back,Runnable restore,Set<String> marked){
        this.marked=marked;
        this.a=a;this.items=items;this.current=current;this.pick=pick;
        boolean simple=true;
        for(BridgeClient.ChapterItem item:items)if(number(item.title)==null){simple=false;break;}
        grid=simple;
        dialog=new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12),dp(8),dp(12),dp(12));
        panel.setBackground(Ui.rounded(ReaderMenu.of(a).surface,TideTheme.active(a)?TideTheme.corners(a):20,a));
        LinearLayout head=new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        String count=current>=0?(current+1)+" / "+items.size():String.valueOf(items.size());
        head.addView(Ui.text(a,LocalizedText.ui(a,"章节","Chapters","チャプター")+"  ·  "+count,18,ReaderMenu.of(a).text,true),
                new LinearLayout.LayoutParams(0,-2,1));
        if(current>=0 && items.size()>SIZE)head.addView(Ui.button(a,
                LocalizedText.ui(a,"定位当前","Current","現在地"),v->select(current/SIZE),true));
        Button closeButton=Ui.button(a,"×",v->dialog.dismiss(),true);
        closeButton.setContentDescription(LocalizedText.ui(a,"关闭目录","Close chapters","閉じる"));
        head.addView(closeButton);
        panel.addView(head);
        if(back!=null&&restore!=null){
            String name=back.chapterTitle==null?"":back.chapterTitle.trim();
            if(name.isEmpty()&&back.order>0)name="#"+back.order;
            int page=back.page+1;
            String caption=LocalizedText.ui(a,"↩ 回到 "+name+" · 第 "+page+" 页",
                    "↩ Back to "+name+" · p. "+page,"↩ "+name+" · "+page+" ページに戻る");
            Button previous=Ui.button(a,caption,v->{dialog.dismiss();restore.run();},true);
            previous.setSingleLine(true);
            previous.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            panel.addView(previous,new LinearLayout.LayoutParams(-1,-2));
        }
        strip=new HorizontalScrollView(a);
        tabs=new LinearLayout(a);
        strip.addView(tabs);
        if(items.size()>SIZE){
            panel.addView(strip);
            for(int i=0;i<items.size();i+=SIZE){
                int group=i/SIZE;
                Button tab=Ui.button(a,(i+1)+"–"+Math.min(i+SIZE,items.size()),v->select(group),true);
                tabs.addView(tab);
            }
        }
        rows=new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll=new ScrollView(a);
        scroll.addView(rows);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        dialog.setContentView(panel);
        dialog.setOnDismissListener(d->close.run());
        select(Math.max(0,current)/SIZE);
        dialog.show();
        Window window=dialog.getWindow();
        if(window!=null){
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(Math.min(dp(520),a.getResources().getDisplayMetrics().widthPixels-dp(24)),-2);
        }
    }
    private void select(int group){
        for(int i=0;i<tabs.getChildCount();i++){
            Button tab=(Button)tabs.getChildAt(i);
            style(tab,i==group);
            if(i==group)strip.post(()->strip.scrollTo(tab.getLeft()-(strip.getWidth()-tab.getWidth())/2,0));
        }
        rows.removeAllViews();
        int start=group*SIZE,end=Math.min(items.size(),start+SIZE);
        LinearLayout row=null;
        int columns=grid?4:1;
        for(int i=start;i<end;i++){
            if((i-start)%columns==0){row=new LinearLayout(a);rows.addView(row);}
            BridgeClient.ChapterItem item=items.get(i);
            boolean here=i==current;
            String title=item.title==null||item.title.trim().isEmpty()?"#"+(i+1):item.title;
            Button cell=Ui.button(a,grid?number(title):title,v->{
                dialog.dismiss();
                if(!here)pick.open(item.id);
            },true);
            style(cell,here);
            cell.setPadding(dp(grid?2:10),dp(6),dp(grid?2:10),dp(6));
            cell.setMinimumHeight(dp(48));cell.setMinHeight(dp(48));
            cell.setGravity(grid?Gravity.CENTER:Gravity.START|Gravity.CENTER_VERTICAL);
            ChapterRibbon.bind(cell,title,marked.contains(item.id));
            row.addView(cell,new LinearLayout.LayoutParams(0,-2,1));
            if(here){
                View line=row;
                scroll.post(()->scroll.scrollTo(0,line.getTop()-(scroll.getHeight()-line.getHeight())/2));
            }
        }
        if(current<start||current>=end)scroll.scrollTo(0,0);
        if(row!=null)while(row.getChildCount()<columns)row.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));
    }
    private void style(Button b,boolean selected){
        b.setSelected(selected);
        b.setTextColor(Ui.readableInk(selected?ReaderMenu.of(a).accent:ReaderMenu.of(a).text,selected?ReaderMenu.of(a).soft:ReaderMenu.of(a).action));
        b.setBackground(new android.graphics.drawable.InsetDrawable(
                Ui.pressable(a,selected?ReaderMenu.of(a).soft:ReaderMenu.of(a).action,TideTheme.active(a)?Math.min(16,Ui.actionRadius(a)):10),dp(2)));
    }
}
