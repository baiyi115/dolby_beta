package com.raincat.dolby_beta.port.ui;

import android.content.Context;

import com.raincat.dolby_beta.helper.DiagnosticsRegistry;
import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.port.Profile9581;
import com.raincat.dolby_beta.xposed.MethodHook;
import com.raincat.dolby_beta.xposed.XposedCompat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 9.5.81 left navigation drawer purification.
 * Filters commercial/promo entries out of {@code sidebar.account.j(int, List<AccountItem>)}
 * and removes dynamic promotional rows from {@code MainDrawerDynamicConfig#getDynamicItemList()}.
 * Recalculates per-group rounded-corner positions so remaining items still render cleanly.
 */
public final class SidebarHook {

    private static final int UI_GROUP = 1004;
    private static final int POS_TOP = -1;
    private static final int POS_MIDDLE = 0;
    private static final int POS_BOTTOM = -2;

    private SidebarHook() {
    }

    public static void install(Context context) {
        SettingHelper s = SettingHelper.getInstance();
        if (s == null || !s.isUiEnabled(SettingHelper.ui_sidebar_clean_key))
            return;
        Set<String> hideSet = SettingHelper.parseCsvSet(s.getSidebarHidePreset());
        if (hideSet.isEmpty())
            return;
        final Set<String> finalHideSet = hideSet;
        ClassLoader cl = context.getClassLoader();

        Class<?> resultCls = PortKit.findClass(Profile9581.SIDEBAR_LIST_RESULT, cl);
        if (resultCls != null) {
            for (Constructor<?> ctor : resultCls.getDeclaredConstructors()) {
                Class<?>[] types = ctor.getParameterTypes();
                if (types.length == 2 && types[0] == int.class && List.class.isAssignableFrom(types[1])) {
                    XposedCompat.hookMethod(ctor, new MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            super.beforeHookedMethod(param);
                            try {
                                if (!(param.args[1] instanceof List))
                                    return;
                                @SuppressWarnings("unchecked")
                                List<Object> original = (List<Object>) param.args[1];
                                if (original == null || original.isEmpty())
                                    return;
                                List<Object> filtered = filterAndReposition(original, finalHideSet);
                                if (!filtered.isEmpty() && filtered.size() != original.size()) {
                                    DiagnosticsRegistry.noteSidebarItemsCleaned(original.size() - filtered.size());
                                    param.args[1] = filtered;
                                }
                            } catch (Throwable t) {
                                if (XposedCompat.isDebug()) XposedCompat.log(t);
                            }
                        }
                    });
                    XposedCompat.logInfo("SidebarHook: account list hook installed on " + resultCls.getName());
                }
            }
        }

        // Remove dynamic promotional rows (live/ticket/store cards injected remotely).
        Class<?> dynamicConfig = PortKit.findClass(Profile9581.SIDEBAR_DYNAMIC_CONFIG, cl);
        if (dynamicConfig != null && hideSet.contains("DYNAMIC_ITEM")) {
            Method getList = PortKit.findMethod(dynamicConfig, "getDynamicItemList");
            if (getList != null) {
                XposedCompat.hookMethod(getList, new MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        PortKit.hit("sidebar dynamic items cleared");
                        param.setResult(new ArrayList<>());
                    }
                });
                XposedCompat.logInfo("SidebarHook: dynamic item hook installed");
            }
        }
    }

    private static List<Object> filterAndReposition(List<Object> original, Set<String> hideSet) {
        List<Object> kept = new ArrayList<>(original.size());
        for (Object item : original) {
            if (item == null)
                continue;
            String enumName = enumName(item);
            int uiType = getUiType(item);
            if (uiType == UI_GROUP || "GROUP".equals(enumName)) {
                kept.add(item);
                continue;
            }
            if (enumName != null && hideSet.contains(enumName))
                continue;
            kept.add(item);
        }

        if (kept.size() == original.size()) return original;

        // Drop empty group headers (UI_GROUP not followed by any normal item of the same group
        // before the next header).
        List<Object> cleaned = new ArrayList<>(kept.size());
        for (int i = 0; i < kept.size(); i++) {
            Object item = kept.get(i);
            int uiType = getUiType(item);
            String enumName = enumName(item);
            if (uiType == UI_GROUP || "GROUP".equals(enumName)) {
                int headerGroup = getGroup(item);
                boolean hasChild = false;
                for (int j = i + 1; j < kept.size(); j++) {
                    Object next = kept.get(j);
                    int nextUiType = getUiType(next);
                    String nextEnum = enumName(next);
                    if (nextUiType == UI_GROUP || "GROUP".equals(nextEnum)) {
                        break;
                    }
                    if (getGroup(next) == headerGroup) {
                        hasChild = true;
                        break;
                    }
                }
                if (hasChild) {
                    cleaned.add(item);
                }
                continue;
            }
            cleaned.add(item);
        }

        // Recalculate posInGroup / indexInGroup for every contiguous run of non-header items.
        int i = 0;
        while (i < cleaned.size()) {
            Object item = cleaned.get(i);
            int uiType = getUiType(item);
            String enumName = enumName(item);
            if (uiType == UI_GROUP || "GROUP".equals(enumName)) {
                i++;
                continue;
            }
            int start = i;
            int group = getGroup(item);
            while (i < cleaned.size()) {
                Object cur = cleaned.get(i);
                int curUiType = getUiType(cur);
                String curEnum = enumName(cur);
                if (curUiType == UI_GROUP || "GROUP".equals(curEnum))
                    break;
                if (getGroup(cur) != group)
                    break;
                i++;
            }
            int count = i - start;
            if (group <= 0) continue;
            boolean header = start > 0 && getUiType(cleaned.get(start - 1)) == UI_GROUP
                    && getGroup(cleaned.get(start - 1)) == group;
            for (int k = 0; k < count; k++) {
                Object cur = cleaned.get(start + k);
                int pos;
                if (count == 1 && !header) {
                    pos = POS_MIDDLE;
                } else if (k == 0 && !header) {
                    pos = POS_TOP;
                } else if (k == count - 1) {
                    pos = POS_BOTTOM;
                } else {
                    pos = POS_MIDDLE;
                }
                setPosInGroup(cur, pos);
                setIndexInGroup(cur, k + 1);
            }
        }
        return cleaned;
    }

    private static String enumName(Object item) {
        try {
            Object e = XposedCompat.callMethod(item, "getEnumType");
            return e == null ? null : ((Enum<?>) e).name();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int getUiType(Object item) {
        try {
            Object v = XposedCompat.callMethod(item, "getUiType");
            return v instanceof Integer ? (Integer) v : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static int getGroup(Object item) {
        try {
            Object v = XposedCompat.callMethod(item, "getGroup");
            return v instanceof Integer ? (Integer) v : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static void setPosInGroup(Object item, int pos) {
        try {
            XposedCompat.callMethod(item, "setPosInGroup", pos);
        } catch (Throwable ignored) {
        }
    }

    private static void setIndexInGroup(Object item, int index) {
        try {
            XposedCompat.callMethod(item, "setIndexInGroup", Integer.valueOf(index));
        } catch (Throwable ignored) {
        }
    }
}
