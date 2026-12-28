package com.picalibrary.android;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.*;
import java.util.concurrent.*;

/** Product shell: library and recommendations live here; Online and Settings own separate screens. */
public final class HomeActivity extends LocaleAwareActivity implements CollectionSelectionController.Host {
    private FrameLayout body;private LinearLayout bottomNavigationHost;private SharedPreferences prefs;private final ExecutorService worker=Executors.newFixedThreadPool(4);private Future<?> pending;private int serial,current,collectionMode;private String libraryQuery="",activeShelfId="",themeKey="";private boolean showingShelves;
    private LinearLayout recommendationBatchList;private TextView recommendationBatchLabel;private UnifiedCatalogStore.Snapshot recommendationCatalog;private NativeRecommendationStore.Snapshot recommendationVisibleSnapshot;
    private boolean libraryRefreshing;private TextView libraryRefreshStatus;
    private Button libraryUpdatesButton,librarySortButton;private TextView libraryResultCount;private String libraryCountText="";
    private CollectionSelectionController collectionSelection;
    private UnifiedLibraryFilter.Spec librarySpec;private UnifiedLibraryFilter.Facets libraryFacets=new UnifiedLibraryFilter.Facets(new ArrayList<>(),new ArrayList<>(),new ArrayList<>());
    private final int[] tabScrollY=new int[4],tabListPosition=new int[4],tabListOffset=new int[4];private ScrollView activeScroll;private RecyclerView activeList;private int activeViewportTab=-1;private boolean onboardingPromptScheduled,fullyDrawnReported;

    @Override public void onCreate(Bundle saved){super.onCreate(saved);Ui.applyWindow(this);themeKey=ThemeStore.effectiveKey(this);prefs=getSharedPreferences("alpha81-ui",MODE_PRIVATE);collectionSelection=new CollectionSelectionController(this,this);collectionMode=UnifiedComicCollectionAdapter.normalizeMode(prefs.getInt("collectionMode",UnifiedComicCollectionAdapter.MODE_GRID_MEDIUM));activeShelfId=prefs.getString("activeShelfId","");librarySpec=UnifiedFilterStore.load(getSharedPreferences("library-display",MODE_PRIVATE));librarySpec.favoriteOnly=false;if(saved!=null){current=ShellPolicy.clampTab(saved.getInt("tab",0));showingShelves=saved.getBoolean("shelves",false);libraryQuery=saved.getString("libraryQuery","");beforeSearch=saved.getIntArray("beforeSearch");int[] sy=saved.getIntArray("tabScrollY"),sp=saved.getIntArray("tabListPosition"),so=saved.getIntArray("tabListOffset");if(sy!=null&&sy.length==4)System.arraycopy(sy,0,tabScrollY,0,4);if(sp!=null&&sp.length==4)System.arraycopy(sp,0,tabListPosition,0,4);if(so!=null&&so.length==4)System.arraycopy(so,0,tabListOffset,0,4);}else current=ShellPolicy.clampTab(getIntent().getIntExtra("tab",0));renderShell();show();if(getIntent().getBooleanExtra("startOnboarding",false)){queueGuide(getIntent());}}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);showingShelves=false;current=ShellPolicy.clampTab(intent.getIntExtra("tab",0));renderShell();show();if(intent.getBooleanExtra("startOnboarding",false)){queueGuide(intent);}}
    private void queueGuide(Intent intent){
        onboardingPromptScheduled=true;
        boolean advanced=intent.getBooleanExtra("advancedGuide",false);
        intent.removeExtra("startOnboarding");intent.removeExtra("advancedGuide");
        body.postDelayed(()->{
            if(isFinishing()||isDestroyed())return;
            if(advanced)AndroidOnboarding.startAdvanced(this);else startOnboardingTour();
        },250);
    }
    private static long subscriptionNoticeAt;private static int announcedSubscriptions;private int unreadSubscriptionCount;private boolean unreadCountKnown;
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)showUnreadSubscriptions();}
    private void showUnreadSubscriptions(){
        if(!unreadCountKnown)return;int n=unreadSubscriptionCount;if(n<=0){announcedSubscriptions=0;return;}
        long now=android.os.SystemClock.elapsedRealtime();if((n<=announcedSubscriptions&&now-subscriptionNoticeAt<15*60000L)||isFinishing()||isDestroyed()||!hasWindowFocus())return;
        subscriptionNoticeAt=now;announcedSubscriptions=n;Toast.makeText(this,LocalizedText.ui(this,"订阅作者有 "+n+" 条待看更新","Unread author updates: "+n,"作者の未読更新："+n),Toast.LENGTH_LONG).show();
    }
    private OldFavorites oldFavorites;
    @Override protected void onResume(){super.onResume();
        if(oldFavorites!=null)oldFavorites.resume();
        ReaderSubscriptionSync.refresh(this,false,(n,partial)->{
            if(isDestroyed()||isFinishing())return;unreadCountKnown=true;unreadSubscriptionCount=n;updateLibraryUpdatesButton();showUnreadSubscriptions();
        });RecommendationSyncActivity.maybeOfferOnConnection(this);String key=ThemeStore.effectiveKey(this);if(!key.equals(themeKey)){themeKey=key;Ui.applyWindow(this);renderShell();show();}else if(body!=null)show();if(!onboardingPromptScheduled&&body!=null&&OnboardingStore.shouldPrompt(this)){onboardingPromptScheduled=true;body.postDelayed(()->{if(!isFinishing()&&!isDestroyed()&&OnboardingStore.shouldPrompt(this))AndroidOnboarding.maybePrompt(this);},700);}else if(body!=null)body.postDelayed(()->{if(!isFinishing()&&!isDestroyed()&&!OnboardingStore.shouldPrompt(this))AutoUpdatePrompt.maybePrompt(this);},900);}
    @Override protected void onSaveInstanceState(Bundle out){captureCurrentViewport();out.putInt("tab",current);out.putBoolean("shelves",showingShelves);out.putString("libraryQuery",libraryQuery);out.putIntArray("beforeSearch",beforeSearch);out.putIntArray("tabScrollY",tabScrollY);out.putIntArray("tabListPosition",tabListPosition);out.putIntArray("tabListOffset",tabListOffset);super.onSaveInstanceState(out);}
    @Override protected void onPause(){captureCurrentViewport();super.onPause();}
    @Override protected void onDestroy(){if(oldFavorites!=null)oldFavorites.close();++serial;if(collectionSelection!=null)collectionSelection.detach();if(pending!=null)pending.cancel(true);worker.shutdownNow();super.onDestroy();}

    private void renderShell(){LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Ui.BG);root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(0,i.getSystemWindowInsetTop(),0,i.getSystemWindowInsetBottom());return i;});body=new FrameLayout(this);body.setBackgroundColor(Ui.BG);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));bottomNavigationHost=new LinearLayout(this);bottomNavigationHost.setOrientation(LinearLayout.VERTICAL);root.addView(bottomNavigationHost,new LinearLayout.LayoutParams(-1,-2));showNormalBottomNavigation();setContentView(root);root.requestApplyInsets();}
    private Button compact(String label,View.OnClickListener action){return Ui.button(this,label,action,true);}
    private ImageButton icon(LinearLayout strip,int symbol,String label,boolean selected,View.OnClickListener action){
        ImageButton b=Ui.iconButton(this,symbol,label,action);
        b.setSelected(selected);
        b.setTooltipText(label);
        b.setContentDescription(label);
        b.setBackground(Ui.pressable(this,selected?Ui.PRIMARY:Ui.SURFACE,12));
        b.setColorFilter(selected?Ui.onPrimary():Ui.PRIMARY);
        strip.addView(b,new LinearLayout.LayoutParams(0,Ui.dp(this,48),1));
        return b;
    }
    private void showNormalBottomNavigation(){if(bottomNavigationHost==null)return;bottomNavigationHost.removeAllViews();bottomNavigationHost.addView(ShellNavigation.build(this,current),new LinearLayout.LayoutParams(-1,-2));}
    private Button selectionBottomButton(String label,View.OnClickListener action){Button b=Ui.button(this,label,action,true);b.setTextSize(11.5f);b.setSingleLine(true);b.setMinHeight(Ui.dp(this,52));b.setMinimumHeight(Ui.dp(this,52));b.setPadding(Ui.dp(this,4),Ui.dp(this,5),Ui.dp(this,4),Ui.dp(this,5));return b;}
    private void showSelectionBottomNavigation(int selectedCount,boolean shelfMode){if(bottomNavigationHost==null)return;LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(Ui.dp(this,4),Ui.dp(this,3),Ui.dp(this,4),Ui.dp(this,3));bar.setBackgroundColor(Ui.NAV);Button done=selectionBottomButton(LocalizedText.ui(this,"完成 · "+selectedCount,"Done · "+selectedCount,"完了 · "+selectedCount),v->collectionSelection.finish());Button all=selectionBottomButton(LocalizedText.ui(this,"全选","All","全選択"),v->collectionSelection.selectAll());Button clear=selectionBottomButton(LocalizedText.ui(this,"清空","Clear","解除"),v->collectionSelection.clearSelection());Button shelf=selectionBottomButton(LocalizedText.ui(this,shelfMode?"其他书架":"加入书架",shelfMode?"Other shelf":"Add shelf",shelfMode?"別の本棚":"本棚へ"),v->collectionSelection.addSelectionToShelf());Button remove=selectionBottomButton(LocalizedText.ui(this,shelfMode?"移出书架":"取消收藏",shelfMode?"Remove":"Unfavorite",shelfMode?"本棚から外す":"お気に入り解除"),v->collectionSelection.removeSelection());clear.setEnabled(selectedCount>0);shelf.setEnabled(selectedCount>0);remove.setEnabled(selectedCount>0);for(Button b:new Button[]{done,all,clear,shelf,remove})bar.addView(b,new LinearLayout.LayoutParams(0,Ui.dp(this,58),1));bottomNavigationHost.removeAllViews();bottomNavigationHost.addView(bar,new LinearLayout.LayoutParams(-1,-2));}
    @Override public void onCollectionSelectionStateChanged(boolean active,int selectedCount,boolean shelfMode){if(active)showSelectionBottomNavigation(selectedCount,shelfMode);else showNormalBottomNavigation();}
    @Override public void onBackPressed(){if(collectionSelection!=null&&collectionSelection.active()){collectionSelection.finish();return;}
        if(showingShelves){showingShelves=false;show();return;}
        if(current==0&&librarySearch!=null&&(librarySearch.length()>0||!libraryQuery.isEmpty())){
            clearLibrarySearch();return;
        }
        super.onBackPressed();}
    void startOnboardingTour(){onboardingPromptScheduled=true;AndroidOnboarding.start(this);}
    void onboardingShowTab(int tab,Runnable after){showingShelves=false;current=ShellPolicy.clampTab(tab);renderShell();show();if(body!=null)body.postDelayed(after,160);}

    private void show(){captureCurrentViewport();if(collectionSelection!=null)collectionSelection.detach();++serial;if(pending!=null)pending.cancel(true);pending=null;librarySearch=null;resetSearchIndex();searchPool=null;body.removeAllViews();activeScroll=null;activeList=null;activeViewportTab=-1;recommendationBatchList=null;recommendationBatchLabel=null;recommendationCatalog=null;recommendationVisibleSnapshot=null;libraryRefreshing=false;libraryRefreshStatus=null;libraryUpdatesButton=null;librarySortButton=null;libraryResultCount=null;if(showingShelves){shelves();return;}if(current==0)library();else if(current==1)recommendations();else if(current==2)onlineEntry();else settingsEntry();}
    private LinearLayout page(boolean scroll){LinearLayout p=new LinearLayout(this);p.setOrientation(LinearLayout.VERTICAL);p.setBackgroundColor(Ui.BG);p.setPadding(Ui.dp(this,12),Ui.dp(this,8),Ui.dp(this,12),Ui.dp(this,8));if(scroll){final int tab=current;ScrollView s=new ScrollView(this);activeScroll=s;activeList=null;activeViewportTab=tab;s.setBackgroundColor(Ui.BG);s.addView(p);body.addView(s,new FrameLayout.LayoutParams(-1,-1));s.post(()->s.scrollTo(0,Math.max(0,tabScrollY[tab])));}else{activeScroll=null;activeList=null;activeViewportTab=-1;body.addView(p,new FrameLayout.LayoutParams(-1,-1));}return p;}
    private void titleRow(LinearLayout p,String title,View... actions){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);TextView label=Ui.text(this,title,26,Ui.TEXT,true);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));for(View action:actions){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(Ui.dp(this,4),0,0,0);row.addView(action,lp);}p.addView(row);}
    private final Map<String,int[]> shelfPositions=new HashMap<>();
    private String viewportShelf="";
    private RecyclerView collection(LinearLayout p,int mode){viewportShelf=showingShelves?activeShelfId:"";final int tab=current;RecyclerView v=new RecyclerView(this);activeScroll=null;activeList=v;activeViewportTab=tab;v.setClipToPadding(false);v.setPadding(0,Ui.dp(this,4),0,Ui.dp(this,16));setCollectionLayout(v,mode);p.addView(v,new LinearLayout.LayoutParams(-1,0,1));return v;}
    private void rememberListPosition(RecyclerView v,int tab){RecyclerView.LayoutManager raw=v.getLayoutManager();if(!(raw instanceof LinearLayoutManager))return;LinearLayoutManager lm=(LinearLayoutManager)raw;int position=lm.findFirstVisibleItemPosition();if(position<0)return;View first=lm.findViewByPosition(position);int offset=first==null?0:collectionOffset(v,lm,first);
        if(!viewportShelf.isEmpty()){shelfPositions.put(viewportShelf,new int[]{position,offset});return;}
        tabListPosition[tab]=position;tabListOffset[tab]=offset;}
    static int collectionOffset(RecyclerView list,RecyclerView.LayoutManager layout,View first){
        // scrollToPositionWithOffset anchors the decorated row including its outer margin.
        android.graphics.Rect bounds=new android.graphics.Rect();
        layout.getDecoratedBoundsWithMargins(first,bounds);
        return bounds.top-list.getPaddingTop();
    }
    private void captureCurrentViewport(){int tab=activeViewportTab;if(tab<0||tab>=4)return;if(activeScroll!=null){tabScrollY[tab]=Math.max(0,activeScroll.getScrollY());return;}if(activeList!=null)rememberListPosition(activeList,tab);}
    // Reselect only the visible viewport. No reload, shuffle, or new page receipt.
    void returnToTop(int tab){
        if(tab!=current||activeViewportTab!=tab)return;
        if(activeScroll!=null){
            tabScrollY[tab]=0;
            // Anchor the zero-velocity fling at the target: a pending frame must not
            // restore the old scroll offset after scrollTo().
            activeScroll.scrollTo(0,0);
            activeScroll.fling(0);
        }else if(activeList!=null){
            activeList.stopScroll();
            if(viewportShelf.isEmpty()){
                tabListPosition[tab]=0;
                tabListOffset[tab]=0;
            }else shelfPositions.remove(viewportShelf);
            RecyclerView.LayoutManager layout=activeList.getLayoutManager();
            if(layout instanceof LinearLayoutManager)
                ((LinearLayoutManager)layout).scrollToPositionWithOffset(0,0);
        }
    }
    private void restoreListPosition(RecyclerView v,int tab){int[] saved=viewportShelf.isEmpty()?new int[]{tabListPosition[tab],tabListOffset[tab]}:shelfPositions.getOrDefault(viewportShelf,new int[2]);
        int position=Math.max(0,Math.min(saved[0],v.getAdapter().getItemCount()-1)),offset=saved[1];v.post(()->{RecyclerView.LayoutManager raw=v.getLayoutManager();if(raw instanceof LinearLayoutManager)((LinearLayoutManager)raw).scrollToPositionWithOffset(position,offset);});}
    private void setCollectionLayout(RecyclerView v,int mode){if(mode==UnifiedComicCollectionAdapter.MODE_LIST)v.setLayoutManager(new LinearLayoutManager(this));else v.setLayoutManager(new GridLayoutManager(this,Math.max(2,mode)));v.setItemAnimator(null);}
    private void open(UnifiedCatalogStore.Entry e){Intent i=new Intent(this,UnifiedComicDetailActivity.class);i.putExtra("comicId",e.id);i.putExtra("title",e.title);i.putExtra("author",e.displayAuthor());startActivity(i);}
    private void openRecommendation(UnifiedCatalogStore.Entry e){RecommendationEvidenceStore.recordDetailOpen(this,e.id,e.displayAuthor(),e.tags,e.categories);open(e);}

    private int[] beforeSearch;
    private EditText librarySearch;
    private List<UnifiedCatalogStore.Entry> searchPool;
    private UnifiedLibraryFilter.SearchIndex searchIndex;
    private Future<?> indexTask;
    private void resetSearchIndex(){
        if(indexTask!=null)indexTask.cancel(true);
        indexTask=null;searchIndex=null;
    }
    private void prepareSearchIndex(){
        resetSearchIndex();
        if(searchPool.size()<256)return;
        List<UnifiedCatalogStore.Entry> owner=searchPool;
        List<UnifiedCatalogStore.Entry> snapshot=new ArrayList<>(owner);
        indexTask=worker.submit(()->{
            UnifiedLibraryFilter.SearchIndex built=new UnifiedLibraryFilter.SearchIndex(snapshot);
            if(Thread.currentThread().isInterrupted())return;
            runOnUiThread(()->{
                if(!isDestroyed()&&searchPool==owner){searchIndex=built;indexTask=null;}
            });
        });
    }
    private int libraryTotal;
    private void finishLibraryInput(){
        if(librarySearch==null)return;
        getSystemService(android.view.inputmethod.InputMethodManager.class)
            .hideSoftInputFromWindow(librarySearch.getWindowToken(),0);
        librarySearch.clearFocus();
    }
    private void clearLibrarySearch(){
        if(librarySearch!=null)librarySearch.setText("");
        submitLibraryQuery("");
        finishLibraryInput();
    }
    private void submitLibraryQuery(String raw){
        String next=raw.trim();
        if(!next.equals(libraryQuery)){
            captureCurrentViewport();
            if(libraryQuery.isEmpty())beforeSearch=new int[]{tabListPosition[0],tabListOffset[0]};
            boolean restore=next.isEmpty()&&beforeSearch!=null;
            tabListPosition[0]=restore?beforeSearch[0]:0;
            tabListOffset[0]=restore?beforeSearch[1]:0;
            if(next.isEmpty())beforeSearch=null;
            libraryQuery=next;
            if(searchPool!=null&&activeList!=null&&current==0&&!showingShelves)
                updateLibraryMatches(activeList);
        }
    }

    private void libraryHeader(LinearLayout parent,Button history,Button shelf,Button more){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=Ui.rawText(this,LocalizedText.ui(this,"我的书库","Library","ライブラリ"),26,Ui.TEXT,true);
        title.setTag("library-heading");title.setSingleLine(true);
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);
        int gap=Ui.dp(this,4);
        for(View v:new View[]{history,shelf,more}){
            quiet((Button)v);
            if(v instanceof Button)v.setPadding(Ui.dp(this,6),Ui.dp(this,7),Ui.dp(this,6),Ui.dp(this,7));
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,-2);
            params.setMarginStart(gap);actions.addView(v,params);
        }
        int free=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED);
        actions.measure(free,free);title.measure(free,free);
        int width=Ui.dp(this,getResources().getConfiguration().screenWidthDp)-parent.getPaddingLeft()-parent.getPaddingRight();
        MashTheme.library(title,actions,width);
        row.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        parent.addView(row);
        if(actions.getMeasuredWidth()+title.getMeasuredWidth()+gap<=width)row.addView(actions);
        else {
            HorizontalScrollView scroll=new HorizontalScrollView(this);
            scroll.addView(actions);parent.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        }
    }

    private void quiet(Button b){
        b.setBackground(Ui.pressable(this,android.graphics.Color.TRANSPARENT,Ui.actionRadius(this)));
        b.setTextColor(Ui.TEXT);
    }
    private void libraryOptions(){
        AlertDialog dialog=new AlertDialog.Builder(this).create();
        LinearLayout options=SettingsRow.panel(this,null);
        options.addView(SettingsRow.row(this,ReadLater.label(this),"",v->{dialog.dismiss();RecommendationHistory.show(this,worker,this::open,true);}));
        if(activeList!=null&&activeList.getAdapter() instanceof UnifiedComicCollectionAdapter)
            options.addView(SettingsRow.row(this,OldFavorites.title(this),"",v->{
                dialog.dismiss();
                if(activeList!=null&&activeList.getAdapter() instanceof UnifiedComicCollectionAdapter)
                    oldFavorites=OldFavorites.show(this,worker,((UnifiedComicCollectionAdapter)activeList.getAdapter()).copyItems(),this::open);
            }));
        options.addView(SettingsRow.row(this,LocalizedText.ui(this,"显示","View","表示"),"",v->{dialog.dismiss();chooseCollectionMode();}));
        View sync=SettingsRow.row(this,LocalizedText.ui(this,"刷新书库","Refresh library","ライブラリを更新"),"",v->{
            dialog.dismiss();if(!libraryRefreshing)refreshLibrary(true);
        });
        sync.setEnabled(!libraryRefreshing);sync.setAlpha(libraryRefreshing?.5f:1f);
        options.addView(sync);dialog.setView(options);dialog.show();
    }

    private void library(){
        LinearLayout p=page(false);
        Button history=compact("历史",v->startActivity(new Intent(this,HistoryActivity.class)));history.setSingleLine(true);
        Button shelfButton=compact("书架",v->{showingShelves=true;show();syncShelves();});shelfButton.setTag(AndroidOnboarding.LIBRARY_SHELVES);shelfButton.setSingleLine(true);
        Button more=compact("⋯",v->libraryOptions());more.setTag(AndroidOnboarding.LIBRARY_REFRESH);more.setTextSize(21);
        more.setContentDescription(LocalizedText.ui(this,"书库更多操作","Library options","本棚の操作"));
        libraryHeader(p,history,shelfButton,more);
        libraryRefreshStatus=Ui.text(this,"",12,Ui.MUTED,false);libraryRefreshStatus.setVisibility(View.GONE);p.addView(libraryRefreshStatus);
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint(LocalizedText.ui("搜索标题 / 作者 / 标签 / 分类"));search.setText(libraryQuery);search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);Ui.styleField(search,this);
        librarySearch=search;
        search.setTag("library-search");
        MashDesk.search(search);
        search.setSelection(search.length());
        search.setOnEditorActionListener((v,id,event)->handleLibrarySearchAction(id,event,()->{
            submitLibraryQuery(v.getText().toString());finishLibraryInput();
        }));
        FrameLayout field=new FrameLayout(this);
        field.addView(search,new FrameLayout.LayoutParams(-1,-2));
        int inset=search.getPaddingRight();
        Button clear=compact("×",v->{
            clearLibrarySearch();
        });
        clear.setContentDescription(LocalizedText.ui(this,"清除搜索","Clear search","検索をクリア"));
        clear.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        int size=Ui.dp(this,46);
        field.addView(clear,new FrameLayout.LayoutParams(size,size,Gravity.CENTER_VERTICAL|Gravity.END));
        Runnable updateClear=()->{
            boolean enabled=search.length()!=0||!libraryQuery.isEmpty();
            clear.setVisibility(enabled?View.VISIBLE:View.GONE);
            search.setPadding(search.getPaddingLeft(),search.getPaddingTop(),enabled?size:inset,search.getPaddingBottom());
        };
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){if(search!=librarySearch)return;submitLibraryQuery(s.toString());updateClear.run();}
        });
        updateClear.run();
        android.content.res.Configuration cfg=getResources().getConfiguration();
        boolean wide=UnifiedComicCollectionAdapter.shortWide(cfg.screenWidthDp,cfg.screenHeightDp)
            &&cfg.screenWidthDp>=560*Math.max(1f,cfg.fontScale);
        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        p.addView(bar,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(wide?0:-1,-2,wide?1:0);
        sp.setMargins(0,Ui.dp(this,wide?2:8),wide?Ui.dp(this,8):0,Ui.dp(this,wide?2:6));
        bar.addView(field,sp);

        LinearLayout tools=new LinearLayout(this);tools.setGravity(Gravity.CENTER_VERTICAL);
        Button filter=compact(librarySpec.activeCount()>0?LocalizedText.ui(this,"筛选 · "+librarySpec.activeCount(),"Filters · "+librarySpec.activeCount(),"絞り込み · "+librarySpec.activeCount()):LocalizedText.ui(this,"筛选","Filters","絞り込み"),v->UnifiedLibraryFilterDialog.show(this,librarySpec,libraryFacets,next->{librarySpec=next;librarySpec.favoriteOnly=false;UnifiedFilterStore.save(getSharedPreferences("library-display",MODE_PRIVATE),next);show();}));
        librarySortButton=compact(getString(R.string.library_sort_action)+" ▾",v->chooseLibrarySort());
        libraryUpdatesButton=compact(getString(R.string.library_subscription_updates),v->startActivity(new Intent(this,ReaderSubscriptionsActivity.class)));
        filter.setTag(AndroidOnboarding.FILTER);libraryUpdatesButton.setTag(AndroidOnboarding.UPDATES);
        MashDesk.tools(tools,filter,librarySortButton,libraryUpdatesButton,librarySpec.activeCount()>0);
        tools.addView(filter,new LinearLayout.LayoutParams(0,-2,1));Ui.gap(tools,this,6);
        tools.addView(librarySortButton,new LinearLayout.LayoutParams(0,-2,1));Ui.gap(tools,this,6);
        tools.addView(libraryUpdatesButton,new LinearLayout.LayoutParams(0,-2,1.5f));bar.addView(tools,new LinearLayout.LayoutParams(wide?0:-1,-2,wide?1.35f:0));
        updateLibraryUpdatesButton();

        TextView count=Ui.text(this,"",12.5f,Ui.MUTED,false);count.setGravity(Gravity.RIGHT);p.addView(count);libraryResultCount=count;
        MashDesk.counter(count);
        RecyclerView list=collection(p,collectionMode);renderLibrary(list);refreshLibrary(false);
    }
    static boolean handleLibrarySearchAction(int actionId,KeyEvent key,Runnable submit){
        if(key==null){
            if(actionId!=EditorInfo.IME_ACTION_SEARCH)return false;
            submit.run();return true;
        }
        if((key.getKeyCode()!=KeyEvent.KEYCODE_ENTER&&key.getKeyCode()!=KeyEvent.KEYCODE_NUMPAD_ENTER)||!key.hasNoModifiers())return false;
        // TextView sends hardware Enter as IME_NULL on older Android versions.
        // Consume down/repeats; submit on release before the editor is rebuilt.
        if(key.getAction()==KeyEvent.ACTION_DOWN)return true;
        if(key.getAction()!=KeyEvent.ACTION_UP)return false;
        if(!key.isCanceled())submit.run();
        return true;
    }
    private void updateLibraryUpdatesButton(){
        if(libraryUpdatesButton==null)return;
        if(!unreadCountKnown)return;int n=unreadSubscriptionCount;
        libraryUpdatesButton.setText(n==0?getString(R.string.library_subscription_updates):getString(R.string.library_subscription_updates_count,n>99?"99+":String.valueOf(n)));
        libraryUpdatesButton.setContentDescription(getString(R.string.library_subscription_updates_unread,n));
        MashDesk.updates(libraryUpdatesButton,n>0);
    }
    private static String librarySortLabel(Context context,UnifiedLibraryFilter.Sort sort){
        return sort==UnifiedLibraryFilter.Sort.RANDOM?context.getString(R.string.library_sort_random):LocalizedText.ui(context,UnifiedLibraryFilter.sortLabel(sort));
    }
    private void updateLibrarySortSummary(){
        String label=librarySortLabel(this,librarySpec.sort);
        if(librarySortButton!=null)librarySortButton.setContentDescription(getString(R.string.library_sort_current,label));
        if(libraryResultCount!=null)libraryResultCount.setText(label+" · "+libraryCountText);
    }
    private void chooseLibrarySort(){
        showLibrarySortMenu(this,librarySpec.sort,this::applyLibrarySort);
    }
    static AlertDialog showLibrarySortMenu(Activity context,UnifiedLibraryFilter.Sort current,java.util.function.Consumer<UnifiedLibraryFilter.Sort> choose){
        UnifiedLibraryFilter.Sort[] values=UnifiedLibraryFilter.Sort.values();String[] labels=new String[values.length];int checked=0;
        for(int i=0;i<values.length;i++){labels[i]=librarySortLabel(context,values[i]);if(current==values[i])checked=i;}
        return new AlertDialog.Builder(context).setTitle(context.getString(R.string.library_sort_action))
            .setSingleChoiceItems(labels,checked,(dialog,which)->{dialog.dismiss();choose.accept(values[which]);})
            .setNegativeButton(LocalizedText.ui("取消"),null).show();
    }
    private void applyLibrarySort(UnifiedLibraryFilter.Sort next){
        if(current!=0||showingShelves||activeList==null||!(activeList.getAdapter() instanceof UnifiedComicCollectionAdapter))return;
        UnifiedComicCollectionAdapter adapter=(UnifiedComicCollectionAdapter)activeList.getAdapter();
        List<UnifiedCatalogStore.Entry> visible=adapter.copyItems();
        if(next==UnifiedLibraryFilter.Sort.RANDOM){
            List<String> ids=new ArrayList<>(visible.size());for(UnifiedCatalogStore.Entry entry:visible)ids.add(entry.id);
            librarySpec.shuffle=librarySpec.shuffle.reroll(ids,ThreadLocalRandom.current());
        }
        librarySpec.sort=next;UnifiedFilterStore.save(getSharedPreferences("library-display",MODE_PRIVATE),librarySpec);
        beforeSearch=null;
        if(searchPool!=null)UnifiedLibraryFilter.sortVisible(searchPool,librarySpec);
        UnifiedLibraryFilter.sortVisible(visible,librarySpec);adapter.replace(visible);updateLibrarySortSummary();
        // Keep search text, selection and filters; only an explicitly chosen order jumps to its beginning.
        tabListPosition[0]=0;tabListOffset[0]=0;activeList.stopScroll();
        if(!visible.isEmpty()&&activeList.getLayoutManager() instanceof LinearLayoutManager)
            ((LinearLayoutManager)activeList.getLayoutManager()).scrollToPositionWithOffset(0,0);
    }
    private void showLibraryEmpty(RecyclerView list,boolean noFavorites){
        LinearLayout parent=(LinearLayout)list.getParent();
        LinearLayout card=Ui.card(this);
        boolean searching=!libraryQuery.isEmpty(),filtered=librarySpec.activeCount()>0;
        String label=noFavorites ? LocalizedText.ui(this,"书库里还没有收藏","No favorites yet","お気に入りはまだありません")
                : searching ? LocalizedText.ui(this,"没有匹配的收藏","No matching favorites","一致する作品はありません")
                : LocalizedText.ui(this,"当前筛选没有结果","No matches for these filters","該当する作品はありません");
        MashTheme.empty(card);
        card.addView(Ui.text(this,label,16,Ui.TEXT,true));
        if(noFavorites)card.addView(Ui.text(this,LocalizedText.ui(this,
                "在漫画详情点收藏，或从电脑同步收藏。","Favorite a title in details or sync favorites from Desktop.","作品詳細でお気に入りに追加するか、PC から同期します。"),13,Ui.MUTED,false));
        LinearLayout actions=new LinearLayout(this);
        if(searching)actions.addView(compact(LocalizedText.ui(this,"清除搜索","Clear search","検索をクリア"),
                v->clearLibrarySearch()),new LinearLayout.LayoutParams(0,-2,1));
        if(filtered){
            if(searching)Ui.gap(actions,this,8);
            actions.addView(compact(LocalizedText.ui(this,"清除筛选","Clear filters","絞り込み解除"),
                    v->{librarySpec.clear(); UnifiedFilterStore.save(getSharedPreferences("library-display",MODE_PRIVATE),librarySpec); show();}),
                    new LinearLayout.LayoutParams(0,-2,1));
        }
        if(searching||filtered){actions.setPadding(0,Ui.dp(this,10),0,0);card.addView(actions);}
        ScrollView scroll=new ScrollView(this);scroll.setTag("library-empty");
        scroll.addView(card);
        list.setVisibility(View.GONE);
        parent.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    }
    private void renderLibrary(RecyclerView list){
        UnifiedCatalogStore.Snapshot snapshot=UnifiedCatalogStore.reconcileLocalReferences(this);
        List<UnifiedCatalogStore.Entry> favorites=new ArrayList<>();
        for(UnifiedCatalogStore.Entry e:snapshot.entries())if(e.favorite)favorites.add(e);
        libraryFacets=UnifiedLibraryFilter.facets(favorites);
        UnifiedLibraryFilter.Spec spec=librarySpec.copy();spec.text="";spec.favoriteOnly=false;
        searchPool=PersonalReadingMarks.filterLibrary(this,favorites,spec);
        libraryTotal=favorites.size();
        prepareSearchIndex();updateLibraryMatches(list);reportUsableLibraryOnce();
    }
    private void updateLibraryMatches(RecyclerView list){
        List<UnifiedCatalogStore.Entry> visible=searchIndex==null
            ?UnifiedLibraryFilter.searchWithin(searchPool,libraryQuery):searchIndex.search(searchPool,libraryQuery);
        libraryCountText=(visible.size()==libraryTotal?"":visible.size()+" / ")+libraryTotal+
            LocalizedText.ui(this," 本",libraryTotal==1?" work":" works"," 作品");
        updateLibrarySortSummary();
        LinearLayout parent=(LinearLayout)list.getParent();
        View empty=parent.findViewWithTag("library-empty");
        if(empty!=null)parent.removeView(empty);
        list.stopScroll();list.setVisibility(View.VISIBLE);
        UnifiedComicCollectionAdapter adapter=(UnifiedComicCollectionAdapter)list.getAdapter();
        if(adapter==null){
            adapter=new UnifiedComicCollectionAdapter(this,collectionMode,visible,this::open);
            adapter.setLibraryFields(CardFields.read(prefs,collectionMode));
            list.setAdapter(adapter);
        }else adapter.replace(visible);
        collectionSelection.attach(adapter,visible,false,"");
        if(visible.isEmpty())showLibraryEmpty(list,libraryTotal==0);
        else ((LinearLayoutManager)list.getLayoutManager()).scrollToPositionWithOffset(
            Math.min(tabListPosition[0],visible.size()-1),tabListOffset[0]);
    }
    private void reportUsableLibraryOnce(){if(fullyDrawnReported)return;fullyDrawnReported=true;if(body!=null)body.post(this::reportFullyDrawn);else reportFullyDrawn();}
    private void setLibraryRefreshPhase(String phase,boolean running){setLibraryRefreshPhase(serial,phase,running);}
    private void setLibraryRefreshPhase(int epoch,String phase,boolean running){runOnUiThread(()->{if(epoch!=serial||current!=0||showingShelves||isDestroyed())return;if(libraryRefreshStatus!=null){libraryRefreshStatus.setText(phase);libraryRefreshStatus.setVisibility(phase==null||phase.isEmpty()?View.GONE:View.VISIBLE);}libraryRefreshing=running;});}
    private void refreshLibrary(boolean force){final int id=serial;if(!force&&prefs.getBoolean("libraryRefreshed",false))return;prefs.edit().putBoolean("libraryRefreshed",true).apply();setLibraryRefreshPhase(id,"正在检查书库变化…",true);pending=worker.submit(()->{try{if(BridgeStore.paired(this)){setLibraryRefreshPhase(id,"正在检查电脑端书库…",true);BridgeClient.device(this);UnifiedCatalogStore.refreshDesktop(this);setLibraryRefreshPhase(id,"正在同步收藏与书架…",true);try{FavoriteCacheStore.syncFromDesktop(this,false,(done,total,phase)->setLibraryRefreshPhase(id,phase,true));}catch(Exception ignored){}try{ShelfStore.syncWithDesktop(this);}catch(Exception ignored){}}if(RemoteConfigStore.load(this).configured()){setLibraryRefreshPhase(id,"正在检查远程书库…",true);try{RemoteLibraryClient client=new RemoteLibraryClient(this);UnifiedCatalogStore.refreshRemote(this);FavoriteCacheStore.Snapshot f=FavoriteCacheStore.fromRemote(client.favorites());FavoriteCacheStore.save(this,f.items,false);if(ShelfStore.load(this).activeShelves().isEmpty())try{ShelfStore.save(this,ShelfStore.fromRemote(client.shelves()));}catch(Exception ignored){}}catch(Exception ignored){}}setLibraryRefreshPhase(id,"正在整理本地引用…",true);UnifiedCatalogStore.reconcileLocalReferences(this);runOnUiThread(()->{if(id==serial&&!isDestroyed()&&current==0&&!showingShelves&&activeList!=null){setLibraryRefreshPhase(id,"",false);if(!collectionSelection.active()){captureCurrentViewport();renderLibrary(activeList);}}});}catch(Exception e){setLibraryRefreshPhase(id,"刷新失败 · "+(e.getMessage()==null?"请稍后重试":e.getMessage()),false);}});}
    private void chooseCollectionMode(){
        String[] labels=LocalizedText.ui(new String[]{"列表","网格 · 大（2列）","网格 · 中（3列）","网格 · 小（5列）"});
        int[] modes={0,2,3,5};
        int checked=0;
        for(int i=0;i<modes.length;i++)if(modes[i]==collectionMode)checked=i;
        String layout=labels[checked];
        new AlertDialog.Builder(this).setTitle(LocalizedText.ui("显示方式"))
            .setSingleChoiceItems(labels,checked,(d,which)->{
                collectionMode=modes[which];
                prefs.edit().putInt("collectionMode",collectionMode).apply();
                d.dismiss();show();
            })
            .setNeutralButton(CardFields.label(this),(d,i)->CardFields.choose(this,prefs,collectionMode,layout,()->{
                if(activeList!=null&&activeList.getAdapter() instanceof UnifiedComicCollectionAdapter)
                    ((UnifiedComicCollectionAdapter)activeList.getAdapter()).setLibraryFields(CardFields.read(prefs,collectionMode));
            })).show();
    }

    private void shelfOptions(ShelfStore.Shelf shelf){
        AlertDialog dialog=new AlertDialog.Builder(this).create();
        LinearLayout panel=SettingsRow.panel(this,null);
        TextView name=Ui.rawText(this,shelf.name,14,Ui.MUTED,true);
        name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(Ui.dp(this,16),0,0,Ui.dp(this,8));panel.addView(name);
        panel.addView(SettingsRow.row(this,LocalizedText.ui(this,"显示","View","表示"),"",v->{dialog.dismiss();chooseCollectionMode();}));
        panel.addView(SettingsRow.row(this,LocalizedText.ui(this,"重命名书架","Rename shelf","本棚名を変更"),"",v->{dialog.dismiss();renameShelf(shelf);}));
        panel.addView(SettingsRow.row(this,LocalizedText.ui(this,"删除书架","Delete shelf","本棚を削除"),"",v->{dialog.dismiss();deleteShelf(shelf);}));
        dialog.setView(panel);dialog.show();
    }
    private void shelves(){
        LinearLayout p=page(false);
        Button back=compact("返回",v->{showingShelves=false;show();});
        ShelfStore.Snapshot snapshot=ShelfStore.load(this);List<ShelfStore.Shelf> shelves=snapshot.activeShelves();if(shelves.isEmpty()){titleRow(p,"书架",back);TextView empty=Ui.text(this,"还没有书架",15,Ui.MUTED,false);empty.setGravity(Gravity.CENTER);empty.setPadding(0,Ui.dp(this,80),0,Ui.dp(this,16));p.addView(empty);p.addView(compact("新建书架",v->createShelf()));return;}ShelfStore.Shelf active=null;for(ShelfStore.Shelf s:shelves)if(s.id.equals(activeShelfId)){active=s;break;}if(active==null)active=shelves.get(0);activeShelfId=active.id;prefs.edit().putString("activeShelfId",activeShelfId).apply();
        ShelfStore.Shelf selected=active;
        Button create=compact("＋",v->createShelf());
        create.setContentDescription(LocalizedText.ui(this,"新建书架","Create shelf","本棚を作成"));
        Button more=compact("⋯",v->shelfOptions(selected));more.setTextSize(21);
        more.setContentDescription(LocalizedText.ui(this,"书架选项","Shelf options","本棚の設定")+" · "+active.name);
        titleRow(p,"书架",back,create,more);
        HorizontalScrollView scroller=new HorizontalScrollView(this);LinearLayout tabs=new LinearLayout(this);tabs.setPadding(0,Ui.dp(this,6),0,Ui.dp(this,4));for(ShelfStore.Shelf s:shelves){Button b=compact(s.name+(s.id.equals(activeShelfId)?" ✓":""),v->{activeShelfId=s.id;prefs.edit().putString("activeShelfId",activeShelfId).apply();show();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,0,Ui.dp(this,6),0);tabs.addView(b,lp);
            if(s.id.equals(activeShelfId))scroller.post(()->scroller.scrollTo(Math.max(0,b.getLeft()-(scroller.getWidth()-b.getWidth())/2),0));}scroller.addView(tabs);p.addView(scroller);LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.addView(Ui.rawText(this,LocalizedText.ui(this,active.activeItems().size()+" 本",active.activeItems().size()+" works",active.activeItems().size()+" 作品"),13,Ui.MUTED,false),new LinearLayout.LayoutParams(0,-2,1));
        if(!active.activeItems().isEmpty()){
            bar.addView(compact(LocalizedText.ui(this,"加书","Add","追加"),v->addBooks(selected)));
            p.addView(bar);
        }
        if(active.activeItems().isEmpty()){
            TextView hint=Ui.text(this,LocalizedText.ui(this,"这个书架还是空的","This shelf is empty","この本棚は空です"),15,Ui.MUTED,false);
            hint.setGravity(Gravity.CENTER);hint.setPadding(0,Ui.dp(this,48),0,Ui.dp(this,12));p.addView(hint);
            p.addView(compact(LocalizedText.ui(this,"从书库加书","Add from library","ライブラリから追加"),v->addBooks(selected)));
            return;
        }
        RecyclerView list=collection(p,collectionMode);List<UnifiedCatalogStore.Entry> entries=new ArrayList<>();UnifiedCatalogStore.Snapshot catalog=UnifiedCatalogStore.load(this);for(ShelfStore.Item item:active.activeItems()){UnifiedCatalogStore.Entry e=catalog.byId.get(item.comicId);if(e==null){e=new UnifiedCatalogStore.Entry(item.comicId,item.title,item.author);e.canonicalAuthor=item.canonicalAuthor;e.tags.addAll(item.tags);e.categories.addAll(item.categories);e.finished=item.finished;e.knownPictures=item.knownPictures;e.inShelf=true;}entries.add(e);}UnifiedComicCollectionAdapter adapter=new UnifiedComicCollectionAdapter(this,collectionMode,entries,this::open);adapter.setLibraryFields(CardFields.read(prefs,collectionMode));list.setAdapter(adapter);collectionSelection.attach(adapter,entries,true,activeShelfId);restoreListPosition(list,0);}
    private void createShelf(){final EditText input=new EditText(this);input.setHint(LocalizedText.ui("书架名称"));Ui.styleField(input,this);new AlertDialog.Builder(this).setTitle(LocalizedText.ui("新建书架")).setView(input).setNegativeButton(LocalizedText.ui("取消"),null).setPositiveButton(LocalizedText.ui("创建"),(d,w)->{try{ShelfStore.Shelf shelf=ShelfStore.create(this,input.getText().toString());activeShelfId=shelf.id;prefs.edit().putString("activeShelfId",activeShelfId).apply();syncShelves();show();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}}).show();}
    private void renameShelf(ShelfStore.Shelf shelf){final EditText input=new EditText(this);input.setText(shelf.name);Ui.styleField(input,this);new AlertDialog.Builder(this).setTitle(LocalizedText.ui("重命名书架")).setView(input).setNegativeButton(LocalizedText.ui("取消"),null).setPositiveButton(LocalizedText.ui("保存"),(d,w)->{try{ShelfStore.rename(this,shelf.id,input.getText().toString());syncShelves();show();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}}).show();}
    private void deleteShelf(ShelfStore.Shelf shelf){new AlertDialog.Builder(this).setTitle(LocalizedText.ui("删除“")+shelf.name+"”？").setMessage(LocalizedText.ui("只删除书架，不删除漫画。")) .setNegativeButton(LocalizedText.ui("取消"),null).setPositiveButton(LocalizedText.ui("删除"),(d,w)->{ShelfStore.delete(this,shelf.id);activeShelfId="";syncShelves();show();}).show();}
    private void addBooks(ShelfStore.Shelf target){
        ShelfBookPicker.show(this,target,items->{
            ShelfStore.setMemberships(this,target.id,items,true);
            show();syncShelves();
        });
    }
    private void syncShelves(){
        if(!BridgeStore.paired(this))return;
        worker.submit(()->{
            try{
                BridgeClient.device(this);ShelfStore.syncWithDesktop(this);
                runOnUiThread(()->{
                    if(showingShelves&&!isFinishing()&&!isDestroyed()&&!collectionSelection.active())show();
                });
            }catch(Exception ignored){}
        });
    }

    @Override public void addSelectedToShelf(List<UnifiedCatalogStore.Entry> entries){
        if(entries==null||entries.isEmpty())return;
        List<ShelfStore.Shelf> shelves=ShelfStore.load(this).activeShelves();
        List<ShelfStore.Shelf> choices=new ArrayList<>();
        for(ShelfStore.Shelf shelf:shelves)if(!showingShelves||!shelf.id.equals(activeShelfId))choices.add(shelf);
        String[] labels=new String[choices.size()+1];for(int i=0;i<choices.size();i++)labels[i]=choices.get(i).name;labels[labels.length-1]="＋ 新建书架";
        new AlertDialog.Builder(this).setTitle("将 "+entries.size()+" 本加入书架").setItems(labels,(d,w)->{
            if(w==choices.size()){createShelfForSelection(entries);return;}
            ShelfStore.Shelf target=choices.get(w);ShelfStore.setMemberships(this,target.id,entries,true);if(collectionSelection!=null)collectionSelection.finish();Toast.makeText(this,"已加入“"+target.name+"”",Toast.LENGTH_SHORT).show();if(BridgeStore.paired(this))syncShelves();else if(showingShelves)show();
        }).setNegativeButton(LocalizedText.ui("取消"),null).show();
    }
    private void createShelfForSelection(List<UnifiedCatalogStore.Entry> entries){
        EditText input=new EditText(this);input.setHint(LocalizedText.ui("书架名称"));Ui.styleField(input,this);
        new AlertDialog.Builder(this).setTitle(LocalizedText.ui("新建书架")).setView(input).setNegativeButton(LocalizedText.ui("取消"),null).setPositiveButton(LocalizedText.ui("创建"),(d,w)->{try{ShelfStore.Shelf shelf=ShelfStore.create(this,input.getText().toString());ShelfStore.setMemberships(this,shelf.id,entries,true);if(collectionSelection!=null)collectionSelection.finish();Toast.makeText(this,"已将 "+entries.size()+" 本加入“"+shelf.name+"”",Toast.LENGTH_SHORT).show();if(BridgeStore.paired(this))syncShelves();else if(showingShelves)show();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}}).show();
    }
    @Override public void removeSelectedFromShelf(String shelfId,List<UnifiedCatalogStore.Entry> entries){
        if(entries==null||entries.isEmpty()||shelfId==null||shelfId.isEmpty())return;String shelfName="当前书架";for(ShelfStore.Shelf shelf:ShelfStore.load(this).activeShelves())if(shelf.id.equals(shelfId)){shelfName=shelf.name;break;}final String name=shelfName;
        new AlertDialog.Builder(this).setTitle("从“"+name+"”移出 "+entries.size()+" 本？").setMessage("只移出书架，不会取消收藏或删除漫画。").setNegativeButton(LocalizedText.ui("取消"),null).setPositiveButton("移出",(d,w)->{ShelfStore.setMemberships(this,shelfId,entries,false);if(collectionSelection!=null)collectionSelection.finish();Toast.makeText(this,"已从“"+name+"”移出",Toast.LENGTH_SHORT).show();if(BridgeStore.paired(this))syncShelves();show();}).show();
    }
    @Override public void removeSelectedFavorites(List<UnifiedCatalogStore.Entry> entries){
        if(entries==null||entries.isEmpty())return;List<UnifiedCatalogStore.Entry> selected=new ArrayList<>(entries);
        new AlertDialog.Builder(this).setTitle("取消收藏 "+selected.size()+" 本？").setMessage("会按各来源取消收藏；已经下载的文件和书架记录不会删除。").setNegativeButton(LocalizedText.ui("取消"),null).setPositiveButton("取消收藏",(d,w)->{if(collectionSelection!=null)collectionSelection.finish();Toast.makeText(this,"正在取消 "+selected.size()+" 本收藏…",Toast.LENGTH_SHORT).show();worker.submit(()->batchRemoveFavorites(selected));}).show();
    }
    private void batchRemoveFavorites(List<UnifiedCatalogStore.Entry> entries){
        LinkedHashSet<String> picaRemoved=new LinkedHashSet<>(),ehLocalRemoved=new LinkedHashSet<>(),ehRemoteRemoved=new LinkedHashSet<>();int success=0,failed=0;PicaClient pica=new PicaClient(this);EhClient eh=new EhClient(this);
        int processed=0,total=entries.size();for(UnifiedCatalogStore.Entry entry:entries){setLibraryRefreshPhase("正在取消收藏 · "+processed+" / "+total,true);boolean ok=true;try{if(EhClient.isEhId(entry.id)){if(entry.ehFavorite){eh.setRemoteFavorite(entry.id,false);ehRemoteRemoved.add(entry.id);}if(entry.localFavorite)ehLocalRemoved.add(entry.id);}else{pica.setFavorite(entry.id,false);picaRemoved.add(entry.id);}}catch(Exception ignored){ok=false;}if(ok)success++;else failed++;processed++;setLibraryRefreshPhase("正在取消收藏 · "+processed+" / "+total,true);}
        if(!picaRemoved.isEmpty())FavoriteCacheStore.removeLocalFavorites(this,picaRemoved);if(!ehLocalRemoved.isEmpty()||!ehRemoteRemoved.isEmpty())EhFavoriteStore.removeFavorites(this,ehLocalRemoved,ehRemoteRemoved);
        final int done=success,errors=failed;runOnUiThread(()->{if(isDestroyed())return;show();Toast.makeText(this,errors==0?"已取消 "+done+" 本收藏":"已取消 "+done+" 本；"+errors+" 本失败，可稍后重试",errors==0?Toast.LENGTH_SHORT:Toast.LENGTH_LONG).show();});
    }

    private void recommendations(){
        LinearLayout p=page(true);
        RecommendationProgressPanel progress=new RecommendationProgressPanel(this,()->{if(current==1&&!isDestroyed()&&!isFinishing())show();});
        Button preferences=compact(LocalizedText.ui(this,"更多","More","その他"),null);preferences.setTag(AndroidOnboarding.RECOMMEND_PREFERENCES);
        quiet(preferences);
        PortableRecommendationPackageStore.Snapshot portable=PortableRecommendationPackageStore.load(this);
        boolean ready=portable.available()||PicaClient.available(this),paired=BridgeStore.paired(this);
        NativeRecommendationStore.Snapshot stored=NativeRecommendationStore.load(this);
        NativeRecommendationStore.Snapshot snapshot=RecommendationPolicyStore.applyLocalPolicy(this,stored);
        recommendationVisibleSnapshot=snapshot;
        boolean cachedOnly=!ready&&snapshot.available();
        Button refresh;
        if(ready)refresh=compact(LocalizedText.ui(this,"生成新一轮","New round","新しいラウンド"),v->refreshRecommendations(progress));
        else if(cachedOnly)refresh=compact(LocalizedText.ui(this,"新一轮","New round","次の候補"),v->chooseRoundSource(paired));
        else refresh=paired?compact("同步候选基础",v->startActivity(new Intent(this,RecommendationSyncActivity.class))):
            compact("连接电脑",v->startActivity(new Intent(this,PairingActivity.class)));
        refresh.setTag(AndroidOnboarding.RECOMMEND_BUILD);
        if(ready||cachedOnly)titleRow(p,"为你推荐",preferences,refresh);else titleRow(p,"为你推荐",preferences);
        p.addView(progress);

        LinearLayout statusCard=SettingsRow.panel(this,null);
        statusCard.addView(SettingsRow.statusLine(this,"运行节点",Ui.text(this,"Android 本机",12,Ui.TEXT,true)));
        statusCard.addView(SettingsRow.statusLine(this,"当前轮次",Ui.text(this,stored.cycleId.isEmpty()?"尚未生成":stored.readerOrdinal>0?"第 "+stored.readerOrdinal+" 轮":"历史推荐",12,Ui.MUTED,true)));
        statusCard.addView(SettingsRow.statusLine(this,"候选基础",Ui.rawText(this,portable.available()?LocalizedText.ui(this,portable.candidates.size()+" 个 · "+portable.reservoirGeneration.substring(0,Math.min(8,portable.reservoirGeneration.length())),portable.candidates.size()+" items · "+portable.reservoirGeneration.substring(0,Math.min(8,portable.reservoirGeneration.length())),portable.candidates.size()+" 件 · "+portable.reservoirGeneration.substring(0,Math.min(8,portable.reservoirGeneration.length()))):LocalizedText.ui(this,"尚未同步","Not synced yet","未同期"),12,Ui.MUTED,true)));
        statusCard.addView(SettingsRow.statusLine(this,"本次 Session",Ui.rawText(this,LocalizedText.ui(this,RecommendationEvidenceStore.sessionCount(this)+" 条行为 · 仅手机",RecommendationEvidenceStore.sessionCount(this)+" behaviors · phone only",RecommendationEvidenceStore.sessionCount(this)+" 件の行動 · スマートフォンのみ"),12,Ui.MUTED,true)));
        preferences.setOnClickListener(v->{
            String info=LocalizedText.ui(this,"推荐依据与状态","Recommendation details","おすすめの情報");
            String[] actions={RecommendationHistory.label(this),ReadLater.label(this),NextRoundChoice.label(this),
                LocalizedText.ui(this,"推荐偏好","Preferences","おすすめ設定"),info};
            if(portable.available()){
                actions=java.util.Arrays.copyOf(actions,actions.length+1);
                actions[actions.length-1]=LocalizedText.ui(this,"仅用缓存生成新一轮","New round from cache only","キャッシュだけで新しいラウンド");
            }
            new AlertDialog.Builder(this).setItems(actions,(d,i)->{
                if(i<2)RecommendationHistory.show(this,worker,this::open,i==1);
                else if(i==2)NextRoundChoice.show(this,worker);
                else if(i==3)startActivity(new Intent(this,RecommendationStyleActivity.class));
                else if(i==5){
                    if(!PortableRecommendationPackageStore.load(this).available()){
                        Toast.makeText(this,LocalizedText.ui(this,"请先同步候选","Sync candidates first","候補を同期してください"),Toast.LENGTH_SHORT).show();
                        return;
                    }
                    NativeRecommendationJobs.refreshCached(this);
                    progress.begin();
                }
                else{
                    if(statusCard.getParent() instanceof android.view.ViewGroup)
                        ((android.view.ViewGroup)statusCard.getParent()).removeView(statusCard);
                    new AlertDialog.Builder(this).setTitle(info).setView(statusCard)
                        .setPositiveButton(android.R.string.ok,null).show();
                }
            }).show();
        });

        if(!ready&&!snapshot.available()){
            MashTheme.empty(p);
            TextView hint=Ui.rawText(this,paired?
                LocalizedText.ui(this,"从电脑同步后，就能在手机上选书。","Sync from your computer to get recommendations.","パソコンと同期しておすすめを表示します。"):
                LocalizedText.ui(this,"从电脑同步推荐，或登录 Pica 在手机上生成。","Sync from your computer or sign in to Pica to start.","パソコンと同期するか、Pica にログインして開始します。"),14,Ui.MUTED,false);
            hint.setPadding(0,Ui.dp(this,14),0,Ui.dp(this,18));p.addView(hint);
            p.addView(refresh);
            if(!paired){
                Button account=compact(LocalizedText.ui(this,"登录 Pica","Sign in to Pica","Pica にログイン"),v->startActivity(new Intent(this,PicaAccountActivity.class)));
                account.setTag("recommend-pica-setup");quiet(account);p.addView(account);
            }
            return;
        }
        if(!snapshot.available()){
            TextView t=Ui.text(this,stored.available()?"当前候选已被本机反馈或屏蔽规则耗尽。":("NO_UNSEEN_MATCH".equals(stored.readiness)?"没有符合条件的未展示作品。不会用旧书凑满。":"还没有手机本地推荐周期。"),14,Ui.MUTED,false);
            t.setPadding(0,Ui.dp(this,12),0,Ui.dp(this,10));p.addView(t);
            p.addView(Ui.text(this,LocalizedText.ui(this,"点右上角「生成新一轮」开始。","Tap New round to begin.","右上の「新しいラウンド」から開始します。"),13,Ui.MUTED,false));
            return;
        }
        TextView sourceView=Ui.rawText(this,LocalizedText.ui(this,"手机独立排序 · Lifetime / Recent / Session / Explicit","Phone-local ranking · Lifetime / Recent / Session / Explicit","スマートフォン独立順位付け · Lifetime / Recent / Session / Explicit")+(portable.available()?LocalizedText.ui(this," · 已接入同步候选基础"," · synced candidate base connected"," · 同期済み候補基盤を利用"):""),12,Ui.MUTED,false);
        sourceView.setPadding(0,0,0,Ui.dp(this,6));statusCard.addView(sourceView);
        LinearLayout pager=new LinearLayout(this);pager.setGravity(Gravity.CENTER_VERTICAL);
        if(snapshot.batches.size()>1)pager.addView(compact("上一页",v->switchHomeRecommendationBatch(-1)),new LinearLayout.LayoutParams(0,-2,1));
        recommendationBatchLabel=Ui.text(this,"",13,Ui.MUTED,false);recommendationBatchLabel.setGravity(Gravity.CENTER);pager.addView(recommendationBatchLabel,new LinearLayout.LayoutParams(0,-1,1));
        if(snapshot.batches.size()>1)pager.addView(compact("下一页",v->switchHomeRecommendationBatch(1)),new LinearLayout.LayoutParams(0,-2,1));
        p.addView(pager);

        recommendationCatalog=UnifiedCatalogStore.load(this);
        recommendationBatchList=new LinearLayout(this);recommendationBatchList.setOrientation(LinearLayout.VERTICAL);p.addView(recommendationBatchList);
        seenUndo.clear();
        renderHomeRecommendationBatch(snapshot);
    }

    private void chooseRoundSource(boolean paired){
        String desktop=paired?LocalizedText.ui(this,"从电脑同步","Sync from computer","パソコンから同期"):
                LocalizedText.ui(this,"连接电脑","Connect computer","パソコンに接続");
        String account=LocalizedText.ui(this,"登录 Pica","Sign in to Pica","Pica にログイン");
        new AlertDialog.Builder(this).setTitle(LocalizedText.ui(this,"新一轮推荐","New recommendations","新しいおすすめ"))
            .setItems(new String[]{desktop,account},(dialog,index)->{
                Class<?> target=index==1?PicaAccountActivity.class:paired?RecommendationSyncActivity.class:PairingActivity.class;
                startActivity(new Intent(this,target));
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void switchHomeRecommendationBatch(int delta){
        if(recommendationBatchList==null||recommendationBatchLabel==null)return;
        NativeRecommendationStore.Snapshot visible=RecommendationPolicyStore.moveVisibleBatch(this,delta,
                recommendationVisibleSnapshot==null?null:recommendationVisibleSnapshot.cycleId);
        if(visible==null){show();return;}
        recommendationVisibleSnapshot=visible;
        seenUndo.clear();
        renderHomeRecommendationBatch(visible);
        tabScrollY[1]=0;
        if(activeScroll!=null)activeScroll.scrollTo(0,0);
    }

    private final Map<String,Boolean> seenUndo=new HashMap<>();
    private void renderHomeRecommendationBatch(NativeRecommendationStore.Snapshot snapshot){
        if(recommendationBatchList==null||recommendationBatchLabel==null)return;
        recommendationBatchLabel.setText(LocalizedText.ui(this,(snapshot.readerOrdinal>0?"第 "+snapshot.readerOrdinal+" 轮 · ":"")+"第 "+(snapshot.batchIndex+1)+" / "+snapshot.batches.size()+" 页","Page "+(snapshot.batchIndex+1)+" / "+snapshot.batches.size(),(snapshot.batchIndex+1)+" / "+snapshot.batches.size()+" ページ"));
        MashDesk.pages(recommendationBatchLabel,snapshot.batchIndex,snapshot.batches.size());
        recommendationBatchList.removeAllViews();
        int destination=RecommendationPolicyStore.adjacent(snapshot,1);
        boolean canTurn=destination!=snapshot.batchIndex;
        android.view.ViewGroup pager=(android.view.ViewGroup)recommendationBatchLabel.getParent();
        if(pager!=null)for(int i=0;i<pager.getChildCount();i++){
            View child=pager.getChildAt(i);
            if(child!=recommendationBatchLabel)child.setVisibility(canTurn?View.VISIBLE:View.GONE);
        }
        if(!canTurn&&snapshot.current().isEmpty())recommendationBatchList.addView(Ui.text(this,LocalizedText.ui(this,
                "本轮已没有可显示的作品。可以调整屏蔽或订阅，或生成新一轮。",
                "No works left this round. Review exclusions or start a new round.",
                "このラウンドに表示できる作品はありません。除外設定を確認するか、新しいラウンドを開始してください。"),13,Ui.MUTED,false));
        else if(snapshot.current().isEmpty())recommendationBatchList.addView(Ui.text(this,LocalizedText.ui(this,"本页已因订阅或屏蔽而清空。其他页不变，可以继续翻页。","Nothing left on this page after your exclusions. Other pages are unchanged.","購読やブロックのため、このページは空です。他のページは変わりません。"),13,Ui.MUTED,false));
        final LinearLayout receiptView=recommendationBatchList;final int receiptSerial=serial;
        RecommendationPageReceipt.afterDraw(this,receiptView,snapshot,()->serial==receiptSerial&&current==1&&recommendationBatchList==receiptView&&recommendationVisibleSnapshot==snapshot);
        UnifiedCatalogStore.Snapshot catalog=recommendationCatalog==null?UnifiedCatalogStore.load(this):recommendationCatalog;
        for(NativeRecommendationStore.Item item:snapshot.current()){
            UnifiedCatalogStore.Entry e=catalog.byId.get(item.comicId);
            if(e==null){e=new UnifiedCatalogStore.Entry(item.comicId,item.title,item.author);e.tags.addAll(item.tags);e.categories.addAll(item.categories);}
            LinearLayout card=Ui.card(this);card.setOrientation(LinearLayout.HORIZONTAL);
            ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);cover.setBackgroundColor(Ui.PLACEHOLDER);card.addView(cover,new LinearLayout.LayoutParams(Ui.dp(this,86),Ui.dp(this,122)));
            LinearLayout copy=new LinearLayout(this);copy.setOrientation(LinearLayout.VERTICAL);copy.setPadding(Ui.dp(this,12),0,0,0);
            copy.addView(Ui.text(this,item.title,16,Ui.TEXT,true));
            TextView seenBadge=ReadingStatusBadge.make(this,11);ReadingStatusBadge.bind(seenBadge,item.comicId);copy.addView(seenBadge);
            copy.addView(Ui.text(this,item.author,12,Ui.MUTED,false));
            if(item.reason!=null&&!item.reason.trim().isEmpty()&&!"来自已同步候选池的本机重排".equals(item.reason.trim())){
                TextView why=Ui.text(this,item.reason,12,Ui.PRIMARY,false);why.setPadding(0,Ui.dp(this,6),0,0);copy.addView(why);
            }
            String sentiment=RecommendationFeedbackStore.sentiment(this,item.comicId);boolean liked="like".equals(sentiment),disliked="dislike".equals(sentiment);
            if(disliked)cover.setAlpha(.55f);
            LinearLayout feedback=new LinearLayout(this);feedback.setPadding(0,Ui.dp(this,8),0,0);
            UnifiedCatalogStore.Entry target=e;
            if(seenUndo.containsKey(item.comicId)){
                seenBadge.setVisibility(Boolean.TRUE.equals(seenUndo.get(item.comicId))?View.INVISIBLE:View.GONE);
                Button undo=compact(LocalizedText.ui(this,"已看过 · 撤销","Seen · Undo","既読 · 取り消す"),v->{
                    if(snapshot!=recommendationVisibleSnapshot||!seenUndo.containsKey(item.comicId))return;
                    RecommendationPolicyStore.setItemDisposition(this,item.comicId,"already_seen",false,0);
                    seenUndo.remove(item.comicId);
                    refreshCurrentRecommendationFeedback();
                });
                undo.setTag("undo-seen:"+item.comicId);
                feedback.addView(undo,new LinearLayout.LayoutParams(-1,Ui.dp(this,48)));
            }else{
                boolean reversible=RecommendationFeedbackStore.canUndo(this,item.comicId);
                String undoLabel=LocalizedText.ui(this,"撤销本次反馈","Undo feedback","評価を元に戻す");
                icon(feedback,R.drawable.action_like,liked&&reversible?undoLabel:LocalizedText.ui(this,liked?"已喜欢":"喜欢","Like","好き"),liked,v->recommendationFeedback(item,"like"));
                icon(feedback,R.drawable.action_dislike,disliked&&reversible?undoLabel:LocalizedText.ui(this,disliked?"已不喜欢":"不喜欢","Dislike","好みでない"),disliked,v->recommendationFeedback(item,"dislike"));
                icon(feedback,R.drawable.action_seen,LocalizedText.ui(this,"看过","Already seen","既読"),false,v->{
                    if(snapshot!=recommendationVisibleSnapshot||seenUndo.containsKey(item.comicId))return;
                    boolean prior=PersonalReadingMarks.seen(this,item.comicId);
                    RecommendationPolicyStore.setItemDisposition(this,item.comicId,"already_seen",true,0);
                    seenUndo.put(item.comicId,prior);
                    refreshCurrentRecommendationFeedback();
                }).setTag("mark-seen:"+item.comicId);
                icon(feedback,R.drawable.action_options,LocalizedText.ui(this,"更多","More","その他"),false,v->RecommendationItemControlDialog.show(this,target,this::show));
            }
            copy.addView(feedback);
            card.addView(copy,new LinearLayout.LayoutParams(0,-2,1));card.setOnClickListener(v->openRecommendation(target));CoverRepository.load(this,cover,e,Ui.PLACEHOLDER);recommendationBatchList.addView(card);
        }
        if(canTurn && snapshot.current().size()>2){
            int next=destination+1;
            String label=next==1
                ?LocalizedText.ui(this,"回到第 1 页","Back to page 1","1 ページに戻る")
                :LocalizedText.ui(this,"下一页 · "+next+" / "+snapshot.batches.size(),
                    "Next · "+next+" / "+snapshot.batches.size(),"次へ · "+next+" / "+snapshot.batches.size());
            Button advance=compact(label,v->{
                if(snapshot!=recommendationVisibleSnapshot)return;
                switchHomeRecommendationBatch(1);
            });
            advance.setTag("recommend-page-end");
            recommendationBatchList.addView(advance,new LinearLayout.LayoutParams(-1,-2));
        }
    }

    private void refreshRecommendations(RecommendationProgressPanel progress){
        PortableRecommendationPackageStore.Snapshot portable=PortableRecommendationPackageStore.load(this);
        if(PicaClient.available(this)||portable.available()){
            NativeRecommendationJobs.refresh(this);
            progress.begin();
            return;
        }
        if(BridgeStore.paired(this)){
            Toast.makeText(this,LocalizedText.ui("先同步候选基础；同步不会替换当前手机推荐周期"),Toast.LENGTH_LONG).show();
            startActivity(new Intent(this,RecommendationSyncActivity.class));
            return;
        }
        Toast.makeText(this,LocalizedText.ui("请先连接电脑或配置可用的在线来源"),Toast.LENGTH_LONG).show();
    }

    private void refreshCurrentRecommendationFeedback(){if(recommendationVisibleSnapshot!=null&&recommendationBatchList!=null&&recommendationBatchLabel!=null)renderHomeRecommendationBatch(recommendationVisibleSnapshot);}
    private void recommendationFeedback(NativeRecommendationStore.Item item,String sentiment){
        if(sentiment.equals(RecommendationFeedbackStore.sentiment(this,item.comicId))){
            boolean undone=RecommendationFeedbackStore.undo(this,item.comicId,sentiment);
            refreshCurrentRecommendationFeedback();
            if(feedbackToast!=null)feedbackToast.cancel();
            feedbackToast=Toast.makeText(this,undone?
                LocalizedText.ui(this,"已撤销本次反馈","Feedback undone","評価を元に戻しました"):
                LocalizedText.ui(this,"只能撤销本机尚未发送的新反馈","Only unsent new feedback can be undone","未送信の新しい評価のみ取り消せます"),Toast.LENGTH_SHORT);
            feedbackToast.show();return;
        }
        RecommendationFeedbackStore.setItemSentiment(this,item,sentiment);
        refreshCurrentRecommendationFeedback();
        if(!RecommendationFeedbackStore.askReasons(this)){
            if(feedbackToast!=null)feedbackToast.cancel();
            String summary="like".equals(sentiment)
                    ?LocalizedText.ui(this,"已喜欢 · 再点撤销","Liked · Tap again to undo","好き · 再タップで戻す")
                    :LocalizedText.ui(this,"不喜欢这本 · 再点撤销","Disliked · Tap again to undo","好みでない · 再タップで戻す");
            feedbackToast=Toast.makeText(this,summary,Toast.LENGTH_SHORT);
            feedbackToast.show();
            return;
        }
        String[] labels={"画风","题材 / 标签","作者","角色 / IP","已经看过","推荐太重复"};String[] keys={"style","topic","author","character","already_seen","repetitive"};boolean[] checked=new boolean[labels.length];new AlertDialog.Builder(this).setTitle("like".equals(sentiment)?LocalizedText.ui("为什么喜欢？（可选）"):LocalizedText.ui("为什么不喜欢？（可选）")).setMultiChoiceItems(LocalizedText.ui(labels),checked,(d,which,value)->checked[which]=value).setNegativeButton(LocalizedText.ui("跳过"),(d,w)->refreshCurrentRecommendationFeedback()).setPositiveButton(LocalizedText.ui("保存原因"),(d,w)->{List<String> reasons=new ArrayList<>();for(int i=0;i<keys.length;i++)if(checked[i])reasons.add(keys[i]);RecommendationFeedbackStore.setReasons(this,item.comicId,sentiment,reasons);refreshCurrentRecommendationFeedback();}).setOnCancelListener(d->refreshCurrentRecommendationFeedback()).show();}
    private Toast feedbackToast;

    private void openOnlineSource(String sourceMode){
        Intent i=new Intent(this,PicaBrowseActivity.class);
        i.putExtra("sourceMode",sourceMode);
        startActivity(i);
    }

    private void onlineEntry(){
        LinearLayout p=page(true);titleRow(p,"在线");
        boolean pica=PicaClient.available(this);
        boolean eh=EhClient.accountAvailable(this);
        EhCapabilityStore.Snapshot exh=EhCapabilityStore.load(this);
        p.addView(SettingsRow.row(this,"全部来源","Pica + E-H"+(exh.available()?" + ExH":""),v->openOnlineSource("all")));
        p.addView(SettingsRow.row(this,"Pica",pica?"可用":"未登录",v->openOnlineSource("pica")));
        p.addView(SettingsRow.row(this,"E-Hentai",eh?"账号已连接":"游客可浏览",v->openOnlineSource("eh")));
        p.addView(SettingsRow.row(this,"ExHentai",exh.available()?"可用":"可选扩展",v->openOnlineSource("exh")));
        p.addView(SettingsRow.row(this,LocalizedText.ui(this,"JM（测试）","JM (test)","JM（テスト）"),LocalizedText.ui(this,"独立浏览","Browse separately","個別に閲覧"),v->openOnlineSource(SourceCapabilities.JM.id)));
        p.addView(SettingsRow.row(this,"账号与来源","管理登录与连接",v->startActivity(new Intent(this,AccountSourcesActivity.class))));
    }

    private void settingsEntry(){
        LinearLayout p=page(true);titleRow(p,"设置");
        boolean paired=BridgeStore.paired(this);
        boolean pica=PicaAccountStore.load(this).configured();
        boolean eh=EhAccountStore.load(this).configured();
        LinearLayout languageRow=SettingsRow.row(this,getString(R.string.settings_language),getString(R.string.settings_language_summary),v->startActivity(new Intent(this,LanguageActivity.class)));languageRow.setTag(AndroidOnboarding.SETTINGS_LANGUAGE);p.addView(languageRow);
        p.addView(SettingsRow.row(this,"账号与来源",(pica||eh)?"本机已配置":"",v->startActivity(new Intent(this,AccountSourcesActivity.class))));
        LinearLayout pairRow=SettingsRow.row(this,"连接电脑",paired?"已连接":"未连接",v->startActivity(new Intent(this,PairingActivity.class)));pairRow.setTag(AndroidOnboarding.SETTINGS_PAIR);p.addView(pairRow);
        p.addView(SettingsRow.row(this,"存储与下载","目录 / WebDAV / 下载策略",v->startActivity(new Intent(this,StorageHubActivity.class))));
        p.addView(SettingsRow.row(this,"个性化",ThemeStore.label(this),v->startActivity(new Intent(this,AppearanceActivity.class))));
        LinearLayout recommendRow=SettingsRow.row(this,"推荐与画风",paired?"独立运行 · 可同步":"本机独立运行",v->startActivity(new Intent(this,RecommendationStyleActivity.class)));recommendRow.setTag(AndroidOnboarding.SETTINGS_RECOMMEND);p.addView(recommendRow);
        p.addView(SettingsRow.row(this,"数据与缓存","缓存与本地数据",v->startActivity(new Intent(this,StorageSettingsActivity.class))));
        LinearLayout updateRow=SettingsRow.row(this,"软件更新","检查并安装正式更新",v->startActivity(new Intent(this,UpdateActivity.class)));updateRow.setTag(AndroidOnboarding.SETTINGS_UPDATE);p.addView(updateRow);
        LinearLayout helpRow=SettingsRow.row(this,getString(R.string.onboarding_settings_title),getString(R.string.onboarding_replay_summary),v->startActivity(new Intent(this,OnboardingSettingsActivity.class)));helpRow.setTag(AndroidOnboarding.SETTINGS_HELP);p.addView(helpRow);
        p.addView(SettingsRow.row(this,"支持项目","爱赞助 / GitHub · 支持开源开发",v->startActivity(new Intent(this,SupportActivity.class))));
        p.addView(SettingsRow.row(this,"关于","版本 / 开源 / 使用说明",v->startActivity(new Intent(this,AboutActivity.class))));
    }
}
