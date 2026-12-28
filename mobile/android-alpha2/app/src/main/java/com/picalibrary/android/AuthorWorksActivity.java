package com.picalibrary.android;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.*;
import java.util.concurrent.*;

/** Creator works over provider bindings. Core retrieval is Pica + E-H; ExH is optional. */
public final class AuthorWorksActivity extends LocaleAwareActivity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService onlineWorker = Executors.newSingleThreadExecutor();
    private final Map<String, Button> filters = new LinkedHashMap<>();
    private String conceptId = "", sourceMode = "all";
    private TextView heading, status;
    private Button refresh;
    private EditText query;
    private Button find;
    private boolean searching;
    private String queryText="", baseStatus="", updateStatus="";
    private String resultSummary="";
    private final WorkRevision rendered=new WorkRevision();

    // Only data and scope affect ordering. Progress text must not trigger another sort.
    static final class WorkRevision {
        private long catalog=-1,marks=-1;
        private String mode;
        private boolean newOnly,exh;
        boolean changed(long seq,long revision,String source,boolean unread,boolean allowed){
            if(seq==catalog&&revision==marks&&source.equals(mode)&&unread==newOnly&&allowed==exh)return false;
            catalog=seq;marks=revision;mode=source;newOnly=unread;exh=allowed;
            return true;
        }
    }
    private List<UnifiedCatalogStore.Entry> searchable=Collections.emptyList();
    private List<UnifiedCatalogStore.Entry> filteredOut=Collections.emptyList();
    private Button revealMatches;
    private Set<String> searchableMarks=Collections.emptySet();
    private Bundle beforeSearch, pendingScroll;
    private Button freshToggle, more;
    private boolean freshOnly,appending,appendFailed;
    private String picaKey="";
    private RecyclerView list;
    private UnifiedComicCollectionAdapter adapter;
    private boolean refreshing, loadingLocal, refreshFailed, refreshQueued, showRefresh;
    private final Runnable delayedRefresh=()->{
        if(!this.destroyed&&refreshing){showRefresh=true;renderWorks();}
    };
    private volatile boolean destroyed;
    private int generation;
    private AuthorWorksCache.Snapshot local;
    private AuthorConceptStore.Concept concept;
    private List<UnifiedCatalogStore.Entry> shown = Collections.emptyList();
    private Set<String> shownSeen = Collections.emptySet();

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.applyWindow(this);
        conceptId = safe(getIntent().getStringExtra("authorConceptId"));
        if (saved != null) sourceMode = saved.getString("authorSource", "all");
        freshOnly=saved!=null&&saved.getBoolean("freshOnly",false);
        searching=saved!=null&&saved.getBoolean("finding");
        if(searching)queryText=saved.getString("query","");
        if(saved!=null){pendingScroll=saved.getBundle("authorScroll");beforeSearch=saved.getBundle("originalScroll");}
        if ("exh".equals(sourceMode) && !EhCapabilityStore.load(this).available()) sourceMode = "all";
        renderShell();
        useSnapshot(AuthorWorksCache.peek(this));
        loadLocalState(true);
    }

    @Override protected void onRestart() {
        super.onRestart();
        loadLocalState(false);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("authorSource", sourceMode);
        state.putBundle("authorScroll", pendingScroll!=null?pendingScroll:capturePosition());
        state.putBundle("originalScroll",beforeSearch);
        state.putBoolean("freshOnly",freshOnly);
        state.putBoolean("finding",searching);
        if(searching)state.putString("query",queryText);
        super.onSaveInstanceState(state);
    }

    private String word(String zh, String en, String ja) {
        return LocalizedText.ui(this, zh, en, ja);
    }

    private Button compact(String label, android.view.View.OnClickListener action) {
        return Ui.button(this, label, action, true);
    }

    private void renderShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(0, i.getSystemWindowInsetTop(), 0, i.getSystemWindowInsetBottom());
            return i;
        });
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this,8),Ui.dp(this,6),Ui.dp(this,8),Ui.dp(this,4));
        bar.addView(compact("‹ 返回", v -> leave()));
        String title = safe(getIntent().getStringExtra("authorName"));
        heading = Ui.text(this, title.isEmpty() ? word("作者作品","Author works","作者の作品") : title, 21, Ui.TEXT, true);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.setPadding(Ui.dp(this,6),0,Ui.dp(this,4),0);
        bar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        query=new EditText(this);
        Ui.styleField(query,this);
        query.setSingleLine();
        query.setTextSize(15);
        query.setHint(word("书名 / 标签","Title / tag","作品名 / タグ"));
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setText(queryText);
        query.setSelection(query.length());
        query.setOnEditorActionListener((v,action,event)->{hideKeyboard();return true;});
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable value){
                queryText=value.toString();
                if(!destroyed&&concept!=null){if(searching)pendingScroll=null;filterLoaded();if(searching)list.scrollToPosition(0);}
            }
        });
        bar.addView(query,new LinearLayout.LayoutParams(0,-2,1));
        find=compact(word("查找","Find","検索"),v->{
            if(searching){leave();return;}
            beforeSearch=capturePosition();
            searching=true;
            displaySearch();
            query.requestFocus();
            query.post(()->{
                if(searching&&!destroyed&&query.hasFocus())
                    getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(query,0);
            });
        });
        bar.addView(find);
        Ui.gap(bar,this,5);
        refresh = compact("↻", v -> refreshOnline(true));
        refresh.setContentDescription(word("刷新在线作品","Refresh online works","オンライン作品を更新"));
        bar.addView(refresh);
        displaySearch();
        root.addView(bar);

        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout options = new LinearLayout(this);
        options.setPadding(Ui.dp(this,12),0,Ui.dp(this,12),Ui.dp(this,2));
        addFilter(options,word("全部","All","すべて"),"all");
        addFilter(options,"Pica","pica");
        addFilter(options,"E-H","eh");
        addFilter(options,"ExH","exh");
        scroller.addView(options);
        LinearLayout tools=new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(0,0,Ui.dp(this,12),0);
        tools.addView(scroller,new LinearLayout.LayoutParams(0,-2,1));
        freshToggle=compact("",v->{pendingScroll=beforeSearch=null;freshOnly=!freshOnly;renderWorks();list.scrollToPosition(0);});
        tools.addView(freshToggle);
        root.addView(tools);

        status = Ui.text(this,"",12,Ui.MUTED,false);
        status.setPadding(Ui.dp(this,14),Ui.dp(this,5),Ui.dp(this,14),Ui.dp(this,5));
        root.addView(status);
        revealMatches=compact("",v->{hideKeyboard();if(freshOnly)freshToggle.performClick();});
        revealMatches.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams revealLayout=new LinearLayout.LayoutParams(-1,-2);
        revealLayout.setMargins(Ui.dp(this,14),Ui.dp(this,8),Ui.dp(this,14),0);
        root.addView(revealMatches,revealLayout);
        list = new RecyclerView(this);
        int width=getResources().getConfiguration().screenWidthDp;
        list.setLayoutManager(width>=640 ? new androidx.recyclerview.widget.GridLayoutManager(this,2)
                : new LinearLayoutManager(this));
        list.setItemAnimator(null);
        list.setPadding(Ui.dp(this,6),0,Ui.dp(this,6),Ui.dp(this,16));
        adapter = new UnifiedComicCollectionAdapter(this,UnifiedComicCollectionAdapter.MODE_LIST,
                Collections.emptyList(),this::open);
        list.setAdapter(adapter);
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        more=compact("",v->loadMore());
        more.setVisibility(android.view.View.GONE);
        root.addView(more,new LinearLayout.LayoutParams(-1,-2));
        setContentView(root);
        root.requestApplyInsets();
    }

    private void displaySearch(){
        query.setVisibility(searching?android.view.View.VISIBLE:android.view.View.GONE);
        heading.setVisibility(searching?android.view.View.GONE:android.view.View.VISIBLE);
        refresh.setVisibility(searching?android.view.View.GONE:android.view.View.VISIBLE);
        find.setText(searching?word("取消","Cancel","取消"):word("查找","Find","検索"));
        if(adapter!=null)adapter.notifyItemRangeChanged(0,adapter.getItemCount());
    }

    private void hideKeyboard(){
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(query.getWindowToken(),0);
        query.clearFocus();
    }

    @Override public void onBackPressed(){leave();}
    private void leave(){
        if(!searching){finish();return;}
        hideKeyboard();
        searching=false;
        query.setText("");
        displaySearch();
        if(beforeSearch!=null)restorePosition(beforeSearch,shown,shownSeen);
        beforeSearch=null;
    }

    private void addFilter(LinearLayout parent, String label, String value) {
        Button b = compact(label,v -> {
            if (sourceMode.equals(value)) return;
            sourceMode = value;
            pendingScroll=beforeSearch=null;
            refreshFailed = false;
            renderWorks();
            list.scrollToPosition(0);
            refreshOnline(false);
        });
        filters.put(value,b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2,-2);
        lp.setMarginEnd(Ui.dp(this,6));
        parent.addView(b,lp);
    }

    private void loadLocalState(boolean remoteAfter) {
        final int serial = ++generation;
        loadingLocal = true;
        renderWorks();
        worker.submit(() -> {
            AuthorWorksCache.Snapshot next;
            try { next = AuthorWorksCache.read(this); } catch (RuntimeException e) { next = null; }
            AuthorWorksCache.Snapshot result = next;
            runOnUiThread(() -> {
                if (destroyed || serial != generation) return;
                loadingLocal = false;
                useSnapshot(result);
                renderWorks();
                if (remoteAfter) refreshOnline(false);
            });
        });
    }

    private void useSnapshot(AuthorWorksCache.Snapshot next) {
        if (next == null || (local != null && local.sequence > next.sequence)) return;
        if(local==next)return;
        if(indexTask!=null)indexTask.cancel(true);
        indexTask=null;
        index=new TitleIndex();
        local = next;
        concept = next.authors.get(conceptId);
        if (concept != null) heading.setText(concept.canonicalName);
        if(concept!=null&&concept.comicIds.size()>=128){
            AuthorConceptStore.Concept owner=concept;
            indexTask=worker.submit(()->{
                TitleIndex built=new TitleIndex();
                for(String id:owner.comicIds){
                    if(Thread.currentThread().isInterrupted()||destroyed)return;
                    UnifiedCatalogStore.Entry e=next.catalog.byId.get(id);
                    if(e!=null)built.fields(e);
                }
                runOnUiThread(()->{
                    if(!destroyed&&local==next){index=built;indexTask=null;}
                });
            });
        }
    }

    private void renderWorks() {
        if (adapter == null || destroyed) return;
        boolean exhAllowed = EhCapabilityStore.load(this).available();
        filters.get("exh").setVisibility(exhAllowed ? android.view.View.VISIBLE : android.view.View.GONE);
        if (!exhAllowed && "exh".equals(sourceMode)) sourceMode = "all";
        filters.forEach((key,button) -> {
            boolean selected = sourceMode.equals(key);
            if (button.isSelected() != selected || button.getTag() == null) {
                button.setSelected(selected);
                button.setTag(Boolean.TRUE);
                button.setBackground(Ui.pressable(this,selected ? Ui.PRIMARY_SOFT : Ui.ACTION,12));
            }
        });
        refresh.setEnabled(!refreshing && !appending && concept != null);
        if(freshToggle.getTag()==null||freshToggle.isSelected()!=freshOnly){
            freshToggle.setTag(Boolean.TRUE);
            freshToggle.setSelected(freshOnly);
            freshToggle.setText(word(freshOnly?"✓ 待发现":"待发现",freshOnly?"✓ New":"New",freshOnly?"✓ 未読":"未読"));
            freshToggle.setContentDescription(word("只看未看且未收藏的作品","Only unseen and unsaved works","未読・未保存のみ"));
            freshToggle.setBackground(Ui.pressable(this,freshOnly?Ui.PRIMARY_SOFT:Ui.ACTION,12));
        }
        AuthorWorksCache.Pages cursor=AuthorWorksCache.pages(picaKey);
        boolean canPage=concept!=null&&requested(sourceMode,"pica")&&cursor!=null&&cursor.next()>0;
        more.setVisibility(canPage?android.view.View.VISIBLE:android.view.View.GONE);
        if(canPage){
            more.setEnabled(!refreshing&&!appending);
            String n=cursor.next()+" / "+cursor.total;
            more.setText(appending?word("正在加载…","Loading…","読み込み中…"):
                    (appendFailed?word("重试","Retry","再試行"):word("加载更多","Load more","さらに表示"))+" · Pica "+n);
        }

        if (concept == null) {
            revealMatches.setVisibility(android.view.View.GONE);
            showWorks(Collections.emptyList(), Collections.emptySet());
            status.setText(loadingLocal ? word("正在读取作者作品…","Loading author works…","作者の作品を読み込み中…")
                    : word("暂没有找到这位作者的作品","No known works for this author yet","この作者の作品が見つかりません"));
            return;
        }

        updateStatus=showRefresh?word("更新中…","Updating…","更新中…")
                :refreshFailed?word("部分来源不可用","Some sources unavailable","一部取得不可"):"";
        if(appendFailed&&canPage)updateStatus=word("加载失败，已保留原列表","Load failed. Previous list kept.","取得失敗。元のリストを保持しています");
        if(!rendered.changed(local.sequence,PersonalReadingMarks.seenRevision(),sourceMode,freshOnly,exhAllowed)){
            renderStatus();
            return;
        }
        Set<String> ids = new LinkedHashSet<>();
        if ("all".equals(sourceMode)) ids.addAll(concept.comicIds);
        else for (AuthorConceptStore.Binding b : concept.bindings)
            if (bindingMatches(b,sourceMode)) ids.addAll(b.comicIds);

        ArrayList<UnifiedCatalogStore.Entry> items = new ArrayList<>();
        for (String id : ids) {
            UnifiedCatalogStore.Entry e = local.catalog.byId.get(id);
            if (e == null) continue;
            boolean pica = e.picaAvailable || e.sourceBindings.contains("pica") || "pica".equals(e.providerId);
            boolean eh = e.sourceBindings.contains("eh");
            boolean exh = e.sourceBindings.contains("exh");
            if (exh && !eh && !pica && !exhAllowed) continue;
            if ("pica".equals(sourceMode) && !pica || "eh".equals(sourceMode) && !eh
                    || "exh".equals(sourceMode) && !exh) continue;
            items.add(e);
        }

        Set<String> marked = PersonalReadingMarks.seenWorks(this);
        marked.retainAll(ids);
        AuthorWorksCache.sort(items,marked);
        int known = 0;
        for (UnifiedCatalogStore.Entry entry : items) if (AuthorWorksCache.known(entry,marked)) known++;
        int fresh = items.size()-known;
        // sort() groups all known titles last, after the current source/permission filter.
        filteredOut=freshOnly?items.subList(fresh,items.size()):Collections.emptyList();
        searchable=freshOnly?items.subList(0,fresh):items;
        searchableMarks=marked;
        String counts = word("待发现 "+fresh+" · 已看或收藏 "+known,
                fresh+" new · "+known+" seen or saved",
                "未読 "+fresh+" · 既読・保存 "+known);

        if(freshOnly&&fresh==0&&known>0)counts=word("没有待发现的作品，点「待发现」显示全部","No new works. Tap New to show all.","未読なし。「未読」で全作品に戻ります");
        else if(items.isEmpty())counts=word("此来源暂无匹配作品","No works from this source","この配信元に作品がありません");
        baseStatus=counts;
        filterLoaded();
    }

    static String normalize(String s){
        return java.text.Normalizer.normalize(safe(s),java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).trim();
    }

    private Future<?> indexTask;
    private TitleIndex index=new TitleIndex();

    static final class TitleIndex {
        private final Map<UnifiedCatalogStore.Entry,String> keys=new IdentityHashMap<>();
        String fields(UnifiedCatalogStore.Entry e){
            return keys.computeIfAbsent(e,AuthorWorksActivity::searchFields);
        }
        int hiddenMatches(List<UnifiedCatalogStore.Entry> visible,List<UnifiedCatalogStore.Entry> excluded,String[] terms){
            if(!visible.isEmpty()||terms.length==0)return 0;
            int count=0;
            for(UnifiedCatalogStore.Entry e:excluded)if(matchesFields(fields(e),terms))count++;
            return count;
        }
        List<UnifiedCatalogStore.Entry> search(List<UnifiedCatalogStore.Entry> pool,String[] terms){
            List<UnifiedCatalogStore.Entry> hits=new ArrayList<>();
            for(UnifiedCatalogStore.Entry e:pool)if(matchesFields(fields(e),terms))hits.add(e);
            return hits;
        }
    }
    private static String searchFields(UnifiedCatalogStore.Entry entry){
        return normalize(entry.title+" "+String.join(" ",entry.alternateTitles)+" "+String.join(" ",entry.tags));
    }
    static boolean matches(UnifiedCatalogStore.Entry entry,String[] terms){
        return matchesFields(searchFields(entry),terms);
    }
    private static boolean matchesFields(String fields,String[] terms){
        for(String term:terms)if(!fields.contains(term))return false;
        return true;
    }

    private void filterLoaded(){
        String key=normalize(queryText);
        String summary=baseStatus;
        int hidden=0;
        if(key.isEmpty())showWorks(searchable,searchableMarks);
        else{
            String[] terms=key.split("\\s+");
            List<UnifiedCatalogStore.Entry> hits=index.search(searchable,terms);
            showWorks(hits,searchableMarks);
            String total=hits.size()+" / "+searchable.size();
            hidden=index.hiddenMatches(hits,filteredOut,terms);
            if(hidden>0)summary=word("「待发现」已隐藏匹配作品","Matches hidden by New","未読フィルターで非表示");
            else if(!searchable.isEmpty()||!filteredOut.isEmpty())summary=hits.isEmpty()
                    ?word("已加载作品中没有匹配项，试试其他关键词","No matches in loaded works. Try another term.","読み込み済み作品に該当なし。別の語で検索してください")
                    :word("已加载作品中匹配 "+total,"Matches in loaded works: "+total,"読み込み済みの一致 "+total);
        }
        if(hidden>0)revealMatches.setText(word("查看 "+hidden+" 本已看或收藏的作品","Show seen or saved matches ("+hidden+")","既読・保存済みを表示（"+hidden+"）"));
        revealMatches.setVisibility(hidden>0?android.view.View.VISIBLE:android.view.View.GONE);
        resultSummary=summary;
        renderStatus();
    }

    private void renderStatus(){
        String value=updateStatus.isEmpty()?resultSummary:resultSummary+"  ·  "+updateStatus;
        if(!value.contentEquals(status.getText()))status.setText(value);
    }

    boolean redundantByline(String name){
        return !searching && heading.getLayout()!=null && heading.getLayout().getLineCount()>0 && heading.getLayout().getEllipsisCount(heading.getLayout().getLineCount()-1)==0
                && sameByline(name,heading.getText().toString());
    }

    static boolean sameByline(String name,String title){
        return !normalize(name).isEmpty() && normalize(name).equals(normalize(title));
    }

    private void showWorks(List<UnifiedCatalogStore.Entry> items, Set<String> marked) {
        if (shown.equals(items) && shownSeen.equals(marked)) return;
        LinearLayoutManager layout = (LinearLayoutManager)list.getLayoutManager();
        int first = layout.findFirstVisibleItemPosition();
        android.view.View top = first < 0 ? null : layout.findViewByPosition(first);
        int offset = top == null ? 0 : HomeActivity.collectionOffset(list,layout,top);
        int restore=first==0&&offset!=0&&!shown.isEmpty()?locate(anchor(first,offset,shown,shownSeen),items,marked)
                :returnPosition(first,shown,shownSeen,items,marked);
        shown = items;
        shownSeen = marked;
        adapter.replace(items);
        if(pendingScroll!=null&&!items.isEmpty()){
            restorePosition(pendingScroll,items,marked);
            pendingScroll=null;
        }else if(restore>=0)layout.scrollToPositionWithOffset(restore,offset);
    }

    private Bundle capturePosition(){
        if(pendingScroll!=null)return pendingScroll;
        LinearLayoutManager layout=(LinearLayoutManager)list.getLayoutManager();
        int first=layout.findFirstVisibleItemPosition();
        android.view.View top=first<0?null:layout.findViewByPosition(first);
        if(top==null||first>=shown.size())return null;
        return anchor(first,HomeActivity.collectionOffset(list,layout,top),shown,shownSeen);
    }

    // Keep only a few adjacent IDs, never a catalog or a full list in saved state.
    static Bundle anchor(int first,int offset,List<UnifiedCatalogStore.Entry> items,Set<String> seen){
        Bundle saved=new Bundle();
        saved.putInt("first",first);
        saved.putInt("offset",offset);
        for(int i=0;i<5;i++){
            int at=first+(i==4?-1:i);
            if(at<0||at>=items.size())continue;
            UnifiedCatalogStore.Entry e=items.get(at);
            saved.putString("id"+i,e.id);
            saved.putBoolean("known"+i,AuthorWorksCache.known(e,seen));
        }
        return saved;
    }

    static int locate(Bundle saved,List<UnifiedCatalogStore.Entry> items,Set<String> seen){
        if(items.isEmpty())return -1;
        int first=saved.getInt("first");
        if(first==0&&saved.getInt("offset")==0)return 0;
        for(int k=0;k<5;k++){
            String id=saved.getString("id"+k);
            if(id==null)continue;
            boolean known=saved.getBoolean("known"+k);
            for(int i=0;i<items.size();i++){
                UnifiedCatalogStore.Entry e=items.get(i);
                if(id.equals(e.id)&&known==AuthorWorksCache.known(e,seen))return i;
            }
        }
        return Math.min(first,items.size()-1);
    }

    private void restorePosition(Bundle saved,List<UnifiedCatalogStore.Entry> items,Set<String> seen){
        int pos=locate(saved,items,seen);
        if(pos>=0)((LinearLayoutManager)list.getLayoutManager()).scrollToPositionWithOffset(pos,saved.getInt("offset"));
    }

    static int returnPosition(int first,List<UnifiedCatalogStore.Entry> before,Set<String> oldSeen,
                              List<UnifiedCatalogStore.Entry> after,Set<String> newSeen){
        if(first<0||first>=before.size()||after.isEmpty())return -1;
        return locate(anchor(first,0,before,oldSeen),after,newSeen);
    }

    private boolean bindingMatches(
        AuthorConceptStore.Binding b,
        String mode
    ) {
        return "pica".equals(mode)
            ? "pica".equals(b.providerId)
            : (
                "eh".equals(mode) ||
                "exh".equals(mode)
            ) &&
            "eh".equals(b.providerId);
    }

    private String picaIdentity(String query){
        String account=PicaAccountStore.load(this).account;
        return cacheKey("pica",account.isEmpty()?BridgeStore.host(this):account,query);
    }

    private void fetchPica(String key,String query,int number) throws Exception {
        if(!PicaClient.available(this)||!key.equals(picaIdentity(query)))throw new IllegalStateException();
        PicaClient.ComicPage page=new PicaClient(this).search(query,number,"ld",Collections.emptyList());
        if(destroyed||page.page!=number||!key.equals(picaIdentity(query)))throw new IllegalStateException();
        if(!page.comics.isEmpty())UnifiedPicaCatalogSync.mergeAll(this,page.comics);
        AuthorWorksCache.recordPage(key,number,page.page,page.pages);
    }

    private void loadMore(){
        if(destroyed||concept==null||appending||refreshing||!requested(sourceMode,"pica"))return;
        final String query=AuthorConceptStore.queryForPica(concept),key=picaKey;
        AuthorWorksCache.Pages cursor=AuthorWorksCache.pages(key);
        if(cursor==null||cursor.next()==0)return;
        appending=true;appendFailed=false;renderWorks();
        onlineWorker.submit(()->{
            AuthorWorksCache.Snapshot next=null;
            try{fetchPica(key,query,cursor.next());next=AuthorWorksCache.read(this);}catch(Exception ignored){}
            AuthorWorksCache.Snapshot result=next;
            runOnUiThread(()->{
                if(destroyed)return;
                appending=false;appendFailed=result==null;
                useSnapshot(result);renderWorks();
                if(refreshQueued){refreshQueued=false;refreshOnline(false);}
            });
        });
    }

    private void refreshOnline(boolean force) {
        if (destroyed || concept == null) return;
        if (refreshing||appending) {
            refreshQueued = true;
            return;
        }
        refreshing = true;
        showRefresh=force;
        if(!force)status.postDelayed(delayedRefresh,350);
        refreshFailed = false;
        renderWorks();
        final String mode = sourceMode;
        final String picaQuery = AuthorConceptStore.queryForPica(concept);
        final String key=requested(mode,"pica")&&PicaClient.available(this)?picaIdentity(picaQuery):"";
        picaKey=key;appendFailed=false;
        final String ehQuery = AuthorConceptStore.queryForEh(concept);
        onlineWorker.submit(() -> {
            boolean failed = false;
            try {
                if (!key.isEmpty()) {
                    failed |= !refreshSource(key,force,true,()->fetchPica(key,picaQuery,1));
                }
                String member = EhAccountStore.load(this).memberId;
                if (requested(mode,"eh")) {
                    failed |= !refreshSource(cacheKey("eh",member,ehQuery),force,() -> mergeEh(ehQuery,"eh"));
                }
                if (!destroyed && requested(mode,"exh") && EhAccountStore.load(this).configured()) {
                    EhCapabilityStore.Snapshot capability = EhCapabilityStore.refresh(this,false);
                    if (capability.available()) {
                        failed |= !refreshSource(cacheKey("exh",member,ehQuery),force,() -> mergeEh(ehQuery,"exh"));
                    }
                }
            } catch (RuntimeException e) { failed = true; }
            final boolean hadFailure = failed;
            runOnUiThread(() -> {
                if (destroyed) return;
                status.removeCallbacks(delayedRefresh);
                showRefresh=false;
                refreshing = false;
                refreshFailed = mode.equals(sourceMode)&&hadFailure;
                renderWorks();
                if (refreshQueued) {
                    refreshQueued = false;
                    refreshOnline(false);
                }
            });
        });
    }

    private void mergeEh(String query, String mode) throws Exception {
        List<EhClient.Comic> results = new EhClient(this).search(query,mode);
        if (!destroyed && !results.isEmpty()) UnifiedEhCatalogSync.mergeAll(this,results);
    }

    private boolean refreshSource(String key, boolean force, SourceQuery query) {
        return refreshSource(key,force,false,query);
    }
    private boolean refreshSource(String key,boolean force,boolean needsCursor,SourceQuery query){
        if (destroyed) return false;
        long now=android.os.SystemClock.elapsedRealtime();
        if(AuthorWorksCache.coolingDown(key,now,force))return false;
        if(!force&&(!needsCursor||AuthorWorksCache.pages(key)!=null)&&AuthorWorksCache.fresh(key,now))return true;
        try {
            query.fetch();
            if (destroyed) return false;
            AuthorWorksCache.rememberSuccess(key,android.os.SystemClock.elapsedRealtime());
            AuthorWorksCache.Snapshot next = AuthorWorksCache.read(this);
            runOnUiThread(() -> {
                if (destroyed) return;
                useSnapshot(next);
                renderWorks();
            });
            return true;
        } catch (Exception ignored) {
            if(!destroyed)AuthorWorksCache.rememberFailure(key,android.os.SystemClock.elapsedRealtime());
            return false;
        }
    }

    private static boolean requested(String selected, String source) {
        return "all".equals(selected) || source.equals(selected);
    }

    private static String cacheKey(String provider,String identity,String query) {
        return ReaderPolicy.hash(provider+"\n"+identity+"\n"+query);
    }

    private interface SourceQuery { void fetch() throws Exception; }

    private void open(UnifiedCatalogStore.Entry entry) {
        if(searching)hideKeyboard();
        Intent i =
            new Intent(this, UnifiedComicDetailActivity.class);
        i.putExtra("comicId", entry.id);
        i.putExtra("title", entry.title);
        i.putExtra("author", entry.displayAuthor());
        startActivity(i);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        if(status!=null)status.removeCallbacks(delayedRefresh);
        generation++;
        worker.shutdownNow();
        onlineWorker.shutdownNow();
        super.onDestroy();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
