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
            int query = url.indexOf('?');
            int fragment = url.indexOf('#');
            if (query < 0 || (fragment >= 0 && fragment < query && !url.startsWith("#/", fragment))) continue;
            int stop = url.indexOf('#', query);
            if (stop < 0) stop = url.length();
            String[] pairs = url.substring(query + 1, stop).split("&", -1);
            StringBuilder kept = new StringBuilder();
            boolean changed = false;
            for (String pair : pairs) {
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
            if (!changed) continue;
            if (result == null) result = new StringBuilder(text.length());
            result.append(text, last, m.start() + query).append(kept).append(url, stop, url.length());
            last = end;
        }
        return result == null ? text : result.append(text, last, text.length()).toString();
    }
}
