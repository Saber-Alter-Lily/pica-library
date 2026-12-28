package com.picalibrary.android;

import android.app.Activity;
import android.view.*;
import android.widget.*;
import java.util.*;

/** A transient index over existing bookmarks. No new database, timestamps or network lookups. */
final class BookmarkIndex extends BaseAdapter {
    static final class Row {
        final String work,title,author;
        final ReadingBookmarkSheet.SearchKey key;
        final PersonalReadingMarks.Bookmark mark;
        Row(String id,String name,String by,PersonalReadingMarks.Bookmark m){
            this(id,name,by,m,"");
        }
        Row(String id,String name,String by,PersonalReadingMarks.Bookmark m,String source){
            work=id;title=name;author=by;mark=m;
            String numericText=java.text.Normalizer.normalize(title+"|"+author+"|"+m.label,java.text.Normalizer.Form.NFKC);
            String text=java.text.Normalizer.normalize(numericText+"|"+m.chapterTitle+"|"+m.source+"|"+source,
                    java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
            key=new ReadingBookmarkSheet.SearchKey(m,text,numericText);
        }
    }
    static List<Row> load(Activity a,ReadingHistoryStore.Snapshot history,UnifiedCatalogStore.Snapshot catalog){
        Map<String,ReadingHistoryStore.Session> sessions=new HashMap<>();
        for(ReadingHistoryStore.Session s:history.sorted())sessions.putIfAbsent(s.comicId,s);
        List<Row> rows=new ArrayList<>();
        for(String id:PersonalReadingMarks.bookmarkedWorks(a)){
            UnifiedCatalogStore.Entry book=catalog.byId.get(id);
            ReadingHistoryStore.Session s=sessions.get(id);
            String title=book!=null?book.title:s!=null?s.title:"";
            String author=book!=null?book.displayAuthor():s!=null?s.author:"";
            if(title==null||title.isEmpty())title=LocalizedText.ui(a,"未命名作品","Untitled","無題");
            for(PersonalReadingMarks.Bookmark m:PersonalReadingMarks.bookmarks(a,id))
                rows.add(new Row(id,title,author==null?"":author,m,ReadingBookmarkSheet.sourceLabel(a,m.source)));
        }
        rows.sort(Comparator.comparing((Row r)->r.title,String.CASE_INSENSITIVE_ORDER).thenComparing(r->r.work));
        return rows;
    }
    private final Activity a;
    private final List<Row> visible=new ArrayList<>();
    BookmarkIndex(Activity activity){a=activity;}
    int filter(List<Row> all,String query){
        visible.clear();
        Set<String> books=new HashSet<>();
        ReadingBookmarkSheet.Search filter=new ReadingBookmarkSheet.Search(query);
        for(Row r:all)if(query.isEmpty()||filter.matches(r.key)){
            books.add(r.work);visible.add(r);
        }
        notifyDataSetChanged();
        return books.size();
    }
    public int getCount(){return visible.size();}
    public Row getItem(int pos){return visible.get(pos);}
    public long getItemId(int pos){return pos;}
    public View getView(int pos,View recycled,ViewGroup parent){
        LinearLayout box=(LinearLayout)recycled;
        if(box==null){
            box=Ui.card(a);
            box.addView(Ui.rawText(a,"",16,Ui.TEXT,true));
            box.addView(Ui.rawText(a,"",13,Ui.MUTED,false));
            box.addView(Ui.rawText(a,"",13,Ui.PRIMARY,false));
            box.setFocusable(true);
        }
        Row r=getItem(pos);
        PersonalReadingMarks.Bookmark m=r.mark;
        String name=m.label.isEmpty()?r.title:m.label;
        String sub=(m.label.isEmpty()?"":r.title)+(r.author.isEmpty()?"":(m.label.isEmpty()?"":" · ")+r.author);
        TextView head=(TextView)box.getChildAt(0),meta=(TextView)box.getChildAt(1);
        head.setText(name);head.setMaxLines(2);meta.setText(sub);meta.setMaxLines(2);
        meta.setVisibility(sub.isEmpty()?View.GONE:View.VISIBLE);
        String chapter=m.order>0?LocalizedText.ui(a,"第 "+m.order+" 章","Chapter "+m.order,"第"+m.order+"章"):m.chapterTitle;
        String page=LocalizedText.ui(a,"第 "+(m.page+1)+" 页","Page "+(m.page+1),(m.page+1)+"ページ");
        String src=ReadingBookmarkSheet.sourceLabel(a,m.source);
        ((TextView)box.getChildAt(2)).setText((chapter.isEmpty()?"":chapter+" · ")+page+" · "+src+"  ›");
        box.setOnClickListener(v->a.startActivity(ReaderActivity.bookmarkIntent(a,r.work,r.title,r.author,m)));
        return box;
    }
}
