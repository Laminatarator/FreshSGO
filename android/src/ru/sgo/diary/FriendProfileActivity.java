package ru.sgo.diary;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Профиль друга в стиле Duolingo: сравнение его оценок с твоими по каждому предмету. */
public class FriendProfileActivity extends Activity {

    private long friendId;
    private String visibility = "nobody";
    private String friendName = "Друг";
    private LinearLayout body;

    private static class Stat {
        String name;
        double avg;
        int count;
        final List<String> marks = new ArrayList<>();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.applyWindow(this);
        friendId = getIntent().getLongExtra("friendId", 0);
        String vis = getIntent().getStringExtra("visibility");
        visibility = vis == null ? "nobody" : vis;
        String fn = getIntent().getStringExtra("friendName");
        friendName = fn == null || fn.trim().isEmpty() ? ("Друг #" + friendId) : fn;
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
        header.addView(Ui.text(this, "Сравнение с другом", 20, ThemeManager.onAccent(this), true));
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setBackground(Ui.round(this, 0xFFFFFFFF, 24));
        hero.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 22));
        TextView avatar = Ui.text(this, friendName.trim().substring(0, 1).toUpperCase(), 42, ThemeManager.accent(this), true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.avatarBg(this, ThemeManager.accent(this)));
        hero.addView(avatar, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.dp(this, 92)));
        TextView name = Ui.text(this, friendName, 22, Ui.TEXT, true);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, Ui.dp(this, 10), 0, 0);
        hero.addView(name);
        TextView sub = Ui.text(this, "Оценки: " + visText(visibility), 13, Ui.SECONDARY, false);
        sub.setGravity(Gravity.CENTER);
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
        if (DemoFriends.isDemo(this)) {
            JSONObject mine = DemoFriends.ownPayload(this);
            JSONObject theirs = DemoFriends.gradesResponse(this, friendId).optJSONObject("payload");
            render(mine, theirs);
            return;
        }
        new Thread(() -> {
            JSONObject mine = null;
            JSONObject theirs = null;
            try {
                JSONObject own = AdminApi.grades(me, me, cls, school);
                if (own.optBoolean("ok", false)) {
                    mine = own.optJSONObject("payload");
                }
            } catch (Exception e) {
                android.util.Log.e("FriendProfile", "own grades failed", e);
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
            try {
                JSONObject res = AdminApi.grades(friendId, me, cls, school);
                if (res.optBoolean("ok", false)) {
                    theirs = res.optJSONObject("payload");
                }
            } catch (Exception e) {
                android.util.Log.e("FriendProfile", "friend grades failed", e);
            }
            final JSONObject fMine = mine;
            final JSONObject fTheirs = theirs;
            runOnUiThread(() -> render(fMine, fTheirs));
        }).start();
    }

    private void render(JSONObject mine, JSONObject theirs) {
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

        LinearLayout duel = Ui.card(this);
        duel.addView(Ui.text(this, "Ты vs " + shortName(), 16, Ui.TEXT, true));
        duel.addView(barRow("Ты", myAvg, 0xFFE6A100));
        duel.addView(barRow("Друг", hisAvg, 0xFF2F80ED));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(this, 14);
        duel.setLayoutParams(dlp);
        body.addView(duel);

        TextView summary = Ui.text(this, summaryLine(myStats, friendStats), 13, Ui.TEXT, true);
        summary.setPadding(Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6), 0);
        body.addView(summary);

        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Сравнение по предметам", 16, Ui.TEXT, true));
        TextView hint = Ui.text(this, "Слева — твой средний балл, справа — друга. Стрелка показывает, кто выше.",
                11, Ui.SECONDARY, false);
        hint.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        card.addView(hint);

        List<String> all = new ArrayList<>();
        for (String k : friendStats.keySet()) {
            all.add(k);
        }
        for (String k : myStats.keySet()) {
            if (!all.contains(k)) {
                all.add(k);
            }
        }
        final Map<String, Stat> myFinal = myStats;
        final Map<String, Stat> theirFinal = friendStats;
        all.sort((a, b) -> {
            double da = (theirFinal.containsKey(a) ? theirFinal.get(a).avg : 0)
                    - (myFinal.containsKey(a) ? myFinal.get(a).avg : 0);
            double db = (theirFinal.containsKey(b) ? theirFinal.get(b).avg : 0)
                    - (myFinal.containsKey(b) ? myFinal.get(b).avg : 0);
            return Double.compare(db, da);
        });
        if (all.isEmpty()) {
            card.addView(Ui.text(this, "Оценок пока нет.", 13, Ui.SECONDARY, false));
        }
        for (String subject : all) {
            card.addView(subjectDuel(subject, myStats.get(subject), friendStats.get(subject)));
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(this, 14);
        card.setLayoutParams(clp);
        body.addView(card);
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

    private View subjectDuel(String subject, Stat mine, Stat his) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        box.setBackground(Ui.round(this, 0xFFFAF6E9, 12));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(this, 8);
        box.setLayoutParams(blp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);

        TextView name = Ui.text(this, subject, 14, Ui.TEXT, true);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(name);

        double a = mine == null ? -1 : mine.avg;
        double b = his == null ? -1 : his.avg;
        String arrow = "→";
        int color = Ui.SECONDARY;
        String delta = "";
        if (a >= 0 && b >= 0) {
            double diff = b - a;
            if (diff > 0.04) {
                arrow = "↑";
                color = Ui.GREEN;
                delta = "+" + String.format(Locale.US, "%.1f", diff);
            } else if (-diff > 0.04) {
                arrow = "↓";
                color = Ui.RED;
                delta = String.format(Locale.US, "%.1f", diff);
            }
        }
        TextView right = Ui.text(this, (b < 0 ? "—" : String.format(Locale.US, "%.1f", b))
                + " " + arrow + (delta.isEmpty() ? "" : " " + delta), 13, color, true);
        top.addView(right);
        box.addView(top);

        box.addView(compareLine("Ты", a, mine, 0xFFE6A100));
        box.addView(compareLine("Друг", b, his, 0xFF2F80ED));
        return box;
    }

    private View compareLine(String label, double avg, Stat stat, int color) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), 0);

        TextView tag = Ui.text(this, label, 11, color, true);
        tag.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 46),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        line.addView(tag);

        TextView value = Ui.text(this, avg < 0 ? "нет оценок" : String.format(Locale.US, "%.2f", avg),
                12, Ui.TEXT, true);
        value.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 74),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        line.addView(value);

        TextView marks = Ui.text(this, stat == null || stat.marks.isEmpty()
                ? "—" : join(stat.marks), 12, Ui.SECONDARY, false);
        marks.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        line.addView(marks);
        return line;
    }

    private static String join(List<String> marks) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < marks.size(); i++) {
            if (i > 0) {
                sb.append(" · ");
            }
            sb.append(marks.get(i));
        }
        return sb.toString();
    }

    private static double overall(JSONObject payload) {
        Map<String, Stat> stats = parse(payload);
        double sum = 0;
        int count = 0;
        for (Stat s : stats.values()) {
            sum += s.avg;
            count++;
        }
        return count > 0 ? sum / count : 0;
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
            Stat st = new Stat();
            st.name = name;
            double sum = 0;
            double weight = 0;
            for (int j = 0; marks != null && j < marks.length(); j++) {
                JSONObject m = marks.optJSONObject(j);
                double v;
                double w;
                if (m != null) {
                    v = m.optDouble("v", 0);
                    w = m.optDouble("w", 1);
                } else {
                    try {
                        v = Double.parseDouble(marks.optString(j, "0"));
                        w = 1;
                    } catch (Exception e) {
                        continue;
                    }
                }
                sum += v * w;
                weight += w;
                st.count++;
                st.marks.add(fmt(v));
            }
            st.avg = weight > 0 ? sum / weight : 0;
            map.put(name, st);
        }
        return map;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.US, "%.1f", v);
    }

    private String shortName() {
        String s = friendName.trim();
        int sp = s.indexOf(' ');
        return sp > 0 ? s.substring(0, sp) : s;
    }

    private static String summaryLine(Map<String, Stat> mine, Map<String, Stat> theirs) {
        int win = 0, lose = 0;
        for (String k : mine.keySet()) {
            Stat a = mine.get(k);
            Stat b = theirs.get(k);
            if (a == null || b == null || a.avg <= 0 || b.avg <= 0) continue;
            double d = b.avg - a.avg;
            if (d > 0.05) lose++;
            else if (-d > 0.05) win++;
        }
        if (win + lose == 0) return "Пока нет общих предметов для сравнения";
        return "Ты выше в " + win + " предметах · друг выше в " + lose;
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
