package org.picalibrary.sources;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** One ingestion contract for Android and the desktop JM adapter. Never changes provider facts. */
public final class JmTags {
    private static final Pattern EXTRA_FORMAT = Pattern.compile("[\\p{Cf}]");
    private static final Pattern SPACING = Pattern.compile("[\\p{Z}\\s]+");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cc}");
    // Only unambiguous orthographic variants; not a topic classifier or a remote-search table.
    private static final Map<String, String> SPELLING = spellings();
    private static Map<String,String> spellings(){
        Map<String,String> values=new HashMap<>();
        values.put("校園","校园");values.put("懸疑","悬疑");values.put("冒險","冒险");
        return Collections.unmodifiableMap(values);
    }

    public final List<String> raw;
    public final List<String> display;
    public final boolean known;

    private JmTags(List<String> raw, List<String> display, boolean known) {
        this.raw = Collections.unmodifiableList(raw);
        this.display = Collections.unmodifiableList(display);
        this.known = known;
    }

    public static JmTags from(List<String> values, boolean detail) {
        List<String> before = values == null ? new ArrayList<>() : new ArrayList<>(values);
        Map<String, String> distinct = new LinkedHashMap<>();
        for (String original : before) {
            if (original == null) continue;
            String label = Normalizer.normalize(original, Normalizer.Form.NFKC);
            label = EXTRA_FORMAT.matcher(label).replaceAll("");
            label = SPACING.matcher(label).replaceAll(" ").trim();
            label = CONTROL.matcher(label).replaceAll("").trim();
            if (label.isEmpty() || label.length() > 160) continue;
            label = SPELLING.getOrDefault(label, label);
            distinct.putIfAbsent(label.toLowerCase(Locale.ROOT), label);
        }
        return new JmTags(before, new ArrayList<>(distinct.values()),
                !distinct.isEmpty() || (detail && values != null && values.isEmpty()));
    }
}
