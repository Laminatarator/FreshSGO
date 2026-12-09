package ru.sgo.diary;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/** Канал и отправка уведомлений «FreshSGO». */
public final class Notifier {

    public static final String CHANNEL_ID = "freshsgo_updates";
    private static final int ID_MARKS = 101;
    private static final int ID_ANN = 102;

    private Notifier() {
    }

    public static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm == null) {
                return;
            }
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                        "Оценки и объявления", NotificationManager.IMPORTANCE_DEFAULT);
                ch.setDescription("Новые оценки и объявления из «Сетевого города»");
                nm.createNotificationChannel(ch);
            }
        }
    }

    public static void notifyMarks(Context c, List<String> lines) {
        notify(c, ID_MARKS, "Новые оценки", lines);
    }

    public static void notifyTest(Context c) {
        List<String> lines = new ArrayList<>();
        lines.add("Уведомления работают — новые оценки и объявления будут приходить сюда");
        notify(c, 103, "FreshSGO", lines);
    }
    public static void reportReady(Context c, android.net.Uri uri, String title) {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationManager nm = c.getSystemService(NotificationManager.class);
                if (nm != null) {
                    String chId = "freshsgo_reports";
                    if (nm.getNotificationChannel(chId) == null) {
                        NotificationChannel ch = new NotificationChannel(chId, "Отчёты",
                                NotificationManager.IMPORTANCE_DEFAULT);
                        nm.createNotificationChannel(ch);
                    }
                    Intent view = new Intent(Intent.ACTION_VIEW);
                    view.setDataAndType(uri, "application/pdf");
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                    PendingIntent pi = PendingIntent.getActivity(c, 77, view,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                    Notification.Builder b = new Notification.Builder(c, chId)
                            .setSmallIcon(R.drawable.ic_notify)
                            .setContentTitle(title)
                            .setContentText("Нажмите, чтобы открыть PDF")
                            .setAutoCancel(true)
                            .setContentIntent(pi);
                    nm.notify(105, b.build());
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static void notifyUpdate(Context c, String versionName, String url) {
        try {
            ensureChannel(c);
            Intent intent;
            if (url != null && !url.isEmpty()) {
                intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
            } else {
                intent = new Intent(c, MainActivity.class);
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, 78, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                b = new Notification.Builder(c, CHANNEL_ID);
            } else {
                b = new Notification.Builder(c);
            }
            b.setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle("Доступно обновление FreshSGO")
                    .setContentText(versionName == null || versionName.isEmpty()
                            ? "Нажмите, чтобы скачать" : "Версия " + versionName)
                    .setAutoCancel(true)
                    .setContentIntent(pi);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(106, b.build());
            }
        } catch (Exception ignored) {
        }
    }

    public static void notifyMails(Context c, List<String> lines) {
        notify(c, 104, "Новая почта", lines);
    }

    public static void notifyAnnouncements(Context c, List<String> lines) {
        notify(c, ID_ANN, "Новые объявления", lines);
    }

    private static void notify(Context c, int id, String title, List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        ensureChannel(c);

        Intent intent = new Intent(c, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        StringBuilder all = new StringBuilder();
        for (int i = 0; i < lines.size() && i < 8; i++) {
            if (i > 0) {
                all.append('\n');
            }
            all.append("• ").append(lines.get(i));
        }

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(c, CHANNEL_ID);
        } else {
            b = new Notification.Builder(c);
        }
        b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(lines.get(0))
                .setStyle(new Notification.BigTextStyle().bigText(all.toString()))
                .setNumber(lines.size())
                .setAutoCancel(true)
                // Оценки и темы писем не должны читаться с экрана блокировки.
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion(c, pi))
                .setContentIntent(pi);
        nm.notify(id, b.build());
    }

    /** Урезанная версия уведомления для заблокированного экрана. */
    private static Notification publicVersion(Context c, PendingIntent pi) {
        Notification.Builder pub;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            pub = new Notification.Builder(c, CHANNEL_ID);
        } else {
            pub = new Notification.Builder(c);
        }
        return pub.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("FreshSGO")
                .setContentText("Новые события в дневнике")
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build();
    }
}
