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
            chip.setBackground(Ui.round(this, new int[]{0xFFFFD60A, 0xFF2F80ED, 0xFF27AE60, 0xFF9B51E0}[i], 20));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
            lp.rightMargin = Ui.dp(this, 10);
            chip.setLayoutParams(lp);
            if (ThemeManager.index(this) == i) {
                chip.setBackground(Ui.roundStroke(this, new int[]{0xFFFFD60A, 0xFF2F80ED, 0xFF27AE60, 0xFF9B51E0}[i],
                        20, 0xFF1F1B0A));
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
        String query = queryView.getText().toString().trim();
        if (query.length() < 2) {
            Toast.makeText(this, "Введите хотя бы 2 символа", Toast.LENGTH_SHORT).show();
            return;
        }
        progress.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                final List<JSONObject> list = SgoApi.searchSchools(BASE, query);
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    showSchools(list);
                });
            } catch (Exception e) {
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    Toast.makeText(this, "Ошибка поиска: " + LoginActivity.describe(e), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void showSchools(List<JSONObject> list) {
        if (list.isEmpty()) {
            Toast.makeText(this, "Школы не найдены", Toast.LENGTH_LONG).show();
            return;
        }
        final String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            JSONObject o = list.get(i);
            String shortName = o.optString("shortName", "");
            String full = o.optString("name", "");
            names[i] = full.isEmpty() ? shortName : full;
        }
        new AlertDialog.Builder(this)
                .setTitle("Выберите школу")
                .setItems(names, (d, which) -> {
                    JSONObject o = list.get(which);
                    schoolId = o.optInt("id", 0);
                    schoolName = o.optString("shortName", o.optString("name", ""));
                    schoolView.setText(schoolName);
                    schoolView.setTextColor(Ui.TEXT);
                })
                .setNegativeButton("Отмена", null)
                .show();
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
                SgoApi.Session session = SgoApi.login(BASE, schoolId, login, password);
                Store.set(this, "base", BASE);
                Store.set(this, "login", login);
                Store.setInt(this, "schoolId", schoolId);
                Store.set(this, "schoolName", schoolName);
                Store.set(this, "token", session.accessToken);
                Store.set(this, "refresh", session.refreshToken);
                Store.setLong(this, "tokenExpires", session.expiresAt);
                Store.clearSessionDataOnly(this);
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
