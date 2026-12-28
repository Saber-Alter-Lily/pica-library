package com.picalibrary.android;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import io.github.jukomu.jmcomic.api.enums.Category;
import io.github.jukomu.jmcomic.api.enums.SearchMainTag;
import io.github.jukomu.jmcomic.api.enums.TimeOption;
import io.github.jukomu.jmcomic.api.enums.OrderBy;

/** Unified online discovery. Core providers stay independent; ExH is an optional E-H capability. */
public final class PicaBrowseActivity extends LocaleAwareActivity {
    private static final class BrowseRenderState {
        CrossSourceTags tags;
        String quick;
        final long jmEpoch;
        final Set<String> jmPending=new LinkedHashSet<>();
        final List<String> ids;
        final String label;
        final int pages;
        final UnifiedCatalogStore.Snapshot catalog;
        final EhSemanticStore.Snapshot semantics;
        final EhTagTranslationStore translations;
        BrowseRenderState(
            List<String> ids,
            String label,
            int pages,
            UnifiedCatalogStore.Snapshot catalog,
            EhSemanticStore.Snapshot semantics,
            EhTagTranslationStore translations
        ){
            this.ids=new ArrayList<>(ids);
            this.jmEpoch=!ids.isEmpty()&&JmNative.isComic(ids.get(0))?JmNative.epoch():-1;
            this.label=label;
            this.pages=pages;
            this.catalog=catalog;
            this.semantics=semantics;
            this.translations=translations;
        }
    }

    private ScrollView viewport;
    private Button retry;
    private int listToken=-1;
    private final Map<String,View> pageCards=new LinkedHashMap<>();
    private final OnlineTagRules tagRules=new OnlineTagRules();
    private LinearLayout noTagResults;
    private void filterHint(BrowseRenderState state,int count){
        boolean blank=tagRules.active()&&count==0&&!state.ids.isEmpty();
        if(!blank){
            if(noTagResults!=null)noTagResults.setVisibility(View.GONE);
            return;
        }
        if(noTagResults==null){
            noTagResults=new LinearLayout(this);
            noTagResults.setOrientation(LinearLayout.VERTICAL);
            noTagResults.setPadding(Ui.dp(this,12),Ui.dp(this,16),Ui.dp(this,12),Ui.dp(this,12));
            results.addView(noTagResults,0);
        }
        noTagResults.setVisibility(View.VISIBLE);
        noTagResults.removeAllViews();
        int waiting=state.jmPending.size();
        String text=waiting==state.ids.size()
                ?tr("本页标签还没取到，暂时无法判断。","Tags are pending. No titles have been checked yet.","このページのタグはまだ取得していません。")
                :waiting>0?tr("已查的作品没有匹配，还有标签待补齐。","No matches yet. Some titles still need tags.","取得済みの作品には該当なし。未取得のタグがあります。")
                :tr("本页没有符合条件的作品。","No titles on this page match.","このページに一致する作品はありません。");
        noTagResults.addView(Ui.rawText(this,text,14,Ui.MUTED,false));
        int token=generation;
        int n=Math.min(TAG_BATCH,waiting);
        Button action=button(waiting>0?tr("补齐 "+n+" 本","Fetch "+n,n+" 件取得")
                :tr("修改连续筛选","Edit filters","絞り込みを編集"),v->{
            if(!currentPage(state,token)||tagRun!=null)return;
            if(!state.jmPending.isEmpty())fillTags(state,token);else editRules(state,token);
        });
        action.setEnabled(tagRun==null);
        noTagResults.addView(action);
    }
    private BrowseRenderState rendered;
    private final Map<String,Runnable> jmUpdates=new HashMap<>();
    private static final int TAG_BATCH=5;
    private static final int PAGE_TAG_LIMIT=80;
    private volatile TagRun tagRun;
    private static final class TagRun {
        int checked,added;
    }

    private boolean currentPage(BrowseRenderState state,int token){
        if(destroyed||isFinishing()||generation!=token||rendered!=state)return false;
        if(state.jmEpoch>=0&&state.jmEpoch!=JmNative.epoch()){expiredJmPage();return false;}
        return true;
    }
    private List<CrossSourceTags.Group> choices(BrowseRenderState state){
        List<CrossSourceTags.Group> groups=state.tags.sorted();
        if(state.jmEpoch<0)return groups;
        Map<String,CrossSourceTags.Group> categories=new LinkedHashMap<>();
        for(String id:state.ids){
            UnifiedCatalogStore.Entry item=state.catalog.byId.get(id);
            if(item==null)continue;
            for(String name:item.categories)
                categories.computeIfAbsent(name,k->new CrossSourceTags.Group("category:"+k,
                        tr("分类 · ","Category · ","カテゴリ · ")+k)).ids.add(id);
        }
        groups.addAll(categories.values());
        groups.sort((a,b)->Integer.compare(b.ids.size(),a.ids.size()));
        if(!state.jmPending.isEmpty()){
            CrossSourceTags.Group pending=new CrossSourceTags.Group("pending",tr("标签待补全","Tags pending","タグ未取得"));
            pending.ids.addAll(state.jmPending);
            groups.add(pending);
        }
        return groups;
    }
    private static String choiceLabel(CrossSourceTags.Group g){
        String provider=g.key.startsWith("eh:")?" · E-H":g.key.startsWith("pica:")?" · Pica":g.key.startsWith("jm:")?" · JM":"";
        return g.label+provider+" · "+g.ids.size();
    }

    private void offerPageTags(BrowseRenderState state,String quick){
        if(state.ids.isEmpty()&&!tagRules.active())return;
        CrossSourceTags.Group selected=null;
        if(quick!=null)for(CrossSourceTags.Group g:choices(state))if(quick.equals(g.key)){selected=g;break;}
        state.quick=selected==null?null:selected.key;
        int count=0;
        for(Map.Entry<String,View> row:pageCards.entrySet()){
            String id=row.getKey();
            boolean show=selected!=null?selected.ids.contains(id):
                    tagRules.matches(id,state.tags,state.jmPending.contains(id));
            row.getValue().setVisibility(show?View.VISIBLE:View.GONE);
            if(show)count++;
        }
        String action=tr("本页标签","Page tags","ページのタグ");
        String heading=state.label+"  ·  "+action+" ▾";
        if(selected!=null)heading=choiceLabel(selected)+"  ×";
        else if(tagRules.active()){
            heading=tr("连续筛选 ","Filters ","絞り込み ")+tagRules.size()+"  ·  "+count+" / "+state.ids.size();
            if(!state.jmPending.isEmpty())heading+=tr("  ·  待补 ","  ·  Pending ","  ·  未取得 ")+state.jmPending.size();
            heading+=" ▾";
        }
        filterHint(state,count);
        if(tagRun!=null)return;
        showStatus(heading,Ui.PRIMARY);
        status.setMinHeight(Ui.dp(this,40));
        final int token=generation;
        status.setOnClickListener(v->{
            if(!currentPage(state,token))return;
            if(state.quick!=null){offerPageTags(state,null);viewport.scrollTo(0,0);return;}
            List<CrossSourceTags.Group> groups=choices(state);
            if(groups.isEmpty()&&!tagRules.active()){
                Toast.makeText(this,tr("本页暂无标签","No tags on this page","タグがありません"),Toast.LENGTH_SHORT).show();
                return;
            }
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setNegativeButton(LocalizedText.ui("取消"),null);
            int total=state.ids.size(),waiting=state.jmPending.size();
            dialog.setTitle(state.jmEpoch<0?action:tr("本页已获取标签 ","Tags available ","タグ取得済み ")+(total-waiting)+" / "+total);
            List<String> options=new ArrayList<>();
            boolean larger=waiting>TAG_BATCH;
            if(larger){
                int limit=Math.min(waiting,PAGE_TAG_LIMIT);
                options.add(tr("逐本补齐 · "+limit+" 本（可停止）","Fetch "+limit+" one by one · stoppable",
                        limit+" 件を順に取得（停止可）"));
            }
            boolean editing=tagRules.active();
            if(editing){
                options.add(tr("修改连续筛选","Edit filters","絞り込みを編集"));
                options.add(tr("清除连续筛选","Remove filters","絞り込みを解除"));
            }else{
                for(CrossSourceTags.Group group:groups)options.add(choiceLabel(group));
                if(!state.tags.groups.isEmpty())dialog.setPositiveButton(tr("连续筛选","Filters","絞り込み"),(d,i)->editRules(state,token));
            }
            dialog.setItems(options.toArray(new String[0]),(d,i)->{
                if(!currentPage(state,token))return;
                if(larger&&i==0){fillTags(state,token,PAGE_TAG_LIMIT);return;}
                int index=larger?i-1:i;
                if(editing){
                    if(index==0){editRules(state,token);return;}
                    tagRules.clear();
                }
                offerPageTags(state,editing?null:groups.get(index).key);
                viewport.scrollTo(0,0);
            });
            if(waiting>0){
                int n=Math.min(TAG_BATCH,waiting);
                dialog.setNeutralButton(tr("补齐 "+n+" 本","Fetch "+n,n+" 件取得"),(d,i)->fillTags(state,token));
            }
            dialog.show();
        });
    }
    private void editRules(BrowseRenderState state,int token){
        if(!currentPage(state,token))return;
        tagRules.edit(this,state.tags,()->{
            if(currentPage(state,token)){offerPageTags(state,null);viewport.scrollTo(0,0);}
        });
    }

    // User-initiated, serial metadata only. Rotate unsuccessful entries behind untried ones.
    private void fillTags(BrowseRenderState state,int token){
        fillTags(state,token,TAG_BATCH);
    }
    private void fillTags(BrowseRenderState state,int token,int limit){
        if(!currentPage(state,token)||tagRun!=null||state.jmPending.isEmpty()||state.jmEpoch<0)return;
        // Snapshot the queue once. An unknown result cannot re-enqueue itself in this run.
        List<String> batch=new ArrayList<>();
        for(String id:state.jmPending){batch.add(id);if(batch.size()>=Math.min(limit,PAGE_TAG_LIMIT))break;}
        TagRun run=new TagRun();
        tagRun=run;
        if(noTagResults!=null&&noTagResults.getChildCount()>1)noTagResults.getChildAt(1).setEnabled(false);
        progress(run,batch.size());
        worker.submit(()->{
            for(int i=0;i<batch.size();i++){
                String id=batch.get(i);
                if(tagRun!=run||Thread.currentThread().isInterrupted())return;
                if(batch.size()>TAG_BATCH&&i>0){
                    try{Thread.sleep(250);}
                    catch(InterruptedException stop){Thread.currentThread().interrupt();return;}
                    if(tagRun!=run)return;
                }
                if(state.jmEpoch!=JmNative.epoch())break;
                try{
                    if(!JmNative.tagsKnown(id)){
                        JmNative.details(id,state.jmEpoch);
                        if(tagRun!=run)return;
                        JmNative.bridgeTags(getApplicationContext(),Collections.singletonList(id));
                    }
                }catch(Exception failure){
                    // No change to the stored tags on outage. Stop at the first failure.
                    dispatch(token,()->{
                        if(tagRun==run&&currentPage(state,token)){
                            state.jmPending.remove(id);state.jmPending.add(id);
                            finishTags(state,run,true);
                        }
                    });
                    return;
                }
                dispatch(token,()->{
                    if(tagRun!=run||!currentPage(state,token))return;
                    Runnable update=jmUpdates.get(id);
                    if(update!=null)update.run();
                    if(tagRun!=run)return;
                    if(!state.jmPending.remove(id))run.added++;
                    else state.jmPending.add(id);
                    run.checked++;
                    if(run.checked%TAG_BATCH==0&&run.checked<batch.size())offerPageTags(state,state.quick);
                    progress(run,batch.size());
                });
            }
            dispatch(token,()->{if(tagRun==run&&currentPage(state,token))finishTags(state,run,false);});
        });
    }
    private void progress(TagRun run,int total){
        showStatus(tr("补齐标签 ","Fetching tags ","タグ取得中 ")+run.checked+" / "+total+
                tr("  ·  停止","  ·  Stop","  ·  停止"),Ui.PRIMARY);
        status.setMinHeight(Ui.dp(this,44));
        status.setOnClickListener(v->{
            if(tagRun!=run)return;
            stopTags();
            Toast.makeText(this,tr("已停止后续请求，已取得的标签保留","Stopped. Fetched tags are kept.",
                    "以降の取得を停止しました。取得済みのタグは保持されます"),Toast.LENGTH_SHORT).show();
        });
    }
    private void stopTags(){
        if(tagRun==null)return;
        tagRun=null;
        if(rendered!=null)offerPageTags(rendered,rendered.quick);
    }
    private void finishTags(BrowseRenderState state,TagRun run,boolean interrupted){
        stopTags();
        String message=tr("已补齐 ","Updated ","取得済み ")+run.added+tr(" 本",""," 件");
        if(interrupted)message+=tr("，请求失败，已停止，可重试"," · Stopped after a failed request. Retry later."," · 通信に失敗しました。再試行できます");
        else if(!state.jmPending.isEmpty())message+=tr("  ·  待补 ","  ·  Pending ","  ·  未取得 ")+state.jmPending.size();
        Toast.makeText(this,message,Toast.LENGTH_SHORT).show();
    }
    private void clearResults(){
        discardPage();
        tagRules.clear();
        lastIds.clear();lastPages=1;lastLabel="";shownPage=1;page=1;
        seenBadges.clear();
        results.removeAllViews();viewport.scrollTo(0,0);retry.setVisibility(View.GONE);
    }
    private int listBusy(){
        if(!turning)clearResults();
        return listToken=busy();
    }
    private void offerRetry(int token,int target,boolean paging){
        retry.setText(paging?LocalizedText.ui(this,"重试第 "+target+" 页","Retry page "+target,target+" ページを再試行")
            :LocalizedText.ui(this,"重新加载","Retry","再読み込み"));
        retry.setOnClickListener(v->{
            if(token!=generation||destroyed||loading.getVisibility()==View.VISIBLE)return;
            retry.setVisibility(View.GONE);
            if(paging)turnPage(target-shownPage);else reload();
        });
        retry.setVisibility(View.VISIBLE);
    }
    private int generation,shownPage=1;private boolean turning;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();private EditText search;private TextView status;private View loading;private LinearLayout results;private int page=1;private String keyword="",category="",mode="search",sourceMode="all";private boolean destroyed;
    private EhOnlineFilterSpec ehFilter=new EhOnlineFilterSpec();private List<String> lastIds=new ArrayList<>();private String lastLabel="";private int lastPages=1;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);Ui.applyWindow(this);
        String requested=getIntent()==null?"":getIntent().getStringExtra("sourceMode");
        if(requested!=null&&!requested.trim().isEmpty())sourceMode=SourceCapabilities.byId(requested).id;
        render();
        if(source()!=SourceCapabilities.JM)EhTagTranslationStore.scheduleUpdate(this,this::refreshLastRenderedIds);
        if(applyJmLookup(getIntent()))startSearch();else loadPublicHome();
    }
    static Intent jmLookup(Context context,String id,boolean authors,long epoch,String term){
        return new Intent(context,PicaBrowseActivity.class).putExtra("sourceMode","jm")
                .putExtra("jmOrigin",id).putExtra("jmEpoch",epoch).putExtra("jmAuthors",authors).putExtra("jmTerm",term);
    }
    private boolean applyJmLookup(Intent intent){
        if(source()!=SourceCapabilities.JM||intent==null||!intent.hasExtra("jmOrigin"))return false;
        boolean authors=intent.getBooleanExtra("jmAuthors",false);
        String term=intent.getStringExtra("jmTerm");
        if(!JmNative.lookupTerms(intent.getStringExtra("jmOrigin"),authors,intent.getLongExtra("jmEpoch",-1)).contains(term))return false;
        String label=authors?tr("作者","Author","作者"):tr("标签","Tag","タグ");
        jmSearch=JmDiscovery.search(authors?SearchMainTag.AUTHOR:SearchMainTag.TAG,label);
        jmScope.setText(label+" ▾");search.setText(term);search.setSelection(term.length());
        return true;
    }
    private Button button(String label,View.OnClickListener action){return Ui.button(this,label,action,true);}
    private Button primaryButton(String label,View.OnClickListener action){return Ui.button(this,label,action,false);}
    private SourceCapabilities.Source source(){return SourceCapabilities.byId(sourceMode);}
    private boolean ehSurface(){return source()==SourceCapabilities.EH||source()==SourceCapabilities.EXH;}

    private void render(){discardPage();tagRules.clear();generation++;turning=false;shownPage=1;lastIds.clear();LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Ui.BG);root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(0,i.getSystemWindowInsetTop(),0,i.getSystemWindowInsetBottom());return i;});LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(Ui.dp(this,8),Ui.dp(this,6),Ui.dp(this,8),Ui.dp(this,4));bar.addView(button("‹ 返回",v->finish()));bar.addView(Ui.text(this,"在线",22,Ui.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));bar.addView(Ui.iconButton(this,R.drawable.ic_person_24,"账号与来源",v->startActivity(new Intent(this,AccountSourcesActivity.class))));root.addView(bar);Button sourceButton=button(sourceLabel(source())+" ▾",v->chooseSource());sourceButton.setSingleLine(true);LinearLayout.LayoutParams slp=new LinearLayout.LayoutParams(-1,-2);slp.setMargins(Ui.dp(this,12),Ui.dp(this,3),Ui.dp(this,12),Ui.dp(this,4));root.addView(sourceButton,slp);search=new EditText(this);search.setSingleLine(true);search.setHint(source()==SourceCapabilities.JM?LocalizedText.ui(this,"搜索 JM","Search JM","JM を検索"):SourceCapabilities.searchHint(source()));search.setText(keyword);search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);search.setOnEditorActionListener((v,id,e)->{if(id==EditorInfo.IME_ACTION_SEARCH){startSearch();return true;}return false;});Ui.styleField(search,this);LinearLayout.LayoutParams searchParams=new LinearLayout.LayoutParams(-1,-2);searchParams.setMargins(Ui.dp(this,12),0,Ui.dp(this,12),Ui.dp(this,4));root.addView(search,searchParams);LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);actions.setPadding(Ui.dp(this,12),Ui.dp(this,2),Ui.dp(this,12),0);Button searchAction=primaryButton("搜索",v->startSearch());searchAction.setSingleLine(true);actions.addView(searchAction,new LinearLayout.LayoutParams(0,-2,1));if(source().supportsBrowse){Ui.gap(actions,this,6);Button browse=button("浏览",v->showBrowseActions());browse.setSingleLine(true);actions.addView(browse,new LinearLayout.LayoutParams(-2,-2));}if(source()==SourceCapabilities.JM){Ui.gap(actions,this,6);jmScope=button(tr("全部","All","すべて")+" ▾",v->chooseJmScope());jmScope.setSingleLine(true);actions.addView(jmScope);}if(ehSurface()){Ui.gap(actions,this,6);Button filter=button(filterLabel(),v->EhOnlineFilterDialog.show(this,ehFilter,value->{ehFilter=value;ehFilter.mode=EhOnlineFilterSpec.Mode.LATEST;turning=false;page=1;render();reload();}));filter.setSingleLine(true);actions.addView(filter,new LinearLayout.LayoutParams(-2,-2));}root.addView(actions);status=Ui.text(this,"",12,Ui.MUTED,false);status.setVisibility(View.GONE);status.setPadding(Ui.dp(this,12),Ui.dp(this,4),Ui.dp(this,12),Ui.dp(this,2));root.addView(status);
        retry=button("",null);retry.setVisibility(View.GONE);root.addView(retry);
        pageCards.clear();lastPages=1;seenBadges.clear();
        loading=ChaldeaArt.busy(this);loading.setVisibility(View.GONE);root.addView(loading);ScrollView scroll=new ScrollView(this);viewport=scroll;results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);results.setPadding(Ui.dp(this,10),Ui.dp(this,5),Ui.dp(this,10),Ui.dp(this,24));scroll.addView(results);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);root.requestApplyInsets();}
    private String filterLabel(){int n=0;if(ehFilter.includeCategories!=EhOnlineFilterSpec.ALL)n++;if(!ehFilter.language.isEmpty())n++;if(!ehFilter.includeTags.isEmpty())n++;if(!ehFilter.excludeTags.isEmpty())n++;if(ehFilter.minRating>0)n++;if(ehFilter.pageFrom>0||ehFilter.pageTo>0)n++;return n==0?LocalizedText.ui(this,"筛选","Filters","絞り込み"):LocalizedText.ui(this,"筛选 "+n,"Filters "+n,"絞り込み "+n);}
    private String sourceLabel(SourceCapabilities.Source s){
        return s==SourceCapabilities.JM?LocalizedText.ui(this,"JM（测试）","JM (test)","JM（テスト）"):s.label;
    }
    private void jmWelcome(){
        showStatus(LocalizedText.ui(this,"外部来源 · 选择搜索或浏览 · 不参与推荐","Search or browse JM · Excluded from recommendations","外部ソース · 検索または閲覧 · おすすめ対象外"),Ui.MUTED);
    }
    private void chooseSource(){SourceCapabilities.Source[] sources=SourceCapabilities.values();String[] labels=new String[sources.length];int checked=0;EhCapabilityStore.Snapshot exh=EhCapabilityStore.load(this);for(int i=0;i<sources.length;i++){SourceCapabilities.Source s=sources[i];labels[i]=sourceLabel(s);if(s==SourceCapabilities.PICA){boolean local=PicaAccountStore.load(this).configured();if(!PicaClient.available(this))labels[i]+=LocalizedText.ui(this," · 未连接"," · not connected"," · 未接続");else if(!local)labels[i]+=" · Desktop";}if(s==SourceCapabilities.EXH)labels[i]+=LocalizedText.ui(this," · 可选 · "," · optional · "," · 任意 · ")+exh.label();if(s.id.equals(sourceMode))checked=i;}new AlertDialog.Builder(this).setTitle(LocalizedText.ui("选择来源")).setSingleChoiceItems(LocalizedText.ui(labels),checked,(d,w)->{d.dismiss();selectSource(sources[w].id);}).setNegativeButton(LocalizedText.ui("取消"),null).show();}
    static String sourceKeyword(String from,String to,String draft){
        // A draft, author or tag from a private JM session must never be auto-submitted elsewhere.
        if("jm".equals(from)!="jm".equals(to))return "";
        return draft==null?"":draft.trim();
    }
    private void selectSource(String value){
        String target=SourceCapabilities.byId(value).id;
        if(target.equals(sourceMode))return;
        keyword=sourceKeyword(sourceMode,target,search==null?keyword:search.getText().toString());
        jmSelection=jmSearch=JmDiscovery.DEFAULT;
        sourceMode=target;turning=false;page=1;category="";mode="search";render();
        if(source()==SourceCapabilities.JM){jmWelcome();return;}
        if(keyword.isEmpty())loadPublicHome();else reload();
    }
    private boolean restoreTagStatus(){
        if(rendered==null||(rendered.ids.isEmpty()&&!tagRules.active()))return false;
        if(!currentPage(rendered,generation))return false;
        offerPageTags(rendered,rendered.quick);
        return true;
    }
    private void retryNotice(String message){
        if(!restoreTagStatus()){showStatus(message,Ui.BAD);return;}
        retry.setText(message+" · "+retry.getText());
    }
    private void showBrowseActions(){SourceCapabilities.Source s=source();if(s==SourceCapabilities.JM){showJmActions();return;}if(s==SourceCapabilities.PICA){String[] labels={"我的收藏","排行榜","分类"};new AlertDialog.Builder(this).setTitle(LocalizedText.ui("浏览")).setItems(LocalizedText.ui(labels),(d,w)->{if(w==0)favorites();else if(w==1)leaderboard();else chooseCategory();}).setNegativeButton(LocalizedText.ui("取消"),null).show();return;}if(s==SourceCapabilities.EH||s==SourceCapabilities.EXH){boolean isEh=s==SourceCapabilities.EH;String[] labels=isEh?new String[]{"最新","热门","我的收藏","关注","分类","排行榜"}:new String[]{"最新","热门","我的收藏","关注","分类"};new AlertDialog.Builder(this).setTitle(LocalizedText.ui("浏览")).setItems(LocalizedText.ui(labels),(d,w)->{if(w==0)setEhMode(EhOnlineFilterSpec.Mode.LATEST);else if(w==1)setEhMode(EhOnlineFilterSpec.Mode.POPULAR);else if(w==2)chooseEhFavorites();else if(w==3){if(requireEh())setEhMode(EhOnlineFilterSpec.Mode.WATCHED);}else if(w==4)chooseEhCategory();else chooseEhToplist();}).setNegativeButton(LocalizedText.ui("取消"),null).show();}}

    // Keep the active list selection separate from the next search's scope.
    private JmDiscovery jmSelection=JmDiscovery.DEFAULT;
    private JmDiscovery jmSearch=JmDiscovery.DEFAULT;
    private Button jmScope;
    private String tr(String zh,String en,String ja){return LocalizedText.ui(this,zh,en,ja);}
    private void chooseJmScope(){
        String[] labels={tr("全部","All","すべて"),tr("作者","Author","作者"),tr("标签","Tag","タグ")};
        new AlertDialog.Builder(this).setTitle(tr("搜索范围","Search in","検索対象"))
                .setItems(labels,(d,i)->{
                    jmSearch=i==0?JmDiscovery.DEFAULT:JmDiscovery.search(i==1?SearchMainTag.AUTHOR:SearchMainTag.TAG,labels[i]);
                    jmScope.setText(labels[i]+" ▾");search.setError(null);search.requestFocus();
                }).setNegativeButton(LocalizedText.ui("取消"),null).show();
    }
    private void openJm(JmDiscovery selection,boolean favorites){
        jmSelection=selection;jmSearch=JmDiscovery.DEFAULT;
        jmScope.setText(tr("全部","All","すべて")+" ▾");
        keyword="";search.setText("");search.setError(null);page=1;turning=false;
        mode=favorites?"jm-favorites":"search";reload();
    }
    private void chooseJmRanking(){
        String[] order={tr("最多浏览","Most viewed","閲覧数"),tr("最多点赞","Most liked","いいね数")};
        String[] periods={tr("今日","Today","今日"),tr("本周","Week","週間"),tr("本月","Month","月間"),tr("全部时间","All time","全期間")};
        TimeOption[] times={TimeOption.TODAY,TimeOption.WEEK,TimeOption.MONTH,TimeOption.ALL};
        new AlertDialog.Builder(this).setTitle(tr("排行榜","Ranking","ランキング"))
                .setItems(order,(d,i)->new AlertDialog.Builder(this).setTitle(order[i])
                    .setItems(periods,(p,j)->openJm(JmDiscovery.ranked(i==0?OrderBy.MOST_VIEWED:OrderBy.MOST_LIKED,
                            times[j],periods[j]+" · "+order[i]),false))
                    .setNegativeButton(LocalizedText.ui("取消"),null).show())
                .setNegativeButton(LocalizedText.ui("取消"),null).show();
    }
    private void chooseJmCategory(){
        Category[] values={Category.DOUJIN,Category.SINGLE,Category.SHORT,Category.KOREAN,
                Category.AMERICAN,Category.COSPLAY,Category.IMAGE_3D,Category.OTHER};
        String[] names={tr("同人志","Doujin","同人誌"),tr("单行本","Volumes","単行本"),tr("短篇","Short stories","短編"),
                tr("韩漫","Korean","韓国漫画"),tr("美漫","American","アメコミ"),"Cosplay","3D",tr("其他","Other","その他")};
        new AlertDialog.Builder(this).setTitle(tr("分类","Categories","カテゴリ"))
                .setItems(names,(d,i)->openJm(JmDiscovery.section(values[i],names[i]),false))
                .setNegativeButton(LocalizedText.ui("取消"),null).show();
    }
    private void showJmActions(){
        String[] options={
            tr("最新更新","Latest","最新"),tr("排行榜","Ranking","ランキング"),tr("分类","Categories","カテゴリ"),
            tr("我的 JM 收藏","My JM favorites","JM のお気に入り"),
            tr("JM 会话登录","Sign in for this session","今回のみログイン"),
            tr("退出 JM 会话","End JM session","JM からログアウト")};
        new AlertDialog.Builder(this).setTitle(sourceLabel(SourceCapabilities.JM)).setItems(options,(dialog,which)->{
            if(which==0||which==3)openJm(JmDiscovery.DEFAULT,which==3);
            else if(which==1)chooseJmRanking();
            else if(which==2)chooseJmCategory();
            else if(which==4)showJmLogin();
            else {int token=busy();worker.submit(()->{JmNative.close();dispatch(token,()->{
                clearResults();
                loading.setVisibility(View.GONE);showStatus(LocalizedText.ui(this,"已退出 JM","Signed out of JM","JM からログアウトしました"),Ui.MUTED);
            });});}
        }).setNegativeButton(LocalizedText.ui("取消"),null).show();
    }

    private void showJmLogin(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(Ui.dp(this,18),0,Ui.dp(this,18),0);
        EditText name=new EditText(this),password=new EditText(this);
        name.setHint(LocalizedText.ui(this,"JM 用户名","JM username","JM ユーザー名"));name.setSingleLine(true);
        password.setHint(LocalizedText.ui(this,"JM 密码","JM password","JM パスワード"));password.setSingleLine(true);password.setInputType(129);
        form.addView(name);form.addView(password);
        new AlertDialog.Builder(this).setTitle(LocalizedText.ui(this,"仅本次会话 · 不保存密码","This session only · Password not saved","今回のみ · パスワードは保存しません")).setView(form)
                .setPositiveButton(LocalizedText.ui(this,"登录","Sign in","ログイン"),(dialog,which)->{
                    final String user=name.getText().toString().trim(),secret=password.getText().toString();
                    password.setText("");final int token=busy();
                    worker.submit(()->{try{JmNative.login(user,secret);dispatch(token,()->{
                        loading.setVisibility(View.GONE);clearResults();showStatus(LocalizedText.ui(this,"JM 已登录 · 仅本次会话","Signed in to JM for this session","今回のみ JM にログインしました"),Ui.MUTED);
                    });}catch(Exception ignored){fail(token,"JM",new IllegalStateException(LocalizedText.ui(this,"登录未完成，请检查账号和网络后重试","Check your account and connection, then retry","アカウントと接続を確認してください")));}});
                }).setNegativeButton(LocalizedText.ui("取消"),null).show();
    }
    private void loadJm(){
        final int token=listBusy(),requested=page;
        final String query=keyword;
        final boolean favorites="jm-favorites".equals(mode);
        final JmDiscovery filter=jmSelection;
        final String section=favorites?tr("我的收藏","Favorites","お気に入り"):filter.label;
        final String heading=section.isEmpty()?"JM":"JM · "+section;
        worker.submit(()->{try{
            JmNative.Page value=JmNative.browse(query,requested,favorites,filter);
            JmNative.bridgeTags(this,value.ids);
            BrowseRenderState state=prepareRenderState(value.ids,heading+" · "+requested+" / "+value.pages+" · "+value.ids.size()+LocalizedText.ui(this," 本"," works"," 作品"),value.pages);
            finishPage(token,state);
        }catch(Exception ignored){fail(token,"JM",new IllegalStateException(favorites?LocalizedText.ui(this,"请先登录 JM，或检查网络后重试","Sign in to JM or check your connection","JM ログインまたは接続を確認してください"):LocalizedText.ui(this,"操作未完成，请检查网络后重试","Check your connection and retry","接続を確認して再試行してください")));}});
    }
    private void setEhMode(EhOnlineFilterSpec.Mode value){ehFilter.mode=value;if(value!=EhOnlineFilterSpec.Mode.LATEST&&value!=EhOnlineFilterSpec.Mode.WATCHED){keyword="";if(search!=null)search.setText("");}turning=false;page=1;mode="search";reload();}
    private boolean requirePica(){if(PicaClient.available(this))return true;new AlertDialog.Builder(this).setTitle(LocalizedText.ui("需要登录 Pica")).setMessage(LocalizedText.ui("此操作需要登录 Pica。")) .setNegativeButton(LocalizedText.ui("取消"),null).setPositiveButton(LocalizedText.ui("去登录"),(d,w)->startActivity(new Intent(this,PicaAccountActivity.class))).show();return false;}
    private boolean requireEh(){if(EhClient.accountAvailable(this))return true;new AlertDialog.Builder(this).setTitle(LocalizedText.ui("需要 E-H 账号")).setMessage(LocalizedText.ui("可以在手机登录，或先配对一台已经登录 E-H 的电脑。")).setNegativeButton(LocalizedText.ui("取消"),null).setPositiveButton(LocalizedText.ui("账号与来源"),(d,w)->startActivity(new Intent(this,EhAccountActivity.class))).show();return false;}
    private void loadPublicHome(){keyword="";category="";turning=false;page=1;mode="search";SourceCapabilities.Source s=source();if(s==SourceCapabilities.JM){jmWelcome();return;}if(s==SourceCapabilities.PICA){if(PicaClient.available(this))loadPicaSearch();else showPicaUnavailable();}else if(s==SourceCapabilities.EH)loadEhOnly("","eh");else if(s==SourceCapabilities.EXH){if(EhClient.accountAvailable(this))loadEhOnly("","exh");else showExhProblem(EhCapabilityStore.load(this));}else loadCombined();}
    private void showPicaUnavailable(){loading.setVisibility(View.GONE);hideStatus();results.removeAllViews();LinearLayout card=Ui.card(this);card.addView(Ui.text(this,"Pica",17,Ui.TEXT,true));card.addView(SettingsRow.statusLine(this,"账号","未登录"));LinearLayout row=new LinearLayout(this);row.addView(primaryButton("登录",v->startActivity(new Intent(this,PicaAccountActivity.class))),new LinearLayout.LayoutParams(0,-2,1));Ui.gap(row,this,8);row.addView(button("注册账号",v->startActivity(new Intent(this,PicaRegisterActivity.class))),new LinearLayout.LayoutParams(0,-2,1));card.addView(row);results.addView(card);}
    private void startSearch(){
        String next=search.getText().toString().trim();
        if(loading.getVisibility()==View.VISIBLE&&listToken==generation&&page==1&&"search".equals(mode)&&next.equals(keyword)&&(source()!=SourceCapabilities.JM||jmSearch==jmSelection))return;
        if(source()==SourceCapabilities.JM){
            if(next.isEmpty()&&jmSearch.target!=SearchMainTag.SITE_SEARCH){
                search.setError(tr("请先输入作者或标签","Enter an author or tag","作者またはタグを入力してください"));return;
            }
            jmSelection=jmSearch;
        }
        android.view.inputmethod.InputMethodManager keyboard=getSystemService(android.view.inputmethod.InputMethodManager.class);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(search.getWindowToken(),0);
        search.clearFocus();
        keyword=search.getText().toString().trim();category="";turning=false;page=1;mode="search";if(ehSurface()){ehFilter.mode=EhOnlineFilterSpec.Mode.LATEST;ehFilter.freeText=keyword;}reload();}
    private void leaderboard(){if(!requirePica())return;keyword="";search.setText("");category="";turning=false;page=1;mode="leaderboard";reload();}
    private void favorites(){if(!requirePica())return;keyword="";search.setText("");category="";turning=false;page=1;mode="favorites";reload();}
    private void chooseCategory(){if(!requirePica())return;final int token=busy();worker.submit(()->{try{List<String> values=new PicaClient(this).categories();dispatch(token,()->{if(destroyed)return;loading.setVisibility(View.GONE);if(!restoreTagStatus())hideStatus();new AlertDialog.Builder(this).setTitle(LocalizedText.ui("分类")).setItems(values.toArray(new String[0]),(d,index)->{category=values.get(index);keyword="";search.setText("");turning=false;page=1;mode="category";reload();}).show();});}catch(Exception e){fail(token,"Pica",e);}});}
    private void chooseEhCategory(){int[] bits=EhOnlineFilterSpec.categoryBits();String[] labels=new String[bits.length];for(int i=0;i<bits.length;i++)labels[i]=EhOnlineFilterSpec.categoryLabel(bits[i]);new AlertDialog.Builder(this).setTitle(LocalizedText.ui("分类")).setItems(LocalizedText.ui(labels),(d,w)->{ehFilter.includeCategories=bits[w];ehFilter.mode=EhOnlineFilterSpec.Mode.LATEST;keyword="";search.setText("");turning=false;page=1;render();reload();}).setNegativeButton(LocalizedText.ui("取消"),null).show();}
    private void chooseEhToplist(){String[] labels={"全期","过去一年","过去一个月","昨日"};String[] values={"11","12","13","15"};new AlertDialog.Builder(this).setTitle(LocalizedText.ui("排行榜")).setItems(LocalizedText.ui(labels),(d,w)->{ehFilter.toplist=values[w];setEhMode(EhOnlineFilterSpec.Mode.TOPLIST);}).setNegativeButton(LocalizedText.ui("取消"),null).show();}
    private void chooseEhFavorites(){if(!requireEh())return;final int token=busy();worker.submit(()->{try{EhFavoriteSync sync=new EhClient(this).favoritesSnapshot();UnifiedEhCatalogSync.mergeAll(this,sync.comics);EhFavoriteStore.replaceRemote(this,sync);dispatch(token,()->{if(destroyed)return;loading.setVisibility(View.GONE);if(!restoreTagStatus())hideStatus();String[] labels=new String[11];labels[0]=LocalizedText.ui(this,"全部收藏 · "+sync.comics.size(),"All favorites · "+sync.comics.size(),"すべてのお気に入り · "+sync.comics.size());for(int i=0;i<10;i++){String name=i<sync.categoryNames.size()?sync.categoryNames.get(i):"Favorites "+i;labels[i+1]=name+" · "+sync.categoryCounts[i];}new AlertDialog.Builder(this).setTitle(LocalizedText.ui("我的收藏")).setItems(LocalizedText.ui(labels),(d,w)->showEhFavoriteSelection(sync,w-1)).setNegativeButton(LocalizedText.ui("取消"),null).show();});}catch(Exception e){fail(token,"E-H",e);}});}
    private void showEhFavoriteSelection(EhFavoriteSync sync,int slot){ehFilter.mode=EhOnlineFilterSpec.Mode.FAVORITES;ehFilter.favoriteSlot=slot;List<String> ids=new ArrayList<>();Set<String> allowed=new LinkedHashSet<>();for(EhFavoriteSync.Item item:sync.items)if(slot<0||item.slot==slot)allowed.add(item.comicId);for(EhClient.Comic comic:sync.comics)if(allowed.contains(comic.id))ids.add(comic.id);String name=slot<0?LocalizedText.ui(this,"全部收藏","All favorites","すべてのお気に入り"):slot<sync.categoryNames.size()?sync.categoryNames.get(slot):"Favorites "+slot;String label=LocalizedText.ui(this,name+" · "+ids.size()+" 本",name+" · "+ids.size()+" works",name+" · "+ids.size()+" 作品");turning=false;page=1;final int token=listBusy();worker.submit(()->publishIds(token,ids,label,1));}
    private void reload(){if(source()==SourceCapabilities.JM){loadJm();return;}if("favorites".equals(mode)){loadFavorites();return;}if("leaderboard".equals(mode)){loadLeaderboard();return;}if("category".equals(mode)){loadCategory();return;}SourceCapabilities.Source s=source();if(s==SourceCapabilities.EH){loadEhOnly(keyword,"eh");return;}if(s==SourceCapabilities.EXH){if(EhClient.accountAvailable(this))loadEhOnly(keyword,"exh");else showExhProblem(EhCapabilityStore.load(this));return;}if(s==SourceCapabilities.PICA){if(PicaClient.available(this))loadPicaSearch();else showPicaUnavailable();return;}loadCombined();}
    private void loadPicaSearch(){if(!requirePica())return;final int requested=page;final String query=keyword,cat=category;final int token=listBusy();worker.submit(()->{try{PicaClient.ComicPage value=query.isEmpty()?new PicaClient(this).browse("","","ld",requested):new PicaClient(this).search(query,requested,"ld",Collections.emptyList());UnifiedPicaCatalogSync.mergeAll(this,value.comics);List<String> ids=new ArrayList<>();for(PicaClient.Comic comic:value.comics)ids.add(comic.id);publishIds(token,ids,LocalizedText.ui(this,"第 "+value.page+" / "+value.pages+" 页","Page "+value.page+" / "+value.pages,""+value.page+" / "+value.pages+" ページ"),value.pages);}catch(Exception e){fail(token,"Pica",e);}});}
    private void loadEhOnly(String query,String surface){String label="exh".equals(surface)?"ExHentai":"E-Hentai";final int token=listBusy();EhOnlineFilterSpec spec=ehFilter.copy();worker.submit(()->{try{spec.freeText=query==null?"":query;List<EhClient.Comic> comics=new EhClient(this).browse(spec,surface);UnifiedEhCatalogSync.mergeAll(this,comics);List<String> ids=new ArrayList<>();for(EhClient.Comic comic:comics)ids.add(comic.id);String modeLabel=ehModeLabel(spec);publishIds(token,ids,LocalizedText.ui(this,label+" · "+modeLabel+" · "+ids.size()+" 本",label+" · "+modeLabel+" · "+ids.size()+" works",label+" · "+modeLabel+" · "+ids.size()+" 作品"),1);}catch(Exception e){fail(token,label,e);}});}
    private String ehModeLabel(EhOnlineFilterSpec spec){if(spec.mode==EhOnlineFilterSpec.Mode.POPULAR)return LocalizedText.ui(this,"热门","Popular","人気");if(spec.mode==EhOnlineFilterSpec.Mode.WATCHED)return LocalizedText.ui(this,"关注","Watched","ウォッチ");if(spec.mode==EhOnlineFilterSpec.Mode.TOPLIST)return LocalizedText.ui(this,"排行榜","Toplist","ランキング");if(spec.mode==EhOnlineFilterSpec.Mode.FAVORITES)return LocalizedText.ui(this,"收藏","Favorites","お気に入り");return LocalizedText.ui(this,"最新","Latest","最新");}
    private void loadCombined(){final int token=listBusy();final String keyword=this.keyword;worker.submit(()->{List<String> ids=new ArrayList<>();boolean corePartial=false,success=false;if(PicaClient.available(this))try{PicaClient.ComicPage value=keyword.isEmpty()?new PicaClient(this).browse("","","ld",1):new PicaClient(this).search(keyword,1,"ld",Collections.emptyList());UnifiedPicaCatalogSync.mergeAll(this,value.comics);success=true;for(PicaClient.Comic comic:value.comics)if(!ids.contains(comic.id))ids.add(comic.id);}catch(Exception e){corePartial=true;}try{List<EhClient.Comic> comics=new EhClient(this).search(keyword);UnifiedEhCatalogSync.mergeAll(this,comics);success=true;for(EhClient.Comic comic:comics)if(!ids.contains(comic.id))ids.add(comic.id);}catch(Exception e){corePartial=true;}if(EhClient.accountAvailable(this)){try{EhCapabilityStore.Snapshot capability=EhCapabilityStore.refresh(this,false);if(capability.available()){List<EhClient.Comic> comics=new EhClient(this).search(keyword,"exh");UnifiedEhCatalogSync.mergeAll(this,comics);success=true;for(EhClient.Comic comic:comics)if(!ids.contains(comic.id))ids.add(comic.id);}}catch(Exception ignored){}}if(!success){fail(token,source().label,new IllegalStateException(LocalizedText.ui(this,"未能加载来源，请检查网络后重试","Cannot load sources. Check your connection.","接続を確認してください")));return;}final boolean someCoreFailed=corePartial;BrowseRenderState state=prepareRenderState(ids,LocalizedText.ui(this,ids.size()+" 本",ids.size()+" works",ids.size()+" 作品"),1);dispatch(token,()->{showIds(state,false);if(someCoreFailed){offerRetry(token,1,false);retryNotice(LocalizedText.ui(this,"部分核心来源不可用","Some core sources are unavailable","一部の主要配信元を利用できません"));}});});}
    private void loadCategory(){if(!requirePica())return;final int requested=page;final String query=keyword,cat=category;final int token=listBusy();worker.submit(()->{try{PicaClient.ComicPage value=new PicaClient(this).browse(cat,"","dd",requested);UnifiedPicaCatalogSync.mergeAll(this,value.comics);List<String> ids=new ArrayList<>();for(PicaClient.Comic comic:value.comics)ids.add(comic.id);publishIds(token,ids,LocalizedText.ui(this,cat+" · 第 "+value.page+" / "+value.pages+" 页",cat+" · Page "+value.page+" / "+value.pages,cat+" · "+value.page+" / "+value.pages+" ページ"),value.pages);}catch(Exception e){fail(token,"Pica",e);}});}
    private void loadFavorites(){final int requested=page;final String query=keyword,cat=category;final int token=listBusy();worker.submit(()->{try{PicaClient.ComicPage value=new PicaClient(this).favorites(requested,"dd");UnifiedPicaCatalogSync.mergeAll(this,value.comics);UnifiedCatalogStore.Snapshot snapshot=UnifiedCatalogStore.load(this);List<String> ids=new ArrayList<>();for(PicaClient.Comic comic:value.comics){ids.add(comic.id);UnifiedCatalogStore.Entry entry=snapshot.byId.get(comic.id);if(entry!=null)entry.favorite=true;}UnifiedCatalogStore.save(this,snapshot);publishIds(token,ids,LocalizedText.ui(this,"收藏 · 第 "+value.page+" / "+value.pages+" 页","Favorites · Page "+value.page+" / "+value.pages,"お気に入り · "+value.page+" / "+value.pages+" ページ"),value.pages);}catch(Exception e){fail(token,"Pica",e);}});}
    private void loadLeaderboard(){final int token=listBusy();worker.submit(()->{try{List<PicaClient.Comic> comics=new PicaClient(this).leaderboard();UnifiedPicaCatalogSync.mergeAll(this,comics);List<String> ids=new ArrayList<>();for(PicaClient.Comic comic:comics)ids.add(comic.id);publishIds(token,ids,LocalizedText.ui(this,"排行榜 · "+ids.size()+" 本","Leaderboard · "+ids.size()+" works","ランキング · "+ids.size()+" 作品"),1);}catch(Exception e){fail(token,"Pica",e);}});}
    private int busy(){tagRun=null;retry.setVisibility(View.GONE);loading.setVisibility(View.VISIBLE);showStatus(LocalizedText.ui(this,"正在加载…","Loading…","読み込み中…"),Ui.MUTED);return ++generation;}
    private void dispatch(int token,Runnable action){runOnUiThread(()->{if(!destroyed&&token==generation)action.run();});}
    private void turnPage(int delta){turnPage(delta,this::reload);}
    void turnPage(int delta,Runnable load){
        int target=shownPage+delta;
        if(turning||loading.getVisibility()==View.VISIBLE||target<1||target>lastPages)return;
        if(source()==SourceCapabilities.PICA&&!requirePica())return;
        turning=true;page=target;load.run();
    }
    private void fail(int token,String sourceName,Exception e){dispatch(token,()->{boolean paging=turning;int target=page;if(turning){page=shownPage;turning=false;}loading.setVisibility(View.GONE);String m=e.getMessage()==null?"":e.getMessage();if(m.contains("会话无效")||m.contains("已过期")){showStatus("登录会话已过期",Ui.BAD);return;}if(sourceName.contains("ExH")&&(m.contains("当前不可访问")||m.contains("暂无法确认")||m.contains("需要先连接"))){showExhProblem(EhCapabilityStore.load(this));return;}if(paging||token==listToken)offerRetry(token,target,paging);
        if(paging){retryNotice(LocalizedText.ui(this,"加载失败，仍在第 "+shownPage+" 页","Load failed. Still on page "+shownPage,"読み込み失敗。現在 "+shownPage+" ページ"));return;}
        if(token!=listToken&&restoreTagStatus()){
            Toast.makeText(this,tr("暂时无法打开，请重试","Could not open. Try again.","取得できません。再試行してください"),Toast.LENGTH_SHORT).show();
            return;
        }
        showStatus(m.isEmpty()?sourceName+" 暂时不可用":sourceName+" · "+m,Ui.BAD);});}
    private void showExhProblem(EhCapabilityStore.Snapshot capability){loading.setVisibility(View.GONE);results.removeAllViews();hideStatus();LinearLayout card=Ui.card(this);card.addView(Ui.text(this,"ExHentai · 可选扩展",17,Ui.TEXT,true));card.addView(SettingsRow.statusLine(this,"状态",capability.label()));LinearLayout row=new LinearLayout(this);if(EhClient.accountAvailable(this))row.addView(primaryButton("重新检查",v->recheckExh()),new LinearLayout.LayoutParams(0,-2,1));else row.addView(primaryButton("连接 E-H 账号",v->startActivity(new Intent(this,EhAccountActivity.class))),new LinearLayout.LayoutParams(0,-2,1));Ui.gap(row,this,8);row.addView(button("切换到 E-H",v->selectSource("eh")),new LinearLayout.LayoutParams(0,-2,1));card.addView(row);results.addView(card);}
    private void recheckExh(){final int token=busy();worker.submit(()->{EhCapabilityStore.Snapshot capability=EhCapabilityStore.refresh(this,true);dispatch(token,()->{if(destroyed)return;if(capability.available())reload();else showExhProblem(capability);});});}
    private String onlineLabel(UnifiedCatalogStore.Entry entry){if(JmNative.isComic(entry.id))return "JM";if(!"eh".equals(entry.providerId))return "Pica";boolean eh=entry.sourceBindings.contains("eh"),exh=entry.sourceBindings.contains("exh");if(eh&&exh)return "E-H · ExH";return exh?"ExH":"E-H";}
    private BrowseRenderState prepareRenderState(List<String> ids,String label,int pages){
        boolean jm=ids.stream().anyMatch(JmNative::isComic);
        UnifiedCatalogStore.Snapshot catalog=jm?new UnifiedCatalogStore.Snapshot():UnifiedCatalogStore.load(this);
        if(jm)for(String id:ids){UnifiedCatalogStore.Entry entry=JmNative.entry(id);if(entry!=null)catalog.byId.put(id,entry);}
        BrowseRenderState state=new BrowseRenderState(
            ids,
            label,
            pages,
            catalog,
            jm?null:EhSemanticStore.load(this),
            jm?null:EhTagTranslationStore.load(this)
        );
        MobileTagRegistry registry=null;
        if(!ids.isEmpty())try{registry=MobileTagRegistry.load(this);}catch(Exception unavailable){/* use provider labels */}
        state.tags=new CrossSourceTags(registry);
        for(String id:ids){
            UnifiedCatalogStore.Entry item=catalog.byId.get(id);
            if(jm){
                if(!JmNative.indexTags(state.tags,id,state.jmEpoch))state.jmPending.add(id);
            }else if(item!=null)state.tags.index(item,state.semantics,state.translations);
        }
        return state;
    }
    private void publishIds(int token,List<String> ids,String label,int pages){
        BrowseRenderState state=prepareRenderState(ids,label,pages);
        finishPage(token,state);
    }
    private void finishPage(int token,BrowseRenderState state){
        dispatch(token,()->{boolean top=turning;turning=false;shownPage=page;showIds(state,top);});
    }
    private void refreshLastRenderedIds(){
        BrowseRenderState current=rendered;
        if(destroyed||current==null||current.jmEpoch>=0||loading.getVisibility()==View.VISIBLE||
                retry.getVisibility()==View.VISIBLE||current.ids.stream().noneMatch(EhClient::isEhId))return;
        int token=generation;
        worker.submit(()->{
            BrowseRenderState refreshed=prepareRenderState(current.ids,current.label,current.pages);
            dispatch(token,()->{
                if(!currentPage(current,token))return;
                current.tags=refreshed.tags;
                for(String id:current.ids)if(EhClient.isEhId(id)){
                    TextView label=cardTagViews.get(id);
                    UnifiedCatalogStore.Entry item=refreshed.catalog.byId.get(id);
                    if(label!=null&&item!=null)refreshLabel(label,refreshed,item);
                }
                offerPageTags(current,current.quick);
            });
        });
    }
    private final Map<String,TextView> cardTagViews=new HashMap<>();
    private void refreshLabel(TextView label,BrowseRenderState state,UnifiedCatalogStore.Entry item){
        List<String> words=state.tags.labels.get(item.id);
        String text=words==null||words.isEmpty()?cardTags(item,state.semantics,state.translations)
                :String.join(" · ",words.subList(0,Math.min(3,words.size())));
        label.setText(text);label.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);
    }
    private void discardPage(){
        tagRun=null;rendered=null;pendingJmRefresh=null;noTagResults=null;
        jmUpdates.clear();cardTagViews.clear();pageCards.clear();
    }
    private void bindJmRefresh(BrowseRenderState state,String id,View card,ImageView cover,
                               TextView name,TextView author,TextView tagText){
        long epoch=state.jmEpoch;
        jmUpdates.put(id,new Runnable(){
            String origin=JmNative.cover(id,epoch);
            public void run(){
                if(rendered!=state||card.getParent()!=results)return;
                UnifiedCatalogStore.Entry next=JmNative.entry(id);
                if(epoch!=JmNative.epoch()||next==null){expiredJmPage();return;}
                UnifiedCatalogStore.Entry old=state.catalog.byId.put(id,next);
                name.setText(next.title);
                author.setText(next.displayAuthor());
                state.tags.labels.remove(id);
                state.tags.groups.values().removeIf(g->g.ids.remove(id)&&g.ids.isEmpty());
                if(JmNative.indexTags(state.tags,id,epoch))state.jmPending.remove(id);
                else state.jmPending.add(id);
                refreshLabel(tagText,state,next);
                String fresh=JmNative.cover(id,epoch);
                if(!origin.equals(fresh)||(!old.title.equals(next.title)&&cover.getDrawable() instanceof TitleCoverDrawable))
                    CoverRepository.load(PicaBrowseActivity.this,cover,next,Ui.PLACEHOLDER);
                origin=fresh;
                if(tagRun==null)offerPageTags(state,state.quick);
            }
        });
    }

    private String cardTags(UnifiedCatalogStore.Entry entry,EhSemanticStore.Snapshot semantics,EhTagTranslationStore translations){if(JmNative.isComic(entry.id)&&entry.tags.isEmpty())return JmNative.tagLine(entry.id);if(!"eh".equals(entry.providerId))return entry.tags.isEmpty()?"":String.join(" · ",entry.tags.subList(0,Math.min(3,entry.tags.size())));EhSemanticStore.Record record=semantics.byComicId.get(entry.id);if(record==null||record.rawTags.isEmpty())return entry.tags.isEmpty()?"":String.join(" · ",entry.tags.subList(0,Math.min(3,entry.tags.size())));ArrayList<String> labels=new ArrayList<>();for(EhSemanticStore.Tag tag:record.rawTags){if("language".equals(tag.namespace)||"reclass".equals(tag.namespace))continue;String value=translations.display(tag.namespace,tag.value);if(!labels.contains(value))labels.add(value);if(labels.size()>=3)break;}return String.join(" · ",labels);}
    private void showIds(BrowseRenderState state,boolean top){
        if(destroyed)return;
        discardPage();
        if(state.jmEpoch>=0&&state.jmEpoch!=JmNative.epoch()){expiredJmPage();return;}
        rendered=state;
        lastIds=new ArrayList<>(state.ids);lastLabel=state.label;lastPages=state.pages;
        loading.setVisibility(View.GONE);showStatus(state.label,Ui.MUTED);
        results.removeAllViews();seenBadges.clear();
        for(String id:state.ids){
            UnifiedCatalogStore.Entry entry=state.catalog.byId.get(id);
            if(entry==null)continue;
            LinearLayout card=Ui.card(this);
            LinearLayout row=new LinearLayout(this);
            ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            row.addView(cover,new LinearLayout.LayoutParams(Ui.dp(this,82),Ui.dp(this,116)));
            LinearLayout text=new LinearLayout(this);
            text.setOrientation(LinearLayout.VERTICAL);text.setPadding(Ui.dp(this,12),0,0,0);
            TextView name=Ui.text(this,entry.title,17,Ui.TEXT,true);text.addView(name);
            TextView seenBadge=ReadingStatusBadge.make(this,11);ReadingStatusBadge.bind(seenBadge,entry.id);
            seenBadges.put(id,seenBadge);text.addView(seenBadge);
            TextView author=Ui.text(this,entry.displayAuthor(),12,Ui.MUTED,false);text.addView(author);
            TextView tagText=Ui.text(this,"",11,Ui.PRIMARY,false);
            refreshLabel(tagText,state,entry);
            cardTagViews.put(id,tagText);
            text.addView(tagText);
            text.addView(Ui.text(this,onlineLabel(entry),11,Ui.MUTED,false));
            row.addView(text,new LinearLayout.LayoutParams(0,-2,1));card.addView(row);
            CoverRepository.load(this,cover,entry,Ui.PLACEHOLDER);
            if(JmNative.isComic(id))bindJmRefresh(state,id,card,cover,name,author,tagText);
            card.setOnClickListener(v->{
                if(!JmNative.isComic(id)){open(entry);return;}
                UnifiedCatalogStore.Entry current=JmNative.entry(id);
                if(current==null||state.jmEpoch!=JmNative.epoch()){expiredJmPage();return;}
                stopTags();
                pendingJmRefresh=jmUpdates.get(id);
                open(current);
            });
            results.addView(card);pageCards.put(id,card);
        }
        offerPageTags(state,null);
        retry.setVisibility(View.GONE);
        if(state.ids.isEmpty())results.addView(Ui.text(this,LocalizedText.ui(this,"没有匹配的作品，试试其他关键词或筛选条件。","No results. Try another keyword or filter.","該当なし。検索語や条件を変更してください。"),14,Ui.MUTED,false));
        if(state.pages>1){
            LinearLayout nav=new LinearLayout(this);
            Button prev=button("上一页",v->turnPage(-1)),next=button("下一页",v->turnPage(1));
            prev.setEnabled(shownPage>1);next.setEnabled(shownPage<state.pages);
            prev.setAlpha(prev.isEnabled()?1f:.45f);next.setAlpha(next.isEnabled()?1f:.45f);
            nav.addView(prev,new LinearLayout.LayoutParams(0,-2,1));Ui.gap(nav,this,6);
            nav.addView(next,new LinearLayout.LayoutParams(0,-2,1));results.addView(nav);
        }
        if(top)resetViewportAfterPage(viewport,generation);
    }
    private void resetViewportAfterPage(ScrollView view,int token){
        // The clicked footer may still own focus during the replacement layout.
        view.setFocusableInTouchMode(true);view.requestFocus();view.scrollTo(0,0);
        view.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener(){
            public boolean onPreDraw(){if(view.getViewTreeObserver().isAlive())view.getViewTreeObserver().removeOnPreDrawListener(this);
                if(!destroyed&&token==generation&&view==viewport)view.scrollTo(0,0);return true;}
        });
    }
    private void showStatus(String text,int color){status.setOnClickListener(null);status.setClickable(false);status.setMinHeight(0);status.setText(LocalizedText.ui(this,text));status.setTextColor(color);status.setVisibility(text==null||text.isEmpty()?View.GONE:View.VISIBLE);}
    private void hideStatus(){if(status!=null)status.setVisibility(View.GONE);}
    private void open(UnifiedCatalogStore.Entry entry){Intent i=new Intent(this,UnifiedComicDetailActivity.class);i.putExtra("comicId",entry.id);i.putExtra("title",entry.title);i.putExtra("author",entry.author);startActivity(i);}
    private Runnable pendingJmRefresh;
    private void expiredJmPage(){
        clearResults();
        showStatus(LocalizedText.ui(this,"JM 会话或列表已过期，请重新搜索","JM results expired. Search again.","JM の結果が期限切れです。再検索してください。"),Ui.MUTED);
    }
    private final java.util.Map<String,TextView> seenBadges=new java.util.HashMap<>();
    @Override protected void onResume(){
        super.onResume();
        if(rendered!=null&&rendered.jmEpoch>=0&&rendered.jmEpoch!=JmNative.epoch()){expiredJmPage();return;}
        Runnable refresh=pendingJmRefresh;pendingJmRefresh=null;
        if(refresh!=null)refresh.run();
        seenBadges.forEach((id,badge)->ReadingStatusBadge.bind(badge,id));
    }
    @Override protected void onPause(){stopTags();super.onPause();}
    @Override protected void onDestroy(){destroyed=true;discardPage();worker.shutdownNow();super.onDestroy();}
}
