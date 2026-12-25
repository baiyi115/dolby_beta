package com.raincat.dolby_beta.hook;
import com.raincat.dolby_beta.xposed.XposedCompat;
import com.raincat.dolby_beta.xposed.MethodHook;
import static com.raincat.dolby_beta.xposed.XposedCompat.*;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.raincat.dolby_beta.helper.ExtraHelper;
import com.raincat.dolby_beta.helper.ProcessBroadcast;
import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.utils.Tools;
import com.raincat.dolby_beta.view.BaseDialogInputItem;
import com.raincat.dolby_beta.view.BaseDialogItem;
import com.raincat.dolby_beta.view.InputRow;
import com.raincat.dolby_beta.view.ToggleRow;
import com.raincat.dolby_beta.view.ad.AdFilterView;
import com.raincat.dolby_beta.view.privacy.PrivacyTitleView;
import com.raincat.dolby_beta.view.privacy.PrivacyView;
import com.raincat.dolby_beta.view.ui.AdTitleView;
import com.raincat.dolby_beta.view.beauty.BeautyTabHideView;
import com.raincat.dolby_beta.view.beauty.BeautyTitleView;
import com.raincat.dolby_beta.view.proxy.*;
import com.raincat.dolby_beta.view.proxy.configuration.*;
import com.raincat.dolby_beta.view.setting.AboutView;
import com.raincat.dolby_beta.view.setting.BeautyView;
import com.raincat.dolby_beta.view.setting.BlackView;
import com.raincat.dolby_beta.view.setting.MasterView;
import com.raincat.dolby_beta.view.setting.ProxyView;
import com.raincat.dolby_beta.view.setting.ResetModuleView;
import com.raincat.dolby_beta.view.setting.TitleView;

import java.lang.reflect.Field;
import java.util.List;

public class SettingHook {
    private final String SettingActivity;
    private List<String> switchViewNames = new java.util.ArrayList<>();
    private TextView titleView, subView;
    private LinearLayout dialogRoot, dialogProxyRoot, dialogProxyConfigurationRoot, dialogBeautyRoot;
    private LinearLayout dialogAdRoot, dialogPrivacyRoot;
    private AlertDialog mainDialog, subDialog;

    private BroadcastReceiver broadcastReceiver;
    private Context broadcastReceiverContext;

    private static SettingHook instance;

    public static void showFromEntry(Context context) {
        if (instance == null) {
            XposedCompat.log("dolby_beta SettingHook instance not ready");
            return;
        }
        instance.registerBroadcastReceiver(context);
        instance.showSettingDialog(context);
    }

    static void releaseFromEntry(Context context) {
        if (instance != null)
            instance.unregisterBroadcastReceiverFor(context);
    }

    public SettingHook(Context context,int versionCode) {
        instance = this;

        SettingActivity = versionCode >= 8007000
                ? "com.netease.cloudmusic.music.biz.setting.activity.SettingActivity"
                : "com.netease.cloudmusic.activity.SettingActivity";
        Class<?> settingActivityClass = findClassIfExists(SettingActivity, context.getClassLoader());
        if (settingActivityClass == null) {
            XposedCompat.log("dolby_beta SettingHook: SettingActivity not found " + SettingActivity);
            return;
        }

        // Some Switch fields are never assigned on certain versions, so read every one.
        for (Field field : settingActivityClass.getDeclaredFields()) {
            if (field.getType().getName().contains("Switch"))
                switchViewNames.add(field.getName());
        }

        findAndHookMethod(settingActivityClass, "onCreate", Bundle.class, new MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                super.afterHookedMethod(param);
                try {
                    Context c = (Context) param.thisObject;

                    registerBroadcastReceiver(c);

                    initView(c);
                } catch (Throwable t) {
                    XposedCompat.log("dolby_beta SettingHook initView: " + android.util.Log.getStackTraceString(t));
                }
            }
        });

        findAndHookMethod(settingActivityClass, "onResume", new MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                super.afterHookedMethod(param);
                // Skip only when the row already belongs to *this* Activity. A leftover row from a
                // previous Activity must not block re-injection, or the entry disappears for good.
                if (titleView != null && titleView.getContext() == param.thisObject)
                    return;
                if (!param.thisObject.getClass().getName().equals(SettingActivity))
                    return;
                try {
                    initView((Context) param.thisObject);
                    XposedCompat.logInfo("dolby_beta SettingHook entry injected on onResume");
                } catch (Throwable t) {
                    XposedCompat.log("dolby_beta SettingHook onResume initView: " + android.util.Log.getStackTraceString(t));
                }
            }
        });

        findAndHookMethod(settingActivityClass, "onDestroy", new MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                super.beforeHookedMethod(param);
                if (mainDialog != null && mainDialog.getContext() == param.thisObject)
                    mainDialog.dismiss();
                if (subDialog != null && subDialog.getContext() == param.thisObject)
                    subDialog.dismiss();
                unregisterBroadcastReceiverFor((Context) param.thisObject);
                releaseViewsFor((Context) param.thisObject);
            }
        });
    }

    private void initView(final Context context) {
        TextView originalText = null;

        ViewGroup container = null;
        View styleRef = null;
        int rootId = context.getResources().getIdentifier("preferenceRoot", "id", context.getPackageName());
        if (rootId != 0 && context instanceof Activity) {
            Object root = ((Activity) context).findViewById(rootId);
            if (root instanceof ViewGroup)
                container = (ViewGroup) root;
        }
        if (container != null) {
            for (int i = 0; i < container.getChildCount(); i++) {
                View child = container.getChildAt(i);
                if (child instanceof ViewGroup && ((ViewGroup) child).getChildCount() > 0) {
                    // Prefer the second row's style when we are looking at the first child, but a
                    // single-row group made this index out of bounds and silently killed the entry.
                    ViewGroup group = (ViewGroup) child;
                    styleRef = group.getChildAt(i == 0 && group.getChildCount() > 1 ? 1 : 0);
                    break;
                }
            }
        } else {
            View switchCompat = null;
            for (String name : switchViewNames) {
                Object v = XposedCompat.getObjectField(context, name);
                if (v instanceof View) {
                    switchCompat = (View) v;
                    break;
                }
            }
            if (switchCompat == null) {
                XposedCompat.log("dolby_beta SettingHook: no injection point found");
                return;
            }
            ViewGroup parent = (ViewGroup) switchCompat.getParent();
            container = (ViewGroup) parent.getParent();
            styleRef = parent;
        }

        LinearLayout linearLayout = new LinearLayout(context);
        if (styleRef != null) {
            linearLayout.setBackground(styleRef.getBackground());
            linearLayout.setLayoutParams(styleRef.getLayoutParams());
        } else {
            linearLayout.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        linearLayout.setGravity(Gravity.CENTER_VERTICAL);
        linearLayout.setOrientation(LinearLayout.HORIZONTAL);
        container.addView(linearLayout, 0);

        titleView = new TextView(context);
        linearLayout.addView(titleView);
        subView = new TextView(context);
        linearLayout.addView(subView);
        refresh();
        start:
        for (int i = 0; i < container.getChildCount(); i++) {
            if (container.getChildAt(i) instanceof TextView) {
                originalText = (TextView) container.getChildAt(i);
                break;
            } else if (container.getChildAt(i) instanceof ViewGroup) {
                for (int j = 0; j < ((ViewGroup) container.getChildAt(i)).getChildCount(); j++) {
                    if (((ViewGroup) container.getChildAt(i)).getChildAt(j) instanceof TextView) {
                        originalText = (TextView) ((ViewGroup) container.getChildAt(i)).getChildAt(j);
                        break start;
                    }
                }
            }
        }

        if (originalText != null) {
            titleView.setTextColor(originalText.getTextColors());
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, originalText.getTextSize());
            titleView.setPadding(originalText.getPaddingLeft() == 0 ? Tools.dp2px(context, 10) : originalText.getPaddingLeft(), 0, 0, 0);
            subView.setTextColor(originalText.getTextColors());
            subView.setTextSize(TypedValue.COMPLEX_UNIT_PX, (int) (originalText.getTextSize() / 3.0 * 2.0));
        }

        linearLayout.setOnClickListener(view -> showSettingDialog(context));
        XposedCompat.logInfo("dolby_beta SettingHook entry injected into " + container.getClass().getName());
    }

    @SuppressLint("SetTextI18n")
    private void refresh() {

        if (titleView == null || subView == null)
            return;
        titleView.setText("杜比大喇叭β");
        if (ExtraHelper.getExtraDate(ExtraHelper.USER_ID).equals("-1")) {
            subView.setText("（USERID获取失败）");
        } else if (!SettingHelper.getInstance().getSetting(SettingHelper.master_key))
            subView.setText("（已关闭）");
        else if (ExtraHelper.getExtraDate(ExtraHelper.SCRIPT_STATUS).equals("1"))
            subView.setText("（UnblockNeteaseMusic正在运行）");
        else
            subView.setText("（UnblockNeteaseMusic停止运行）");
    }

    private void registerBroadcastReceiver(final Context context) {
        if (isReceiverUsable(context))
            return;
        if (broadcastReceiver != null && isRegisteredContextInactive())
            unregisterBroadcastReceiverFor(broadcastReceiverContext);
        if (broadcastReceiver != null)
            return;

        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(SettingHelper.refresh_setting);
        intentFilter.addAction(SettingHelper.proxy_setting);
        intentFilter.addAction(SettingHelper.beauty_setting);
        intentFilter.addAction(SettingHelper.proxy_configuration_setting);
        intentFilter.addAction(SettingHelper.ad_filter_setting);
        intentFilter.addAction(SettingHelper.privacy_setting);
        broadcastReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                try {
                    String action = intent == null ? null : intent.getAction();
                    if (SettingHelper.refresh_setting.equals(action)) {
                        if (dialogRoot == null)
                            return;
                        for (int i = 0; i < dialogRoot.getChildCount(); i++) {
                            if (dialogRoot.getChildAt(i) instanceof BaseDialogItem)
                                ((BaseDialogItem) dialogRoot.getChildAt(i)).refresh();
                        }
                        if (dialogProxyRoot != null)
                            for (int i = 0; i < dialogProxyRoot.getChildCount(); i++) {
                                if (dialogProxyRoot.getChildAt(i) instanceof BaseDialogItem)
                                    ((BaseDialogItem) dialogProxyRoot.getChildAt(i)).refresh();
                                else if (dialogProxyRoot.getChildAt(i) instanceof BaseDialogInputItem)
                                    ((BaseDialogInputItem) dialogProxyRoot.getChildAt(i)).refresh();
                            }
                        if (dialogProxyConfigurationRoot != null)
                            for (int i = 0; i < dialogProxyConfigurationRoot.getChildCount(); i++) {
                                if (dialogProxyConfigurationRoot.getChildAt(i) instanceof BaseDialogItem)
                                    ((BaseDialogItem) dialogProxyConfigurationRoot.getChildAt(i)).refresh();
                                else if (dialogProxyConfigurationRoot.getChildAt(i) instanceof BaseDialogInputItem)
                                    ((BaseDialogInputItem) dialogProxyConfigurationRoot.getChildAt(i)).refresh();
                            }
                        if (dialogBeautyRoot != null)
                            for (int i = 0; i < dialogBeautyRoot.getChildCount(); i++) {
                                if (dialogBeautyRoot.getChildAt(i) instanceof BaseDialogItem)
                                    ((BaseDialogItem) dialogBeautyRoot.getChildAt(i)).refresh();
                                else if (dialogBeautyRoot.getChildAt(i) instanceof BaseDialogInputItem)
                                    ((BaseDialogInputItem) dialogBeautyRoot.getChildAt(i)).refresh();
                            }
                        if (dialogAdRoot != null)
                            for (int i = 0; i < dialogAdRoot.getChildCount(); i++) {
                                if (dialogAdRoot.getChildAt(i) instanceof BaseDialogItem)
                                    ((BaseDialogItem) dialogAdRoot.getChildAt(i)).refresh();
                            }
                        if (dialogPrivacyRoot != null)
                            for (int i = 0; i < dialogPrivacyRoot.getChildCount(); i++) {
                                if (dialogPrivacyRoot.getChildAt(i) instanceof BaseDialogItem)
                                    ((BaseDialogItem) dialogPrivacyRoot.getChildAt(i)).refresh();
                            }
                    } else if (SettingHelper.proxy_setting.equals(action)) {
                        showProxyDialog(context);
                    } else if (SettingHelper.beauty_setting.equals(action)) {
                        showBeautyDialog(context);
                    } else if (SettingHelper.ad_filter_setting.equals(action)) {
                        showAdDialog(context);
                    } else if (SettingHelper.privacy_setting.equals(action)) {
                        showPrivacyDialog(context);
                    } else if (SettingHelper.proxy_configuration_setting.equals(action)) {
                        showProxyConfigurationDialog(context);
                    }
                } catch (Throwable t) {
                    XposedCompat.log("dolby_beta SettingHook refresh broadcast failed");
                    XposedCompat.log(t);
                }
            }
        };
        broadcastReceiverContext = context;
        // The settings rows send these actions from inside this app; the receiver does not need
        // to be addressable by other packages.
        ProcessBroadcast.registerReceiver(context, broadcastReceiver, intentFilter);
    }

    private boolean isReceiverUsable(Context context) {
        return broadcastReceiver != null && broadcastReceiverContext == context;
    }

    private boolean isRegisteredContextInactive() {
        if (!(broadcastReceiverContext instanceof Activity))
            return false;
        Activity activity = (Activity) broadcastReceiverContext;
        return activity.isFinishing() || activity.isDestroyed();
    }

    private void unregisterBroadcastReceiverFor(Context context) {
        if (broadcastReceiver == null)
            return;
        if (context != null && broadcastReceiverContext != context)
            return;
        try {
            if (broadcastReceiverContext != null)
                broadcastReceiverContext.unregisterReceiver(broadcastReceiver);
        } catch (Throwable t) {
            XposedCompat.log("dolby_beta SettingHook unregisterReceiver: " + android.util.Log.getStackTraceString(t));
        }
        broadcastReceiver = null;
        broadcastReceiverContext = null;
    }

    /** Rows are appended in argument order; dependency wiring stays with each view's construction. */
    private static void addRows(LinearLayout root, View... rows) {
        for (View row : rows)
            root.addView(row);
    }

    /** Sub-pages share the same two buttons: save only, or save and restart the host app. */
    private void showSubPageDialog(Context context, View content) {
        dismissSubPages();
        ScrollView scrollView = new ScrollView(context);
        scrollView.setOverScrollMode(ScrollView.OVER_SCROLL_NEVER);
        scrollView.addView(content);
        subDialog = new AlertDialog.Builder(context)
                .setView(scrollView)
                .setCancelable(true)
                .setPositiveButton("仅保存", (dialogInterface, i) -> refresh())
                .setNegativeButton("保存并重启", (dialogInterface, i) -> restartApplication(context))
                .create();
        subDialog.setOnDismissListener(d -> subDialog = null);
        subDialog.show();
    }

    /** Only one sub-page may be open at a time; leaving it mounted leaks the Activity. */
    private void dismissSubPages() {
        if (subDialog != null) {
            subDialog.dismiss();
            subDialog = null;
        }
    }

    private void showSettingDialog(final Context context) {
        dismissSubPages();
        dialogRoot = new LinearLayout(context);
        dialogRoot.setOrientation(LinearLayout.VERTICAL);
        ScrollView scrollView = new ScrollView(context);
        scrollView.setOverScrollMode(ScrollView.OVER_SCROLL_NEVER);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.addView(dialogRoot);

        MasterView masterView = new MasterView(context);
        BlackView blackView = new BlackView(context);
        blackView.setBaseOnView(masterView);
        ProxyView proxyView = new ProxyView(context);
        proxyView.setBaseOnView(masterView);
        BeautyView beautyView = new BeautyView(context);
        beautyView.setBaseOnView(masterView);
        AdFilterView adFilterView = new AdFilterView(context);
        adFilterView.setBaseOnView(masterView);
        PrivacyView privacyView = new PrivacyView(context);
        privacyView.setBaseOnView(masterView);

        addRows(dialogRoot,
                new TitleView(context),
                masterView,
                blackView,
                proxyView,
                beautyView,
                adFilterView,
                privacyView,
                new ResetModuleView(context),
                new AboutView(context));

        mainDialog = new AlertDialog.Builder(context)
                .setView(scrollView)
                .setCancelable(false)
                .setPositiveButton("确定", (dialogInterface, i) -> refresh())
                .setNegativeButton("重启网易云", (dialogInterface, i) -> restartApplication(context))
                .create();
        mainDialog.setOnDismissListener(d -> {
            mainDialog = null;
            dismissSubPages();
        });
        mainDialog.show();
    }

    private void showProxyDialog(final Context context) {
        dialogProxyRoot = new LinearLayout(context);
        dialogProxyRoot.setOrientation(LinearLayout.VERTICAL);
        ProxyMasterView proxyMasterView = new ProxyMasterView(context);
        ProxyCoverView proxyCoverView = new ProxyCoverView(context);
        proxyCoverView.setBaseOnView(proxyMasterView);
        ProxyServerView proxyServerView = new ProxyServerView(context);
        proxyServerView.setBaseOnView(proxyMasterView);
        ProxyPriorityView proxyPriorityView = new ProxyPriorityView(context);
        proxyPriorityView.setBaseOnView(proxyMasterView);
        ProxyFlacView proxyFlacView = new ProxyFlacView(context);
        proxyFlacView.setBaseOnView(proxyMasterView);
        ProxyConfigurationView proxyConfigurationView = new ProxyConfigurationView(context);
        proxyConfigurationView.setBaseOnView(proxyMasterView);

        addRows(dialogProxyRoot,
                new ProxyTitleView(context),
                proxyMasterView,
                proxyCoverView,
                proxyServerView,
                proxyPriorityView,
                proxyFlacView,
                proxyConfigurationView);

        showSubPageDialog(context, dialogProxyRoot);
    }

    private void showProxyConfigurationDialog(final Context context) {
        // Separate field from dialogProxyRoot on purpose: both were assigned to the same field, so
        // whichever dialog opened last stole the refresh broadcast from the other one.
        dialogProxyConfigurationRoot = new LinearLayout(context);
        dialogProxyConfigurationRoot.setOrientation(LinearLayout.VERTICAL);
        addRows(dialogProxyConfigurationRoot,
                new ProxyConfigurationTitleView(context),
                new ProxyHttpView(context),
                new ProxyPortView(context),
                new ProxyOriginalView(context),
                new ProxyQqView(context),
                // ScriptHelper reads these provider credentials when starting the local proxy.
                new ProxyMiguView(context),
                new ToggleRow(context, SettingHelper.unm_follow_source_order_title,
                        SettingHelper.unm_follow_source_order_sub, SettingHelper.unm_follow_source_order_key),
                new ToggleRow(context, SettingHelper.unm_select_max_br_title,
                        SettingHelper.unm_select_max_br_sub, SettingHelper.unm_select_max_br_key),
                new ToggleRow(context, SettingHelper.unm_search_album_title,
                        SettingHelper.unm_search_album_sub, SettingHelper.unm_search_album_key),
                new ToggleRow(context, "启用自定义最低码率",
                        "开启后使用下面填写的 bps 值", SettingHelper.unm_min_br_enabled_key),
                new InputRow(context, "自定义最低码率（bps）",
                        SettingHelper.unm_min_br_key, SettingHelper.unm_min_br_default),
                new InputRow(context, SettingHelper.joox_cookie_title,
                        SettingHelper.joox_cookie_key, SettingHelper.joox_cookie_default),
                new InputRow(context, SettingHelper.youtube_key_title,
                        SettingHelper.youtube_key_key, SettingHelper.youtube_key_default),
                new ToggleRow(context, SettingHelper.unm_proxy_toast_title,
                        SettingHelper.unm_proxy_toast_sub, SettingHelper.unm_proxy_toast_key),
                new ToggleRow(context, SettingHelper.unm_auto_restart_title,
                        SettingHelper.unm_auto_restart_sub, SettingHelper.unm_auto_restart_key));
        showSubPageDialog(context, dialogProxyConfigurationRoot);
    }

    /** Drops rows and dialogs that belong to a destroyed Activity so nothing keeps it alive. */
    private void releaseViewsFor(Context context) {
        if (titleView != null && titleView.getContext() == context) {
            titleView = null;
            subView = null;
        }
        if (dialogRoot != null && dialogRoot.getContext() == context)
            dialogRoot = null;
        if (dialogProxyRoot != null && dialogProxyRoot.getContext() == context)
            dialogProxyRoot = null;
        if (dialogProxyConfigurationRoot != null && dialogProxyConfigurationRoot.getContext() == context)
            dialogProxyConfigurationRoot = null;
        if (dialogBeautyRoot != null && dialogBeautyRoot.getContext() == context)
            dialogBeautyRoot = null;
        if (dialogAdRoot != null && dialogAdRoot.getContext() == context)
            dialogAdRoot = null;
        if (dialogPrivacyRoot != null && dialogPrivacyRoot.getContext() == context)
            dialogPrivacyRoot = null;
    }

    private void showBeautyDialog(final Context context) {
        dialogBeautyRoot = new LinearLayout(context);
        dialogBeautyRoot.setOrientation(LinearLayout.VERTICAL);
        addRows(dialogBeautyRoot,
                new BeautyTitleView(context),
                new BeautyTabHideView(context),
                // UI 精简（移植自 cloudmusictool），追加在原有美化项之后
                new ToggleRow(context, SettingHelper.ui_update_dialog_title,
                        SettingHelper.ui_update_dialog_sub, SettingHelper.ui_update_dialog_key),
                new ToggleRow(context, SettingHelper.ui_startup_delay_title,
                        SettingHelper.ui_startup_delay_sub, SettingHelper.ui_startup_delay_key),
                new ToggleRow(context, SettingHelper.ui_home_blocks_title,
                        SettingHelper.ui_home_blocks_sub, SettingHelper.ui_home_blocks_key),
                new InputRow(context, SettingHelper.ui_home_blocks_filter_title,
                        SettingHelper.ui_home_blocks_filter_key,
                        SettingHelper.ui_home_blocks_filter_default),
                new ToggleRow(context, SettingHelper.ui_top_channels_title,
                        SettingHelper.ui_top_channels_sub, SettingHelper.ui_top_channels_key),
                new InputRow(context, SettingHelper.ui_top_channels_keep_title,
                        SettingHelper.ui_top_channels_keep_key,
                        SettingHelper.ui_top_channels_keep_default),
                new InputRow(context, SettingHelper.ui_bottom_tabs_keep_title,
                        SettingHelper.ui_bottom_tabs_keep_key,
                        SettingHelper.ui_bottom_tabs_keep_default),
                new ToggleRow(context, SettingHelper.ui_sidebar_clean_title,
                        SettingHelper.ui_sidebar_clean_sub, SettingHelper.ui_sidebar_clean_key),
                new InputRow(context, SettingHelper.ui_sidebar_hide_preset_title,
                        SettingHelper.ui_sidebar_hide_preset_key,
                        SettingHelper.ui_sidebar_hide_preset_default),
                new ToggleRow(context, SettingHelper.ui_hints_title,
                        SettingHelper.ui_hints_sub, SettingHelper.ui_hints_key),
                new ToggleRow(context, SettingHelper.ui_autoplay_title,
                        SettingHelper.ui_autoplay_sub, SettingHelper.ui_autoplay_key),
                new ToggleRow(context, SettingHelper.ui_player_hints_title,
                        SettingHelper.ui_player_hints_sub, SettingHelper.ui_player_hints_key),
                new ToggleRow(context, SettingHelper.ui_search_hotword_clean_title,
                        SettingHelper.ui_search_hotword_clean_sub, SettingHelper.ui_search_hotword_clean_key),
                new ToggleRow(context, SettingHelper.ui_player_widget_clean_title,
                        SettingHelper.ui_player_widget_clean_sub, SettingHelper.ui_player_widget_clean_key),
                new ToggleRow(context, SettingHelper.ui_player_menu_clean_title,
                        SettingHelper.ui_player_menu_clean_sub, SettingHelper.ui_player_menu_clean_key),
                new InputRow(context, SettingHelper.ui_player_menu_filter_title,
                        SettingHelper.ui_player_menu_filter_key,
                        SettingHelper.ui_player_menu_filter_default),
                new ToggleRow(context, SettingHelper.ui_lyrics_hint_title,
                        SettingHelper.ui_lyrics_hint_sub, SettingHelper.ui_lyrics_hint_key),
                new ToggleRow(context, SettingHelper.ui_community_live_title,
                        SettingHelper.ui_community_live_sub, SettingHelper.ui_community_live_key));
        showSubPageDialog(context, dialogBeautyRoot);
    }

    /** 广告净化子页（独立开关，不受 black_key 影响）。 */
    private void showAdDialog(final Context context) {
        dialogAdRoot = new LinearLayout(context);
        dialogAdRoot.setOrientation(LinearLayout.VERTICAL);
        addRows(dialogAdRoot,
                new AdTitleView(context),
                new ToggleRow(context, SettingHelper.ad_splash_title,
                        SettingHelper.ad_splash_sub, SettingHelper.ad_splash_key),
                new ToggleRow(context, SettingHelper.ad_launch_dialog_title,
                        SettingHelper.ad_launch_dialog_sub, SettingHelper.ad_launch_dialog_key),
                new ToggleRow(context, SettingHelper.ad_report_title,
                        SettingHelper.ad_report_sub, SettingHelper.ad_report_key),
                new ToggleRow(context, SettingHelper.ad_search_title,
                        SettingHelper.ad_search_sub, SettingHelper.ad_search_key),
                new ToggleRow(context, SettingHelper.ad_preload_title,
                        SettingHelper.ad_preload_sub, SettingHelper.ad_preload_key),
                new ToggleRow(context, SettingHelper.ad_feed_title,
                        SettingHelper.ad_feed_sub, SettingHelper.ad_feed_key),
                new ToggleRow(context, "隐藏首页直播推荐", "只隐藏独立直播栏，重启生效", SettingHelper.home_live_key),
                new ToggleRow(context, "隐藏首页会员推荐", "保留普通歌单和歌曲，重启生效", SettingHelper.home_vip_key),
                new ToggleRow(context, SettingHelper.ad_comment_title,
                        SettingHelper.ad_comment_sub, SettingHelper.ad_comment_key),
                new ToggleRow(context, SettingHelper.ad_player_title,
                        SettingHelper.ad_player_sub, SettingHelper.ad_player_key),
                new ToggleRow(context, SettingHelper.ad_audio_clip_title,
                        SettingHelper.ad_audio_clip_sub, SettingHelper.ad_audio_clip_key),
                new ToggleRow(context, SettingHelper.ad_motivation_title,
                        SettingHelper.ad_motivation_sub, SettingHelper.ad_motivation_key));
        android.widget.TextView history = new android.widget.TextView(context);
        history.setText("最近隐藏的首页内容（本次启动）\n"
                + com.raincat.dolby_beta.helper.DiagnosticsRegistry.recentHomeRemovals());
        history.setPadding(32, 20, 32, 32);
        dialogAdRoot.addView(history);
        showSubPageDialog(context, dialogAdRoot);
    }

    /** 隐私保护子页；每项使用独立的默认值。 */
    private void showPrivacyDialog(final Context context) {
        dialogPrivacyRoot = new LinearLayout(context);
        dialogPrivacyRoot.setOrientation(LinearLayout.VERTICAL);
        addRows(dialogPrivacyRoot,
                new PrivacyTitleView(context),
                new ToggleRow(context, SettingHelper.pv_oaid_title,
                        SettingHelper.pv_oaid_sub, SettingHelper.pv_oaid_key),
                new ToggleRow(context, SettingHelper.pv_log_tasks_title,
                        SettingHelper.pv_log_tasks_sub, SettingHelper.pv_log_tasks_key),
                new ToggleRow(context, SettingHelper.pv_apm_title,
                        SettingHelper.pv_apm_sub, SettingHelper.pv_apm_key),
                new ToggleRow(context, SettingHelper.pv_stats_title,
                        SettingHelper.pv_stats_sub, SettingHelper.pv_stats_key),
                new ToggleRow(context, SettingHelper.pv_clipboard_title,
                        SettingHelper.pv_clipboard_sub, SettingHelper.pv_clipboard_key),
                new ToggleRow(context, SettingHelper.pv_startup_blacklist_title,
                        SettingHelper.pv_startup_blacklist_sub, SettingHelper.pv_startup_blacklist_key),
                new ToggleRow(context, SettingHelper.privacy_share_track_clean_title,
                        SettingHelper.privacy_share_track_clean_sub,
                        SettingHelper.privacy_share_track_clean_key));
        showSubPageDialog(context, dialogPrivacyRoot);
    }

    private void restartApplication(Context context) {
        ExtraHelper.setExtraDate(ExtraHelper.SCRIPT_STATUS, "0");
        ActivityManager activityManager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningAppProcessInfo> runningAppProcessInfoListist = activityManager.getRunningAppProcesses();
        for (ActivityManager.RunningAppProcessInfo runningAppProcessInfo : runningAppProcessInfoListist) {
            if (runningAppProcessInfo.processName.contains(":play")) {
                android.os.Process.killProcess(runningAppProcessInfo.pid);
                break;
            }
        }
        final Intent intent = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(intent);
            android.os.Process.killProcess(android.os.Process.myPid());
        }
    }
}
