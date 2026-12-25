package com.raincat.dolby_beta.port.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.port.Profile9581;
import com.raincat.dolby_beta.xposed.MethodHook;
import com.raincat.dolby_beta.xposed.XposedCompat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * UI 精简的总入口。每个子项独立安装，失败互不影响。
 */
public final class UiHooks {

    private static final Set<Method> HOOKED_METHODS = ConcurrentHashMap.newKeySet();

    private UiHooks() {
    }

    private static boolean installOnce(String label, Method m, MethodHook hook) {
        if (m == null || !HOOKED_METHODS.add(m)) {
            return false;
        }
        return PortKit.install(label, m, hook);
    }

    public static void install(Context context) {
        SettingHelper s = SettingHelper.getInstance();
        if (s == null) {
            return;
        }
        ClassLoader cl = context.getClassLoader();

        java.util.Set<String> hidden = new java.util.HashSet<>();
        if (s.isUiEnabled(SettingHelper.ui_home_blocks_key))
            hidden.addAll(HomeBlocksHook.parseHideSet(s.getHomeBlocksFilter()));
        if (s.isUiEnabled(SettingHelper.home_live_key)) hidden.add("HOMEPAGE_BLOCK_LISTEN_LIVE");
        // Spelling matches the app's BLOCK_ID_HOMEPAGE_BLOCK_VIP_CARD.
        if (s.isUiEnabled(SettingHelper.home_vip_key)) hidden.add("HOMPAGE_BLOCK_VIP_RCMD");
        if (!hidden.isEmpty()) HomeBlocksHook.install(context, hidden);
        if (s.isUiEnabled(SettingHelper.ui_top_channels_key)) {
            TopTabHook.install(context,
                    TopTabHook.parseKeepSet(s.getTopChannelsKeep()));
        }
        if (s.isUiEnabled(SettingHelper.ui_update_dialog_key)) {
            installUpdate(cl);
        }
        if (s.isUiEnabled(SettingHelper.ui_startup_delay_key)) {
            installStartupDelay(cl);
        }
        if (s.isUiEnabled(SettingHelper.ui_hints_key)) {
            installHints(cl);
        }
        if (s.isUiEnabled(SettingHelper.ui_autoplay_key)) {
            installAutoplay(cl);
        }
        if (s.isUiEnabled(SettingHelper.ui_player_hints_key)) {
            installPlayerHints(cl);
        }
        if (s.isUiEnabled(SettingHelper.ui_search_guide_key)
                || s.isUiEnabled(SettingHelper.ui_search_hotword_clean_key)) {
            installSearchGuide(cl);
        }
        if (s.isUiEnabled(SettingHelper.ui_lyrics_hint_key)) {
            installLyricsHint(cl);
        }
        if (s.isUiEnabled(SettingHelper.ui_community_live_key)) {
            installCommunityLive(cl);
        }
        if (s.isUiEnabled(SettingHelper.ui_sidebar_clean_key)) {
            SidebarHook.install(context);
        }
        if (s.isUiEnabled(SettingHelper.ui_player_widget_clean_key)
                || s.isUiEnabled(SettingHelper.ui_player_menu_clean_key)) {
            PlayerCleanHook.install(context);
        }
    }

    // update update dialog

    
    private static void installUpdate(ClassLoader cl) {
        Class<?> config = PortKit.findClass(Profile9581.UPDATE_CONFIG, cl);
        if (config != null) {
            Method hasNew = PortKit.findMethod(config, "hasNewVersion");
            PortKit.installBool("update CMUpdateConfig#hasNewVersion", hasNew, false);
        }

        Class<?> state = PortKit.findClass(Profile9581.UPDATE_STATE, cl);
        if (state != null) {
            PortKit.installBool("update appupdate.d#D(forceUpdate)",
                    PortKit.findMethod(state, "D"), false);
            PortKit.installBool("update appupdate.d#I(needPopUp)",
                    PortKit.findMethod(state, "I"), false);
            PortKit.installBool("update appupdate.d#C",
                    PortKit.findMethod(state, "C"), false);
        }
    }

    /**
     * startdelay startup delay.
     *
     * StartTimeHandler delay getters are only reached through same-package invoke-static,
     * which Xposed cannot intercept. MainActivity.isNeedDelay()Z is the instance gate.
     */
    private static void installStartupDelay(ClassLoader cl) {
        Class<?> activity = PortKit.findClass(Profile9581.MAIN_ACTIVITY, cl);
        if (activity == null) {
            return;
        }
        Method need = PortKit.findMethod(activity, "isNeedDelay");
        PortKit.installBool("startdelay MainActivity#isNeedDelay", need, false);
    }

    // hints hints and bubbles
    private static void installHints(ClassLoader cl) {
        int hooked = 0;
        for (String className : Profile9581.HINT_VIEWS) {
            Class<?> cls = PortKit.findClass(className, cl);
            if (cls == null) {
                continue;
            }
            // gate the maybeDisplayHint / show / display entry
            for (String name : new String[]{"maybeDisplayHint", "show", "display"}) {
                Method m = PortKit.findMethod(cls, name);
                if (m == null) {
                    continue;
                }
                if (installOnce("hints " + simple(className) + "#" + name, m,
                        PortKit.skipVoid(simple(className) + "." + name))) {
                    hooked++;
                }
                break;
            }
        }

        // WidgetAddGuideDialogHelper$a: c(String) -> false, f(3 args) & g(4 args) -> skipVoid
        Class<?> widgetGuide = PortKit.findClass(Profile9581.WIDGET_ADD_GUIDE, cl);
        if (widgetGuide != null) {
            Method canShow = PortKit.findMethod(widgetGuide, "c", String.class);
            if (canShow != null && HOOKED_METHODS.add(canShow)
                    && PortKit.installBool("hints WidgetAddGuideDialogHelper$a#c", canShow, false)) {
                hooked++;
            }
            for (Method m : widgetGuide.getDeclaredMethods()) {
                if (m.getReturnType() != void.class)
                    continue;
                String n = m.getName();
                int argc = m.getParameterTypes().length;
                if (("f".equals(n) && argc == 3) || ("g".equals(n) && argc == 4)) {
                    if (installOnce("hints WidgetAddGuideDialogHelper$a#" + n, m,
                            PortKit.skipVoid("WidgetAddGuideDialogHelper$a." + n))) {
                        hooked++;
                    }
                }
            }
        }

        // PushGuideBottomSheetFragment & PushGuideCenterDialogFragment both inherit show /
        // showAllowingStateLoss from DialogFragmentBase.
        Class<?> dialogBase = PortKit.findClass(Profile9581.DIALOG_FRAGMENT_BASE, cl);
        if (dialogBase != null) {
            MethodHook pushGuideGuard = new MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.thisObject == null)
                        return;
                    String clsName = param.thisObject.getClass().getName();
                    if (Profile9581.PUSH_GUIDE_BOTTOM_SHEET.equals(clsName)
                            || Profile9581.PUSH_GUIDE_CENTER_DIALOG.equals(clsName)) {
                        PortKit.hit("hints " + simple(clsName) + ".show");
                        param.setResult(null);
                    }
                }
            };
            for (Method m : dialogBase.getDeclaredMethods()) {
                if (m.getReturnType() != void.class)
                    continue;
                String n = m.getName();
                if ("show".equals(n) || "showAllowingStateLoss".equals(n)) {
                    if (installOnce("hints DialogFragmentBase#" + n + "(pushGuide)", m, pushGuideGuard)) {
                        hooked++;
                    }
                }
            }
        }

        // PodcastBottomGuideManager: tryDisplayBottomGuide & showGuide
        Class<?> podcastGuide = PortKit.findClass(Profile9581.PODCAST_BOTTOM_GUIDE, cl);
        if (podcastGuide != null) {
            for (String name : new String[]{"tryDisplayBottomGuide", "showGuide"}) {
                Method m = PortKit.findMethod(podcastGuide, name);
                if (installOnce("hints PodcastBottomGuideManager#" + name, m,
                        PortKit.skipVoid("PodcastBottomGuideManager." + name))) {
                    hooked++;
                }
            }
        }

        // PlayerAIDJSwitchGuideView also exposes showGuide(String, String, long) in addition to maybeDisplayHint
        hookPlayerAidjShowGuide(cl, "hints");

        XposedCompat.logInfo("hints hint hooks installed=" + hooked);
    }

    private static void hookPlayerAidjShowGuide(ClassLoader cl, String tag) {
        Class<?> aidjGuide = PortKit.findClass(Profile9581.PLAYER_AIDJ_GUIDE, cl);
        if (aidjGuide == null)
            return;
        Method showGuide = PortKit.findMethod(aidjGuide, "showGuide");
        installOnce(tag + " PlayerAIDJSwitchGuideView#showGuide", showGuide,
                PortKit.skipVoid("PlayerAIDJSwitchGuideView.showGuide"));
    }

    // autoplay autoplay
    /**
     * autoplay autoplay.
     *
     * mt0.d a/b/c/d/e are bluetooth and car autoplay switches (all read
     * setting#autoPlayConfig). ev0.j g/h are the launch-autoplay master switch.
     * ot0.r holds social prefs where only j() (mlogPlayIn4G) gates autoplay;
     * the other boolean getters there are unrelated preferences.
     */
    private static void installAutoplay(ClassLoader cl) {
        Class<?> bluetooth = PortKit.findClass(Profile9581.AUTOPLAY_BLUETOOTH, cl);
        if (bluetooth != null) {
            for (String name : new String[]{"a", "b", "c", "d", "e"}) {
                Method m = PortKit.findMethod(bluetooth, name);
                PortKit.installBool("autoplay mt0.d#" + name, m, false);
            }
        }

        Class<?> master = PortKit.findClass(Profile9581.AUTOPLAY_MASTER, cl);
        if (master != null) {
            for (String name : new String[]{"g", "h"}) {
                Method m = PortKit.findMethod(master, name);
                PortKit.installBool("autoplay ev0.j#" + name, m, false);
            }
        }

        Class<?> social = PortKit.findClass(Profile9581.AUTOPLAY_SOCIAL, cl);
        if (social != null) {
            Method j = PortKit.findMethod(social, "j");
            PortKit.installBool("autoplay ot0.r#j(mlogPlayIn4G)", j, false);
        }
    }

    // playerhints player hints
    private static void installPlayerHints(ClassLoader cl) {
        String[] targets = {
                Profile9581.PLAYER_COMMENT_POP,
                Profile9581.PLAYER_RECOMMEND_HINT,
                Profile9581.PLAYER_INCENTIVE_AD,
                Profile9581.FM_AIDJ_SWITCH,
                Profile9581.PLAYER_AIDJ_GUIDE,
        };
        for (String name : targets) {
            Class<?> cls = PortKit.findClass(name, cl);
            if (cls == null) {
                continue;
            }
            for (String method : new String[]{"show", "maybeDisplayHint", "display"}) {
                Method m = PortKit.findMethod(cls, method);
                if (m != null) {
                    installOnce("playerhints " + simple(name) + "#" + method, m,
                            PortKit.skipVoid(simple(name) + "." + method));
                    break;
                }
            }
        }
        hookPlayerAidjShowGuide(cl, "playerhints");
    }

    // searchguide search hot words
    private static void installSearchGuide(ClassLoader cl) {
        // 9.5.81 holds the keyword list on SearchGuideArray#getKeywords(), not on SearchGuide.
        Class<?> arrayCls = PortKit.findClass(Profile9581.SEARCH_GUIDE_ARRAY, cl);
        if (arrayCls != null) {
            Method getKeywords = PortKit.findMethod(arrayCls, "getKeywords");
            installOnce("searchguide SearchGuideArray#getKeywords", getKeywords, new MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    PortKit.hit("searchguide SearchGuideArray.getKeywords");
                    param.setResult(new ArrayList<>());
                }
            });
        }

        Class<?> cls = PortKit.findClass(Profile9581.SEARCH_GUIDE, cl);
        if (cls == null) {
            return;
        }
        // 9.5.81 DiscoverySearchBar#a2 checks searchGuide.isValid(): returning false cleanly
        // reverts the hint to NetEase's native "搜索" placeholder without promo flicker.
        Method isValid = PortKit.findMethod(cls, "isValid");
        if (isValid != null) {
            installOnce("searchguide SearchGuide#isValid", isValid, new MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    PortKit.hit("searchguide SearchGuide.isValid -> false");
                    com.raincat.dolby_beta.helper.DiagnosticsRegistry.noteSearchHintBlocked();
                    param.setResult(false);
                }
            });
        }
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getParameterTypes().length == 0
                    && java.util.List.class.isAssignableFrom(m.getReturnType())) {
                installOnce("searchguide SearchGuide#" + m.getName(), m, new MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        PortKit.hit("searchguide SearchGuide empty");
                        param.setResult(new ArrayList<>());
                    }
                });
            }
        }
    }

    // lyrics lyrics promotion
    private static void installLyricsHint(ClassLoader cl) {
        Class<?> bottomHint = PortKit.findClass(Profile9581.LYRICS_BOTTOM_HINT, cl);
        if (bottomHint != null) {
            for (String method : new String[]{"maybeDisplayHint", "show"}) {
                Method m = PortKit.findMethod(bottomHint, method);
                if (m != null) {
                    installOnce("lyrics LyricsBottomHintView#" + method, m,
                            PortKit.skipVoid("LyricsBottomHintView." + method));
                    break;
                }
            }
        }

        // 9.5.81 LyricVideoTipsDialog opens through Companion ($a) a(2) / b(3) and static fc(2).
        Class<?> tipsCompanion = PortKit.findClass(Profile9581.LYRICS_VIDEO_TIPS_COMPANION, cl);
        if (tipsCompanion != null) {
            for (Method m : tipsCompanion.getDeclaredMethods()) {
                if (m.getReturnType() != void.class)
                    continue;
                String n = m.getName();
                int argc = m.getParameterTypes().length;
                if (("a".equals(n) && argc == 2) || ("b".equals(n) && argc == 3)) {
                    installOnce("lyrics LyricVideoTipsDialog$a#" + n, m,
                            PortKit.skipVoid("LyricVideoTipsDialog$a." + n));
                }
            }
        }
        Class<?> tipsDialog = PortKit.findClass(Profile9581.LYRICS_VIDEO_TIPS, cl);
        if (tipsDialog != null) {
            for (Method m : tipsDialog.getDeclaredMethods()) {
                if ("fc".equals(m.getName()) && m.getParameterTypes().length == 2
                        && m.getReturnType() == void.class) {
                    installOnce("lyrics LyricVideoTipsDialog#fc", m,
                            PortKit.skipVoid("LyricVideoTipsDialog.fc"));
                }
            }
        }
    }

    // community community and live
    private static void installCommunityLive(ClassLoader cl) {
        // 1. LivePromotion model parsers (listFromJson -> empty list, fromJson -> null)
        Class<?> livePromo = PortKit.findClass(Profile9581.LIVE_PROMOTION, cl);
        if (livePromo != null) {
            for (Method m : livePromo.getDeclaredMethods()) {
                if ("listFromJson".equals(m.getName())
                        && java.util.List.class.isAssignableFrom(m.getReturnType())) {
                    installOnce("community LivePromotion#listFromJson(" + m.getParameterTypes().length + ")",
                            m, new MethodHook() {
                                @Override
                                protected void beforeHookedMethod(MethodHookParam param) {
                                    PortKit.hit("community LivePromotion.listFromJson");
                                    param.setResult(new ArrayList<>());
                                }
                            });
                } else if ("fromJson".equals(m.getName()) && m.getReturnType() == livePromo) {
                    if (HOOKED_METHODS.add(m)) {
                        PortKit.installNull("community LivePromotion#fromJson", m);
                    }
                }
            }
        }

        // 2. LivePromotionBaseHolder#R0(int, LivePromotion) -> collapse itemView and skip bind
        Class<?> liveHolder = PortKit.findClass(Profile9581.LIVE_PROMOTION_HOLDER, cl);
        if (liveHolder != null) {
            for (Method m : liveHolder.getDeclaredMethods()) {
                if ("R0".equals(m.getName()) && m.getParameterTypes().length == 2
                        && m.getReturnType() == void.class) {
                    installOnce("community LivePromotionBaseHolder#R0", m,
                            collapseHolderAndSkip("LivePromotionBaseHolder.R0"));
                    break;
                }
            }
        }

        // 3. Comment live recommendations: strip from CommentListEntry / SpecialComment + collapse holder
        Class<?> entryCls = PortKit.findClass(Profile9581.COMMENT_LIST_ENTRY, cl);
        if (entryCls != null) {
            Method liveList = PortKit.findMethod(entryCls, "getLiveRcmdList");
            if (liveList != null && HOOKED_METHODS.add(liveList)) {
                PortKit.installNull("community CommentListEntry#getLiveRcmdList", liveList);
            }
            Method addSection = PortKit.findMethod(entryCls, "addSectionEntry", entryCls);
            if (addSection != null) {
                PortKit.install("community CommentListEntry#addSectionEntry(live)", addSection,
                        new MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (param.args == null || param.args.length < 1 || param.args[0] == null)
                                    return;
                                Object typeObj = XposedCompat.callMethod(param.args[0], "getType");
                                if (typeObj instanceof Number && ((Number) typeObj).intValue() == 20) {
                                    PortKit.hit("community CommentListEntry.addSectionEntry(LIVE_RCMD)");
                                    param.setResult(null);
                                }
                            }
                        });
            }
        }
        Class<?> specialCls = PortKit.findClass(Profile9581.SPECIAL_COMMENT, cl);
        if (specialCls != null) {
            Method liveList = PortKit.findMethod(specialCls, "getLiveRcmdList");
            if (liveList != null && HOOKED_METHODS.add(liveList)) {
                PortKit.installNull("community SpecialComment#getLiveRcmdList", liveList);
            }
        }

        Class<?> commentLiveHolder = PortKit.findClass(Profile9581.COMMENT_LIVE_HOLDER, cl);
        if (commentLiveHolder != null) {
            for (Method m : commentLiveHolder.getDeclaredMethods()) {
                if ("Z0".equals(m.getName()) && m.getParameterTypes().length == 3
                        && m.getReturnType() == void.class) {
                    installOnce("community CommentLiveViewHolder#Z0", m,
                            collapseHolderAndSkip("CommentLiveViewHolder.Z0"));
                    break;
                }
            }
        }

        // 4. Community notes publish/search guides
        for (String name : new String[]{Profile9581.NOTES_PUBLISH_GUIDE, Profile9581.NOTES_SEARCH_GUIDE}) {
            Class<?> cls = PortKit.findClass(name, cl);
            if (cls == null) {
                continue;
            }
            for (String method : new String[]{"show", "maybeDisplayHint", "display"}) {
                Method m = PortKit.findMethod(cls, method);
                if (m != null) {
                    installOnce("community " + simple(name) + "#" + method, m,
                            PortKit.skipVoid(simple(name) + "." + method));
                    break;
                }
            }
        }
    }

    private static MethodHook collapseHolderAndSkip(final String tag) {
        return new MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                PortKit.hit(tag);
                try {
                    Object itemView = XposedCompat.getObjectField(param.thisObject, "itemView");
                    if (itemView instanceof View) {
                        View v = (View) itemView;
                        v.setVisibility(View.GONE);
                        ViewGroup.LayoutParams lp = v.getLayoutParams();
                        if (lp != null) {
                            lp.height = 0;
                            lp.width = 0;
                            v.setLayoutParams(lp);
                        }
                    }
                } catch (Throwable ignored) {
                }
                param.setResult(null);
            }
        };
    }

    private static String simple(String className) {
        int i = className.lastIndexOf('.');
        return i >= 0 ? className.substring(i + 1) : className;
    }
}
