package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.List;

public class LoginActivity extends Activity {

    private TextView schoolView;
    private EditText loginEdit;
    private EditText passwordEdit;
    private EditText serverEdit;
    private Button loginButton;
    private ProgressBar progress;
    private TextView errorText;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private int schoolId;
    private String schoolName = "";
    private volatile boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getIntent().getBooleanExtra("test_session", false)) {
            TestSession.start(this);
            return;
        }
        if (!Store.hasSession(this) && !"1".equals(Store.get(this, "onboarded", ""))) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        if (Store.hasSession(this)) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        setContentView(R.layout.activity_login);
        ThemeManager.apply(this);
        PrivacyConsent.ensure(this, () -> {
            if (savedInstanceState == null && !"1".equals(Store.get(this, "welcomeBeforeLoginV1", ""))) {
                Store.set(this, "welcomeBeforeLoginV1", "1");
                Help.showBeforeLogin(this);
            }
        });

        schoolView = findViewById(R.id.schoolView);
        loginEdit = findViewById(R.id.loginEdit);
        passwordEdit = findViewById(R.id.passwordEdit);
        serverEdit = findViewById(R.id.serverEdit);
        loginButton = findViewById(R.id.loginButton);
        progress = findViewById(R.id.loginProgress);
        errorText = findViewById(R.id.errorText);

        schoolId = Store.getInt(this, "schoolId", 0);
        schoolName = Store.get(this, "schoolName", "");
        loginEdit.setText(Store.get(this, "login", ""));
        serverEdit.setText(Store.get(this, "base", "https://sgo.volganet.ru"));
        updateSchoolView();

        findViewById(R.id.chooseSchool).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSchoolSearch();
            }
        });

        loginButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doLogin();
            }
        });
    }

    private void updateSchoolView() {
        if (schoolName.isEmpty()) {
            schoolView.setText("Школа не выбрана");
            schoolView.setTextColor(ThemeManager.adaptTextColor(this, 0xFF6C7A90));
        } else {
            schoolView.setText(schoolName);
            schoolView.setTextColor(ThemeManager.adaptTextColor(this, 0xFF16202E));
        }
    }

    private void setBusy(boolean b) {
        busy = b;
        loginButton.setEnabled(!b);
        loginButton.setText(b ? "Вход…" : "Войти");
        progress.setVisibility(b ? View.VISIBLE : View.GONE);
        if (b) {
            errorText.setVisibility(View.GONE);
        }
    }

    private void showError(String msg) {
        errorText.setText(msg);
        errorText.setVisibility(View.VISIBLE);
    }

    private void showSchoolSearch() {
        final EditText input = new EditText(this);
        input.setHint("Название школы, например: МОУ СШ № 1");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        int pad = Ui.dp(this, 16);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input);

        Ui.alert(this)
                .setTitle("Поиск школы")
                .setView(box)
                .setPositiveButton("Найти", (d, w) -> searchSchools(input.getText().toString().trim()))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void searchSchools(final String query) {
        if (query.length() < 2) {
            Toast.makeText(this, "Введите хотя бы 2 символа", Toast.LENGTH_SHORT).show();
            return;
        }
        final String base = normalizeBase(serverEdit.getText().toString());
        final ProgressDialogHelper progressDialog = new ProgressDialogHelper(this, "Ищем школу…");
        progressDialog.show();
        new Thread(() -> {
            try {
                final List<JSONObject> list = SgoApi.searchSchools(base, query);
                ui.post(() -> {
                    progressDialog.dismiss();
                    showSchoolList(list);
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    progressDialog.dismiss();
                    Toast.makeText(this, "Ошибка поиска: " + describe(e), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void showSchoolList(List<JSONObject> list) {
        if (list.isEmpty()) {
            Toast.makeText(this, "Школы не найдены. Уточните название.", Toast.LENGTH_LONG).show();
            return;
        }
        final String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            JSONObject o = list.get(i);
            String name = o.optString("shortName", o.optString("name", "Школа"));
            String full = o.optString("name", "");
            names[i] = full.isEmpty() || full.equals(name) ? name : name + "  ·  " + full;
        }
        Ui.alert(this)
                .setTitle("Выберите школу")
                .setItems(names, (d, which) -> {
                    JSONObject o = list.get(which);
                    schoolId = o.optInt("id", 0);
                    schoolName = o.optString("shortName", o.optString("name", ""));
                    Store.setInt(this, "schoolId", schoolId);
                    Store.set(this, "schoolName", schoolName);
                    updateSchoolView();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void doLogin() {
        if (busy) {
            return;
        }
        final String server = normalizeBase(serverEdit.getText().toString());
        final String login = loginEdit.getText().toString().trim();
        final String password = passwordEdit.getText().toString();
        if (schoolId <= 0) {
            showError("Сначала выберите школу");
            return;
        }
        if (login.isEmpty() || password.isEmpty()) {
            showError("Введите логин и пароль");
            return;
        }
        setBusy(true);
        new Thread(() -> {
            try {
                SgoApi.Session session = SgoApi.login(server, schoolId, login, password);
                Store.set(this, "base", server);
                Store.set(this, "login", login);
                Store.set(this, "token", session.accessToken);
                Store.set(this, "refresh", session.refreshToken);
                Store.setLong(this, "tokenExpires", session.expiresAt);
                Store.clearSessionDataOnly(this);
                Store.set(this, "webAt", session.webAt);
                Store.set(this, "webRefresh", session.webRefresh);
                Store.setLong(this, "webAtExpires", session.webExpiresAt);
                Store.set(this, "webCookies", session.webCookies);
                ui.post(() -> {
                    setBusy(false);
                    PrivacyConsent.ensure(this, () -> UserRole.ensureSelected(this, () -> {
                        startActivity(new Intent(this, MainActivity.class));
                        finish();
                    }));
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    setBusy(false);
                    showError(describe(e));
                });
            }
        }).start();
    }

    private static String normalizeBase(String s) {
        s = s.trim();
        if (s.isEmpty()) {
            s = "https://sgo.volganet.ru";
        }
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            s = "https://" + s;
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    static String describe(Exception e) {
        if (e instanceof UnknownHostException) {
            return "Нет соединения с интернетом или сервер недоступен";
        }
        if (e instanceof SocketTimeoutException) {
            return "Сервер не отвечает. Попробуйте ещё раз";
        }
        if (e instanceof SgoApi.ApiException) {
            SgoApi.ApiException ae = (SgoApi.ApiException) e;
            if (ae.getMessage() != null && !ae.getMessage().isEmpty()) {
                return ae.getMessage();
            }
            return "Ошибка входа (код " + ae.status + ")";
        }
        if (e instanceof Http.HttpError) {
            return "Ошибка сервера (код " + ((Http.HttpError) e).status + ")";
        }
        String m = e.getMessage();
        return m == null || m.isEmpty() ? "Не удалось выполнить вход" : m;
    }
}
