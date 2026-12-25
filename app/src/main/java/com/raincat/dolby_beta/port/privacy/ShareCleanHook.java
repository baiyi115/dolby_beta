package com.raincat.dolby_beta.port.privacy;

import android.content.ClipData;
import android.content.Intent;
import com.raincat.dolby_beta.helper.DiagnosticsRegistry;
import com.raincat.dolby_beta.helper.SettingHelper;
import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.port.Profile9581;
import com.raincat.dolby_beta.xposed.MethodHook;
import java.lang.reflect.Method;

final class ShareCleanHook {
    private ShareCleanHook() {}

    static void install(ClassLoader loader) {
        Class<?> info = PortKit.findClass(Profile9581.SHARE_INFO, loader);
        MethodHook getter = new MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                Object value = p.getResult();
                if (!(value instanceof String)) return;
                String clean = clean((String) value);
                if (clean != value) p.setResult(clean);
            }
        };
        // ShareInfo is a Kotlin data class. component1 is the title, not a URL.
        for (String name : new String[]{"getShareUrl", "getResourceUrl", "getShareAuthorUrl",
                "component2", "component3", "component4"}) {
            Method method = PortKit.findMethod(info, name, new Class<?>[0]);
            if (method != null && method.getReturnType() == String.class)
                PortKit.install("分享链接 " + name, method, getter);
        }
        PortKit.install("复制分享链接", PortKit.findMethod(ClipData.class, "newPlainText",
                CharSequence.class, CharSequence.class), new MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (p.args[1] instanceof String) p.args[1] = clean((String) p.args[1]);
            }
        });
        // The overload is chosen at the call site, even when the value is a String.
        MethodHook extraText = new MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (Intent.EXTRA_TEXT.equals(p.args[0]) && p.args[1] instanceof String)
                    p.args[1] = clean((String) p.args[1]);
            }
        };
        for (Class<?> type : new Class<?>[]{String.class, CharSequence.class}) {
            PortKit.install("系统分享 " + type.getSimpleName(),
                    PortKit.findMethod(Intent.class, "putExtra", String.class, type), extraText);
        }
    }

    private static String clean(String value) {
        if (value.indexOf('?') < 0 || !value.contains("163.")
                || !SettingHelper.getInstance().isPrivacyEnabled(SettingHelper.privacy_share_track_clean_key))
            return value;
        String out = ShareLinks.clean(value);
        if (out != value) DiagnosticsRegistry.noteLinkCleaned();
        return out;
    }
}
