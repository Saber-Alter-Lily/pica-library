package com.picalibrary.android;

import android.app.*;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.Executor;

/** Local lookup only: no eligibility, feedback or impression reads from this database. */
final class RecommendationHistory extends SQLiteOpenHelper {
    private static RecommendationHistory instance;
    static synchronized RecommendationHistory get(Context c){
        if(instance==null)instance=new RecommendationHistory(c.getApplicationContext());
        return instance;
    }
    private RecommendationHistory(Context c){super(c,"recommendation-lookup.db",null,1);}
    public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE recent(id TEXT UNIQUE NOT NULL,title TEXT,author TEXT,labels TEXT,ordinal INTEGER,page INTEGER,stamp INTEGER)");
    }
    public void onUpgrade(SQLiteDatabase d,int old,int next){throw new IllegalStateException();}
    void remember(NativeRecommendationStore.Snapshot round,List<NativeRecommendationStore.Item> page,long stamp){
        if(round==null||round.cycleId.isEmpty()||page.isEmpty()||page.size()>12)return;
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            for(NativeRecommendationStore.Item m:page){
                if(m==null||m.comicId==null||m.comicId.isEmpty())continue;
                db.execSQL("INSERT OR IGNORE INTO recent VALUES(?,?,?,?,?,?,?)",new Object[]{
                    m.comicId,m.title,m.author,String.join(" ",m.tags)+" "+String.join(" ",m.categories),
                    round.readerOrdinal,round.batchIndex+1,stamp});
            }
            db.execSQL("DELETE FROM recent WHERE rowid < (SELECT rowid FROM recent ORDER BY rowid DESC LIMIT 1 OFFSET 599)");
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    static final class Row{
        final UnifiedCatalogStore.Entry book;
        final String date,key;
        final int round,page;
        final long stamp;
        Row(Cursor c,java.text.DateFormat fmt){
            this(new UnifiedCatalogStore.Entry(c.getString(0),c.getString(1),c.getString(2)),
                c.getString(3),c.getInt(4),c.getInt(5),c.getLong(6),fmt);
        }
        Row(UnifiedCatalogStore.Entry entry,String labels,int ordinal,int index,long time,java.text.DateFormat fmt){
            book=entry;round=ordinal;page=index;stamp=time;date=fmt.format(new Date(time));
            key=(book.title+" "+book.displayAuthor()+" "+labels+" "+date+" #"+round+" ").toLowerCase(Locale.ROOT);
        }
        boolean matches(String q){
            for(String token:q.trim().toLowerCase(Locale.ROOT).split("\\s+"))
                if(token.startsWith("#")?!token.equals("#"+round):!key.contains(token))return false;
            return true;
        }
    }
    List<Row> recent(){
        List<Row> rows=new ArrayList<>();
        java.text.DateFormat fmt=new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);
        try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM recent ORDER BY stamp DESC,rowid ASC",null)){
            while(c.moveToNext())rows.add(new Row(c,fmt));
        }
        return rows;
    }
    static String label(Context c){return LocalizedText.ui(c,"推荐历史","Past picks","おすすめ履歴");}
    static void show(Activity a,Executor io,UnifiedComicCollectionAdapter.Open open,boolean later){
        show(a,io,open,later,null,null);
    }
    static void showGroup(Activity a,Executor io,UnifiedComicCollectionAdapter.Open open,List<Row> rows,String title){
        show(a,io,open,false,rows,title);
    }
    private static void show(Activity a,Executor io,UnifiedComicCollectionAdapter.Open open,boolean later,List<Row> subset,String heading){
        LinearLayout root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);
        int pad=Ui.dp(a,16);root.setPadding(pad,Ui.dp(a,10),pad,0);
        EditText search=new EditText(a);search.setSingleLine(true);Ui.styleField(search,a);
        search.setHint(later||subset!=null?LocalizedText.ui(a,"搜索书名、作者、标签或日期","Title, author, tag or date","作品・作者・タグ・日付"):LocalizedText.ui(a,"书名、作者、标签、日期或 #轮次","Title, author, tag, date or #round","作品・作者・タグ・日付・#回"));
        root.addView(search);
        TextView status=Ui.rawText(a,"…",12,Ui.MUTED,false);status.setPadding(0,pad/2,0,pad/2);root.addView(status);
        ListView list=new ListView(a);list.setDivider(null);
        root.addView(list,new LinearLayout.LayoutParams(-1,Ui.dp(a,Math.min(390,Math.max(118,a.getResources().getConfiguration().screenHeightDp-260)))));
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(subset!=null?heading:later?ReadLater.label(a):label(a)).setView(root)
            .setNegativeButton(android.R.string.cancel,null).create();
        dialog.show();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        io.execute(()->{
            List<Row> rows;
            try{if(subset!=null)rows=subset;else if(later)rows=ReadLater.rows(a);else{RecommendationPageReceipt.flush();rows=get(a).recent();}}
            catch(Exception err){a.runOnUiThread(()->status.setText(LocalizedText.ui(a,"读取失败，请重新打开","Reopen to retry","再度開いてください")));return;}
            a.runOnUiThread(()->{
                if(!dialog.isShowing()||a.isDestroyed()||a.isFinishing())return;
                List<Row> found=new ArrayList<>();
                BaseAdapter adapter=new BaseAdapter(){
                    public int getCount(){return found.size();}
                    public Row getItem(int i){return found.get(i);}
                    public long getItemId(int i){return i;}
                    public View getView(int i,View old,ViewGroup parent){
                        LinearLayout line=(LinearLayout)old;
                        if(line==null){
                            line=new LinearLayout(a);line.setPadding(0,pad/2,0,pad/2);
                            line.setGravity(Gravity.CENTER_VERTICAL);
                            ImageView cover=new ImageView(a);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                            line.addView(cover,new LinearLayout.LayoutParams(Ui.dp(a,48),Ui.dp(a,68)));
                            LinearLayout copy=new LinearLayout(a);copy.setOrientation(LinearLayout.VERTICAL);copy.setPadding(pad*3/4,0,0,0);
                            line.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
                            TextView title=Ui.rawText(a,"",15,Ui.TEXT,true);title.setMaxLines(2);copy.addView(title);
                            TextView author=Ui.rawText(a,"",13,Ui.MUTED,false);author.setSingleLine(true);copy.addView(author);
                            copy.addView(Ui.rawText(a,"",12,Ui.PRIMARY,false));
                        }
                        Row r=getItem(i);
                        CoverRepository.load(a,(ImageView)line.getChildAt(0),r.book,Ui.PLACEHOLDER);
                        LinearLayout copy=(LinearLayout)line.getChildAt(1);
                        ((TextView)copy.getChildAt(0)).setText(r.book.title);
                        ((TextView)copy.getChildAt(1)).setText(r.book.displayAuthor());
                        ((TextView)copy.getChildAt(2)).setText(later?r.date:r.date+(r.round>0?"  ·  #"+r.round:"")+"  ·  "+LocalizedText.ui(a,"第 "+r.page+" 页","Page "+r.page,r.page+" ページ"));
                        return line;
                    }
                };
                list.setAdapter(adapter);
                list.setOnItemClickListener((v,view,i,id)->open.open(found.get(i).book));
                Runnable filter=()->{
                    String q=search.getText().toString();found.clear();
                    for(Row row:rows)if(row.matches(q))found.add(row);
                    adapter.notifyDataSetChanged();list.setSelection(0);
                    status.setText(rows.isEmpty()?later?LocalizedText.ui(a,"在作品详情的「更多」里加入稍后阅读。","Save a work from More in its details.","作品詳細のその他から追加できます。"):LocalizedText.ui(a,"从现在起，翻过的推荐页会保存在这里。","Pages you view from now on will appear here.","今後表示したおすすめがここに残ります。"):
                        found.isEmpty()?LocalizedText.ui(a,"没有匹配的作品","No matches","該当なし"):
                        (subset!=null?LocalizedText.ui(a,"本组作品","This group","このグループ"):later?LocalizedText.ui(a,"仅本机 · 长按移除","On device · Hold to remove","端末内・長押しで削除"):LocalizedText.ui(a,"本机最近 600 本","Last 600 on this phone","端末内の直近600冊"))+"  ·  "+found.size()+" / "+rows.size());
                };
                search.addTextChangedListener(new android.text.TextWatcher(){
                    public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                    public void onTextChanged(CharSequence s,int start,int before,int count){}
                    public void afterTextChanged(android.text.Editable s){filter.run();}
                });
                if(later){
                    list.setOnItemLongClickListener((parent,child,index,id)->{
                        UnifiedCatalogStore.Entry e=found.get(index).book;
                        new AlertDialog.Builder(a).setTitle(ReadLater.action(a,e.id)).setMessage(e.title)
                            .setPositiveButton(android.R.string.ok,(d,w)->ReadLater.set(a,e,false))
                            .setNegativeButton(android.R.string.cancel,null).show();
                        return true;
                    });
                    android.content.SharedPreferences p=ReadLater.prefs(a);
                    android.content.SharedPreferences.OnSharedPreferenceChangeListener listener=(store,key)->{
                        if(!dialog.isShowing())return;
                        int index=list.getFirstVisiblePosition();
                        int top=list.getChildCount()==0?0:list.getChildAt(0).getTop();
                        rows.clear();rows.addAll(ReadLater.rows(a));filter.run();
                        if(!found.isEmpty())list.setSelectionFromTop(Math.min(index,found.size()-1),top);
                    };
                    p.registerOnSharedPreferenceChangeListener(listener);
                    dialog.setOnDismissListener(d->p.unregisterOnSharedPreferenceChangeListener(listener));
                }
                filter.run();
            });
        });
    }
}
