package com.picalibrary.android;

import android.app.*;
import android.content.Context;
import android.view.View;
import android.widget.*;
import androidx.recyclerview.widget.*;
import java.util.*;
import java.util.concurrent.Executor;

final class OldFavorites {
    static String title(Context c){return LocalizedText.ui(c,"翻翻旧藏","Rediscover favorites","お気に入りを再発見");}

    static Set<String> opened(Context c){
        Set<String> ids=new HashSet<>(PersonalReadingMarks.seenWorks(c));
        for(ReadingHistoryStore.Session s:ReadingHistoryStore.load(c).byId.values())ids.add(s.comicId);
        for(Object raw:c.getSharedPreferences("reader-bookmarks-v1",0).getAll().values()){
            if(raw instanceof String)try{ids.add(new org.json.JSONObject((String)raw).optString("comic",""));}
            catch(org.json.JSONException ignored){}
        }
        return ids;
    }

    static List<UnifiedCatalogStore.Entry> deck(List<UnifiedCatalogStore.Entry> input,Set<String> opened,Random random){
        Set<String> used=new HashSet<>(opened);
        List<UnifiedCatalogStore.Entry> result=new ArrayList<>();
        for(UnifiedCatalogStore.Entry e:input)
            if(e.favorite&&!e.id.isEmpty()&&used.add(e.id))result.add(e);
        result.sort((a,b)->Integer.compare(b.favoriteRank,a.favoriteRank));
        int known=result.size();
        while(known>0&&result.get(known-1).favoriteRank<0)known--;
        for(int i=0;i<known;i+=30)Collections.shuffle(result.subList(i,Math.min(i+30,known)),random);
        Collections.shuffle(result.subList(known,result.size()),random);
        return result;
    }

    static final class Pages {
        final int size;
        int start;
        Pages(int size){this.size=size;}
        int end(){return Math.min(start+6,size);}
        boolean previous(){if(start==0)return false;start-=6;return true;}
        boolean next(){if(end()>=size)return false;start+=6;return true;}
    }

    private AlertDialog dialog;
    private Runnable refresh;
    void resume(){if(refresh!=null&&dialog!=null&&dialog.isShowing())refresh.run();}
    void close(){if(dialog!=null)dialog.dismiss();refresh=null;dialog=null;}

    static OldFavorites show(Activity a,Executor io,List<UnifiedCatalogStore.Entry> books,UnifiedComicCollectionAdapter.Open open){
        OldFavorites session=new OldFavorites();
        LinearLayout root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);
        int pad=Ui.dp(a,12);root.setPadding(pad,pad,pad,0);
        TextView status=Ui.rawText(a,"…",13,Ui.MUTED,false);
        status.setPadding(pad/2,0,pad/2,pad/2);root.addView(status);
        RecyclerView grid=new RecyclerView(a);
        boolean wide=a.getResources().getConfiguration().screenHeightDp<500;
        grid.setLayoutManager(new GridLayoutManager(a,wide?2:3));
        grid.setItemAnimator(null);
        root.addView(grid,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(title(a)).setView(root)
            .setNegativeButton(android.R.string.cancel,null)
            .setNeutralButton(LocalizedText.ui(a,"上一组","Previous","前へ"),null)
            .setPositiveButton(LocalizedText.ui(a,"换一组","Next six","次へ"),null).create();
        session.dialog=dialog;
        dialog.setOnDismissListener(d->{session.refresh=null;session.dialog=null;});
        dialog.show();
        Button prev=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        prev.setVisibility(View.GONE);
        Button next=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        next.setVisibility(View.GONE);
        io.execute(()->{
            List<UnifiedCatalogStore.Entry> rows=deck(books,opened(a),new Random());
            a.runOnUiThread(()->{
                if(!dialog.isShowing()||a.isFinishing()||a.isDestroyed())return;
                if(rows.isEmpty()){
                    status.setText(LocalizedText.ui(a,"当前范围没有未读收藏，试试放宽筛选","No unread favorites. Try fewer filters.","未読がありません。条件を変えてください"));
                    return;
                }
                UnifiedComicCollectionAdapter adapter=new UnifiedComicCollectionAdapter(a,wide?3:5,Collections.emptyList(),open);
                grid.setAdapter(adapter);
                Pages pages=new Pages(rows.size());
                Set<String> read=new HashSet<>();
                adapter.setCardOverlay((holder,book)->{
                    boolean seen=PersonalReadingMarks.seen(a,book.id);
                    boolean hasRecord=read.contains(book.id);
                    holder.author.setVisibility(seen||hasRecord?View.GONE:View.VISIBLE);
                    holder.seen.setText(seen?ReadingStatusBadge.label(a):LocalizedText.ui(a,"有记录","Opened","履歴あり"));
                    holder.seen.setVisibility(seen||hasRecord?View.VISIBLE:View.GONE);
                });
                session.refresh=()->io.execute(()->{
                    Set<String> now=opened(a);
                    a.runOnUiThread(()->{
                        if(!dialog.isShowing()||a.isFinishing()||a.isDestroyed())return;
                        read.clear();read.addAll(now);
                        adapter.notifyItemRangeChanged(0,adapter.getItemCount());
                    });
                });
                Runnable render=()->{
                    adapter.replace(rows.subList(pages.start,pages.end()));grid.scrollToPosition(0);
                    status.setText(LocalizedText.ui(a,"本次回顾","This visit","今回")+"  ·  "+(pages.start+1)+"–"+pages.end()+" / "+rows.size());
                    prev.setVisibility(pages.start>0?View.VISIBLE:View.GONE);
                    next.setVisibility(pages.end()<rows.size()?View.VISIBLE:View.GONE);
                };
                prev.setOnClickListener(v->{if(pages.previous())render.run();});
                next.setOnClickListener(v->{if(pages.next())render.run();});
                render.run();
            });
        });
        return session;
    }
}
