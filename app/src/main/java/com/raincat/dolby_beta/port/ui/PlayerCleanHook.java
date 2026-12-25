package com.raincat.dolby_beta.port.ui;

import android.content.Context;
import android.view.View;

import com.raincat.dolby_beta.helper.DiagnosticsRegistry;
import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.port.Profile9581;
import com.raincat.dolby_beta.xposed.MethodHook;
import com.raincat.dolby_beta.xposed.XposedCompat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 9.5.81 player-page purification:
 * 1. Hides noisy player widgets (ad action button, live/animation hints, breath hint, AI DJ guides).
 * 2. Filters bloat entries out of the new 9.5.81 "..." player sheet ({@code PlayPageMoreVO} / {@code BottomItem})
 *    and the classic song action sheet ({@code MenuActionFactory} / {@code ResourceActionBottomSheet}).
 */
public final class PlayerCleanHook {

    private static final Set<String> INSTALLED_KEYS = new HashSet<>();

    private static final String[] WIDGET_CLASSES = {
            Profile9581.PLAYER_AD_ACTION_VIEW,
            Profile9581.PLAYER_MENU_LIVE_VIEW,
            Profile9581.PLAYER_MENU_ANIMATION_VIEW,
            Profile9581.PLAYER_MORE_BREATH_HINT_VIEW,
            Profile9581.PLAYER_SEARCH_VIEW,
            Profile9581.FM_AIDJ_SWITCH,
            Profile9581.PLAYER_AIDJ_GUIDE
    };

    private PlayerCleanHook() {
    }

    public static void install(Context context) {
        SettingHelper s = SettingHelper.getInstance();
        if (s == null)
            return;
        ClassLoader cl = context.getClassLoader();
        boolean widgets = s.isUiEnabled(SettingHelper.ui_player_widget_clean_key);
        boolean menus = s.isUiEnabled(SettingHelper.ui_player_menu_clean_key);

        if (widgets) {
            for (String className : WIDGET_CLASSES) {
                hideWidgetClass(cl, className);
            }
            hideResourceSheetAd(cl);
        }

        if (menus) {
            Set<String> filterCats = SettingHelper.parseCsvSet(s.getPlayerMenuFilter());
            Set<String> blocked = MenuSelection.buildBlockedEnums(filterCats);
            if (blocked.isEmpty()) return;
            MenuListFilter filter = list -> MenuSelection.exclude(list, blocked,
                    item -> XposedCompat.callMethod(item, "getActionMenuType"));
            hookNodes(cl, "TopItem", false, filter);
            hookNodes(cl, "BottomItem", true, filter);
            hookResourceSheetBuilder(PortKit.findClass(Profile9581.RESOURCE_ACTION_SHEET_BUILDER, cl), filter);
        }
    }

    private interface MenuListFilter {
        List<Object> filterList(List<Object> list);
    }

    // --- Widget hiding ---

    private static void hideWidgetClass(ClassLoader cl, String className) {
        Class<?> cls = PortKit.findClass(className, cl);
        if (cls == null || !View.class.isAssignableFrom(cls))
            return;
        String key = "widget:" + className;
        synchronized (INSTALLED_KEYS) {
            if (!INSTALLED_KEYS.add(key))
                return;
        }
        boolean hooked = false;
        for (Constructor<?> ctor : cls.getDeclaredConstructors()) {
            try {
                XposedCompat.hookMethod(ctor, new MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.thisObject instanceof View) {
                            View v = (View) param.thisObject;
                            v.setVisibility(View.GONE);
                            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                        }
                    }
                });
                hooked = true;
            } catch (Throwable ignored) {
            }
        }
        // If the widget overrides onAttachedToWindow, also hide on attach (some parents reset visibility).
        for (Method m : cls.getDeclaredMethods()) {
            if ("onAttachedToWindow".equals(m.getName()) && m.getParameterTypes().length == 0) {
                try {
                    XposedCompat.hookMethod(m, new MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (param.thisObject instanceof View) {
                                ((View) param.thisObject).setVisibility(View.GONE);
                            }
                        }
                    });
                    hooked = true;
                } catch (Throwable ignored) {
                }
            }
        }
        if (hooked) {
            XposedCompat.logInfo("PlayerCleanHook: hidden widget " + className);
        }
    }

    private static void hideResourceSheetAd(ClassLoader cl) {
        for (String className : new String[]{
                Profile9581.RESOURCE_ACTION_BOTTOM_SHEET, Profile9581.NEW_RESOURCE_ACTION_SHEET}) {
            Class<?> cls = PortKit.findClass(className, cl);
            if (cls == null) continue;
            String key = "sheetAd:" + className;
            synchronized (INSTALLED_KEYS) {
                if (!INSTALLED_KEYS.add(key)) continue;
            }
            Field adField = PortKit.cachedField(cls, "mAdImg");
            if (adField == null) adField = PortKit.cachedField(cls, "adImg");
            final Field f = adField;
            if (f == null) continue;
            for (Constructor<?> ctor : cls.getDeclaredConstructors()) {
                try {
                    XposedCompat.hookMethod(ctor, new MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                Object ad = f.get(param.thisObject);
                                if (ad instanceof View) ((View) ad).setVisibility(View.GONE);
                            } catch (Throwable ignored) {
                            }
                        }
                    });
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // --- Player "..." new sheet ---

    // Host owns the backing lists and may return cached or immutable data.
    private static void hookNodes(ClassLoader cl, String name, boolean grouped, MenuListFilter filter) {
        Class<?> type = PortKit.findClass("com.netease.cloudmusic.more." + name, cl);
        Method getter = PortKit.findMethod(type, "getItemNodeList", new Class<?>[0]);
        if (getter == null || !getter.getReturnType().isAssignableFrom(ArrayList.class)) {
            XposedCompat.noteHookFailed(name, new NoSuchMethodException("getItemNodeList"));
            return;
        }
        MethodHook onRead = new MethodHook() {
            @Override @SuppressWarnings("unchecked")
            protected void afterHookedMethod(MethodHookParam p) {
                if (!(p.getResult() instanceof List)) return;
                List<Object> source = (List<Object>) p.getResult();
                if (!grouped) {
                    List<Object> next = filter.filterList(source);
                    if (next != source && !next.isEmpty()) {
                        DiagnosticsRegistry.noteMenuItemsCleaned(source.size() - next.size());
                        p.setResult(next);
                    }
                    return;
                }
                ArrayList<Object> rows = new ArrayList<>(source.size());
                int removed = 0;
                for (Object row : source) {
                    if (!(row instanceof List)) return;
                    List<Object> next = filter.filterList((List<Object>) row);
                    removed += ((List<?>) row).size() - next.size();
                    if (!next.isEmpty()) rows.add(next);
                }
                if (removed > 0 && !rows.isEmpty()) {
                    DiagnosticsRegistry.noteMenuItemsCleaned(removed);
                    p.setResult(rows);
                }
            }
        };
        PortKit.install(name, getter, onRead);
        // TopItem.component1 returns the same flat node list as getItemNodeList.
        if ("TopItem".equals(name) && !grouped) {
            Method component = PortKit.findMethod(type, "component1", new Class<?>[0]);
            if (component != null && component.getReturnType() == List.class)
                PortKit.install("TopItem.component1", component, onRead);
        }
    }

    private static void hookResourceSheetBuilder(Class<?> builderCls, final MenuListFilter filter) {
        if (builderCls == null)
            return;
        String key = "sheetBuilder:" + builderCls.getName();
        synchronized (INSTALLED_KEYS) {
            if (!INSTALLED_KEYS.add(key)) return;
        }
        for (Method m : builderCls.getDeclaredMethods()) {
            if (m.getParameterTypes().length != 1) continue;
            if (!List.class.isAssignableFrom(m.getParameterTypes()[0])) continue;
            if (!"setMenuItems".equals(m.getName())) continue;
            try {
                XposedCompat.hookMethod(m, new MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args[0] instanceof List) {
                            @SuppressWarnings("unchecked")
                            List<Object> filtered = filter.filterList((List<Object>) param.args[0]);
                            if (!filtered.isEmpty() && filtered != param.args[0]) {
                                DiagnosticsRegistry.noteMenuItemsCleaned(((List<?>) param.args[0]).size() - filtered.size());
                                param.args[0] = filtered instanceof ArrayList
                                        ? filtered : new ArrayList<>(filtered);
                            }
                        }
                    }
                });
            } catch (Throwable ignored) {
            }
        }
    }
}
