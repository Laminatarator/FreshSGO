package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Друзья: заявки, список, добавление по QR, просмотр оценок друга. */
public class FriendsActivity extends Activity {

    private static final int REQ_SCAN = 41;

    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.applyWindow(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bg(this));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(ThemeManager.accent(this));
        header.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));

        TextView back = Ui.text(this, "‹", 26, ThemeManager.onAccent(this), true);
        back.setPadding(0, 0, Ui.dp(this, 14), 0);
        back.setOnClickListener(v -> finish());
        header.addView(back);

        TextView title = Ui.text(this, "Друзья", 20, ThemeManager.onAccent(this), true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        root.addView(header);

        LinearLayout add = styledAdd();
        root.addView(add);

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        FriendAuth.ensure(this, () -> {
            if (AdminApi.hasAuthToken()) {
                load();
            } else {
                Toast.makeText(this, "Сервер недоступен", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private LinearLayout styledAdd() {
        LinearLayout add = new LinearLayout(this);
        add.setGravity(Gravity.CENTER);
        add.setBackground(ThemeManager.accent(this) == 0 ? null : Ui.round(this, ThemeManager.accent(this), 14));
        TextView label = Ui.text(this, "Добавить по QR", 15, ThemeManager.onAccent(this), true);
        label.setGravity(Gravity.CENTER);
        add.addView(label);
        int p = Ui.dp(this, 14);
        add.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 16);
        lp.rightMargin = Ui.dp(this, 16);
        lp.topMargin = Ui.dp(this, 14);
        add.setLayoutParams(lp);
        add.setOnClickListener(v -> startActivityForResult(new Intent(this, ScanActivity.class), REQ_SCAN));
        return add;
    }

    private void load() {
        new Thread(() -> {
            syncSnapshot();
            try {
                final JSONObject data = AdminApi.friends(Store.getLong(this, "userId", 0));
                runOnUiThread(() -> render(data));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Сервер недоступен", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    /**
     * Отправляет локальный снимок оценок на сервер. Вызывается только при открытии «Друзей»,
     * а не при каждом обновлении дневника: данные покидают телефон лишь тогда,
     * когда пользователь сам работает с функцией сравнения.
     */
    private void syncSnapshot() {
        final long uid = Store.getLong(this, "userId", 0);
        final String raw = Store.get(this, "myGradesSnapshot", "");
        if (uid <= 0 || raw.isEmpty()) {
            return;
        }
        final String cls = Store.get(this, "className", "");
        final String school = Store.get(this, "schoolOrgName", "");
        try {
            AdminApi.syncGrades(uid, cls, school, new JSONObject(raw));
        } catch (Exception ignored) {
        }
    }

    private void render(JSONObject data) {
        content.removeAllViews();
        JSONArray incoming = data.optJSONArray("incoming");
        if (incoming == null) {
            incoming = new JSONArray();
        }
        JSONArray friends = data.optJSONArray("friends");
        if (friends == null) {
            friends = new JSONArray();
        }

        if (incoming.length() > 0) {
            section("Заявки");
            for (int i = 0; i < incoming.length(); i++) {
                JSONObject r = incoming.optJSONObject(i);
                if (r == null) {
                    continue;
                }
                final long id = r.optLong("userId", 0);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
                TextView name = Ui.text(this, "Пользователь #" + id, 15, Ui.TEXT, true);
                name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(name);
                TextView accept = chip("Принять");
                accept.setOnClickListener(v -> accept(id));
                row.addView(accept);
                content.addView(row);
            }
        }

        section("Мои друзья");
        if (friends.length() == 0) {
            TextView empty = Ui.text(this, "Пока никого. Покажи свой QR из профиля и попроси друга отсканировать — или отсканируй его код.",
                    14, Ui.SECONDARY, false);
            empty.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            content.addView(empty);
        }
        for (int i = 0; i < friends.length(); i++) {
            JSONObject f = friends.optJSONObject(i);
            if (f == null) {
                continue;
            }
            final long id = f.optLong("userId", 0);
            String vis = f.optString("visibility", "nobody");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            col.addView(Ui.text(this, "Друг #" + id, 15, Ui.TEXT, true));
            col.addView(Ui.text(this, "Оценки: " + visText(vis), 11, Ui.SECONDARY, false));
            row.addView(col);

            TextView compare = chip("Сравнить");
            compare.setOnClickListener(v -> openProfile(id, vis));
            row.addView(compare);
            row.setOnClickListener(v -> openProfile(id, vis));

            TextView remove = Ui.text(this, "✕", 16, Ui.SECONDARY, true);
            remove.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), 0, Ui.dp(this, 4));
            remove.setOnClickListener(v -> confirmRemove(id));
            row.addView(remove);
            content.addView(row);
        }
    }

    private TextView chip(String text) {
        TextView t = Ui.text(this, text, 13, ThemeManager.dark(this), true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, 0x22FFFFFF, 12));
        int p = Ui.dp(this, 9);
        t.setPadding(p, Ui.dp(this, 6), p, Ui.dp(this, 6));
        return t;
    }

    private void section(String title) {
        TextView t = Ui.text(this, title, 12, Ui.SECONDARY, true);
        t.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 4));
        content.addView(t);
    }

    private static String visText(String vis) {
        if ("friends".equals(vis)) {
            return "видят друзья";
        }
        if ("classmates".equals(vis)) {
            return "видят одноклассники";
        }
        return "скрыты";
    }

    private void accept(final long from) {
        new Thread(() -> {
            try {
                AdminApi.friendAccept(Store.getLong(this, "userId", 0), from);
                runOnUiThread(() -> {
                    Toast.makeText(this, "Теперь вы друзья", Toast.LENGTH_SHORT).show();
                    load();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Не получилось", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void openProfile(long id, String vis) {
        startActivity(new Intent(this, FriendProfileActivity.class)
                .putExtra("friendId", id)
                .putExtra("visibility", vis));
    }

    private void confirmRemove(final long id) {
        new AlertDialog.Builder(this)
                .setTitle("Удалить друга?")
                .setMessage("Пользователь #" + id + " больше не будет в списке.")
                .setPositiveButton("Удалить", (d, w) -> new Thread(() -> {
                    try {
                        AdminApi.friendRemove(Store.getLong(this, "userId", 0), id);
                        runOnUiThread(this::load);
                    } catch (Exception ignored) {
                    }
                }).start())
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showGrades(final long friendId) {
        final long me = Store.getLong(this, "userId", 0);
        final String cls = Store.get(this, "className", "");
        final String school = Store.get(this, "schoolOrgName", "");
        Toast.makeText(this, "Загружаем…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                final JSONObject res = AdminApi.grades(friendId, me, cls, school);
                if (!res.optBoolean("ok", false)) {
                    runOnUiThread(() -> Toast.makeText(this,
                            "Друг скрыл оценки (видимость: " + visText(res.optString("visibility", "nobody")) + ")",
                            Toast.LENGTH_LONG).show());
                    return;
                }
                final String text = formatGrades(res.optJSONObject("payload"));
                runOnUiThread(() -> Ui.dialog(this, "Оценки друга #" + friendId, text, null,
                        "Закрыть", null, null).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Сервер недоступен", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private static String formatGrades(JSONObject payload) {
        if (payload == null) {
            return "Друг ещё не делился оценками.";
        }
        JSONArray subjects = payload.optJSONArray("subjects");
        if (subjects == null || subjects.length() == 0) {
            return "Оценок пока нет.";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < subjects.length(); i++) {
            JSONObject s = subjects.optJSONObject(i);
            if (s == null) {
                continue;
            }
            sb.append(s.optString("name", "Предмет")).append(": ");
            JSONArray marks = s.optJSONArray("marks");
            if (marks == null || marks.length() == 0) {
                sb.append("—");
            } else {
                for (int j = 0; j < marks.length(); j++) {
                    JSONObject m = marks.optJSONObject(j);
                    if (m == null) {
                        continue;
                    }
                    if (j > 0) {
                        sb.append(", ");
                    }
                    sb.append(fmt(m.optDouble("v", 0)));
                    double w = m.optDouble("w", 0);
                    if (w > 0) {
                        sb.append(" (вес ").append((int) w).append(")");
                    }
                }
            }
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    private static String fmt(double v) {
        if (v == Math.rint(v)) {
            return String.valueOf((int) v);
        }
        return String.format(java.util.Locale.US, "%.1f", v);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SCAN && resultCode == RESULT_OK && data != null) {
            final long to = data.getLongExtra("userId", 0);
            if (to <= 0) {
                return;
            }
            new Thread(() -> {
                try {
                    final JSONObject res = AdminApi.friendRequest(Store.getLong(this, "userId", 0), to);
                    final String status = res.optString("status", "pending");
                    runOnUiThread(() -> {
                        Toast.makeText(this, "accepted".equals(status)
                                ? "Теперь вы друзья" : "Заявка отправлена", Toast.LENGTH_SHORT).show();
                        load();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(this, "Не удалось отправить заявку", Toast.LENGTH_SHORT).show());
                }
            }).start();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (AdminApi.hasAuthToken()) {
            load();
        }
    }
}
