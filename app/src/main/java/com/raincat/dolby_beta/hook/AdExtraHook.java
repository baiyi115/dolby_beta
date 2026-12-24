package com.raincat.dolby_beta.hook;
import com.raincat.dolby_beta.xposed.XposedCompat;
import com.raincat.dolby_beta.xposed.MethodHook;

import android.content.Context;

import com.raincat.dolby_beta.helper.ClassHelper;
import com.raincat.dolby_beta.helper.SettingHelper;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.List;

public class AdExtraHook {
    public AdExtraHook(Context context) {
        this(context, 0);
    }

    public AdExtraHook(Context context, int versionCode) {
        // On 9.x builds ad blocking is handled directly by port.ads.AdHooks; running the legacy
        // DexKit/ClassHelper.Ad scan here always misses and emits spurious ClassNotFound logs.
        if (versionCode >= 9000000)
            return;
        // Fallback path for ad objects; follow the ad sub-switches instead of the retired
        // ad_remove_key, otherwise it kept running after every sub-switch was turned off.
        if (SettingHelper.getInstance().isAnyAdEnabled()) {
            List<Method> methods = ClassHelper.Ad.getAdMethod(context);
            if (methods == null || methods.isEmpty()) {
                // Previously a silent no-op, which looks exactly like "ad removal does not work".
                XposedCompat.log("AdExtraHook: ad method not resolved, extra ad blocking inactive");
                return;
            }
            for (Method method : methods) {
                XposedCompat.hookMethod(method, new MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                        super.beforeHookedMethod(param);
                        for (int i = 0; i < param.args.length; i++) {
                            if (param.args[i] instanceof JSONObject) {
                                param.args[i] = new JSONObject();
                                return;
                            }
                        }
                    }
                });
            }
            XposedCompat.logInfo("AdExtraHook: extra ad methods hooked=" + methods.size());
        }
    }
}
