package com.picalibrary.android;

import android.os.Bundle;
import java.util.ArrayList;
import com.picalibrary.android.PersonalReadingMarks.Bookmark;

/** Temporary navigation only. Never stored as user bookmarks or synced to a provider. */
final class ReaderJumpTrail {
    private static final int LIMIT=12;
    private final ArrayList<Bookmark> points=new ArrayList<>();
    private Bookmark pending;

    void beginReturn(Bookmark target){pending=target;}

    void loaded(String source,String chapter,int page){
        if(pending!=null&&pending.at(source,chapter,page))arrived(pending);
        pending=null;
    }

    void remember(Bookmark p){
        if(p==null||p.page<0||p.chapter.isEmpty())return;
        if(!points.isEmpty()&&points.get(points.size()-1).at(p.source,p.chapter,p.page))return;
        if(points.size()==LIMIT){
            // Retain the last departure from each chapter before evicting a cross-chapter jump.
            int discard=0;
            for(int i=0;i<points.size();i++){
                Bookmark earlier=points.get(i),later=i+1<points.size()?points.get(i+1):p;
                if(earlier.source.equals(later.source)&&earlier.chapter.equals(later.chapter)){
                    discard=i;break;
                }
            }
            points.remove(discard);
        }
        points.add(p);
    }

    Bookmark previous(String source,String chapter,int page){
        for(int i=points.size()-1;i>=0;i--){
            Bookmark p=points.get(i);
            if(p.source.equals(source)&&!p.at(source,chapter,page))return p;
        }
        return null;
    }

    Bookmark previousChapter(String source,String current,java.util.function.Predicate<String> available){
        for(int i=points.size()-1;i>=0;i--){
            Bookmark point=points.get(i);
            if(point.source.equals(source)&&!point.chapter.equals(current)&&available.test(point.chapter))return point;
        }
        return null;
    }

    void arrived(Bookmark target){
        int at=points.lastIndexOf(target);
        if(at>=0)points.subList(at,points.size()).clear();
    }

    void save(Bundle out){
        ArrayList<Bundle> state=new ArrayList<>();
        for(Bookmark p:points){
            Bundle b=new Bundle();
            b.putString("s",p.source);b.putString("c",p.chapter);b.putInt("p",p.page);
            b.putString("t",p.chapterTitle.length()>120?p.chapterTitle.substring(0,120):p.chapterTitle);
            b.putInt("o",p.order);state.add(b);
        }
        out.putParcelableArrayList("readerJumpTrail",state);
        out.putInt("returnPoint",points.lastIndexOf(pending));
    }

    void restore(Bundle state,String source){
        if(state==null)return;
        ArrayList<Bundle> rows=state.getParcelableArrayList("readerJumpTrail");
        if(rows==null)return;
        int selected=state.getInt("returnPoint",-1);
        for(int i=0;i<rows.size();i++){
            Bundle b=rows.get(i);
            if(b==null||!source.equals(b.getString("s")))continue;
            Bookmark point=new Bookmark("",source,b.getString("c",""),b.getString("t",""),
                    b.getInt("o"),b.getInt("p",-1),"");
            remember(point);
            if(i==selected)pending=point;
        }
    }
}
