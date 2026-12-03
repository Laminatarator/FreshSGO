package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Отчёт об успеваемости и посещаемости с выбором триместра. */
public class ReportActivity extends Activity {

    private static final String TAG = "FreshSGO";
    private static final String[] MONTHS = {"января", "февраля", "марта", "апреля", "мая",
            "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout content;
    private LinearLayout termRow;
    private View loading;
    private TextView periodView;

    private String base;
    private String token;
    private long studentId;

    private final List<TermInfo> terms = new ArrayList<>();
    private int selectedTerm = 0;

    static class TermInfo {
        long id;
        String name;
        String start;
        String end;
    }

    static class MarkRec {
        String subject;
        String mark;
        String date;
        String name;
        String type;
        double weight;
    }

    static class AbsRec {
        String date;
        String subject;
        String type;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_report);
        ThemeManager.apply(this);
        new android.os.Handler(getMainLooper()).postDelayed(() -> ThemeManager.apply(this), 900);

        base = Store.base(this);
        token = Store.get(this, "token", "");
        studentId = Store.getLong(this, "studentId", -1);

        content = findViewById(R.id.reportContent);
        termRow = findViewById(R.id.reportTermRow);
        loading = findViewById(R.id.reportLoading);
        periodView = findViewById(R.id.reportPeriod);

        findViewById(R.id.reportBack).setOnClickListener(v -> finish());
        loadTerms();
    }

    private void loadTerms() {
        new Thread(() -> {
            List<TermInfo> list = new ArrayList<>();
            try {
                long yearId = 0;
                JSONArray years = SgoApi.education(base, token, studentId);
                if (years.length() > 0) {
                    JSONObject y = years.optJSONObject(0);
                    JSONObject sy = y == null ? null : y.optJSONObject("schoolyear");
                    yearId = sy != null ? sy.optLong("id", 0) : (y == null ? 0 : y.optLong("id", 0));
                }
                if (yearId > 0) {
                    JSONArray arr = SgoApi.terms(base, token, studentId, yearId);
                    list = parseTerms(arr);
                }
            } catch (Exception e) {
                Log.w(TAG, "terms failed", e);
            }
            final List<TermInfo> result = list;
            ui.post(() -> {
                terms.clear();
                terms.addAll(result);
                if (terms.isEmpty()) {
                    TermInfo fallback = new TermInfo();
                    fallback.name = "Текущий период";
                    terms.add(fallback);
                }
                buildTermBar();
                selectDefaultTerm();
            });
        }).start();
    }

    private static List<TermInfo> parseTerms(JSONArray arr) {
        List<TermInfo> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject t = arr.optJSONObject(i);
            if (t == null) {
                continue;
            }
            TermInfo info = new TermInfo();
            info.id = t.optLong("id", t.optLong("termId", 0));
            info.name = clean(t, "name");
            if (info.name.isEmpty()) {
                info.name = clean(t, "termName");
            }
            if (info.name.isEmpty()) {
                info.name = clean(t, "periodName");
            }
            info.start = clean(t, "startDate");
            info.end = clean(t, "endDate");
            JSONObject period = t.optJSONObject("period");
            if (period != null) {
                if (info.name.isEmpty()) {
                    info.name = clean(period, "name");
                }
                if (info.start.isEmpty()) {
                    info.start = clean(period, "startDate");
                }
                if (info.end.isEmpty()) {
                    info.end = clean(period, "endDate");
                }
            }
            if (info.name.isEmpty()) {
                info.name = "Период " + (i + 1);
            }
            if (info.start.length() > 10) {
                info.start = info.start.substring(0, 10);
            }
            if (info.end.length() > 10) {
                info.end = info.end.substring(0, 10);
            }
            out.add(info);
        }
        return out;
    }

    private void buildTermBar() {
        termRow.removeAllViews();
        for (int i = 0; i < terms.size(); i++) {
            final int index = i;
            TermInfo t = terms.get(i);
            TextView chip = Ui.text(this, t.name, 13, Ui.TEXT, false);
            chip.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                selectedTerm = index;
                styleTermChips();
                loadReport(terms.get(index));
            });
            termRow.addView(chip);
        }
        styleTermChips();
    }

    private void styleTermChips() {
        for (int i = 0; i < termRow.getChildCount() && i < terms.size(); i++) {
            View v = termRow.getChildAt(i);
            if (!(v instanceof TextView)) {
                continue;
            }
            TextView chip = (TextView) v;
            boolean sel = i == selectedTerm;
            chip.setBackground(Ui.round(this, sel ? 0xFFFFD60A : 0xFFFFF7DA, 14));
            chip.setTextColor(sel ? 0xFF1F1B0A : 0xFF7A7059);
            chip.setTypeface(sel ? android.graphics.Typeface.DEFAULT_BOLD
                    : android.graphics.Typeface.DEFAULT);
        }
    }

    private void selectDefaultTerm() {
        String today = fmtIso(Calendar.getInstance());
        int idx = -1;
        for (int i = 0; i < terms.size(); i++) {
            TermInfo t = terms.get(i);
            if (!t.start.isEmpty() && !t.end.isEmpty()
                    && today.compareTo(t.start) >= 0 && today.compareTo(t.end) <= 0) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            idx = terms.size() - 1;
        }
        selectedTerm = Math.max(0, idx);
        styleTermChips();
        loadReport(terms.get(selectedTerm));
    }

    private void loadReport(final TermInfo term) {
        loading.setVisibility(View.VISIBLE);
        content.removeAllViews();
        final Calendar today = Calendar.getInstance();
        final String todayIso = fmtIso(today);
        final String startIso = term.start;
        final String endIso = term.end;

        new Thread(() -> {
            try {
                JSONArray meetings = new JSONArray();
                JSONArray marksArr = new JSONArray();
                if (!startIso.isEmpty() && !endIso.isEmpty()) {
                    String end = endIso.compareTo(todayIso) > 0 ? todayIso : endIso;
                    if (startIso.compareTo(end) <= 0) {
                        meetings = SgoApi.classmeetings(base, token, studentId, startIso, end);
                        List<Long> ids = collectIds(meetings);
                        if (!ids.isEmpty()) {
                            marksArr = SgoApi.assignments(base, token, studentId, ids);
                        }
                    }
                } else {
                    marksArr = SgoApi.currentTermAssignments(base, token, studentId);
                    Calendar sep = Calendar.getInstance();
                    int y = sep.get(Calendar.YEAR);
                    if (sep.get(Calendar.MONTH) < Calendar.SEPTEMBER) {
                        y--;
                    }
                    sep.set(y, Calendar.SEPTEMBER, 1);
                    meetings = SgoApi.classmeetings(base, token, studentId, fmtIso(sep), todayIso);
                }

                Map<String, List<MarkRec>> bySubject = new LinkedHashMap<>();
                int marksCount = 0;
                double sum = 0;
                double weightSum = 0;
                for (int i = 0; i < marksArr.length(); i++) {
                    JSONObject a = marksArr.optJSONObject(i);
                    if (a == null) {
                        continue;
                    }
                    String mark = markOf(a);
                    if (mark.isEmpty()) {
                        continue;
                    }
                    MarkRec rec = new MarkRec();
                    rec.subject = clean(a, "subjectName");
                    rec.mark = mark;
                    String date = clean(a, "resultDate");
                    if (date.isEmpty()) {
                        date = clean(a, "dueDate");
                    }
                    rec.date = date;
                    rec.name = Ui.stripHtml(clean(a, "assignmentName"));
                    rec.type = clean(a, "assignmentTypeName");
                    Double w = numberOf(a, "weight");
                    rec.weight = (w == null || w <= 0) ? 1 : w;
                    List<MarkRec> list = bySubject.get(rec.subject);
                    if (list == null) {
                        list = new ArrayList<>();
                        bySubject.put(rec.subject, list);
                    }
                    list.add(rec);
                    marksCount++;
                    Double mv = numberOf(a, "result");
                    if (mv != null) {
                        sum += mv * rec.weight;
                        weightSum += rec.weight;
                    }
                }

                List<AbsRec> absences = new ArrayList<>();
                int lessons = 0;
                for (int i = 0; i < meetings.length(); i++) {
                    JSONObject m = meetings.optJSONObject(i);
                    if (m == null) {
                        continue;
                    }
                    lessons++;
                    String att = clean(m, "attendance");
                    if (!att.isEmpty()) {
                        AbsRec rec = new AbsRec();
                        rec.date = clean(m, "day");
                        rec.subject = clean(m, "subjectName");
                        rec.type = att;
                        absences.add(rec);
                    }
                }

                final Map<String, List<MarkRec>> bySubjectFinal = bySubject;
                final List<AbsRec> absFinal = absences;
                final int lessonsFinal = lessons;
                final int marksFinal = marksCount;
                final double avgFinal = weightSum > 0 ? sum / weightSum : 0;

                String period = term.name;
                if (!startIso.isEmpty() && !endIso.isEmpty()) {
                    period = period + " · " + dateShort(startIso) + " – " + dateShort(endIso);
                }

                final String periodFinal = period;
                ui.post(() -> {
                    loading.setVisibility(View.GONE);
                    periodView.setText(periodFinal);
                    render(bySubjectFinal, absFinal, lessonsFinal, marksFinal, avgFinal);
                    if (getIntent().getBooleanExtra("autoPdf", false)) {
                        try {
                            String mode = getIntent().getStringExtra("pdfMode");
                            if (mode == null || mode.isEmpty()) {
                                mode = "all";
                            }
                            android.net.Uri pdfUri = PdfReports.build(this, periodFinal, mode,
                                    bySubjectFinal, absFinal, lessonsFinal, marksFinal, avgFinal);
                            Notifier.reportReady(this, pdfUri, "Отчёт готов");
                            Toast.makeText(this, "PDF сохранён в Загрузки/FreshSGO — откройте из уведомления",
                                    Toast.LENGTH_LONG).show();
                            finish();
                        } catch (Exception pdfError) {
                            Log.w(TAG, "pdf failed", pdfError);
                            Toast.makeText(this, "Не удалось сохранить PDF", Toast.LENGTH_LONG).show();
                        }
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "report failed", e);
                ui.post(() -> {
                    loading.setVisibility(View.GONE);
                    content.addView(Ui.text(this, "Не удалось построить отчёт", 14, Ui.RED, true));
                });
            }
        }).start();
    }

    private static List<Long> collectIds(JSONArray meetings) {
        List<Long> ids = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int i = 0; i < meetings.length(); i++) {
            JSONObject m = meetings.optJSONObject(i);
            if (m == null) {
                continue;
            }
            JSONArray arr = m.optJSONArray("assignmentId");
            if (arr == null) {
                continue;
            }
            for (int j = 0; j < arr.length(); j++) {
                long id = arr.optLong(j, 0);
                if (id > 0 && seen.add(id)) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    private void render(Map<String, List<MarkRec>> bySubject, List<AbsRec> absences,
                        int lessons, int marks, double avg) {
        content.removeAllViews();

        LinearLayout summary = Ui.card(this);
        summary.addView(Ui.text(this, "Сводка", 12, Ui.SECONDARY, true));
        TextView avgView = Ui.text(this, String.format(Locale.US, "%.2f", avg), 26, Ui.TEXT, true);
        avgView.setPadding(0, Ui.dp(this, 2), 0, 0);
        summary.addView(avgView);
        summary.addView(Ui.text(this, "средневзвешенный балл · " + marks + " "
                + plural(marks, "оценка", "оценки", "оценок"), 12, Ui.SECONDARY, false));
        int absent = absences.size();
        String attLine = "Уроков: " + lessons + " · пропусков: " + absent;
        if (lessons > 0) {
            int pct = Math.round((lessons - absent) * 100f / lessons);
            attLine += " · посещаемость " + pct + "%";
        }
        TextView att = Ui.text(this, attLine, 12, Ui.SECONDARY, false);
        att.setPadding(0, Ui.dp(this, 6), 0, 0);
        summary.addView(att);
        content.addView(summary);

        TextView title = Ui.text(this, "Оценки по предметам", 17, Ui.TEXT, true);
        title.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), 0, Ui.dp(this, 6));
        content.addView(title);
        TextView hint = Ui.text(this, "Нажмите на оценку — покажу дату и задание", 12, Ui.SECONDARY, false);
        hint.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 8));
        content.addView(hint);

        if (bySubject.isEmpty()) {
            content.addView(Ui.text(this, "Оценок за период нет", 13, Ui.SECONDARY, false));
        }

        for (Map.Entry<String, List<MarkRec>> e : bySubject.entrySet()) {
            LinearLayout card = Ui.card(this);
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView name = Ui.text(this, e.getKey(), 15, Ui.TEXT, true);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            head.addView(name);
            double subjSum = 0;
            double subjWeight = 0;
            for (MarkRec rec : e.getValue()) {
                Double mv = parseMark(rec.mark);
                if (mv != null) {
                    subjSum += mv * rec.weight;
                    subjWeight += rec.weight;
                }
            }
            if (subjWeight > 0) {
                TextView avgChip = Ui.chip(this, "ср. " + String.format(Locale.US, "%.2f", subjSum / subjWeight),
                        0xFFF4F7FB, 0xFF5C4A00, 11);
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                alp.rightMargin = Ui.dp(this, 6);
                avgChip.setLayoutParams(alp);
                head.addView(avgChip);
            }

            int cnt = 0;
            for (AbsRec a : absences) {
                if (a.subject.equals(e.getKey())) {
                    cnt++;
                }
            }
            if (cnt > 0) {
                head.addView(Ui.chip(this, "пропусков: " + cnt, 0xFFFDE7E7, Ui.RED, 11));
            }
            card.addView(head);

            LinearLayout rows = new LinearLayout(this);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.setPadding(0, Ui.dp(this, 8), 0, 0);
            LinearLayout row = null;
            int perRow = 0;
            for (MarkRec rec : e.getValue()) {
                if (row == null || perRow >= 6) {
                    row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setPadding(0, 0, 0, Ui.dp(this, 4));
                    rows.addView(row);
                    perRow = 0;
                }
                TextView chip = Ui.chip(this, rec.mark, Ui.markBg(rec.mark), Ui.markColor(rec.mark), 14);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Ui.dp(this, 6);
                chip.setLayoutParams(lp);
                chip.setOnClickListener(v -> showMark(rec));
                row.addView(chip);
                perRow++;
            }
            card.addView(rows);

            TextView tail = Ui.text(this, "Нажмите на оценку для подробностей", 10, Ui.SECONDARY, false);
            tail.setPadding(0, Ui.dp(this, 6), 0, 0);
            card.addView(tail);
            content.addView(card);
        }

        TextView absTitle = Ui.text(this, "Пропуски", 17, Ui.TEXT, true);
        absTitle.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), 0, Ui.dp(this, 6));
        content.addView(absTitle);

        if (absences.isEmpty()) {
            TextView none = Ui.text(this, "Пропусков нет", 13, Ui.SECONDARY, false);
            none.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 10));
            content.addView(none);
        } else {
            for (AbsRec a : absences) {
                LinearLayout card = Ui.card(this);
                card.addView(Ui.text(this, dateText(a.date) + " · " + a.subject, 14, Ui.TEXT, true));
                card.addView(Ui.text(this, "Отметка: " + a.type, 12, Ui.SECONDARY, false));
                content.addView(card);
            }
        }
    }

    private void showMark(MarkRec rec) {
        StringBuilder sb = new StringBuilder();
        sb.append("Дата: ").append(dateText(rec.date)).append('\n');
        sb.append("Предмет: ").append(rec.subject).append('\n');
        if (!rec.name.isEmpty()) {
            sb.append("Задание: ").append(rec.name).append('\n');
        }
        if (!rec.type.isEmpty()) {
            sb.append("Тип: ").append(rec.type).append('\n');
        }
        sb.append("Вес оценки: ").append(rec.weight == Math.rint(rec.weight)
                ? String.valueOf((int) rec.weight) : String.valueOf(rec.weight));
        new AlertDialog.Builder(this)
                .setTitle("Оценка " + rec.mark)
                .setMessage(sb.toString())
                .setPositiveButton("Закрыть", null)
                .show();
    }

    /** «1 сентября» — без года, чтобы период не зависел от учебного года. */
    private static String dateShort(String iso) {
        if (iso == null || iso.length() < 10) {
            return iso == null ? "" : iso;
        }
        try {
            int d = Integer.parseInt(iso.substring(8, 10));
            int m = Integer.parseInt(iso.substring(5, 7)) - 1;
            return d + " " + MONTHS[m];
        } catch (Exception e) {
            return iso;
        }
    }

    private static String dateText(String iso) {
        if (iso == null || iso.length() < 10) {
            return iso == null ? "" : iso;
        }
        try {
            int d = Integer.parseInt(iso.substring(8, 10));
            int m = Integer.parseInt(iso.substring(5, 7)) - 1;
            int y = Integer.parseInt(iso.substring(0, 4));
            return d + " " + MONTHS[m] + " " + y;
        } catch (Exception e) {
            return iso;
        }
    }

    private static String fmtIso(Calendar c) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    private static Double parseMark(String mark) {
        if (mark == null || mark.isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(mark.trim().replace(',', '.'));
        } catch (Exception e) {
            return null;
        }
    }

    private static String markOf(JSONObject a) {
        Object r = a.opt("result");
        if (r == null || r == JSONObject.NULL) {
            return "";
        }
        if (r instanceof Number) {
            double d = ((Number) r).doubleValue();
            return d == Math.rint(d) ? String.valueOf((int) d) : String.valueOf(d);
        }
        String s = String.valueOf(r).trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static Double numberOf(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL) {
            return null;
        }
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(v).trim().replace(',', '.'));
        } catch (Exception e) {
            return null;
        }
    }

    private static String clean(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL) {
            return "";
        }
        String s = String.valueOf(v);
        return "null".equalsIgnoreCase(s) ? "" : s.trim();
    }

    private static String plural(int n, String one, String few, String many) {
        int m10 = Math.abs(n) % 10;
        int m100 = Math.abs(n) % 100;
        if (m10 == 1 && m100 != 11) {
            return one;
        }
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) {
            return few;
        }
        return many;
    }
}
