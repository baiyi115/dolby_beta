package com.raincat.dolby_beta;
import com.raincat.dolby_beta.xposed.XposedCompat;
import com.raincat.dolby_beta.xposed.MethodHook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Environment;

import com.raincat.dolby_beta.helper.AdCleanupHelper;
import com.raincat.dolby_beta.helper.ClassHelper;
import com.raincat.dolby_beta.helper.DiagnosticsRegistry;
import com.raincat.dolby_beta.helper.ExtraHelper;
import com.raincat.dolby_beta.helper.ProcessBroadcast;
import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.hook.AdAndUpdateHook;
import com.raincat.dolby_beta.hook.AdExtraHook;
import com.raincat.dolby_beta.hook.BlackHook;
import com.raincat.dolby_beta.hook.CdnHook;
import com.raincat.dolby_beta.hook.DownloadMD5Hook;
import com.raincat.dolby_beta.hook.EAPIHook;
import com.raincat.dolby_beta.hook.HideTabHook;
import com.raincat.dolby_beta.hook.ProxyHook;
import com.raincat.dolby_beta.hook.RnSettingEntryHook;
import com.raincat.dolby_beta.hook.SettingHook;
import com.raincat.dolby_beta.hook.UserProfileHook;
import com.raincat.dolby_beta.port.Profile9581;
import com.raincat.dolby_beta.port.ads.AdHooks;
import com.raincat.dolby_beta.port.privacy.PrivacyHooks;
import com.raincat.dolby_beta.port.ui.UiHooks;
import com.raincat.dolby_beta.utils.Tools;

import java.io.IOException;

public class Hook {
    private final static String PACKAGE_NAME = "com.netease.cloudmusic";

    private static void safeHook(String name, Runnable init) {
        try {
            init.run();
        } catch (Throwable t) {
            XposedCompat.noteHookFailed("init " + name, t);
        }
    }

    private static volatile boolean crashLoggerInstalled;

    public static void installCrashLogger() {
        // Called from both Hook and HookOther; without this guard each call wrapped the previous
        // handler and one crash produced several duplicated log entries.
        if (crashLoggerInstalled)
            return;
        crashLoggerInstalled = true;
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            XposedCompat.log("PROCESS UNCAUGHT EXCEPTION on thread " + thread.getName());
            XposedCompat.log(throwable);
            if (prev != null)
                prev.uncaughtException(thread, throwable);
        });
    }

    public volatile boolean playProcessInit = false;
    public volatile boolean mainProcessInit = false;

    /** Both processes may announce readiness repeatedly; the play process must install once. */
    private volatile boolean hookPlayProcessRequested = false;
    private volatile boolean playDeferredInstalled = false;

    private void maybeHookPlayProcess(Context context) {
        // Write our own flag before reading the other one: with both fields volatile, at least
        // one side observes the other's update and sends the handshake exactly once.
        if (!mainProcessInit || !playProcessInit || hookPlayProcessRequested)
            return;
        hookPlayProcessRequested = true;
        ProcessBroadcast.sendHookPlayProcess(context);
    }

    public Hook(ClassLoader classLoader) {
        XposedCompat.findAndHookMethod(XposedCompat.findClass("com.netease.cloudmusic.NeteaseMusicApplication", classLoader),
                "attachBaseContext", Context.class, new MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                        final Context context = (Context) param.thisObject;
                        final long hookStart = android.os.SystemClock.elapsedRealtime();
                        final int versionCode = context.getPackageManager().getPackageInfo(PACKAGE_NAME, 0).versionCode;

                        ExtraHelper.init(context);

                        SettingHelper.init(context);

                        // Runtime tracing switch: dropping this file keeps full debug logs available
                        // on a device build without rebuilding the module.
                        java.io.File debugFlag = new java.io.File(
                                context.getExternalFilesDir(null), "dolby_beta_debug");
                        if (debugFlag.exists()) {
                            XposedCompat.setDebug(true);
                            XposedCompat.logInfo("debug tracing enabled: " + debugFlag.getAbsolutePath());
                        }

                        final String processName = Tools.getCurrentProcessName(context);
                        XposedCompat.logInfo("attachBaseContext: process=" + processName
                                + " versionCode=" + versionCode
                                + " master=" + SettingHelper.getInstance().getSetting(SettingHelper.master_key));
                        if (!portProfileMatches(versionCode))
                            XposedCompat.logInfo("ported ad/UI/privacy hooks target versionCode "
                                    + Profile9581.VERSION_CODE + ", current " + versionCode + "; skipped");
                        if (processName.equals(PACKAGE_NAME)) {
                            installCrashLogger();

                            installAll(alwaysSpecs(context, versionCode));

                            if (!SettingHelper.getInstance().getSetting(SettingHelper.master_key)) {
                                DiagnosticsRegistry.recordStartup(versionCode, android.os.SystemClock.elapsedRealtime() - hookStart, false);
                                XposedCompat.logInfo("master switch off, hooks skipped");
                                return;
                            }
                            installAll(immediateSpecs(context, versionCode));
                            final boolean fastProfile = portProfileMatches(versionCode);
                            if (fastProfile) {
                                // 9.5.81 verified coordinates: install deferred hooks directly with
                                // zero ClassHelper DEX scan and zero DexKit native bridge load.
                                installAll(deferredSpecs(context, versionCode));
                                long elapsed = android.os.SystemClock.elapsedRealtime() - hookStart;
                                DiagnosticsRegistry.recordStartup(versionCode, elapsed, true);
                                XposedCompat.logInfo("main-process hooks ready (direct installation), elapsed="
                                        + elapsed + "ms");
                                XposedCompat.logSummary("main-process fast hooks");
                                mainProcessInit = true;
                                maybeHookPlayProcess(context);
                            } else {
                                XposedCompat.logInfo("main-process immediate hooks installed, elapsed="
                                        + (android.os.SystemClock.elapsedRealtime() - hookStart) + "ms");
                                XposedCompat.logSummary("main-process immediate hooks");
                                ClassHelper.getCacheClassList(context, versionCode, () -> {
                                    installAll(deferredSpecs(context, versionCode));
                                    DiagnosticsRegistry.recordStartup(versionCode,
                                            android.os.SystemClock.elapsedRealtime() - hookStart, false);

                                    XposedCompat.logInfo("main-process deferred hooks ready, elapsed="
                                            + (android.os.SystemClock.elapsedRealtime() - hookStart) + "ms");
                                    XposedCompat.logSummary("main-process deferred hooks");
                                    mainProcessInit = true;
                                    maybeHookPlayProcess(context);
                                });
                            }
                            ProcessBroadcast.registerReceiver(context, new BroadcastReceiver() {
                                @Override
                                public void onReceive(Context c, Intent intent) {
                                    String action = intent.getAction();
                                    if (ProcessBroadcast.PLAY_PROCESS_READY.equals(action)) {
                                        XposedCompat.logInfo("broadcast received: " + ProcessBroadcast.PLAY_PROCESS_READY);
                                        playProcessInit = true;
                                        maybeHookPlayProcess(context);
                                    } else if (ProcessBroadcast.SEND_NOTIFICATION.equals(action)) {
                                        XposedCompat.logInfo("notification requested: code=" + intent.getIntExtra("code", 0x10)
                                                + " title=" + intent.getStringExtra("title"));
                                        ProcessBroadcast.handleNotification(context, intent);
                                        XposedCompat.logInfo(intent.getStringExtra("title") + "：" + intent.getStringExtra("message"));
                                    }
                                }
                            }, ProcessBroadcast.mainProcessFilter());
                        } else if (processName.equals(PACKAGE_NAME + ":play") && SettingHelper.getInstance().getSetting(SettingHelper.master_key)) {
                            installCrashLogger();
                            XposedCompat.logInfo("play-process installing");

                            installAll(playSpecs(context, versionCode));
                            ProcessBroadcast.registerReceiver(context, new BroadcastReceiver() {
                                @Override
                                public void onReceive(Context c, Intent intent) {
                                    if (ProcessBroadcast.HOOK_PLAY_PROCESS.equals(intent.getAction())) {
                                        if (playDeferredInstalled)
                                            return;
                                        playDeferredInstalled = true;
                                        XposedCompat.logInfo("broadcast received: " + ProcessBroadcast.HOOK_PLAY_PROCESS);
                                        if (portProfileMatches(versionCode)) {
                                            installAll(playDeferredSpecs(context, versionCode));
                                            XposedCompat.logInfo("play-process deferred hooks ready (fast path)");
                                            XposedCompat.logSummary("play-process hooks");
                                        } else {
                                            ClassHelper.getCacheClassList(context, versionCode, () -> {
                                                installAll(playDeferredSpecs(context, versionCode));
                                                XposedCompat.logInfo("play-process immediate hooks ready before deferred hooks");
                                                XposedCompat.logSummary("play-process hooks");
                                            });
                                        }
                                    }
                                }
                            }, ProcessBroadcast.playProcessFilter());
                            XposedCompat.logInfo("play-process immediate hooks ready, init finish broadcast sent");
                            ProcessBroadcast.sendPlayProcessReady(context);
                        }
                    }
                });

        Class<?> tinkerClass = XposedCompat.findClassIfExists("com.tencent.tinker.loader.app.TinkerApplication", classLoader);
        if (tinkerClass != null)
            XposedCompat.hookAllConstructors(tinkerClass, new MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    super.beforeHookedMethod(param);
                    param.args[0] = 0;
                }
            });
    }

    // ------------------------------------------------------------------ hook registry

    /**
     * Registry row: a name for the log, an optional enable condition, and the factory. Adding a
     * hook is one row in the lists below instead of another branch in the install flow.
     */
    private static final class HookSpec {
        final String name;
        final Condition condition;
        final Runnable installer;

        HookSpec(String name, Condition condition, Runnable installer) {
            this.name = name;
            this.condition = condition;
            this.installer = installer;
        }
    }

    private interface Condition {
        boolean met();
    }

    private static void installAll(java.util.List<HookSpec> specs) {
        for (HookSpec spec : specs) {
            if (spec.condition != null && !spec.condition.met())
                continue;
            safeHook(spec.name, spec.installer);
        }
    }

    /**
     * The port package hard-codes 9.5.81 obfuscated class/method coordinates. On another build
     * those names can resolve to unrelated methods, so the ported hooks are installed only on the
     * verified version instead of silently hooking the wrong thing.
     */
    private static boolean portProfileMatches(int versionCode) {
        return versionCode == Profile9581.VERSION_CODE;
    }

    /** Entry points, installed before the master switch is consulted. */
    private java.util.List<HookSpec> alwaysSpecs(Context context, int versionCode) {
        return java.util.Arrays.asList(
                new HookSpec("SettingHook", null, () -> new SettingHook(context, versionCode)),
                new HookSpec("RnSettingEntryHook", null, () -> new RnSettingEntryHook(context)));
    }

    private java.util.List<HookSpec> immediateSpecs(Context context, int versionCode) {
        return java.util.Arrays.asList(
                new HookSpec("ProxyHook", null, () -> new ProxyHook(context, false)),
                new HookSpec("BlackHook",
                        () -> SettingHelper.getInstance().isEnable(SettingHelper.black_key),
                        () -> {
                            new BlackHook(context, versionCode);
                            try {
                                deleteAdAndTinker();
                            } catch (IOException e) {
                                XposedCompat.noteHookFailed("deleteAdAndTinker", e);
                            }
                        }),
                new HookSpec("AdAndUpdateHook", null, () -> new AdAndUpdateHook(context, versionCode)),
                new HookSpec("AdHooks",
                        () -> portProfileMatches(versionCode)
                                && SettingHelper.getInstance().isAnyAdEnabled(),
                        () -> AdHooks.install(context)),
                new HookSpec("UiHooks",
                        () -> portProfileMatches(versionCode)
                                && (SettingHelper.getInstance().getSetting(SettingHelper.ui_home_blocks_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.home_live_key)
                        || SettingHelper.getInstance().getSetting(SettingHelper.home_vip_key)
                        || SettingHelper.getInstance().getSetting(SettingHelper.ui_top_channels_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_update_dialog_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_startup_delay_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_hints_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_autoplay_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_player_hints_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_search_guide_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_lyrics_hint_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_community_live_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_sidebar_clean_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_search_hotword_clean_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_player_widget_clean_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.ui_player_menu_clean_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.beauty_tab_hide_key)),
                        () -> UiHooks.install(context)),
                new HookSpec("PrivacyHooks",
                        () -> portProfileMatches(versionCode)
                                && (SettingHelper.getInstance().getSetting(SettingHelper.pv_oaid_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.pv_log_tasks_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.pv_apm_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.pv_stats_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.pv_clipboard_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.pv_startup_blacklist_key)
                                || SettingHelper.getInstance().getSetting(SettingHelper.privacy_share_track_clean_key)),
                        () -> PrivacyHooks.install(context)));
    }

    /** Needs the decompiled class list, so it runs after ClassHelper's cache is ready. */
    private java.util.List<HookSpec> deferredSpecs(Context context, int versionCode) {
        return java.util.Arrays.asList(
                new HookSpec("UserProfileHook", null, () -> new UserProfileHook(context)),
                new HookSpec("EAPIHook", null, () -> new EAPIHook(context)),
                new HookSpec("DownloadMD5Hook", null, () -> new DownloadMD5Hook(context, versionCode)),
                new HookSpec("HideTabHook", null, () -> new HideTabHook(context, versionCode)),
                new HookSpec("CdnHook", null, () -> new CdnHook(context, versionCode)),
                new HookSpec("AdExtraHook", null, () -> new AdExtraHook(context, versionCode)));
    }

    private java.util.List<HookSpec> playSpecs(Context context, int versionCode) {
        return java.util.Arrays.asList(
                new HookSpec("play:ProxyHook", null, () -> new ProxyHook(context, true)),
                new HookSpec("play:AdHooks",
                        () -> portProfileMatches(versionCode)
                                && SettingHelper.getInstance().getSetting(SettingHelper.ad_audio_clip_key),
                        () -> AdHooks.installPlayProcess(context)));
    }

    private java.util.List<HookSpec> playDeferredSpecs(Context context, int versionCode) {
        return java.util.Arrays.asList(
                new HookSpec("play:EAPIHook", null, () -> new EAPIHook(context)),
                new HookSpec("play:CdnHook", null, () -> new CdnHook(context, versionCode)));
    }

    private void deleteAdAndTinker() throws IOException {
        AdCleanupHelper.deleteAdAndTinker(PACKAGE_NAME,
                Environment.getExternalStorageDirectory() + "/netease/cloudmusic/Ad",
                AdCleanupHelper.externalAdCache(PACKAGE_NAME));
    }
}
