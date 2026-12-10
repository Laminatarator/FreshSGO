package ru.sgo.diary;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/** Загрузка APK с сайта, проверка подписи и запуск установщика. */
public final class UpdateManager {

    private static boolean busy;

    private UpdateManager() {
    }

    public static void start(final Activity activity, JSONObject info) {
        if (busy) {
            Toast.makeText(activity, "Загрузка уже идёт", Toast.LENGTH_SHORT).show();
            return;
        }
        final String url = info.optString("url", "");
        if (url.isEmpty() || !url.startsWith("https://")) {
            Toast.makeText(activity, "Ссылка на обновление недоступна", Toast.LENGTH_LONG).show();
            return;
        }
        final String expectedSha = info.optString("sha256", "").toLowerCase();
        final int code = info.optInt("versionCode", 0);

        try {
            final DownloadManager dm = (DownloadManager) activity.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) {
                return;
            }
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
            req.setTitle("FreshSGO " + info.optString("versionName", ""));
            req.setDescription("Загрузка обновления…");
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            final File target = new File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "updates/FreshSGO-" + code + ".apk");
            req.setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS,
                    "updates/FreshSGO-" + code + ".apk");
            final long id = dm.enqueue(req);
            busy = true;

            final BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
                        return;
                    }
                    if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) {
                        return;
                    }
                    busy = false;
                    try {
                        activity.unregisterReceiver(this);
                    } catch (Exception ignored) {
                    }
                    checkDownload(activity, dm, id, target, expectedSha);
                }
            };

            IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            if (Build.VERSION.SDK_INT >= 33) {
                activity.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                activity.registerReceiver(receiver, filter);
            }
            Toast.makeText(activity, "Скачиваем обновление…", Toast.LENGTH_SHORT).show();
            final Handler poll = new Handler(Looper.getMainLooper());
            final int[] tries = {0};
            poll.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (busy) {
                        busy = false;
                    }
                    if (checkDownload(activity, dm, id, target, expectedSha)) {
                        return;
                    }
                    if (tries[0]++ < 30) {
                        poll.postDelayed(this, 1000);
                    }
                }
            }, 1200);
        } catch (Exception e) {
            busy = false;
            Toast.makeText(activity, "Ошибка загрузки: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static boolean checkDownload(Activity activity, DownloadManager dm, long id,
                                         File target, String expectedSha) {
        try {
            DownloadManager.Query q = new DownloadManager.Query().setFilterById(id);
            android.database.Cursor c = dm.query(q);
            int status = -1;
            if (c != null) {
                if (c.moveToFirst()) {
                    status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                }
                c.close();
            }
            if (status == DownloadManager.STATUS_FAILED) {
                Toast.makeText(activity, "Не удалось скачать обновление", Toast.LENGTH_LONG).show();
                return true;
            }
            if (status != DownloadManager.STATUS_SUCCESSFUL || !target.exists()) {
                return false;
            }
            verifyAndInstall(activity, target, expectedSha, dm.getUriForDownloadedFile(id));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void verifyAndInstall(Activity activity, File apk, String expectedSha, Uri contentUri) {
        try {
            if (expectedSha != null && !expectedSha.isEmpty()) {
                String actual = sha256(apk);
                if (!actual.equalsIgnoreCase(expectedSha)) {
                    android.util.Log.e("UpdateManager", "sha mismatch: expected=" + expectedSha + " actual=" + actual + " file=" + apk.getAbsolutePath());
                    Toast.makeText(activity, "Файл повреждён или подменён (SHA-256)", Toast.LENGTH_LONG).show();
                    apk.delete();
                    return;
                }
            }
            if (!sameSignature(activity, apk)) {
                Toast.makeText(activity, "Подпись APK не совпадает с приложением — установка отменена",
                        Toast.LENGTH_LONG).show();
                apk.delete();
                return;
            }
            if (Build.VERSION.SDK_INT >= 26
                    && !activity.getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(activity, "Разрешите установку из этого источника", Toast.LENGTH_LONG).show();
                Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(settings);
                return;
            }
            if (contentUri == null) {
                Toast.makeText(activity, "Нет доступа к скачанному файлу", Toast.LENGTH_LONG).show();
                return;
            }
            Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            install.setData(contentUri);
            install.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);
            install.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(install);
        } catch (Exception e) {
            Toast.makeText(activity, "Не удалось установить: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static boolean sameSignature(Activity activity, File apk) {
        try {
            PackageManager pm = activity.getPackageManager();
            PackageInfo installed = pm.getPackageInfo(activity.getPackageName(),
                    PackageManager.GET_SIGNATURES);
            PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(),
                    PackageManager.GET_SIGNATURES);
            if (archive == null || archive.signatures == null || archive.signatures.length == 0) {
                return false;
            }
            Signature[] a = installed.signatures;
            Signature[] b = archive.signatures;
            if (a == null || a.length != b.length) {
                return false;
            }
            for (int i = 0; i < a.length; i++) {
                if (!a[i].equals(b[i])) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(file);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            md.update(buf, 0, n);
        }
        in.close();
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }
}
