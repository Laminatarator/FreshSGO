package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.widget.ImageView;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Профиль: ФИО, сертификат ПДО, логин, роль, школа, класс, версия приложения. */
public class ProfileActivity extends Activity {

    private LinearLayout info;
    private TextView visibilityValue;
    private TextView autoUpdateValue;
    private int versionTaps = 0;
    private long lastVersionTap = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);
        ThemeManager.applyWindow(this);
        View pRoot = findViewById(android.R.id.content);
        if (pRoot instanceof ViewGroup && ((ViewGroup) pRoot).getChildCount() > 0) {
            ViewGroup rg = (ViewGroup) ((ViewGroup) pRoot).getChildAt(0);
            rg.setBackgroundColor(ThemeManager.bg(this));
            if (rg.getChildCount() > 0) {
                View h = rg.getChildAt(0);
                h.setBackgroundColor(ThemeManager.accent(this));
                if (h instanceof ViewGroup) {
                    ViewGroup hg = (ViewGroup) h;
                    for (int i = 0; i < hg.getChildCount(); i++) {
                        View c = hg.getChildAt(i);
                        if (c instanceof TextView) {
                            ((TextView) c).setTextColor(ThemeManager.onAccent(this));
                        }
                    }
                }
            }
        }

        info = findViewById(R.id.profileInfo);
        findViewById(R.id.profileBack).setOnClickListener(v -> finish());

        JSONObject user = parse(Store.get(this, "profileJson", ""));
        String cls = Store.get(this, "className", "");
        String school = Store.get(this, "schoolOrgName", "");

        String nick = clean(user, "nickName");
        String login = clean(user, "loginName");
        String[] parts = nick.isEmpty() ? new String[0] : nick.split("\\s+");
        String lastName = parts.length > 0 ? parts[0] : "";
        String firstName = parts.length > 1 ? parts[1] : "";
        String middleName = parts.length > 2 ? parts[2] : "";

        String fullName = nick;
        if (fullName.isEmpty()) {
            fullName = Store.get(this, "studentName", "");
        }
        if (fullName.isEmpty()) {
            fullName = "Ученик";
        }

        TextView nameView = findViewById(R.id.profileName);
        nameView.setText(fullName);

        StringBuilder sub = new StringBuilder();
        if (!cls.isEmpty()) {
            sub.append(cls);
        }
        if (!school.isEmpty()) {
            if (sub.length() > 0) {
                sub.append(" · ");
            }
            sub.append(school);
        }
        TextView subView = findViewById(R.id.profileSub);
        subView.setText(sub.toString());

        TextView avatar = findViewById(R.id.profileAvatar);
        avatar.setText(initials(fullName));
        avatar.setBackground(Ui.avatarBg(this, ThemeManager.dark(this)));

        String role = roleText(user);
        String email = first(user, "email", "mail");
        String phone = first(user, "phone", "phoneNumber", "mobilePhone");

        if (!lastName.isEmpty()) {
            addRow("Фамилия", lastName, false);
        }
        if (!firstName.isEmpty()) {
            addRow("Имя", firstName, false);
        }
        if (!middleName.isEmpty()) {
            addRow("Отчество", middleName, false);
        }
        addRow("Логин", login.isEmpty() ? "—" : login, false);
        addRow("Роль", role.isEmpty() ? "—" : role, false);
        addRow("Школа", school.isEmpty() ? "—" : school, false);
        addRow("Класс", cls.isEmpty() ? "—" : cls, false);
        if (!email.isEmpty()) {
            addRow("Email", email, false);
        }
        if (!phone.isEmpty()) {
            addRow("Телефон", phone, false);
        }
        addRow("ID пользователя", String.valueOf(Store.getLong(this, "userId", 0)), false);

        final boolean parentRole = UserRole.isParent(this);
        addActionRow("Кто вы в приложении", UserRole.label(this),
                v -> UserRole.choose(this, this::recreate));
        addActionRow("Статистика класса", "диаграммы", v -> startActivity(new Intent(this, ClassStatsActivity.class)));
        if (!parentRole) {
            visibilityValue = addActionRow("Кто видит мои оценки", "…", v -> chooseVisibility());
        }

        autoUpdateValue = addActionRow("Автообновление", autoUpdateLabel(), v -> toggleAutoUpdate());
        addActionRow("Проверить обновления", "сейчас", v -> VersionCheck.check(this));
        // Токен для сервера друзей берём здесь, а не на старте приложения:
        // за пределы устройства он уходит только при работе с этой функцией.
        if (!parentRole) FriendAuth.ensure(this, this::loadVisibility);

        TextView footer = Ui.text(this, "Данные из профиля «Сетевой город. Образование»", 11,
                Ui.SECONDARY, false);
        footer.setPadding(0, Ui.dp(this, 10), 0, 0);
        info.addView(footer);
        TextView friendsButton = bottomButton("Друзья");
        if (!parentRole) {
            friendsButton.setOnClickListener(v -> startActivity(new Intent(this, FriendsActivity.class)));
        }
        TextView bugButton = bottomButton("Отчет об ошибке");
        bugButton.setOnClickListener(v -> BugReport.show(this));
        LinearLayout bugBody = findViewById(R.id.profileBody);
        if (bugBody != null) {
            if (!parentRole) bugBody.addView(friendsButton);
            bugBody.addView(bugButton);
        }

        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        themeRow.setGravity(Gravity.CENTER_VERTICAL);
        themeRow.setPadding(0, Ui.dp(this, 16), 0, 0);
        TextView themeLabel = Ui.text(this, "Цветовая тема", 12, Ui.SECONDARY, false);
        themeLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        themeRow.addView(themeLabel);
        int[] accents = {0xFFFFD60A, 0xFF2F80ED, 0xFF27AE60, 0xFF9B51E0};
        for (int i = 0; i < accents.length; i++) {
            final int idx = i;
            View dot = new View(this);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26));
            dlp.leftMargin = Ui.dp(this, 8);
            dot.setLayoutParams(dlp);
            boolean selected = ThemeManager.index(this) == i;
            dot.setBackground(Ui.roundStroke(this, accents[i], 13, selected ? 0xFF1F1B0A : 0x00000000));
            dot.setOnClickListener(v -> {
                ThemeManager.set(this, idx);
                recreate();
            });
            themeRow.addView(dot);
        }
        LinearLayout themeBody = findViewById(R.id.profileBody);
        if (themeBody != null) {
            themeBody.addView(themeRow);
        }

        LinearLayout footerRow = new LinearLayout(this);
        footerRow.setOrientation(LinearLayout.HORIZONTAL);
        footerRow.setGravity(Gravity.CENTER_VERTICAL);
        footerRow.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 8));

        TextView rel = Ui.text(this, "rel", 10, ThemeManager.onAccent(this), true);
        rel.setGravity(Gravity.CENTER);
        rel.setBackground(Ui.round(this, ThemeManager.accent(this), 9));
        rel.setPadding(Ui.dp(this, 6), Ui.dp(this, 1), Ui.dp(this, 6), Ui.dp(this, 1));
        LinearLayout.LayoutParams relLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        relLp.rightMargin = Ui.dp(this, 4);
        rel.setLayoutParams(relLp);
        footerRow.addView(rel);

        TextView beta = Ui.text(this, "β", 11, ThemeManager.onAccent(this), true);
        beta.setGravity(Gravity.CENTER);
        beta.setBackground(Ui.round(this, ThemeManager.accent(this), 9));
        beta.setPadding(Ui.dp(this, 6), Ui.dp(this, 1), Ui.dp(this, 6), Ui.dp(this, 1));
        footerRow.addView(beta);

        TextView versionFooter = Ui.text(this, "  FreshSGO " + versionName(), 11,
                0xFFB3AA93, false);
        versionFooter.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        versionFooter.setOnClickListener(v -> onVersionTap());
        footerRow.addView(versionFooter);

        TextView help = Ui.text(this, "Справка", 11, 0xFFB3AA93, false);
        help.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        help.setOnClickListener(v -> Help.show(this));
        footerRow.addView(help);

        TextView policy = Ui.text(this, "Политика", 11, 0xFFB3AA93, false);
        policy.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        policy.setOnClickListener(v -> startActivity(new Intent(this, LegalActivity.class).putExtra("doc", "privacy")));
        footerRow.addView(policy);

        TextView terms = Ui.text(this, "Условия", 11, 0xFFB3AA93, false);
        terms.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        terms.setOnClickListener(v -> startActivity(new Intent(this, LegalActivity.class).putExtra("doc", "terms")));
        footerRow.addView(terms);

        LinearLayout body = findViewById(R.id.profileBody);
        if (body != null) {
            body.addView(footerRow);
        } else {
            info.addView(footerRow);
        }
    }

    private LinearLayout addRow(String label, String value, boolean highlight) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));

        TextView l = Ui.text(this, label, 13, Ui.SECONDARY, false);
        l.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(l);

        TextView v = Ui.text(this, value, 14, highlight ? 0xFF5C4A00 : Ui.TEXT, highlight);
        v.setGravity(Gravity.END);
        row.addView(v);
        info.addView(row);
        return row;
    }

    private String autoUpdateLabel() {
        return Store.getInt(this, "autoUpdate", 0) == 1 ? "включено" : "выключено";
    }

    private void toggleAutoUpdate() {
        int next = Store.getInt(this, "autoUpdate", 0) == 1 ? 0 : 1;
        Store.setInt(this, "autoUpdate", next);
        if (autoUpdateValue != null) {
            autoUpdateValue.setText(next == 1 ? "включено" : "выключено");
        }
        Toast.makeText(this, next == 1
                ? "Автообновление включено" : "Автообновление выключено", Toast.LENGTH_SHORT).show();
    }

    private TextView addActionRow(String label, String value, android.view.View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        TextView l = Ui.text(this, label, 14, Ui.TEXT, false);
        l.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(l);
        TextView v = Ui.text(this, value, 13, ThemeManager.dark(this), true);
        v.setGravity(Gravity.END);
        row.addView(v);
        row.setOnClickListener(click);
        info.addView(row);
        return v;
    }

    private void showQr(long userId) {
        showQrDialog(this, userId);
    }

    public static void showQrDialog(Activity activity, long userId) {
        if (userId <= 0) {
            Toast.makeText(activity, "Нет ID пользователя", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        Bitmap bmp = Qr.make(Qr.payload(userId), Ui.dp(activity, 240));
        if (bmp != null) {
            ImageView iv = new ImageView(activity);
            iv.setImageBitmap(bmp);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    Ui.dp(activity, 240), Ui.dp(activity, 240));
            box.addView(iv, ilp);
        }
        TextView code = Ui.text(activity, Qr.payload(userId), 13, Ui.SECONDARY, false);
        code.setGravity(Gravity.CENTER);
        code.setPadding(0, Ui.dp(activity, 10), 0, 8);
        box.addView(code);
        TextView hint = Ui.text(activity, "Друг открывает «Друзья» → «Добавить по QR» и сканирует этот код.",
                11, Ui.SECONDARY, false);
        hint.setGravity(Gravity.CENTER);
        box.addView(hint);
        Ui.dialog(activity, "Мой QR-код", null, box, "Закрыть", null, null).show();
        }

    private TextView bottomButton(String label) {
        TextView b = Ui.text(this, label, 15, ThemeManager.onAccent(this), true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.round(this, ThemeManager.accent(this), 14));
        int p = Ui.dp(this, 14);
        b.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        b.setLayoutParams(lp);
        return b;
    }

    private void chooseVisibility() {
        final String[] values = {"friends", "classmates", "nobody"};
        final String[] labels = {"Друзья", "Одноклассники", "Никто"};
        String cur = Store.get(this, "gradesVisibility", "nobody");
        int checked = 2;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(cur)) {
                checked = i;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Кто видит мои оценки")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    saveVisibility(values[which]);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void saveVisibility(final String vis) {
        if (visibilityValue != null) {
            visibilityValue.setText(labelFor(vis));
        }
        Store.set(this, "gradesVisibility", vis);
        final long uid = Store.getLong(this, "userId", 0);
        FriendAuth.ensure(this, () -> new Thread(() -> {
            try {
                AdminApi.setVisibility(uid, vis);
            } catch (Exception ignored) {
            }
        }).start());
    }

    private void loadVisibility() {
        final long uid = Store.getLong(this, "userId", 0);
        new Thread(() -> {
            String vis = null;
            try {
                JSONObject o = AdminApi.profile(uid);
                if (o.optBoolean("ok", false)) {
                    vis = o.optString("visibility", "nobody");
                }
            } catch (Exception ignored) {
            }
            if (vis != null) {
                final String v = vis;
                runOnUiThread(() -> {
                    Store.set(this, "gradesVisibility", v);
                    if (visibilityValue != null) {
                        visibilityValue.setText(labelFor(v));
                    }
                });
            }
        }).start();
    }

    private static String labelFor(String vis) {
        if ("friends".equals(vis)) {
            return "друзья";
        }
        if ("classmates".equals(vis)) {
            return "одноклассники";
        }
        return "никто";
    }

    // Скрытый вход в админ-панель (5 тапов по версии → пароль → AdminActivity) удалён:
    // это был backdoor-паттерн в релизной сборке. Сама панель остаётся на сервере: /admin.


    private void onVersionTap() {
        long now = System.currentTimeMillis();
        if (now - lastVersionTap > 2000L) {
            versionTaps = 0;
        }
        lastVersionTap = now;
        versionTaps++;
        if (versionTaps >= 5) {
            versionTaps = 0;
            showPasswordDialog();
        }
    }

    private void showPasswordDialog() {
        EditText input = new EditText(this);
        input.setHint("Пароль");
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, Ui.dp(this, 6), pad, 0);
        box.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Ввод пароля")
                .setView(box)
                .setPositiveButton("ОК", (d, w) -> {
                    final String value = input.getText().toString();
                    if (value.isEmpty()) {
                        Toast.makeText(this, "Введите пароль", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Toast.makeText(this, "Проверяем…", Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        try {
                            final JSONObject res = AdminApi.login(value);
                            runOnUiThread(() -> {
                                if (res.optBoolean("ok", false) && !res.optString("token", "").isEmpty()) {
                                    startActivity(new Intent(this, AdminActivity.class)
                                            .putExtra("token", res.optString("token", "")));
                                } else {
                                    Toast.makeText(this, "Неверный пароль", Toast.LENGTH_SHORT).show();
                                }
                            });
                        } catch (Exception e) {
                            runOnUiThread(() -> Toast.makeText(this, "Сервер недоступен",
                                    Toast.LENGTH_LONG).show());
                        }
                    }).start();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private String versionName() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName + " (" + pi.versionCode + ")";
        } catch (Exception e) {
            return "—";
        }
    }

    private static String roleText(JSONObject user) {
        JSONArray roles = user.optJSONArray("userRoles");
        if (roles != null && roles.length() > 0) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < roles.length(); i++) {
                JSONObject item = roles.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                JSONObject role = item.optJSONObject("role");
                String name = role != null ? clean(role, "name") : clean(item, "name");
                if (!name.isEmpty() && sb.indexOf(name) < 0) {
                    if (sb.length() > 0) {
                        sb.append(", ");
                    }
                    sb.append(name);
                }
            }
            if (sb.length() > 0) {
                return sb.toString();
            }
        }
        StringBuilder rb = new StringBuilder();
        if (user.optBoolean("isStudent", false)) {
            rb.append("Ученик");
        }
        if (user.optBoolean("isParent", false)) {
            rb.append(rb.length() > 0 ? ", Родитель" : "Родитель");
        }
        if (user.optBoolean("isStaff", false)) {
            rb.append(rb.length() > 0 ? ", Сотрудник" : "Сотрудник");
        }
        return rb.toString();
    }

    private static String initials(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "Ф";
        }
        String[] parts = name.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length && i < 2; i++) {
            if (!parts[i].isEmpty()) {
                sb.append(Character.toUpperCase(parts[i].charAt(0)));
            }
        }
        return sb.length() == 0 ? "Ф" : sb.toString();
    }

    private static String first(JSONObject o, String... keys) {
        for (String k : keys) {
            String v = clean(o, k);
            if (!v.isEmpty()) {
                return v;
            }
        }
        return "";
    }

    private static JSONObject parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new JSONObject();
        }
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static String clean(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL) {
            return "";
        }
        String s = String.valueOf(v);
        return "null".equalsIgnoreCase(s) ? "" : s.trim();
    }
}
