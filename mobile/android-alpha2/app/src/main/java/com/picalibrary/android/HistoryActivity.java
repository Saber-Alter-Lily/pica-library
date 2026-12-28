package com.picalibrary.android;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.*;
import java.util.concurrent.*;

/** Reading-history destination outside bottom navigation. */
public final class HistoryActivity extends LocaleAwareActivity {
    private static final class ComicHistory {
        final String comicId;final List<ReadingHistoryStore.Session> sessions=new ArrayList<>();ReadingHistoryStore.Session latest;
        ComicHistory(String comicId){this.comicId=comicId;}
        RecommendationHistory.Row pick;
        long readStamp;
        List<RecommendationHistory.Row> bundle;
        long stamp(){return pick==null?readStamp:Math.max(readStamp,pick.stamp);}
        LocalDate day(ZoneId zone){return Instant.ofEpochMilli(stamp()).atZone(zone).toLocalDate();}
    }
    private static final class HistoryData {
        final ReadingHistoryStore.Snapshot history;
        final UnifiedCatalogStore.Snapshot catalog;
        List<RecommendationHistory.Row> picks=Collections.emptyList();
        boolean lookupError;
        HistoryData(ReadingHistoryStore.Snapshot history,UnifiedCatalogStore.Snapshot catalog){
            this.history=history;
            this.catalog=catalog;
        }
    }
    private final ExecutorService worker=Executors.newSingleThreadExecutor();private LinearLayout list,filterRow;private TextView status;private ReadingHistoryStore.Range range=ReadingHistoryStore.Range.DAYS_7;private LocalDate exactDate;private boolean destroyed,importing;
    private ReadingHistoryStore.Snapshot historySnapshot;
    private String query="";
    private int scope;
    private TextView scopeTitle;
    private List<RecommendationHistory.Row> picks=Collections.emptyList();
    private boolean lookupError;
    private String[] scopes(){return new String[]{
        LocalizedText.ui(this,"阅读历史","Reading","読書履歴"),
        LocalizedText.ui(this,"我的足迹","Activity","足あと"),
        LocalizedText.ui(this,"推荐历史","Picks","おすすめ履歴"),
        LocalizedText.ui(this,"全部书签","Bookmarks","しおり一覧")};}
    private void chooseScope(){
        new AlertDialog.Builder(this).setSingleChoiceItems(scopes(),scope,(d,i)->{
            d.dismiss();selectScope(i);
        }).show();
    }
    private void addPicks(List<ComicHistory> groups,ZoneId zone){
        if(scope==0)return;
        LocalDate today=LocalDate.now(zone);
        Map<String,ComicHistory> byId=new LinkedHashMap<>();
        for(ComicHistory g:groups)byId.put(g.comicId,g);
        for(RecommendationHistory.Row pick:picks){
            LocalDate day=Instant.ofEpochMilli(pick.stamp).atZone(zone).toLocalDate();
            if(exactDate!=null?!exactDate.equals(day):
                range==ReadingHistoryStore.Range.TODAY&&!day.equals(today)||
                range==ReadingHistoryStore.Range.DAYS_7&&day.isBefore(today.minusDays(6))||
                range==ReadingHistoryStore.Range.DAYS_30&&day.isBefore(today.minusDays(29)))continue;
            if(!query.isEmpty()&&(!pick.matches(query)||scope==1&&query.contains("#")))continue;
            ComicHistory g=byId.computeIfAbsent(pick.book.id,ComicHistory::new);
            g.pick=pick;
        }
        groups.clear();groups.addAll(byId.values());
        groups.sort(Comparator.comparingLong(ComicHistory::stamp).reversed());
    }
    private String pickLabel(RecommendationHistory.Row pick){
        String round=pick.round>0?" #"+pick.round+" · ":" · ";
        return LocalizedText.ui(this,"推荐"+round+"第 "+pick.page+" 页","Pick"+round+"p. "+pick.page,"おすすめ"+round+pick.page+" ページ");
    }
    @Override protected void onRestart(){super.onRestart();loadLocalHistory(false);}
    private void searchHistory(){
        EditText field=new EditText(this);
        field.setSingleLine(true);
        field.setHint(scope==3?LocalizedText.ui(this,"书签名、书名、作者或 87:3","Bookmark, title, author or 87:3","しおり・作品・作者・87:3"):scope==2?LocalizedText.ui(this,"书名、作者、标签或轮次，如 #3","Title, author, tag or round #3","作品名・作者・タグ・回 #3"):LocalizedText.ui(this,"书名、作者或章节，如 #87","Title, author or chapter, e.g. #87","作品名・作者・章（例 #87）"));
        field.setTextSize(15);
        Ui.styleField(field,this);
        field.setText(query);
        field.selectAll();
        AlertDialog dialog=new AlertDialog.Builder(this)
                .setTitle(scopes()[scope])
                .setView(searchFieldContainer(field))
                .setPositiveButton(LocalizedText.ui(this,"查找","Search","検索"),(d,w)->{
                    query=field.getText().toString().trim();
                    renderFilters();renderList();
                })
                .setNegativeButton(android.R.string.cancel,null).create();
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        field.setOnEditorActionListener((v,id,event)->{
            return HomeActivity.handleLibrarySearchAction(id,event,()->{
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            });
        });
        dialog.show();
        field.requestFocus();
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
    private UnifiedCatalogStore.Snapshot catalogSnapshot;
    private ListView viewport;
    private final HistoryAdapter cards=new HistoryAdapter();
    private int pendingScroll,pendingOffset;
    private boolean restorePosition;
    // Activity-local only; a chapter number must never silently become a round number.
    private final Bundle tabs=new Bundle();
    private void rememberTab(){
        Bundle b=new Bundle();
        b.putString("search",query);
        b.putString("range",range.name());
        if(exactDate!=null)b.putLong("date",exactDate.toEpochDay());
        b.putInt("historyPosition",restorePosition?pendingScroll:Math.max(0,viewport.getFirstVisiblePosition()));
        b.putInt("historyOffset",restorePosition?pendingOffset:viewport.getChildCount()==0?0:viewport.getChildAt(0).getTop());
        tabs.putBundle(String.valueOf(scope),b);
    }
    private void readTab(Bundle b){
        query=b.getString("search","");
        range=ReadingHistoryStore.Range.valueOf(b.getString("range",ReadingHistoryStore.Range.DAYS_7.name()));
        exactDate=b.containsKey("date")?LocalDate.ofEpochDay(b.getLong("date")):null;
        pendingScroll=b.getInt("historyPosition",0);
        pendingOffset=b.getInt("historyOffset",0);
        restorePosition=true;
    }
    void selectScope(int next){
        if(next==scope)return;
        rememberTab();
        scope=next;
        scopeTitle.setText(scopes()[scope]+" ▾");
        Bundle state=tabs.getBundle(String.valueOf(scope));
        readTab(state==null?new Bundle():state);
        renderFilters();
        ((HorizontalScrollView)filterRow.getParent()).scrollTo(0,0);
        restorePosition=true;
        renderList();
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);Ui.applyWindow(this);
        if(saved!=null){
            scope=saved.getInt("historyScope",0);
            Bundle states=saved.getBundle("historyTabs");
            if(states!=null)tabs.putAll(states);
            Bundle current=tabs.getBundle(String.valueOf(scope));
            readTab(current==null?saved:current);
        }
        renderShell();loadLocalHistory(true);importLegacySources();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        rememberTab();
        out.putInt("historyScope",scope);
        // Keep the original active-tab saved-state contract across recreation and upgrades.
        out.putAll(tabs.getBundle(String.valueOf(scope)));
        out.putBundle("historyTabs",new Bundle(tabs));
    }
    private LinearLayout searchFieldContainer(EditText field){
        LinearLayout box=new LinearLayout(this);
        box.setPadding(Ui.dp(this,20),Ui.dp(this,12),Ui.dp(this,20),0);
        box.addView(field,new LinearLayout.LayoutParams(-1,-2));
        return box;
    }
    private Button compact(String label,android.view.View.OnClickListener action){return Ui.button(this,label,action,true);}
    private void renderShell(){LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Ui.BG);root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(0,i.getSystemWindowInsetTop(),0,i.getSystemWindowInsetBottom());return i;});LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(Ui.dp(this,8),Ui.dp(this,6),Ui.dp(this,8),Ui.dp(this,4));bar.addView(compact("‹ 返回",v->finish()));scopeTitle=Ui.text(this,scopes()[scope]+" ▾",19,Ui.TEXT,true);
        scopeTitle.setMinHeight(Ui.dp(this,48));scopeTitle.setGravity(Gravity.CENTER_VERTICAL);
        scopeTitle.setOnClickListener(v->chooseScope());bar.addView(scopeTitle,new LinearLayout.LayoutParams(0,-2,1));bar.addView(compact(LocalizedText.ui(this,"搜索","Search","検索"),v->searchHistory()));
        bar.addView(dateButton=compact(LocalizedText.ui(this,"日期","Date","日付"),v->pickDate()));root.addView(bar);HorizontalScrollView scroller=new HorizontalScrollView(this);filterRow=new LinearLayout(this);filterRow.setPadding(Ui.dp(this,12),0,Ui.dp(this,12),Ui.dp(this,2));scroller.addView(filterRow);root.addView(scroller);status=Ui.text(this,"",12,Ui.MUTED,false);status.setPadding(Ui.dp(this,14),Ui.dp(this,4),Ui.dp(this,14),Ui.dp(this,2));root.addView(status);
        viewport=new ListView(this);viewport.setDivider(null);viewport.setDividerHeight(0);
        viewport.setPadding(Ui.dp(this,10),0,Ui.dp(this,10),Ui.dp(this,24));
        viewport.setItemsCanFocus(true);
        list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(this,10),0,Ui.dp(this,10),0);
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
        viewport.setEmptyView(list);viewport.setAdapter(cards);
        setContentView(root);root.requestApplyInsets();renderFilters();}
    private void renderFilters(){if(historySnapshot!=null){restorePosition=false;viewport.setSelection(0);}
        filterRow.removeAllViews();
        dateButton.setVisibility(scope==3?android.view.View.GONE:android.view.View.VISIBLE);
        if(!query.isEmpty()){
            String label=query.matches("#[0-9]+")?query+(scope==2?
                    LocalizedText.ui(this," 轮"," · Round"," 回"):LocalizedText.ui(this," 章"," · Chapter"," 章")):query;
            Button clear=compact("× "+label,v->{query=""; renderFilters();renderList();});
            clear.setSingleLine(true);clear.setMaxWidth(Ui.dp(this,148));
            clear.setEllipsize(android.text.TextUtils.TruncateAt.END);
            filterRow.addView(clear);
        }
        if(scope==3)return;
        addRange("今天",ReadingHistoryStore.Range.TODAY);addRange("7天",ReadingHistoryStore.Range.DAYS_7);addRange("30天",ReadingHistoryStore.Range.DAYS_30);addRange("全部",ReadingHistoryStore.Range.ALL);if(exactDate!=null){Button exact=compact(exactDate.getMonthValue()+"/"+exactDate.getDayOfMonth()+" ✓",v->{exactDate=null;renderFilters();renderList();});filterRow.addView(exact);}}
    private void addRange(String label,ReadingHistoryStore.Range value){String text=label+(exactDate==null&&range==value?" ✓":"");Button b=compact(text,v->{range=value;exactDate=null;renderFilters();renderList();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,0,Ui.dp(this,6),0);filterRow.addView(b,lp);}
    private void pickDate(){LocalDate base=exactDate==null?LocalDate.now():exactDate;new DatePickerDialog(this,(view,y,m,d)->{exactDate=LocalDate.of(y,m+1,d);renderFilters();renderList();},base.getYear(),base.getMonthValue()-1,base.getDayOfMonth()).show();}
    private static long epoch(String stamp){
        try{return Instant.parse(stamp).toEpochMilli();}
        catch(java.time.DateTimeException ignored){return OffsetDateTime.parse(stamp).toInstant().toEpochMilli();}
    }
    private List<ComicHistory> grouped(List<ReadingHistoryStore.Session> rows){LinkedHashMap<String,ComicHistory> map=new LinkedHashMap<>();for(ReadingHistoryStore.Session row:rows){ComicHistory group=map.get(row.comicId);if(group==null){group=new ComicHistory(row.comicId);group.latest=row;group.readStamp=epoch(row.lastReadAt);map.put(row.comicId,group);}group.sessions.add(row);}return new ArrayList<>(map.values());}
    static List<ReadingHistoryStore.Session> recentChapters(List<ReadingHistoryStore.Session> sessions){
        // ReadingHistoryStore.filter supplies newest first. Keep each source's own page.
        Map<List<String>,ReadingHistoryStore.Session> unique=new LinkedHashMap<>();
        for(ReadingHistoryStore.Session row:sessions){
            List<String> key=Arrays.asList(row.sourceKind,row.chapterId,row.chapterId.isEmpty()?row.sessionId:"");
            unique.putIfAbsent(key,row);
        }
        Set<String> live=new HashSet<>();
        for(ReadingHistoryStore.Session row:unique.values())
            if(!row.chapterId.isEmpty()&&!row.legacySnapshot)
                live.add(row.chapterId+"\n"+row.lastPage);
        List<ReadingHistoryStore.Session> result=new ArrayList<>();
        for(ReadingHistoryStore.Session row:unique.values()){
            if(row.legacySnapshot&&"legacy".equals(row.sourceKind)&&live.contains(row.chapterId+"\n"+row.lastPage))continue;
            result.add(row);
        }
        return result;
    }
    private List<ReadingHistoryStore.Session> chapterRows(ComicHistory group){return recentChapters(group.sessions);}
    private String chapterLabel(ReadingHistoryStore.Session row){String title=row.chapterTitle==null?"":row.chapterTitle.trim();if(row.chapterOrder>0){String numbered=LocalizedText.ui(this,"第 "+row.chapterOrder+" 章","Chapter "+row.chapterOrder,"第"+row.chapterOrder+"章");if(title.isEmpty()||"章节".equals(title))return numbered;return ReadingHistoryStore.displayChapter(numbered,title,row.chapterOrder);}return title.isEmpty()?LocalizedText.ui(this,"章节","Chapter","チャプター"):title;}
    private HistoryData readHistoryData(boolean migrateBookmarks){
        if(migrateBookmarks)ReadingHistoryStore.importLocalBookmarksOnce(this);
        HistoryData data=new HistoryData(
            ReadingHistoryStore.load(this),
            UnifiedCatalogStore.load(this)
        );
        try{data.picks=RecommendationHistory.get(this).recent();}
        catch(android.database.SQLException ignored){data.lookupError=true;}
        return data;
    }
    private void loadLocalHistory(boolean migrateBookmarks){
        worker.submit(()->{
            HistoryData data=readHistoryData(migrateBookmarks);
            runOnUiThread(()->{
                if(destroyed)return;
                historySnapshot=data.history;
                catalogSnapshot=data.catalog;
                picks=data.picks;lookupError=data.lookupError;
                invalidateMarks();
                renderList();
            });
        });
    }

    private UnifiedCatalogStore.Entry coverEntry(ReadingHistoryStore.Session row,UnifiedCatalogStore.Snapshot catalog){UnifiedCatalogStore.Entry entry=catalog.byId.get(row.comicId);if(entry!=null)return entry;entry=new UnifiedCatalogStore.Entry(row.comicId,row.title,row.author);entry.providerId=row.providerId;if("desktop".equals(row.sourceKind))entry.desktopCoverPath="/mobile/v1/covers/"+row.comicId;return entry;}
    private final BookmarkIndex markList=new BookmarkIndex(this);
    private Button dateButton;
    private List<BookmarkIndex.Row> markRows;
    private int markGeneration;
    private boolean markLoading;
    private void invalidateMarks(){
        markRows=null;markLoading=false;markGeneration++;
    }
    private void renderMarks(){
        if(markRows==null){
            status.setText(LocalizedText.ui(this,"正在读取书签…","Loading bookmarks…","しおりを読み込み中…"));
            if(markLoading)return;
            markLoading=true;
            int generation=markGeneration;
            ReadingHistoryStore.Snapshot history=historySnapshot;
            UnifiedCatalogStore.Snapshot catalog=catalogSnapshot;
            worker.submit(()->{
                List<BookmarkIndex.Row> rows=BookmarkIndex.load(this,history,catalog);
                runOnUiThread(()->{
                    if(destroyed||generation!=markGeneration)return;
                    markRows=rows;markLoading=false;
                    if(scope==3)renderList();
                });
            });
            return;
        }
        int books=markList.filter(markRows,query),n=markList.getCount();
        if(viewport.getAdapter()!=markList){viewport.setDividerHeight(Ui.dp(this,8));viewport.setAdapter(markList);}
        status.setText(LocalizedText.ui(this,books+" 本漫画 · "+n+" 个书签",books+" titles · "+n+" bookmarks",books+" 作品 · "+n+" 件のしおり"));
        if(n==0){
            LinearLayout empty=Ui.card(this);
            String hint=query.isEmpty()?LocalizedText.ui(this,"阅读时添加书签，就能从这里跳回。","Add a bookmark while reading to return here.","読書中にしおりを追加するとここから戻れます。"):
                    LocalizedText.ui(this,"没有匹配的书签","No matching bookmarks","該当するしおりはありません");
            empty.addView(Ui.text(this,hint,15,Ui.TEXT,false));list.addView(empty);
        }else if(restorePosition){
            viewport.setSelectionFromTop(Math.min(pendingScroll,n-1),pendingOffset);
            restorePosition=false;
        }
    }
    private void renderList(){
        if(list==null)return;
        list.removeAllViews();
        if(historySnapshot==null||catalogSnapshot==null){
            status.setText(LocalizedText.ui(importing?"正在读取并合并阅读历史…":"正在读取阅读历史…"));
            ProgressBar progress=new ProgressBar(this);
            list.addView(progress);
            return;
        }
        if(scope==3){renderMarks();return;}
        if(viewport.getAdapter()!=cards){viewport.setDividerHeight(0);viewport.setAdapter(cards);}
        ZoneId zone=ZoneId.systemDefault();
        List<ReadingHistoryStore.Session> rows=ReadingHistoryStore.filter(historySnapshot,range,exactDate,zone);
        if(!query.isEmpty())rows.removeIf(ReadingHistoryStore.search(query).negate());
        List<ComicHistory> groups=scope==2?new ArrayList<>():grouped(rows);
        addPicks(groups,zone);
        int count=groups.size();
        status.setText((importing?LocalizedText.ui("正在合并旧阅读记录 · "):"")
                +LocalizedText.ui(this,count+" 本漫画",count+(count==1?" comic":" comics"),count+" 作品")
                +(exactDate==null?"":" · "+exactDate));
        cards.zone=zone;
        if(scope!=0&&lookupError)status.append(LocalizedText.ui(this," · 推荐记录不可用"," · Picks unavailable"," · おすすめ履歴を取得できません"));
        cards.date=DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag(LocaleStore.language(this)));
        cards.data=compactPicks(groups,zone);
        cards.notifyDataSetChanged();
        if(groups.isEmpty()){
            LinearLayout empty=Ui.card(this);
            if(!query.isEmpty()){
                empty.addView(Ui.text(this,LocalizedText.ui(this,"当前日期范围内没有匹配作品","No matches in this date range","指定期間に一致する作品はありません"),16,Ui.TEXT,true));
                if(range==ReadingHistoryStore.Range.ALL && exactDate==null){
                    empty.addView(compact(LocalizedText.ui(this,"清除搜索","Clear search","検索をクリア"),v->{query="";renderFilters();renderList();}));
                } else empty.addView(compact(LocalizedText.ui(this,"搜索全部日期","Search all dates","全期間を検索"),v->{
                    exactDate=null;range=ReadingHistoryStore.Range.ALL;renderFilters();renderList();
                }));
                list.addView(empty);return;
            }
            if(scope!=0)empty.addView(Ui.text(this,LocalizedText.ui(this,"所选日期没有足迹","No activity for these dates","この期間の履歴はありません"),16,Ui.TEXT,true));else{
            empty.addView(Ui.text(this,exactDate==null?"这个时间段还没有阅读记录":"当天没有阅读记录",16,Ui.TEXT,true));
            empty.addView(Ui.text(this,"历史会按漫画合并；同一本漫画的章节记录可在卡片内查看。",12,Ui.MUTED,false));
            }
            list.addView(empty);
            return;
        }
        if(restorePosition){
            viewport.setSelectionFromTop(Math.min(pendingScroll,cards.data.size()-1),pendingOffset);
            restorePosition=false;
        }
    }
    private List<ComicHistory> compactPicks(List<ComicHistory> groups,ZoneId zone){
        if(scope!=1||!query.isEmpty())return groups;
        List<ComicHistory> out=new ArrayList<>();
        for(int i=0;i<groups.size();){
            ComicHistory first=groups.get(i++);
            out.add(first);
            if(first.latest!=null||first.pick.round<=0)continue;
            int end=i;
            while(end<groups.size()){
                ComicHistory next=groups.get(end);
                if(next.latest!=null||next.pick.round!=first.pick.round||!next.day(zone).equals(first.day(zone)))break;
                end++;
            }
            if(end-i<2)continue;
            first.bundle=new ArrayList<>();
            first.bundle.add(first.pick);
            while(i<end)first.bundle.add(groups.get(i++).pick);
            first.bundle.sort(Comparator.comparingInt(p->p.page));
        }
        return out;
    }
    private void openPick(UnifiedCatalogStore.Entry b){
        startActivity(new Intent(this,UnifiedComicDetailActivity.class).putExtra("comicId",b.id)
                .putExtra("title",b.title).putExtra("author",b.displayAuthor()));
    }
    private final class RoundCard {
        final LinearLayout root=new LinearLayout(HistoryActivity.this);
        final TextView date,title,subtitle;
        RoundCard(){
            HistoryActivity a=HistoryActivity.this;
            root.setTag(this);root.setOrientation(LinearLayout.VERTICAL);
            date=Ui.text(a,"",14,Ui.MUTED,true);
            date.setPadding(Ui.dp(a,8),Ui.dp(a,12),0,Ui.dp(a,2));root.addView(date);
            LinearLayout box=Ui.card(a);root.addView(box);
            LinearLayout head=new LinearLayout(a);head.setGravity(Gravity.CENTER_VERTICAL);
            title=Ui.rawText(a,"",16,Ui.TEXT,true);
            head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            head.addView(Ui.rawText(a,LocalizedText.ui(a,"查看 ›","View ›","表示 ›"),14,Ui.PRIMARY,true));
            box.addView(head);
            subtitle=Ui.rawText(a,"",12,Ui.MUTED,false);
            subtitle.setPadding(0,Ui.dp(a,5),0,0);box.addView(subtitle);
        }
        void bind(ComicHistory group,String header){
            date.setVisibility(header.isEmpty()?android.view.View.GONE:android.view.View.VISIBLE);
            date.setText(header);
            HistoryActivity a=HistoryActivity.this;
            int r=group.pick.round,n=group.bundle.size();
            Set<Integer> pages=new HashSet<>();
            for(RecommendationHistory.Row p:group.bundle)pages.add(p.page);
            int k=pages.size();
            String label=LocalizedText.ui(a,"第 "+r+" 轮推荐","Round "+r,"おすすめ 第"+r+"回");
            title.setText(label);
            String meta=LocalizedText.ui(a,k+" 页 · "+n+" 本推荐",k+(k==1?" page · ":" pages · ")+n+" picks",k+" ページ · "+n+" 冊");
            subtitle.setText(meta);
            android.view.View box=root.getChildAt(1);
            box.setContentDescription(label+" · "+meta);
            box.setFocusable(true);
            box.setOnClickListener(v->RecommendationHistory.showGroup(a,worker,HistoryActivity.this::openPick,group.bundle,label));
        }
    }
    private final class HistoryAdapter extends BaseAdapter {
        List<ComicHistory> data=Collections.emptyList();
        ZoneId zone;
        DateTimeFormatter date;
        @Override public int getCount(){return data.size();}
        @Override public ComicHistory getItem(int position){return data.get(position);}
        @Override public long getItemId(int position){return position;}
        @Override public int getViewTypeCount(){return 2;}
        @Override public int getItemViewType(int i){return data.get(i).bundle==null?0:1;}
        @Override public android.view.View getView(int index,android.view.View recycled,android.view.ViewGroup parent){
            ComicHistory group=getItem(index);
            LocalDate day=group.day(zone);
            boolean header=index==0||!day.equals(getItem(index-1).day(zone));
            if(group.bundle!=null){
                RoundCard row=recycled==null?new RoundCard():(RoundCard)recycled.getTag();
                row.bind(group,header?date.format(day):"");
                return row.root;
            }
            HistoryCard holder=recycled==null?new HistoryCard():(HistoryCard)recycled.getTag();
            holder.bind(group,header?date.format(day):"",zone);
            return holder.root;
        }
    }
    private final class HistoryCard {
        final LinearLayout root=new LinearLayout(HistoryActivity.this);
        final TextView day,title,legacy,recent,recorded,author,source;
        final ImageView cover;
        final Button chapters;
        final LinearLayout actions;
        final android.view.View extraGap;
        ComicHistory group;
        ZoneId zone;
        HistoryCard(){
            HistoryActivity a=HistoryActivity.this;
            root.setTag(this);root.setOrientation(LinearLayout.VERTICAL);
            day=Ui.text(a,"",14,Ui.MUTED,true);
            day.setPadding(Ui.dp(a,8),Ui.dp(a,12),0,Ui.dp(a,2));root.addView(day);
            LinearLayout card=Ui.card(a);root.addView(card);
            LinearLayout body=new LinearLayout(a);body.setGravity(Gravity.TOP);
            cover=new ImageView(a);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(Ui.dp(a,78),Ui.dp(a,108));
            lp.setMarginEnd(Ui.dp(a,12));body.addView(cover,lp);
            LinearLayout info=new LinearLayout(a);info.setOrientation(LinearLayout.VERTICAL);
            LinearLayout head=new LinearLayout(a);head.setGravity(Gravity.CENTER_VERTICAL);
            title=Ui.text(a,"",16.5f,Ui.TEXT,true);title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            legacy=Ui.pill(a,"旧记录",Ui.ACTION,Ui.MUTED);head.addView(legacy);info.addView(head);
            recent=Ui.rawText(a,"",12.5f,Ui.PRIMARY,false);info.addView(recent);
            recorded=Ui.rawText(a,"",11.5f,Ui.MUTED,false);info.addView(recorded);
            author=Ui.text(a,"",12,Ui.MUTED,false);info.addView(author);
            source=Ui.text(a,"",11,Ui.MUTED,false);info.addView(source);
            body.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            body.setOnClickListener(v->{if(group.latest!=null)openDetail(group.latest);else openPick(group.pick.book);});body.setFocusable(true);card.addView(body);
            actions=new LinearLayout(a);actions.setPadding(0,Ui.dp(a,7),0,0);
            chapters=compact("章节记录",v->showChapters(group,zone));
            actions.addView(chapters,new LinearLayout.LayoutParams(0,-2,1));
            extraGap=new android.view.View(a);actions.addView(extraGap,new LinearLayout.LayoutParams(Ui.dp(a,6),1));
            Button resume=compact("继续阅读",v->continueReading(group.latest));
            resume.setBackground(Ui.pressable(a,Ui.PRIMARY,Ui.actionRadius(a)));
            resume.setTextColor(Ui.onPrimary());
            actions.addView(resume,new LinearLayout.LayoutParams(0,-2,1.45f));
            card.addView(actions);
        }
        void bind(ComicHistory next,String header,ZoneId zone){
            group=next;this.zone=zone;
            ReadingHistoryStore.Session row=group.latest;
            actions.setVisibility(row==null?android.view.View.GONE:android.view.View.VISIBLE);
            if(row==null){
                RecommendationHistory.Row p=group.pick;
                show(day,header);title.setText(p.book.title);show(author,p.book.displayAuthor());
                legacy.setVisibility(android.view.View.GONE);show(recorded,"");recent.setText(pickLabel(p));
                show(source,ReadingHistoryStore.timeLabel(Instant.ofEpochMilli(p.stamp).toString(),zone));
                ((android.view.View)cover.getParent()).setContentDescription(p.book.title+" · "+pickLabel(p));
                CoverRepository.load(HistoryActivity.this,cover,catalogSnapshot.byId.getOrDefault(p.book.id,p.book),Ui.PLACEHOLDER);
                return;
            }
            List<ReadingHistoryStore.Session> positions=chapterRows(group);
            if("legacy".equals(row.sourceKind)&&row.legacySnapshot&&!positions.contains(row)){
                group.latest=positions.get(0);
                row=group.latest;
            }
            int n=positions.size();
            show(day,header);
            String time=ReadingHistoryStore.timeLabel(row.lastReadAt,zone);
            title.setText(row.title);
            ((android.view.View)cover.getParent()).setContentDescription(row.title+LocalizedText.ui(HistoryActivity.this," · 详情"," · Details"," · 詳細"));
            legacy.setVisibility(row.legacySnapshot?android.view.View.VISIBLE:android.view.View.GONE);
            String label=chapterLabel(row);
            String prefix=query.isEmpty()?LocalizedText.ui(HistoryActivity.this,"最近：","Latest: ","最近：")
                :LocalizedText.ui(HistoryActivity.this,"匹配：","Match: ","一致：");
            recent.setText(prefix+label+" · "+LocalizedText.ui(HistoryActivity.this,"第 "+(row.lastPage+1)+" 页",
                "Page "+(row.lastPage+1),(row.lastPage+1)+"ページ"));
            show(recorded,n<=1?"":LocalizedText.ui(HistoryActivity.this,"已记录 "+n+" 个章节","Recorded "+n+" chapters",n+"チャプターを記録"));
            show(author,row.author);String origin=sourceLabel(row);
            show(source,(group.pick!=null?ReadingHistoryStore.localDay(row.lastReadAt,zone)+" ":"")+time+(origin.isEmpty()||time.isEmpty()?"":" · ")+origin+(group.pick==null?"":"\n"+group.pick.date+" · "+pickLabel(group.pick)));
            chapters.setVisibility(n>1?android.view.View.VISIBLE:android.view.View.GONE);extraGap.setVisibility(n>1?android.view.View.VISIBLE:android.view.View.GONE);
            CoverRepository.load(HistoryActivity.this,cover,coverEntry(row,catalogSnapshot),Ui.PLACEHOLDER);
        }
        void show(TextView label,String value){
            label.setText(value);label.setVisibility(value.isEmpty()?android.view.View.GONE:android.view.View.VISIBLE);
        }
    }
    private void showChapters(ComicHistory group,ZoneId zone){
        List<ReadingHistoryStore.Session> chapters=chapterRows(group);
        LocalDate today=LocalDate.now(zone);
        AlertDialog dialog=new AlertDialog.Builder(this).setNegativeButton(LocalizedText.ui("关闭"),null).create();
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Ui.SURFACE);
        TextView heading=Ui.text(this,group.latest.title,18,Ui.TEXT,true);
        heading.setMaxLines(2);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.setPadding(Ui.dp(this,16),Ui.dp(this,14),Ui.dp(this,16),0);
        panel.addView(heading);
        TextView caption=Ui.text(this,LocalizedText.ui(this,"章节记录 · 最近阅读在前","Chapters · Recent first","章の履歴 · 新しい順"),13,Ui.MUTED,false);
        caption.setPadding(Ui.dp(this,16),Ui.dp(this,5),Ui.dp(this,16),Ui.dp(this,8));
        panel.addView(caption);
        ListView records=new ListView(this);
        records.setDividerHeight(0);
        records.setAdapter(new ArrayAdapter<ReadingHistoryStore.Session>(this,android.R.layout.simple_list_item_1,chapters){
            @Override public android.view.View getView(int index,android.view.View recycled,android.view.ViewGroup parent){
                LinearLayout line=(LinearLayout)recycled;
                if(line==null){
                    line=new LinearLayout(HistoryActivity.this);line.setOrientation(LinearLayout.VERTICAL);
                    int side=Ui.dp(HistoryActivity.this,16),space=Ui.dp(HistoryActivity.this,10);
                    line.setPadding(side,space,side,space);
                    line.addView(Ui.text(HistoryActivity.this,"",15,Ui.TEXT,true));
                    line.addView(Ui.text(HistoryActivity.this,"",12,Ui.MUTED,false));
                }
                ReadingHistoryStore.Session row=getItem(index);
                LocalDate day=ReadingHistoryStore.localDay(row.lastReadAt,zone);
                String stamp=day==null?"":day.equals(today)?LocalizedText.ui(HistoryActivity.this,"今天","Today","今日"):day.toString();
                String source=sourceLabel(row);
                String position=LocalizedText.ui(HistoryActivity.this,"第 "+(row.lastPage+1)+" 页","Page "+(row.lastPage+1),(row.lastPage+1)+" ページ");
                TextView name=(TextView)line.getChildAt(0);
                name.setText(chapterLabel(row)+" · "+position);
                name.setTextColor(index==0?Ui.PRIMARY:Ui.TEXT);
                ((TextView)line.getChildAt(1)).setText(stamp+" "+ReadingHistoryStore.timeLabel(row.lastReadAt,zone)+(source.isEmpty()?"":" · "+source));
                return line;
            }
        });
        records.setOnItemClickListener((p,v,i,id)->{dialog.dismiss();continueReading(chapters.get(i));});
        panel.addView(records,new LinearLayout.LayoutParams(-1,-2));
        dialog.setView(panel);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Ui.PRIMARY);
        dialog.getWindow().setBackgroundDrawable(Ui.rounded(Ui.SURFACE,18,this));
    }
    private String sourceLabel(ReadingHistoryStore.Session row){String source="jm".equals(row.sourceKind)?"JM":"phone".equals(row.sourceKind)?LocalizedText.ui(this,"手机","Phone","スマートフォン"):"desktop".equals(row.sourceKind)?LocalizedText.ui(this,"电脑","Desktop","Desktop"):"remote".equals(row.sourceKind)?"WebDAV":"pica".equals(row.sourceKind)?"Pica":"eh".equals(row.sourceKind)?"E-H":"";if(row.legacySnapshot){String legacy=LocalizedText.ui(this,"旧版最后进度快照","Legacy last-progress snapshot","旧版の最終進捗スナップショット");return source.isEmpty()?legacy:source+" · "+legacy;}return source;}
    private void openDetail(ReadingHistoryStore.Session row){Intent i=new Intent(this,UnifiedComicDetailActivity.class);i.putExtra("comicId",row.comicId);i.putExtra("title",row.title);i.putExtra("author",row.author);startActivity(i);}
    static Intent historyIntent(Context context,ReadingHistoryStore.Session row){
        return new Intent(context,ReaderActivity.class).putExtra("comicId",row.comicId)
            .putExtra("title",row.title).putExtra("author",row.author)
            .putExtra("episodeId",row.chapterId).putExtra("source",row.sourceKind)
            .putExtra("detailExactChapter",true).putExtra("detailStartPage",row.lastPage)
            .putExtra("exactBookmarkPage",true).putExtra("historyResume",true);
    }
    private void continueReading(ReadingHistoryStore.Session row){
        if(!resumeSupported(row)){
            Toast.makeText(this,LocalizedText.ui(this,"原章节暂不可用，请在详情选择可读版本","Original chapter unavailable. Choose a copy in details.","元の章を開けません。詳細で別の版を選択してください"),Toast.LENGTH_LONG).show();
            openDetail(row);return;
        }
        startActivity(historyIntent(this,row));
    }
    static boolean indexedPosition(PhoneDownloadStore.Comic comic,ReadingHistoryStore.Session row){
        if(comic==null||!comic.id.equals(row.comicId)||row.lastPage<0)return false;
        for(PhoneDownloadStore.Chapter chapter:comic.chapters)
            if(chapter.id.equals(row.chapterId))return row.lastPage<chapter.pages.size();
        return false;
    }
    private boolean resumeSupported(ReadingHistoryStore.Session row){if(row.lastPage<0||row.chapterId.isEmpty())return false;if(JmNative.isComic(row.comicId)||"jm".equals(row.sourceKind))return "jm".equals(row.sourceKind)&&JmNative.isComic(row.comicId)&&JmNative.isChapter(row.chapterId);
        if("phone".equals(row.sourceKind))return indexedPosition(PhoneDownloadStore.comic(this,row.comicId),row);
        if("remote".equals(row.sourceKind))return RemoteConfigStore.load(this).configured();if("desktop".equals(row.sourceKind))return BridgeStore.paired(this);if("pica".equals(row.sourceKind))return PicaClient.available(this);if("eh".equals(row.sourceKind))return EhClient.isEhId(row.comicId);return false;}
    private void importLegacySources(){
        if(importing)return;
        importing=true;
        renderList();
        worker.submit(()->{
            ArrayList<ReadingHistoryStore.Legacy> rows=new ArrayList<>();
            UnifiedCatalogStore.Snapshot catalog=UnifiedCatalogStore.load(this);
            if(RemoteConfigStore.load(this).configured())try{
                for(RemoteLibraryClient.ReadingEntry e:new RemoteLibraryClient(this).readingEntries()){
                    UnifiedCatalogStore.Entry c=catalog.byId.get(e.comicId);
                    String title=!e.comicTitle.isEmpty()?e.comicTitle:c==null?"漫画":c.title;
                    String author=!e.author.isEmpty()?e.author:c==null?"未知作者":c.displayAuthor();
                    String provider=c==null?(EhClient.isEhId(e.comicId)?"eh":""):c.providerId;
                    rows.add(new ReadingHistoryStore.Legacy("webdav",e.comicId,e.episodeId,title,author,e.episodeTitle,e.episodeOrder,provider,"remote",e.pageIndex,e.updatedAt,e.deviceId));
                }
            }catch(Exception ignored){}
            if(BridgeStore.paired(this))try{
                for(BridgeClient.RecentItem r:BridgeClient.recent(this,200)){
                    UnifiedCatalogStore.Entry c=catalog.byId.get(r.comic.id);
                    String provider=c==null?(EhClient.isEhId(r.comic.id)?"eh":"pica"):c.providerId;
                    rows.add(new ReadingHistoryStore.Legacy("desktop",r.comic.id,r.episodeId,r.comic.title,r.comic.author,r.episodeTitle,r.episodeOrder,provider,"desktop",r.pageIndex,r.updatedAt,"desktop"));
                    CoverRepository.prefetchDesktop(this,r.comic.id,r.comic.coverPath);
                }
            }catch(Exception ignored){}
            ReadingHistoryStore.importLegacy(this,rows);
            HistoryData data=readHistoryData(false);
            runOnUiThread(()->{
                if(destroyed)return;
                historySnapshot=data.history;
                catalogSnapshot=data.catalog;
                picks=data.picks;lookupError=data.lookupError;
                importing=false;
                invalidateMarks();
                renderList();
            });
        });
    }
    @Override protected void onDestroy(){destroyed=true;worker.shutdownNow();super.onDestroy();}
}
