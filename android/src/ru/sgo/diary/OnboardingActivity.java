package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.List;

/** Первоначальная настройка: тема, школа (пресеты), логин и пароль. */
public class OnboardingActivity extends Activity {

    private static final String BASE = "https://sgo.volganet.ru";
    private static final String[] PRESETS = {"МОУ СШ", "МБОУ СОШ", "МАОУ СШ", "МКОУ СОШ",
            "МАОУ лицей", "МБОУ гимназия"};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private EditText queryView;
    private EditText loginView;
    private EditText passwordView;
    private TextView schoolView;
    private Button searchButton;
    private Button startButton;
    private ProgressBar progress;
    private TextView errorView;

    private int schoolId;
    private String schoolName = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);
        ThemeManager.apply(this);

        queryView = findViewById(R.id.onbSchoolQuery);
        loginView = findViewById(R.id.onbLogin);
        passwordView = findViewById(R.id.onbPassword);
        schoolView = findViewById(R.id.onbSchoolView);
        searchButton = findViewById(R.id.onbSearch);
        startButton = findViewById(R.id.onbStart);
        progress = findViewById(R.id.onbProgress);
        errorView = findViewById(R.id.onbError);

        if ("1".equals(Store.get(this, "onboarded", ""))) {
            TextView title = findViewById(R.id.onbTitle);
            TextView subtitle = findViewById(R.id.onbSubtitle);
            title.setText("Вход в аккаунт");
            subtitle.setText("Школа уже выбрана — введите логин и пароль");
        }
        schoolId = Store.getInt(this, "schoolId", 0);
        schoolName = Store.get(this, "schoolName", "");
        if (!schoolName.isEmpty()) {
            schoolView.setText(schoolName);
        }
        loginView.setText(Store.get(this, "login", ""));
        String rememberedQuery = Store.get(this, "schoolQuery", "");
        if (!rememberedQuery.isEmpty()) {
            queryView.setText(rememberedQuery);
        }

        buildThemeRow();
        buildPresets();
        applyTheme();

        searchButton.setOnClickListener(v -> search());
        startButton.setOnClickListener(v -> start());

        PrivacyConsent.ensure(this, () -> {
            if (savedInstanceState == null && !"1".equals(Store.get(this, "welcomeBeforeLoginV1", ""))) {
                Store.set(this, "welcomeBeforeLoginV1", "1");
                Help.showBeforeLogin(this);
            }
        });
    }

    private void applyTheme() {
        ThemeManager.applyWindow(this);
        View header = findViewById(R.id.onbHeader);
        if (header != null) {
            header.setBackgroundColor(ThemeManager.accent(this));
        }
        int accent = ThemeManager.accent(this);
        searchButton.setBackgroundTintList(ColorStateList.valueOf(accent));
        startButton.setBackgroundTintList(ColorStateList.valueOf(accent));
        int on = ThemeManager.onAccent(this);
        searchButton.setTextColor(on);
        startButton.setTextColor(on);
        View root = findViewById(android.R.id.content);
        if (root instanceof android.view.ViewGroup && ((android.view.ViewGroup) root).getChildCount() > 0) {
            ((android.view.ViewGroup) root).getChildAt(0).setBackgroundColor(ThemeManager.bg(this));
        }
    }

    private void buildThemeRow() {
        LinearLayout row = findViewById(R.id.onbThemeRow);
        row.removeAllViews();
        for (int i = 0; i < ThemeManager.NAMES.length; i++) {
            final int index = i;
            TextView chip = Ui.text(this, "", 12, Ui.TEXT, false);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(Ui.round(this, ThemeManager.swatch(i), 20));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
            lp.rightMargin = Ui.dp(this, 10);
            chip.setLayoutParams(lp);
            if (ThemeManager.index(this) == i) {
                chip.setBackground(Ui.roundStroke(this, ThemeManager.swatch(i), 20,
                        i == ThemeManager.NAMES.length - 1 ? 0xFFFFFFFF : 0xFF1F1B0A));
            }
            chip.setOnClickListener(v -> {
                ThemeManager.set(this, index);
                recreate();
            });
            row.addView(chip);
        }
    }

    private void buildPresets() {
        LinearLayout row = findViewById(R.id.onbPresets);
        row.removeAllViews();
        for (String preset : PRESETS) {
            TextView chip = Ui.text(this, preset, 12, 0xFF5C4A00, false);
            chip.setBackground(Ui.round(this, 0xFFFFF7DA, 12));
            chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                queryView.setText(preset);
                search();
            });
            row.addView(chip);
        }
    }

    private void search() {
        searchFor(queryView.getText().toString().trim());
    }

    private void searchFor(final String query) {
        if (query.length() < 2) {
            Toast.makeText(this, "Введите хотя бы 2 символа", Toast.LENGTH_SHORT).show();
            return;
        }
        Store.set(this, "schoolQuery", query);
        progress.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                final List<JSONObject> list = SgoApi.searchSchools(Store.base(this), query);
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    showSchools(list, query);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    Toast.makeText(this, "Ошибка поиска: " + LoginActivity.describe(e), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void showSchools(List<JSONObject> list, String query) {
        SchoolPicker.show(this, list, schoolId, query,
                school -> {
                    schoolId = school.optInt("id", 0);
                    schoolName = school.optString("shortName", school.optString("name", ""));
                    if (schoolName.isEmpty()) {
                        schoolName = "Школа";
                    }
                    schoolView.setText(schoolName);
                    schoolView.setTextColor(ThemeManager.adaptTextColor(this, Ui.TEXT));
                },
                refinedQuery -> {
                    queryView.setText(refinedQuery);
                    searchFor(refinedQuery);
                });
    }

    private void start() {
        if (schoolId <= 0) {
            showError("Выберите школу");
            return;
        }
        String login = loginView.getText().toString().trim();
        String password = passwordView.getText().toString();
        if (login.isEmpty() || password.isEmpty()) {
            showError("Введите логин и пароль");
            return;
        }
        errorView.setVisibility(View.GONE);
        startButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                String base = Store.base(this);
                SgoApi.Session session = SgoApi.login(base, schoolId, login, password);
                Store.set(this, "base", base);
                Store.set(this, "login", login);
                Store.setInt(this, "schoolId", schoolId);
                Store.set(this, "schoolName", schoolName);
                Store.set(this, "token", session.accessToken);
                Store.set(this, "refresh", session.refreshToken);
                Store.setLong(this, "tokenExpires", session.expiresAt);
                Store.clearSessionDataOnly(this);
                // Имя пользователя можно подставлять после выхода; пароль не хранится.
                Store.set(this, "login", login);
                Store.set(this, "webAt", session.webAt);
                Store.set(this, "webRefresh", session.webRefresh);
                Store.setLong(this, "webAtExpires", session.webExpiresAt);
                Store.set(this, "webCookies", session.webCookies);
                Store.set(this, "onboarded", "1");
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    PrivacyConsent.ensure(this, () -> UserRole.ensureSelected(this, () -> {
                        startActivity(new Intent(this, MainActivity.class));
                        finish();
                    }));
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    startButton.setEnabled(true);
                    showError(LoginActivity.describe(e));
                });
            }
        }).start();
    }

    private void showError(String message) {
        errorView.setText(message);
        errorView.setVisibility(View.VISIBLE);
    }
}
