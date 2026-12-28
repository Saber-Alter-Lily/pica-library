package com.picalibrary.android;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import java.util.Locale;
import java.util.concurrent.*;

/** Completed persistent phone downloads. Active/failed jobs live in TaskCenterActivity. */
public final class DownloadsActivity extends LocaleAwareActivity {
    private static final class DownloadState {
        final PhoneDownloadStore.Snapshot snapshot;
        final long bytes;
        DownloadState(PhoneDownloadStore.Snapshot snapshot,long bytes){this.snapshot=snapshot;this.bytes=bytes;}
    }

    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout content;
    private boolean destroyed;
    private int loadGeneration;

    @Override public void onCreate(Bundle saved){super.onCreate(saved);Ui.applyWindow(this);savedInstanceQuery=saved==null?null:saved.getString("downloadQuery");render();}
    @Override protected void onResume(){super.onResume();loadDownloads();}
    private Button button(String label,android.view.View.OnClickListener action){return Ui.button(this,label,action,false);}

    private void render(){
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Ui.BG);root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(0,i.getSystemWindowInsetTop(),0,i.getSystemWindowInsetBottom());return i;});
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.addView(Ui.button(this,"‹ 返回",v->finish(),true));bar.addView(Ui.text(this,"手机下载",22,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        bar.addView(Ui.button(this,"后台任务",v->startActivity(new Intent(this,TaskCenterActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)),true));root.addView(bar);
        EditText search=new EditText(this);search.setSingleLine(true);Ui.styleField(search,this);
        search.setHint(LocalizedText.ui(this,"搜索已下载的书名或作者","Search downloads by title or author","タイトル・作者で検索"));
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable s){
                query=s.toString();
                if(current!=null){renderList(current);((ScrollView)content.getParent()).scrollTo(0,0);}
            }
        });
        LinearLayout.LayoutParams field=new LinearLayout.LayoutParams(-1,-2);
        field.setMargins(Ui.dp(this,12),Ui.dp(this,6),Ui.dp(this,12),0);root.addView(search,field);
        if(savedInstanceQuery!=null)search.setText(savedInstanceQuery);
        this.searchBox=search;
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(Ui.BG);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(Ui.dp(this,12),Ui.dp(this,6),Ui.dp(this,12),Ui.dp(this,24));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);root.requestApplyInsets();renderLoading();
    }

    private void renderLoading(){
        current=null;
        if(content==null)return;
        content.removeAllViews();
        ProgressBar progress=new ProgressBar(this);content.addView(progress);
        TextView text=Ui.text(this,LocalizedText.ui("正在读取手机下载…"),13,Ui.MUTED,false);text.setPadding(0,Ui.dp(this,8),0,0);content.addView(text);
    }

    private DownloadState readDownloads(){
        PhoneDownloadStore.Snapshot snapshot=PhoneDownloadStore.load(this);
        return new DownloadState(snapshot,PhoneDownloadStore.estimatedBytes(this,snapshot));
    }

    private void loadDownloads(){
        final int generation=++loadGeneration;
        renderLoading();
        worker.submit(()->{
            DownloadState state=readDownloads();
            runOnUiThread(()->{
                if(destroyed||generation!=loadGeneration)return;
                renderList(state);
            });
        });
    }

    private EditText searchBox;
    private DownloadState current;
    private String query="",savedInstanceQuery;
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("downloadQuery",query);}
    static boolean matches(PhoneDownloadStore.Comic comic,String query){
        String needle=query.trim().toLowerCase(Locale.ROOT);
        return needle.isEmpty()||String.valueOf(comic.title).toLowerCase(Locale.ROOT).contains(needle)
            ||String.valueOf(comic.author).toLowerCase(Locale.ROOT).contains(needle);
    }
    private void renderList(DownloadState state){
        current=state;
        if(content==null)return;
        PhoneDownloadStore.Snapshot snapshot=state.snapshot;
        content.removeAllViews();
        TextView summary=Ui.text(this,"",13,Ui.MUTED,false);content.addView(summary);
        int count=0;
        for(PhoneDownloadStore.Comic comic:snapshot.comics.values()){
            if(!matches(comic,query))continue;
            count++;
            LinearLayout card=Ui.card(this);card.addView(Ui.text(this,comic.title,17,Ui.TEXT,true));card.addView(Ui.text(this,comic.author+" · "+comic.chapters.size()+" 章 · "+comic.pages()+" 页",12,Ui.MUTED,false));
            LinearLayout row=new LinearLayout(this);row.setPadding(0,Ui.dp(this,8),0,0);row.addView(button("打开",v->open(comic)),new LinearLayout.LayoutParams(0,-2,1));Ui.gap(row,this,8);row.addView(button(LocalizedText.ui(this,"删除本机下载","Remove download","端末から削除"),v->confirmDelete(comic)),new LinearLayout.LayoutParams(0,-2,1));card.addView(row);content.addView(card);
        }
        int total=snapshot.comics.size();
        summary.setText((count==total?"":count+" / ")+total+LocalizedText.ui(this," 本 · 本机共 "," books · total "," 冊 · 合計 ")+format(state.bytes));
        if(total==0)content.addView(Ui.text(this,LocalizedText.ui(this,"还没有已下载的章节。可在作品详情下载，在后台任务查看进度。","Download chapters from book details. Check progress in Tasks.","作品詳細でダウンロードし、タスクで進捗を確認できます。"),14,Ui.MUTED,false));
        else if(count==0)content.addView(Ui.text(this,LocalizedText.ui(this,"没有匹配的下载，试试其他书名或作者。","No match. Try another title or author.","一致する作品がありません。"),14,Ui.MUTED,false));
        if(!query.isEmpty())content.addView(button(LocalizedText.ui(this,"清除搜索","Clear search","検索をクリア"),v->searchBox.setText("")));
    }

    private void open(PhoneDownloadStore.Comic comic){Intent i=new Intent(this,UnifiedComicDetailActivity.class);i.putExtra("comicId",comic.id);i.putExtra("title",comic.title);i.putExtra("author",comic.author);startActivity(i);}

    private void confirmDelete(PhoneDownloadStore.Comic comic){
        new AlertDialog.Builder(this)
            .setTitle(LocalizedText.ui("删除手机下载？")+"\n"+comic.title)
            .setMessage(LocalizedText.ui("删除手机中的主动下载正文，但不会删除 WebDAV、Desktop、Pica 在线内容或收藏。"))
            .setNegativeButton(LocalizedText.ui("取消"),null)
            .setPositiveButton(LocalizedText.ui("删除"),(d,w)->deleteDownload(comic.id))
            .show();
    }

    private void deleteDownload(String comicId){
        final int generation=++loadGeneration;
        renderLoading();
        worker.submit(()->{
            try{
                PhoneDownloadStore.remove(this,comicId);
                DownloadState state=readDownloads();
                runOnUiThread(()->{
                    if(destroyed||generation!=loadGeneration)return;
                    renderList(state);
                });
            }catch(Exception error){
                runOnUiThread(()->{
                    if(destroyed||generation!=loadGeneration)return;
                    Toast.makeText(this,error.getMessage()==null?LocalizedText.ui("删除失败"):error.getMessage(),Toast.LENGTH_LONG).show();
                    loadDownloads();
                });
            }
        });
    }

    private String format(long value){if(value<1024)return value+" B";if(value<1024L*1024)return String.format(Locale.ROOT,"%.1f KB",value/1024.0);if(value<1024L*1024*1024)return String.format(Locale.ROOT,"%.1f MB",value/1024.0/1024.0);return String.format(Locale.ROOT,"%.2f GB",value/1024.0/1024.0/1024.0);}

    @Override protected void onDestroy(){destroyed=true;loadGeneration++;worker.shutdownNow();super.onDestroy();}
}
