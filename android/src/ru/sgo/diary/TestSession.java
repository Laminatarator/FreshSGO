package ru.sgo.diary;

import android.app.Activity;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

/** Изолированная демо-сессия: данные из локального mock-сервера, реальный аккаунт не затрагивается. */
public final class TestSession {

    private TestSession() {
    }

    public static void start(Activity a) {
        try {
            boolean emu = android.os.Build.FINGERPRINT.contains("generic")
                    || android.os.Build.FINGERPRINT.contains("sdk_gphone")
                    || android.os.Build.MODEL.contains("sdk_gphone")
                    || android.os.Build.HARDWARE.contains("ranchu")
                    || android.os.Build.HARDWARE.contains("goldfish");
            Store.usePrefs("sgo_demo");
            Store.sp(a).edit().clear().commit();
            Store.set(a, "base", emu ? "http://10.0.2.2:8081" : "http://127.0.0.1:8081");
            Store.set(a, "token", "test-token");
            Store.set(a, "refresh", "test-refresh");
            Store.setLong(a, "userId", 1);
            Store.setLong(a, "orgId", 1252);
            Store.setLong(a, "studentId", 1);
            Store.setInt(a, "schoolId", 1252);
            Store.setLong(a, "classId", 477795);
            Store.set(a, "profileJson", "");
            Store.set(a, "onboarded", "1");
            Store.set(a, "schoolName", "Тестовая школа");
            Store.set(a, "studentName", "Тестовый ученик");
            Store.set(a, "className", "9б");
            Store.set(a, "schoolOrgName", "Тестовая школа");
            JSONArray students = new JSONArray();
            JSONObject s = new JSONObject();
            s.put("id", 1);
            s.put("name", "Тестовый ученик");
            s.put("className", "9б");
            students.put(s);
            Store.set(a, "students", students.toString());
            a.startActivity(new Intent(a, MainActivity.class));
            a.finish();
        } catch (Exception e) {
            android.widget.Toast.makeText(a, "Ошибка тестового входа: " + e.getMessage(),
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
