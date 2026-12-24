package com.raincat.dolby_beta.hook;
import com.raincat.dolby_beta.xposed.MethodHook;
import com.raincat.dolby_beta.xposed.XposedCompat;
import static com.raincat.dolby_beta.xposed.XposedCompat.*;

import android.content.Context;
import android.content.Intent;

import com.raincat.dolby_beta.helper.ClassHelper;
import com.raincat.dolby_beta.helper.DexKitHelper;
import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.port.Profile9581;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;

import java.util.List;
import java.util.Set;

public class HideTabHook {

    public HideTabHook(Context context, int versionCode) {
        if (!SettingHelper.getInstance().isEnable(SettingHelper.beauty_tab_hide_key) || versionCode < 138)
            return;

        if (versionCode >= 9000000) {
            if (hookNavigationTabState(context, versionCode) || versionCode == Profile9581.VERSION_CODE)
                return;
        }

        List<Method> setTabItemMethods = ClassHelper.MainActivitySuperClass.getTabItemStringMethods(context);
        if (setTabItemMethods != null && setTabItemMethods.size() != 0) {
            for (final Method method : setTabItemMethods) {
                hookMethod(method, new MethodHook() {
                    @Override
                    protected void beforeHookedMethod(final MethodHookParam param) {
                        if (param.args[0] == null || ((String[]) param.args[0]).length < 2)
                            return;
                        String[] tabNames = (String[]) param.args[0];
                        String tabName = Arrays.toString(tabNames);
                        // Host CN builds render the tab titles in Chinese, other builds in
                        // English, so both spellings must be matched.
                        if ((tabName.contains("我的") && tabName.contains("发现")) || (tabName.contains("mine") &&
                                (tabName.contains("main") || tabName.contains("find")))) {
                            String[] strings = new String[2];
                            strings[0] = tabNames[0];
                            strings[1] = tabNames[1];
                            param.args[0] = strings;
                            XposedCompat.logInfo("HideTabHook: " + method.getName()
                                    + " titles " + tabName + " -> " + Arrays.toString(strings));
                        }
                    }
                });
            }
            XposedCompat.logInfo("HideTabHook: tab title methods installed, count=" + setTabItemMethods.size()
                    + ", superClass=" + ClassHelper.MainActivitySuperClass.getSuperClassName());

            Method viewPagerInitMethod = ClassHelper.MainActivitySuperClass.getViewPagerInitMethod(context);
            if (viewPagerInitMethod != null) {
                hookMethod(viewPagerInitMethod, new MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                        super.beforeHookedMethod(param);
                        Intent intent = (Intent) param.args[0];
                        intent.putExtra("SELECT_PAGE_INDEX", 0);
                    }
                });
            } else {
                XposedCompat.logError("HideTabHook: view pager init method not found");
            }
        } else {
            XposedCompat.logError("HideTabHook: tab title methods not found on MainActivity superclass");
        }

        if (versionCode >= 8000010 && versionCode < 9000000) {
            Class<?> bottomTabViewClass = ClassHelper.BottomTabView.getClazz(context);
            Method tabInitMethod = bottomTabViewClass == null ? null : ClassHelper.BottomTabView.getTabInitMethod(context);
            Method tabRefreshMethod = bottomTabViewClass == null ? null : ClassHelper.BottomTabView.getTabRefreshMethod(context);
            if (bottomTabViewClass != null && tabInitMethod != null) {
                findAndHookMethod(bottomTabViewClass, tabInitMethod.getName(), new MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                        super.afterHookedMethod(param);
                        param.setResult(pinnedTabCodes());
                    }
                });
            } else {
                XposedCompat.logError("HideTabHook: bottom tab init method not found");
            }
            if (bottomTabViewClass != null && tabRefreshMethod != null) {
                findAndHookMethod(bottomTabViewClass, tabRefreshMethod.getName(), List.class, new MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                        super.beforeHookedMethod(param);
                        param.args[0] = pinnedTabCodes();
                    }
                });
            } else {
                XposedCompat.logError("HideTabHook: bottom tab refresh method not found");
            }
        }
    }

    private static boolean hookNavigationTabState(Context context, int versionCode) {
        ClassLoader cl = context.getClassLoader();
        Method method = PortKit.findMethod(PortKit.findClass(Profile9581.MAIN_NAV_COMPANION, cl),
                "x", List.class, boolean.class);
        if (method == null && versionCode == Profile9581.VERSION_CODE) {
            method = PortKit.findMethod(PortKit.findClass("nh0.o$Companion", cl), "x", List.class, boolean.class);
        }
        if (method == null && versionCode != Profile9581.VERSION_CODE)
            method = findNavigationTabUpdateMethod(context);
        if (method == null) {
            XposedCompat.noteHookFailed("底栏", new NoSuchMethodException("navigation.x"));
            return false;
        }
        Set<String> keep = SettingHelper.parseCsvSet(SettingHelper.getInstance().getBottomTabsKeep());
        if (keep.size() < 2) return true;
        return PortKit.install("底栏", method, new MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.args[0] instanceof List)) return;
                List<?> tabs = (List<?>) param.args[0];
                List<?> selected = com.raincat.dolby_beta.port.ui.MenuSelection.tabs(tabs, keep,
                        tab -> callMethod(tab, "getTabCode"));
                if (selected != tabs) {
                    param.args[0] = selected;
                    PortKit.hit("底栏精简");
                }
            }
        });
    }

    private static Method findNavigationTabUpdateMethod(Context context) {
        for (String className : DexKitHelper.findMainNavigationViewModelCandidates(context)) {
            Class<?> clazz = findClassIfExists(className, context.getClassLoader());
            if (clazz == null)
                continue;

            List<Class<?>> searchClasses = new ArrayList<>();
            searchClasses.add(clazz);
            searchClasses.addAll(Arrays.asList(clazz.getDeclaredClasses()));
            for (Class<?> searchClass : searchClasses) {
                for (Method method : searchClass.getDeclaredMethods()) {
                    Class<?>[] types = method.getParameterTypes();
                    if (types.length == 2
                            && types[0] == List.class
                            && types[1] == boolean.class
                            && method.getReturnType() == void.class) {
                        return method;
                    }
                }
            }
        }
        return null;
    }

    /** Tab codes kept by the legacy tab-hiding path, preserving the configured order. */
    private static List<String> pinnedTabCodes() {
        String configured = SettingHelper.getInstance().getBottomTabsKeep();
        List<String> tabs = new ArrayList<>();
        if (configured != null) {
            for (String item : configured.split(",")) {
                String code = item.trim();
                if (!code.isEmpty() && !tabs.contains(code))
                    tabs.add(code);
            }
        }
        if (tabs.size() < 2) {
            tabs.clear();
            tabs.add("main");
            tabs.add("mine");
        }
        return tabs;
    }
}
