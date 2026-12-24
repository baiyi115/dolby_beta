package com.raincat.dolby_beta.port.ads;

import android.app.Activity;
import android.content.Context;

import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.port.Profile9581;
import com.raincat.dolby_beta.xposed.MethodHook;
import com.raincat.dolby_beta.xposed.XposedCompat;

import java.lang.reflect.Method;

/**
 * 除开屏外的其余广告入口：运营弹窗、搜索、预加载、信息流、评论、播放页、音频贴片。
 *
 * 全部坐标来自 MT 对 9.5.81 的逐条实测（PORT_VERIFY_9581.md）。
 * 曾经的错误实现「扫所有返回 View 的无参方法」已删除：这些类里根本不存在这种签名。
 */
public final class AdMiscHooks {

    private AdMiscHooks() {
    }

    // launch dialog

    
    public static void installLaunchDialog(Context context) {
        Class<?> cls = PortKit.findClass(Profile9581.LAUNCH_DIALOG, context.getClassLoader());
        if (cls == null) {
            return;
        }
        Class<?> data = PortKit.findClass(Profile9581.LAUNCH_DIALOG_DATA,
                context.getClassLoader());

        skipOn("launchdialog LaunchDialog#showCompactDialog", cls, "showCompactDialog", Activity.class, data);
        skipOn("launchdialog LaunchDialog#showSinglePicDialog", cls, "showSinglePicDialog", Activity.class, data);
        skipOn("launchdialog LaunchDialog#showMultiModulePopUpDialog", cls, "showMultiModulePopUpDialog",
                Activity.class, data);

        // three-arg overload carries an OnDismissListener
        for (Method m : cls.getDeclaredMethods()) {
            if (!"showPictureDialog".equals(m.getName())) {
                continue;
            }
            if (m.getParameterTypes().length != 3) {
                continue;
            }
            PortKit.install("launchdialog LaunchDialog#showPictureDialog(3)", m,
                    PortKit.skipVoid("LaunchDialog.showPictureDialog"));
        }
    }

    // search ads

    /**
     * RNSearchAdViewManger 没有 View getter。9.5.81 上广告内容由 private 的
     * showAdLargeView/showAdMediumView 挂到现成的 RNSearchAdView 上，跳过这两个方法即可，
     * RN 侧仍会正常创建视图，只是不再填充广告。
     *
     * 不要拦截 createViewInstance：它除构造视图外还设置 mEmitter、构造并订阅 ViewModel 的
     * LiveData、写入 mViewRef；用构造出来的空视图顶替会让这些字段保持空值，后续
     * setExtraParams/hideAllViews 可能 NPE。它声明返回 RNSearchAdView，早先
     * setResult(new View(ctx)) 还会在调用方按声明类型 checkcast 时抛 ClassCastException。
     */
    public static void installSearchAd(Context context) {
        ClassLoader cl = context.getClassLoader();
        Class<?> cls = PortKit.findClass(Profile9581.SEARCH_AD_MANAGER, cl);
        if (cls == null) {
            return;
        }

        PortKit.installSkipDefault("searchad RNSearchAdViewManger#showAdLargeView",
                PortKit.findMethod(cls, "showAdLargeView"));
        PortKit.installSkipDefault("searchad RNSearchAdViewManger#showAdMediumView",
                PortKit.findMethod(cls, "showAdMediumView"));

        Class<?> ad = PortKit.findClass(Profile9581.AD_META, cl);
        Class<?> function1 = PortKit.findClass("kotlin.jvm.functions.Function1", cl);
        if (ad == null || function1 == null) {
            return;
        }

        Class<?> clickStay = PortKit.findClass(Profile9581.SEARCH_AD_CLICK_STAY, cl);
        if (clickStay != null) {
            PortKit.installSkipDefault("searchad SearchAdItemClickStayView#a",
                    PortKit.findMethod(clickStay, "a", ad, int.class, boolean.class,
                            function1, function1));
        }

        Class<?> clickStayMedium = PortKit.findClass(Profile9581.SEARCH_AD_CLICK_STAY_MEDIUM, cl);
        if (clickStayMedium != null) {
            PortKit.installSkipDefault("searchad SearchAdItemClickStayMediumView#a",
                    PortKit.findMethod(clickStayMedium, "a", ad, int.class, boolean.class,
                            function1, function1));
        }

        Class<?> lpRt = PortKit.findClass(Profile9581.SEARCH_AD_LP_RT_V1, cl);
        if (lpRt != null) {
            PortKit.installSkipDefault("searchad SearchAdItemLpRtViewV1#g",
                    PortKit.findMethod(lpRt, "g", ad, int.class, function1));
        }
    }

    // preload

    /** Startup tasks; init() verified present on 9.5.81. */
    public static void installPreload(Context context) {
        ClassLoader cl = context.getClassLoader();
        String[] tasks = {
                Profile9581.AD_COLD_BOOT,
                Profile9581.PODCAST_REWARD_AD,
                Profile9581.AD_PRELOAD_RECOMMEND,
        };
        for (String task : tasks) {
            Class<?> cls = PortKit.findClass(task, cl);
            if (cls == null) {
                continue;
            }
            Method init = PortKit.findMethod(cls, "init");
            PortKit.install("adpreload " + simple(task) + "#init", init,
                    PortKit.skipVoid(simple(task) + ".init"));
        }
    }

    // feed and comments

    /**
     * Banner.isAdBanner()Z gates both feed and comment ads. It must be installed exactly once
     * from {@link AdHooks}: installing it per feature wrapped the same method twice.
     */
    public static void installBanner(Context context, String tag) {
        hookBanner(context, tag);
    }

    public static void installCommentAd(Context context) {
        // Banner is shared with feed and installed once by AdHooks.installBanner().
        ClassLoader cl = context.getClassLoader();

        // CommentListEntry holds ad entries via typed getters and section-entry additions
        // (9.5.81 CommentListEntry has no boolean isAd/hasAd methods).
        Class<?> entryCls = PortKit.findClass(Profile9581.COMMENT_LIST_ENTRY, cl);
        if (entryCls != null) {
            PortKit.installNull("commentad CommentListEntry#getAd",
                    PortKit.findMethod(entryCls, "getAd"));
            PortKit.installNull("commentad CommentListEntry#getCommentGeneralBanner",
                    PortKit.findMethod(entryCls, "getCommentGeneralBanner"));
            PortKit.installNull("commentad CommentListEntry#getVipRcmdList",
                    PortKit.findMethod(entryCls, "getVipRcmdList"));

            Method addSection = PortKit.findMethod(entryCls, "addSectionEntry", entryCls);
            PortKit.install("commentad CommentListEntry#addSectionEntry", addSection, new MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 1 || param.args[0] == null)
                        return;
                    Object typeObj = XposedCompat.callMethod(param.args[0], "getType");
                    if (!(typeObj instanceof Number))
                        return;
                    int type = ((Number) typeObj).intValue();
                    if (isCommentAdEntryType(type)) {
                        PortKit.hit("CommentListEntry.addSectionEntry(adType=" + type + ")");
                        param.setResult(null);
                    }
                }
            });
        }

        // SpecialComment exposes banner & VIP recommendation cards.
        Class<?> specialCls = PortKit.findClass(Profile9581.SPECIAL_COMMENT, cl);
        if (specialCls != null) {
            PortKit.installNull("commentad SpecialComment#getGeneralBanner",
                    PortKit.findMethod(specialCls, "getGeneralBanner"));
            PortKit.installNull("commentad SpecialComment#getVipRcmdList",
                    PortKit.findMethod(specialCls, "getVipRcmdList"));
        }

        // Keep boolean ad-flag fallback for Comment / future versions.
        for (String name : new String[]{Profile9581.SPECIAL_COMMENT, Profile9581.COMMENT,
                Profile9581.COMMENT_LIST_ENTRY}) {
            Class<?> cls = PortKit.findClass(name, cl);
            if (cls == null) {
                continue;
            }
            for (Method m : cls.getDeclaredMethods()) {
                if (m.getParameterTypes().length != 0 || m.getReturnType() != boolean.class) {
                    continue;
                }
                String n = m.getName();
                if (!n.startsWith("is") && !n.startsWith("has")) {
                    continue;
                }
                String lower = n.toLowerCase(java.util.Locale.ROOT);
                if (!lower.contains("ad")) {
                    continue;
                }
                if (lower.contains("load") || lower.contains("header") || lower.contains("lottery")) {
                    continue;
                }
                PortKit.installBool("commentad " + simple(name) + "#" + n, m, false);
            }
        }
    }

    /**
     * CommentListEntry TYPE constants verified from 9.5.81 DEX:
     * 6=AD, 10=BANNER_AD, 11=VIDEO_AD, 17=VIP_RCMD, 19=AD_POSITION_LIVING_TYPE,
     * 21=TEXT_AD, 22=AD_MMULTI_PHOTO, 23=AD_TXT_IMAGE.
     */
    private static boolean isCommentAdEntryType(int type) {
        switch (type) {
            case 6:
            case 10:
            case 11:
            case 17:
            case 19:
            case 21:
            case 22:
            case 23:
                return true;
            default:
                return false;
        }
    }

    private static void hookBanner(Context context, String tag) {
        Class<?> banner = PortKit.findClass(Profile9581.FEED_BANNER, context.getClassLoader());
        if (banner == null) {
            return;
        }
        Method isAd = PortKit.findMethod(banner, "isAdBanner");
        PortKit.installBool(tag + " Banner#isAdBanner", isAd, false);
    }

    /**
     * playerad player ads and gift stickers.
     *
     * PlayerAdJarDelegateImpl.j(Ad, ViewGroup, ViewGroup) is the injection point; q(Ad) preloads;
     * m(PlayerMusicAdGift) shows the music-gift ad sticker (previously looked up MusicGiftModel
     * which never matched on 9.5.81).
     */
    public static void installPlayerAd(Context context) {
        ClassLoader cl = context.getClassLoader();
        Class<?> delegate = PortKit.findClass(Profile9581.PLAYER_AD_DELEGATE, cl);
        if (delegate == null) {
            return;
        }
        Class<?> ad = PortKit.findClass(Profile9581.AD_META, cl);
        if (ad != null) {
            Method j = PortKit.findMethod(delegate, "j", ad,
                    android.view.ViewGroup.class, android.view.ViewGroup.class);
            PortKit.install("playerad PlayerAdJarDelegate#j", j,
                    PortKit.skipVoid("PlayerAdJarDelegate.j"));

            Method q = PortKit.findMethod(delegate, "q", ad);
            PortKit.install("playerad PlayerAdJarDelegate#q", q,
                    PortKit.skipVoid("PlayerAdJarDelegate.q"));
        }

        Class<?> playerGift = PortKit.findClass(Profile9581.PLAYER_MUSIC_AD_GIFT, cl);
        Method m = playerGift == null ? null : PortKit.findMethod(delegate, "m", playerGift);
        if (m == null) {
            Class<?> legacyGift = PortKit.findClass(Profile9581.MUSIC_GIFT, cl);
            m = legacyGift == null ? null : PortKit.findMethod(delegate, "m", legacyGift);
        }
        PortKit.install("playerad PlayerAdJarDelegate#m(gift)", m,
                PortKit.skipVoid("PlayerAdJarDelegate.m"));
    }

    /**
     * audioclip audio clip and podcast video.
     *
     * AdAudioClipManager exposes no View getter; e(String, String) starts the clip, a(Message)
     * drives the state machine, and isPlaying() is the gate the player reads.
     * Podcast ads are driven by PodcastVideoAdHelperImpl#D / v and AdPodcastPlayerPageHelper#h / e / d
     * plus the inner callback AdPodcastPlayerPageHelper$b#showVerticalAdMode.
     */
    public static void installAudioClip(Context context) {
        ClassLoader cl = context.getClassLoader();
        Class<?> clip = PortKit.findClass(Profile9581.AUDIO_CLIP, cl);
        if (clip != null) {
            Method e = PortKit.findMethod(clip, "e", String.class, String.class);
            PortKit.install("audioclip AdAudioClipManager#e", e,
                    PortKit.skipVoid("AdAudioClipManager.e"));

            Method isPlaying = PortKit.findMethod(clip, "isPlaying");
            PortKit.installBool("audioclip AdAudioClipManager#isPlaying", isPlaying, false);

            Method a = PortKit.findMethod(clip, "a", android.os.Message.class);
            PortKit.install("audioclip AdAudioClipManager#a", a,
                    PortKit.skipVoid("AdAudioClipManager.a"));
        }

        Class<?> ad = PortKit.findClass(Profile9581.AD_META, cl);
        Class<?> podcastVideo = PortKit.findClass(Profile9581.PODCAST_VIDEO_AD, cl);
        if (podcastVideo != null) {
            if (ad != null) {
                Method show = PortKit.findMethod(podcastVideo, "D",
                        long.class, long.class, ad, android.view.ViewGroup.class);
                PortKit.install("audioclip PodcastVideoAdHelperImpl#D", show,
                        PortKit.skipVoid("PodcastVideoAdHelperImpl.D"));
            }
            Method isShowing = PortKit.findMethod(podcastVideo, "v");
            PortKit.installBool("audioclip PodcastVideoAdHelperImpl#v", isShowing, false);
        }

        Class<?> podcastPage = PortKit.findClass(Profile9581.PODCAST_AD_HELPER, cl);
        if (podcastPage != null) {
            if (ad != null) {
                Method setAd = PortKit.findMethod(podcastPage, "h", ad);
                PortKit.install("audioclip AdPodcastPlayerPageHelper#h", setAd,
                        PortKit.skipVoid("AdPodcastPlayerPageHelper.h"));
            }
            for (Method m : podcastPage.getDeclaredMethods()) {
                if ("e".equals(m.getName()) && m.getParameterTypes().length == 2
                        && m.getReturnType() == void.class) {
                    PortKit.install("audioclip AdPodcastPlayerPageHelper#e", m,
                            PortKit.skipVoid("AdPodcastPlayerPageHelper.e"));
                    break;
                }
            }
            Method hasAd = PortKit.findMethod(podcastPage, "d");
            PortKit.installBool("audioclip AdPodcastPlayerPageHelper#d", hasAd, false);
        }

        Class<?> podcastCallback = PortKit.findClass(Profile9581.PODCAST_AD_CALLBACK, cl);
        if (podcastCallback != null) {
            Method showVertical = PortKit.findMethod(podcastCallback, "showVerticalAdMode");
            PortKit.install("audioclip AdPodcastPlayerPageHelper$b#showVerticalAdMode", showVertical,
                    PortKit.skipVoid("AdPodcastPlayerPageHelper$b.showVerticalAdMode"));
        }
    }

    // helpers
    private static void skipOn(String tag, Class<?> cls, String name, Class<?>... params) {
        Method m = PortKit.findMethod(cls, name, params);
        PortKit.install(tag, m, PortKit.skipVoid(tag));
    }

    private static String simple(String className) {
        int i = className.lastIndexOf('.');
        return i >= 0 ? className.substring(i + 1) : className;
    }
}
