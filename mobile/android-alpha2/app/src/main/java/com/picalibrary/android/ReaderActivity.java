package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;
import java.util.*;
import java.util.concurrent.*;

public class ReaderActivity extends LocaleAwareActivity {
    private FrameLayout root, canvas;
    private LinearLayout top, bottom;
    private TextView heading, counter;
    private Button retry, nextPageButton, bookmarkButton, previousPageButton, chapterButton;
    private boolean showingChapterEnd, showingChapterStart;
    private ProgressBar loading;
    private SeekBar seek;
    private MashBookmarkRail bookmarkRail;
    private ImageView preview;
    private Future<?> previewJob;
    private int previewSerial;
    private Runnable pendingPreview;
    private void clearPreview(){
        previewSerial++;
        if(pendingPreview!=null){main.removeCallbacks(pendingPreview);pendingPreview=null;}
        if(previewJob!=null){previewJob.cancel(true);previewJob=null;}
        if(preview!=null){preview.setVisibility(View.GONE);preview.setImageDrawable(null);}
    }
    private void previewPage(int page){
        clearPreview();
        if(!dragging||!chapterReady||page<0||page>=pages.size())return;
        final int serial=previewSerial;
        final String path=pages.get(page).url;
        pendingPreview=()->{
            if(destroyed||!dragging||previewSerial!=serial)return;
            previewJob=metadata.submit(()->{
                Bitmap thumb=images.cachedPreview(path);
                if(thumb==null)return;
                main.post(()->{
                    if(!dragging||destroyed||serial!=previewSerial||page!=seek.getProgress()){
                        thumb.recycle();return;
                    }
                    int space=bottom.getTop()-top.getBottom()-Ui.dp(this,12);
                    if(space<Ui.dp(this,48)){thumb.recycle();return;}
                    int height=Math.min(space,Ui.dp(this,158));
                    FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Ui.dp(this,116),height,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
                    lp.bottomMargin=bottom.getHeight()+Ui.dp(this,6);
                    preview.setLayoutParams(lp);
                    preview.setImageBitmap(thumb);
                    preview.setVisibility(View.VISIBLE);
                });
            });
        };
        main.postDelayed(pendingPreview,80);
    }
    private void cancelSeek(){
        if(!dragging)return;
        dragging=false;clearPreview();
        if(chapterReady)updateCounter();
    }
    private ViewPager2 pager;
    private RecyclerView continuous;
    private ReaderSource source;
    private ReaderImages images;
    private ReaderProgress progress;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService metadata = Executors.newFixedThreadPool(2);
    private Future<?> chapterRequest;
    private final Set<Holder> holders = new HashSet<>();
    private ReaderPaper paper;
    ReaderMenu menuPalette;
    private void applyPaper(ReaderPaper next){
        paper=next;
        for(Holder h:holders)h.picture.setColorFilter(next.filter);
    }
    private List<BridgeClient.ChapterItem> chapters = new ArrayList<>();
    private List<BridgeClient.PageItem> pages = new ArrayList<>();
    private String comic, title, chapter, desiredChapter, chapterError="", completionRecordedChapter="";
    private int index, generation, mode;
    private boolean chrome, dragging, destroyed, chapterReady, rebuilding;
    private final Runnable syncProgress = () -> progress.sync();
    private boolean manualChrome;
    private final ReaderJumpTrail trail=new ReaderJumpTrail();
    private PersonalReadingMarks.Bookmark previousJump(){
        return trail.previous(source.kind(),chapterReady?chapter:null,chapterReady?index:-1);
    }
    private AlertDialog pageDialog;
    private final Runnable hideChrome = () -> { if(!destroyed && chapterReady && chrome) setChrome(false); };

    private boolean detailExactChapter, exactBookmarkPage;
    private int detailStartPage=-1;
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.applyTheme(this);TideTheme.controls(this);
        detailExactChapter=saved!=null?saved.getBoolean("exactChapter"):getIntent().getBooleanExtra("detailExactChapter",false);
        detailStartPage=saved==null?getIntent().getIntExtra("detailStartPage",-1):saved.getInt("pendingDetailStart",-1);
        exactBookmarkPage=saved==null?getIntent().getBooleanExtra("exactBookmarkPage",false):saved.getBoolean("exactBookmarkPage");
        if(exactBookmarkPage)detailExactChapter=true;
        String sourceKind = getIntent().getStringExtra("source");
        if(JmNative.isComic(getIntent().getStringExtra("comicId")))source=new JmReaderSource(this);else if("phone".equals(sourceKind))source=new PhoneDownloadReaderSource(this);else if("remote".equals(sourceKind))source=new RemoteReaderSource(this);else if("pica".equals(sourceKind))source=new PicaReaderSource(this);else if("eh".equals(sourceKind))source=new EhReaderSource(this);else source=new DesktopReaderSource(this);
        trail.restore(saved,source.kind());
        images = new ReaderImages(this, source);
        progress = new ReaderProgress(this, source);
        comic = getIntent().getStringExtra("comicId"); title = getIntent().getStringExtra("title");
        desiredChapter = saved == null ? getIntent().getStringExtra("episodeId") : saved.getString("chapter");
        if (desiredChapter == null || desiredChapter.isEmpty()) desiredChapter = progress.recentChapter(comic);
        paper=ReaderPaper.load(this);
        ReaderSettingsStore.Snapshot localSettings = ReaderSettingsStore.local(this);mode = localSettings.mode;
        getWindow().setStatusBarColor(Color.BLACK); getWindow().setNavigationBarColor(Color.BLACK);if (localSettings.keepOn) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        render(); syncPortableSettings(); loadInitial(); progress.sync();
    }
    private Button button(String text, View.OnClickListener click) {Button b = new Button(this); b.setText(text); b.setTextColor(Color.WHITE);b.setBackgroundColor(Color.TRANSPARENT); b.setAllCaps(false); b.setTextSize(13); b.setOnClickListener(click); return b;}
    private void render() {
        root = new FrameLayout(this); root.setBackgroundColor(Color.BLACK);canvas = new FrameLayout(this); root.addView(canvas, new FrameLayout.LayoutParams(-1, -1));
        loading = new ProgressBar(this); root.addView(loading, new FrameLayout.LayoutParams(48, 48, Gravity.CENTER));retry = button("读取失败，点此重试", v -> loadInitial()); retry.setVisibility(View.GONE);root.addView(retry, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setBackgroundColor(0xdd111111);top.addView(button("返回", v -> finish()));heading = Ui.text(this, title == null ? "阅读" : title, 15, Color.WHITE, true); heading.setMaxLines(1);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);top.addView(heading, new LinearLayout.LayoutParams(0, -2, 1)); bookmarkButton=button(LocalizedText.ui(this,"书签","Bookmarks","しおり"),v->showBookmarks());
        bookmarkButton.setMinWidth(Ui.dp(this,48));bookmarkButton.setMinimumWidth(Ui.dp(this,48));
        bookmarkButton.setPadding(Ui.dp(this,6),0,Ui.dp(this,6),0);top.addView(bookmarkButton);
        bookmarkButton.setOnLongClickListener(v->{showBookmarks(true);return true;});
        chapterButton=button(LocalizedText.ui(this,"章节","Chapters","章"),v->chooseChapter());
        chapterButton.setVisibility(View.GONE);
        top.addView(chapterButton);root.addView(top,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        bottom = new LinearLayout(this); bottom.setOrientation(LinearLayout.VERTICAL); bottom.setBackgroundColor(0xdd111111);counter = Ui.text(this, "正在读取章节…", 13, Color.WHITE, false); counter.setGravity(Gravity.CENTER); bottom.addView(counter);seek = new SeekBar(this); bottom.addView(seek);
        counter.setMinimumHeight(Ui.dp(this,44));
        counter.setOnClickListener(v->showPageJump());
        counter.setOnLongClickListener(v->{
            if(dragging||!chapterReady||pageDialog!=null)return false;
            PersonalReadingMarks.Bookmark back=quickReturn();
            if(back==null)return false;
            jumpToBookmark(back,true);
            setChrome(true);
            return true;
        });
        counter.setEnabled(false);
        if(TideTheme.active(this)){
            android.content.res.ColorStateList accent=android.content.res.ColorStateList.valueOf(TideTheme.ink(TideTheme.choice(this),true));
            seek.setThumbTintList(accent);seek.setProgressTintList(accent);
            loading.setIndeterminateTintList(accent);
        }
        seek.setMinimumHeight(Ui.dp(this,38));
        seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff53616a));
        if(MashTheme.active(this)){
            android.content.res.ColorStateList lavender=android.content.res.ColorStateList.valueOf(0xffe5c3f7);
            seek.setThumbTintList(null);
            seek.setThumb(MashGlyph.thumb(this));
            seek.setThumbOffset(Ui.dp(this,10));
            seek.setProgressTintList(lavender);
            seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff615874));
            bookmarkRail=new MashBookmarkRail(seek);
            seek.setForeground(bookmarkRail);
            loading.setIndeterminateTintList(lavender);
        }
        seek.setEnabled(false);
        preview=new ImageView(this);
        preview.setVisibility(View.GONE);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int frame=Ui.dp(this,4);
        preview.setPadding(frame,frame,frame,frame);
        preview.setBackground(Ui.rounded(0xeb141414,10,this));
        root.addView(preview);
        seek.setOnTouchListener((v,event)->{
            if(event.getActionMasked()==MotionEvent.ACTION_CANCEL)cancelSeek();
            return false;
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s){dragging=true;previewPage(s.getProgress());main.removeCallbacks(hideChrome);}
            public void onProgressChanged(SeekBar s,int value,boolean user){
                if(!user)return;
                if(dragging){counter.setText((value+1)+" / "+pages.size());previewPage(value);}
                else if(chapterReady&&value!=index)jumpPage(value);
            }
            public void onStopTrackingTouch(SeekBar s){
                if(!dragging)return;
                dragging=false;clearPreview();jumpPage(s.getProgress());setChrome(true);
            }
        });
        LinearLayout actions = new LinearLayout(this);previousPageButton=button("上一页",v->flip(-1));previousPageButton.setVisibility(View.INVISIBLE);actions.addView(previousPageButton, new LinearLayout.LayoutParams(0, -2, 1));actions.addView(button("阅读设置", v -> displayOptions()), new LinearLayout.LayoutParams(0, -2, 1));nextPageButton=button("下一页", v -> flip(1));nextPageButton.setEnabled(false);nextPageButton.setTag("reader-forward");nextPageButton.setMinHeight(Ui.dp(this,48));actions.addView(nextPageButton, new LinearLayout.LayoutParams(0, -2, 1));bottom.addView(actions); root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        root.setOnApplyWindowInsetsListener((v, insets) -> {top.setPadding(0, insets.getSystemWindowInsetTop(), 0, 0);bottom.setPadding(0, 0, 0, insets.getSystemWindowInsetBottom()); return insets;});setContentView(root); setChrome(true);
    }
    private void syncPortableSettings() {metadata.submit(() -> {ReaderSettingsStore.reconcile(ReaderActivity.this);main.post(() -> {if (destroyed) return;ReaderSettingsStore.Snapshot snapshot=ReaderSettingsStore.local(this);boolean modeChanged = mode != snapshot.mode;mode = snapshot.mode;if (snapshot.keepOn) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);if (modeChanged && chapterReady){buildPages();updateCounter();prefetchAround();}});});}
    private void loadInitial() {
        final int serial = ++generation;if (chapterRequest != null) chapterRequest.cancel(true);chapterError="";retry.setText(LocalizedText.ui("读取失败，点此重试"));retry.setOnClickListener(v->loadInitial());loading.setVisibility(View.VISIBLE); retry.setVisibility(View.GONE); chapterReady = false;
        updateBookmarkIndicator();updateChapterAdvance();
        chapterRequest = metadata.submit(() -> {try {List<BridgeClient.ChapterItem> available = source.chapters(comic);available.removeIf(c -> c.downloadedPictures <= 0); available.sort(Comparator.comparingInt(c -> c.order));if (available.isEmpty()) throw new IllegalStateException("没有可读章节");String selected = desiredChapter;
                if (selected == null || selected.isEmpty()) {try { selected = source.recentChapter(comic); }catch (Exception ignored) { selected = ""; }}
                if ((selected == null || selected.isEmpty()) && source instanceof DesktopReaderSource) {try { for (BridgeClient.RecentItem r : BridgeClient.recent(ReaderActivity.this, 100)) if (r.comic.id.equals(comic)) { selected = r.episodeId; break; } }catch (Exception ignored) {}}
                selected=initialChapterId(available,selected,detailExactChapter);
                if(selected==null)throw new IllegalStateException(LocalizedText.ui(this,"上次选择的章节暂不可用，请返回目录","Chapter unavailable; return to the directory","選択した章を開けません。目次に戻ってください"));BridgeClient.ChapterData data = source.chapter(comic, selected);
                final String requested=selected;
                main.post(() -> { if (valid(serial)) {
                    chapters=available;
                    int start=detailStartPage;
                    if(exactBookmarkPage&&!bookmarkTargetAvailable(data,requested,start)){failChapter(unavailableBookmark());return;}
                    detailStartPage=-1;exactBookmarkPage=false;apply(data,start);
                } });
            } catch (Exception e) { String reason=readerError(e);main.post(() -> { if (valid(serial)) failChapter(reason); }); }});
    }
    static String initialChapterId(List<BridgeClient.ChapterItem> available,String selected,boolean exact){
        for(BridgeClient.ChapterItem c:available)if(c.id.equals(selected))return c.id;
        return exact||available.isEmpty()?null:available.get(0).id;
    }
    private boolean valid(int serial) { return !destroyed && serial == generation; }
    private String readerError(Exception e){String value=e.getMessage()==null?"":e.getMessage().trim();if(value.contains("HTTP 509"))return "请求过于频繁，请稍后重试";if(value.contains("HTTP 403"))return "站点暂时拒绝访问";if(value.contains("页列表不完整"))return "漫画页列表读取不完整";if(value.contains("没有可读取图片")||value.contains("图片页没有可读取图片"))return "图片地址解析失败";if(value.contains("timed out")||value.contains("timeout"))return "网络请求超时";if(value.isEmpty())return "暂时无法读取";return value.length()>72?value.substring(0,72):value;}
    private void failChapter(String reason) {chapterError=reason==null?"":reason;loading.setVisibility(View.GONE); retry.setVisibility(View.VISIBLE);setChrome(true);if(source instanceof EhReaderSource&&EhClient.isEhId(comic)){retry.setText(LocalizedText.ui("读取失败 · 点此查看"));retry.setOnClickListener(v->showChapterFailure());}String label=sourceLabel();counter.setText(chapterError.isEmpty()?LocalizedText.ui("无法读取章节 · ")+label:label+" · "+chapterError);}
    private void loadChapter(String id, int start) { loadChapter(id, start, false); }

    private void loadChapter(String id, int start, boolean exactPage) {
        loadChapter(id,start,exactPage,null);
    }
    private void loadChapter(String id,int start,boolean exactPage,PersonalReadingMarks.Bookmark returning){
        save(true);
        desiredChapter = id;
        exactBookmarkPage = exactPage;
        detailStartPage = start;
        detailExactChapter = true;
        trail.beginReturn(returning);
        final int serial = ++generation;
        if (chapterRequest != null) chapterRequest.cancel(true);
        retry.setOnClickListener(v -> loadChapter(id, start, exactPage,returning));
        if(pageDialog!=null)pageDialog.dismiss();
        counter.setEnabled(false);seek.setEnabled(false);dragging=false;clearPreview();
        counter.setText(LocalizedText.ui("正在读取章节…"));
        chapterError = "";chapterReady = false;loading.setVisibility(View.VISIBLE);retry.setVisibility(View.GONE);clearPages();
        images.prefetch(java.util.Collections.emptyList());
        updateBookmarkIndicator();updateChapterAdvance();
        chapterRequest = metadata.submit(() -> {
            try {
                BridgeClient.ChapterData data = source.chapter(comic, id);
                main.post(() -> {
                    if (!valid(serial)) return;
                    if (exactPage && !bookmarkTargetAvailable(data, id, start)) { failChapter(unavailableBookmark());return; }
                    exactBookmarkPage = false;detailStartPage = -1;apply(data, start);

                });
            } catch (Exception e) {
                String reason = readerError(e);
                main.post(() -> { if (valid(serial)) failChapter(reason); });
            }
        });
    }

    static boolean bookmarkTargetAvailable(BridgeClient.ChapterData data, String episode, int index) {
        return data != null && data.episode != null && episode.equals(data.episode.id)
                && data.pages != null && index >= 0 && index < data.pages.size();
    }

    static Intent bookmarkIntent(Context context, String work, String title, String author,
            PersonalReadingMarks.Bookmark mark) {
        return new Intent(context, ReaderActivity.class).putExtra("comicId", work)
                .putExtra("title", title).putExtra("author", author).putExtra("episodeId", mark.chapter)
                .putExtra("source", mark.source).putExtra("detailExactChapter", true)
                .putExtra("detailStartPage", mark.page).putExtra("exactBookmarkPage", true);
    }

    private String unavailableBookmark() {
        if(getIntent().getBooleanExtra("historyResume",false)&&exactBookmarkPage)
            return LocalizedText.ui(this,"历史记录中的章节或页码已不可用，请返回详情选章","Saved reading position unavailable. Choose a chapter in details.","履歴の位置を開けません。詳細から章を選択してください");
        return LocalizedText.ui(this, "书签对应的章节或页码暂不可用", "The bookmarked chapter or page is unavailable", "しおりの章またはページを開けません");
    }

    private List<PersonalReadingMarks.Bookmark> readerMarks=Collections.emptyList();
    private void refreshMarks(){
        readerMarks=PersonalReadingMarks.bookmarks(this,comic);
        updateBookmarkIndicator();
    }
    static boolean markedAt(List<PersonalReadingMarks.Bookmark> marks,String kind,String chapter,int index){
        for(PersonalReadingMarks.Bookmark m:marks)if(m.at(kind,chapter,index))return true;
        return false;
    }
    static void styleBookmark(Button button,boolean marked){
        Context c=button.getContext();
        button.setSelected(marked);
        button.setContentDescription(marked?LocalizedText.ui(c,"书签 · 本页已标记","Bookmarks · Page bookmarked","しおり · 登録済み"):
            LocalizedText.ui(c,"书签 · 长按添加当前页","Bookmarks · Hold to add this page","しおり · 長押しで追加"));
        int ink=TideTheme.active(c)?TideTheme.ink(TideTheme.choice(c),true):Ui.readableInk(Ui.PRIMARY,0xff353535);
        if(MashTheme.active(c))ink=MashBookmarkRail.ROSE;
        button.setTextColor(marked?Ui.contrastInk(ink):Color.WHITE);
        button.setBackground(marked?Ui.pressable(c,ink,Ui.actionRadius(c)):new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
    }
    private void updateBookmarkIndicator(){
        if(bookmarkRail!=null)bookmarkRail.bind(readerMarks,source.kind(),chapterReady?chapter:null,chapterReady?pages.size():0);
        boolean marked=chapterReady&&!pages.isEmpty()&&markedAt(readerMarks,source.kind(),chapter,index);
        if(bookmarkButton.isSelected()!=marked||bookmarkButton.getContentDescription()==null)
            styleBookmark(bookmarkButton,marked);
    }
    private void showBookmarks(){showBookmarks(false);}
    private void showBookmarks(boolean quick) {
        setChrome(true);main.removeCallbacks(hideChrome);
        final boolean canAdd = chapterReady && !pages.isEmpty() && chapter != null;
        final String originalChapter = chapter;
        final int originalPage = index;
        final int order = subscriptionChapterOrder;
        String chapterTitle = "";
        for (BridgeClient.ChapterItem item : chapters)
            if (item.id.equals(originalChapter)) { chapterTitle = item.title;break; }
        final String label = chapterTitle;
        ReadingBookmarkSheet.Add add = canAdd ? () -> {
            PersonalReadingMarks.Bookmark result = PersonalReadingMarks.add(
                    this, comic, source.kind(), originalChapter, label, order, originalPage);
            if (result == null) Toast.makeText(this, LocalizedText.ui(this,
                    "书签已达上限，请先移除一个", "Bookmark limit reached. Remove one first.", "上限に達しました。しおりを1つ削除してください。"), Toast.LENGTH_SHORT).show();
            return result;
        } : null;
        if(quick&&add!=null){
            boolean existing=markedAt(readerMarks,source.kind(),chapter,index);
            if(existing||add.currentPage()!=null){
                refreshMarks();
                Toast.makeText(this,existing?LocalizedText.ui(this,"本页已有书签","Already bookmarked","登録済み"):
                    LocalizedText.ui(this,"已添加书签","Bookmark added","しおりを追加しました"),Toast.LENGTH_SHORT).show();
            }
            scheduleHide();return;
        }
        PersonalReadingMarks.Bookmark current=canAdd ? new PersonalReadingMarks.Bookmark(
                "",source.kind(),originalChapter,label,order,originalPage,"") : null;
        PersonalReadingMarks.Bookmark back=previousJump();
        ReadingBookmarkSheet.show(this, comic, target -> {
            if(target==back){jumpToBookmark(back,true);return;}
            if(current!=null && !target.at(current.source,current.chapter,current.page)
                    && target.source.equals(current.source)
                    && (target.chapter.equals(chapter) ? target.page<pages.size()
                        : initialChapterId(chapters,target.chapter,true)!=null))
                trail.remember(current);
            jumpToBookmark(target,false);
        }, add, this::refreshMarks, this::scheduleHide,current,back);
    }

    private void jumpToBookmark(PersonalReadingMarks.Bookmark mark,boolean returning) {
        if (!mark.source.equals(source.kind())) {
            save(true);
            startActivity(bookmarkIntent(this, comic, title, getIntent().getStringExtra("author"), mark));
            finish();
            return;
        }
        if (chapterReady && mark.chapter.equals(chapter)) {
            if (mark.page < pages.size()) {go(mark.page, false);if(returning){trail.arrived(mark);updateCounter();}}
            else Toast.makeText(this, unavailableBookmark(), Toast.LENGTH_SHORT).show();
            return;
        }
        if (initialChapterId(chapters, mark.chapter, true) == null) {
            Toast.makeText(this, unavailableBookmark(), Toast.LENGTH_SHORT).show();
            return;
        }
        loadChapter(mark.chapter, mark.page, true, returning?mark:null);
    }
    private void apply(BridgeClient.ChapterData data, int start) {subscriptionChapterOrder=data.episode.order;chapterError="";chapter = desiredChapter = data.episode.id; pages = data.pages;progress.chapterMetadata(data.episode.id,data.episode.title,data.episode.order);index = ReaderPolicy.clampPage(start == -2 ? pages.size() - 1 : start >= 0 ? start : progress.position(comic, chapter, data.progressIndex), pages.size());heading.setText(readerHeading(title==null?LocalizedText.ui("漫画"):title,data.episode.title,chapters.size()));loading.setVisibility(View.GONE); chapterReady = true; seek.setMax(Math.max(0, pages.size() - 1));trail.loaded(source.kind(),chapter,index);buildPages(); updateCounter();prefetchAround();if (pages.isEmpty()) { counter.setText(LocalizedText.ui("该章节尚无可读取页面")); setChrome(true); }else if(atChapterEnd())setChrome(true);else scheduleHide();}
    private void clearPages() {if (pager != null) pager.setAdapter(null); if (continuous != null) continuous.setAdapter(null);for (Holder holder : new ArrayList<>(holders)) holder.cancel();holders.clear(); canvas.removeAllViews(); pager = null; continuous = null;}
    private void buildPages() {
        rebuilding = true; int restore = index; clearPages(); Pages adapter = new Pages();
        if (mode == 2) {continuous = new RecyclerView(this); LinearLayoutManager layout = new LinearLayoutManager(this);continuous.setLayoutManager(layout);
            continuous.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{
                if(view!=continuous||destroyed)return;
                int shrink=(ob-ot)-(b-t);
                if(shrink>0&&r-l==or-ol&&index==pages.size()-1&&showingChapterEnd){
                    RecyclerView.ViewHolder tail=continuous.findViewHolderForAdapterPosition(index);
                    if(tail!=null){
                        int remaining=tail.itemView.getBottom()-view.getHeight();
                        if(remaining>0&&remaining<=shrink)continuous.scrollBy(0,remaining);
                    }
                }
                refreshScrollEnd();
            }); continuous.setItemAnimator(null); continuous.setAdapter(adapter);continuous.addOnScrollListener(new RecyclerView.OnScrollListener() {public void onScrolled(RecyclerView v, int dx, int dy) {if(rebuilding||destroyed||v!=continuous||!chapterReady)return;
            View middle=v.findChildViewUnder(v.getWidth()/2f,v.getHeight()/2f);
            int p=ReaderPolicy.scrollPage(layout.findFirstVisibleItemPosition(),layout.findLastVisibleItemPosition(),
                    middle==null?-1:v.getChildAdapterPosition(middle),index,pages.size(),dy!=0,
                    v.canScrollVertically(-1),v.canScrollVertically(1));
            if(p!=index)selected(p);
            else refreshScrollEnd();
        }});
        canvas.addView(continuous, new FrameLayout.LayoutParams(-1, -1));
        layout.scrollToPositionWithOffset(restore, 0);}
        else {pager = new ViewPager2(this); pager.setLayoutDirection(mode == 1 ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);pager.setOffscreenPageLimit(1); pager.setAdapter(adapter);final ViewPager2 owner=pager;pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {public void onPageSelected(int p) { if (!rebuilding && !destroyed && chapterReady && pager==owner) selected(p); }});canvas.addView(pager, new FrameLayout.LayoutParams(-1, -1)); pager.setCurrentItem(restore, false);}index = restore; rebuilding = false;
    }
    private void selected(int p) { if (p != index && manualChrome) { manualChrome=false; setChrome(false); } index = ReaderPolicy.clampPage(p, pages.size()); updateCounter();prefetchAround(); save(false);if(atChapterEnd())setChrome(true); }
    private void prefetchAround(){int count=StorageSettings.prefetchPages(this);List<String> targets=new ArrayList<>();if(count>0&&!pages.isEmpty())for(int step=1;step<=count;step++){int p=index+step;if(p>=pages.size())break;targets.add(pages.get(p).url);}images.prefetch(targets);}
    private String sourceLabel(){
        if(source instanceof JmReaderSource)return "JM";
        if(source instanceof PhoneDownloadReaderSource)return LocalizedText.ui(this,"手机","Device","端末");
        if(source instanceof RemoteReaderSource)return "WebDAV";
        if(source instanceof PicaReaderSource)return "Pica";
        if(source instanceof EhReaderSource)return "E-H";
        return LocalizedText.ui(this,"电脑","Desktop","PC");
    }
    private void jumpPage(int target){
        if(!chapterReady||target<0||target>=pages.size())return;
        if(target!=index){
            int ch=currentChapterIndex();
            trail.remember(new PersonalReadingMarks.Bookmark("",source.kind(),chapter,
                ch<0?"":chapters.get(ch).title,subscriptionChapterOrder,index,""));
            go(target,false);
        }
        updateCounter();
    }
    private void showPageJump(){
        if(!chapterReady||pages.size()<2||dragging||pageDialog!=null)return;
        main.removeCallbacks(hideChrome);
        int serial=generation,count=pages.size();
        EditText input=new EditText(this);
        ReaderMenu.field(input,this);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        input.setHint("1 – "+count);
        input.setText(String.valueOf(index+1));input.selectAll();
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this,20),Ui.dp(this,8),Ui.dp(this,20),0);
        box.addView(input,new LinearLayout.LayoutParams(-1,-2));
        TextView error=Ui.text(this,LocalizedText.ui(this,"请输入 1 到 "+count+" 的页码","Enter 1 to "+count,"1～"+count+" を入力してください"),13,ReaderMenu.of(this).error,false);
        error.setPadding(0,Ui.dp(this,4),0,0);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        error.setVisibility(View.GONE);
        box.addView(error,new LinearLayout.LayoutParams(-1,-2));
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){
                if(ReaderPolicy.pageIndex(s.toString(),count)>=0)error.setVisibility(View.GONE);
            }
        });
        AlertDialog.Builder builder=new AlertDialog.Builder(this)
            .setTitle(LocalizedText.ui(this,"跳至本章页码","Go to page","ページ移動")+" · 1 – "+count)
            .setView(box).setNegativeButton(LocalizedText.ui("取消"),null)
            .setPositiveButton(LocalizedText.ui(this,"跳转","Go","移動"),null);
        PersonalReadingMarks.Bookmark back=previousJump();
        if(back!=null&&back.source.equals(source.kind())&&back.chapter.equals(chapter)&&back.page!=index&&back.page<count)
            builder.setNeutralButton(LocalizedText.ui(this,"回到第 "+(back.page+1)+" 页","Back to "+(back.page+1),(back.page+1)+" ページに戻る"),
                (d,w)->{if(serial==generation)jumpToBookmark(back,true);});
        AlertDialog dialog=builder.create();pageDialog=dialog;
        dialog.setOnDismissListener(d->{pageDialog=null;if(!destroyed)scheduleHide();});
        dialog.show();
        Runnable submit=()->{
            if(!dialog.isShowing()||serial!=generation||destroyed)return;
            int target=ReaderPolicy.pageIndex(input.getText().toString(),count);
            if(target<0){
                error.setVisibility(View.VISIBLE);
                input.selectAll();return;
            }
            dialog.dismiss();jumpPage(target);
        };
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->submit.run());
        input.setOnEditorActionListener((v,id,key)->HomeActivity.handleLibrarySearchAction(
            id==android.view.inputmethod.EditorInfo.IME_ACTION_GO?android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH:id,key,submit));
        input.requestFocus();
        if(dialog.getWindow()!=null)dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
    private int currentChapterIndex(){for(int i=0;i<chapters.size();i++)if(chapters.get(i).id.equals(chapter))return i;return -1;}
    private boolean atChapterEnd(){
        if(!chapterReady||pages.isEmpty()||index!=pages.size()-1)return false;
        if(mode!=2)return true;
        if(continuous==null||continuous.getHeight()==0)return false;
        RecyclerView.ViewHolder item=continuous.findViewHolderForAdapterPosition(index);
        return item instanceof Holder&&((Holder)item).loaded&&!item.itemView.isLayoutRequested()
                &&item.itemView.getBottom()<=continuous.getHeight()&&!continuous.canScrollVertically(1);
    }
    private void refreshScrollEnd(){
        if(nextPageButton==null||mode!=2||!chapterReady)return;
        boolean end=atChapterEnd();
        if(showingChapterEnd==end&&showingChapterStart==atChapterStart())return;
        updateChapterAdvance();
        if(end){setChrome(true);save(false);}else scheduleHide();
    }
    static String readerHeading(String book,String episode,int count){
        String name=book==null?"":book.trim(),part=episode==null?"":episode.trim();
        if(name.isEmpty())return part;
        if(part.isEmpty()||part.equals(name)||(count==1&&ReaderChapterSheet.number(part)!=null))return name;
        return name+" · "+part;
    }
    private boolean atChapterStart(){
        return index==0&&(mode!=2||continuous==null||!continuous.canScrollVertically(-1));
    }
    private void updateChapterAdvance(){
        if(nextPageButton==null)return;
        showingChapterEnd=atChapterEnd();
        showingChapterStart=atChapterStart();
        boolean ready=chapterReady&&!pages.isEmpty();
        int current=currentChapterIndex();
        chapterButton.setVisibility(chapters.size()>1?View.VISIBLE:View.GONE);
        bindPrevious(previousPageButton,showingChapterStart,current,chapters,ready);
        bindForward(nextPageButton,showingChapterEnd,current,chapters,ready);
    }
    static void bindPrevious(Button button,boolean atStart,int current,List<BridgeClient.ChapterItem> chapters,boolean ready){
        Context c=button.getContext();
        boolean prior=atStart&&current>0&&current<chapters.size();
        boolean enabled=ready&&(!atStart||prior);
        // Reserve the slot so settings and forward never move under the thumb.
        button.setVisibility(enabled?View.VISIBLE:View.INVISIBLE);
        button.setEnabled(enabled);
        String label=prior?LocalizedText.ui(c,"上一章","Prev chapter","前の章"):LocalizedText.ui(c,"上一页","Previous page","前のページ");
        String title=prior?chapters.get(current-1).title:null;
        String hint=title==null||title.trim().isEmpty()?label:label+" · "+title;
        button.setText(label);
        button.setContentDescription(hint);
        button.setTooltipText(prior?hint:null);
    }
    static void bindForward(Button nextPageButton,boolean showingChapterEnd,int current,
                            List<BridgeClient.ChapterItem> chapters,boolean ready){
        Context context=nextPageButton.getContext();
        boolean canAdvance=showingChapterEnd&&current>=0&&current+1<chapters.size();
        boolean complete=showingChapterEnd&&!canAdvance;
        String label=complete?LocalizedText.ui(context,"已读完","Finished","読了"):
                (canAdvance?LocalizedText.ui(context,"下一章","Next chapter","次の章"):LocalizedText.ui(context,"下一页","Next page","次のページ"));
        String title=canAdvance?chapters.get(current+1).title:null;
        String detail=title==null||title.trim().isEmpty()?label:label+" · "+title;
        nextPageButton.setText(label);
        nextPageButton.setContentDescription(detail);
        nextPageButton.setTooltipText(canAdvance?detail:null);
        nextPageButton.setEnabled(!complete&&ready);
        nextPageButton.setAlpha(complete?.65f:1f);
        nextPageButton.setTextColor(canAdvance?Ui.onPrimary():Color.WHITE);
        nextPageButton.setBackground(canAdvance?Ui.pressable(context,Ui.PRIMARY,12):null);
    }
    private void advanceChapter(){int current=currentChapterIndex(),target=current+1;if(current>=0&&target<chapters.size())loadChapter(chapters.get(target).id,0);else Toast.makeText(this,LocalizedText.ui("已经到最后一章"),Toast.LENGTH_SHORT).show();}
    static PersonalReadingMarks.Bookmark quickTarget(PersonalReadingMarks.Bookmark back,String chapter,
            int index,int count,java.util.function.Predicate<String> available){
        if(back==null||back.page<0||count<=0)return null;
        if(back.chapter.equals(chapter))return counterTarget(back,chapter,index,count);
        return available.test(back.chapter)?back:null;
    }
    private PersonalReadingMarks.Bookmark quickReturn(){
        return quickTarget(previousJump(),chapter,index,pages.size(),id->initialChapterId(chapters,id,true)!=null);
    }
    static PersonalReadingMarks.Bookmark counterTarget(PersonalReadingMarks.Bookmark back,String chapter,int index,int count){
        return back!=null&&back.chapter.equals(chapter)&&back.page>=0&&back.page<count&&back.page!=index?back:null;
    }
    private void updateCounter() {
        updateBookmarkIndicator();
        boolean canJump=chapterReady&&pages.size()>1;
        PersonalReadingMarks.Bookmark back=chapterReady?quickReturn():null;
        counter.setEnabled(canJump||back!=null);seek.setEnabled(canJump);
        seek.setVisibility(canJump?View.VISIBLE:View.GONE);
        if(!dragging){
            seek.setProgress(index);
            counter.setLongClickable(back!=null);
            boolean cross=back!=null&&!back.chapter.equals(chapter);
            String hint=back==null?" · "+sourceLabel():"";
            if(canJump)hint+=LocalizedText.ui(this," · 跳页 ›"," · Go to page ›"," · ページ移動 ›");
            if(cross){
                int page=back.page+1;
                int chapterNumber=back.order;
                if(chapterNumber<=0)for(int i=0;i<chapters.size();i++)if(chapters.get(i).id.equals(back.chapter)){chapterNumber=i+1;break;}
                hint+=LocalizedText.ui(this,"   ↩ 长按回 "+chapterNumber+" 章 "+page+" 页",
                    "   ↩ Hold: Ch. "+chapterNumber+" p. "+page,"   ↩ 長押し: "+chapterNumber+" 話 "+page+" 頁");
            }else if(back!=null){
                int page=back.page+1;
                hint+=LocalizedText.ui(this,"   ↩ 长按回第 "+page+" 页","   ↩ Hold for p. "+page,"   ↩ 長押しで "+page+" ページへ");
            }
            counter.setText((pages.isEmpty()?0:index+1)+" / "+pages.size()+hint);
        }
        updateChapterAdvance();
    }
    private void recordReaderCompleteAsync(){
        Context app=getApplicationContext();
        String comicId=comic;
        metadata.submit(()->{
            UnifiedCatalogStore.Entry entry=
                UnifiedCatalogStore.load(app).byId.get(comicId);
            RecommendationEvidenceStore.recordReaderComplete(
                app,
                comicId,
                entry==null?"":entry.displayAuthor(),
                entry==null?Collections.emptyList():entry.tags,
                entry==null?Collections.emptyList():entry.categories
            );
        });
    }

    private int subscriptionChapterOrder; private String clearedSubscriptionChapter="";
    private void save(boolean flush) {if (!chapterReady || pages.isEmpty()) return;boolean displayed = false; for (Holder h : holders) if (h.position == index && h.loaded) displayed = true;if (!displayed) return;
        if(!chapter.equals(clearedSubscriptionChapter)&&!destroyed&&!metadata.isShutdown()&&hasWindowFocus()){
            clearedSubscriptionChapter=chapter;
            ReaderRoundLedger.pageDisplayed(this,comic,subscriptionChapterOrder);
        }
        progress.save(comic, chapter, index, flush);if(atChapterEnd()&&!chapter.equals(completionRecordedChapter)){completionRecordedChapter=chapter;recordReaderCompleteAsync();} main.removeCallbacks(syncProgress);if (flush) progress.sync(); else main.postDelayed(syncProgress, 1200);}
    private void go(int p, boolean smooth) {if (!chapterReady || pages.isEmpty()) return; p = ReaderPolicy.clampPage(p, pages.size());if (pager != null) pager.setCurrentItem(p, smooth);else if (continuous != null) { ((LinearLayoutManager)continuous.getLayoutManager()).scrollToPositionWithOffset(p, 0); selected(p); }}
    private void flip(int direction) {if (!chapterReady || pages.isEmpty()) return;if(direction>0&&atChapterEnd()){advanceChapter();return;}if (mode == 2 && continuous != null && continuous.canScrollVertically(direction)) { continuous.smoothScrollBy(0, direction * (int)(continuous.getHeight() * .85f)); return; }int next = index + direction;if (next >= 0 && next < pages.size()) { go(next, true); return; }int current=currentChapterIndex(),target=current+direction;if (target >= 0 && target < chapters.size()) loadChapter(chapters.get(target).id, direction > 0 ? 0 : -2);else Toast.makeText(this, direction > 0 ? LocalizedText.ui("已经到最后一章") : LocalizedText.ui("已经到第一章"), Toast.LENGTH_SHORT).show();}
    private void chooseChapter() {
        setChrome(true);
        main.removeCallbacks(hideChrome);
        int here=currentChapterIndex();
        int serial=generation;
        PersonalReadingMarks.Bookmark start=chapterReady&&here>=0&&!pages.isEmpty()
                ?new PersonalReadingMarks.Bookmark("",source.kind(),chapter,chapters.get(here).title,
                    subscriptionChapterOrder,index,""):null;
        PersonalReadingMarks.Bookmark back=trail.previousChapter(source.kind(),chapterReady?chapter:null,
                id->initialChapterId(chapters,id,true)!=null);
        boolean canReturn=back!=null;
        ReaderChapterSheet.show(this,chapters,here,id->{
            if(!valid(serial))return;
            if(start!=null&&!id.equals(start.chapter))trail.remember(start);
            loadChapter(id,-1);
        },this::scheduleHide,canReturn?back:null,()->{
            if(!valid(serial)||!canReturn)return;
            jumpToBookmark(back,true);
        },ChapterRibbon.chapters(PersonalReadingMarks.bookmarks(this,comic),source.kind()));
    }
    private void displayOptions() {
        main.removeCallbacks(hideChrome);
        setChrome(true);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(LocalizedText.ui("阅读设置")).create();
        ScrollView scroll=new ScrollView(this);
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Ui.dp(this,20);
        panel.setPadding(pad,Ui.dp(this,8),pad,Ui.dp(this,12));
        scroll.addView(panel);
        RadioGroup modes=new RadioGroup(this);
        panel.addView(modes);
        String[] labels={
            LocalizedText.ui(this,"横向翻页 · 从左到右","Left to right","横読み · 左から右"),
            LocalizedText.ui(this,"横向翻页 · 从右到左","Right to left","横読み · 右から左"),
            LocalizedText.ui(this,"纵向连续阅读","Vertical scrolling","縦スクロール")};
        for(int i=0;i<labels.length;i++){
            final int selectedMode=i;
            RadioButton option=new RadioButton(this);
            option.setId(View.generateViewId());
            option.setTag("reader-mode-"+i);
            option.setText(labels[i]);option.setMinHeight(Ui.dp(this,48));
            if(ReaderMenu.of(this).override)option.setTextColor(ReaderMenu.of(this).text);
            option.setPaddingRelative(Ui.dp(this,10),0,0,0);
            modes.addView(option,new RadioGroup.LayoutParams(-1,-2));
            if(mode==i)modes.check(option.getId());
            option.setOnClickListener(v->{
                if(mode!=selectedMode){
                    if(chapterReady)save(true);
                    mode=selectedMode;
                    ReaderSettingsStore.saveLocal(this,mode,ReaderSettingsStore.local(this).keepOn);
                    ReaderSettingsStore.pushAsync(this);
                    if(chapterReady){buildPages();updateCounter();prefetchAround();}
                }
                dialog.dismiss();
            });
        }
        Switch awake=new Switch(this);
        awake.setText(LocalizedText.ui(this,"屏幕常亮","Keep screen on","画面を常時点灯"));
        awake.setMinHeight(Ui.dp(this,52));
        if(ReaderMenu.of(this).override)awake.setTextColor(ReaderMenu.of(this).text);
        awake.setChecked(ReaderSettingsStore.local(this).keepOn);
        awake.setOnCheckedChangeListener((v,keep)->{
            ReaderSettingsStore.saveLocal(this,mode,keep);
            ReaderSettingsStore.pushAsync(this);
            if(keep)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
        panel.addView(awake,new LinearLayout.LayoutParams(-1,-2));
        panel.addView(Ui.button(this,ReaderPaper.title(this)+"  ›",v->{
            dialog.dismiss();
            main.removeCallbacks(hideChrome);
            setChrome(false);
            ReaderPaper.show(this,this::applyPaper,()->{setChrome(true);scheduleHide();});
        },true),new LinearLayout.LayoutParams(-1,-2));
        panel.addView(Ui.button(this,LocalizedText.ui(this,"翻页手势与按键  ›","Taps & buttons  ›","タップと音量キー  ›"),
                v->ReaderInputOptions.show(this),true),new LinearLayout.LayoutParams(-1,-2));
        int n=StorageSettings.prefetchPages(this);
        Button cache=Ui.button(this,LocalizedText.ui(this,"缓存与预加载 · "+n+" 页  ›","Cache & preload · "+n+" pages  ›","キャッシュと先読み · "+n+" ページ  ›"),v->{
            dialog.dismiss();startActivity(new Intent(this,StorageSettingsActivity.class));
        },true);
        panel.addView(cache,new LinearLayout.LayoutParams(-1,-2));
        dialog.setView(scroll);
        dialog.setOnDismissListener(d->{if(!destroyed)scheduleHide();});
        dialog.show();
    }
    private void scheduleHide(){main.removeCallbacks(hideChrome);if(!manualChrome&&chapterReady&&chrome&&!atChapterEnd())main.postDelayed(hideChrome,2800);}
    private void setChrome(boolean visible) {main.removeCallbacks(hideChrome);chrome = visible; top.setVisibility(visible ? View.VISIBLE : View.GONE); bottom.setVisibility(visible ? View.VISIBLE : View.GONE);getWindow().getDecorView().setSystemUiVisibility(visible ? View.SYSTEM_UI_FLAG_VISIBLE : View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);if(visible)scheduleHide();}
    @Override protected void onResume(){super.onResume();refreshMarks();if(chapterReady){updateCounter();prefetchAround();scheduleHide();}}
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus&&chapterReady&&!destroyed)save(false);}
    @Override protected void onPause() { cancelSeek(); save(true); main.removeCallbacks(hideChrome); super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle out) { save(true);trail.save(out); out.putInt("pendingDetailStart",detailStartPage);out.putBoolean("exactBookmarkPage",exactBookmarkPage);out.putBoolean("exactChapter",detailExactChapter||chapterReady);out.putString("chapter",chapterReady?chapter:desiredChapter); super.onSaveInstanceState(out); }
    @Override protected void onDestroy() { destroyed = true;clearPreview();if(pageDialog!=null)pageDialog.dismiss(); ++generation; main.removeCallbacksAndMessages(null); if (chapterRequest != null) chapterRequest.cancel(true); metadata.shutdownNow(); clearPages(); images.close(); super.onDestroy(); }
    @Override public boolean onKeyDown(int key,KeyEvent event){
        if(key==KeyEvent.KEYCODE_VOLUME_UP||key==KeyEvent.KEYCODE_VOLUME_DOWN){
            int mapping=ReaderInputOptions.mapping(this,"volume");
            if(mapping!=2){
                int delta=ReaderPolicy.volumeDelta(mapping,key==KeyEvent.KEYCODE_VOLUME_DOWN,event.getRepeatCount());
                if(delta!=0)flip(delta);
                return true;
            }
        }
        return super.onKeyDown(key,event);
    }
    @Override public boolean onKeyUp(int key,KeyEvent event){
        if((key==KeyEvent.KEYCODE_VOLUME_UP||key==KeyEvent.KEYCODE_VOLUME_DOWN)
                &&ReaderInputOptions.mapping(this,"volume")!=2)return true;
        return super.onKeyUp(key,event);
    }

    private void showChapterFailure(){String reason=chapterError.isEmpty()?"暂时无法读取":chapterError;AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(LocalizedText.ui("E-H 读取失败")).setMessage(reason).setNegativeButton(LocalizedText.ui("关闭"),null).setPositiveButton(LocalizedText.ui("重试"),(d,w)->loadInitial());if(source instanceof EhReaderSource&&EhClient.isEhId(comic))b.setNeutralButton(LocalizedText.ui("诊断"),(d,w)->runEhDiagnostic(EhReaderResolver.locator(comic,1),true));b.show();}
    private void showPageFailure(int position){if(position<0||position>=pages.size())return;String path=pages.get(position).url,reason=images.failureDetail(path);AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(LocalizedText.ui("图片读取失败")).setMessage(reason).setNegativeButton(LocalizedText.ui("关闭"),null).setPositiveButton(LocalizedText.ui("重试"),(d,w)->{for(Holder h:new ArrayList<>(holders))if(h.position==position){h.bind(position);break;}});if(source instanceof EhReaderSource)builder.setNeutralButton(LocalizedText.ui("诊断"),(d,w)->runEhDiagnostic(path,false));builder.show();}
    private void runEhDiagnostic(String path,boolean chapterLevel){final int request=generation;Toast.makeText(this,LocalizedText.ui("正在诊断 E-H 阅读链路…"),Toast.LENGTH_SHORT).show();metadata.submit(()->{String report=images.diagnose(path);main.post(()->{if(!valid(request))return;new AlertDialog.Builder(this).setTitle(LocalizedText.ui("E-H 阅读诊断")).setMessage(report).setNegativeButton(LocalizedText.ui("关闭"),null).setPositiveButton(LocalizedText.ui("重新加载"),(d,w)->{if(!valid(request))return;if(chapterLevel||pages.isEmpty()){loadInitial();return;}for(Holder h:new ArrayList<>(holders))if(h.position==index){h.bind(index);break;}}).show();});});}

    private final class Holder extends RecyclerView.ViewHolder {
        final FrameLayout frame; final ZoomImageView picture; final Button error; final ProgressBar spinner;ReaderImages.Request request; int position; boolean loaded;
        Holder(FrameLayout frame) {super(frame); this.frame = frame; picture = new ZoomImageView(ReaderActivity.this);frame.addView(picture, new FrameLayout.LayoutParams(-1, -1));spinner = new ProgressBar(ReaderActivity.this); frame.addView(spinner, new FrameLayout.LayoutParams(48, 48, Gravity.CENTER));error = button("图片读取失败 · 点此查看", v -> showPageFailure(position)); error.setVisibility(View.GONE);frame.addView(error, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));picture.setNavigationListener(new ZoomImageView.NavigationListener() {public void onSwipe(int direction){flip(mode==1?-direction:direction);}
        public void onTap(float x,float y){
            int delta=ReaderPolicy.tapDelta(ReaderInputOptions.mapping(ReaderActivity.this,"tap"),mode,x,y);
            if(delta==0)onCenterTap();else flip(delta);
        }public void onCenterTap() { manualChrome=!chrome; setChrome(!chrome); }}); picture.setPagerManaged(mode != 2);}
        void cancel() { if (request != null) request.cancel(); loaded = false; picture.setImageDrawable(null); }
        void bind(int p) {cancel(); position = p; error.setVisibility(View.GONE); spinner.setVisibility(View.VISIBLE);int chapterGeneration = generation;request = images.load(pages.get(p).url, getResources().getDisplayMetrics().widthPixels, new ReaderImages.Callback() {public void complete(Bitmap bitmap) {if (!valid(chapterGeneration) || position != p) return;picture.setColorFilter(paper.filter);picture.setImageBitmap(bitmap); loaded = true; spinner.setVisibility(View.GONE);if (mode == 2) { int w = Math.max(1, canvas.getWidth()); frame.getLayoutParams().height = Math.max(1, (int)((long)w * bitmap.getHeight() / bitmap.getWidth())); frame.requestLayout(); frame.post(()->{if(valid(chapterGeneration)&&position==p&&loaded&&p==index)refreshScrollEnd();}); }if (position == index) save(false);}public void failed() { spinner.setVisibility(View.GONE); error.setVisibility(View.VISIBLE); }});}
    }
    private final class Pages extends RecyclerView.Adapter<Holder> {public Holder onCreateViewHolder(ViewGroup parent, int type) {FrameLayout frame = new FrameLayout(ReaderActivity.this); frame.setBackgroundColor(Color.BLACK);frame.setLayoutParams(new RecyclerView.LayoutParams(-1, mode == 2 ? Math.max(1, canvas.getHeight()) : -1));Holder holder = new Holder(frame); holders.add(holder); return holder;}public void onBindViewHolder(Holder holder, int position) { holders.add(holder); holder.bind(position); }public void onViewRecycled(Holder holder) { holder.cancel(); holders.remove(holder); }public int getItemCount() { return pages.size(); }}
}
