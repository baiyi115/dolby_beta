package com.raincat.dolby_beta.port.ads;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.xposed.MethodHook;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.WeakHashMap;

/** Restrict filtering to known player hint views. Never touch playback or the hint container. */
final class PlayerPromoHook {
    private static final String BASE = "com.netease.cloudmusic.";
    private static final String AD_MARKER = BASE + "ui.ad.dslview.common.AdPlayerTopBubbleExposedDSLView";
    private static final String[] HINTS = {
            "ui.PlayerTSVipHintView", "ui.hint.PlayerTSVipHintViewOld",
            "ui.hint.PlayerVipFreeHintView", "hint.FMVipFreeHintView", "ui.FmTSVipHintView",
            "ui.hint.LimitTimeAuditionPurchaseHintView", "ui.hint.PlayAlbumAuditionHintView",
            "module.player.hint.PlayerVip128KHintView", "ui.PlayerNewUserVipHintView",
            "music.biz.member.vip.guide.PlayerNoTSVipHintView"
    };
    // Only restore a view which this hook hid. A new song may reuse it for a regular notice.
    private static final WeakHashMap<View, Boolean> hidden = new WeakHashMap<>();

    private PlayerPromoHook() {}

    static void install(ClassLoader loader) {
        // VipNearlyExpiredHintView inherits PlayerTSVipHintView.render in 9.5.81.
        for (String name : HINTS) installView(loader, name, false, "render", "renderHint");
        installView(loader, "module.hint.view.PlayerAdBubbleView", true, "onRender");
        installView(loader, "module.hint.view.PlayerRightTopDSLBubbleHintView", false,
                "onContainerLayouted", "maybeDisplayHint");
        installView(loader, "module.player.controller.hintview.TopTabDSLBubbleHintView", false,
                "onContainerLayouted", "maybeDisplayHint");
    }

    private static void installView(ClassLoader loader, String name, boolean dedicatedAd, String... methods) {
        try {
            Class<?> type = PortKit.findClass(BASE + name, loader);
            if (type == null || !View.class.isAssignableFrom(type)) return;
            for (Method method : type.getDeclaredMethods()) {
                if (method.getReturnType() != void.class || method.isSynthetic()
                        || Modifier.isStatic(method.getModifiers())) continue;
                for (String candidate : methods) {
                    if (!candidate.equals(method.getName())) continue;
                    PortKit.install("playerad " + type.getSimpleName() + "#" + candidate, method,
                            new PromoCallback(dedicatedAd));
                    break;
                }
            }
        } catch (LinkageError | RuntimeException ignored) {
            // Missing optional variants must not prevent the other hooks from loading.
        }
    }

    private static final class PromoCallback extends MethodHook {
        private final boolean dedicatedAd;

        PromoCallback(boolean dedicatedAd) {
            this.dedicatedAd = dedicatedAd;
        }

        @Override protected void beforeHookedMethod(MethodHookParam param) {
            View hint = (View) param.thisObject;
            if (hidden.remove(hint) != null && hint.getVisibility() == View.GONE)
                hint.setVisibility(View.VISIBLE);
        }

        @Override protected void afterHookedMethod(MethodHookParam param) {
            View hint = (View) param.thisObject;
            SettingHelper settings = SettingHelper.getInstance();
            if (settings == null || !settings.isAdEnabled(SettingHelper.ad_player_key)
                    || hint.getVisibility() != View.VISIBLE) return;
            TrialPromo promo = new TrialPromo();
            if (!dedicatedAd && !readHint(hint, promo, 0) && !promo.matches()) return;
            hidden.put(hint, Boolean.TRUE);
            hint.setVisibility(View.GONE);
            PortKit.hit("playerad " + hint.getClass().getSimpleName());
        }
    }

    private static boolean readHint(View view, TrialPromo promo, int depth) {
        if (depth > 16) return false;
        // The exposure marker identifies an ad, even if the marker itself has no size.
        if (AD_MARKER.equals(view.getClass().getName())) return true;
        if (view.getVisibility() != View.VISIBLE) return false;
        if (view instanceof TextView) promo.read(((TextView) view).getText());
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (readHint(group.getChildAt(i), promo, depth + 1)) return true;
            }
        }
        return false;
    }
}
