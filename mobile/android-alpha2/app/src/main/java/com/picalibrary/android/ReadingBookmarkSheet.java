package com.picalibrary.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/** A compact, theme-aware list shared by the reader and comic detail. */
final class ReadingBookmarkSheet {
    interface Open { void bookmark(PersonalReadingMarks.Bookmark mark); }
    interface Add { PersonalReadingMarks.Bookmark currentPage(); }

    private final Activity activity;
    private final String work;
    private final Open open;
    private final Add add;
    private final Runnable changed;
    private final Dialog dialog;
    private final LinearLayout rows;
    private final TextView subtitle;
    private Button addButton;
    private final Button findButton,undo;
    private final EditText search;
    private final ScrollView scroll;
    private List<PersonalReadingMarks.Bookmark> marks;
    private final java.util.Map<PersonalReadingMarks.Bookmark,SearchKey> keys=new java.util.HashMap<>();
    private final java.util.Map<PersonalReadingMarks.Bookmark,View> built=new java.util.HashMap<>();
    private final java.util.ArrayList<PersonalReadingMarks.Bookmark> matches=new java.util.ArrayList<>();
    private static final int CHUNK=16;
    private final java.util.ArrayDeque<PersonalReadingMarks.Bookmark> removed=new java.util.ArrayDeque<>();
    private PersonalReadingMarks.Bookmark current;
    private String addLabel;

    static void show(Activity activity, String work, Open open, Add add, Runnable changed, Runnable closed) {
        show(activity,work,open,add,changed,closed,null,null);
    }

    static void show(Activity activity, String work, Open open, Add add, Runnable changed, Runnable closed,
            PersonalReadingMarks.Bookmark current, PersonalReadingMarks.Bookmark previous) {
        new ReadingBookmarkSheet(activity, work, open, add, changed, closed,current,previous).show();
    }

    private ReadingBookmarkSheet(Activity activity, String work, Open open, Add add,
            Runnable changed, Runnable closed,
            PersonalReadingMarks.Bookmark current, PersonalReadingMarks.Bookmark previous) {
        this.current=current;
        this.activity = activity;
        this.work = work;
        this.open = open;
        this.add = add;
        this.changed = changed;
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = column();
        panel.setPadding(dp(16), dp(12), dp(16), dp(12));
        panel.setBackground(Ui.rounded(ReaderMenu.of(activity).surface, TideTheme.active(activity)?TideTheme.corners(activity):22, activity));
        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(activity, word("书签", "Bookmarks", "しおり"), 21, ReaderMenu.of(activity).text, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        findButton=Ui.button(activity,word("查找","Find","検索"),v->toggleFind(),true);
        head.addView(findButton);
        Button close = Ui.button(activity, "×", v -> dialog.dismiss(), true);
        close.setContentDescription(word("关闭书签", "Close bookmarks", "しおりを閉じる"));
        close.setMinimumHeight(dp(48));
        close.setMinHeight(dp(48));
        head.addView(close, new LinearLayout.LayoutParams(dp(48), -2));
        panel.addView(head);
        subtitle = Ui.text(activity, "", 13, ReaderMenu.of(activity).muted, false);
        subtitle.setPadding(0, 0, 0, dp(8));
        panel.addView(subtitle);
        search=new EditText(activity);
        ReaderMenu.field(search,activity);
        search.setSingleLine(true);
        search.setHint(word("名称、#章号、页码或 87 3","Name, #chapter, page or 87 3","名前・#章・ページ・例 87 3"));
        search.setTextSize(14);
        search.setVisibility(View.GONE);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable text){filterRows();scroll.scrollTo(0,0);}
        });
        panel.addView(search,new LinearLayout.LayoutParams(-1,-2));
        if (add != null) {
            addButton = Ui.button(activity, word("＋ 添加当前页", "＋ Bookmark this page", "＋ このページを追加"),
                    v -> saveCurrent(), false);
            addLabel=addButton.getText().toString();
            addButton.setBackground(Ui.pressable(activity,ReaderMenu.of(activity).soft,Ui.actionRadius(activity)));
            panel.addView(addButton, new LinearLayout.LayoutParams(-1, -2));
        }

        if(previous!=null && current!=null && !previous.at(current.source,current.chapter,current.page)){
            String page=String.valueOf(previous.page+1);
            String chapter=previous.chapterTitle.isEmpty()?"":previous.chapterTitle+" · ";
            Button back=Ui.button(activity,word("↩ 回到跳转前 · "+chapter+"第 "+page+" 页",
                    "↩ Go back · "+chapter+"p. "+page,"↩ 元の位置 · "+chapter+page+" ページ"),
                    v->{dialog.dismiss();open.bookmark(previous);},true);
            back.setMaxLines(2);
            back.setEllipsize(TextUtils.TruncateAt.END);
            panel.addView(back,new LinearLayout.LayoutParams(-1,-2));
        }
        undo=Ui.button(activity,"",v->undoRemove(),true);
        undo.setTag("undo-bookmark");
        undo.setVisibility(View.GONE);
        panel.addView(undo,new LinearLayout.LayoutParams(-1,-2));
        scroll = new ScrollView(activity) {
            @Override protected void onMeasure(int width, int height) {
                int limit = (int) (getResources().getDisplayMetrics().heightPixels * 0.42f);
                if(MeasureSpec.getMode(height)!=MeasureSpec.UNSPECIFIED)
                    limit=Math.min(limit,MeasureSpec.getSize(height));
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        scroll.setFillViewport(false);
        rows = column();
        scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->{
            if(y>oldY&&y+v.getHeight()+dp(160)>=rows.getHeight())appendRows(rows.getChildCount()+CHUNK);
        });
        rows.setPadding(0, dp(6), 0, 0);
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        dialog.setContentView(panel);
        dialog.setOnDismissListener(d -> { previews.close(); if (closed != null) closed.run(); });
        populate();
    }

    private void show() {
        dialog.show();
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(0.45f);
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams params = window.getAttributes();
        params.y = dp(12);
        window.setAttributes(params);
        int width = activity.getResources().getDisplayMetrics().widthPixels;
        window.setLayout(Math.min(dp(540), width - dp(24)), -2);
    }

    private void populate() {
        marks = PersonalReadingMarks.bookmarks(activity, work);
        keys.clear();built.clear();
        for(PersonalReadingMarks.Bookmark m:marks)
            keys.put(m,new SearchKey(m,normalize(m.label+"|"+m.chapterTitle+"|"+position(m)+"|"+sourceLabel(m.source)),normalize(m.label)));
        findButton.setVisibility(marks.size()>1||search.getVisibility()==View.VISIBLE?View.VISIBLE:View.GONE);
        removed.removeIf(old->marks.stream().anyMatch(m->m.id.equals(old.id)||m.at(old.source,old.chapter,old.page)));
        undo.setVisibility(removed.isEmpty()?View.GONE:View.VISIBLE);
        if(!removed.isEmpty()){
            int n=removed.size();
            undo.setText(n==1?word("已移除书签 · 撤销","Bookmark removed · Undo","しおりを削除 · 元に戻す")
                :word("已移除 "+n+" 条 · 撤销上一条",n+" removed · Undo last",n+" 件削除 · 直前を戻す"));
        }
        if(addButton!=null){
            addButton.setText(addLabel);
            addButton.setOnClickListener(v->saveCurrent());
            addButton.setTextColor(ReaderMenu.of(activity).accent);
            for(PersonalReadingMarks.Bookmark m:marks)if(isCurrent(m)){
                if(MashTheme.active(activity))
                    addButton.setTextColor(Ui.readableInk(Ui.dark()||ReaderMenu.of(activity).override?
                            MashBookmarkRail.ROSE:MashBookmarkRail.CRIMSON,ReaderMenu.of(activity).soft));
                addButton.setText(m.label.isEmpty()
                    ?word("✓ 已加书签 · 命名","✓ Saved · Name bookmark","✓ 保存済み · 名前を付ける")
                    :word("✓ 已加书签 · 改名","✓ Saved · Rename","✓ 保存済み · 名前を変更"));
                addButton.setOnClickListener(v->rename(m));
                break;
            }
        }
        filterRows();
    }

    private void toggleFind(){
        boolean opening=search.getVisibility()!=View.VISIBLE;
        findButton.setText(opening?word("收起","Done","閉じる"):word("查找","Find","検索"));
        search.setVisibility(opening?View.VISIBLE:View.GONE);
        if(addButton!=null)addButton.setVisibility(opening?View.GONE:View.VISIBLE);
        if(opening){
            search.requestFocus();
            search.post(()->{
                if(dialog.isShowing()&&search.hasFocus())activity.getSystemService(android.view.inputmethod.InputMethodManager.class)
                    .showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            });
        }else{
            activity.getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(),0);
            search.setText("");findButton.setVisibility(marks.size()>1?View.VISIBLE:View.GONE);
        }
    }

    private static String normalize(String text){
        return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFKC)
            .toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+","");
    }

    private void appendRows(int limit){
        int end=Math.min(limit,matches.size());
        while(rows.getChildCount()<end){
            PersonalReadingMarks.Bookmark m=matches.get(rows.getChildCount());
            View row=built.get(m);
            if(row==null){row=makeRow(m);built.put(m,row);}
            rows.addView(row);
        }
    }

    private static final java.util.regex.Pattern NUMBER=java.util.regex.Pattern.compile("[0-9]+");
    private static final java.util.regex.Pattern PAGE=java.util.regex.Pattern.compile(
            "第\\s*([0-9]+)\\s*[页頁]|([0-9]+)\\s*ページ|(?<![a-z0-9])(?:page|p\\.?)\\s*([0-9]+)(?![a-z0-9])");
    private static final java.util.regex.Pattern LOCATION=java.util.regex.Pattern.compile(
            "(?<!\\S)#?([0-9]+)\\s*:\\s*([0-9]+)(?!\\S)");
    static String[] bookmarkTerms(String query){
        String text=ReadingHistoryStore.chapterQuery(query);
        text=PAGE.matcher(text).replaceAll(" @$1$2$3 ").trim();
        text=LOCATION.matcher(text).replaceAll("#$1 @$2");
        if(text.matches("#?[0-9]+(?:\\s+|\\s*:\\s*)[0-9]+")){
            String[] pair=text.replace("#","").split("\\s*:\\s*|\\s+");
            return new String[]{"#"+pair[0],"@"+pair[1]};
        }
        return text.split("\\s+");
    }
    static final class SearchKey {
        final String text,numbers;
        SearchKey(PersonalReadingMarks.Bookmark mark,String text,String numericText){
            this.text=text;
            String ch=ReadingHistoryStore.visibleNumber(normalize(mark.chapterTitle),mark.order);
            long page=mark.page+1L;
            StringBuilder out=new StringBuilder("|@").append(page).append('|').append(page).append('|');
            if(!ch.isEmpty())out.append('#').append(ch).append('|').append(ch).append('|');
            java.util.regex.Matcher named=NUMBER.matcher(numericText);
            while(named.find())out.append(ReadingHistoryStore.numericKey(named.group())).append('|');
            numbers=out.toString();
        }
    }
    static final class Search {
        final String[] terms;
        final boolean[] numeric;
        Search(String query){
            terms=bookmarkTerms(query);
            numeric=new boolean[terms.length];
            for(int i=0;i<terms.length;i++){
                String term=terms[i];
                boolean explicit=term.startsWith("#")||term.startsWith("@");
                String value=explicit?term.substring(1):term;
                if(!NUMBER.matcher(value).matches())continue;
                numeric[i]=true;
                terms[i]="|"+(explicit?term.substring(0,1):"")+ReadingHistoryStore.numericKey(value)+"|";
            }
        }
        boolean matches(SearchKey key){
            for(int i=0;i<terms.length;i++)
                if(!(numeric[i]?key.numbers:key.text).contains(terms[i]))return false;
            return true;
        }
    }
    private void filterRows(){
        int keep=search.getVisibility()==View.VISIBLE?CHUNK:Math.max(CHUNK,rows.getChildCount());
        rows.removeAllViews();
        matches.clear();
        String query=java.text.Normalizer.normalize(search.getText().toString(),java.text.Normalizer.Form.NFKC)
                .toLowerCase(java.util.Locale.ROOT).trim();
        Search filter=new Search(query);
        for(PersonalReadingMarks.Bookmark mark:marks){
            if(!filter.matches(keys.get(mark)))continue;
            matches.add(mark);
        }
        appendRows(keep);
        int count=matches.size();
        subtitle.setText((query.isEmpty()?"":count+" / ")+marks.size()+word(" 个位置 · 仅此设备"," saved · on this device"," 件 · この端末のみ"));
        if (marks.isEmpty()) {
            if(removed.isEmpty()&&search.getVisibility()!=View.VISIBLE&&MashTheme.illustrated(activity))
                MashTheme.bookmarkEmpty(rows);
            TextView empty = Ui.text(activity, add == null
                    ? word("还没有书签。阅读时可以把当前页保存下来。",
                            "No bookmarks yet. Save a page from the reader.", "しおりはまだありません。閲覧中にページを保存できます。")
                    : word("适合记下短篇开头、喜欢的画面，或下次想回看的地方。",
                            "Save the start of a story or any page you want to revisit.", "短編の始まりや、読み返したいページを保存できます。"),
                    13, ReaderMenu.of(activity).muted, false);
            empty.setPadding(0, dp(10), 0, dp(8));
            rows.addView(empty);
        }
        else if(count==0)rows.addView(Ui.button(activity,word("没有匹配 · 清空搜索","No match · Clear search","該当なし · クリア"),v->search.setText(""),true));
    }

    private String position(PersonalReadingMarks.Bookmark mark){
        return word("第 "+(mark.page+1L)+" 页","Page "+(mark.page+1L),(mark.page+1L)+" ページ");
    }

    private boolean isCurrent(PersonalReadingMarks.Bookmark mark){
        return current!=null && mark.at(current.source,current.chapter,current.page);
    }

    private final BookmarkPreviews previews=new BookmarkPreviews();
    private View makeRow(PersonalReadingMarks.Bookmark mark) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, -2);
        space.topMargin = dp(5);
        row.setLayoutParams(space);
        LinearLayout target = column();
        target.setMinimumHeight(dp(52));
        target.setPadding(dp(10), dp(7), dp(8), dp(7));
        target.setGravity(Gravity.CENTER_VERTICAL);
        target.setBackground(Ui.pressable(activity, isCurrent(mark)?ReaderMenu.of(activity).soft:ReaderMenu.of(activity).bg, Ui.actionRadius(activity)));
        String position = position(mark);
        String chapter = mark.chapterTitle.isEmpty() ? word("章节", "Chapter", "章") : mark.chapterTitle;
        TextView title = Ui.text(activity, "", 15, ReaderMenu.of(activity).text, true);
        if(MashTheme.active(activity))MashBookmarkRail.titleFlag(title,Ui.dark()||ReaderMenu.of(activity).override);
        boolean compact=mark.label.isEmpty()&&!mark.chapterTitle.isEmpty()&&chapter.length()<=14;
        title.setText(compact?chapter+" · "+position:mark.label.isEmpty()?position:mark.label);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        target.addView(title);
        TextView meta = Ui.text(activity, "", 12, ReaderMenu.of(activity).muted, false);
        meta.setText((compact?"":chapter+" · "+(mark.label.isEmpty()?"":position+" · "))+sourceLabel(mark.source));
        meta.setMaxLines(2);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        target.addView(meta);
        target.setOnClickListener(v -> { dialog.dismiss(); open.bookmark(mark); });
        target.setFocusable(true);
        if("phone".equals(mark.source)){
            android.widget.ImageView tile=previews.tile(activity,work,mark);
            tile.setOnClickListener(v->target.performClick());
            LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(dp(40),dp(52));
            bounds.setMarginEnd(dp(6));
            row.addView(tile,bounds);
        }
        row.addView(target, new LinearLayout.LayoutParams(0, -2, 1));
        Button more = Ui.button(activity, "⋯", v -> edit(mark), true);
        more.setContentDescription(word("管理此书签", "Manage this bookmark", "このしおりを管理"));
        more.setTag("manage-bookmark:"+mark.id);
        more.setMinHeight(dp(48));
        LinearLayout.LayoutParams moreSize = new LinearLayout.LayoutParams(dp(48), -2);
        moreSize.setMarginStart(dp(5));
        row.addView(more, moreSize);
        return row;
    }

    private void saveCurrent() {
        PersonalReadingMarks.Bookmark saved = add.currentPage();
        if (saved == null) return;
        current=saved;
        if(search.getVisibility()==View.VISIBLE)toggleFind();
        populate();
        for(int i=0;i<marks.size();i++)if(isCurrent(marks.get(i))){
            appendRows(i+CHUNK);
            View item=rows.getChildAt(i);
            item.post(()->{if(item.getParent()==rows)scroll.scrollTo(0,item.getTop());});
            break;
        }
        if (changed != null) changed.run();
    }

    private void edit(PersonalReadingMarks.Bookmark mark) {
        new AlertDialog.Builder(activity).setTitle(word("管理书签", "Manage bookmark", "しおりを管理"))
                .setItems(new String[] { word("重命名", "Rename", "名前を変更"), word("移除", "Remove", "削除") },
                        (d, index) -> { if (index == 0) rename(mark); else remove(mark); })
                .setNegativeButton(word("取消", "Cancel", "キャンセル"), null).show();
    }

    private void rename(PersonalReadingMarks.Bookmark mark) {
        EditText input = new EditText(activity);
        ReaderMenu.field(input, activity);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[] { new InputFilter.LengthFilter(PersonalReadingMarks.MAX_LABEL_LENGTH) });
        input.setHint(word("例如：第二个短篇", "E.g. Beginning of story two", "例：短編その2"));
        input.setText(mark.label);
        input.selectAll();
        input.setTag("bookmark-name");
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        LinearLayout box = column();
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input);
        AlertDialog editName=new AlertDialog.Builder(activity).setTitle(word("给书签命名", "Name this bookmark", "しおりに名前を付ける"))
                .setView(box)
                .setNegativeButton(word("取消", "Cancel", "キャンセル"), null)
                .setPositiveButton(word("保存", "Save", "保存"), (d, w) -> {
                    PersonalReadingMarks.rename(activity, work, mark.id, input.getText().toString());
                    populate();
                    if (changed != null) changed.run();
                }).create();
        input.setOnEditorActionListener((view,action,event)->{
            boolean enter=event!=null&&(event.getKeyCode()==android.view.KeyEvent.KEYCODE_ENTER||
                    event.getKeyCode()==android.view.KeyEvent.KEYCODE_NUMPAD_ENTER);
            if(!enter&&action!=android.view.inputmethod.EditorInfo.IME_ACTION_DONE)return false;
            if(enter&&(event.getAction()!=android.view.KeyEvent.ACTION_UP||event.isCanceled()))return true;
            if(editName.isShowing())editName.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        input.requestFocus();
        if(editName.getWindow()!=null)editName.getWindow().setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        editName.show();
    }

    private void remove(PersonalReadingMarks.Bookmark mark) {
        new AlertDialog.Builder(activity).setTitle(word("移除此书签？", "Remove this bookmark?", "しおりを削除しますか？"))
                .setMessage((mark.label.isEmpty()?"":mark.label+"\n")+mark.chapterTitle+" · "+position(mark)+"\n"+word("不会删除漫画或阅读进度。",
                        "Your comic and reading progress are kept.", "作品や読書の進捗は残ります。"))
                .setNegativeButton(word("取消", "Cancel", "キャンセル"), null)
                .setPositiveButton(word("移除", "Remove", "削除"), (d, w) -> {
                    PersonalReadingMarks.Bookmark deleted=PersonalReadingMarks.remove(activity,work,mark.id);
                    if(deleted!=null){
                        removed.addFirst(deleted);
                        if(removed.size()>PersonalReadingMarks.MAX_BOOKMARKS)removed.removeLast();
                    }
                    populate();
                    if (changed != null) changed.run();
                }).show();
    }

    private void undoRemove(){
        if(removed.isEmpty())return;
        boolean restored=PersonalReadingMarks.restore(activity,work,removed.peekFirst());
        if(restored)removed.removeFirst();
        populate();
        if(restored){if(changed!=null)changed.run();}
        else Toast.makeText(activity,word("位置已存在或书签已满","Already saved or list full","登録済みまたは上限です"),Toast.LENGTH_SHORT).show();
    }

    private String sourceLabel(String value) {
        return sourceLabel(activity,value);
    }
    static String sourceLabel(Activity activity,String value) {
        switch (value) {
            case "phone": return LocalizedText.ui(activity,"手机", "On device", "端末");
            case "desktop": return LocalizedText.ui(activity,"电脑", "Desktop", "PC");
            case "remote": return "WebDAV";
            case "pica": return "Pica";
            case "eh": return "E-H";
            case "jm": return "JM";
            default: return "";
        }
    }

    private int dp(int value) { return Ui.dp(activity, value); }
    private String word(String zh, String en, String ja) { return LocalizedText.ui(activity, zh, en, ja); }
    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }
}
