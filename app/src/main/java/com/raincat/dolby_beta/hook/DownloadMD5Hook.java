package com.raincat.dolby_beta.hook;
import com.raincat.dolby_beta.xposed.XposedCompat;
import com.raincat.dolby_beta.xposed.MethodHook;
import static com.raincat.dolby_beta.xposed.XposedCompat.*;

import android.content.Context;

import com.raincat.dolby_beta.helper.ClassHelper;
import com.raincat.dolby_beta.port.PortKit;
import com.raincat.dolby_beta.port.Profile9581;

import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.Locale;

public class DownloadMD5Hook {
    public DownloadMD5Hook(Context context) {
        this(context, 0);
    }

    public DownloadMD5Hook(Context context, int versionCode) {
        if (versionCode >= 9000000) {
            if (hookDownloadEntity(context))
                return;
        }

        Method checkMd5 = ClassHelper.DownloadTransfer.getCheckMd5Method(context);
        if (checkMd5 != null) {
            hookMethod(checkMd5, new MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    final Object[] array = (Object[]) param.args[3];
                    String path = param.args[0].toString();
                    array[5] = fileToMD5(path);
                    param.args[3] = array;
                }
            });
        }

        Method checkStatus = ClassHelper.DownloadTransfer.getCheckDownloadStatusMethod(context);
        if (checkStatus != null) {
            hookMethod(checkStatus, new MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Method[] methods = param.args[0].getClass().getDeclaredMethods();
                    for (Method m : methods) {
                        if (m.getReturnType() == long.class) {
                            long length = (long) XposedCompat.callMethod(param.args[0], m.getName());
                            param.setResult(length);
                            break;
                        }
                    }
                }
            });
        }
    }

    /**
     * NetEase 9.x validates downloaded files inside {@code o32.a#convert} (returned by
     * {@code DownloadEntity#getConverter()}) against {@code DownloadEntity.md5} and
     * {@code DownloadEntity.totalFileLength}. Clearing both on audio downloads bypasses the
     * mismatch error for proxy-substituted tracks without affecting APK/zip/resource downloads.
     */
    private static boolean hookDownloadEntity(Context context) {
        Class<?> entityClass = findClassIfExists(Profile9581.DOWNLOAD_ENTITY, context.getClassLoader());
        if (entityClass == null)
            return false;
        Method getConverter = PortKit.findMethod(entityClass, "getConverter");
        if (getConverter == null)
            return false;
        final Field md5Field = findField(entityClass, "md5");
        final Field totalLenField = findField(entityClass, "totalFileLength");
        final Field needUnZipField = findField(entityClass, "needUnZip");
        final Field mimeTypeField = findField(entityClass, "mimeType");
        final Field destNameField = findField(entityClass, "destFileName");
        if (md5Field == null && totalLenField == null)
            return false;
        hookMethod(getConverter, new MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                Object entity = param.thisObject;
                if (entity == null || !isAudioDownload(entity, needUnZipField, mimeTypeField, destNameField))
                    return;
                try {
                    if (md5Field != null)
                        md5Field.set(entity, "");
                    if (totalLenField != null)
                        totalLenField.setLong(entity, 0L);
                } catch (Throwable ignored) {
                }
            }
        });
        XposedCompat.logInfo("DownloadMD5Hook: hooked DownloadEntity#getConverter");
        return true;
    }

    private static Field findField(Class<?> clazz, String name) {
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static boolean isAudioDownload(Object entity, Field needUnZipField,
                                           Field mimeTypeField, Field destNameField) {
        try {
            if (needUnZipField != null && needUnZipField.getBoolean(entity))
                return false;
        } catch (Throwable ignored) {
        }
        try {
            Object mime = mimeTypeField == null ? null : mimeTypeField.get(entity);
            if (mime != null) {
                String mimeStr = mime.toString().toUpperCase(Locale.US);
                if (mimeStr.contains("AUDIO") || mimeStr.contains("MUSIC")
                        || mimeStr.contains("MP3") || mimeStr.contains("FLAC")
                        || mimeStr.contains("M4A") || mimeStr.contains("OGG")
                        || mimeStr.contains("WAV") || mimeStr.contains("AAC")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Object dest = destNameField == null ? null : destNameField.get(entity);
            if (dest instanceof String) {
                String lower = ((String) dest).toLowerCase(Locale.US);
                if (lower.endsWith(".mp3") || lower.endsWith(".flac") || lower.endsWith(".m4a")
                        || lower.endsWith(".aac") || lower.endsWith(".ogg") || lower.endsWith(".wav")
                        || lower.endsWith(".ncm") || lower.endsWith(".uc") || lower.endsWith(".uc!")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private String fileToMD5(String filePath) {
        try (InputStream inputStream = new FileInputStream(filePath)) {
            byte[] buffer = new byte[1024];
            MessageDigest digest = MessageDigest.getInstance("MD5");
            int numRead = 0;
            while (numRead != -1) {
                numRead = inputStream.read(buffer);
                if (numRead > 0)
                    digest.update(buffer, 0, numRead);
            }
            byte[] md5Bytes = digest.digest();
            return convertHashToString(md5Bytes);
        } catch (Exception e) {
            return null;
        }
    }

    private String convertHashToString(byte[] hashBytes) {
        StringBuilder returnVal = new StringBuilder();
        for (byte hashByte : hashBytes) {
            returnVal.append(Integer.toString((hashByte & 0xff) + 0x100, 16).substring(1));
        }
        return returnVal.toString().toLowerCase();
    }
}
