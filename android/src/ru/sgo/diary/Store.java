package ru.sgo.diary;

import android.content.Context;
import android.content.SharedPreferences;

/** Настройки и кэш. Токены хранятся в зашифрованном виде (Android Keystore). */
public final class Store {

    private static final String PREFS = "sgo";
    private static String prefsName = PREFS;

    private Store() {
    }

    /** Демо-сессия использует отдельный файл настроек и не трогает реальный аккаунт. */
    public static void usePrefs(String name) {
        prefsName = name == null || name.isEmpty() ? PREFS : name;
    }

    public static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(prefsName, Context.MODE_PRIVATE);
    }

    private static boolean sensitive(String key) {
        return "token".equals(key) || "refresh".equals(key)
                || "profileJson".equals(key) || "studentName".equals(key)
                || "className".equals(key) || "schoolOrgName".equals(key)
                || "students".equals(key) || "profile".equals(key)
                || "login".equals(key) || "friendToken".equals(key)
                || "webAt".equals(key) || "webRefresh".equals(key)
                || "webCookies".equals(key) || "tobeAiKey".equals(key)
                || "tobeAiLastReport".equals(key) || "tobeAiChat".equals(key)
                || "tobeAiLastPayload".equals(key);
    }

    public static String get(Context c, String key, String def) {
        String value = sp(c).getString(key, def);
        if (sensitive(key)) {
            value = Secure.decrypt(value);
        }
        return value;
    }

    public static void set(Context c, String key, String value) {
        String stored = sensitive(key) ? Secure.encrypt(value) : value;
        sp(c).edit().putString(key, stored).apply();
    }

    public static void remove(Context c, String key) {
        sp(c).edit().remove(key).apply();
    }

    public static int getInt(Context c, String key, int def) {
        return sp(c).getInt(key, def);
    }

    public static void setInt(Context c, String key, int value) {
        sp(c).edit().putInt(key, value).apply();
    }

    public static long getLong(Context c, String key, long def) {
        return sp(c).getLong(key, def);
    }

    public static void setLong(Context c, String key, long value) {
        sp(c).edit().putLong(key, value).apply();
    }

    public static boolean hasSession(Context c) {
        String token = get(c, "token", "");
        return token != null && !token.isEmpty();
    }

    public static String base(Context c) {
        String b = get(c, "base", "https://sgo.volganet.ru");
        if (b == null || b.isEmpty()) {
            b = "https://sgo.volganet.ru";
        }
        if (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        return b;
    }

    /** Данные ученика и кэш, но без токенов и настроек входа. */
    /** Одноразово шифрует персональные данные, сохранённые старыми версиями. */
    public static void migrateSensitive(Context c) {
        if ("1".equals(get(c, "piiMigrated2", ""))) {
            return;
        }
        String[] keys = {"profileJson", "studentName", "className", "schoolOrgName",
                "students", "profile", "login"};
        for (String key : keys) {
            String raw = sp(c).getString(key, null);
            if (raw == null || raw.isEmpty() || raw.startsWith("enc1:")) {
                continue;
            }
            sp(c).edit().putString(key, Secure.encrypt(raw)).apply();
        }
        set(c, "piiMigrated2", "1");
    }

    public static void clearSessionDataOnly(Context c) {
        SharedPreferences p = sp(c);
        SharedPreferences.Editor editor = p.edit()
                .remove("studentId").remove("students").remove("profile").remove("profileJson")
                .remove("studentName").remove("className").remove("schoolOrgName")
                .remove("classId").remove("userId").remove("orgId")
                .remove("seenMarks").remove("seenAnn").remove("seenMail")
                .remove("annSeenDate").remove("fetchedAt").remove("mailUnread")
                .remove("tobeAiLastReport").remove("tobeAiRequests").remove("tobeAiTokens")
                .remove("tobeAiChat").remove("tobeAiLastPayload");
        editor.remove("userRole");
        removeCaches(p, editor);
        editor.apply();
    }

    /** Полный выход: токены, данные ученика, кэш и персональные данные. */
    public static void clearSession(Context c) {
        SharedPreferences p = sp(c);
        SharedPreferences.Editor editor = p.edit()
                .remove("token").remove("refresh").remove("tokenExpires")
                .remove("studentId").remove("students").remove("profile").remove("profileJson")
                .remove("studentName").remove("className").remove("schoolOrgName")
                .remove("userId").remove("orgId").remove("classId")
                .remove("webAt").remove("webRefresh").remove("webAtExpires").remove("webCookies")
                .remove("seenMarks").remove("seenAnn").remove("seenMail")
                .remove("annSeenDate").remove("fetchedAt").remove("mailUnread")
                // сервер друзей: токен и снимок оценок не должны переживать выход
                .remove("friendToken").remove("myGradesSnapshot").remove("gradesVisibility")
                .remove("lastRegister").remove("login")
                .remove("tobeAiKey").remove("tobeAiKeyOwner").remove("tobeAiLastReport")
                .remove("tobeAiRequests").remove("tobeAiTokens")
                .remove("tobeAiChat").remove("tobeAiLastPayload");
        editor.remove("userRole");
        AdminApi.setAuthToken("");
        removeCaches(p, editor);
        editor.apply();
    }

    private static void removeCaches(SharedPreferences p, SharedPreferences.Editor editor) {
        String[] prefixes = {"meetings_", "assignments_", "totals_", "subjects_",
                "ann_", "grades_", "mail_"};
        for (String key : new java.util.ArrayList<>(p.getAll().keySet())) {
            for (String prefix : prefixes) {
                if (key.startsWith(prefix)) {
                    editor.remove(key);
                    break;
                }
            }
        }
    }
}
