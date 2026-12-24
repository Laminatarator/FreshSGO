package ru.sgo.diary;

import org.json.JSONObject;

/**
 * Единая нормализация оценки из ответов СГО.
 *
 * В дневнике незакрытое обязательное задание приходит точкой (".").
 * Для расчётов и отображения она считается единицей.
 */
final class GradeValue {
    private GradeValue() {
    }

    private static boolean isDot(String value) {
        if (value == null) {
            return false;
        }
        String s = value.trim();
        return s.equals(".") || s.equals("•") || s.equals("·")
                || s.equals("∙") || s.equals("⋅");
    }

    static String mark(Object raw) {
        if (raw == null || raw == JSONObject.NULL) {
            return "";
        }
        if (raw instanceof Number) {
            double d = ((Number) raw).doubleValue();
            if (d == Math.rint(d)) {
                return String.valueOf((int) d);
            }
            return String.valueOf(d);
        }
        String s = String.valueOf(raw).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
            return "";
        }
        return isDot(s) ? "1" : s;
    }

    static Double number(Object raw) {
        if (raw == null || raw == JSONObject.NULL) {
            return null;
        }
        if (raw instanceof Number) {
            return ((Number) raw).doubleValue();
        }
        String s = String.valueOf(raw).trim();
        if (isDot(s)) {
            return 1.0;
        }
        s = s.replace(',', '.');
        if (!s.matches("\\d+(\\.\\d+)?")) {
            return null;
        }
        try {
            return Double.parseDouble(s);
        } catch (Exception ignored) {
            return null;
        }
    }
}
