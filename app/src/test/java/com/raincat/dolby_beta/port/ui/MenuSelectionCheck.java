package com.raincat.dolby_beta.port.ui;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class MenuSelectionCheck {
    enum Action { CloseOnTime, Reward, ColorRing, DLNA_MODE, AIDJ, Share }
    private static int count;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Case " + (count + 1));
        count++;
    }
    public static void main(String[] args) {
        Set<String> keep = new HashSet<>(Arrays.asList("main", "mine"));
        List<String> tabs = Collections.unmodifiableList(Arrays.asList("mine", "fm", "main"));
        check(MenuSelection.tabs(tabs, keep, x -> x).equals(Arrays.asList("mine", "main")));
        check(MenuSelection.tabs(tabs, keep, x -> null) == tabs);
        check(MenuSelection.tabs(tabs, Collections.singleton("mine"), x -> x) == tabs);
        check(MenuSelection.tabs(tabs, keep, x -> "mine") == tabs);
        check(MenuSelection.tabs(tabs, keep, x -> "fm".equals(x) ? null : x) == tabs);
        List<String> channels = Collections.unmodifiableList(Arrays.asList(" 推荐 ", "unknown", "直播"));
        Set<String> chosen = Collections.singleton("推荐");
        check(MenuSelection.topTabs(channels, chosen, x -> "unknown".equals(x) ? null : x)
                .equals(Arrays.asList(" 推荐 ", "unknown")));
        check(MenuSelection.topTabs(channels, Collections.singleton("失效标题"),
                x -> "unknown".equals(x) ? null : x) == channels);
        check(MenuSelection.topTabs(channels, chosen, x -> " ") == channels);
        check(MenuSelection.topTabs(channels, Collections.emptySet(), x -> x) == channels);
        check(channels.size() == 3);
        List<Object> menu = Collections.unmodifiableList(Arrays.asList(Action.values()));
        check(MenuSelection.exclude(menu, Collections.emptySet(), x -> x) == menu);
        Set<String> hide = MenuSelection.buildBlockedEnums(Collections.singleton("RING"));
        List<Object> filtered = MenuSelection.exclude(menu, hide, x -> x);
        check(filtered.equals(Arrays.asList(Action.CloseOnTime, Action.Reward, Action.DLNA_MODE, Action.AIDJ, Action.Share)));
        check(MenuSelection.exclude(filtered, hide, x -> x) == filtered);
        check(MenuSelection.exclude(menu, hide, x -> null) == menu);
        check(menu.contains(Action.ColorRing));
        System.out.println("Tabs and menus: " + count + " passed");
    }
}
