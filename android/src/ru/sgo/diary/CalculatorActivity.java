package ru.sgo.diary;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Калькулятор оценок: прогноз, песочница, матрица исходов и запас прочности. */
public class CalculatorActivity extends Activity {

    public static List<MainActivity.MarkItem> pendingMarks = new ArrayList<>();
    public static String pendingSubject = "";

    private final List<MainActivity.MarkItem> marks = new ArrayList<>();
    private boolean[] excluded = new boolean[0];
    private final List<MainActivity.MarkItem> sandbox = new ArrayList<>();
    private int sandboxWeight = 10;
    private final java.util.List<TextView> weightChips = new java.util.ArrayList<>();
    private boolean weighted = true;

    private TextView avgView;
    private TextView gradeView;
    private ScaleView scaleView;
    private LinearLayout matrixBox;
    private LinearLayout marksRow;
    private TextView marksTitle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.apply(this);
        marks.clear();
        for (MainActivity.MarkItem m : pendingMarks) {
            marks.add(m);
        }
        excluded = new boolean[marks.size()];
        subject = pendingSubject;

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(ThemeManager.bg(this));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "‹", 30, ThemeManager.dark(this), false);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView title = Ui.text(this, subject, 18, Ui.TEXT, true);
        header.addView(title);
        root.addView(header);

        TextView subtitle = Ui.text(this, "Прогноз и песочница оценок", 12, Ui.SECONDARY, false);
        subtitle.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 10));
        root.addView(subtitle);

        LinearLayout forecast = card(root);
        forecast.addView(Ui.text(this, "Прогноз среднего балла", 12, Ui.SECONDARY, false));
        LinearLayout bigRow = new LinearLayout(this);
        bigRow.setOrientation(LinearLayout.HORIZONTAL);
        bigRow.setGravity(Gravity.CENTER_VERTICAL);
        avgView = Ui.text(this, "", 34, Ui.TEXT, true);
        bigRow.addView(avgView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        gradeView = Ui.text(this, "", 18, Color.WHITE, true);
        gradeView.setGravity(Gravity.CENTER);
        gradeView.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        bigRow.addView(gradeView);
        forecast.addView(bigRow);

        scaleView = new ScaleView(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 54));
        slp.topMargin = Ui.dp(this, 6);
        scaleView.setLayoutParams(slp);
        forecast.addView(scaleView);

        LinearLayout toggle = new LinearLayout(this);
        toggle.setOrientation(LinearLayout.HORIZONTAL);
        toggle.setPadding(0, Ui.dp(this, 8), 0, 0);
        TextView weightedChip = Ui.text(this, "Взвешенный", 13, 0xFF1F1B0A, true);
        weightedChip.setGravity(Gravity.CENTER);
        weightedChip.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        TextView plainChip = Ui.text(this, "Без веса", 13, Ui.SECONDARY, false);
        plainChip.setGravity(Gravity.CENTER);
        plainChip.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        toggle.addView(weightedChip);
        toggle.addView(plainChip);
        forecast.addView(toggle);
        weightedChip.setOnClickListener(v -> {
            weighted = true;
            weightedChip.setBackground(Ui.round(this, ThemeManager.light(this), 14));
            weightedChip.setTextColor(Ui.TEXT);
            plainChip.setBackgroundColor(0x00000000);
            plainChip.setTextColor(Ui.SECONDARY);
            refresh();
        });
        plainChip.setOnClickListener(v -> {
            weighted = false;
            plainChip.setBackground(Ui.round(this, ThemeManager.light(this), 14));
            plainChip.setTextColor(Ui.TEXT);
            weightedChip.setBackgroundColor(0x00000000);
            weightedChip.setTextColor(Ui.SECONDARY);
            refresh();
        });
        weightedChip.setBackground(Ui.round(this, ThemeManager.light(this), 14));

        LinearLayout sandboxCard = card(root);
        sandboxCard.addView(Ui.text(this, "Добавить оценки в песочницу", 12, Ui.SECONDARY, false));
        TextView weightLabel = Ui.text(this, "Вес новой оценки", 11, Ui.SECONDARY, false);
        weightLabel.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        sandboxCard.addView(weightLabel);
        HorizontalScrollView weightScroll = new HorizontalScrollView(this);
        LinearLayout weights = new LinearLayout(this);
        weights.setOrientation(LinearLayout.HORIZONTAL);
        weights.setPadding(0, 0, 0, Ui.dp(this, 8));
        for (int w = 10; w <= 100; w += 10) {
            final int weight = w;
            TextView chip = Ui.text(this, String.valueOf(w), 14, Ui.SECONDARY, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            chip.setLayoutParams(lp);
            chip.setBackground(Ui.round(this, 0xFFF1ECE0, 14));
            weights.addView(chip);
            weightChips.add(chip);
            if (w == sandboxWeight) {
                chip.setBackground(Ui.round(this, ThemeManager.accent(this), 14));
                chip.setTextColor(ThemeManager.onAccent(this));
            }
            chip.setOnClickListener(v -> {
                sandboxWeight = weight;
                styleWeightChips();
                refresh();
            });
        }
        weightScroll.addView(weights);
        sandboxCard.addView(weightScroll);

        LinearLayout grades = new LinearLayout(this);
        grades.setOrientation(LinearLayout.HORIZONTAL);
        int[] gradeValues = {5, 4, 3, 2};
        int[] gradeColors = {0xFF2E7D32, 0xFF1565C0, 0xFFE08B00, 0xFFC62828};
        for (int i = 0; i < gradeValues.length; i++) {
            final int value = gradeValues[i];
            TextView b = Ui.text(this, String.valueOf(value), 24, Color.WHITE, true);
            b.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f);
            lp.rightMargin = Ui.dp(this, 8);
            b.setLayoutParams(lp);
            GradientDrawable bg = Ui.round(this, gradeColors[i], 14);
            b.setBackground(bg);
            grades.addView(b);
            b.setOnClickListener(v -> {
                sandbox.add(new MainActivity.MarkItem(value, sandboxWeight));
                refresh();
            });
        }
        sandboxCard.addView(grades);

        LinearLayout matrixCard = card(root);
        matrixCard.addView(Ui.text(this, "Матрица исходов", 12, Ui.SECONDARY, false));
        matrixBox = new LinearLayout(this);
        matrixBox.setOrientation(LinearLayout.VERTICAL);
        matrixCard.addView(matrixBox);

        LinearLayout marksCard = card(root);
        marksTitle = Ui.text(this, "Текущие оценки", 12, Ui.SECONDARY, false);
        marksCard.addView(marksTitle);
        TextView marksHint = Ui.text(this, "Нажмите на оценку, чтобы временно исключить её", 11, Ui.SECONDARY, false);
        marksHint.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 8));
        marksCard.addView(marksHint);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        marksRow = new LinearLayout(this);
        marksRow.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(marksRow);
        marksCard.addView(hsv);

        setContentView(scroll);
        refresh();
    }

    private String subject = "";

    private LinearLayout card(LinearLayout parent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        int p = Ui.dp(this, 14);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 12);
        card.setLayoutParams(lp);
        parent.addView(card);
        return card;
    }

    private void styleWeightChips() {
        for (int i = 0; i < weightChips.size(); i++) {
            TextView chip = weightChips.get(i);
            int weight = 10 * (i + 1);
            boolean selected = weight == sandboxWeight;
            chip.setBackground(Ui.round(this, selected ? ThemeManager.accent(this) : 0xFFF1ECE0, 14));
            chip.setTextColor(selected ? ThemeManager.onAccent(this) : Ui.SECONDARY);
        }
    }

    private void refresh() {
        styleWeightChips();
        double sum = 0;
        double wsum = 0;
        for (int i = 0; i < marks.size(); i++) {
            if (i < excluded.length && excluded[i]) {
                continue;
            }
            MainActivity.MarkItem m = marks.get(i);
            double w = weighted ? m.weight : 1.0;
            sum += m.value * w;
            wsum += w;
        }
        for (MainActivity.MarkItem m : sandbox) {
            double w = weighted ? m.weight : 1.0;
            sum += m.value * w;
            wsum += w;
        }
        double avg = wsum > 0 ? sum / wsum : 0;
        int activeCount = 0;
        double activeWeights = 0;
        for (int i = 0; i < marks.size(); i++) {
            if (i < excluded.length && excluded[i]) {
                continue;
            }
            activeCount++;
            activeWeights += weighted ? marks.get(i).weight : 1.0;
        }
        for (MainActivity.MarkItem m : sandbox) {
            activeCount++;
            activeWeights += weighted ? m.weight : 1.0;
        }
        double avgWeight = activeCount > 0 ? activeWeights / activeCount : 1.0;
        avgView.setText(String.format(Locale.US, "%.2f", avg));
        int forecast = gradeOf(avg);
        gradeView.setText(forecast + " итог");
        gradeView.setBackground(Ui.round(this, gradeColor(forecast), 14));
        scaleView.setAvg(avg);

        int count = marks.size() + sandbox.size();
        marksTitle.setText("Текущие оценки (" + count + ")");
        marksRow.removeAllViews();
        for (int i = 0; i < marks.size(); i++) {
            MainActivity.MarkItem m = marks.get(i);
            boolean off = i < excluded.length && excluded[i];
            TextView chip = Ui.text(this, fmtMark(m.value) + weightSuffix(m.weight), 14,
                    off ? 0xFFB0A894 : Color.WHITE, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            chip.setBackground(Ui.round(this, off ? 0xFFEDE9E0 : gradeColor((int) m.value), 12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            chip.setLayoutParams(lp);
            final int index = i;
            chip.setOnClickListener(v -> {
                // исключение/возврат оценки
                excluded[index] = !excluded[index];
                refresh();
            });
            marksRow.addView(chip);
        }
        for (MainActivity.MarkItem m : sandbox) {
            TextView chip = Ui.text(this, fmtMark(m.value) + weightSuffix(m.weight), 14, Ui.TEXT, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            chip.setBackground(Ui.roundStroke(this, 0xFFFFFFFF, 12, ThemeManager.accent(this)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                sandbox.remove(m);
                refresh();
            });
            marksRow.addView(chip);
        }

        matrixBox.removeAllViews();
        if (wsum <= 0) {
            matrixBox.addView(Ui.text(this, "Нет оценок — добавьте в песочницу", 12, Ui.SECONDARY, false));
            return;
        }
        int next = Math.min(5, forecast + 1);
        double nextThreshold = threshold(next);
        if (next > forecast && nextThreshold > 0) {
            String combo = comboFor(avg, wsum, avgWeight, next, nextThreshold);
            matrixBox.addView(Ui.text(this, "До «" + next + "»: " + combo, 13, Ui.TEXT, false));
        }
        int keep = forecast;
        double keepThreshold = threshold(keep);
        if (keepThreshold > 0) {
            int low = Math.max(2, keep - 1);
            int allowed = safetyMargin(avg, wsum, avgWeight, low, keepThreshold);
            matrixBox.addView(Ui.text(this, "Запас прочности для «" + keep + "»: можно получить "
                    + allowed + " " + plural(allowed, "оценку", "оценки", "оценок") + " ниже без потери",
                    12, Ui.SECONDARY, false));
        }
    }

    private String comboFor(double avg, double wsum, double w, int target, double threshold) {
        for (int n = 1; n <= 20; n++) {
            double newAvg = (avg * wsum + target * n * w) / (wsum + n * w);
            if (newAvg >= threshold) {
                return n + "×[" + target + "] → " + String.format(Locale.US, "%.2f", newAvg);
            }
        }
        return "пока не хватает оценок";
    }

    private int safetyMargin(double avg, double wsum, double w, int low, double threshold) {
        for (int n = 0; n <= 20; n++) {
            double newAvg = (avg * wsum + low * n * w) / (wsum + n * w);
            if (newAvg < threshold) {
                return Math.max(0, n - 1);
            }
        }
        return 20;
    }

    private static String plural(int n, String one, String few, String many) {
        int m10 = n % 10;
        int m100 = n % 100;
        if (m10 == 1 && m100 != 11) {
            return one;
        }
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) {
            return few;
        }
        return many;
    }

    private static String weightSuffix(double w) {
        if (w <= 1.0) {
            return "";
        }
        String s = String.format(Locale.US, "%.1f", w);
        if (s.endsWith(".0")) {
            s = s.substring(0, s.length() - 2);
        }
        return " ×" + s;
    }

    private static String fmtMark(double v) {
        if (Math.abs(v - Math.round(v)) < 0.01) {
            return String.valueOf((int) Math.round(v));
        }
        return String.format(Locale.US, "%.1f", v);
    }

    private static int gradeOf(double avg) {
        if (avg >= 4.6) {
            return 5;
        }
        if (avg >= 3.6) {
            return 4;
        }
        if (avg >= 2.6) {
            return 3;
        }
        return 2;
    }

    private static double threshold(int grade) {
        switch (grade) {
            case 5:
                return 4.6;
            case 4:
                return 3.6;
            case 3:
                return 2.6;
            default:
                return 0;
        }
    }

    private static int gradeColor(int grade) {
        switch (grade) {
            case 5:
                return 0xFF2E7D32;
            case 4:
                return 0xFF1565C0;
            case 3:
                return 0xFFE08B00;
            default:
                return 0xFFC62828;
        }
    }

    /** Полоса шкалы 2.0–5.0 с порогами и маркером прогноза. */
    private static class ScaleView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double avg = 0;
        private final int[] colors = {0xFFC62828, 0xFFE08B00, 0xFF1565C0, 0xFF2E7D32};

        ScaleView(Context c) {
            super(c);
        }

        void setAvg(double avg) {
            this.avg = avg;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float left = Ui.dp(getContext(), 4);
            float right = getWidth() - Ui.dp(getContext(), 4);
            float y = Ui.dp(getContext(), 16);
            float h = Ui.dp(getContext(), 8);
            float[] edges = {2.0f, 2.6f, 3.6f, 4.6f, 5.0f};
            for (int i = 0; i < 4; i++) {
                float x1 = left + (edges[i] - 2.0f) / 3.0f * (right - left);
                float x2 = left + (edges[i + 1] - 2.0f) / 3.0f * (right - left);
                paint.setColor(colors[i]);
                canvas.drawRoundRect(x1, y, x2, y + h, h / 2, h / 2, paint);
            }
            float mx = left + (float) Math.max(0, Math.min(1, (avg - 2.0) / 3.0)) * (right - left);
            paint.setColor(0xFF1F1B0A);
            canvas.drawCircle(mx, y + h / 2, h * 0.8f, paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(mx, y + h / 2, h * 0.45f, paint);
            paint.setColor(0xFF7A7059);
            paint.setTextSize(Ui.dp(getContext(), 9));
            String[] labels = {"2.0", "3: 2.60", "4: 3.60", "5: 4.60", "5.0"};
            for (int i = 0; i < labels.length; i++) {
                float x = left + (edges[i] - 2.0f) / 3.0f * (right - left);
                if (i == 0) {
                    canvas.drawText(labels[i], x, y + h + Ui.dp(getContext(), 14), paint);
                } else if (i == labels.length - 1) {
                    canvas.drawText(labels[i], x - paint.measureText(labels[i]), y + h + Ui.dp(getContext(), 14), paint);
                } else {
                    canvas.drawText(labels[i], x - paint.measureText(labels[i]) / 2, y + h + Ui.dp(getContext(), 14), paint);
                }
            }
        }
    }
}
