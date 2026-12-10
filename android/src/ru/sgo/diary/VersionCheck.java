package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.widget.TextView;

import org.json.JSONObject;

/** Проверка новой версии через сервер и предложение обновиться. */
public final class VersionCheck {

    public static final String TELEGRAM = "https://t.me/FreshSGO_project";
    /** Временно выключено: не оповещаем о новых версиях. */
    public static final boolean ENABLED = true;

    private VersionCheck() {
    }

    /** Показывает диалог обновления при каждом входе, если версия на сервере новее. */
    public static void check(final Activity activity) {
        new Thread(() -> {
            try {
                final JSONObject info = AdminApi.versionInfo();
                final int latest = info.optInt("versionCode", 0);
                if (latest > versionCode(activity)) {
                    if (Store.getInt(activity, "autoUpdate", 0) == 1) {
                        activity.runOnUiThread(() -> UpdateManager.start(activity, info));
                    } else {
                        activity.runOnUiThread(() -> show(activity, info, latest));
                    }
                }
            } catch (Exception ignored) {
                // нет интернета или сервер недоступен — молча пропускаем
            }
        }).start();
    }

    /** Фоновая проверка: уведомление один раз на каждую новую версию. */
    public static void checkAndNotify(final Context context) {
        try {
            JSONObject info = AdminApi.versionInfo();
            int latest = info.optInt("versionCode", 0);
            int current = versionCode(context);
            int notified = Store.getInt(context, "updateNotified", 0);
            if (latest > current && latest > notified) {
                Notifier.notifyUpdate(context, info.optString("versionName", ""),
                        info.optString("url", ""));
                Store.setInt(context, "updateNotified", latest);
            }
        } catch (Exception ignored) {
        }
    }

    private static void show(final Activity activity, JSONObject info, int latest) {
        if (activity.isFinishing()) {
            return;
        }
        String versionName = info.optString("versionName", String.valueOf(latest));
        String current = versionName(activity);

        CharSequence message = Ui.rich("Вышла новая версия FreshSGO <b>" + versionName
                + "</b> (у вас " + current + ").<br><br>Нажмите «Обновить» — APK скачается с официального сайта "
                + "и установится поверх приложения.<br><br>Связь: <a href=\"" + TELEGRAM + "\">@FreshSGO_project</a>");
        Ui.dialog(activity, "Доступно обновление", message, null,
                "Обновить",
                () -> UpdateManager.start(activity, info),
                "Позже").show();
    }
    private static int versionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private static String versionName(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName;
        } catch (Exception e) {
            return "—";
        }
    }
}
