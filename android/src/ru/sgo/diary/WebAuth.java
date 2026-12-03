package ru.sgo.diary;

import android.content.Context;

import org.json.JSONObject;

import java.util.List;
import java.util.Map;

/**
 * Веб-сессия «Сетевого города» для официальных отчётов.
 * Хранит at/refresh token и cookie в зашифрованном виде; при истечении at
 * обновляет его через grant_type=refresh_token (пароль не нужен).
 */
public final class WebAuth {

    private WebAuth() {
    }

    public static class NeedLogin extends Exception {
        NeedLogin() {
            super("Нужно снова войти в аккаунт, чтобы скачивать отчёты");
        }
    }

    public static boolean hasSession(Context c) {
        return !Store.get(c, "webAt", "").isEmpty()
                || !Store.get(c, "webRefresh", "").isEmpty();
    }

    public static String cookie(Context c) {
        return Store.get(c, "webCookies", "");
    }

    public static String at(Context c) throws Exception {
        String at = Store.get(c, "webAt", "");
        long expires = Store.getLong(c, "webAtExpires", 0L);
        if (!at.isEmpty() && expires > System.currentTimeMillis() + 60_000L) {
            return at;
        }
        return refresh(c);
    }

    public static void save(Context c, String at, String refresh, long expires, String cookies) {
        if (at != null && !at.isEmpty()) {
            Store.set(c, "webAt", at);
        }
        if (refresh != null && !refresh.isEmpty()) {
            Store.set(c, "webRefresh", refresh);
        }
        if (expires > 0) {
            Store.setLong(c, "webAtExpires", expires);
        }
        if (cookies != null && !cookies.isEmpty()) {
            Store.set(c, "webCookies", cookies);
        }
    }

    public static String refresh(Context c) throws Exception {
        String base = Store.base(c);
        String refresh = Store.get(c, "webRefresh", "");
        if (refresh.isEmpty()) {
            // Попробуем взять refresh из cookie (старые версии могли его не сохранять).
            String cookie = cookie(c);
            for (String part : cookie.split(";")) {
                String[] kv = part.trim().split("=", 2);
                if (kv.length == 2 && "diary-app.refresh_token".equals(kv[0])) {
                    refresh = kv[1];
                    break;
                }
            }
        }
        if (refresh.isEmpty()) {
            throw new NeedLogin();
        }
        String body = "grant_type=refresh_token&refresh_token=" + Http.enc(refresh) + "&LoginType=9";
        Map<String, String> headers = Http.headers(
                "User-Agent", Http.UA_WEB,
                "Content-Type", "application/x-www-form-urlencoded; charset=UTF-8",
                "Accept", "application/json, text/plain, */*",
                "Origin", base,
                "Referer", base + "/app/diary/reports");
        String cookie = cookie(c);
        if (!cookie.isEmpty()) {
            headers.put("Cookie", cookie);
        }
        Http.Full full = Http.requestFull("POST", base + "/webapi/auth/login", body, headers);
        if (full.code < 200 || full.code >= 300) {
            throw new NeedLogin();
        }
        JSONObject o = new JSONObject(full.body);
        String at = o.optString("at", "");
        String newRefresh = o.optString("refreshToken", "");
        long ttl = o.optLong("timeOut", 900_000L);
        if (at.isEmpty()) {
            throw new NeedLogin();
        }
        String merged = mergeCookies(cookie, full.headers);
        save(c, at, newRefresh.isEmpty() ? refresh : newRefresh,
                System.currentTimeMillis() + Math.max(60_000L, ttl), merged);
        return at;
    }

    /** Добавляет Set-Cookie из ответа к сохранённой строке cookie. */
    private static String mergeCookies(String existing, Map<String, List<String>> headers) {
        Map<String, String> map = new java.util.TreeMap<>();
        if (existing != null) {
            for (String part : existing.split(";")) {
                String[] kv = part.trim().split("=", 2);
                if (kv.length == 2 && !kv[0].isEmpty()) {
                    map.put(kv[0], kv[1]);
                }
            }
        }
        if (headers != null) {
            for (Map.Entry<String, List<String>> e : headers.entrySet()) {
                if (e.getKey() == null || !"set-cookie".equalsIgnoreCase(e.getKey())) {
                    continue;
                }
                for (String raw : e.getValue()) {
                    String first = raw.split(";", 2)[0];
                    String[] kv = first.split("=", 2);
                    if (kv.length == 2 && !kv[0].trim().isEmpty()) {
                        map.put(kv[0].trim(), kv[1].trim());
                    }
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }
}
