package com.raincat.dolby_beta.hook;
import com.raincat.dolby_beta.xposed.XposedCompat;
import com.raincat.dolby_beta.xposed.MethodHook;
import static com.raincat.dolby_beta.xposed.XposedCompat.*;

import android.content.Context;
import android.os.Bundle;

import com.raincat.dolby_beta.helper.ClassHelper;
import com.raincat.dolby_beta.helper.ExtraHelper;
import com.raincat.dolby_beta.helper.UserHelper;

public class UserProfileHook {
    public UserProfileHook(Context context) {

        Class<?> userProfileClass = findClassIfExists("com.netease.cloudmusic.meta.Profile", context.getClassLoader());
        if (userProfileClass != null) {
            findAndHookMethod(userProfileClass, "setNickname", String.class, new MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    super.afterHookedMethod(param);
                    String nickName = (String) param.args[0];
                    if (nickName == null || nickName.isEmpty() || "未登录".equals(nickName))
                        return;
                    if (!Boolean.TRUE.equals(XposedCompat.callMethod(param.thisObject, "isMe")))
                        return;
                    Object id = XposedCompat.callMethod(param.thisObject, "getUserId");
                    if (id instanceof Long && (Long) id > 0L && "-1".equals(ExtraHelper.getExtraDate(ExtraHelper.USER_ID)))
                        ExtraHelper.setExtraDate(ExtraHelper.USER_ID, id);
                }
            });
        }

        Class<?> mainActivityClass = findClassIfExists("com.netease.cloudmusic.activity.MainActivity", context.getClassLoader());
        if (mainActivityClass != null) {
            findAndHookMethod(mainActivityClass, "onResume", new MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    super.afterHookedMethod(param);
                    new Thread(() -> {
                        // MainActivity.onResume fires on every foreground switch, so keep this
                        // thread total: an escaping throwable here reaches the default uncaught
                        // handler and kills the host process.
                        try {
                            if (ExtraHelper.getExtraDate(ExtraHelper.COOKIE).equals("-1"))
                                ExtraHelper.setExtraDate(ExtraHelper.COOKIE, ClassHelper.Cookie.getCookie(context));
                            if (ExtraHelper.getExtraDate(ExtraHelper.USER_ID).equals("-1"))
                                UserHelper.getUserInfo();
                        } catch (Throwable t) {
                            XposedCompat.log("UserProfileHook cookie/user refresh failed");
                            XposedCompat.log(t);
                        }
                    }, "dolby-user-refresh").start();
                }
            });
        }

        Class<?> loginActivityClass = findClassIfExists("com.netease.cloudmusic.activity.LoginActivity", context.getClassLoader());
        if (loginActivityClass == null)
            loginActivityClass = findClassIfExists("com.netease.cloudmusic.module.login.LoginActivity", context.getClassLoader());
        if (loginActivityClass != null) {
            findAndHookMethod(loginActivityClass, "onCreate", Bundle.class, new MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    super.afterHookedMethod(param);
                    ExtraHelper.cleanUserData();
                }
            });
        }

        Class<?> playListClass = findClassIfExists("com.netease.cloudmusic.meta.PlayList", context.getClassLoader());
        if (playListClass != null) {
            findAndHookMethod(playListClass, "setSpecialType", int.class, new MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    super.afterHookedMethod(param);
                    if ((int) param.args[0] == 5 && ExtraHelper.getExtraDate(ExtraHelper.LOVE_PLAY_LIST).equals("-1"))
                        ExtraHelper.setExtraDate(ExtraHelper.LOVE_PLAY_LIST, XposedCompat.callMethod(param.thisObject, "getId"));
                }
            });
        }
    }
}
