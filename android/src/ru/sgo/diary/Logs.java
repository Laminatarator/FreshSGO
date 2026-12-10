package ru.sgo.diary;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/** Сбор и очистка лога приложения для баг-репорта. */
public final class Logs {

    private static final int MAX_CHARS = 15000;

    private Logs() {
    }

    public static String capture(Context context) {
        StringBuilder out = new StringBuilder();
        try {
            out.append("App: ").append(version(context))
                    .append(" | Android ").append(Build.VERSION.RELEASE)
                    .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")")
                    .append(" | ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                    .append("\n\n");
        } catch (Exception ignored) {
        }
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-t", "800"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            List<String> keep = new ArrayList<>();
            while ((line = r.readLine()) != null) {
                if (line.contains("ru.sgo.diary") || line.contains("FreshSGO")
                        || line.contains("AndroidRuntime") || line.contains(" SGO ")
                        || line.startsWith("---------")) {
                    keep.add(line);
                }
            }
            r.close();
            int start = Math.max(0, keep.size() - 500);
            for (int i = start; i < keep.size(); i++) {
                out.append(keep.get(i)).append('\n');
            }
        } catch (Exception e) {
            out.append("logcat unavailable: ").append(e).append('\n');
        }
        String cleaned = sanitize(out.toString());
        return cleaned.length() > MAX_CHARS ? cleaned.substring(cleaned.length() - MAX_CHARS) : cleaned;
    }

    /** Убирает токены, пароли, cookie, почту и длинные секреты. */
    public static String sanitize(String text) {
        if (text == null) {
            return "";
        }
        String s = text;
        s = s.replaceAll("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]{8,}", "$1***");
        s = s.replaceAll("(?i)((?:token|access_token|refresh_token|at|password|passwd|pwd|secret|Authorization)\\s*[=:]\\s*)[^\\s,;\"']{4,}", "$1***");
        s = s.replaceAll("(?i)(Cookie:\\s*)[^\\n]{4,}", "$1***");
        s = s.replaceAll("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}", "***@***");
        s = s.replaceAll("\\b\\d{10,}\\b", "***");
        return s;
    }

    private static String version(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName + " (" + pi.versionCode + ")";
        } catch (Exception e) {
            return "unknown";
        }
    }
}
