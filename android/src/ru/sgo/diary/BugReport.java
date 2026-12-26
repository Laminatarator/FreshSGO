package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

/** Окно отправки баг-репорта на сервер FreshSGO. */
public final class BugReport {

    private BugReport() {
    }

    public static void show(Activity activity) {
        EditText input = new EditText(activity);
        input.setHint("Что случилось? Что делали перед ошибкой?");
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(4);
        input.setMaxLines(10);
        input.setTextColor(Color.parseColor("#1F1B0A"));
        input.setHintTextColor(Color.parseColor("#7A7059"));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setBackground(activity.getResources().getDrawable(R.drawable.bg_field));

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(activity, 18);
        box.setPadding(pad, Ui.dp(activity, 6), pad, 0);
        box.addView(input);

        final CheckBox attach = new CheckBox(activity);
        attach.setText("Прикрепить лог приложения");
        attach.setTextColor(Color.parseColor("#1F1B0A"));
        attach.setChecked(true);
        box.addView(attach);

        android.app.AlertDialog dialog = Ui.alert(activity)
                .setTitle("Отчет об ошибке")
                .setMessage("Опишите проблему — отчёт уйдёт разработчику.")
                .setView(box)
                .setPositiveButton("Отправить", (d, w) -> send(activity, input.getText().toString(), attach.isChecked()))
                .setNegativeButton("Отмена", null)
                .create();
        dialog.setOnShowListener(d -> {
            try {
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                        .setTextColor(ThemeManager.accent(activity));
                dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)
                        .setTextColor(ThemeManager.accent(activity));
                ThemeManager.tintView(dialog.getWindow().getDecorView());
            } catch (Exception ignored) {
            }
        });
        dialog.show();
    }

    private static void send(Activity activity, String text, boolean withLog) {
        final String value = text == null ? "" : text.trim();
        if (value.length() < 3) {
            Toast.makeText(activity, "Опишите проблему хотя бы в двух словах", Toast.LENGTH_SHORT).show();
            return;
        }
        final long userId = Store.getLong(activity, "userId", 0);
        final String version = version(activity);
        final String log = withLog ? Logs.capture(activity) : "";
        new Thread(() -> {
            try {
                // The server already encrypts bug reports at rest. Do not encrypt the
                // description with the device-only Android Keystore key: the admin
                // panel cannot read such reports. Logs were already sent in plain form.
                AdminApi.bugReport(value, userId, version, log);
                activity.runOnUiThread(() -> Toast.makeText(activity,
                        "Спасибо! Отчет об ошибке отправлен", Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                activity.runOnUiThread(() -> Toast.makeText(activity,
                        "Не удалось отправить: проверьте интернет", Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private static String version(Activity activity) {
        try {
            PackageInfo pi = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            return pi.versionName;
        } catch (Exception e) {
            return "unknown";
        }
    }
}
