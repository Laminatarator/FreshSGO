package ru.sgo.diary;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

/** Локальные демо-друзья для тестового пользователя на эмуляторе (mock SGO). */
public final class DemoFriends {

    private static final String[] NAMES = {
            "Александра Петрова", "Максим Орлов", "Софья Лебедева"
    };
    private static final long[] IDS = {900101L, 900102L, 900103L};
    private static final String[] VIS = {"friends", "classmates", "friends"};

    private static final String[] SUBJECTS = {
            "Литература", "Русский язык", "Алгебра", "Геометрия", "Информатика",
            "Вероятность и статистика", "Биология", "География", "Физика", "Химия",
            "Труд (технология)", "Английский язык", "Основы безопасности  и защиты Родины",
            "Физическая культура"
    };
    private static final double[] CLASS = {
            4.38, 4.23, 3.45, 3.71, 4.53, 2.00, 4.63, 4.47, 3.65, 3.82,
            4.96, 4.35, 4.74, 4.78
    };
    private static final double[] MINE = {
            4.10, 3.63, 3.67, 5.00, 4.00, 2.00, 4.80, 3.33, 3.00, 3.00,
            5.00, 4.29, 5.00, 4.88
    };

    private DemoFriends() {
    }

    public static boolean isDemo(Context c) {
        String base = Store.base(c);
        return base != null && (base.contains("10.0.2.2:8081") || base.contains("127.0.0.1:8081"));
    }

    public static String name(long id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i] == id) return NAMES[i];
        if (id == 900201L) return "Артём Соколов";
        return "Друг #" + id;
    }

    public static JSONObject friendsResponse() {
        try {
            JSONObject data = new JSONObject();
            JSONArray friends = new JSONArray();
            for (int i = 0; i < IDS.length; i++) {
                JSONObject f = new JSONObject();
                f.put("userId", IDS[i]);
                f.put("name", NAMES[i]);
                f.put("visibility", VIS[i]);
                friends.put(f);
            }
            data.put("friends", friends);
            JSONObject inc = new JSONObject();
            inc.put("userId", 900201L);
            inc.put("name", "Артём Соколов");
            JSONArray incoming = new JSONArray();
            incoming.put(inc);
            data.put("incoming", incoming);
            return data;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public static JSONObject ownPayload(Context c) {
        try {
            String raw = Store.get(c, "myGradesSnapshot", "");
            if (!raw.isEmpty()) {
                JSONObject o = new JSONObject(raw);
                if (o.optJSONArray("subjects") != null && o.optJSONArray("subjects").length() > 0) return o;
            }
        } catch (Exception ignored) {
        }
        return payload(MINE);
    }

    public static JSONObject gradesResponse(Context c, long friendId) {
        JSONObject res = new JSONObject();
        try {
            res.put("ok", true);
            res.put("visibility", "friends");
            double shift = friendId == 900101L ? 0.30 : (friendId == 900102L ? -0.10 : -0.45);
            double[] target = new double[CLASS.length];
            for (int i = 0; i < target.length; i++) target[i] = Math.max(2.0, Math.min(5.0, CLASS[i] + shift));
            res.put("payload", payload(target));
        } catch (Exception ignored) {
        }
        return res;
    }

    private static JSONObject payload(double[] averages) {
        JSONObject payload = new JSONObject();
        try {
            JSONArray subjects = new JSONArray();
            for (int i = 0; i < SUBJECTS.length; i++) {
                JSONObject s = new JSONObject();
                s.put("name", SUBJECTS[i]);
                JSONArray marks = new JSONArray();
                int lo = (int) Math.floor(averages[i]);
                int hi = Math.min(5, lo + 1);
                int mid = (int) Math.round(averages[i]);
                int[] vals = {lo, mid, hi};
                for (int v : vals) {
                    JSONObject m = new JSONObject();
                    m.put("v", v);
                    m.put("w", 1);
                    marks.put(m);
                }
                s.put("marks", marks);
                subjects.put(s);
            }
            payload.put("subjects", subjects);
        } catch (Exception ignored) {
        }
        return payload;
    }
}
