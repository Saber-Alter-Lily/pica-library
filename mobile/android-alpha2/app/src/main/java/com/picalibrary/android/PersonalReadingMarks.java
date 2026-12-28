package com.picalibrary.android;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Explicit personal marks, separate from automatic resume, favorites and recommendations. */
final class PersonalReadingMarks {
    private static final String SEEN = "personal-seen-works-v1";
    private static final String BOOKMARKS = "personal-page-bookmarks-v1";
    static final int MAX_LABEL_LENGTH = 60;
    static final int MAX_BOOKMARKS = 256;

    static final class Bookmark {
        final String id, source, chapter, chapterTitle, label;
        final int order, page;

        Bookmark(String id, String source, String chapter, String chapterTitle,
                int order, int page, String label) {
            this.id = id;
            this.source = source;
            this.chapter = chapter;
            this.chapterTitle = chapterTitle;
            this.order = order;
            this.page = page;
            this.label = label;
        }

        boolean at(String kind, String episode, int index) {
            return source.equals(kind) && chapter.equals(episode) && page == index;
        }
    }

    private PersonalReadingMarks() {}

    private static SharedPreferences prefs(Context context, String file) {
        return context.getSharedPreferences(file, Context.MODE_PRIVATE);
    }

    static boolean seen(Context context, String work) {
        return work != null && !work.isEmpty() && prefs(context, SEEN).getBoolean(work, false);
    }

    // Pre-existing marks have no provenance: always preserve them on recommendation undo.
    private static final String FROM_RECOMMENDATION="personal-seen-origin-v1";
    static synchronized void setSeen(Context context,String work,boolean seen){
        if(work==null||work.isEmpty())return;
        prefs(context,FROM_RECOMMENDATION).edit().remove(work).apply();
        writeSeen(context,work,seen);
    }

    static synchronized void mirrorRecommendation(Context context,String work,boolean active){
        if(work==null||work.isEmpty())return;
        SharedPreferences origin=prefs(context,FROM_RECOMMENDATION);
        if(active){
            if(seen(context,work))return;
            writeSeen(context,work,true);
            origin.edit().putBoolean(work,true).apply();
        }else if(origin.getBoolean(work,false)){
            writeSeen(context,work,false);
            origin.edit().remove(work).apply();
        }
    }

    private static volatile long seenRevision;
    static long seenRevision(){return seenRevision;}

    private static void writeSeen(Context context,String work,boolean seen){
        SharedPreferences.Editor edit=prefs(context,SEEN).edit();
        if(seen)edit.putBoolean(work,true);else edit.remove(work);
        edit.apply();
        seenRevision++;
    }

    static Set<String> seenWorks(Context context) {
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, ?> e : prefs(context, SEEN).getAll().entrySet())
            if (Boolean.TRUE.equals(e.getValue())) out.add(e.getKey());
        return out;
    }

    static List<UnifiedCatalogStore.Entry> filterLibrary(Context context,List<UnifiedCatalogStore.Entry> entries,UnifiedLibraryFilter.Spec spec){
        return UnifiedLibraryFilter.apply(entries,spec,
                spec.seen==null?java.util.Collections.emptySet():seenWorks(context),
                spec.bookmarkedOnly?prefs(context,BOOKMARKS).getAll().keySet():java.util.Collections.emptySet());
    }

    static Set<String> bookmarkedWorks(Context context){
        return prefs(context,BOOKMARKS).getAll().keySet();
    }

    static List<Bookmark> bookmarks(Context context, String work) {
        ArrayList<Bookmark> out = new ArrayList<>();
        if (work == null || work.isEmpty()) return out;
        try {
            JSONArray rows = new JSONArray(prefs(context, BOOKMARKS).getString(work, "[]"));
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                String id = row.optString("id"), chapter = row.optString("chapter");
                String source = row.optString("source");
                int page = row.optInt("page", -1);
                if (id.isEmpty() || chapter.isEmpty() || !knownSource(source) || page < 0) continue;
                out.add(new Bookmark(id, source, chapter, row.optString("chapterTitle"),
                        row.optInt("order"), page, row.optString("label")));
            }
        } catch (JSONException ignored) {
            // A damaged work record does not prevent reading or checking another work.
        }
        out.sort(Comparator.comparingInt((Bookmark b) -> b.order)
                .thenComparing(b -> b.chapter).thenComparingInt(b -> b.page).thenComparing(b -> b.source));
        return out;
    }

    static synchronized Bookmark add(Context context, String work, String source,
            String chapter, String chapterTitle, int order, int page) {
        if (work == null || work.isEmpty() || !knownSource(source)
                || chapter == null || chapter.isEmpty() || page < 0) return null;
        List<Bookmark> rows = bookmarks(context, work);
        for (Bookmark b : rows) if (b.at(source, chapter, page)) return b;
        if (rows.size() >= MAX_BOOKMARKS) return null;
        Bookmark added = new Bookmark(UUID.randomUUID().toString(), source, chapter,
                chapterTitle == null ? "" : chapterTitle, order, page, "");
        rows.add(added);
        write(context, work, rows);
        return added;
    }

    static synchronized void rename(Context context, String work, String id, String label) {
        List<Bookmark> rows = bookmarks(context, work);
        String name = label == null ? "" : label.trim().replaceAll("\\s+", " ");
        if (name.codePointCount(0, name.length()) > MAX_LABEL_LENGTH)
            name = name.substring(0, name.offsetByCodePoints(0, MAX_LABEL_LENGTH));
        for (int i = 0; i < rows.size(); i++) {
            Bookmark b = rows.get(i);
            if (!b.id.equals(id)) continue;
            rows.set(i, new Bookmark(b.id, b.source, b.chapter, b.chapterTitle, b.order, b.page, name));
            write(context, work, rows);
            return;
        }
    }

    static synchronized boolean restore(Context context,String work,Bookmark removed) {
        if(removed==null||work==null||work.isEmpty())return false;
        List<Bookmark> rows=bookmarks(context,work);
        if(rows.size()>=MAX_BOOKMARKS)return false;
        for(Bookmark row:rows)
            if(row.id.equals(removed.id)||row.at(removed.source,removed.chapter,removed.page))return false;
        rows.add(removed);
        write(context,work,rows);
        return true;
    }

    static synchronized Bookmark remove(Context context, String work, String id) {
        List<Bookmark> rows = bookmarks(context, work);
        for(int i=0;i<rows.size();i++)if(rows.get(i).id.equals(id)){
            Bookmark removed=rows.remove(i);
            write(context,work,rows);
            return removed;
        }
        return null;
    }

    private static void write(Context context, String work, List<Bookmark> rows) {
        SharedPreferences.Editor edit = prefs(context, BOOKMARKS).edit();
        if (rows.isEmpty()) {
            edit.remove(work).apply();
            return;
        }
        JSONArray encoded = new JSONArray();
        try {
            for (Bookmark b : rows) encoded.put(new JSONObject()
                    .put("id", b.id).put("source", b.source).put("chapter", b.chapter)
                    .put("chapterTitle", b.chapterTitle).put("order", b.order)
                    .put("page", b.page).put("label", b.label));
            edit.putString(work, encoded.toString()).apply();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static boolean knownSource(String source) {
        return "phone".equals(source) || "pica".equals(source) || "eh".equals(source)
                || "desktop".equals(source) || "remote".equals(source) || "jm".equals(source);
    }
}
