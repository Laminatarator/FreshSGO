package ru.sgo.diary;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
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
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Статистика класса по данным СГО: средний балл класса и ученика по каждому предмету. */
public class ClassStatsActivity extends Activity {

    private LinearLayout body;
    private boolean busy;

    private static class Sub {
        String name;
        double mine = -1;
        double cls = -1;
        int myMarks;
        int classPassed;
        int classScheduled;
        double diff() { return (mine > 0 && cls > 0) ? mine - cls : 0; }
        boolean compared() { return mine > 0 && cls > 0; }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.applyWindow(this);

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
        TextView title = Ui.text(this, "Статистика класса", 20, ThemeManager.onAccent(this), true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        TextView refresh = Ui.text(this, "⟳", 24, ThemeManager.onAccent(this), true);
        refresh.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 4), 0);
        refresh.setOnClickListener(v -> load());
        header.addView(refresh);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        load();
    }

    private void loading(String text) {
        body.removeAllViews();
        TextView t = Ui.text(this, text, 14, Ui.SECONDARY, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 30), 0, 0);
        body.addView(t);
    }

    private void load() {
        if (busy) return;
        busy = true;
        final String base = Store.base(this);
        final String token = Store.get(this, "token", "");
        final long studentId = Store.getLong(this, "studentId", -1);
        boolean fromCache = false;
        String cached = Store.get(this, "classStatsLast_" + studentId, "");
        if (!cached.isEmpty()) {
            try {
                JSONObject w = new JSONObject(cached);
                JSONArray d = w.optJSONArray("data");
                if (d != null && d.length() > 0) { render(d, w.optString("term", "")); fromCache = true; }
            } catch (Exception ignored) {
            }
        }
        if (!fromCache) loading("Загружаем статистику класса…");
        new Thread(() -> {
            try {
                JSONArray edu = SgoApi.education(base, token, studentId);
                long yearId = edu.optJSONObject(0) != null
                        ? edu.optJSONObject(0).optJSONObject("schoolyear").optLong("id", 0) : 0;
                JSONArray terms = SgoApi.terms(base, token, studentId, yearId);
                JSONObject term = null;
                for (int i = 0; i < terms.length(); i++) {
                    JSONObject t = terms.optJSONObject(i);
                    if (t != null && t.optBoolean("current", false)) { term = t; break; }
                }
                if (term == null && terms.length() > 0) term = terms.optJSONObject(0);
                long termId = term == null ? 0 : term.optLong("id", 0);
                String termName = term == null ? "" : term.optString("name", "");
                JSONArray subjects = SgoApi.subjects(base, token, studentId, yearId);
                JSONArray out = new JSONArray();
                for (int i = 0; i < subjects.length(); i++) {
                    JSONObject s = subjects.optJSONObject(i);
                    if (s == null) continue;
                    final int n = i + 1, total = subjects.length();
                    runOnUiThread(() -> { if (body.getChildCount() == 1)
                        ((TextView) body.getChildAt(0)).setText("Считаем предметы… " + n + " / " + total); });
                    try {
                        JSONObject st = SgoApi.subjectPerformance(base, token, studentId,
                                s.optLong("id", 0), termId);
                        if (st != null && st.optJSONObject("subject") != null) out.put(st);
                    } catch (Exception ignored) {
                    }
                }
                final JSONArray data = out;
                final String tn = termName;
                try {
                    JSONObject wrap = new JSONObject();
                    wrap.put("term", tn);
                    wrap.put("data", out);
                    Store.set(this, "classStatsLast_" + studentId, wrap.toString());
                } catch (Exception ignored) {
                }
                runOnUiThread(() -> { busy = false; render(data, tn); });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    busy = false;
                    loading("Не удалось получить статистику: " + e.getMessage());
                });
            }
        }).start();
    }

    private List<Sub> parse(JSONArray data) {
        List<Sub> list = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o == null) continue;
            JSONObject subj = o.optJSONObject("subject");
            if (subj == null) continue;
            Sub s = new Sub();
            s.name = subj.optString("name", "Предмет");
            s.mine = o.isNull("averageMark") ? -1 : o.optDouble("averageMark", -1);
            s.cls = o.isNull("classAverageMark") ? -1 : o.optDouble("classAverageMark", -1);
            JSONArray results = o.optJSONArray("results");
            s.myMarks = results == null ? 0 : results.length();
            JSONObject ms = o.optJSONObject("classmeetingsStats");
            if (ms != null) {
                s.classPassed = ms.optInt("passed", 0);
                s.classScheduled = ms.optInt("scheduled", 0);
            }
            if (s.cls > 0) list.add(s);
        }
        return list;
    }

    private void render(JSONArray data, String termName) {
        List<Sub> all = parse(data);
        if (all.isEmpty()) {
            loading("Статистика класса пока недоступна.");
            return;
        }
        body.removeAllViews();
        List<Sub> matched = new ArrayList<>();
        double classAll = 0;
        Sub bestClass = null, worstClass = null;
        for (Sub s : all) {
            if (s.cls > 0) {
                classAll += s.cls;
                if (bestClass == null || s.cls > bestClass.cls) bestClass = s;
                if (worstClass == null || s.cls < worstClass.cls) worstClass = s;
            }
            if (s.compared()) matched.add(s);
        }
        classAll = all.isEmpty() ? 0 : classAll / all.size();
        // Средние «ты» и «класс» считаем по одним и тем же предметам, где есть оба значения.
        double myMean = 0, classMean = 0;
        for (Sub s : matched) { myMean += s.mine; classMean += s.cls; }
        if (!matched.isEmpty()) { myMean /= matched.size(); classMean /= matched.size(); }
        int above = 0, below = 0, equal = 0;
        for (Sub s : matched) {
            if (s.diff() > 0.05) above++;
            else if (s.diff() < -0.05) below++;
            else equal++;
        }

        // ── Hero: ты и класс ───────────────────────────────────────────────
        LinearLayout hero = Ui.card(this);
        hero.addView(Ui.text(this, "Ты и класс" + (termName.isEmpty() ? "" : " · " + termName),
                16, Ui.TEXT, true));
        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.setPadding(0, Ui.dp(this, 10), 0, 0);
        DonutView donut = new DonutView(this);
        donut.setValue(classMean, "класс");
        heroRow.addView(donut, new LinearLayout.LayoutParams(Ui.dp(this, 118), Ui.dp(this, 118)));
        LinearLayout heroRight = new LinearLayout(this);
        heroRight.setOrientation(LinearLayout.VERTICAL);
        heroRight.setPadding(Ui.dp(this, 14), 0, 0, 0);
        heroRight.addView(Ui.text(this, "Ты", 11, Ui.SECONDARY, true));
        heroRight.addView(Ui.text(this, String.format(Locale.US, "%.2f", myMean), 30,
                ThemeManager.accent(this), true));
        heroRight.addView(Ui.text(this, "Средний балл по " + matched.size() + " предметам", 11, Ui.SECONDARY, false));
        double delta = myMean - classMean;
        String sign = delta > 0.05 ? "+" : "";
        TextView badge = Ui.text(this, sign + String.format(Locale.US, "%.2f", delta) + " к классу",
                13, delta > 0.05 ? Ui.GREEN : (delta < -0.05 ? Ui.RED : Ui.SECONDARY), true);
        badge.setBackground(Ui.round(this, delta > 0.05 ? 0x2242B883 : (delta < -0.05 ? 0x22E05252 : 0x228A8170), 12));
        badge.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(this, 8);
        badge.setLayoutParams(blp);
        heroRight.addView(badge);
        heroRow.addView(heroRight, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hero.addView(heroRow);
        hero.addView(statLine("Выше класса", above + " из " + matched.size() + " предметов", above > below ? Ui.GREEN : Ui.TEXT));
        hero.addView(statLine("Ниже класса", below + " из " + matched.size() + " предметов", below > 0 ? Ui.RED : Ui.TEXT));
        hero.addView(statLine("На одном уровне", String.valueOf(equal), Ui.TEXT));
        body.addView(hero);

        // ── Сильные стороны и зона роста ──────────────────────────────────
        if (matched.size() >= 2) {
            List<Sub> sorted = new ArrayList<>(matched);
            Collections.sort(sorted, (a, b) -> Double.compare(b.diff(), a.diff()));
            LinearLayout duo = new LinearLayout(this);
            duo.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = Ui.dp(this, 12);
            duo.setLayoutParams(dlp);
            duo.addView(miniCard("Сильные стороны", sorted, true, 3), new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            View spacer = new View(this);
            duo.addView(spacer, new LinearLayout.LayoutParams(Ui.dp(this, 10), 1));
            duo.addView(miniCard("Зона роста", sorted, false, 3), new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            body.addView(duo);
        }

        // ── Карта предметов ────────────────────────────────────────────────
        LinearLayout chart = Ui.card(this);
        chart.addView(Ui.text(this, "Карта предметов", 16, Ui.TEXT, true));
        TextView hint = Ui.text(this, "Синяя полоса — средний балл класса, жёлтая — твой. Шкала 0–5.",
                11, Ui.SECONDARY, false);
        hint.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 2));
        chart.addView(hint);
        LinearLayout legend = new LinearLayout(this);
        legend.setOrientation(LinearLayout.HORIZONTAL);
        legend.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));
        legend.addView(dot(0xFF2F80ED, "класс"));
        legend.addView(dot(0xFFE6A100, "ты"));
        chart.addView(legend);
        List<Sub> byClass = new ArrayList<>(all);
        Collections.sort(byClass, (a, b) -> Double.compare(b.cls, a.cls));
        for (Sub s : byClass) chart.addView(subjectRow(s));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(this, 12);
        chart.setLayoutParams(clp);
        body.addView(chart);

        // ── Класс в цифрах ────────────────────────────────────────────────
        LinearLayout facts = Ui.card(this);
        facts.addView(Ui.text(this, "Класс в цифрах", 16, Ui.TEXT, true));
        facts.addView(statLine("Средний балл класса", String.format(Locale.US, "%.2f", classAll), Ui.TEXT));
        if (bestClass != null) facts.addView(statLine("Лучший предмет класса",
                bestClass.name + " · " + String.format(Locale.US, "%.2f", bestClass.cls), Ui.GREEN));
        if (worstClass != null) facts.addView(statLine("Слабое место класса",
                worstClass.name + " · " + String.format(Locale.US, "%.2f", worstClass.cls), Ui.RED));
        int high = 0;
        for (Sub s : all) if (s.cls >= 4.5) high++;
        facts.addView(statLine("Предметов со средним ≥ 4.5", high + " из " + all.size(), Ui.TEXT));
        facts.addView(statLine("Твой средний", String.format(Locale.US, "%.2f", myMean), ThemeManager.accent(this)));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = Ui.dp(this, 12);
        facts.setLayoutParams(flp);
        body.addView(facts);

        TextView footer = Ui.text(this, "Источник: «Сетевой город» · средние по предметам за текущий период. Данные только для сравнения, не официальная аттестация.",
                10, Ui.SECONDARY, false);
        footer.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4), 0);
        body.addView(footer);
    }

    private TextView statLine(String label, String value, int valueColor) {
        TextView t = Ui.text(this, label + ": " + value, 13, valueColor, false);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        return t;
    }

    private View dot(int color, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, Ui.dp(this, 12), 0);
        View d = new View(this);
        d.setBackground(Ui.round(this, color, 4));
        row.addView(d, new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8)));
        TextView t = Ui.text(this, " " + label, 11, Ui.SECONDARY, false);
        row.addView(t);
        return row;
    }

    private View miniCard(String title, List<Sub> sorted, boolean positive, int limit) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.round(this, 0xFFFFFFFF, 18));
        c.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        c.addView(Ui.text(this, title, 13, Ui.TEXT, true));
        int added = 0;
        for (int i = 0; i < sorted.size() && added < limit; i++) {
            Sub s = positive ? sorted.get(i) : sorted.get(sorted.size() - 1 - i);
            if (positive && s.diff() <= 0.05) break;
            if (!positive && s.diff() >= -0.05) break;
            String val = (s.diff() > 0 ? "+" : "") + String.format(Locale.US, "%.1f", s.diff());
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, Ui.dp(this, 8), 0, 0);
            TextView n = Ui.text(this, s.name, 12, Ui.TEXT, true);
            n.setMaxLines(1);
            row.addView(n);
            TextView v = Ui.text(this, val, 13, positive ? Ui.GREEN : Ui.RED, true);
            row.addView(v);
            c.addView(row);
            added++;
        }
        if (added == 0) {
            TextView z = Ui.text(this, "Нет данных для сравнения", 11, Ui.SECONDARY, false);
            z.setPadding(0, Ui.dp(this, 8), 0, 0);
            c.addView(z);
        }
        return c;
    }

    /** Одна строка-диаграмма: две горизонтальные полосы в масштабе 1–5. */
    private View subjectRow(Sub s) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Ui.text(this, s.name, 14, Ui.TEXT, true);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(name);
        if (s.compared() && Math.abs(s.diff()) > 0.05) {
            String d = (s.diff() > 0 ? "+" : "−") + String.format(Locale.US, "%.2f", Math.abs(s.diff()));
            TextView b = Ui.text(this, d, 12, s.diff() > 0 ? Ui.GREEN : Ui.RED, true);
            b.setBackground(Ui.round(this, s.diff() > 0 ? 0x2242B883 : 0x22E05252, 10));
            b.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
            top.addView(b);
        } else {
            top.addView(Ui.text(this, s.mine < 0 ? "нет твоих оценок" : "как класс", 11, Ui.SECONDARY, false));
        }
        box.addView(top);

        box.addView(bar("класс", s.cls, 0xFF2F80ED));
        box.addView(bar("ты", s.mine, 0xFFE6A100));
        return box;
    }

    private View bar(String label, double value, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 4), 0, 0);
        TextView l = Ui.text(this, label, 10, Ui.SECONDARY, true);
        row.addView(l, new LinearLayout.LayoutParams(Ui.dp(this, 40), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(Ui.round(this, 0xFFF0EAD8, 6));
        row.addView(track, new LinearLayout.LayoutParams(0, Ui.dp(this, 10), 1f));
        double ratio = value <= 0 ? 0 : Math.max(0.02, Math.min(1, value / 5.0));
        View fill = new View(this);
        fill.setBackground(Ui.round(this, color, 6));
        track.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, (float) ratio));
        View rest = new View(this);
        track.addView(rest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, (float) (1 - ratio)));
        TextView v = Ui.text(this, value <= 0 ? "—" : String.format(Locale.US, "%.2f", value), 11, Ui.TEXT, true);
        v.setGravity(Gravity.END);
        row.addView(v, new LinearLayout.LayoutParams(Ui.dp(this, 48), ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** Простая круговая диаграмма: доля от максимума 5. */
    static class DonutView extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float value;
        private String label = "";

        DonutView(Context c) {
            super(c);
            bg.setStyle(Paint.Style.STROKE);
            bg.setStrokeWidth(Ui.dp(c, 11));
            bg.setColor(0xFFEDE7D7);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeWidth(Ui.dp(c, 11));
            arc.setStrokeCap(Paint.Cap.ROUND);
            arc.setColor(ThemeManager.accent(c));
            text.setColor(Ui.TEXT);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setTextSize(Ui.dp(c, 24));
            sub.setColor(Ui.SECONDARY);
            sub.setTextAlign(Paint.Align.CENTER);
            sub.setTextSize(Ui.dp(c, 10));
        }

        void setValue(double v, String label) {
            this.value = (float) v;
            this.label = label;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - Ui.dp(getContext(), 8);
            android.graphics.RectF box = new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
            canvas.drawArc(box, 0, 360, false, bg);
            float sweep = Math.max(0, Math.min(1, value / 5f)) * 360f;
            canvas.drawArc(box, -90, sweep, false, arc);
            canvas.drawText(String.format(Locale.US, "%.2f", value), cx, cy + Ui.dp(getContext(), 7), text);
            canvas.drawText(label, cx, cy + Ui.dp(getContext(), 24), sub);
        }
    }
}
