package ru.sgo.diary;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.widget.Toast;

/** Скачивание вложений и открытие ссылок — общее для всех экранов. */
public final class Files {

    private Files() {
    }

    public static void openLink(Context c, String url) {
        if (url == null || url.trim().isEmpty()) {
            return;
        }
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())));
        } catch (Exception e) {
            Toast.makeText(c, "Не удалось открыть ссылку", Toast.LENGTH_SHORT).show();
        }
    }

    public static void download(Context c, String base, String token, long id, String name) {
        if (id <= 0) {
            Toast.makeText(c, "Файл недоступен", Toast.LENGTH_SHORT).show();
            return;
        }
        String safe = (name == null || name.trim().isEmpty()) ? ("file_" + id)
                : name.replaceAll("[\\\\/:*?\"<>|]", "_");
        try {
            DownloadManager dm = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) {
                throw new Exception("no download manager");
            }
            DownloadManager.Request req = new DownloadManager.Request(
                    Uri.parse(SgoApi.attachmentUrl(base, id)));
            req.addRequestHeader("Authorization", "Bearer " + token);
            req.setTitle(safe);
            req.setDescription("Скачивание из Сетевого города");
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            try {
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "FreshSGO/" + safe);
            } catch (Exception e) {
                req.setDestinationInExternalFilesDir(c, Environment.DIRECTORY_DOWNLOADS, safe);
            }
            dm.enqueue(req);
            Toast.makeText(c, "Скачиваем: " + safe, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(c, "Не удалось начать скачивание", Toast.LENGTH_SHORT).show();
        }
    }
}
