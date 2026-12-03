package ru.sgo.diary;

import android.app.Activity;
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

/** Админ-панель FreshSGO: количество зарегистрированных аккаунтов. */
public class AdminActivity extends Activity {

    private static final String TAG = "FreshSGO";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout content;
    private View loading;
    private String token;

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
                    render(stats);
                });
            } catch (Exception e) {
                Log.w(TAG, "admin stats failed", e);
                ui.post(() -> {
                    loading.setVisibility(View.GONE);
                    Toast.makeText(this, "Не удалось загрузить статистику", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private void render(JSONObject stats) {
        content.removeAllViews();
        int total = stats.optInt("total", 0);
        int today = stats.optInt("today", 0);

        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Уникальных аккаунтов СГО", 12, Ui.SECONDARY, true));
        TextView number = Ui.text(this, String.valueOf(total), 40, Ui.TEXT, true);
        number.setPadding(0, Ui.dp(this, 4), 0, 0);
        card.addView(number);
        TextView sub = Ui.text(this, "аккаунтов СГО, заходивших в FreshSGO", 12,
                Ui.SECONDARY, false);
        card.addView(sub);
        TextView todayView = Ui.text(this, "Сегодня новых: " + today, 13, 0xFF5C4A00, true);
        todayView.setPadding(0, Ui.dp(this, 10), 0, 0);
        card.addView(todayView);
        content.addView(card);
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
}
