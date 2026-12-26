package ru.sgo.diary;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Домашний виджет FreshSGO: урок с обратным отсчётом, перемена с оценкой
 * за прошедший урок и следующий предмет, либо средневзвешенный балл недели.
 */
public class ScheduleWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_TICK = "ru.sgo.diary.action.SCHEDULE_WIDGET_TICK";
    private static final long AVG_LOOKBACK_MILLIS = 70L * 24L * 3600L * 1000L;
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        updateWidgets(context, manager, appWidgetIds);
    }

    @Override
    public void onEnabled(Context context) {
        scheduleNext(context);
    }

    @Override
    public void onDisabled(Context context) {
        cancel(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_TICK.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_DATE_CHANGED.equals(action)) {
            updateAll(context);
            return;
        }
        super.onReceive(context, intent);
    }

    /** Обновляет все экземпляры виджета на главном экране. */
    public static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, ScheduleWidgetProvider.class));
        updateWidgets(context, manager, ids);
    }

    public static void scheduleNext(Context context) {
        WidgetState state = computeState(context);
        scheduleAt(context, state.nextUpdateAt);
    }

    private static void updateWidgets(Context context, AppWidgetManager manager, int[] ids) {
        if (ids == null || ids.length == 0) {
            return;
        }
        WidgetState state = computeState(context);
        RemoteViews views = build(context, state);
        for (int id : ids) {
            manager.updateAppWidget(id, views);
        }
        scheduleAt(context, state.nextUpdateAt);
    }

    private static void scheduleAt(Context context, long when) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (when < now + 1000L) {
            when = now + 1000L;
        }
        PendingIntent pending = PendingIntent.getBroadcast(
                context, 1,
                new Intent(context, ScheduleWidgetProvider.class).setAction(ACTION_TICK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            alarm.setWindow(AlarmManager.RTC_WAKEUP, when, 30000L, pending);
        } catch (Exception ignored) {
            alarm.set(AlarmManager.RTC_WAKEUP, when, pending);
        }
    }

    private static void cancel(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) {
            return;
        }
        PendingIntent pending = PendingIntent.getBroadcast(
                context, 1,
                new Intent(context, ScheduleWidgetProvider.class).setAction(ACTION_TICK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        alarm.cancel(pending);
    }

    private static RemoteViews build(Context context, WidgetState state) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_schedule);
        int theme = ThemeManager.index(context);
        int[] backgrounds = {
                R.drawable.widget_bg_yellow, R.drawable.widget_bg_blue,
                R.drawable.widget_bg_green, R.drawable.widget_bg_purple
        };
        int foreground = ThemeManager.onAccent(context);
        int softForeground = (foreground & 0x00FFFFFF) | 0xCC000000;
        views.setInt(R.id.widgetRoot, "setBackgroundResource", backgrounds[theme]);
        views.setTextColor(R.id.widgetEyebrow, foreground);
        views.setTextColor(R.id.widgetSuffix, softForeground);
        views.setTextColor(R.id.widgetBigValue, foreground);
        views.setTextColor(R.id.widgetCountdown, foreground);
        views.setTextColor(R.id.widgetTitle, foreground);
        views.setTextColor(R.id.widgetDetail, softForeground);

        views.setTextViewText(R.id.widgetEyebrow, state.eyebrow);
        views.setTextViewText(R.id.widgetSuffix, state.suffix);
        views.setTextViewText(R.id.widgetTitle, state.title);
        String detail = state.detail == null ? "" : state.detail;
        if (state.nextLine != null && !state.nextLine.isEmpty()) {
            detail = detail.isEmpty() ? state.nextLine : detail + "\n" + state.nextLine;
        }
        views.setTextViewText(R.id.widgetDetail, detail);
        if (state.chronometer) {
            views.setViewVisibility(R.id.widgetCountdown, View.VISIBLE);
            views.setViewVisibility(R.id.widgetBigValue, View.GONE);
            views.setChronometerCountDown(R.id.widgetCountdown, true);
            views.setChronometer(R.id.widgetCountdown,
                    SystemClock.elapsedRealtime() + Math.max(1000L, state.lessonEndsIn),
                    "%s", true);
        } else {
            views.setViewVisibility(R.id.widgetCountdown, View.GONE);
            views.setViewVisibility(R.id.widgetBigValue, View.VISIBLE);
            views.setTextViewText(R.id.widgetBigValue, state.bigValue);
        }

        Intent open = new Intent(context, LoginActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(R.id.widgetRoot, PendingIntent.getActivity(
                context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return views;
    }

    private static final class Lesson {
        long id;
        long start;
        long end;
        String subject;
        String room;
    }

    private static final class WidgetState {
        String eyebrow = "FRESHSGO";
        String suffix = "";
        String title = "FreshSGO";
        String bigValue = "—";
        String detail = "";
        String nextLine = "";
        boolean chronometer;
        long lessonEndsIn;
        long nextUpdateAt;
    }

    private static WidgetState computeState(Context context) {
        long now = System.currentTimeMillis();
        WidgetState state = new WidgetState();
        state.nextUpdateAt = nextMidnight(now);
        long studentId = Store.getLong(context, "studentId", 0);
        if (studentId <= 0) {
            state.title = "Открой FreshSGO";
            state.detail = "Войди в аккаунт, чтобы видеть расписание и оценки.";
            state.nextUpdateAt = now + 30L * 60L * 1000L;
            return state;
        }

        Calendar nowCal = Calendar.getInstance();
        nowCal.setTimeInMillis(now);
        String weekStart = dayIso(mondayOf(nowCal));
        List<Lesson> lessons = lessonsForDay(context, studentId, nowCal);
        JSONArray grades = parseArray(Store.get(context, "grades_" + studentId, "[]"));
        Lesson current = null;
        Lesson previous = null;
        Lesson next = null;
        for (Lesson lesson : lessons) {
            if (lesson.start <= now && now < lesson.end) {
                current = lesson;
            }
            if (lesson.end <= now && (previous == null || lesson.end > previous.end)) {
                previous = lesson;
            }
            if (lesson.start > now && (next == null || lesson.start < next.start)) {
                next = lesson;
            }
        }

        if (current != null) {
            int number = lessons.indexOf(current) + 1;
            state.eyebrow = "УРОК " + number + " ИЗ " + lessons.size();
            state.suffix = "до перемены";
            state.title = nonEmpty(current.subject, "Урок");
            state.chronometer = true;
            state.lessonEndsIn = Math.max(1000L, current.end - now);
            StringBuilder detail = new StringBuilder()
                    .append(clock(current.start)).append("–").append(clock(current.end));
            if (!current.room.isEmpty()) {
                detail.append(" · каб. ").append(current.room);
            }
            int progress = progressPercent(current.start, current.end, now);
            state.detail = progressDots(progress) + " " + progress + "%\n" + detail;
            state.nextLine = "";
            state.nextUpdateAt = current.end + 1000L;
        } else if (previous != null && next != null && now < next.start) {
            state.eyebrow = "ПЕРЕМЕНА";
            state.suffix = "до урока";
            state.title = nonEmpty(previous.subject, "Урок") + " · " + lessonGrade(grades, previous.id);
            state.chronometer = true;
            state.lessonEndsIn = Math.max(1000L, next.start - now);
            int progress = progressPercent(previous.end, next.start, now);
            state.detail = progressDots(progress) + " " + progress + "%\nСледующий: "
                    + nonEmpty(next.subject, "Урок") + " · " + clock(next.start);
            state.nextLine = "";
            state.nextUpdateAt = next.start + 1000L;
        } else {
            WeekAverage avg = weeklyAverage(grades, nowCal);
            state.eyebrow = "СРЕДНЕЕ ЗА НЕДЕЛЮ";
            state.suffix = "с весом";
            state.title = "Итоги недели";
            if (avg != null && avg.count > 0) {
                state.bigValue = String.format(Locale.US, "%.2f", avg.average);
                state.detail = avg.range() + " · " + avg.count + " "
                        + plural(avg.count, "оценка", "оценки", "оценок");
            } else {
                state.bigValue = "—";
                state.detail = "Оценок за последнюю неделю пока нет";
            }
            if (next != null) {
                state.nextLine = "Скоро: " + nonEmpty(next.subject, "Урок") + " · " + clock(next.start);
            } else if (!lessons.isEmpty()) {
                state.nextLine = "Уроки закончились";
            } else {
                int dow = nowCal.get(Calendar.DAY_OF_WEEK);
                state.nextLine = (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY)
                        ? "Выходной" : "Сегодня уроков нет";
            }
            state.nextUpdateAt = nextMidnight(now);
        }
        return state;
    }

    private static int progressPercent(long start, long end, long now) {
        if (end <= start) {
            return 0;
        }
        long value = (now - start) * 100L / (end - start);
        return (int) Math.max(0L, Math.min(100L, value));
    }

    private static String progressDots(int percent) {
        int filled = (int) Math.round(Math.max(0, Math.min(100, percent)) / 100.0 * 8.0);
        StringBuilder result = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            result.append(i < filled ? '\u25B0' : '\u25B1');
        }
        return result.toString();
    }

    private static List<Lesson> lessonsForDay(Context context, long studentId, Calendar now) {
        List<Lesson> out = new ArrayList<>();
        String start = dayIso(mondayOf(now));
        String today = dayIso(now);
        JSONArray meetings = parseArray(Store.get(context,
                "meetings_" + studentId + "_" + start, "[]"));
        for (int i = 0; i < meetings.length(); i++) {
            JSONObject m = meetings.optJSONObject(i);
            if (m == null) {
                continue;
            }
            String day = m.optString("day", "");
            if (!day.startsWith(today)) {
                continue;
            }
            long begin = parseIso(m.optString("startTime", ""));
            long end = parseIso(m.optString("endTime", ""));
            if (begin <= 0 || end <= begin) {
                continue;
            }
            Lesson lesson = new Lesson();
            lesson.id = m.optLong("classmeetingId", 0);
            lesson.start = begin;
            lesson.end = end;
            lesson.subject = m.optString("subjectName", "").trim();
            lesson.room = m.optString("roomName", "").trim();
            out.add(lesson);
        }
        Collections.sort(out, new Comparator<Lesson>() {
            @Override
            public int compare(Lesson a, Lesson b) {
                int c = Long.compare(a.start, b.start);
                return c != 0 ? c : Long.compare(a.end, b.end);
            }
        });
        return out;
    }

    private static String lessonGrade(JSONArray grades, long meetingId) {
        Set<String> marks = new LinkedHashSet<>();
        for (int i = 0; i < grades.length(); i++) {
            JSONObject a = grades.optJSONObject(i);
            if (a == null || a.optLong("classmeetingId", 0) != meetingId) {
                continue;
            }
            String mark = GradeValue.mark(a.opt("result"));
            if (!mark.isEmpty()) {
                marks.add(mark);
            }
        }
        if (marks.isEmpty()) {
            return "—";
        }
        StringBuilder out = new StringBuilder();
        for (String mark : marks) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append(mark);
        }
        return out.toString();
    }

    private static final class WeekAverage {
        double average;
        int count;
        long weekStart;

        String range() {
            Calendar a = Calendar.getInstance();
            a.setTimeInMillis(weekStart);
            Calendar b = (Calendar) a.clone();
            b.add(Calendar.DAY_OF_MONTH, 6);
            SimpleDateFormat fmt = new SimpleDateFormat("dd.MM", Locale.US);
            return fmt.format(a.getTime()) + "–" + fmt.format(b.getTime());
        }
    }

    private static WeekAverage weeklyAverage(JSONArray grades, Calendar now) {
        long currentWeek = mondayOf(now).getTimeInMillis();
        Map<Long, double[]> sums = new HashMap<>();
        for (int i = 0; i < grades.length(); i++) {
            JSONObject a = grades.optJSONObject(i);
            if (a == null) {
                continue;
            }
            Double value = GradeValue.number(a.opt("result"));
            if (value == null || value <= 0) {
                continue;
            }
            long date = parseDate(a.optString("dueDate", ""));
            if (date <= 0) {
                continue;
            }
            Calendar d = Calendar.getInstance();
            d.setTimeInMillis(date);
            long week = mondayOf(d).getTimeInMillis();
            if (week > currentWeek || week < currentWeek - AVG_LOOKBACK_MILLIS) {
                continue;
            }
            Double weight = GradeValue.number(a.opt("weight"));
            double w = weight == null || weight <= 0 ? 1.0 : weight;
            double[] acc = sums.get(week);
            if (acc == null) {
                acc = new double[]{0.0, 0.0, 0.0};
                sums.put(week, acc);
            }
            acc[0] += value * w;
            acc[1] += w;
            acc[2] += 1.0;
        }
        long best = 0;
        double[] bestAcc = null;
        for (Map.Entry<Long, double[]> e : sums.entrySet()) {
            if (e.getKey() <= currentWeek && e.getKey() > best) {
                best = e.getKey();
                bestAcc = e.getValue();
            }
        }
        if (bestAcc == null || bestAcc[1] <= 0) {
            return null;
        }
        WeekAverage result = new WeekAverage();
        result.average = bestAcc[0] / bestAcc[1];
        result.count = (int) bestAcc[2];
        result.weekStart = best;
        return result;
    }

    private static JSONArray parseArray(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new JSONArray();
        }
        try {
            return new JSONArray(raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static Calendar mondayOf(Calendar src) {
        Calendar c = (Calendar) src.clone();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        int dow = c.get(Calendar.DAY_OF_WEEK);
        int shift = dow == Calendar.SUNDAY ? -6 : Calendar.MONDAY - dow;
        c.add(Calendar.DAY_OF_MONTH, shift);
        return c;
    }

    private static long nextMidnight(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.add(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 5);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static String dayIso(Calendar c) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    private static long parseIso(String value) {
        if (value == null || value.length() < 19) {
            return 0;
        }
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            fmt.setLenient(false);
            return fmt.parse(value.substring(0, 19)).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    private static long parseDate(String value) {
        if (value == null || value.length() < 10) {
            return 0;
        }
        try {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            fmt.setLenient(false);
            return fmt.parse(value.substring(0, 10)).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    private static String clock(long millis) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(millis));
    }

    private static String nonEmpty(String value, String fallback) {
        return value == null || value.isEmpty() ? fallback : value;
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
