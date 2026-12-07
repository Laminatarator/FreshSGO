package ru.sgo.diary;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Профиль друга в стиле Duolingo: сравнение его оценок с твоими. */
public class FriendProfileActivity extends Activity {

    private long friendId;
    private String visibility = "nobody";

    private LinearLayout body;
    private LinearLayout comparisonBox;

    private static class Stat {
        String name;
        double avg;
        int count;

        Stat(String name) {
            this.name = name;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.applyWindow(this);
        friendId = getIntent().getLongExtra("friendId", 0);
        visibility = getIntent().getStringExtra("visibility");
        if (visibility == null) {
            visibility = "nobody";
        }
        build();
        FriendAuth.ensure(this, this::load);
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bg(this));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(ThemeManager.accent(this));
        header.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        TextView back = Ui.text(this, "‹", 26, ThemeManager.onAccent(this), true);
        back.setPadding(0, 0, Ui.dp(this, 14), 0);
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView title = Ui.text(this, "Профиль друга", 20, ThemeManager.onAccent(this), true);
        header.addView(title);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Шапка профиля
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setBackground(Ui.round(this, 0xFFFFFFFF, 24));
        hero.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 22));
        TextView avatar = Ui.text(this, "F", 42, ThemeManager.onAccent(this), true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.avatarBg(this, ThemeManager.accent(this)));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 92));
        hero.addView(avatar, alp);
        TextView name = Ui.text(this, "Друг #" + friendId, 22, Ui.TEXT, true);
        name.setPadding(0, Ui.dp(this, 10), 0, 0);
        hero.addView(name);
        TextView sub = Ui.text(this, "Оценки: " + visText(visibility), 13, Ui.SECONDARY, false);
        hero.addView(sub);
        body.addView(hero);

        TextView loading = Ui.text(this, "Сравниваем оценки…", 14, Ui.SECONDARY, false);
        loading.setGravity(Gravity.CENTER);
        loading.setPadding(0, Ui.dp(this, 22), 0, 0);
        body.addView(loading);
        setContentView(root);
    }

    private void load() {
        final long me = Store.getLong(this, "userId", 0);
        final String cls = Store.get(this, "className", "");
        final String school = Store.get(this, "schoolOrgName", "");
        new Thread(() -> {
            JSONObject mine = null;
            JSONObject theirs = null;
            try {
                JSONObject own = AdminApi.grades(me, me, cls, school);
                if (own.optBoolean("ok", false)) {
                    mine = own.optJSONObject("payload");
                }
            } catch (Exception ignored) {
            }
            try {
                JSONObject res = AdminApi.grades(friendId, me, cls, school);
                if (res.optBoolean("ok", false)) {
                    theirs = res.optJSONObject("payload");
                }
            } catch (Exception ignored) {
            }
            if (mine == null) {
                try {
                    String local = Store.get(this, "myGradesSnapshot", "");
                    if (!local.isEmpty()) {
                        mine = new JSONObject(local);
                    }
                } catch (Exception ignored) {
                }
            }
            final JSONObject fMine = mine;
            final JSONObject fTheirs = theirs;
            runOnUiThread(() -> render(fMine, fTheirs));
        }).start();
    }

    private void render(JSONObject mine, JSONObject theirs) {
        // remove loading label (last child)
        if (body.getChildCount() > 1) {
            body.removeViewAt(body.getChildCount() - 1);
        }
        Map<String, Stat> myStats = parse(mine);
        Map<String, Stat> friendStats = parse(theirs);

        if (theirs == null) {
            TextView lock = Ui.text(this,
                    "Друг пока не делится оценками. Когда откроет доступ в профиле — здесь появится сравнение.",
                    14, Ui.SECONDARY, false);
            lock.setBackground(Ui.round(this, 0xFFFFFFFF, 18));
            lock.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = Ui.dp(this, 14);
            lock.setLayoutParams(llp);
            body.addView(lock);
            return;
        }

        double myAvg = overall(mine);
        double hisAvg = overall(theirs);

        LinearLayout duel = new LinearLayout(this);
        duel.setOrientation(LinearLayout.VERTICAL);
        duel.setBackground(Ui.round(this, 0xFFFFFFFF, 22));
        duel.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(this, 14);
        duel.setLayoutParams(dlp);

        duel.addView(Ui.text(this, "Ты vs Друг", 16, Ui.TEXT, true));
        duel.addView(barRow("Ты", myAvg, ThemeManager.accent(this)));
        duel.addView(barRow("Друг", hisAvg, 0xFF2F80ED));
        body.addView(duel);

        comparisonBox = new LinearLayout(this);
        comparisonBox.setOrientation(LinearLayout.VERTICAL);
        comparisonBox.setBackground(Ui.round(this, 0xFFFFFFFF, 22));
        comparisonBox.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(this, 14);
        comparisonBox.setLayoutParams(clp);
        comparisonBox.addView(Ui.text(this, "По предметам", 16, Ui.TEXT, true));

        List<String> all = new ArrayList<>();
        for (String k : myStats.keySet()) {
            if (!all.contains(k)) {
                all.add(k);
            }
        }
        for (String k : friendStats.keySet()) {
            if (!all.contains(k)) {
                all.add(k);
            }
        }
        for (String subject : all) {
            Stat a = myStats.get(subject);
            Stat b = friendStats.get(subject);
            comparisonBox.addView(subjectRow(subject,
                    a == null ? -1 : a.avg, b == null ? -1 : b.avg));
        }
        body.addView(comparisonBox);
    }

    private View barRow(String label, double avg, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, 0);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        TextView l = Ui.text(this, label, 13, Ui.SECONDARY, true);
        l.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(l);
        head.addView(Ui.text(this, String.format(Locale.US, "%.2f", avg), 15, Ui.TEXT, true));
        row.addView(head);

        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(Ui.round(this, 0xFFF0EAD8, 8));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 14));
        tlp.topMargin = Ui.dp(this, 6);
        track.setLayoutParams(tlp);
        View fill = new View(this);
        fill.setBackground(Ui.round(this, color, 8));
        double ratio = Math.max(0, Math.min(1, avg / 5.0));
        track.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, (float) ratio));
        View rest = new View(this);
        track.addView(rest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, (float) (1 - ratio)));
        row.addView(track);
        return row;
    }

    private View subjectRow(String subject, double mine, double his) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));

        TextView name = Ui.text(this, subject, 13, Ui.TEXT, false);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(name);

        TextView mineV = Ui.text(this, mine < 0 ? "—" : String.format(Locale.US, "%.1f", mine),
                13, ThemeManager.dark(this), true);
        mineV.setPadding(0, 0, Ui.dp(this, 10), 0);
        row.addView(mineV);

        int color = 0xFF7A7059;
        String arrow = "→";
        if (mine >= 0 && his >= 0) {
            if (his > mine + 0.05) {
                color = Ui.GREEN;
                arrow = "↑";
            } else if (mine > his + 0.05) {
                color = Ui.RED;
                arrow = "↓";
            }
        }
        TextView hisV = Ui.text(this, (his < 0 ? "—" : String.format(Locale.US, "%.1f", his)) + " " + arrow,
                13, color, true);
        row.addView(hisV);
        return row;
    }

    private static double overall(JSONObject payload) {
        if (payload == null) {
            return 0;
        }
        JSONArray subjects = payload.optJSONArray("subjects");
        if (subjects == null) {
            return 0;
        }
        double sum = 0;
        double weight = 0;
        for (int i = 0; i < subjects.length(); i++) {
            JSONObject s = subjects.optJSONObject(i);
            if (s == null) {
                continue;
            }
            JSONArray marks = s.optJSONArray("marks");
            for (int j = 0; marks != null && j < marks.length(); j++) {
                JSONObject m = marks.optJSONObject(j);
                if (m != null) {
                    sum += m.optDouble("v", 0) * m.optDouble("w", 1);
                    weight += m.optDouble("w", 1);
                } else {
                    try {
                        sum += Double.parseDouble(marks.optString(j, "0"));
                        weight += 1;
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        return weight > 0 ? sum / weight : 0;
    }

    private static Map<String, Stat> parse(JSONObject payload) {
        Map<String, Stat> map = new LinkedHashMap<>();
        if (payload == null) {
            return map;
        }
        JSONArray subjects = payload.optJSONArray("subjects");
        for (int i = 0; subjects != null && i < subjects.length(); i++) {
            JSONObject s = subjects.optJSONObject(i);
            if (s == null) {
                continue;
            }
            String name = s.optString("name", "Предмет");
            JSONArray marks = s.optJSONArray("marks");
            double sum = 0;
            double weight = 0;
            int count = 0;
            for (int j = 0; marks != null && j < marks.length(); j++) {
                JSONObject m = marks.optJSONObject(j);
                if (m != null) {
                    sum += m.optDouble("v", 0) * m.optDouble("w", 1);
                    weight += m.optDouble("w", 1);
                    count++;
                } else {
                    try {
                        sum += Double.parseDouble(marks.optString(j, "0"));
                        weight += 1;
                        count++;
                    } catch (Exception ignored) {
                    }
                }
            }
            Stat st = new Stat(name);
            st.avg = weight > 0 ? sum / weight : 0;
            st.count = count;
            map.put(name, st);
        }
        return map;
    }

    private static String visText(String vis) {
        if ("friends".equals(vis)) {
            return "видят друзья";
        }
        if ("classmates".equals(vis)) {
            return "видят одноклассники";
        }
        return "скрыты";
    }
}
