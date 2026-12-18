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

/** Друзья: карточки друзей, заявки, добавление по QR, переход к сравнению. */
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
        TextView refresh = Ui.text(this, "⟳", 24, ThemeManager.onAccent(this), true);
        refresh.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 4), 0);
        refresh.setOnClickListener(v -> load());
        header.addView(refresh);
        root.addView(header);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), 0);
        TextView addBtn = actionButton("＋  Добавить по QR", ThemeManager.accent(this), ThemeManager.onAccent(this));
        addBtn.setOnClickListener(v -> startActivityForResult(new Intent(this, ScanActivity.class), REQ_SCAN));
        actions.addView(addBtn, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
        ViewGroup.LayoutParams gapLp = new LinearLayout.LayoutParams(Ui.dp(this, 10), 1);
        LinearLayout gap = new LinearLayout(this);
        actions.addView(gap, gapLp);
        TextView qrBtn = actionButton("Мой QR", 0xFFF2EEDF, Ui.TEXT);
        qrBtn.setOnClickListener(v -> ProfileActivity.showQrDialog(this, Store.getLong(this, "userId", 0)));
        actions.addView(qrBtn, new LinearLayout.LayoutParams(Ui.dp(this, 104), Ui.dp(this, 46)));
        root.addView(actions);

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        if (DemoFriends.isDemo(this)) {
            load();
        } else {
            FriendAuth.ensure(this, () -> {
                if (AdminApi.hasAuthToken()) {
                    load();
                } else {
                    Toast.makeText(this, "Сервер недоступен", Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    private TextView actionButton(String label, int bg, int fg) {
        TextView t = Ui.text(this, label, 13, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, bg, 14));
        t.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        return t;
    }

    private void load() {
        new Thread(() -> {
            try {
                final JSONObject data;
                if (DemoFriends.isDemo(this)) {
                    data = DemoFriends.friendsResponse();
                } else {
                    syncSnapshot();
                    data = AdminApi.friends(Store.getLong(this, "userId", 0));
                }
                runOnUiThread(() -> render(data));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Сервер недоступен", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void syncSnapshot() {
        final long uid = Store.getLong(this, "userId", 0);
        final String raw = Store.get(this, "myGradesSnapshot", "");
        if (uid <= 0 || raw.isEmpty() || DemoFriends.isDemo(this)) {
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
        if (incoming == null) incoming = new JSONArray();
        JSONArray friends = data.optJSONArray("friends");
        if (friends == null) friends = new JSONArray();

        // ── Сводка ─────────────────────────────────────────────────────────
        LinearLayout summary = Ui.card(this);
        summary.setOrientation(LinearLayout.HORIZONTAL);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        TextView big = Ui.text(this, String.valueOf(friends.length()), 36, ThemeManager.accent(this), true);
        big.setPadding(0, 0, Ui.dp(this, 14), 0);
        summary.addView(big);
        LinearLayout sumCol = new LinearLayout(this);
        sumCol.setOrientation(LinearLayout.VERTICAL);
        sumCol.addView(Ui.text(this, friends.length() == 1 ? "друг" : "друзей", 16, Ui.TEXT, true));
        String sub = incoming.length() > 0
                ? "Новых заявок: " + incoming.length()
                : "Сравнивай оценки по предметам";
        sumCol.addView(Ui.text(this, sub, 12, Ui.SECONDARY, false));
        summary.addView(sumCol);
        content.addView(summary);

        // ── Заявки ─────────────────────────────────────────────────────────
        if (incoming.length() > 0) {
            section("Заявки · " + incoming.length());
            for (int i = 0; i < incoming.length(); i++) {
                JSONObject r = incoming.optJSONObject(i);
                if (r == null) continue;
                final long id = r.optLong("userId", 0);
                String name = nameOf(r);
                LinearLayout row = Ui.card(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(avatar(name, 42), new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(Ui.dp(this, 12), 0, 0, 0);
                col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                col.addView(Ui.text(this, name, 15, Ui.TEXT, true));
                col.addView(Ui.text(this, "хочет добавить тебя в друзья", 11, Ui.SECONDARY, false));
                row.addView(col);
                TextView accept = chip("Принять", ThemeManager.accent(this), ThemeManager.onAccent(this));
                accept.setOnClickListener(v -> accept(id));
                row.addView(accept);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = Ui.dp(this, 8);
                row.setLayoutParams(rlp);
                content.addView(row);
            }
        }

        // ── Друзья ─────────────────────────────────────────────────────────
        section("Мои друзья · " + friends.length());
        if (friends.length() == 0) {
            LinearLayout empty = Ui.card(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.addView(Ui.text(this, "Пока никого", 16, Ui.TEXT, true));
            TextView t = Ui.text(this, "Покажи свой QR из профиля и попроси друга отсканировать — или отсканируй его код кнопкой «Добавить по QR».",
                    13, Ui.SECONDARY, false);
            t.setPadding(0, Ui.dp(this, 6), 0, 0);
            empty.addView(t);
            content.addView(empty);
        }
        for (int i = 0; i < friends.length(); i++) {
            JSONObject f = friends.optJSONObject(i);
            if (f == null) continue;
            final long id = f.optLong("userId", 0);
            final String name = nameOf(f);
            final String vis = f.optString("visibility", "nobody");
            LinearLayout card = Ui.card(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setClickable(true);
            card.addView(avatar(name, 48), new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(Ui.dp(this, 12), 0, 0, 0);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            col.addView(Ui.text(this, name, 16, Ui.TEXT, true));
            TextView visView = Ui.text(this, "● " + visText(vis), 11,
                    "friends".equals(vis) ? Ui.GREEN : ("classmates".equals(vis) ? 0xFFE08A00 : Ui.SECONDARY), false);
            visView.setPadding(0, Ui.dp(this, 4), 0, 0);
            col.addView(visView);
            col.addView(Ui.text(this, "Нажми, чтобы сравнить успеваемость", 10, Ui.SECONDARY, false));
            card.addView(col);

            TextView open = chip("Сравнить ›", ThemeManager.accent(this), ThemeManager.onAccent(this));
            open.setOnClickListener(v -> openProfile(id, vis, name));
            card.addView(open);

            TextView remove = Ui.text(this, "✕", 14, Ui.SECONDARY, true);
            remove.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 2), Ui.dp(this, 8));
            remove.setOnClickListener(v -> confirmRemove(id));
            card.addView(remove);

            card.setOnClickListener(v -> openProfile(id, vis, name));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = Ui.dp(this, 10);
            card.setLayoutParams(clp);
            content.addView(card);
        }

        if (friends.length() > 0) {
            TextView hint = Ui.text(this, "Друзья видят только те оценки, которыми ты разрешил делиться. Нажми на карточку, чтобы открыть сравнение по предметам.",
                    11, Ui.SECONDARY, false);
            hint.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), 0);
            content.addView(hint);
        }
    }

    private TextView avatar(String name, int sizeDp) {
        String initial = name == null || name.trim().isEmpty() ? "?" : name.trim().substring(0, 1).toUpperCase();
        TextView t = Ui.text(this, initial, 21, ThemeManager.accent(this), true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.avatarBg(this, ThemeManager.accent(this)));
        return t;
    }

    private TextView chip(String text, int bg, int fg) {
        TextView t = Ui.text(this, text, 12, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, bg, 12));
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        return t;
    }

    private String nameOf(JSONObject o) {
        if (o == null) return "Друг";
        for (String k : new String[]{"name", "displayName", "nickName", "studentName", "login"}) {
            String v = o.optString(k, "").trim();
            if (!v.isEmpty()) return v;
        }
        long id = o.optLong("userId", 0);
        if (DemoFriends.isDemo(this)) return DemoFriends.name(id);
        return "Друг #" + id;
    }

    private void section(String title) {
        TextView t = Ui.text(this, title, 12, Ui.SECONDARY, true);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), 0, Ui.dp(this, 6));
        content.addView(t);
    }

    private static String visText(String vis) {
        if ("friends".equals(vis)) return "оценки открыты друзьям";
        if ("classmates".equals(vis)) return "видят одноклассники";
        return "оценки скрыты";
    }

    private void accept(final long from) {
        if (DemoFriends.isDemo(this)) {
            Toast.makeText(this, "Демо: теперь вы друзья", Toast.LENGTH_SHORT).show();
            load();
            return;
        }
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

    private void openProfile(long id, String vis, String name) {
        startActivity(new Intent(this, FriendProfileActivity.class)
                .putExtra("friendId", id)
                .putExtra("visibility", vis)
                .putExtra("friendName", name));
    }

    private void confirmRemove(final long id) {
        if (DemoFriends.isDemo(this)) {
            Toast.makeText(this, "В демо-режиме друзей удалять нельзя", Toast.LENGTH_SHORT).show();
            return;
        }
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

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SCAN && resultCode == RESULT_OK && data != null) {
            final long to = data.getLongExtra("userId", 0);
            if (to <= 0) return;
            if (DemoFriends.isDemo(this)) {
                Toast.makeText(this, "В демо-режиме заявка не отправляется", Toast.LENGTH_SHORT).show();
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
        if (DemoFriends.isDemo(this) || AdminApi.hasAuthToken()) {
            load();
        }
    }
}
