package com.picalibrary.android;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;

/** Shared collection renderer for Library and Shelves. */
final class UnifiedComicCollectionAdapter extends RecyclerView.Adapter<UnifiedComicCollectionAdapter.Holder> {
    static final int MODE_LIST=0, MODE_GRID_LARGE=2, MODE_GRID_MEDIUM=3, MODE_GRID_SMALL=5;
    interface Open { void open(UnifiedCatalogStore.Entry entry); }
    interface Selection {
        boolean active();
        boolean selected(String comicId);
        void start(UnifiedCatalogStore.Entry entry);
        void toggle(UnifiedCatalogStore.Entry entry);
    }
    private final Activity activity;
    private final List<UnifiedCatalogStore.Entry> items=new ArrayList<>();
    private final Open open;
    private Selection selection;
    private int mode;
    private final int radius;

    UnifiedComicCollectionAdapter(Activity activity,int mode,List<UnifiedCatalogStore.Entry> initial,Open open){this.activity=activity;radius=TideTheme.collectionRadius(activity);this.mode=normalizeMode(mode);this.open=open;replace(initial);}
    static int normalizeMode(int value){return value==MODE_LIST||value==MODE_GRID_LARGE||value==MODE_GRID_MEDIUM||value==MODE_GRID_SMALL?value:MODE_GRID_MEDIUM;}
    int mode(){return mode;}
    List<UnifiedCatalogStore.Entry> copyItems(){return new ArrayList<>(items);}
    void setMode(int value){int next=normalizeMode(value);if(next==mode)return;mode=next;notifyDataSetChanged();}
    void replace(List<UnifiedCatalogStore.Entry> next){items.clear();if(next!=null)items.addAll(next);notifyDataSetChanged();}
    void setSelection(Selection value){selection=value;notifyDataSetChanged();}
    @Override public int getItemCount(){return items.size();}
    @Override public int getItemViewType(int position){return mode;}

    static boolean shortWide(int w,int h){return h>0&&h<=500&&w>=560&&w>h;}
    static boolean sideBySide(int type,int w,int h){
        return type==MODE_LIST||shortWide(w,h)&&(type==MODE_GRID_LARGE||type==MODE_GRID_MEDIUM);
    }
    @Override public Holder onCreateViewHolder(ViewGroup parent,int type){
        android.content.res.Configuration cfg=activity.getResources().getConfiguration();
        boolean list=sideBySide(type,cfg.screenWidthDp,cfg.screenHeightDp);
        boolean tight=list&&type==MODE_GRID_MEDIUM;
        LinearLayout card=new LinearLayout(activity);card.setOrientation(list?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);card.setGravity(Gravity.TOP);card.setPadding(Ui.dp(activity,list?10:5),Ui.dp(activity,list?9:5),Ui.dp(activity,list?10:5),Ui.dp(activity,list?9:8));card.setBackground(Ui.rounded(Ui.SURFACE,radius,activity));
        card.setClipToOutline(radius!=14);
        RecyclerView.LayoutParams outer=new RecyclerView.LayoutParams(-1,-2);int gap=Ui.dp(activity,type==MODE_GRID_SMALL?3:6);outer.setMargins(gap,gap,gap,gap);card.setLayoutParams(outer);
        ImageView cover=new ImageView(activity);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);cover.setBackgroundColor(Ui.PLACEHOLDER);
        ImageView picture=cover;
        if(list)card.addView(picture,new LinearLayout.LayoutParams(Ui.dp(activity,tight?62:82),Ui.dp(activity,tight?88:116)));else card.addView(picture,new LinearLayout.LayoutParams(-1,coverHeight(type)));
        LinearLayout copy=new LinearLayout(activity);copy.setOrientation(LinearLayout.VERTICAL);copy.setPadding(list?Ui.dp(activity,tight?7:12):0,list?0:Ui.dp(activity,6),0,0);TextView title=Ui.text(activity,"",titleSize(type),Ui.TEXT,true);if(MashTheme.active(activity))ChaldeaArt.type(title,600);title.setMaxLines(type==MODE_GRID_SMALL?2:3);copy.addView(title);TextView seen=ReadingStatusBadge.make(activity,tagSize(type));copy.addView(seen);TextView author=Ui.text(activity,"",metaSize(type),Ui.MUTED,false);author.setMaxLines(1);copy.addView(author);TextView tags=Ui.text(activity,"",tagSize(type),Ui.PRIMARY,false);tags.setMaxLines(list&&!tight?2:1);copy.addView(tags);TextView state=Ui.text(activity,"",tagSize(type),Ui.MUTED,false);state.setMaxLines(1);copy.addView(state);
        if(list)card.addView(copy,new LinearLayout.LayoutParams(0,-2,1));else card.addView(copy);return new Holder(card,cover,title,author,tags,state,seen);
    }
    private void bindBase(Holder h,int position){UnifiedCatalogStore.Entry item=items.get(position);boolean chosen=selection!=null&&selection.selected(item.id);h.itemView.setBackground(Ui.rounded(chosen?Ui.PRIMARY_SOFT:Ui.SURFACE,radius,activity));h.itemView.setActivated(chosen);h.title.setText(item.title);ReadingStatusBadge.bind(h.seen,item.id);h.author.setText(item.displayAuthor());String tags=tagLine(item);h.tags.setText(tags);h.tags.setVisibility(tags.isEmpty()||mode==MODE_GRID_SMALL?View.GONE:View.VISIBLE);String state=availability(item);h.state.setText(state);h.state.setVisibility(mode==MODE_GRID_SMALL?View.GONE:View.VISIBLE);h.itemView.setOnLongClickListener(v->{if(selection==null)return false;selection.start(item);return true;});h.itemView.setOnClickListener(v->{if(selection!=null&&selection.active()){selection.toggle(item);return;}if(open!=null)open.open(item);else{Intent i=new Intent(activity,UnifiedComicDetailActivity.class);i.putExtra("comicId",item.id);i.putExtra("title",item.title);i.putExtra("author",item.displayAuthor());activity.startActivity(i);}});CoverRepository.load(activity,h.cover,item,Ui.PLACEHOLDER);}
    private int libraryFields=-1;
    void setLibraryFields(int fields){
        libraryFields=fields;
        notifyItemRangeChanged(0,items.size());
    }
    interface CardOverlay { void bind(Holder holder, UnifiedCatalogStore.Entry book); }
    private CardOverlay overlay;
    void setCardOverlay(CardOverlay overlay){this.overlay=overlay;}
    @Override public void onBindViewHolder(Holder holder,int position){
        bindBase(holder,position);
        if(libraryFields>=0){
            holder.author.setVisibility((libraryFields&CardFields.AUTHOR)!=0?View.VISIBLE:View.GONE);
            if((libraryFields&CardFields.TAGS)==0)holder.tags.setVisibility(View.GONE);
            if((libraryFields&CardFields.SOURCE)==0||holder.state.getText().length()==0)holder.state.setVisibility(View.GONE);
        }
        if(activity instanceof AuthorWorksActivity){
            UnifiedCatalogStore.Entry book=items.get(position);
            holder.author.setVisibility(((AuthorWorksActivity)activity).redundantByline(book.displayAuthor())?View.GONE:View.VISIBLE);
            boolean saved=AuthorWorksCache.known(book,java.util.Collections.emptySet());
            boolean seen=holder.seen.getVisibility()==View.VISIBLE;
            TextView badge=holder.seen;
            String label=LocalizedText.ui(activity,"★ 已收藏","★ Saved","★ お気に入り");
            badge.setText(saved ? (seen ? ReadingStatusBadge.label(activity)+"  ·  "+label : label) : ReadingStatusBadge.label(activity));
            badge.setTextColor(saved ? Ui.WARN : Ui.GOOD);
            badge.setBackground(Ui.rounded(saved ? Ui.WARN_SOFT : Ui.GOOD_SOFT,6,activity));
            badge.setVisibility(saved || seen ? View.VISIBLE : View.GONE);
        }
        if(overlay!=null)overlay.bind(holder,items.get(position));
    }
    private int coverHeight(int type){int width=activity.getResources().getDisplayMetrics().widthPixels-Ui.dp(activity,24);int span=Math.max(1,type);int cell=Math.max(Ui.dp(activity,58),width/span-Ui.dp(activity,10));return Math.max(Ui.dp(activity,86),(int)(cell*1.42f));}
    private float titleSize(int type){return type==MODE_LIST?16:type==MODE_GRID_LARGE?15:type==MODE_GRID_MEDIUM?13.5f:11.5f;}
    private float metaSize(int type){return type==MODE_LIST?12.5f:type==MODE_GRID_SMALL?10:11.5f;}
    private float tagSize(int type){return type==MODE_LIST?11.5f:type==MODE_GRID_SMALL?9.5f:10.5f;}
    private String tagLine(UnifiedCatalogStore.Entry item){return TagVocabulary.preview(item.tags,mode==MODE_LIST?4:3);}
    private String availability(UnifiedCatalogStore.Entry item){List<String> values=new ArrayList<>();if(item.phoneDownloaded)values.add("手机");if(item.desktopDownloaded)values.add("电脑");if(item.remoteAvailable)values.add("云端");if(item.picaAvailable)values.add("Pica");if(item.ehAvailable)values.add("E-H");if(item.inShelf)values.add("书架");return join(values," · ");}
    private String join(List<String> values,String separator){StringBuilder out=new StringBuilder();for(String value:values){if(out.length()>0)out.append(separator);out.append(value);}return out.toString();}
    static final class Holder extends RecyclerView.ViewHolder{final ImageView cover;final TextView title,author,tags,state,seen;Holder(View item,ImageView cover,TextView title,TextView author,TextView tags,TextView state,TextView seen){super(item);this.cover=cover;this.title=title;this.author=author;this.tags=tags;this.state=state;this.seen=seen;}}
}
