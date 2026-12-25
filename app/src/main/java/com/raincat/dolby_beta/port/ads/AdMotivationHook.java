package com.raincat.dolby_beta.port.ads;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.port.Profile9581;
import com.raincat.dolby_beta.xposed.MethodHook;
import com.raincat.dolby_beta.xposed.XposedCompat;

import java.lang.reflect.Method;

/**
 * admotive: reward-ad and free-listening prompts.
 *
 * The bottom "free listening time used up" bar belongs to the ad-motivation system
 * (PlayerAdMotivationView), not to the ordinary ad pipeline, so the splash and feed hooks never reach it.
 * AdGreetingDSLView is the same system rendered into the home greeting slot.
 */
public final class AdMotivationHook {

    private AdMotivationHook() {
    }

    // Check only this dialog, before show() can attach its window or dim the activity.
    private static void installFreeListenOffer(ClassLoader cl) {
        Class<?> dialogType = PortKit.findClass("android.app.Dialog", cl);
        if (dialogType == null) return;
        Method show = PortKit.findMethod(dialogType, "show", new Class<?>[0]);
        if (show == null || show.getReturnType() != void.class) return;
        PortKit.install("admotive listening and playlist offers", show, new MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                SettingHelper settings = SettingHelper.getInstance();
                if (settings == null || !settings.isAdEnabled(SettingHelper.ad_motivation_key)) return;
                Object dialog = param.thisObject;
                try {
                    Object window = XposedCompat.callMethod(dialog, "getWindow");
                    if (window == null) return;
                    Object decor = XposedCompat.callMethod(window, "peekDecorView");
                    // Some ad dialogs populate their layout in onCreate. Prepare only
                    // NetEase's dedicated promotion dialogs, never ordinary app windows.
                    String type = dialog.getClass().getName();
                    if (type.startsWith("com.netease.cloudmusic.module.ad.motivation.")
                            || type.startsWith("com.netease.cloudmusic.ui.motivation.")) {
                        XposedCompat.callMethod(dialog, "create");
                        decor = XposedCompat.callMethod(window, "peekDecorView");
                    }
                    if (!(decor instanceof View) || ((View) decor).isAttachedToWindow()) return;
                    FreeListenOffer offer = new FreeListenOffer();
                    readLabels((View) decor, offer, 0);
                    if (!offer.matches()) return;
                } catch (Throwable ignored) {
                    // Incomplete or unfamiliar dialogs must continue normally.
                    return;
                }
                param.setResult(null);
                PortKit.hit("FreeListenOffer.blockBeforeShow");
            }
        });
    }

    private static void readLabels(View view, FreeListenOffer offer, int depth) {
        if (depth > 32 || view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView) offer.read(((TextView) view).getText());
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                readLabels(group.getChildAt(i), offer, depth + 1);
            }
        }
    }

    public static void install(Context context) {
        ClassLoader cl = context.getClassLoader();
        installFreeListenOffer(cl);

        // Bottom toast bar on the player and home page.
        Class<?> motivation = PortKit.findClass(Profile9581.PLAYER_AD_MOTIVATION, cl);
        if (motivation != null) {
            Method maybeDisplay = PortKit.findMethod(motivation, "maybeDisplayHint");
            PortKit.install("admotive PlayerAdMotivationView#maybeDisplayHint", maybeDisplay,
                    PortKit.skipVoid("PlayerAdMotivationView.maybeDisplayHint"));

            Method hide = PortKit.findMethod(motivation, "hide");
            PortKit.install("admotive PlayerAdMotivationView#hide", hide, new MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    PortKit.hit("PlayerAdMotivationView.hide");
                }
            });
        }

        // Home greeting-slot ad card.
        Class<?> greeting = PortKit.findClass(Profile9581.AD_GREETING_VIEW, cl);
        if (greeting != null) {
            hideAdGreeting(greeting);
        }

        // Reward-ad dialogs: in 9.5.81 all four are opened via Kotlin Companion ($a) entry methods
        // (none declare a zero-arg show* method on the dialog class itself).
        hookFreeListenGuideCompanion(cl);
        hookCompanionShow(cl, Profile9581.MOTIVATION_EARLY_GAIN_COMPANION, "b", 2);
        hookCompanionShow(cl, Profile9581.MOTIVATION_ENDCARD_COMPANION, "a", 2);
        hookCompanionShow(cl, Profile9581.MOTIVATION_CLICK_STAY_FAIL_COMPANION, "a", 5);
    }

    /**
     * AdFreeListenEntranceGuideDialog$a#a(FragmentManager, Function0):
     * invoke the dismiss/continue callback if supplied before skipping the dialog so callers
     * waiting on it do not stall.
     */
    private static void hookFreeListenGuideCompanion(ClassLoader cl) {
        Class<?> companion = PortKit.findClass(Profile9581.MOTIVATION_FREE_LISTEN_GUIDE_COMPANION, cl);
        if (companion == null)
            return;
        for (Method m : companion.getDeclaredMethods()) {
            if (!"a".equals(m.getName()) || m.getParameterTypes().length != 2
                    || m.getReturnType() != void.class) {
                continue;
            }
            PortKit.install("admotive AdFreeListenEntranceGuideDialog$a#a", m, new MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    PortKit.hit("AdFreeListenEntranceGuideDialog$a.a");
                    if (param.args != null && param.args.length >= 2 && param.args[1] != null) {
                        try {
                            XposedCompat.callMethod(param.args[1], "invoke");
                        } catch (Throwable ignored) {
                        }
                    }
                    param.setResult(null);
                }
            });
            return;
        }
    }

    private static void hookCompanionShow(ClassLoader cl, String className,
                                          String methodName, int paramCount) {
        Class<?> companion = PortKit.findClass(className, cl);
        if (companion == null)
            return;
        for (Method m : companion.getDeclaredMethods()) {
            if (!methodName.equals(m.getName()) || m.getParameterTypes().length != paramCount
                    || m.getReturnType() != void.class) {
                continue;
            }
            String tag = simple(className) + "." + methodName;
            PortKit.install("admotive " + simple(className) + "#" + methodName, m,
                    PortKit.skipVoid(tag));
            return;
        }
    }

    /**
     * AdGreetingDSLView renders ad cards into the home greeting slot through
     * showGreetingResource(JSONObject) and showGreetingResourceList(). Skipping both
     * leaves the slot empty without breaking the DSL host.
     */
    private static void hideAdGreeting(Class<?> cls) {
        Method single = PortKit.findMethodByParamTypeName(cls, "showGreetingResource",
                "com.alibaba.fastjson.JSONObject");
        PortKit.install("admotive AdGreetingDSLView#showGreetingResource", single,
                PortKit.skipVoid("AdGreetingDSLView.showGreetingResource"));

        Method list = PortKit.findMethod(cls, "showGreetingResourceList");
        PortKit.install("admotive AdGreetingDSLView#showGreetingResourceList", list,
                PortKit.skipVoid("AdGreetingDSLView.showGreetingResourceList"));
    }

    private static String simple(String className) {
        int i = className.lastIndexOf('.');
        return i >= 0 ? className.substring(i + 1) : className;
    }
}
