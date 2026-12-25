package com.raincat.dolby_beta.helper;

import android.os.Build;

import com.raincat.dolby_beta.BuildConfig;
import com.raincat.dolby_beta.port.Profile9581;
import com.raincat.dolby_beta.xposed.XposedCompat;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight, lock-minimal in-process diagnostics and runtime telemetry for the embedded
 * diagnostics dashboard. All hot-path counters use atomics so recording adds negligible overhead.
 */
public final class DiagnosticsRegistry {
    public static final String BUNDLED_NODE_VERSION = "v16.15.1";
    public static final String BUNDLED_UNM_VERSION = "v0.30.0 (f62bbfa)";
    private static final int MAX_TRACK_RECORDS = 24;

    public static final class TrackRecord {
        public final long timestampMs;
        public final String songId;
        public final String detail;

        public TrackRecord(long timestampMs, String songId, String detail) {
            this.timestampMs = timestampMs;
            this.songId = songId;
            this.detail = detail;
        }
    }

    private static volatile int hostVersionCode;
    private static volatile long hookInstallDurationMs;
    private static volatile boolean fastPathUsed;
    private static volatile boolean dexKitLoaded;
    private static volatile boolean classHelperScanned;

    private static volatile String proxyState = "未启动";
    private static volatile String proxyEndpoint = "127.0.0.1:23338";
    private static volatile long proxyPid = -1L;
    private static volatile long proxyStartTimeMs = 0L;
    private static final AtomicInteger proxyRestartCount = new AtomicInteger(0);

    private static final AtomicBoolean xeapiSynced = new AtomicBoolean(false);
    private static final AtomicLong xeapiLastSyncMs = new AtomicLong(0L);

    private static final AtomicInteger adsBlocked = new AtomicInteger(0);
    private static final AtomicInteger tracksUnblocked = new AtomicInteger(0);
    private static final AtomicInteger linksCleaned = new AtomicInteger(0);
    private static final AtomicInteger menuItemsCleaned = new AtomicInteger(0);
    private static final AtomicInteger sidebarItemsCleaned = new AtomicInteger(0);
    private static final AtomicInteger searchHintsBlocked = new AtomicInteger(0);

    private static final Deque<TrackRecord> recentTracks = new ArrayDeque<>(MAX_TRACK_RECORDS);

    private DiagnosticsRegistry() {
    }

    public static void recordStartup(int versionCode, long durationMs, boolean isFastPath) {
        hostVersionCode = versionCode;
        hookInstallDurationMs = durationMs;
        fastPathUsed = isFastPath;
    }

    public static void markDexKitLoaded() {
        dexKitLoaded = true;
    }

    public static void markClassHelperScanned() {
        classHelperScanned = true;
    }

    public static void setProxyState(String state, String endpoint, long pid) {
        proxyState = state == null ? "未知" : state;
        if (endpoint != null) {
            proxyEndpoint = endpoint;
        }
        proxyPid = pid;
        if ("运行中".equals(state)) {
            proxyStartTimeMs = System.currentTimeMillis();
        } else if ("已停止".equals(state) || "启动失败".equals(state)) {
            proxyStartTimeMs = 0L;
        }
    }

    public static void noteProxyRestart() {
        proxyRestartCount.incrementAndGet();
    }

    public static void noteXeapiSync(boolean synced) {
        xeapiSynced.set(synced);
        if (synced) {
            xeapiLastSyncMs.set(System.currentTimeMillis());
        }
    }

    // In-memory only. Never include song titles, account IDs or request URLs.
    private static final java.util.ArrayDeque<String> homeRemovals = new java.util.ArrayDeque<>();

    public static synchronized void noteHomeRemoval(String area, String reason, int count) {
        if (count <= 0) return;
        String entry = area + " · " + reason + " × " + count;
        if (entry.equals(homeRemovals.peekFirst())) return;
        if (homeRemovals.size() >= 8) homeRemovals.removeLast();
        homeRemovals.addFirst(entry);
    }

    public static synchronized String recentHomeRemovals() {
        if (homeRemovals.isEmpty()) return "本次启动后暂无隐藏记录";
        StringBuilder text = new StringBuilder();
        for (String entry : homeRemovals) {
            if (text.length() > 0) text.append('\n');
            text.append(entry);
        }
        return text.toString();
    }

    public static void noteAdBlocked() {
        adsBlocked.incrementAndGet();
    }

    public static void noteLinkCleaned() {
        linksCleaned.incrementAndGet();
    }

    public static void noteMenuItemsCleaned(int count) {
        if (count > 0) {
            menuItemsCleaned.addAndGet(count);
        }
    }

    public static void noteSidebarItemsCleaned(int count) {
        if (count > 0) {
            sidebarItemsCleaned.addAndGet(count);
        }
    }

    public static void noteSearchHintBlocked() {
        searchHintsBlocked.incrementAndGet();
    }

    public static void noteTrackUnblocked(String songId, String detail) {
        tracksUnblocked.incrementAndGet();
        synchronized (recentTracks) {
            if (recentTracks.size() >= MAX_TRACK_RECORDS) {
                recentTracks.removeLast();
            }
            recentTracks.addFirst(new TrackRecord(
                    System.currentTimeMillis(),
                    songId == null ? "?" : songId,
                    detail == null ? "" : detail));
        }
    }

    public static int getHostVersionCode() {
        return hostVersionCode;
    }

    public static long getHookInstallDurationMs() {
        return hookInstallDurationMs;
    }

    public static boolean isFastPathUsed() {
        return fastPathUsed;
    }

    public static boolean isDexKitLoaded() {
        return dexKitLoaded;
    }

    public static boolean isClassHelperScanned() {
        return classHelperScanned;
    }

    public static String getProxyState() {
        return proxyState;
    }

    public static String getProxyEndpoint() {
        return proxyEndpoint;
    }

    public static long getProxyPid() {
        return proxyPid;
    }

    public static long getProxyUptimeSeconds() {
        long start = proxyStartTimeMs;
        if (start <= 0L) {
            return 0L;
        }
        return Math.max(0L, (System.currentTimeMillis() - start) / 1000L);
    }

    public static int getProxyRestartCount() {
        return proxyRestartCount.get();
    }

    public static boolean isXeapiSynced() {
        return xeapiSynced.get();
    }

    public static long getXeapiLastSyncMs() {
        return xeapiLastSyncMs.get();
    }

    public static int getAdsBlocked() {
        return adsBlocked.get();
    }

    public static int getTracksUnblocked() {
        return tracksUnblocked.get();
    }

    public static int getLinksCleaned() {
        return linksCleaned.get();
    }

    public static int getMenuItemsCleaned() {
        return menuItemsCleaned.get();
    }

    public static int getSidebarItemsCleaned() {
        return sidebarItemsCleaned.get();
    }

    public static int getSearchHintsBlocked() {
        return searchHintsBlocked.get();
    }

    public static List<TrackRecord> getRecentTracks() {
        synchronized (recentTracks) {
            return new ArrayList<>(recentTracks);
        }
    }

    public static String formatTime(long ts) {
        if (ts <= 0L) {
            return "—";
        }
        return new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(ts));
    }

    /** Safe for copying: omit host addresses, user data, track history and exception messages. */
    public static String buildTextReport() {
        StringBuilder report = new StringBuilder("杜比大喇叭 β  ·  主进程\n");
        report.append("模块 ").append(BuildConfig.VERSION_NAME).append("  /  Android ").append(Build.VERSION.RELEASE);
        report.append("\n宿主版本  ").append(hostVersionCode == 0 ? "尚未记录" : hostVersionCode);
        report.append("\nHook 初始化  ").append(hostVersionCode == 0 ? "尚未记录" : hookInstallDurationMs + " ms");
        report.append("\n初始化路径  ").append(fastPathUsed ? "9.5.81 直接安装" : "常规或未启动");
        report.append("\nDexKit 桥  ").append(dexKitLoaded ? "已加载" : "未观察到加载");
        report.append("\n类列表扫描  ").append(classHelperScanned ? "已执行" : "未观察到扫描");
        report.append("\n安装成功  ").append(XposedCompat.getHookInstalledCount());
        report.append("   失败  ").append(XposedCompat.getHookFailureCount());
        report.append("\nPortKit 命中  ").append(com.raincat.dolby_beta.port.PortKit.getHitCount());
        report.append("\n广告与更新拦截  ").append(adsBlocked.get());
        report.append("\n侧栏过滤  ").append(sidebarItemsCleaned.get());
        report.append("   菜单过滤  ").append(menuItemsCleaned.get());
        report.append("\n热词拦截  ").append(searchHintsBlocked.get());
        report.append("   分享清理  ").append(linksCleaned.get());
        report.append("\n内置 Node.js  ").append(BUNDLED_NODE_VERSION);
        report.append("\n代理最近状态  ").append(proxyState);
        report.append("\n最近同步  ").append(formatTime(xeapiLastSyncMs.get()));
        return report.toString();
    }
}
