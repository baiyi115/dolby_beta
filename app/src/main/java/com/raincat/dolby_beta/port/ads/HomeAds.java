package com.raincat.dolby_beta.port.ads;

import com.raincat.dolby_beta.helper.DiagnosticsRegistry;
import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.port.Profile9581;
import com.raincat.dolby_beta.xposed.MethodHook;

import java.lang.reflect.Method;
import java.util.List;

final class HomeAds {
    private static final String BASE = "com.netease.cloudmusic.discovery.view.module.banner.";

    private HomeAds() {}

    static void install(ClassLoader loader) {
        Class<?> banner = PortKit.findClass(Profile9581.FEED_BANNER, loader);
        if (banner == null) return;
        Method id = PortKit.findMethod(banner, "getAdId", new Class<?>[0]);
        Method isAd = PortKit.findMethod(banner, "isAdBanner", new Class<?>[0]);
        if (id == null || id.getReturnType() != String.class || isAd == null
                || isAd.getReturnType() != boolean.class) return;
        HomeAdFilter.AdId reader = item -> banner.isInstance(item) && Boolean.TRUE.equals(isAd.invoke(item))
                ? (String) id.invoke(item) : null;
        installList(loader, "com.netease.cloudmusic.discovery.data.meta.block.BannerBlock", reader, "getBanners");
        installList(loader, BASE + "model.DiscoveryBannerItem", reader, "getBannerList");
        installList(loader, BASE + "v3.meta.DiscoveryBannerList", reader, "getBanners", "component1");
    }

    private static void installList(ClassLoader loader, String name, HomeAdFilter.AdId reader, String... methods) {
        Class<?> type = PortKit.findClass(name, loader);
        if (type == null) return;
        for (String method : methods) {
            Method getter = PortKit.findMethod(type, method, new Class<?>[0]);
            if (getter == null || getter.getReturnType() != List.class) continue;
            PortKit.install("首页轮播 " + method, getter, new MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    Object value = param.getResult();
                    if (!(value instanceof List) || !SettingHelper.getInstance().isAdEnabled(SettingHelper.ad_feed_key))
                        return;
                    List<?> source = (List<?>) value;
                    try {
                        List<?> kept = HomeAdFilter.filter(source, reader);
                        if (kept == source) return;
                        param.setResult(kept);
                        DiagnosticsRegistry.noteHomeRemoval("首页轮播", "有广告编号", source.size() - kept.size());
                    } catch (RuntimeException ignored) {
                        // A list being refreshed must not interrupt opening the home page.
                    }
                }
            });
        }
    }
}
