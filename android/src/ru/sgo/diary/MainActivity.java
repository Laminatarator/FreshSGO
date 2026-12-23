package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Главный экран: дневник на неделю, оценки, объявления и почта.
 *
 * Данные приходят из SGO (см. {@link SgoApi}); экран держит неделю, список
 * учеников, кэш оценок по предметам и состояние вкладок. Тяжёлые запросы
 * выполняются в фоновом потоке, UI обновляется через {@link android.os.Handler}.
 */
public class MainActivity extends Activity {

    private static final String TAG = "SGO";
    private static final String[] DAYS = {"Понедельник", "Вторник", "Среда", "Четверг",
            "Пятница", "Суббота", "Воскресенье"};
    private static final String[] DAYS_SHORT = {"Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};
    private static final String[] MONTHS = {"января", "февраля", "марта", "апреля", "мая",
            "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"};
    private static final String[] MONTHS_SHORT = {"янв", "фев", "мар", "апр", "май",
            "июн", "июл", "авг", "сен", "окт", "ноя", "дек"};

    private final Handler ui = new Handler(Looper.getMainLooper());

    private String base = "";
    private String token = "";
    private long studentId = -1;
    private long yearId = -1;
    private JSONArray students = new JSONArray();
    private JSONArray subjects = new JSONArray();

    private Calendar weekStart;
    private int tab = 0;
    private boolean loading;
    private long lastFetch;
    private boolean firstLoad = true;

    private final Map<String, Boolean> expandedDays = new HashMap<>();
    private final Map<String, List<MarkItem>> subjectMarks = new HashMap<>();
    private JSONArray announcements = new JSONArray();
    private final java.util.Set<Long> expandedAnnouncements = new java.util.HashSet<>();
    private ImageView refreshButton;
    private GestureDetector gestureDetector;
    private android.animation.ObjectAnimator spinAnimator;
    private View menuButtonView;
    private LinearLayout navMail;
    private LinearLayout navToBe;
    private ScrollView tobePage;
    private LinearLayout tobeList;
    private TextView navToBeLabel;
    private LinearLayout mailPage;
    private ScrollView mailScroll;
    private LinearLayout mailList;
    private TextView navMailLabel;
    private TextView mailInboxTab;
    private TextView mailSentTab;
    private TextView mailCompose;
    private String mailBox = "INBOX";
    private int mailUnread;

    private TextView studentName;
    private TextView subTitle;
    private TextView avatar;
    private TextView serverStatus;
    private TextView aiStatus;
    private TextView dateLine;
    private TextView weekLabel;
    private TextView weekSummary;
    private ScrollView diaryScroll;
    private ScrollView marksScroll;
    private ScrollView annScroll;
    private LinearLayout diaryList;
    private LinearLayout marksList;
    private LinearLayout annList;
    private LinearLayout loadingBox;
    private TextView loadingText;
    private LinearLayout diaryPage;
    private LinearLayout navDiary;
    private LinearLayout navMarks;
    private LinearLayout navAnn;
    private TextView navDiaryLabel;
    private TextView navMarksLabel;
    private TextView navAnnLabel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        base = Store.base(this);
        token = Store.get(this, "token", "");
        if (token.isEmpty()) {
            openLogin();
            return;
        }
        studentId = Store.getLong(this, "studentId", -1);
        weekStart = mondayOf(Calendar.getInstance());
        PrivacyConsent.ensure(this, null);

        bindViews();
        ThemeManager.applyWindow(this);
        Store.migrateSensitive(this);
        Tutorial.maybeShow(this);
        VersionCheck.check(this);
        // FriendAuth.ensure здесь намеренно НЕ вызывается: токен СГО уходит на сервер
        // только когда пользователь сам открывает «Друзья» (FriendsActivity).
        View themeRoot = findViewById(android.R.id.content);
        if (themeRoot instanceof ViewGroup && ((ViewGroup) themeRoot).getChildCount() > 0) {
            ViewGroup rootGroup = (ViewGroup) ((ViewGroup) themeRoot).getChildAt(0);
            rootGroup.setBackgroundColor(ThemeManager.bg(this));
            if (rootGroup.getChildCount() > 0) {
                ThemeManager.styleHeader(this, rootGroup.getChildAt(0), studentName, subTitle, dateLine);
            }
        }
        loadStudentsFromStore();
        updateHeader();
        updateWeekLabel();
        selectTab(0);
        applyRoleUi();
        UserRole.ensureSelected(this, () -> {
            applyRoleUi();
            if (UserRole.isParent(this) && tab == 4) selectTab(0);
        });
        findViewById(R.id.weekToday).setBackground(Ui.round(this, ThemeManager.light(this), 18));
        checkServers();
        renderCached();
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) {
                    return false;
                }
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > Ui.dp(MainActivity.this, 70) && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                    if (dx < 0 && tab < 4) {
                        selectTabAnimated(tab + 1);
                        return true;
                    }
                    if (dx > 0 && tab > 0) {
                        selectTabAnimated(tab - 1);
                        return true;
                    }
                }
                return false;
            }
        });
        Notifier.ensureChannel(this);
        if ("1".equals(Store.get(this, "notifEnabled", "1"))) {
            PollReceiver.scheduleNext(this);
            requestNotifPermission();
        }
        refreshAll(false);
    }

    @Override
    protected void onResume() {
        super.onResume();

        applyRoleUi();
        ThemeManager.apply(this);
        View resumeContent = findViewById(android.R.id.content);
        if (resumeContent instanceof ViewGroup && ((ViewGroup) resumeContent).getChildCount() > 0) {
            ViewGroup resumeRoot = (ViewGroup) ((ViewGroup) resumeContent).getChildAt(0);
            if (resumeRoot.getChildCount() > 0) {
                ThemeManager.styleHeader(this, resumeRoot.getChildAt(0), studentName, subTitle, dateLine);
        applyAvatar();
            }
        }
        navDiary.setBackground(Ui.round(this, tab == 0 ? ThemeManager.light(this) : 0x00000000, 18));
        navMarks.setBackground(Ui.round(this, tab == 1 ? ThemeManager.light(this) : 0x00000000, 18));
        navAnn.setBackground(Ui.round(this, tab == 2 ? ThemeManager.light(this) : 0x00000000, 18));
        navMail.setBackground(Ui.round(this, tab == 3 ? ThemeManager.light(this) : 0x00000000, 18));
        navToBe.setBackground(Ui.round(this, tab == 4 ? ThemeManager.light(this) : 0x00000000, 18));
        styleMailTabs();
        findViewById(R.id.weekToday).setBackground(Ui.round(this, ThemeManager.light(this), 18));
        if (loading) {
            return;
        }
        if (System.currentTimeMillis() - lastFetch > 60_000L) {
            refreshAll(false);
        }
    }

    private void bindViews() {
        studentName = findViewById(R.id.studentName);
        subTitle = findViewById(R.id.subTitle);
        avatar = findViewById(R.id.avatar);
        serverStatus = findViewById(R.id.serverStatus);
        aiStatus = findViewById(R.id.aiStatus);
        dateLine = findViewById(R.id.dateLine);
        weekLabel = findViewById(R.id.weekLabel);
        weekSummary = findViewById(R.id.weekSummary);
        diaryScroll = findViewById(R.id.diaryScroll);
        marksScroll = findViewById(R.id.marksScroll);
        annScroll = findViewById(R.id.annScroll);
        diaryList = findViewById(R.id.diaryList);
        marksList = findViewById(R.id.marksList);
        annList = findViewById(R.id.annList);
        loadingBox = findViewById(R.id.loadingBox);
        loadingText = findViewById(R.id.loadingText);
        diaryPage = findViewById(R.id.diaryPage);
        navDiary = findViewById(R.id.navDiary);
        navMarks = findViewById(R.id.navMarks);
        navAnn = findViewById(R.id.navAnn);
        navMail = findViewById(R.id.navMail);
        navToBe = findViewById(R.id.navToBe);
        tobePage = findViewById(R.id.tobePage);
        tobeList = findViewById(R.id.tobeList);
        navToBeLabel = findViewById(R.id.navToBeLabel);
        mailPage = findViewById(R.id.mailPage);
        mailScroll = findViewById(R.id.mailScroll);
        mailList = findViewById(R.id.mailList);
        navMailLabel = findViewById(R.id.navMailLabel);
        mailInboxTab = findViewById(R.id.mailInboxTab);
        mailSentTab = findViewById(R.id.mailSentTab);
        mailCompose = findViewById(R.id.mailCompose);
        navDiaryLabel = findViewById(R.id.navDiaryLabel);
        navMarksLabel = findViewById(R.id.navMarksLabel);
        navAnnLabel = findViewById(R.id.navAnnLabel);

        refreshButton = findViewById(R.id.refreshButton);
        menuButtonView = findViewById(R.id.menuButton);
        pressScale(refreshButton);
        pressScale(menuButtonView);
        pressScale(navDiary);
        pressScale(navMarks);
        pressScale(navAnn);
        pressScale(navMail);
        pressScale(navToBe);
        refreshButton.setOnClickListener(v -> refreshAll(true));
        menuButtonView.setOnClickListener(v -> showMenu());
        findViewById(R.id.weekPrev).setOnClickListener(v -> shiftWeek(-7));
        findViewById(R.id.weekNext).setOnClickListener(v -> shiftWeek(7));
        findViewById(R.id.weekToday).setOnClickListener(v -> {
            weekStart = mondayOf(Calendar.getInstance());
            expandedDays.clear();
            updateWeekLabel();
            renderCached();
            refreshAll(false);
        });
        navDiary.setOnClickListener(v -> selectTabAnimated(0));
        navMarks.setOnClickListener(v -> selectTabAnimated(1));
        navAnn.setOnClickListener(v -> selectTabAnimated(2));
        navMail.setOnClickListener(v -> selectTabAnimated(3));
        navToBe.setOnClickListener(v -> selectTabAnimated(4));
        mailInboxTab.setOnClickListener(v -> switchMailBox("INBOX"));
        mailSentTab.setOnClickListener(v -> switchMailBox("SENT"));
        mailCompose.setOnClickListener(v -> startActivity(new Intent(this, MailComposeActivity.class)));
        fitNavLabels();
    }

    /** Подписи нижней панели всегда в одну строку: на узких экранах шрифт сам уменьшается. */
    private void fitNavLabels() {
        TextView[] labels = {navDiaryLabel, navMarksLabel, navAnnLabel, navMailLabel, navToBeLabel};
        for (TextView t : labels) {
            if (t == null) continue;
            t.setHorizontallyScrolling(false);
            t.setMaxLines(1);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER);
            if (Build.VERSION.SDK_INT >= 26) {
                t.setAutoSizeTextTypeUniformWithConfiguration(7, 11, 1,
                        android.util.TypedValue.COMPLEX_UNIT_SP);
            } else {
                t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 9f);
            }
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (gestureDetector != null) {
            gestureDetector.onTouchEvent(ev);
        }
        return super.dispatchTouchEvent(ev);
    }

    private void pressScale(View v) {
        if (v == null) {
            return;
        }
        v.setOnTouchListener((view, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private View pageFor(int index) {
        return index == 0 ? diaryPage : (index == 1 ? marksScroll : (index == 2 ? annScroll : (index == 3 ? mailPage : tobePage)));
    }

    private void selectTabAnimated(int index) {
        if (index == 4 && UserRole.isParent(this)) {
            return;
        }
        if (index == tab) {
            return;
        }
        int dir = index > tab ? 1 : -1;
        View oldPage = pageFor(tab);
        View newPage = pageFor(index);
        float width = getResources().getDisplayMetrics().widthPixels;
        applyTabState(index);
        for (int i = 0; i < 5; i++) {
            View v = pageFor(i);
            if (v != oldPage && v != newPage) {
                v.setVisibility(View.GONE);
                v.setTranslationX(0f);
                v.setAlpha(1f);
            }
        }
        newPage.animate().cancel();
        oldPage.animate().cancel();
        newPage.setVisibility(View.VISIBLE);
        newPage.setTranslationX(dir * width * 0.30f);
        newPage.setAlpha(0.2f);
        newPage.animate().translationX(0f).alpha(1f).setDuration(280)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        oldPage.animate().translationX(-dir * width * 0.18f).alpha(0.25f).setDuration(240)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> {
                    oldPage.setVisibility(View.GONE);
                    oldPage.setTranslationX(0f);
                    oldPage.setAlpha(1f);
                }).start();
    }

    /** Скрывает ToBe у родителя. Вызывается после выбора роли и при возврате на экран. */
    private void applyRoleUi() {
        boolean parent = UserRole.isParent(this);
        if (navToBe != null) navToBe.setVisibility(parent ? View.GONE : View.VISIBLE);
        if (parent && tab == 4) selectTab(0);
    }

    private void openLogin() {
        Store.clearSession(this);
        startActivity(new Intent(this, LoginActivity.class));
        finish();
    }

    // ─────────────── шапка, вкладки ───────────────

    private void pruneWeekCache(long sid) {
        String prefix = "meetings_" + sid + "_";
        java.util.TreeSet<String> weeks = new java.util.TreeSet<>();
        for (String key : new java.util.ArrayList<>(Store.sp(this).getAll().keySet())) {
            if (key.startsWith(prefix)) {
                weeks.add(key.substring(prefix.length()));
            }
        }
        while (weeks.size() > 10) {
            String oldest = weeks.pollFirst();
            if (oldest == null) {
                break;
            }
            Store.remove(this, "meetings_" + sid + "_" + oldest);
            Store.remove(this, "assignments_" + sid + "_" + oldest);
        }
    }

    private void loadStudentsFromStore() {
        String raw = Store.get(this, "students", "");
        if (!raw.isEmpty()) {
            try {
                students = new JSONArray(raw);
            } catch (Exception e) {
                students = new JSONArray();
            }
        }
    }

    private void updateHeader() {
        String name = Store.get(this, "studentName", "");
        String cls = Store.get(this, "className", "");
        String school = Store.get(this, "schoolOrgName", "");
        String[] parts = name.isEmpty() ? new String[0] : name.split("\\s+");
        String greet;
        if (parts.length >= 2) {
            greet = "Привет, " + parts[1];
        } else if (parts.length == 1 && !"Ученик".equalsIgnoreCase(parts[0])) {
            greet = "Привет, " + parts[0];
        } else {
            greet = "Привет!";
        }
        studentName.setText(greet);
        StringBuilder initials = new StringBuilder();
        if (parts.length >= 1 && !parts[0].isEmpty()) {
            initials.append(parts[0].charAt(0));
        }
        if (parts.length >= 2 && !parts[1].isEmpty()) {
            initials.append(parts[1].charAt(0));
        }
        avatar.setText(initials.length() == 0 ? "Ф" : initials.toString().toUpperCase());
        avatar.setOnClickListener(v -> startActivity(new Intent(this, ProfileActivity.class)));
        applyAvatar();
        String sub = school.isEmpty() ? cls : (cls.isEmpty() ? school : school + " · " + cls);
        subTitle.setText(sub);
        String fetched = Store.get(this, "fetchedAt", "");
        String dateText = dayParts(fmtIso(Calendar.getInstance()))[1];
        if (!fetched.isEmpty()) {
            dateText = dateText + "  ·  обновлено " + fetched;
        }
        dateLine.setText(dateText);
        studentName.setOnClickListener(v -> showStudentPicker());
    }

    private void applyAvatar() {
        long uid = Store.getLong(this, "userId", 0);
        android.graphics.Bitmap bmp = uid > 0 ? Avatar.load(this, uid) : null;
        if (bmp != null) {
            avatar.setText("");
            avatar.setForeground(new android.graphics.drawable.BitmapDrawable(getResources(), bmp));
        } else {
            avatar.setForeground(null);
        }
        avatar.setBackground(Ui.avatarBg(this, ThemeManager.dark(this)));
    }

    private void checkServers() {
        final String baseUrl = base;
        new Thread(() -> {
            boolean sgo = false;
            try {
                Http.get(baseUrl + "/webapi/logindata", Http.headers("User-Agent", Http.UA_WEB));
                sgo = true;
            } catch (Exception ignored) {
            }
            final boolean sgoOk = sgo;
            final boolean aiOk = AdminApi.health();
            ui.post(() -> {
                if (serverStatus != null) {
                    serverStatus.setTextColor(sgoOk ? ThemeManager.GREEN : ThemeManager.RED);
                }
                if (aiStatus != null) {
                    aiStatus.setTextColor(aiOk ? ThemeManager.GREEN : ThemeManager.RED);
                }
            });
        }).start();
    }
    private void requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            try {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 42);
            } catch (Exception ignored) {
            }
        }
    }

    private void selectTab(int index) {
        if (index == 4 && UserRole.isParent(this)) index = 0;
        applyTabState(index);
        for (int i = 0; i < 5; i++) {
            View v = pageFor(i);
            v.setVisibility(i == index ? View.VISIBLE : View.GONE);
            v.setTranslationX(0f);
            v.setAlpha(1f);
        }
    }

    private void applyTabState(int index) {
        tab = index;

        navDiary.setBackground(Ui.round(this, index == 0 ? ThemeManager.light(this) : 0x00000000, 18));
        navMarks.setBackground(Ui.round(this, index == 1 ? ThemeManager.light(this) : 0x00000000, 18));
        navAnn.setBackground(Ui.round(this, index == 2 ? ThemeManager.light(this) : 0x00000000, 18));
        navMail.setBackground(Ui.round(this, index == 3 ? ThemeManager.light(this) : 0x00000000, 18));
        navToBe.setBackground(Ui.round(this, index == 4 ? ThemeManager.light(this) : 0x00000000, 18));
        navDiary.setSelected(index == 0);
        navMarks.setSelected(index == 1);
        navAnn.setSelected(index == 2);
        navMail.setSelected(index == 3);
        navToBe.setSelected(index == 4);
        navDiaryLabel.setTextColor(index == 0 ? Ui.TEXT : Ui.SECONDARY);
        navMarksLabel.setTextColor(index == 1 ? Ui.TEXT : Ui.SECONDARY);
        navAnnLabel.setTextColor(index == 2 ? Ui.TEXT : Ui.SECONDARY);
        navMailLabel.setTextColor(index == 3 ? Ui.TEXT : Ui.SECONDARY);
        navToBeLabel.setTextColor(index == 4 ? Ui.TEXT : Ui.SECONDARY);
        navDiaryLabel.setTypeface(index == 0 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        navMarksLabel.setTypeface(index == 1 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        navAnnLabel.setTypeface(index == 2 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        navMailLabel.setTypeface(index == 3 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        navToBeLabel.setTypeface(index == 4 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);

        if (index == 2 && announcements.length() > 0) {
            String max = "";
            for (int i = 0; i < announcements.length(); i++) {
                JSONObject a = announcements.optJSONObject(i);
                if (a == null) {
                    continue;
                }
                String post = clean(a, "postDate");
                if (post.length() >= 10 && post.compareTo(max) > 0) {
                    max = post;
                }
            }
            if (!max.isEmpty()) {
                Store.set(this, "annSeenDate", max.substring(0, 10));
            }
        }
        if (index == 1 && marksList.getChildCount() == 0 && !loading) {
            refreshAll(false);
        }
        if (index == 3 && mailList.getChildCount() == 0) {
            loadMail(mailBox);
        }
        if (index == 4) {
            ToBeTab.render(this, tobeList);
        }
    }

    private void shiftWeek(int days) {
        weekStart.add(Calendar.DAY_OF_MONTH, days);
        expandedDays.clear();
        updateWeekLabel();
        renderCached();
        refreshAll(false);
    }

    private void updateWeekLabel() {
        Calendar end = (Calendar) weekStart.clone();
        end.add(Calendar.DAY_OF_MONTH, 6);
        weekLabel.setText(fmtDayMonth(weekStart) + " – " + fmtDayMonth(end));
    }

    private void showMenu() {
        List<String> items = new ArrayList<>();
        items.add("Обновить");
        items.add("Туториал");
        items.add("Поделиться дневником");
        boolean notifOn = "1".equals(Store.get(this, "notifEnabled", "1"));
        items.add(notifOn ? "Уведомления: вкл" : "Уведомления: выкл");
        items.add("Проверить уведомления");
        if (students.length() > 1) {
            items.add("Сменить ученика");
        }
        items.add("Выйти из аккаунта");
        final String[] arr = items.toArray(new String[0]);
        new AlertDialog.Builder(this).setItems(arr, (d, which) -> {
            String action = arr[which];
            if (action.equals("Обновить")) {
                refreshAll(true);
            } else if (action.equals("Туториал")) {
                Tutorial.show(this);
            } else if (action.equals("Поделиться дневником")) {
                shareWeek();
            } else if (action.startsWith("Уведомления")) {
                toggleNotifications();
            } else if (action.equals("Проверить уведомления")) {
                Notifier.notifyTest(this);
                Toast.makeText(this, "Тестовое уведомление отправлено", Toast.LENGTH_SHORT).show();
            } else if (action.equals("Сменить ученика")) {
                showStudentPicker();
            } else {
                confirmLogout();
            }
        }).show();
    }

    private void toggleNotifications() {
        boolean enabled = "1".equals(Store.get(this, "notifEnabled", "1"));
        boolean next = !enabled;
        Store.set(this, "notifEnabled", next ? "1" : "0");
        if (next) {
            gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) {
                    return false;
                }
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > Ui.dp(MainActivity.this, 70) && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                    if (dx < 0 && tab < 4) {
                        selectTabAnimated(tab + 1);
                        return true;
                    }
                    if (dx > 0 && tab > 0) {
                        selectTabAnimated(tab - 1);
                        return true;
                    }
                }
                return false;
            }
        });
        Notifier.ensureChannel(this);
            requestNotifPermission();
            PollReceiver.scheduleNext(this);
            Toast.makeText(this, "Уведомления включены: проверка раз в 20 минут", Toast.LENGTH_SHORT).show();
        } else {
            PollReceiver.cancel(this);
            Toast.makeText(this, "Уведомления выключены", Toast.LENGTH_SHORT).show();
        }
    }
    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("Выйти из аккаунта?")
                .setMessage("Придётся снова ввести логин и пароль.")
                .setPositiveButton("Выйти", (d, w) -> {
                    Store.clearSession(this);
                    openLogin();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void shareWeek() {
        String start = fmtIso(weekStart);
        String m = Store.get(this, "meetings_" + studentId + "_" + start, "");
        String a = Store.get(this, "assignments_" + studentId + "_" + start, "");
        if (m.isEmpty()) {
            Toast.makeText(this, "Нет данных за эту неделю", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            JSONArray meetings = new JSONArray(m);
            JSONArray assigns = a.isEmpty() ? new JSONArray() : new JSONArray(a);
            Map<Long, List<JSONObject>> byMeeting = groupAssignments(assigns);
            Map<String, List<JSONObject>> byDay = groupByDay(meetings);
            StringBuilder sb = new StringBuilder();
            sb.append("Дневник · ").append(weekLabel.getText()).append("\n\n");
            for (Map.Entry<String, List<JSONObject>> e : byDay.entrySet()) {
                sb.append(dayTitle(e.getKey())).append("\n");
                List<JSONObject> lessons = e.getValue();
                lessons.sort(MainActivity::compareLessons);
                for (JSONObject l : lessons) {
                    sb.append("  ").append(l.optInt("scheduleTimeNumber", 0)).append(". ")
                            .append(clean(l, "subjectName")).append(" — ")
                            .append(timeOf(l.optString("startTime", ""))).append("\n");
                    List<JSONObject> hw = byMeeting.get(l.optLong("classmeetingId", 0));
                    if (hw != null) {
                        for (JSONObject h : hw) {
                            String txt = Ui.stripHtml(clean(h, "assignmentName"));
                            if (!txt.isEmpty()) {
                                sb.append("     ДЗ: ").append(txt).append("\n");
                            }
                        }
                    }
                }
                sb.append("\n");
            }
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_SUBJECT, "Дневник · " + weekLabel.getText());
            intent.putExtra(Intent.EXTRA_TEXT, sb.toString());
            startActivity(Intent.createChooser(intent, "Отправить дневник"));
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось подготовить текст", Toast.LENGTH_SHORT).show();
        }
    }

    private void showStudentPicker() {
        if (students.length() <= 1) {
            Toast.makeText(this, "У аккаунта один ученик", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] names = new String[students.length()];
        for (int i = 0; i < students.length(); i++) {
            JSONObject s = students.optJSONObject(i);
            if (s == null) {
                continue;
            }
            String n = clean(s, "name");
            String c = clean(s, "className");
            names[i] = c.isEmpty() ? n : n + " · " + c;
        }
        new AlertDialog.Builder(this).setTitle("Выберите ученика").setItems(names, (d, which) -> {
            JSONObject s = students.optJSONObject(which);
            if (s == null) {
                return;
            }
            studentId = s.optLong("id", studentId);
            Store.setLong(this, "studentId", studentId);
            Store.set(this, "studentName", clean(s, "name"));
            Store.set(this, "className", clean(s, "className"));
            subjectMarks.clear();
            expandedDays.clear();
            diaryList.removeAllViews();
            marksList.removeAllViews();
            annList.removeAllViews();
            updateHeader();
            refreshAll(true);
        }).show();
    }

    // ─────────────── загрузка ───────────────

    private void refreshAll(boolean force) {
        if (loading) {
            return;
        }
        loading = true;
        startSpin();
        if (firstLoad || diaryList.getChildCount() == 0) {
            loadingBox.setVisibility(View.VISIBLE);
            loadingText.setText("Загружаем дневник…");
        }
        new Thread(() -> {
            String error = null;
            try {
                try {
                    fetchOnce();
                } catch (SgoApi.SessionExpired se) {
                    refreshSession();
                    fetchOnce();
                }
            } catch (SgoApi.SessionExpired se) {
                ui.post(this::openLogin);
                return;
            } catch (Exception e) {
                Log.w(TAG, "refresh failed", e);
                error = LoginActivity.describe(e);
            }
            final String err = error;
            ui.post(() -> {
                loading = false;
                stopSpin();
                firstLoad = false;
                lastFetch = System.currentTimeMillis();
                loadingBox.setVisibility(View.GONE);
                if (err != null && diaryList.getChildCount() == 0) {
                    showErrorState(err);
                } else if (err != null) {
                    Toast.makeText(this, "Обновление не удалось: " + err, Toast.LENGTH_LONG).show();
                }
                updateHeader();
                updateWeekLabel();
            });
        }).start();
    }

    private void startSpin() {
        if (refreshButton == null) {
            return;
        }
        stopSpin();
        spinAnimator = android.animation.ObjectAnimator.ofFloat(refreshButton, "rotation", 0f, 360f);
        spinAnimator.setDuration(750);
        spinAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        spinAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        spinAnimator.start();
    }

    private void stopSpin() {
        if (spinAnimator != null) {
            spinAnimator.cancel();
            spinAnimator = null;
        }
        if (refreshButton != null) {
            refreshButton.setRotation(0f);
        }
    }
    private void refreshSession() throws Exception {
        SgoApi.Session old = new SgoApi.Session();
        old.refreshToken = Store.get(this, "refresh", "");
        SgoApi.Session fresh = SgoApi.refresh(old);
        token = fresh.accessToken;
        Store.set(this, "token", fresh.accessToken);
        Store.set(this, "refresh", fresh.refreshToken);
        Store.setLong(this, "tokenExpires", fresh.expiresAt);
    }

    private void registerInstall() {
        if (System.currentTimeMillis() - Store.getLong(this, "lastRegister", 0L) < 12L * 3600L * 1000L) {
            return;
        }
        final long uid = Store.getLong(this, "userId", 0);
        final long oid = Store.getLong(this, "orgId", 0);
        if (uid <= 0) {
            return;
        }
        final String version = appVersion();
        new Thread(() -> {
            try {
                AdminApi.register(AdminApi.accountHash(uid, oid), uid, version);
                Store.setLong(this, "lastRegister", System.currentTimeMillis());
            } catch (Exception e) {
                Log.w(TAG, "register failed", e);
            }
        }).start();
    }

    private String appVersion() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            return pi.versionName;
        } catch (Exception e) {
            return "unknown";
        }
    }

/** Загружает дневник, оценки, объявления и почту за текущую неделю. */
    private void fetchOnce() throws Exception {
        ensureProfile();
        registerInstall();
        final long avatarUid = Store.getLong(this, "userId", 0);
        if (avatarUid > 0) {
            new Thread(() -> {
                Avatar.sync(this, base, token, avatarUid);
                ui.post(this::applyAvatar);
            }).start();
        }
        ensureYear();

        String start = fmtIso(weekStart);
        Calendar endCal = (Calendar) weekStart.clone();
        endCal.add(Calendar.DAY_OF_MONTH, 6);
        String end = fmtIso(endCal);

        JSONArray meetings = SgoApi.classmeetings(base, token, studentId, start, end);
        List<Long> ids = collectAssignmentIds(meetings);
        JSONArray assignments = ids.isEmpty() ? new JSONArray()
                : SgoApi.assignments(base, token, studentId, ids);

        String totalsRaw = "";
        try {
            Object totals = SgoApi.totals(base, token, studentId, yearId);
            if (totals != null) {
                totalsRaw = totals.toString();
            }
        } catch (SgoApi.SessionExpired se) {
            throw se;
        } catch (Exception e) {
            Log.w(TAG, "totals failed", e);
        }

        try {
            subjects = SgoApi.subjects(base, token, studentId, yearId);
        } catch (Exception e) {
            Log.w(TAG, "subjects failed", e);
        }

        JSONArray anns = new JSONArray();
        try {
            anns = SgoApi.announcements(base, token, studentId);
        } catch (Exception e) {
            Log.w(TAG, "announcements failed", e);
        }

        JSONObject inbox = new JSONObject();
        int mailUnreadCount = 0;
        try {
            long uid = Store.getLong(this, "userId", 0);
            if (uid > 0) {
                inbox = SgoApi.mailMessages(base, token, uid, "INBOX", 1, 27);
                mailUnreadCount = SgoApi.mailUnreadCount(base, token, uid);
            }
        } catch (Exception e) {
            Log.w(TAG, "mail failed", e);
        }

        JSONArray events = new JSONArray();
        try {
            events = SgoApi.currentTermAssignments(base, token, studentId);
        } catch (Exception e) {
            Log.w(TAG, "term-assignments failed", e);
        }

        Store.set(this, "meetings_" + studentId + "_" + start, meetings.toString());
        Store.set(this, "assignments_" + studentId + "_" + start, assignments.toString());
        if (!totalsRaw.isEmpty()) {
            Store.set(this, "totals_" + studentId, totalsRaw);
        }
        Store.set(this, "subjects_" + studentId, subjects.toString());
        Store.set(this, "ann_" + studentId, anns.toString());
        Store.set(this, "mail_INBOX", inbox.toString());
        Store.set(this, "mailUnread", String.valueOf(mailUnreadCount));
        Store.set(this, "grades_" + studentId, events.toString());
        pruneWeekCache(studentId);
        Store.set(this, "fetchedAt", new SimpleDateFormat("HH:mm", new Locale("ru"))
                .format(new java.util.Date()));

        final JSONArray fMeetings = meetings;
        final JSONArray fAssignments = assignments;
        final String fTotals = totalsRaw;
        final JSONArray fAnns = anns;
        final JSONArray fEvents = events;
        final int unreadFinal = mailUnreadCount;
        final JSONObject inboxFinal = inbox;
        parseGradeEvents(fEvents);
        markSeenFromFetch(fEvents, fAnns);
        markSeenMail(inbox);
        ui.post(() -> {
            renderDiary(fMeetings, fAssignments);
            renderMarks(fTotals, subjects);
            renderAnnouncements(fAnns);
            ThemeManager.apply(this);
            updateMailBadge(unreadFinal);
            if (tab == 3 && "INBOX".equals(mailBox)) {
                renderMail(inboxFinal);
            }
            updateHeader();
            if (tab == 1 && marksList.getChildCount() > 0) {
                // пересчитать подсказки калькулятора после загрузки оценок
            }
        });
    }

    private void ensureProfile() throws Exception {
        if (students.length() > 0 && studentId > 0 && !Store.get(this, "studentName", "").isEmpty()
                && Store.getLong(this, "userId", 0) > 0
                && Store.getLong(this, "orgId", 0) > 0
                && !Store.get(this, "profileJson", "").isEmpty()) {
            return;
        }
        JSONArray users = SgoApi.users(base, token);
        if (users.length() == 0) {
            throw new Exception("Сервер не вернул профиль пользователя");
        }
        JSONObject user = users.getJSONObject(0);
        Store.set(this, "profileJson", user.toString());
        Store.setLong(this, "userId", user.optLong("id", 0));
        String schoolName = "";
        String className = "";
        JSONArray orgs = user.optJSONArray("organizations");
        if (orgs != null && orgs.length() > 0) {
            JSONObject active = orgs.optJSONObject(0);
            for (int i = 0; i < orgs.length(); i++) {
                JSONObject o = orgs.optJSONObject(i);
                if (o != null && o.optBoolean("isActive", false)) {
                    active = o;
                    break;
                }
            }
            JSONObject org = active == null ? null : active.optJSONObject("organization");
            if (org != null) {
                schoolName = clean(org, "name");
                Store.setLong(this, "orgId", org.optLong("id", 0));
            }
            JSONArray classes = active == null ? null : active.optJSONArray("classes");
            if (classes != null && classes.length() > 0) {
                JSONObject cl = classes.optJSONObject(0);
                className = cl == null ? "" : clean(cl, "className");
                long cid = cl == null ? 0 : cl.optLong("id", 0);
                if (cid > 0) {
                    Store.setLong(this, "classId", cid);
                }
            }
        }

        JSONArray out = new JSONArray();
        JSONArray children = user.optJSONArray("children");
        if (children != null && children.length() > 0) {
            for (int i = 0; i < children.length(); i++) {
                JSONObject c = children.optJSONObject(i);
                if (c == null) {
                    continue;
                }
                long id = c.optLong("id", c.optLong("studentId", 0));
                if (id <= 0) {
                    continue;
                }
                JSONObject item = new JSONObject();
                item.put("id", id);
                item.put("name", safeName(c));
                item.put("className", nonNull(clean(c, "className"), className));
                out.put(item);
            }
        }
        if (out.length() == 0) {
            JSONObject item = new JSONObject();
            item.put("id", user.optLong("id", 0));
            item.put("name", safeName(user));
            item.put("className", className);
            out.put(item);
        }
        students = out;
        boolean found = false;
        for (int i = 0; i < students.length(); i++) {
            JSONObject s = students.optJSONObject(i);
            if (s != null && s.optLong("id", -1) == studentId) {
                found = true;
                Store.set(this, "studentName", clean(s, "name"));
                Store.set(this, "className", clean(s, "className"));
                break;
            }
        }
        if (!found) {
            JSONObject s = students.optJSONObject(0);
            studentId = s == null ? user.optLong("id", 0) : s.optLong("id", 0);
            if (s != null) {
                Store.set(this, "studentName", clean(s, "name"));
                Store.set(this, "className", clean(s, "className"));
            }
        }
        Store.setLong(this, "studentId", studentId);
        Store.set(this, "students", students.toString());
        Store.set(this, "schoolOrgName", schoolName);
    }

    private void ensureYear() throws Exception {
        if (yearId > 0) {
            return;
        }
        JSONArray years = SgoApi.education(base, token, studentId);
        if (years.length() > 0) {
            JSONObject y = years.optJSONObject(0);
            JSONObject sy = y == null ? null : y.optJSONObject("schoolyear");
            if (sy != null) {
                yearId = sy.optLong("id", -1);
                JSONObject cl = y == null ? null : y.optJSONObject("class");
                if (cl != null) {
                    long cid = cl.optLong("id", 0);
                    if (cid > 0) {
                        Store.setLong(this, "classId", cid);
                    }
                }
                if (cl != null) {
                    String cn = clean(cl, "name");
                    if (!cn.isEmpty()) {
                        Store.set(this, "className", cn);
                    }
                }
            } else if (y != null) {
                yearId = y.optLong("id", -1);
            }
        }
    }

    private static List<Long> collectAssignmentIds(JSONArray meetings) {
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

    // ─────────────── дневник ───────────────

    private void renderCached() {
        String start = fmtIso(weekStart);
        String m = Store.get(this, "meetings_" + studentId + "_" + start, "");
        String a = Store.get(this, "assignments_" + studentId + "_" + start, "");
        if (!m.isEmpty()) {
            try {
                renderDiary(new JSONArray(m), a.isEmpty() ? new JSONArray() : new JSONArray(a));
            } catch (Exception ignored) {
            }
        }
        String totals = Store.get(this, "totals_" + studentId, "");
        if (!totals.isEmpty()) {
            renderMarks(totals, parseArray(Store.get(this, "subjects_" + studentId, "")));
        }
        String ann = Store.get(this, "ann_" + studentId, "");
        if (!ann.isEmpty()) {
            renderAnnouncements(parseArray(ann));
        }
        parseGradeEvents(parseArray(Store.get(this, "grades_" + studentId, "")));
    }

    private void renderDiary(JSONArray meetings, JSONArray assignments) {
        diaryList.removeAllViews();
        Map<Long, List<JSONObject>> byMeeting = groupAssignments(assignments);
        Map<String, List<JSONObject>> byDay = groupByDay(meetings);

        int lessons = meetings.length();
        int hw = 0;
        int marks = 0;
        for (int i = 0; i < assignments.length(); i++) {
            JSONObject a = assignments.optJSONObject(i);
            if (a == null) {
                continue;
            }
            String txt = Ui.stripHtml(clean(a, "assignmentName"));
            if (!txt.isEmpty()) {
                hw++;
            }
            if (!markOf(a).isEmpty()) {
                marks++;
            }
        }
        weekSummary.setText(lessons + " " + plural(lessons, "урок", "урока", "уроков")
                + "  ·  " + hw + " " + plural(hw, "задание", "задания", "заданий")
                + (marks > 0 ? "  ·  " + marks + " " + plural(marks, "оценка", "оценки", "оценок") : ""));

        if (byDay.isEmpty()) {
            LinearLayout card = Ui.card(this);
            TextView t = Ui.text(this, "На этой неделе уроков нет", 15, Ui.TEXT, true);
            t.setGravity(Gravity.CENTER);
            card.addView(t);
            TextView s = Ui.text(this, "Можно вернуться на текущую неделю", 12, Ui.SECONDARY, false);
            s.setGravity(Gravity.CENTER);
            card.addView(s);
            diaryList.addView(card);
            return;
        }

        String today = fmtIso(Calendar.getInstance());
        if (!byDay.containsKey(today) && !byDay.isEmpty()) {
            String first = byDay.keySet().iterator().next();
            if (!expandedDays.containsKey(first)) {
                expandedDays.put(first, true);
            }
        }
        for (Map.Entry<String, List<JSONObject>> e : byDay.entrySet()) {
            diaryList.addView(buildDayContainer(e.getKey(), e.getValue(), byMeeting, today));
        }
    }

    private View buildDayContainer(String day, List<JSONObject> lessons,
                                   Map<Long, List<JSONObject>> byMeeting, String today) {
        boolean isToday = day.equals(today);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = Ui.dp(this, 10);
        card.setLayoutParams(clp);

        // статистика дня
        List<String> dayMarks = new ArrayList<>();
        for (JSONObject l : lessons) {
            List<JSONObject> hw = byMeeting.get(l.optLong("classmeetingId", 0));
            if (hw == null) {
                continue;
            }
            for (JSONObject a : hw) {
                String mk = markOf(a);
                if (!mk.isEmpty()) {
                    dayMarks.add(mk);
                }
            }
        }

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));

        String[] parts = dayParts(day);
        LinearLayout dateBox = new LinearLayout(this);
        dateBox.setOrientation(LinearLayout.VERTICAL);
        dateBox.setGravity(Gravity.CENTER);
        dateBox.setBackgroundResource(R.drawable.bg_date);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 48));
        dlp.rightMargin = Ui.dp(this, 10);
        dateBox.setLayoutParams(dlp);
        TextView dayNum = Ui.text(this, parts[0], 17, Ui.TEXT, true);
        dayNum.setGravity(Gravity.CENTER);
        dateBox.addView(dayNum);
        TextView monthShort = Ui.text(this, parts[2], 9, 0xFF5C4A00, false);
        monthShort.setGravity(Gravity.CENTER);
        dateBox.addView(monthShort);
        header.addView(dateBox);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(titleBox);

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView dayName = Ui.text(this, dayName(day), 15, Ui.TEXT, true);
        nameRow.addView(dayName);
        if (isToday) {
            TextView chip = Ui.chip(this, "сегодня", 0xFFFFE88A, 0xFF5C4A00, 10);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(this, 8);
            chip.setLayoutParams(lp);
            nameRow.addView(chip);
        }
        titleBox.addView(nameRow);

        String meta = lessons.size() + " " + plural(lessons.size(), "урок", "урока", "уроков");
        if (!dayMarks.isEmpty()) {
            meta = meta + "  ·  оценки " + String.join(", ", dayMarks);
        }
        TextView metaView = Ui.text(this, meta, 12, Ui.SECONDARY, false);
        metaView.setPadding(0, Ui.dp(this, 2), 0, 0);
        titleBox.addView(metaView);

        final TextView chevron = Ui.text(this, "", 18, Ui.SECONDARY, false);
        chevron.setPadding(Ui.dp(this, 6), 0, 0, 0);
        header.addView(chevron);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, Ui.dp(this, 6));

        for (int i = 0; i < lessons.size(); i++) {
            JSONObject lesson = lessons.get(i);
            if (i > 0) {
                View div = new View(this);
                div.setBackgroundColor(0xFFF4EBCE);
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
                dl.leftMargin = Ui.dp(this, 52);
                dl.rightMargin = Ui.dp(this, 12);
                div.setLayoutParams(dl);
                body.addView(div);
            }
            body.addView(buildLessonRow(lesson, byMeeting));
        }

        Boolean stored = expandedDays.get(day);
        boolean expanded = stored != null ? stored : isToday;
        body.setVisibility(expanded ? View.VISIBLE : View.GONE);
        chevron.setText(expanded ? "⌃" : "⌄");

        header.setOnClickListener(v -> {
            boolean now = body.getVisibility() == View.VISIBLE;
            body.setVisibility(now ? View.GONE : View.VISIBLE);
            expandedDays.put(day, !now);
            chevron.setText(now ? "⌄" : "⌃");
        });

        card.addView(header);
        card.addView(body);
        return card;
    }

    private static JSONObject firstMarkObject(List<JSONObject> list) {
        if (list == null) {
            return null;
        }
        for (JSONObject a : list) {
            if (!markOf(a).isEmpty()) {
                return a;
            }
        }
        return null;
    }

    /** Окно с деталями оценки из дневника: вес, дата, задание. */
    private void showDiaryMark(JSONObject a, String subject) {
        if (a == null) {
            return;
        }
        String mark = markOf(a);
        Double w = numberOf(a, "weight");
        double weight = (w == null || w <= 0) ? 1.0 : w;
        String weightText = Math.abs(weight - Math.round(weight)) < 0.01
                ? String.valueOf(Math.round(weight))
                : String.format(Locale.US, "%.1f", weight);
        String date = clean(a, "resultDate");
        if (date.isEmpty()) {
            date = clean(a, "dueDate");
        }
        if (date.length() >= 10 && date.charAt(4) == (char) 45) {
            date = date.substring(8, 10) + "." + date.substring(5, 7) + "." + date.substring(0, 4);
        }
        String name = clean(a, "assignmentName");
        String type = clean(a, "assignmentTypeName");
        StringBuilder text = new StringBuilder();
        text.append("Оценка: ").append(mark).append('\n');
        text.append("Вес: ").append(weightText);
        if (!subject.isEmpty()) {
            text.append('\n').append("Предмет: ").append(subject);
        }
        if (!date.isEmpty()) {
            text.append('\n').append("Дата: ").append(date);
        }
        if (!type.isEmpty()) {
            text.append('\n').append("Тип: ").append(type);
        }
        if (!name.isEmpty()) {
            text.append('\n').append("Задание: ").append(name);
        }
        Ui.dialog(this, "Оценка " + mark, text.toString(), null, "Закрыть", null, null).show();
    }

    private View buildLessonRow(JSONObject m, Map<Long, List<JSONObject>> byMeeting) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));

        int number = m.optInt("scheduleTimeNumber", m.optInt("order", 0));
        TextView num = Ui.text(this, number > 0 ? String.valueOf(number) : "•", 14, 0xFF5C4A00, true);
        num.setGravity(Gravity.CENTER);
        num.setBackground(Ui.round(this, 0xFFFFF3B0, 10));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34));
        nlp.rightMargin = Ui.dp(this, 10);
        nlp.topMargin = Ui.dp(this, 1);
        num.setLayoutParams(nlp);
        row.addView(num);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(body);

        List<JSONObject> hw = byMeeting.get(m.optLong("classmeetingId", 0));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.TOP);
        String subject = clean(m, "subjectName");
        TextView subj = Ui.text(this, subject.isEmpty() ? "Урок" : subject, 15, Ui.TEXT, true);
        subj.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(subj);

        JSONObject markObj = firstMarkObject(hw);
        String mark = markObj == null ? "" : markOf(markObj);
        if (!mark.isEmpty()) {
            TextView markChip = Ui.chip(this, mark, Ui.markBg(mark), Ui.markColor(mark), 13);
            final JSONObject fm = markObj;
            final String fsubj = subject;
            markChip.setOnClickListener(v -> showDiaryMark(fm, fsubj));
            titleRow.addView(markChip);
        }
        body.addView(titleRow);

        String time = timeOf(m.optString("startTime", "")) + " – " + timeOf(m.optString("endTime", ""));
        String room = clean(m, "roomName");
        String teachers = teacherNames(m.optJSONArray("teachers"));
        String attendance = clean(m, "attendance");
        StringBuilder meta = new StringBuilder(time);
        if (!room.isEmpty()) {
            meta.append("  ·  каб. ").append(room);
        }
        if (!teachers.isEmpty()) {
            meta.append("  ·  ").append(teachers);
        }
        if (!attendance.isEmpty()) {
            meta.append("  ·  ").append(attendance);
        }
        TextView metaView = Ui.text(this, meta.toString(), 12, Ui.SECONDARY, false);
        metaView.setPadding(0, Ui.dp(this, 2), 0, 0);
        body.addView(metaView);

        String theme = Ui.stripHtml(clean(m, "lessonTheme"));
        if (!theme.isEmpty()) {
            TextView t = Ui.text(this, theme, 12, 0xFF8A7A55, false);
            t.setPadding(0, Ui.dp(this, 3), 0, 0);
            body.addView(t);
        }

        if (hw != null && !hw.isEmpty()) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundResource(R.drawable.bg_soft);
            int p = Ui.dp(this, 8);
            box.setPadding(p, p, p, p);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = Ui.dp(this, 6);
            box.setLayoutParams(blp);

            for (JSONObject a : hw) {
                String rawName = clean(a, "assignmentName");
                String rawComment = clean(a, "comment");
                String kind = clean(a, "assignmentTypeName");
                String result = markOf(a);
                StringBuilder html = new StringBuilder();
                if (!kind.isEmpty()) {
                    html.append(kind).append(": ");
                }
                html.append(rawName.isEmpty() ? "Задание" : rawName);
                if (!rawComment.isEmpty()) {
                    html.append("<br>").append(rawComment);
                }
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                TextView tv = Ui.text(this, "", 13, 0xFF3F3413, false);
                tv.setText(Ui.rich(html.toString()));
                Ui.enableLinks(tv);
                tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                line.addView(tv);
                if (!result.isEmpty()) {
                    TextView chip = Ui.chip(this, result, Ui.markBg(result), Ui.markColor(result), 12);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.leftMargin = Ui.dp(this, 6);
                    chip.setLayoutParams(lp);
                    line.addView(chip);
                }
                box.addView(line);
                if (a.optBoolean("attachmentsExists", false)) {
                    final long aid = a.optLong("assignmentId", 0);
                    TextView att = Ui.text(this, "📎  Вложения — скачать", 12, Ui.LINK, false);
                    att.setPadding(0, Ui.dp(this, 6), 0, 0);
                    att.setOnClickListener(v -> loadAttachmentsDialog(aid));
                    box.addView(att);
                }
            }
            body.addView(box);
        }
        return row;
    }

    // ─────────────── оценки + калькулятор ───────────────

    private void addClassStatsBanner() {
        LinearLayout card = Ui.card(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = Ui.text(this, "📊", 26, ThemeManager.accent(this), false);
        icon.setPadding(0, 0, Ui.dp(this, 12), 0);
        card.addView(icon);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(Ui.text(this, "Статистика класса", 16, Ui.TEXT, true));
        col.addView(Ui.text(this, "Ты и класс: средние баллы и диаграммы по предметам", 11, Ui.SECONDARY, false));
        card.addView(col);
        card.addView(Ui.text(this, "›", 24, ThemeManager.accent(this), true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 12);
        card.setLayoutParams(lp);
        card.setOnClickListener(v -> startActivity(new Intent(this, ClassStatsActivity.class)));
        marksList.addView(card);
    }

    private void renderMarks(String raw, JSONArray subjectList) {
        marksList.removeAllViews();
        addClassStatsBanner();
        if (raw == null || raw.trim().isEmpty()) {
            addPlaceholder(marksList, "Оценки не загрузились. Нажмите ⟳ в шапке.");
            addReportsSection(marksList);
            return;
        }
        JSONArray totals;
        try {
            Object v = new JSONTokener(raw).nextValue();
            totals = v instanceof JSONArray ? (JSONArray) v : null;
        } catch (Exception e) {
            totals = null;
        }
        if (totals == null || totals.length() == 0) {
            addPlaceholder(marksList, "Оценки за период пока не выставлены.");
            addReportsSection(marksList);
            return;
        }

        Map<Long, String> names = new HashMap<>();
        if (subjectList != null) {
            for (int i = 0; i < subjectList.length(); i++) {
                JSONObject o = subjectList.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                long id = o.optLong("subjectId", o.optLong("id", 0));
                String n = clean(o, "subjectName");
                if (n.isEmpty()) {
                    n = clean(o, "name");
                }
                if (id > 0 && !n.isEmpty()) {
                    names.put(id, n);
                }
            }
        }

        TextView title = Ui.text(this, "Оценки за период", 18, Ui.TEXT, true);
        title.setPadding(Ui.dp(this, 6), Ui.dp(this, 2), 0, Ui.dp(this, 2));
        marksList.addView(title);
        TextView hint = Ui.text(this, "Нажмите на предмет — посчитаем, что нужно до нужной оценки", 12, Ui.SECONDARY, false);
        hint.setPadding(Ui.dp(this, 6), 0, 0, Ui.dp(this, 10));
        marksList.addView(hint);

        double allSum = 0;
        double allWeight = 0;
        int allCount = 0;
        for (List<MarkItem> list : subjectMarks.values()) {
            for (MarkItem m : list) {
                allSum += m.value * m.weight;
                allWeight += m.weight;
                allCount++;
            }
        }
        if (allCount > 0) {
            LinearLayout summary = new LinearLayout(this);
            summary.setOrientation(LinearLayout.HORIZONTAL);
            summary.setGravity(Gravity.CENTER_VERTICAL);
            summary.setBackgroundResource(R.drawable.bg_soft);
            int sp = Ui.dp(this, 14);
            summary.setPadding(sp, sp, sp, sp);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.bottomMargin = Ui.dp(this, 10);
            summary.setLayoutParams(slp);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView l1 = Ui.text(this, "Средневзвешенный балл за период", 12, 0xFF7A7059, false);
            col.addView(l1);
            double allAvg = allWeight > 0 ? allSum / allWeight : 0;
            TextView l2 = Ui.text(this, String.format(Locale.US, "%.2f", allAvg), 22, Ui.TEXT, true);
            col.addView(l2);
            summary.addView(col);
            TextView cnt = Ui.text(this, allCount + " " + plural(allCount, "оценка", "оценки", "оценок"),
                    12, 0xFF7A7059, false);
            summary.addView(cnt);
            marksList.addView(summary);
        }

        int shown = 0;
        for (int i = 0; i < totals.length(); i++) {
            JSONObject s = totals.optJSONObject(i);
            if (s == null) {
                continue;
            }
            long sid = s.optLong("subjectId", 0);
            String name = names.get(sid);
            if (name == null || name.isEmpty()) {
                name = "Предмет " + sid;
            }
            final String fname = name;
            final JSONObject fitem = s;

            LinearLayout card = Ui.card(this);
            final View.OnClickListener openCalc = v -> openCalculator(fname, fitem);
            card.setClickable(true);
            card.setOnClickListener(openCalc);

            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView subj = Ui.text(this, name, 15, Ui.TEXT, true);
            subj.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            head.addView(subj);
            TextView arrow = Ui.text(this, "›", 18, 0xFFC9B77A, false);
            head.addView(arrow);
            head.setOnClickListener(openCalc);
            card.addView(head);

            LinearLayout line = new LinearLayout(this);
            line.setClickable(true);
            line.setOnClickListener(openCalc);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setPadding(0, Ui.dp(this, 8), 0, 0);
            boolean any = false;

            JSONArray terms = s.optJSONArray("termTotals");
            if (terms != null) {
                for (int j = 0; j < terms.length(); j++) {
                    JSONObject t = terms.optJSONObject(j);
                    if (t == null) {
                        continue;
                    }
                    JSONObject term = t.optJSONObject("term");
                    String tn = term == null ? "" : clean(term, "name");
                    String mark = clean(t, "mark");
                    String avg = clean(t, "avgMark");
                    if (mark.isEmpty() && avg.isEmpty()) {
                        continue;
                    }
                    String value = !mark.isEmpty() ? mark : "ср. " + avg;
                    String label = tn.isEmpty() ? "период" : shortTerm(tn);
                    line.addView(markChip(label + " · " + value, value));
                    any = true;
                }
            }
            JSONArray years = s.optJSONArray("yearTotals");
            if (years != null) {
                for (int j = 0; j < years.length(); j++) {
                    JSONObject y = years.optJSONObject(j);
                    if (y == null) {
                        continue;
                    }
                    JSONObject period = y.optJSONObject("period");
                    String pn = period == null ? "" : clean(period, "periodName");
                    String mark = clean(y, "mark");
                    if (mark.isEmpty()) {
                        continue;
                    }
                    if (pn.isEmpty()) {
                        pn = "Итог";
                    }
                    line.addView(markChip(pn + " · " + mark, mark));
                    any = true;
                }
            }
            if (!any) {
                TextView none = Ui.text(this, "оценок пока нет", 12, Ui.SECONDARY, false);
                none.setPadding(0, Ui.dp(this, 6), 0, 0);
                card.addView(none);
            } else {
                HorizontalScrollView hsv = new HorizontalScrollView(this);
                hsv.setHorizontalScrollBarEnabled(false);
                hsv.addView(line);
                hsv.setClickable(true);
                hsv.setOnClickListener(openCalc);
                card.addView(hsv);
            }
            marksList.addView(card);
            shown++;
        }

        if (shown == 0) {
            addPlaceholder(marksList, "Оценки за период пока не выставлены.");
        }
        addReportsSection(marksList);
    }

    /** Блок в самом низу «Оценок»: компиляция всех отчётов «Сетевого города». */
/** Карточка «Отчёты»: открывает экран официальных PDF-отчётов СГО. */
    private void addReportsSection(LinearLayout parent) {
        LinearLayout quickCard = Ui.card(this);
        quickCard.addView(Ui.text(this, "Быстрый отчёт", 16, Ui.TEXT, true));
        TextView quickSub = Ui.text(this, "Успеваемость и посещаемость — локальный PDF за пару секунд",
                12, Ui.SECONDARY, false);
        quickSub.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 8));
        quickCard.addView(quickSub);
        TextView quickBtn = Ui.text(this, "Сформировать отчёт", 14, ThemeManager.onAccent(this), true);
        quickBtn.setGravity(Gravity.CENTER);
        quickBtn.setBackground(Ui.round(this, ThemeManager.accent(this), 14));
        int qbp = Ui.dp(this, 12);
        quickBtn.setPadding(qbp, qbp, qbp, qbp);
        quickBtn.setOnClickListener(v -> startActivity(new Intent(this, ReportActivity.class)));
        quickCard.addView(quickBtn);
        parent.addView(quickCard);

        LinearLayout card = Ui.card(this);
        TextView title = Ui.text(this, "📄 Отчёты «Сетевого города»", 16, Ui.TEXT, true);
        card.addView(title);
        TextView sub = Ui.text(this, "Официальные PDF «Сетевого города» — те же, что на сайте",
                12, Ui.SECONDARY, false);
        sub.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 8));
        card.addView(sub);

        TextView button = Ui.text(this, "Скачать", 14,
                ThemeManager.onAccent(this), true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(Ui.round(this, ThemeManager.accent(this), 14));
        int bp = Ui.dp(this, 12);
        button.setPadding(bp, bp, bp, bp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        button.setLayoutParams(lp);
        button.setOnClickListener(v -> startActivity(new Intent(this, ReportsActivity.class)));
        card.addView(button);


        TextView hint = Ui.text(this, "PDF сохраняются в «Загрузки / FreshSGO»", 11,
                Ui.SECONDARY, false);
        hint.setPadding(0, Ui.dp(this, 6), 0, 0);
        card.addView(hint);
        parent.addView(card);
    }

    private void markSeenFromFetch(JSONArray term, JSONArray anns) {
        java.util.Set<String> seenMarks = new java.util.HashSet<>();
        String rawMarks = Store.get(this, "seenMarks", "");
        if (!rawMarks.isEmpty()) {
            for (String s : rawMarks.split("\n")) {
                if (!s.isEmpty()) {
                    seenMarks.add(s);
                }
            }
        }
        for (int i = 0; i < term.length(); i++) {
            JSONObject a = term.optJSONObject(i);
            if (a == null) {
                continue;
            }
            String mark = markOf(a);
            if (!mark.isEmpty()) {
                seenMarks.add(a.optLong("assignmentId", 0) + "|" + mark);
            }
        }
        Store.set(this, "seenMarks", joinLimited(seenMarks, 400));

        java.util.Set<String> seenAnn = new java.util.HashSet<>();
        String rawAnn = Store.get(this, "seenAnn", "");
        if (!rawAnn.isEmpty()) {
            for (String s : rawAnn.split("\n")) {
                if (!s.isEmpty()) {
                    seenAnn.add(s);
                }
            }
        }
        for (int i = 0; i < anns.length(); i++) {
            JSONObject a = anns.optJSONObject(i);
            if (a == null) {
                continue;
            }
            long id = a.optLong("announcementId", 0);
            if (id > 0) {
                seenAnn.add(String.valueOf(id));
            }
        }
        Store.set(this, "seenAnn", joinLimited(seenAnn, 300));
        Store.set(this, "pollInit", "1");
    }
    private void markSeenMail(JSONObject inbox) {
        JSONArray items = inbox == null ? null : inbox.optJSONArray("items");
        if (items == null) {
            return;
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        String raw = Store.get(this, "seenMail", "");
        if (!raw.isEmpty()) {
            for (String s : raw.split("\n")) {
                if (!s.isEmpty()) {
                    seen.add(s);
                }
            }
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject m = items.optJSONObject(i);
            if (m != null) {
                seen.add(String.valueOf(m.optLong("id", 0)));
            }
        }
        Store.set(this, "seenMail", joinLimited(seen, 400));
    }

    private void parseGradeEvents(JSONArray events) {
        subjectMarks.clear();
        if (events == null) {
            return;
        }
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            if (e == null) {
                continue;
            }
            String type = clean(e, "type");
            if (!type.isEmpty() && !type.toLowerCase().contains("result")) {
                continue;
            }
            String subj = clean(e, "subjectName");
            if (subj.isEmpty()) {
                subj = clean(e, "subject");
            }
            if (subj.isEmpty()) {
                JSONObject sg = e.optJSONObject("subjectGroup");
                if (sg != null) {
                    subj = clean(sg, "name");
                }
            }
            Double mark = numberOf(e, "mark", "result", "value", "markValue", "resultMark");
            if (subj.isEmpty() || mark == null) {
                continue;
            }
            Double w = numberOf(e, "weight");
            double weight = (w == null || w <= 0) ? 1.0 : w;
            List<MarkItem> list = subjectMarks.get(subj);
            if (list == null) {
                list = new ArrayList<>();
                subjectMarks.put(subj, list);
            }
            list.add(new MarkItem(mark, weight));
        }
        saveGradesSnapshot();
    }

    /**
     * Сохраняет снимок оценок локально. На сервер он НЕ уходит: отправка (AdminApi.syncGrades)
     * выполняется только из «Друзей», когда пользователь сам открыл эту функцию.
     */
    private void saveGradesSnapshot() {
        if (subjectMarks.isEmpty()) {
            return;
        }
        try {
            JSONArray subjects = new JSONArray();
            for (Map.Entry<String, List<MarkItem>> e : subjectMarks.entrySet()) {
                JSONObject s = new JSONObject();
                s.put("name", e.getKey());
                JSONArray marks = new JSONArray();
                for (MarkItem m : e.getValue()) {
                    JSONObject item = new JSONObject();
                    item.put("v", m.value);
                    item.put("w", m.weight);
                    marks.put(item);
                }
                s.put("marks", marks);
                subjects.put(s);
            }
            JSONObject payload = new JSONObject();
            payload.put("subjects", subjects);
            Store.set(this, "myGradesSnapshot", payload.toString());
        } catch (Exception ignored) {
        }
    }

    private void openCalculator(String subjectName, JSONObject totalItem) {
        List<MarkItem> found = findMarks(subjectName);
        final List<MarkItem> marks = found == null ? new ArrayList<>() : found;
        CalculatorActivity.pendingSubject = subjectName;
        CalculatorActivity.pendingMarks = new ArrayList<>(marks);
        startActivity(new Intent(this, CalculatorActivity.class));
        if (true) {
            return;
        }

        double sum = 0;
        double totalW = 0;
        for (MarkItem m : marks) {
            sum += m.value * m.weight;
            totalW += m.weight;
        }
        final double sumW = sum;
        final double allW = totalW;
        final int n = marks.size();
        final double cur = totalW > 0 ? sum / totalW : 0;

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        content.setPadding(pad, Ui.dp(this, 8), pad, 0);

        TextView title = Ui.text(this, subjectName, 18, Ui.TEXT, true);
        content.addView(title);

        String avgText;
        if (n > 0) {
            avgText = String.format(Locale.US, "Средневзвешенный %.2f · %d %s", cur, n,
                    plural(n, "оценка", "оценки", "оценок"));
        } else {
            avgText = "Отдельных оценок за период нет";
        }
        TextView avg = Ui.text(this, avgText, 13, Ui.SECONDARY, false);
        avg.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        content.addView(avg);

        if (n > 0) {
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            int startIdx = Math.max(0, n - 24);
            for (int i = startIdx; i < n; i++) {
                MarkItem item = marks.get(i);
                String text = fmt(item.value);
                TextView chip = Ui.chip(this, text, Ui.markBg(text), Ui.markColor(text), 13);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Ui.dp(this, 5);
                chip.setLayoutParams(lp);
                chips.addView(chip);
            }
            hsv.addView(chips);
            content.addView(hsv);
            TextView weightHint = Ui.text(this, "Вес оценки учитывается в расчёте", 11, Ui.SECONDARY, false);
            weightHint.setPadding(0, Ui.dp(this, 6), 0, 0);
            content.addView(weightHint);
        }

        TextView targetLabel = Ui.text(this, "Какая оценка нужна", 12, Ui.SECONDARY, false);
        targetLabel.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
        content.addView(targetLabel);

        final int[] target = {5};
        LinearLayout targetRow = new LinearLayout(this);
        targetRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] targetChips = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int grade = 3 + i;
            TextView chip = Ui.text(this, String.valueOf(grade), 15, Ui.TEXT, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = Ui.dp(this, 8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                target[0] = grade;
                for (int j = 0; j < 3; j++) {
                    boolean sel = (3 + j) == grade;
                    targetChips[j].setBackground(Ui.round(this, sel
                            ? ThemeManager.accent(this) : ThemeManager.light(this), 12));
                    targetChips[j].setTextColor(sel ? ThemeManager.onAccent(this) : Ui.SECONDARY);
                }
            });
            targetChips[i] = chip;
            targetRow.addView(chip);
        }
        content.addView(targetRow);
        targetChips[2].setBackground(Ui.round(this, ThemeManager.accent(this), 12));
        targetChips[0].setBackground(Ui.round(this, ThemeManager.light(this), 12));
        targetChips[1].setBackground(Ui.round(this, ThemeManager.light(this), 12));
        targetChips[0].setTextColor(0xFF7A7059);
        targetChips[1].setTextColor(0xFF7A7059);

        TextView countLabel = Ui.text(this, "Сколько оценок ещё поставят", 12, Ui.SECONDARY, false);
        countLabel.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
        content.addView(countLabel);

        final int[] k = {3};
        LinearLayout stepper = new LinearLayout(this);
        stepper.setOrientation(LinearLayout.HORIZONTAL);
        stepper.setGravity(Gravity.CENTER_VERTICAL);

        TextView minus = Ui.text(this, "−", 20, Ui.TEXT, true);
        minus.setGravity(Gravity.CENTER);
        minus.setBackground(Ui.round(this, ThemeManager.light(this), 12));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 40));
        minus.setLayoutParams(mlp);
        stepper.addView(minus);

        final TextView countView = Ui.text(this, "3", 17, Ui.TEXT, true);
        countView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f);
        countView.setLayoutParams(clp);
        stepper.addView(countView);

        TextView plus = Ui.text(this, "+", 20, Ui.TEXT, true);
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(Ui.round(this, ThemeManager.accent(this), 12));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 40));
        plus.setLayoutParams(plp);
        stepper.addView(plus);
        content.addView(stepper);

        final TextView result = Ui.text(this, "", 14, 0xFF3F3413, false);
        result.setLineSpacing(Ui.dp(this, 3), 1f);
        plus.setTextColor(ThemeManager.onAccent(this));
        result.setBackground(Ui.round(this, ThemeManager.light(this), 14));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(this, 16);
        result.setLayoutParams(rlp);
        int rp = Ui.dp(this, 12);
        result.setPadding(rp, rp, rp, rp);
        content.addView(result);

        final Runnable recompute = () -> result.setText(calcText(marks, sumW, allW, target[0], k[0]));
        minus.setOnClickListener(v -> {
            if (k[0] > 0) {
                k[0]--;
                countView.setText(String.valueOf(k[0]));
                recompute.run();
            }
        });
        plus.setOnClickListener(v -> {
            if (k[0] < 12) {
                k[0]++;
                countView.setText(String.valueOf(k[0]));
                recompute.run();
            }
        });
        recompute.run();

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(scroll)
                .setPositiveButton("Закрыть", null)
                .show();
        if (dialog.getWindow() != null) {
            ThemeManager.tintView(dialog.getWindow().getDecorView());
        }
    }

    private List<MarkItem> findMarks(String subjectName) {
        List<MarkItem> exact = subjectMarks.get(subjectName);
        if (exact != null && !exact.isEmpty()) {
            return exact;
        }
        String norm = subjectName.toLowerCase().trim();
        for (Map.Entry<String, List<MarkItem>> e : subjectMarks.entrySet()) {
            String key = e.getKey().toLowerCase().trim();
            if (key.equals(norm) || key.contains(norm) || norm.contains(key)) {
                return e.getValue();
            }
        }
        return null;
    }

    private String calcText(List<MarkItem> marks, double sum, double totalW, int target, int k) {
        int n = marks.size();
        if (n == 0 || totalW <= 0) {
            return "Пока нет отдельных оценок — как только их выставят, калькулятор посчитает, сколько нужно до «" + target + "».";
        }
        double cur = sum / totalW;
        double avgWeight = totalW / n;
        double threshold = target - 0.5;
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "Средневзвешенный %.2f. ", cur));

        if (k == 0) {
            if (cur >= threshold) {
                sb.append("Для «").append(target).append("» уже достаточно.");
            } else {
                sb.append("До «").append(target).append("» не хватает баллов — добавьте будущие оценки.");
            }
            return sb.toString();
        }

        double needWeighted = Math.ceil(threshold * (totalW + k * avgWeight) - sum - 1e-9);
        double needMarks = Math.ceil(needWeighted / avgWeight - 1e-9);
        if (needMarks <= 0) {
            sb.append("Для «").append(target).append("» уже достаточно, даже если следующие ").append(k)
                    .append(" будут двойками.");
            return sb.toString();
        }
        if (needMarks > 5.0 * k) {
            int kmin = minMarks(sum, totalW, avgWeight, threshold);
            sb.append("Даже ").append(k).append(" пятёрок не хватит.");
            if (kmin > 0) {
                sb.append(" Нужно минимум ").append(kmin).append(" ")
                        .append(plural(kmin, "оценка", "оценки", "оценок")).append(" подряд на 5.");
            }
            return sb.toString();
        }

        int best5 = -1, best4 = -1, best3 = -1;
        outer:
        for (int f5 = 0; f5 <= k; f5++) {
            for (int f4 = 0; f4 <= k - f5; f4++) {
                int f3 = k - f5 - f4;
                double s = 5 * f5 + 4 * f4 + 3 * f3;
                if (s >= needMarks) {
                    best5 = f5;
                    best4 = f4;
                    best3 = f3;
                    break outer;
                }
            }
        }
        if (best5 < 0) {
            sb.append("Не получается подобрать — увеличьте число оценок.");
            return sb.toString();
        }
        List<String> parts = new ArrayList<>();
        if (best5 > 0) {
            parts.add(best5 + " " + plural(best5, "пятёрка", "пятёрки", "пятёрок"));
        }
        if (best4 > 0) {
            parts.add(best4 + " " + plural(best4, "четвёрка", "четвёрки", "четвёрок"));
        }
        if (best3 > 0) {
            parts.add(best3 + " " + plural(best3, "тройка", "тройки", "троек"));
        }
        sb.append("Нужно: ").append(String.join(", ", parts)).append(".");
        double sumAdd = 5 * best5 + 4 * best4 + 3 * best3;
        double newAvg = (sum + sumAdd * avgWeight) / (totalW + k * avgWeight);
        sb.append(String.format(Locale.US, " Средневзвешенный станет %.2f.", newAvg));
        int only5 = (int) Math.ceil(needMarks / 5.0);
        if (only5 <= k && best5 < only5) {
            sb.append(" Если только пятёрки — понадобится ").append(only5).append(".");
        }
        return sb.toString();
    }
    private static int minMarks(double sum, double totalW, double avgWeight, double threshold) {
        double need = threshold * totalW - sum;
        if (need <= 0) {
            return 0;
        }
        return (int) Math.ceil(need / ((5.0 - threshold) * avgWeight));
    }

    // ─────────────── объявления ───────────────

/** Рисует объявления школы (только относящиеся к выбранной школе). */
    private void renderAnnouncements(JSONArray items) {
        announcements = items == null ? new JSONArray() : items;
        annList.removeAllViews();
        if (announcements.length() == 0) {
            addPlaceholder(annList, "Объявлений пока нет.");
            return;
        }
        TextView title = Ui.text(this, "Объявления школы", 18, Ui.TEXT, true);
        title.setPadding(Ui.dp(this, 6), Ui.dp(this, 2), 0, Ui.dp(this, 2));
        annList.addView(title);
        TextView sortHint = Ui.text(this, "Сначала новые · нажмите, чтобы раскрыть", 12, Ui.SECONDARY, false);
        sortHint.setPadding(Ui.dp(this, 6), 0, 0, Ui.dp(this, 10));
        annList.addView(sortHint);

        List<JSONObject> sorted = new ArrayList<>();
        int hiddenOtherSchool = 0;
        for (int i = 0; i < announcements.length(); i++) {
            JSONObject a = announcements.optJSONObject(i);
            if (a == null) {
                continue;
            }
            if (SchoolFilter.matches(this, a)) {
                sorted.add(a);
            } else {
                hiddenOtherSchool++;
            }
        }
        sorted.sort((x, y) -> clean(y, "postDate").compareTo(clean(x, "postDate")));
        String seenDate = Store.get(this, "annSeenDate", "");

        for (int i = 0; i < sorted.size(); i++) {
            JSONObject a = sorted.get(i);
            long annId = a.optLong("announcementId", 0);
            if (annId == 0) {
                annId = (clean(a, "title") + clean(a, "postDate")).hashCode();
            }
            final long key = annId;
            final JSONObject item = a;
            boolean isNew = !seenDate.isEmpty() && clean(a, "postDate").length() >= 10
                    && clean(a, "postDate").substring(0, 10).compareTo(seenDate) > 0;
            boolean expanded = expandedAnnouncements.contains(key);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = Ui.dp(this, 10);
            card.setLayoutParams(clp);

            LinearLayout header = new LinearLayout(this);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.TOP);
            int p = Ui.dp(this, 12);
            header.setPadding(p, p, p, Ui.dp(this, 8));

            String post = clean(a, "postDate");
            String[] dp = post.length() >= 10 ? dayParts(post.substring(0, 10)) : new String[]{"?", "", ""};
            LinearLayout dateBox = new LinearLayout(this);
            dateBox.setOrientation(LinearLayout.VERTICAL);
            dateBox.setGravity(Gravity.CENTER);
            dateBox.setBackgroundResource(R.drawable.bg_date);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 52));
            dlp.rightMargin = Ui.dp(this, 12);
            dateBox.setLayoutParams(dlp);
            TextView dayNum = Ui.text(this, dp[0], 18, Ui.TEXT, true);
            dayNum.setGravity(Gravity.CENTER);
            dateBox.addView(dayNum);
            TextView month = Ui.text(this, dp.length > 2 ? dp[2] : "", 10, 0xFF5C4A00, false);
            month.setGravity(Gravity.CENTER);
            dateBox.addView(month);
            header.addView(dateBox);

            LinearLayout titleBox = new LinearLayout(this);
            titleBox.setOrientation(LinearLayout.VERTICAL);
            titleBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            header.addView(titleBox);

            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.TOP);
            TextView titleView = Ui.text(this, clean(a, "title"), 15, Ui.TEXT, true);
            titleView.setMaxLines(3);
            titleView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            titleRow.addView(titleView);
            if (isNew) {
                TextView badge = Ui.chip(this, "новое", 0xFFFFD60A, 0xFF1F1B0A, 10);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.leftMargin = Ui.dp(this, 8);
                badge.setLayoutParams(blp);
                titleRow.addView(badge);
            }
            titleBox.addView(titleRow);

            JSONObject author = a.optJSONObject("author");
            String authorName = author == null ? "" : clean(author, "name");
            TextView meta = Ui.text(this, (authorName.isEmpty() ? "" : authorName + " · ") + postDateText(post),
                    11, Ui.SECONDARY, false);
            meta.setPadding(0, Ui.dp(this, 3), 0, 0);
            titleBox.addView(meta);

            TextView chevron = Ui.text(this, expanded ? "⌃" : "⌄", 18, Ui.SECONDARY, false);
            chevron.setPadding(Ui.dp(this, 6), 0, 0, 0);
            header.addView(chevron);
            card.addView(header);

            String desc = clean(a, "description");
            String previewText = Ui.stripHtml(desc);
            TextView preview = Ui.text(this, previewText, 13, 0xFF4A422E, false);
            preview.setMaxLines(3);
            preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
            preview.setPadding(p, 0, p, Ui.dp(this, 10));
            preview.setVisibility(expanded ? View.GONE : View.VISIBLE);
            card.addView(preview);

            LinearLayout full = new LinearLayout(this);
            full.setOrientation(LinearLayout.VERTICAL);
            full.setPadding(p, 0, p, Ui.dp(this, 12));
            full.setVisibility(expanded ? View.VISIBLE : View.GONE);

            TextView fullText = Ui.text(this, "", 14, 0xFF3F3413, false);
            fullText.setText(Ui.rich(desc));
            Ui.enableLinks(fullText);
            fullText.setLineSpacing(Ui.dp(this, 3), 1f);
            full.addView(fullText);

            JSONArray files = a.optJSONArray("attachments");
            if (files != null && files.length() > 0) {
                TextView fl = Ui.text(this, "Вложения", 11, Ui.SECONDARY, true);
                fl.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 2));
                full.addView(fl);
                for (int j = 0; j < files.length(); j++) {
                    JSONObject f = files.optJSONObject(j);
                    if (f == null) {
                        continue;
                    }
                    String name = clean(f, "originalFileName");
                    if (name.isEmpty()) {
                        name = clean(f, "fileName");
                    }
                    if (name.isEmpty()) {
                        name = clean(f, "name");
                    }
                    long attId = f.optLong("id", f.optLong("attachmentId", 0));
                    String link = clean(f, "link");
                    if (link.isEmpty()) {
                        link = clean(f, "url");
                    }
                    if (name.isEmpty() && link.isEmpty()) {
                        continue;
                    }
                    if (name.isEmpty()) {
                        name = link;
                    }
                    full.addView(buildAttachmentRow(name, attId, link));
                }
            }

            card.addView(full);
            header.setOnClickListener(v -> {
                boolean now = expandedAnnouncements.contains(key);
                if (now) {
                    expandedAnnouncements.remove(key);
                } else {
                    expandedAnnouncements.add(key);
                }
                preview.setVisibility(now ? View.VISIBLE : View.GONE);
                full.setVisibility(now ? View.GONE : View.VISIBLE);
                chevron.setText(now ? "⌄" : "⌃");
            });
            card.setOnClickListener(v -> header.performClick());
            annList.addView(card);
        }

        if (sorted.isEmpty()) {
            addPlaceholder(annList, "Объявлений вашей школы пока нет.");
        }

        if (hiddenOtherSchool > 0) {
            TextView hidden = Ui.text(this, "Скрыто объявлений других школ: " + hiddenOtherSchool,
                    11, Ui.SECONDARY, false);
            hidden.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 10));
            annList.addView(hidden);
        }
        TextView source = Ui.text(this, "Источник: «Сетевой город»", 11,
                Ui.SECONDARY, false);
        source.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), Ui.dp(this, 10));
        annList.addView(source);
    }

    private TextView buildAttachmentRow(String name, final long attId, final String link) {
        TextView t = Ui.text(this, "📎  " + name, 13, Ui.LINK, false);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        t.setOnClickListener(v -> {
            if (attId > 0) {
                downloadAttachment(attId, name);
            } else if (link != null && !link.isEmpty()) {
                openLink(link);
            } else if (name.startsWith("http")) {
                openLink(name);
            } else {
                Toast.makeText(this, "Файл недоступен", Toast.LENGTH_SHORT).show();
            }
        });
        return t;
    }

    private void openLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show();
        }
    }

    private void downloadAttachment(long id, String name) {
        String safe = (name == null || name.trim().isEmpty()) ? ("file_" + id)
                : name.replaceAll("[\\\\/:*?\"<>|]", "_");
        try {
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            if (dm == null) {
                throw new Exception("no download manager");
            }
            DownloadManager.Request req = new DownloadManager.Request(
                    Uri.parse(SgoApi.attachmentUrl(base, id)));
            req.addRequestHeader("Authorization", "Bearer " + token);
            req.setTitle(safe);
            req.setDescription("Скачивание из Сетевого города");
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            try {
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "FreshSGO/" + safe);
            } catch (Exception e) {
                req.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, safe);
            }
            dm.enqueue(req);
            Toast.makeText(this, "Скачиваем: " + safe, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось начать скачивание", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadAttachmentsDialog(long assignmentId) {
        Toast.makeText(this, "Загружаем вложения…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                final JSONArray arr = SgoApi.attachments(base, token, assignmentId);
                ui.post(() -> {
                    if (arr.length() == 0) {
                        Toast.makeText(this, "Вложений нет", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    final String[] names = new String[arr.length()];
                    final long[] ids = new long[arr.length()];
                    final String[] links = new String[arr.length()];
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject f = arr.optJSONObject(i);
                        String n = f == null ? "" : clean(f, "originalFileName");
                        if (n.isEmpty() && f != null) {
                            n = clean(f, "fileName");
                        }
                        if (n.isEmpty() && f != null) {
                            n = clean(f, "name");
                        }
                        names[i] = n.isEmpty() ? ("Файл " + (i + 1)) : ("📎 " + n);
                        ids[i] = f == null ? 0 : f.optLong("id", f.optLong("attachmentId", 0));
                        links[i] = f == null ? "" : clean(f, "link");
                    }
                    new AlertDialog.Builder(this)
                            .setTitle("Вложения")
                            .setItems(names, (d, which) -> {
                                if (ids[which] > 0) {
                                    downloadAttachment(ids[which], names[which].replace("📎 ", ""));
                                } else if (!links[which].isEmpty()) {
                                    openLink(links[which]);
                                }
                            })
                            .setNegativeButton("Закрыть", null)
                            .show();
                });
            } catch (Exception e) {
                ui.post(() -> Toast.makeText(this, "Не удалось загрузить вложения", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }
    private void showAnnouncement(JSONObject a) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        content.setPadding(pad, Ui.dp(this, 8), pad, 0);

        TextView title = Ui.text(this, clean(a, "title"), 17, Ui.TEXT, true);
        content.addView(title);
        TextView meta = Ui.text(this, postDateText(clean(a, "postDate")), 12, Ui.SECONDARY, false);
        meta.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        content.addView(meta);
        TextView text = Ui.text(this, Ui.stripHtml(clean(a, "description")), 14, 0xFF3F3413, false);
        text.setLineSpacing(Ui.dp(this, 3), 1f);
        content.addView(text);

        JSONArray files = a.optJSONArray("attachments");
        if (files != null && files.length() > 0) {
            TextView fl = Ui.text(this, "Файлы:", 12, Ui.SECONDARY, true);
            fl.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 2));
            content.addView(fl);
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.optJSONObject(i);
                if (f == null) {
                    continue;
                }
                String name = clean(f, "fileName");
                if (name.isEmpty()) {
                    name = clean(f, "name");
                }
                content.addView(Ui.text(this, "• " + name, 13, 0xFF5C4A00, false));
            }
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        new AlertDialog.Builder(this).setView(scroll).setPositiveButton("Закрыть", null).show();
    }

    // ─────────────── служебное ───────────────

    private void loadMail(final String box) {
        styleMailTabs();
        String cached = Store.get(this, "mail_" + box, "");
        if (!cached.isEmpty() && mailList.getChildCount() == 0) {
            renderMail(parseObject(cached));
        }
        final long uid = Store.getLong(this, "userId", 0);
        if (uid <= 0) {
            return;
        }
        new Thread(() -> {
            try {
                JSONObject data = SgoApi.mailMessages(base, token, uid, box, 1, 27);
                Store.set(this, "mail_" + box, data.toString());
                final int unread = SgoApi.mailUnreadCount(base, token, uid);
                ui.post(() -> {
                    if (box.equals(mailBox)) {
                        renderMail(data);
                    }
                    updateMailBadge(unread);
                });
            } catch (SgoApi.SessionExpired se) {
                ui.post(this::openLogin);
            } catch (Exception e) {
                Log.w(TAG, "mail load failed", e);
                ui.post(() -> Toast.makeText(this, "Не удалось загрузить почту", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void switchMailBox(String box) {
        if (box.equals(mailBox)) {
            return;
        }
        mailBox = box;
        mailList.removeAllViews();
        styleMailTabs();
        String cached = Store.get(this, "mail_" + box, "");
        if (!cached.isEmpty()) {
            renderMail(parseObject(cached));
        }
        loadMail(box);
    }

    private void styleMailTabs() {
        boolean inbox = "INBOX".equals(mailBox);
        int accent = ThemeManager.accent(this);
        int on = ThemeManager.onAccent(this);
        mailInboxTab.setBackground(inbox
                ? Ui.round(this, accent, 18)
                : Ui.roundStroke(this, 0xFFFFFFFF, 18, 0xFFE4DCC6));
        mailInboxTab.setTextColor(inbox ? on : 0xFF7A7059);
        mailInboxTab.setTypeface(inbox ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        mailSentTab.setBackground(inbox
                ? Ui.roundStroke(this, 0xFFFFFFFF, 18, 0xFFE4DCC6)
                : Ui.round(this, accent, 18));
        mailSentTab.setTextColor(inbox ? 0xFF7A7059 : on);
        mailSentTab.setTypeface(inbox ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
        if (mailCompose != null) {
            mailCompose.setBackground(Ui.round(this, ThemeManager.light(this), 18));
        }
    }

    private void updateMailBadge(int unread) {
        mailUnread = unread;
        if (navMailLabel != null) {
            navMailLabel.setText(unread > 0 ? "Почта · " + unread : "Почта");
        }
    }

/** Рисует список писем: отправитель, дата, тема и превью. */
    private void renderMail(JSONObject data) {         mailList.removeAllViews();         JSONArray items = data == null ? null : data.optJSONArray("items");         if (items == null || items.length() == 0) {             addPlaceholder(mailList, "INBOX".equals(mailBox) ? "Входящих писем нет." : "Писем нет.");             return;         }         TextView title = Ui.text(this, "INBOX".equals(mailBox) ? "Входящие" : "Отправленные",                 18, Ui.TEXT, true);         title.setPadding(Ui.dp(this, 6), Ui.dp(this, 2), 0, Ui.dp(this, 10));         mailList.addView(title);          for (int i = 0; i < items.length(); i++) {             JSONObject m = items.optJSONObject(i);             if (m == null) {                 continue;             }             final long id = m.optLong("id", 0);             boolean unread = !m.optBoolean("read", true);             String subject = clean(m, "subject");             if (subject.isEmpty()) {                 subject = "(без темы)";             }             String author = authorNameOf(m);             if (author.isEmpty()) {                 author = "Без отправителя";             }             String sent = postDateText(clean(m, "sent"));             String preview = Ui.stripHtml(clean(m, "text"));              LinearLayout card = new LinearLayout(this);             card.setOrientation(LinearLayout.VERTICAL);             card.setBackgroundResource(R.drawable.bg_card);             LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(                     ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);             clp.bottomMargin = Ui.dp(this, 10);             card.setLayoutParams(clp);             int p = Ui.dp(this, 14);             card.setPadding(p, p, p, p);             card.setClickable(true);             card.setOnClickListener(v -> openMail(id));              LinearLayout top = new LinearLayout(this);             top.setOrientation(LinearLayout.HORIZONTAL);             top.setGravity(Gravity.CENTER_VERTICAL);              if (unread) {                 View dot = new View(this);                 LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8));                 dlp.rightMargin = Ui.dp(this, 8);                 dot.setLayoutParams(dlp);                 dot.setBackground(Ui.round(this, ThemeManager.accent(this), 4));                 top.addView(dot);             }              TextView authorView = Ui.text(this, author, 14, unread ? Ui.TEXT : 0xFF5A5445, unread);             authorView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));             authorView.setMaxLines(1);             authorView.setEllipsize(android.text.TextUtils.TruncateAt.END);             top.addView(authorView);              TextView dateView = Ui.text(this, sent, 11, Ui.SECONDARY, false);             dateView.setPadding(Ui.dp(this, 8), 0, 0, 0);             top.addView(dateView);             card.addView(top);              TextView subjectView = Ui.text(this, subject, 15, Ui.TEXT, unread);             subjectView.setMaxLines(2);             subjectView.setEllipsize(android.text.TextUtils.TruncateAt.END);             subjectView.setPadding(unread ? Ui.dp(this, 16) : 0, Ui.dp(this, 6), 0, 0);             card.addView(subjectView);              if (!preview.isEmpty()) {                 TextView pv = Ui.text(this, preview, 13, Ui.SECONDARY, false);                 pv.setMaxLines(2);                 pv.setEllipsize(android.text.TextUtils.TruncateAt.END);                 pv.setPadding(unread ? Ui.dp(this, 16) : 0, Ui.dp(this, 4), 0, 0);                 card.addView(pv);             }             mailList.addView(card);         }     }     private void openMail(long id) {
        Intent i = new Intent(this, MailViewActivity.class);
        i.putExtra("mailId", id);
        i.putExtra("mailBox", mailBox);
        startActivity(i);
    }

    private static JSONObject parseObject(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new JSONObject();
        }
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static String authorNameOf(JSONObject m) {
        Object a = m.opt("author");
        if (a instanceof JSONObject) {
            return clean((JSONObject) a, "name");
        }
        if (a != null && a != JSONObject.NULL) {
            String s = String.valueOf(a);
            return "null".equalsIgnoreCase(s) ? "" : s;
        }
        return "";
    }
    private static Map<Long, List<JSONObject>> groupAssignments(JSONArray assignments) {
        Map<Long, List<JSONObject>> map = new HashMap<>();
        for (int i = 0; i < assignments.length(); i++) {
            JSONObject a = assignments.optJSONObject(i);
            if (a == null) {
                continue;
            }
            long mid = a.optLong("classmeetingId", 0);
            List<JSONObject> list = map.get(mid);
            if (list == null) {
                list = new ArrayList<>();
                map.put(mid, list);
            }
            list.add(a);
        }
        return map;
    }

    private static Map<String, List<JSONObject>> groupByDay(JSONArray meetings) {
        Map<String, List<JSONObject>> byDay = new java.util.TreeMap<>();
        for (int i = 0; i < meetings.length(); i++) {
            JSONObject m = meetings.optJSONObject(i);
            if (m == null) {
                continue;
            }
            String day = m.optString("day", "");
            if (day.length() < 10) {
                continue;
            }
            List<JSONObject> list = byDay.get(day);
            if (list == null) {
                list = new ArrayList<>();
                byDay.put(day, list);
            }
            list.add(m);
        }
        for (List<JSONObject> list : byDay.values()) {
            list.sort(MainActivity::compareLessons);
        }
        return byDay;
    }

    private static int compareLessons(JSONObject a, JSONObject b) {
        int na = a.optInt("scheduleTimeNumber", a.optInt("order", 0));
        int nb = b.optInt("scheduleTimeNumber", b.optInt("order", 0));
        if (na != nb) {
            return Integer.compare(na, nb);
        }
        return a.optString("startTime", "").compareTo(b.optString("startTime", ""));
    }

    private TextView markChip(String label, String mark) {
        TextView chip = Ui.chip(this, label, Ui.markBg(mark), Ui.markColor(mark), 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 6);
        chip.setLayoutParams(lp);
        return chip;
    }

    private void addPlaceholder(LinearLayout parent, String text) {
        TextView t = Ui.text(this, text, 14, Ui.SECONDARY, false);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 28), Ui.dp(this, 16), Ui.dp(this, 16));
        t.setGravity(Gravity.CENTER);
        parent.addView(t);
    }

    private void showErrorState(String msg) {
        diaryList.removeAllViews();
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Не удалось загрузить данные", 15, Ui.RED, true));
        card.addView(Ui.text(this, msg, 13, Ui.SECONDARY, false));
        diaryList.addView(card);
    }

    private static String firstMark(List<JSONObject> list) {
        if (list == null) {
            return "";
        }
        for (JSONObject a : list) {
            String m = markOf(a);
            if (!m.isEmpty()) {
                return m;
            }
        }
        return "";
    }

    private static String markOf(JSONObject a) {
        Object r = a.opt("result");
        if (r == null || r == JSONObject.NULL) {
            return "";
        }
        if (r instanceof Number) {
            double d = ((Number) r).doubleValue();
            if (d == Math.rint(d)) {
                return String.valueOf((int) d);
            }
            return String.valueOf(d);
        }
        String s = String.valueOf(r).trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static Double numberOf(JSONObject o, String... keys) {
        for (String key : keys) {
            Object v = o.opt(key);
            if (v == null || v == JSONObject.NULL) {
                continue;
            }
            if (v instanceof Number) {
                return ((Number) v).doubleValue();
            }
            String s = String.valueOf(v).trim().replace(',', '.');
            if (s.matches("\\d+(\\.\\d+)?")) {
                try {
                    return Double.parseDouble(s);
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private static String teacherNames(JSONArray arr) {
        if (arr == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject t = arr.optJSONObject(i);
            if (t == null) {
                continue;
            }
            String n = clean(t, "name");
            if (n.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(n);
        }
        return sb.toString();
    }

    private static String clean(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL) {
            return "";
        }
        String s = String.valueOf(v);
        if ("null".equalsIgnoreCase(s)) {
            return "";
        }
        return s.trim();
    }

    private static String safeName(JSONObject o) {
        String n = clean(o, "nickName");
        if (n.isEmpty()) {
            n = clean(o, "name");
        }
        if (n.isEmpty()) {
            n = (clean(o, "lastName") + " " + clean(o, "firstName") + " " + clean(o, "middleName")).trim();
        }
        return n.isEmpty() ? "Ученик" : n;
    }

    private static String nonNull(String value, String fallback) {
        return value == null || value.isEmpty() ? fallback : value;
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

    private static String shortTerm(String name) {
        if (name == null) {
            return "";
        }
        String n = name.toLowerCase();
        String digits = n.replaceAll("[^0-9]", "");
        if (n.contains("четверт") && !digits.isEmpty()) {
            return digits + " четв.";
        }
        if (n.contains("полугод") && !digits.isEmpty()) {
            return digits + " полуг.";
        }
        if (n.contains("тримест") && !digits.isEmpty()) {
            return digits + " трим.";
        }
        if (n.contains("семестр") && !digits.isEmpty()) {
            return digits + " сем.";
        }
        return name.length() > 12 ? name.substring(0, 12) + "…" : name;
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

    private static String fmtIso(Calendar c) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    private static String fmtDayMonth(Calendar c) {
        return c.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[c.get(Calendar.MONTH)];
    }

    /** [число, "Понедельник, 23 ноября", "ноя"] */
    private static String[] dayParts(String iso) {
        try {
            int y = Integer.parseInt(iso.substring(0, 4));
            int m = Integer.parseInt(iso.substring(5, 7)) - 1;
            int d = Integer.parseInt(iso.substring(8, 10));
            Calendar c = Calendar.getInstance();
            c.set(y, m, d);
            int idx = c.get(Calendar.DAY_OF_WEEK);
            String name = DAYS[idx == Calendar.SUNDAY ? 6 : idx - 2] + ", " + d + " " + MONTHS[m];
            return new String[]{String.valueOf(d), name, MONTHS_SHORT[m]};
        } catch (Exception e) {
            return new String[]{"?", iso, ""};
        }
    }

    private static String dayName(String iso) {
        try {
            int y = Integer.parseInt(iso.substring(0, 4));
            int m = Integer.parseInt(iso.substring(5, 7)) - 1;
            int d = Integer.parseInt(iso.substring(8, 10));
            Calendar c = Calendar.getInstance();
            c.set(y, m, d);
            int idx = c.get(Calendar.DAY_OF_WEEK);
            return DAYS[idx == Calendar.SUNDAY ? 6 : idx - 2];
        } catch (Exception e) {
            return iso;
        }
    }
    private static String dayTitle(String iso) {
        return dayParts(iso)[1];
    }

    private static String timeOf(String iso) {
        if (iso == null || iso.length() < 16) {
            return "";
        }
        return iso.substring(11, 16);
    }

    private static String postDateText(String iso) {
        if (iso == null || iso.length() < 10) {
            return "";
        }
        try {
            String d = iso.substring(8, 10);
            String m = MONTHS[Integer.parseInt(iso.substring(5, 7)) - 1];
            String time = iso.length() >= 16 ? " " + iso.substring(11, 16) : "";
            return d + " " + m + time;
        } catch (Exception e) {
            return iso;
        }
    }

    private static String fmt(double v) {
        if (v == Math.rint(v)) {
            return String.valueOf((int) v);
        }
        return String.format(Locale.US, "%.2f", v);
    }

    static class MarkItem {
        final double value;
        final double weight;

        MarkItem(double value, double weight) {
            this.value = value;
            this.weight = weight > 0 ? weight : 1.0;
        }
    }
    private static String joinLimited(java.util.Set<String> values, int max) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String s : values) {
            if (n >= max) {
                break;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(s);
            n++;
        }
        return sb.toString();
    }

    private static String plural(int n, String one, String few, String many) {
        int mod10 = Math.abs(n) % 10;
        int mod100 = Math.abs(n) % 100;
        if (mod10 == 1 && mod100 != 11) {
            return one;
        }
        if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) {
            return few;
        }
        return many;
    }
}
