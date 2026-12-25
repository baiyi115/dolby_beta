package com.raincat.dolby_beta.port.privacy;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Rewrite only the query of a recognized share URL; never decode or re-encode values. */
final class ShareLinks {
    private static final Pattern URL = Pattern.compile(
            "(?i)(?<![a-z0-9_./?=:#&%-])https?://(?:y\\.)?music\\.163\\.com(?=[/?])[a-z0-9._~:/?#@!$&()*+,;=%-]+"
    );

    private ShareLinks() {}

    static String clean(String text) {
        if (text == null || text.indexOf('?') < 0 || !text.contains("163.")) return text;
        Matcher m = URL.matcher(text);
        StringBuilder result = null;
        int last = 0;
        while (m.find()) {
            int end = m.end();
            while (end > m.start() && ".,;:!)]}".indexOf(text.charAt(end - 1)) >= 0) end--;
            String url = text.substring(m.start(), end);
            int hash = url.indexOf('#');
            String base = hash < 0 ? url : url.substring(0, hash);
            String fragment = hash < 0 ? "" : url.substring(hash);
            String cleaned = cleanQuery(base);
            // NetEase web links can carry a second query inside a hash route.
            // Plain anchors and their contents are opaque, including playback times.
            String route = fragment.startsWith("#/") && !fragment.startsWith("#//")
                    ? cleanQuery(fragment) : fragment;
            if (cleaned == base && route == fragment) continue;
            if (result == null) result = new StringBuilder(text.length());
            result.append(text, last, m.start()).append(cleaned).append(route);
            last = end;
        }
        return result == null ? text : result.append(text, last, text.length()).toString();
    }

    private static String cleanQuery(String part) {
        int query = part.indexOf('?');
        if (query < 0) return part;
        int stop = part.indexOf('#', query);
        if (stop < 0) stop = part.length();
        StringBuilder kept = new StringBuilder();
        boolean changed = false;
        for (String pair : part.substring(query + 1, stop).split("&", -1)) {
            int eq = pair.indexOf('=');
            String key = (eq < 0 ? pair : pair.substring(0, eq)).toLowerCase(Locale.ROOT);
            if (key.startsWith("fx-") || key.equals("userid") || key.equals("uct2")
                    || key.equals("dlt") || key.equals("app_version") || key.equals("sc")
                    || key.equals("tn") || key.equals("h5_downloadvip") || key.equals("commonuted")) {
                changed = true;
            } else if (!pair.isEmpty()) {
                kept.append(kept.length() == 0 ? '?' : '&').append(pair);
            }
        }
        return changed ? part.substring(0, query) + kept + part.substring(stop) : part;
    }
}
