package ru.sgo.diary;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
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
    private static final int MODE_LESSON = 0;
    private static final int MODE_BREAK = 1;
    private static final int MODE_AVERAGE = 2;
    private static final int MODE_NO_SESSION = 3;
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        updateWidgets(context, manager, appWidgetIds, false);
    }

    @Override
    public void onEnabled(Context context) {
        scheduleNext(context);
    }

    @Override
    public void onDisabled(Context context) {
        cancelIfEmpty(context);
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
        int[] wide = manager.getAppWidgetIds(new ComponentName(context, ScheduleWidgetProvider.class));
        int[] square = manager.getAppWidgetIds(new ComponentName(context, ScheduleWidgetSquareProvider.class));
        updateWidgets(context, manager, wide, false);
        updateWidgets(context, manager, square, true);
    }

    public static void scheduleNext(Context context) {
        WidgetState state = computeState(context);
        scheduleAt(context, state.nextUpdateAt);
    }

    static void updateWidgets(Context context, AppWidgetManager manager, int[] ids, boolean square) {
        if (ids == null || ids.length == 0) {
            return;
        }
        WidgetState state = computeState(context);
        RemoteViews views = square ? buildSquare(context, state) : buildWide(context, state);
        for (int id : ids) {
            manager.updateAppWidget(id, views);
        }
        scheduleAt(context, state.nextUpdateAt);
    }

    static void cancelIfEmpty(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] wide = manager.getAppWidgetIds(new ComponentName(context, ScheduleWidgetProvider.class));
        int[] square = manager.getAppWidgetIds(new ComponentName(context, ScheduleWidgetSquareProvider.class));
        if ((wide == null || wide.length == 0) && (square == null || square.length == 0)) {
            cancel(context);
        }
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

    private static RemoteViews buildWide(Context context, WidgetState state) {
        int[] backgrounds = {
                R.drawable.widget_bg_yellow, R.drawable.widget_bg_blue,
                R.drawable.widget_bg_green, R.drawable.widget_bg_purple,
                R.drawable.widget_bg_dark
        };
        int background = backgrounds[ThemeManager.index(context)];
        int foreground = ThemeManager.widgetForeground(context);
        int soft = (foreground & 0x00FFFFFF) | 0xCC000000;
        RemoteViews views;
        int clickId;
        if (state.mode == MODE_LESSON) {
            views = new RemoteViews(context.getPackageName(), R.layout.widget_wide_lesson);
            clickId = R.id.wideLessonRoot;
            views.setInt(clickId, "setBackgroundResource", background);
            views.setTextColor(R.id.wideLessonLabel, foreground);
            views.setTextColor(R.id.wideLessonSubject, foreground);
            views.setTextColor(R.id.wideLessonCountdown, foreground);
            views.setTextViewText(R.id.wideLessonLabel, state.eyebrow);
            views.setTextViewText(R.id.wideLessonSubject, state.subject);
            views.setTextViewText(R.id.wideLessonBubble,
                    state.bubble + (state.progressLine.isEmpty() ? "" : "\n" + state.progressLine));
            views.setChronometerCountDown(R.id.wideLessonCountdown, true);
            views.setChronometer(R.id.wideLessonCountdown,
                    SystemClock.elapsedRealtime() + Math.max(1000L, state.lessonEndsIn), "%s", true);
        } else if (state.mode == MODE_BREAK) {
            views = new RemoteViews(context.getPackageName(), R.layout.widget_wide_break);
            clickId = R.id.wideBreakRoot;
            views.setInt(clickId, "setBackgroundResource", background);
            views.setTextColor(R.id.wideBreakGrade, foreground);
            views.setTextColor(R.id.wideBreakSubject,
                    ThemeManager.index(context) == 0 ? 0xFFC62828 : foreground);
            views.setTextColor(R.id.wideBreakNextLabel, foreground);
            views.setTextColor(R.id.wideBreakNextName, foreground);
            views.setTextColor(R.id.wideBreakCountdown, foreground);
            views.setTextViewText(R.id.wideBreakGrade, state.grade.isEmpty() ? "—" : state.grade);
            views.setTextViewText(R.id.wideBreakSubject, state.subject);
            views.setTextViewText(R.id.wideBreakNextLabel, "Следующий урок:");
            views.setTextViewText(R.id.wideBreakNextName, state.nextLesson);
            views.setChronometerCountDown(R.id.wideBreakCountdown, true);
            views.setChronometer(R.id.wideBreakCountdown,
                    SystemClock.elapsedRealtime() + Math.max(1000L, state.lessonEndsIn), "до урока %s", true);
        } else {
            views = new RemoteViews(context.getPackageName(), R.layout.widget_wide_weekend);
            clickId = R.id.wideWeekendRoot;
            views.setInt(clickId, "setBackgroundResource", background);
            views.setTextColor(R.id.wideAverageLabel, foreground);
            views.setTextColor(R.id.wideAverageValue, foreground);
            views.setTextColor(R.id.wideAverageDetail, soft);
            boolean noSession = state.mode == MODE_NO_SESSION;
            views.setTextViewText(R.id.wideSpeech,
                    noSession ? "Привет!" : nonEmpty(state.greeting, "Приятного отдыха!"));
            views.setTextViewText(R.id.wideAverageLabel,
                    noSession ? "FreshSGO" : "Средняя за неделю");
            views.setTextViewText(R.id.wideAverageValue, noSession ? "—" : state.bigValue);
            String caption = state.detail == null ? "" : state.detail;
            views.setTextViewText(R.id.wideAverageDetail, caption);
            Bitmap mascot = mascotBitmap(context);
            if (mascot != null) {
                views.setImageViewBitmap(R.id.wideMascot, mascot);
            }
        }

        Intent open = new Intent(context, LoginActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(clickId, PendingIntent.getActivity(
                context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return views;
    }

    private static RemoteViews buildSquare(Context context, WidgetState state) {
        int[] backgrounds = {
                R.drawable.widget_bg_yellow, R.drawable.widget_bg_blue,
                R.drawable.widget_bg_green, R.drawable.widget_bg_purple,
                R.drawable.widget_bg_dark
        };
        int background = backgrounds[ThemeManager.index(context)];
        int foreground = ThemeManager.widgetForeground(context);
        int soft = (foreground & 0x00FFFFFF) | 0xCC000000;
        RemoteViews views;
        int clickId;
        if (state.mode == MODE_LESSON) {
            views = new RemoteViews(context.getPackageName(), R.layout.widget_square_lesson);
            clickId = R.id.sqLessonRoot;
            views.setInt(clickId, "setBackgroundResource", background);
            views.setTextColor(R.id.sqLessonSubject, foreground);
            views.setTextColor(R.id.sqLessonCountdown, foreground);
            views.setTextViewText(R.id.sqLessonSubject, state.subject);
            views.setTextViewText(R.id.sqLessonBubble, state.bubble);
            views.setChronometerCountDown(R.id.sqLessonCountdown, true);
            views.setChronometer(R.id.sqLessonCountdown,
                    SystemClock.elapsedRealtime() + Math.max(1000L, state.lessonEndsIn), "%s", true);
        } else if (state.mode == MODE_BREAK) {
            views = new RemoteViews(context.getPackageName(), R.layout.widget_square_break);
            clickId = R.id.sqBreakRoot;
            views.setInt(clickId, "setBackgroundResource", background);
            views.setTextColor(R.id.sqBreakGrade, foreground);
            views.setTextColor(R.id.sqBreakSubject,
                    ThemeManager.index(context) == 0 ? 0xFFC62828 : foreground);
            views.setTextColor(R.id.sqBreakNextLabel, foreground);
            views.setTextColor(R.id.sqBreakNextName, foreground);
            views.setTextViewText(R.id.sqBreakGrade, state.grade.isEmpty() ? "—" : state.grade);
            views.setTextViewText(R.id.sqBreakSubject, state.subject);
            views.setTextViewText(R.id.sqBreakNextLabel, "Следующий урок:");
            views.setTextViewText(R.id.sqBreakNextName, state.nextLesson);
        } else {
            views = new RemoteViews(context.getPackageName(), R.layout.widget_square_weekend);
            clickId = R.id.sqWeekendRoot;
            views.setInt(clickId, "setBackgroundResource", background);
            views.setTextColor(R.id.sqAverageLabel, foreground);
            views.setTextColor(R.id.sqAverageValue, foreground);
            views.setTextColor(R.id.sqAverageDetail, soft);
            boolean noSession = state.mode == MODE_NO_SESSION;
            views.setTextViewText(R.id.sqSpeech,
                    noSession ? "Привет!" : nonEmpty(state.greeting, "Приятного отдыха!"));
            views.setTextViewText(R.id.sqAverageLabel,
                    noSession ? "FreshSGO" : "Средняя за неделю");
            views.setTextViewText(R.id.sqAverageValue, noSession ? "—" : state.bigValue);
            String caption = state.detail == null ? "" : state.detail;
            views.setTextViewText(R.id.sqAverageDetail, caption);
            Bitmap mascot = mascotBitmap(context);
            if (mascot != null) {
                views.setImageViewBitmap(R.id.sqMascot, mascot);
            }
        }

        Intent open = new Intent(context, LoginActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(clickId, PendingIntent.getActivity(
                context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return views;
    }

    private static Bitmap mascotBitmap(Context context) {
        try {
            int size = Ui.dp(context, 84);
            ToBeTab.MascotView mascot = new ToBeTab.MascotView(context);
            int spec = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY);
            mascot.measure(spec, spec);
            mascot.layout(0, 0, size, size);
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            mascot.draw(new Canvas(bitmap));
            return bitmap;
        } catch (Throwable e) {
            return null;
        }
    }

    private static String assignmentBubble(JSONArray grades, long meetingId, String room) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (int i = 0; i < grades.length(); i++) {
            JSONObject a = grades.optJSONObject(i);
            if (a == null || a.optLong("classmeetingId", 0) != meetingId) {
                continue;
            }
            String name = a.optString("assignmentName", "").trim();
            if (!name.isEmpty()) {
                names.add(name);
                if (names.size() >= 2) {
                    break;
                }
            }
        }
        if (names.isEmpty()) {
            return room == null || room.isEmpty() ? "Хорошего урока!" : "Кабинет " + room;
        }
        StringBuilder out = new StringBuilder();
        for (String name : names) {
            if (out.length() > 0) {
                out.append(" · ");
            }
            out.append(name);
        }
        return out.toString();
    }

    private static String formatAverage(double average) {
        String value = String.format(Locale.US, "%.2f", average).replace('.', ',');
        if (value.endsWith("0")) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.endsWith(",0")) {
            value = value.substring(0, value.length() - 2);
        }
        return value;
    }

    private static String greetingFor(Context context, Lesson next) {
        if (next != null) {
            return "Скоро: " + nonEmpty(next.subject, "Урок") + " · " + clock(next.start);
        }
        String name = firstName(context);
        return name.isEmpty() ? "Приятного отдыха!" : "Приятного отдыха,\n" + name;
    }

    private static String firstName(Context context) {
        try {
            String full = Store.get(context, "studentName", "").trim();
            if (full.isEmpty() || "Ученик".equalsIgnoreCase(full)) {
                return "";
            }
            String[] parts = full.split("\\s+");
            if (parts.length >= 2) {
                return parts[1];
            }
            return parts[0];
        } catch (Exception e) {
            return "";
        }
    }

    private static final class Lesson {
        long id;
        long start;
        long end;
        String subject;
        String room;
    }

    private static final class WidgetState {
        int mode = MODE_NO_SESSION;
        String eyebrow = "FRESHSGO";
        String suffix = "";
        String title = "FreshSGO";
        String subject = "";
        String bubble = "";
        String progressLine = "";
        String grade = "";
        String nextLesson = "";
        String nextTime = "";
        String greeting = "";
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
            state.mode = MODE_LESSON;
            int number = lessons.indexOf(current) + 1;
            state.eyebrow = "УРОК " + number + " ИЗ " + lessons.size();
            state.suffix = "до перемены";
            state.subject = nonEmpty(current.subject, "Урок");
            state.title = state.subject;
            state.chronometer = true;
            state.lessonEndsIn = Math.max(1000L, current.end - now);
            StringBuilder detail = new StringBuilder()
                    .append(clock(current.start)).append("–").append(clock(current.end));
            if (!current.room.isEmpty()) {
                detail.append(" · каб. ").append(current.room);
            }
            int progress = progressPercent(current.start, current.end, now);
            state.detail = progressDots(progress) + " " + progress + "%\n" + detail;
            state.bubble = assignmentBubble(grades, current.id, current.room);
            state.progressLine = progressDots(progress) + " " + progress + "%";
            state.nextLine = "";
            state.nextUpdateAt = current.end + 1000L;
        } else if (previous != null && next != null && now < next.start) {
            state.mode = MODE_BREAK;
            state.eyebrow = "ПЕРЕМЕНА";
            state.suffix = "до урока";
            state.subject = nonEmpty(previous.subject, "Урок");
            state.grade = lessonGrade(grades, previous.id);
            state.title = state.subject + " · " + state.grade;
            state.nextLesson = nonEmpty(next.subject, "Урок");
            state.nextTime = clock(next.start);
            state.chronometer = true;
            state.lessonEndsIn = Math.max(1000L, next.start - now);
            int progress = progressPercent(previous.end, next.start, now);
            state.detail = progressDots(progress) + " " + progress + "%\nСледующий: "
                    + state.nextLesson + " · " + state.nextTime;
            state.nextLine = "";
            state.nextUpdateAt = next.start + 1000L;
        } else {
            state.mode = MODE_AVERAGE;
            WeekAverage avg = weeklyAverage(grades, nowCal);
            state.eyebrow = "СРЕДНЕЕ ЗА НЕДЕЛЮ";
            state.suffix = "с весом";
            state.title = "Итоги недели";
            if (avg != null && avg.count > 0) {
                state.bigValue = formatAverage(avg.average);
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
            state.greeting = greetingFor(context, next);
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
