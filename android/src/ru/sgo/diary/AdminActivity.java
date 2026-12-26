package ru.sgo.diary;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Админ-панель FreshSGO: количество зарегистрированных аккаунтов. */
public class AdminActivity extends Activity {

    private static final String TAG = "FreshSGO";
    private static final int REQ_EXPORT_LOG = 901;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout content;
    private View loading;
    private String token;
    private String pendingLogExport;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin);
        ThemeManager.apply(this);

        content = findViewById(R.id.adminContent);
        loading = findViewById(R.id.adminLoading);
        token = getIntent().getStringExtra("token");

        findViewById(R.id.adminBack).setOnClickListener(v -> finish());
        findViewById(R.id.adminRefresh).setOnClickListener(v -> load());
        load();
    }

    private void load() {
        if (token == null || token.isEmpty()) {
            Toast.makeText(this, "Нет доступа", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        loading.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                final JSONObject stats = AdminApi.stats(token);
                ui.post(() -> {
                    loading.setVisibility(View.GONE);
                    try {
                        render(stats);
                    } catch (Throwable t) {
                        Log.w(TAG, "admin render failed", t);
                        showLoadError("Сервер вернул данные, но не удалось их отобразить.");
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "admin stats failed", e);
                ui.post(() -> {
                    loading.setVisibility(View.GONE);
                    showLoadError("Не удалось загрузить статистику. Проверьте соединение.");
                });
            }
        }).start();
    }

    private void showLoadError(String message) {
        content.removeAllViews();
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Админ-панель не загрузилась", 16, Ui.TEXT, true));
        TextView hint = Ui.text(this, message, 12, Ui.SECONDARY, false);
        hint.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
        card.addView(hint);
        TextView retry = Ui.text(this, "Повторить", 14, ThemeManager.onAccent(this), true);
        retry.setGravity(android.view.Gravity.CENTER);
        retry.setBackground(Ui.round(this, ThemeManager.accent(this), 14));
        int p = Ui.dp(this, 12);
        retry.setPadding(p, p, p, p);
        retry.setOnClickListener(v -> load());
        card.addView(retry);
        content.addView(card);
    }

    private void render(JSONObject stats) {
        content.removeAllViews();
        int total = stats.optInt("total", 0);
        int today = stats.optInt("today", 0);

        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Активных пользователей", 12, Ui.SECONDARY, true));
        TextView number = Ui.text(this, String.valueOf(total), 40, Ui.TEXT, true);
        number.setPadding(0, Ui.dp(this, 4), 0, 0);
        card.addView(number);
        TextView sub = Ui.text(this, "с активностью за последние 14 дней", 12,
                Ui.SECONDARY, false);
        card.addView(sub);
        TextView todayView = Ui.text(this, "Сегодня новых: " + today, 13, 0xFF5C4A00, true);
        todayView.setPadding(0, Ui.dp(this, 10), 0, 0);
        card.addView(todayView);
        TextView retention = Ui.text(this, "Показаны только пользователи с активностью за последние 14 дней.",
                11, Ui.SECONDARY, false);
        retention.setPadding(0, Ui.dp(this, 6), 0, 0);
        card.addView(retention);
        content.addView(card);
        JSONObject apiKeys = stats.optJSONObject("apiKeys");
        if (apiKeys != null) {
            renderApiKeys(apiKeys);
        }
        int bugsTotal = stats.optInt("bugsTotal", 0);
        TextView bugsTitle = Ui.text(this, "Баг-репорты (" + bugsTotal + ")", 16, Ui.TEXT, true);
        bugsTitle.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), 0, Ui.dp(this, 6));
        content.addView(bugsTitle);
        JSONArray bugs = stats.optJSONArray("bugs");
        if (bugs == null || bugs.length() == 0) {
            content.addView(Ui.text(this, "Пока нет баг-репортов", 13, Ui.SECONDARY, false));
        } else {
            for (int i = 0; i < bugs.length(); i++) {
                JSONObject b = bugs.optJSONObject(i);
                if (b == null) {
                    continue;
                }
                LinearLayout bugRow = Ui.card(this);
                bugRow.addView(Ui.text(this, b.optString("text", ""), 13, Ui.TEXT, false));
                bugRow.addView(Ui.text(this,
                        "ID " + b.optLong("userId", 0) + " · v" + b.optString("version", "—")
                                + " · " + b.optString("created", ""),
                        11, Ui.SECONDARY, false));
                final String logText = b.optString("log", "");
                if (!logText.isEmpty()) {
                    final long exportUserId = b.optLong("userId", 0);
                    final String exportCreated = b.optString("created", "");
                    final TextView logView = Ui.text(this, logText, 10, Ui.SECONDARY, false);
                    logView.setTypeface(Typeface.MONOSPACE);
                    logView.setBackground(Ui.round(this, 0xFFF6F1E2, 10));
                    int lp = Ui.dp(this, 8);
                    logView.setPadding(lp, lp, lp, lp);
                    logView.setVisibility(View.GONE);

                    LinearLayout actions = new LinearLayout(this);
                    actions.setOrientation(LinearLayout.HORIZONTAL);
                    actions.setPadding(0, Ui.dp(this, 6), 0, 0);
                    TextView toggle = Ui.text(this, "Показать лог", 12, ThemeManager.dark(this), true);
                    toggle.setOnClickListener(v -> {
                        boolean show = logView.getVisibility() != View.VISIBLE;
                        logView.setVisibility(show ? View.VISIBLE : View.GONE);
                        toggle.setText(show ? "Скрыть лог" : "Показать лог");
                    });
                    actions.addView(toggle);
                    TextView copy = Ui.text(this, "Копировать", 12, ThemeManager.dark(this), true);
                    copy.setPadding(Ui.dp(this, 16), 0, 0, 0);
                    copy.setOnClickListener(v -> {
                        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("FreshSGO log", logText));
                            Toast.makeText(this, "Лог скопирован", Toast.LENGTH_SHORT).show();
                        }
                    });
                    actions.addView(copy);
                    TextView export = Ui.text(this, "Сохранить .txt", 12, ThemeManager.dark(this), true);
                    export.setPadding(Ui.dp(this, 12), 0, 0, 0);
                    export.setOnClickListener(v -> exportLog(exportUserId, exportCreated, logText));
                    actions.addView(export);
                    bugRow.addView(actions);
                    bugRow.addView(logView);
                }
                content.addView(bugRow);
            }
        }


        TextView title = Ui.text(this, "Последние регистрации", 16, Ui.TEXT, true);
        title.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), 0, Ui.dp(this, 6));
        content.addView(title);

        JSONArray recent = stats.optJSONArray("recent");
        if (recent == null || recent.length() == 0) {
            content.addView(Ui.text(this, "Пока нет регистраций", 13, Ui.SECONDARY, false));
            return;
        }
        for (int i = 0; i < recent.length(); i++) {
            JSONObject r = recent.optJSONObject(i);
            if (r == null) {
                continue;
            }
            LinearLayout row = Ui.card(this);
            long uid = r.optLong("userId", 0);
            TextView acc = Ui.text(this, uid > 0 ? "ID " + uid : "ID: —", 14, Ui.TEXT, true);
            row.addView(acc);
            row.addView(Ui.text(this,
                    "Версия " + r.optString("version", "—") + " · " + r.optString("platform", "")
                            + "\nПоследний вход: " + r.optString("last", ""),
                    11, Ui.SECONDARY, false));
            content.addView(row);
        }
    }

    private void exportLog(long userId, String created, String logText) {
        pendingLogExport = logText;
        String stamp = created == null ? "" : created.replaceAll("[^0-9A-Za-z_-]", "-");
        stamp = stamp.replaceAll("-+", "-");
        if (stamp.length() > 24) {
            stamp = stamp.substring(0, 24);
        }
        String name = "FreshSGO-log-" + userId + (stamp.isEmpty() ? "" : "-" + stamp) + ".txt";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, name);
        try {
            startActivityForResult(intent, REQ_EXPORT_LOG);
        } catch (Exception e) {
            pendingLogExport = null;
            Toast.makeText(this, "Не удалось открыть сохранение файла", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_EXPORT_LOG) {
            return;
        }
        String log = pendingLogExport;
        pendingLogExport = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null || log == null) {
            return;
        }
        Uri uri = data.getData();
        try (OutputStream os = getContentResolver().openOutputStream(uri)) {
            if (os == null) {
                throw new Exception("no output stream");
            }
            os.write(log.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(TAG, "log export failed", e);
            Toast.makeText(this, "Не удалось сохранить лог", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "Лог сохранён в TXT", Toast.LENGTH_LONG).show();
    }

    private void renderApiKeys(JSONObject api) {
        int total = api.optInt("total", 0);
        int assigned = api.optInt("assigned", 0);
        int free = api.optInt("remaining", 0);
        int monthReq = api.optInt("monthRequests", 0);
        long monthTok = api.optLong("monthTotalTokens", 0);
        int avg = api.optInt("avgTokensPerRequest", 0);
        int limit = api.optInt("monthlyLimit", 8);
        String month = api.optString("month", "");

        TextView title = Ui.text(this, "API-ключи", 16, Ui.TEXT, true);
        title.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), 0, Ui.dp(this, 6));
        content.addView(title);

        LinearLayout summary = Ui.card(this);
        summary.addView(Ui.text(this,
                "Всего ключей: " + total + " · занято: " + assigned + " · свободно: " + free,
                14, Ui.TEXT, true));
        summary.addView(Ui.text(this,
                month + ": " + fmtInt(monthReq) + " запросов · " + fmtInt(monthTok)
                        + " токенов · ≈" + fmtInt(avg) + " токенов/запрос",
                12, Ui.SECONDARY, false));
        summary.addView(Ui.text(this,
                "Лимиты помесячные: " + limit + " запросов и 25 000 токенов на обычный ключ. ∞ — безлимит.",
                11, Ui.SECONDARY, false));

        JSONArray keys = api.optJSONArray("keys");
        int assignedReqLeft = 0;
        long assignedTokLeft = 0;
        if (keys != null) {
            for (int i = 0; i < keys.length(); i++) {
                JSONObject k = keys.optJSONObject(i);
                if (k == null || k.isNull("assignedUserId") || k.optBoolean("unlimited", false)) {
                    continue;
                }
                assignedReqLeft += k.optInt("requestsRemaining", 0);
                assignedTokLeft += k.optLong("tokensRemaining", 0);
            }
        }
        if (assigned > 0) {
            summary.addView(Ui.text(this,
                    "На выданных обычных ключах осталось: " + fmtInt(assignedReqLeft)
                            + " запросов · " + fmtInt(assignedTokLeft) + " токенов",
                    12, 0xFF5C4A00, true));
        }
        content.addView(summary);

        if (keys == null) {
            return;
        }
        for (int i = 0; i < keys.length(); i++) {
            JSONObject k = keys.optJSONObject(i);
            if (k == null) {
                continue;
            }
            long uid = k.isNull("assignedUserId") ? 0 : k.optLong("assignedUserId", 0);
            String label = str(k, "label");
            if (label.isEmpty()) {
                label = "—";
            }
            boolean unlimited = k.optBoolean("unlimited", false);
            int req = k.optInt("monthRequests", 0);
            long tok = k.optLong("monthTotalTokens", 0);
            long tokenLimit = k.optLong("tokenLimit", 25000);

            LinearLayout key = Ui.card(this);
            key.addView(Ui.text(this,
                    "ID " + k.optInt("id", 0) + " · " + label + " → "
                            + (uid > 0 ? "ID пользователя " + uid : "свободен"),
                    14, Ui.TEXT, true));
            String reqLine = unlimited
                    ? fmtInt(req) + " / ∞ · без лимита"
                    : fmtInt(req) + " / " + fmtInt(limit) + " · осталось "
                    + fmtInt(k.optInt("requestsRemaining", Math.max(0, limit - req)));
            String tokLine = unlimited
                    ? fmtInt(tok) + " / ∞ · без лимита"
                    : fmtInt(tok) + " / " + fmtInt(tokenLimit) + " · осталось "
                    + fmtInt(k.optLong("tokensRemaining", Math.max(0L, tokenLimit - tok)));
            key.addView(Ui.text(this, "Запросы: " + reqLine, 12, Ui.TEXT, false));
            key.addView(Ui.text(this, "Токены: " + tokLine, 12, Ui.TEXT, false));
            key.addView(Ui.text(this,
                    "Вход: " + fmtInt(k.optLong("monthPromptTokens", 0))
                            + " · ответ: " + fmtInt(k.optLong("monthCompletionTokens", 0)),
                    11, Ui.SECONDARY, false));

            String assignedAt = str(k, "assignedAt");
            String lastUsed = str(k, "lastUsed");
            StringBuilder meta = new StringBuilder();
            if (!assignedAt.isEmpty()) {
                meta.append("Привязан: ").append(assignedAt);
            }
            if (!lastUsed.isEmpty()) {
                if (meta.length() > 0) {
                    meta.append('\n');
                }
                meta.append("Использован: ").append(lastUsed);
            }
            if (meta.length() > 0) {
                key.addView(Ui.text(this, meta.toString(), 11, Ui.SECONDARY, false));
            }
            content.addView(key);
        }
    }

    private static String str(JSONObject o, String key) {
        Object v = o.opt(key);
        return v == null || v == JSONObject.NULL ? "" : String.valueOf(v);
    }

    private static String fmtInt(long value) {
        return String.format(Locale.US, "%,d", value).replace(',', ' ');
    }
}
