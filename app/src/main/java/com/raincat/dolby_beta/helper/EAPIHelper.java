package com.raincat.dolby_beta.helper;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

public class EAPIHelper {

    /**
     * Static AES-128-ECB key used by NetEase CloudMusic for both /eapi/ (e_r=true)
     * and /xeapi/ response payloads (mirrors UnblockNeteaseMusic/server crypto.eapi).
     */
    private static final SecretKeySpec EAPI_KEY_SPEC = new SecretKeySpec(
            "e82ckenh8dichen8".getBytes(StandardCharsets.UTF_8), "AES");

    public static final class DecodedBody {
        public final String json;
        public final boolean encrypted;
        public final boolean gzipped;

        DecodedBody(String json, boolean encrypted, boolean gzipped) {
            this.json = json;
            this.encrypted = encrypted;
            this.gzipped = gzipped;
        }
    }

    /**
     * Decodes either plaintext JSON or an AES-ECB encrypted /eapi/ or /xeapi/ response body
     * (including optional inner gzip compression used by NetEase 9.x / UNM v0.30.0).
     */
    public static DecodedBody decodeResponse(byte[] raw) {
        if (raw == null || raw.length == 0)
            return null;
        int firstNonWs = 0;
        while (firstNonWs < raw.length && (raw[firstNonWs] == ' ' || raw[firstNonWs] == '\t'
                || raw[firstNonWs] == '\r' || raw[firstNonWs] == '\n')) {
            firstNonWs++;
        }
        if (firstNonWs < raw.length && raw[firstNonWs] == '{') {
            String text = new String(raw, StandardCharsets.UTF_8).trim();
            return new DecodedBody(text, false, false);
        }
        if ((raw.length & 0x0f) != 0)
            return null;
        try {
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, EAPI_KEY_SPEC);
            byte[] plain = cipher.doFinal(raw);
            if (plain == null || plain.length == 0)
                return null;
            boolean gzipped = plain.length > 2
                    && (plain[0] & 0xff) == 0x1f
                    && (plain[1] & 0xff) == 0x8b;
            byte[] jsonBytes = gzipped ? gunzip(plain) : plain;
            String text = new String(jsonBytes, StandardCharsets.UTF_8).trim();
            if (text.isEmpty() || text.charAt(0) != '{')
                return null;
            return new DecodedBody(text, true, gzipped);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static byte[] encodeResponse(String modifiedJson, DecodedBody meta) throws Exception {
        byte[] bytes = modifiedJson.getBytes(StandardCharsets.UTF_8);
        if (!meta.encrypted)
            return bytes;
        if (meta.gzipped)
            bytes = gzip(bytes);
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, EAPI_KEY_SPEC);
        return cipher.doFinal(bytes);
    }

    private static byte[] gunzip(byte[] compressed) throws Exception {
        try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(compressed));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = gis.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static byte[] gzip(byte[] plain) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gos = new GZIPOutputStream(out)) {
            gos.write(plain);
        }
        return out.toByteArray();
    }

    public static String modifyPlayer(String original) {
        try {
            JSONObject body = new JSONObject(original);
            org.json.JSONArray data = body.optJSONArray("data");
            if (data == null)
                return original;

            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null)
                    continue;

                item.remove("freeTrialInfo");
                item.remove("freeTimeTrialPrivilege");
                item.remove("freeTrialPrivilege");
                item.remove("trialMode");
                item.remove("trialModes");

                int flag = item.optInt("flag");
                if ((flag & 0x8) == 0) {
                    item.put("fee", 0);
                    item.put("flag", 0);
                    item.put("payed", 0);
                } else {
                    item.put("fee", 0);
                    item.put("payed", 0);
                    item.put("flag", flag & 0x8);
                }

            }
            return body.toString();
        } catch (Throwable t) {
            com.raincat.dolby_beta.xposed.XposedCompat.log("EAPIHelper modifyPlayer failed");
            com.raincat.dolby_beta.xposed.XposedCompat.log(t);
            return original;
        }
    }

    public static String modifyEffect(String originalContent) {
        originalContent = Pattern.compile("\"type\":\\d+").matcher(originalContent).replaceAll("\"type\":1");
        return originalContent;
    }

}
