package com.raincat.dolby_beta.port.ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Only replace a host list if the result is meaningful. Never mutate the input. */
public final class MenuSelection {
    // Only drop known, unselected titles. A changed host model must not hide
    // every recognized channel just because one row has an unknown layout.
    interface TabTitle<T> { String read(T tab); }

    static <T> List<T> topTabs(List<T> source, Set<String> keep,
                               TabTitle<T> getTitle) {
        if (source == null || keep == null || keep.isEmpty()) return source;
        List<T> selected = new ArrayList<>(source.size());
        boolean matched = false;
        for (T tab : source) {
            String title = getTitle.read(tab);
            if (title == null || title.trim().isEmpty()) {
                selected.add(tab);
            } else if (keep.contains(title.trim())) {
                matched = true;
                selected.add(tab);
            }
        }
        return matched && selected.size() < source.size() ? selected : source;
    }

    private MenuSelection() {}

    public interface Read { Object get(Object item); }

    public static List<?> tabs(List<?> tabs, Set<String> keep, Read code) {
        if (tabs.size() <= 2 || keep.size() < 2) return tabs;
        List<Object> selected = new ArrayList<>(tabs.size());
        String first = null;
        boolean distinct = false;
        for (Object tab : tabs) {
            if (tab == null) return tabs;
            Object id = code.get(tab);
            if (!(id instanceof String)) return tabs;
            if (keep.contains(id)) {
                if (first == null) first = (String) id;
                else if (!first.equals(id)) distinct = true;
                selected.add(tab);
            }
        }
        return distinct && selected.size() < tabs.size() ? selected : tabs;
    }

    static List<Object> exclude(List<Object> list, Set<String> blocked, Read type) {
        if (blocked.isEmpty()) return list;
        ArrayList<Object> out = null;
        for (int i = 0; i < list.size(); ++i) {
            Object item = list.get(i);
            Object key = item == null ? null : type.get(item);
            if (key instanceof Enum<?> && blocked.contains(((Enum<?>) key).name())) {
                if (out == null) out = new ArrayList<>(list.subList(0, i));
            } else if (out != null) {
                out.add(item);
            }
        }
        return out == null ? list : out;
    }

    private static final String[][] ENUM_BY_CATEGORY = {
            {"REWARD", "Reward", "Reward_New", "Program_Reward", "YUN_BEI_REWARD", "YunBei"},
            {"GIFT", "GIFT_CARD", "BuySingle"},
            {"RING", "ColorRing", "ColorRingAndRingtone", "ColorRingAndVideoRing", "VideoColorRing", "Ring", "Program_RINGTONE"},
            {"AIDJ", "AIDJ"},
            {"FUN", "PlayWhileListening", "BeatRelationSong", "MusicSheet", "MgrMusicJar", "BottomIconDIY", "TAPE_MODE"},
            {"PROMO", "NewHotSongBillboard", "SimilarRcmd", "RecommendSong", "SIMILAR_FM_DRAGON"}
    };

    static Set<String> buildBlockedEnums(Set<String> categories) {
        Set<String> out = new HashSet<>();
        for (String[] row : ENUM_BY_CATEGORY) {
            if (categories.contains(row[0])) {
                for (int i = 1; i < row.length; i++) {
                    out.add(row[i]);
                }
            }
        }
        return out;
    }

}
