package ru.sgo.diary;

import android.app.Activity;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Официальные PDF-отчёты «Сетевого города»: скачивание без генерации. */
public class ReportsActivity extends Activity {

    private static final String TAG = "FreshSGO";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, TextView> arrows = new HashMap<>();
    private final Map<String, ObjectAnimator> arrowAnimators = new HashMap<>();

    private LinearLayout content;
    private TextView statusView;
    private TextView progressText;
    private ProgressBar progress;
    private TextView allButton;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildRoot());
        ThemeManager.applyWindow(this);
        // Не вызываем ThemeManager.apply(): первый child — это весь ScrollView,
        // иначе он покрасит все тексты экрана в onAccent.
    }

    private View buildRoot() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(ThemeManager.bg(this));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        content.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 28));
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackground(Ui.round(this, ThemeManager.accent(this), 16));
        int hp = Ui.dp(this, 12);
        header.setPadding(hp, Ui.dp(this, 8), hp, Ui.dp(this, 8));
        TextView back = Ui.text(this, "‹", 30, ThemeManager.onAccent(this), false);
        back.setPadding(0, 0, Ui.dp(this, 12), 0);
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView title = Ui.text(this, "Отчёты", 22, ThemeManager.onAccent(this), true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        content.addView(header);

        TextView who = Ui.text(this, Store.get(this, "studentName", "Ученик")
                + (Store.get(this, "className", "").isEmpty()
                ? "" : " · " + Store.get(this, "className", "")), 12, Ui.SECONDARY, false);
        who.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 10));
        content.addView(who);

        if (!WebAuth.hasSession(this)) {
            LinearLayout card = Ui.card(this);
            card.addView(Ui.text(this, "Нужно войти заново", 16, Ui.TEXT, true));
            TextView hint = Ui.text(this, "Официальные PDF берутся из веб-сессии «Сетевого города». "
                    + "Один раз войдите в аккаунт заново — пароль не сохраняется.", 12,
                    Ui.SECONDARY, false);
            hint.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
            card.addView(hint);
            TextView go = Ui.text(this, "Войти заново", 14, ThemeManager.onAccent(this), true);
            go.setGravity(Gravity.CENTER);
            go.setBackground(Ui.round(this, ThemeManager.accent(this), 14));
            int bp = Ui.dp(this, 12);
            go.setPadding(bp, bp, bp, bp);
            go.setOnClickListener(v -> {
                Store.clearSession(this);
                startActivity(new Intent(this, LoginActivity.class));
                finish();
            });
            card.addView(go);
            TextView backCard = Ui.text(this, "Назад", 14, ThemeManager.accent(this), true);
            backCard.setGravity(Gravity.CENTER);
            backCard.setBackground(Ui.roundStroke(this, ThemeManager.light(this), 14, ThemeManager.accent(this)));
            int bbp = Ui.dp(this, 12);
            backCard.setPadding(bbp, bbp, bbp, bbp);
            backCard.setOnClickListener(v -> finish());
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = Ui.dp(this, 8);
            card.addView(backCard, blp);
            content.addView(card);
            return scroll;
        }

        TextView intro = Ui.text(this, "Это те же PDF, которые формирует сайт «Сетевой город» "
                + "(скачиваются с сервера, без пересчёта оценок приложением).", 12,
                Ui.SECONDARY, false);
        intro.setLineSpacing(Ui.dp(this, 2), 1f);
        intro.setPadding(0, 0, 0, Ui.dp(this, 10));
        content.addView(intro);

        LinearLayout clearRow = new LinearLayout(this);
        clearRow.setGravity(Gravity.END);
        TextView clear = Ui.text(this, "Очистить старые PDF", 12, 0xFFC62828, true);
        clear.setBackground(Ui.roundStroke(this, 0xFFFFFFFF, 12, 0xFFE57373));
        int cp = Ui.dp(this, 10);
        clear.setPadding(cp, Ui.dp(this, 6), cp, Ui.dp(this, 6));
        clear.setOnClickListener(v -> confirmClear());
        clearRow.addView(clear);
        content.addView(clearRow);

        for (final String id : ReportsCatalog.ids()) {
            content.addView(reportRow(id));
        }

        progress = new ProgressBar(this);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                Ui.dp(this, 22), Ui.dp(this, 22));
        plp.topMargin = Ui.dp(this, 8);
        progress.setLayoutParams(plp);
        content.addView(progress);

        progressText = Ui.text(this, "", 12, Ui.SECONDARY, false);
        progressText.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        content.addView(progressText);

        allButton = Ui.text(this, "Выбрать отчёты и скачать…", 15,
                ThemeManager.onAccent(this), true);
        allButton.setGravity(Gravity.CENTER);
        allButton.setBackground(Ui.round(this, ThemeManager.accent(this), 16));
        int abp = Ui.dp(this, 14);
        allButton.setPadding(abp, abp, abp, abp);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 8);
        allButton.setLayoutParams(alp);
        allButton.setOnClickListener(v -> showSelectionDialog());
        content.addView(allButton);

        TextView hint = Ui.text(this, "PDF сохраняются в «Загрузки / FreshSGO». "
                + "Нажмите на отчёт, чтобы скачать только его.", 11, Ui.SECONDARY, false);
        hint.setPadding(0, Ui.dp(this, 8), 0, 0);
        hint.setLineSpacing(Ui.dp(this, 2), 1f);
        content.addView(hint);

        return scroll;
    }

    private View reportRow(final String id) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card);
        int p = Ui.dp(this, 12);
        row.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        row.setLayoutParams(lp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(Ui.text(this, ReportsCatalog.title(id), 15, Ui.TEXT, true));
        TextView d = Ui.text(this, ReportsCatalog.description(id), 11, Ui.SECONDARY, false);
        d.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(d);
        row.addView(texts);

        TextView pdf = Ui.text(this, "PDF ↓", 13, ThemeManager.dark(this), true);
        arrows.put(id, pdf);
        pdf.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), 0, Ui.dp(this, 6));
        row.addView(pdf);
        row.setOnClickListener(v -> downloadOne(id));
        return row;
    }

    private void downloadOne(String id) {
        if (busy) {
            return;
        }
        busy = true;
        setProgress("Скачиваем: " + ReportsCatalog.title(id));
        startArrow(id);
        new Thread(() -> {
            String error = null;
            Uri uri = null;
            try {
                uri = ReportWeb.download(this, id, ReportsCatalog.title(id));
            } catch (WebAuth.NeedLogin e) {
                error = "Нужно снова войти в аккаунт";
            } catch (Exception e) {
                Log.w(TAG, "report download failed", e);
                error = LoginActivity.describe(e);
            }
            final Uri fUri = uri;
            final String fError = error;
            ui.post(() -> {
                busy = false;
                stopArrow(id);
                setProgress("");
                if (fUri != null) {
                    Notifier.reportReady(this, fUri, ReportsCatalog.title(id));
                    Toast.makeText(this, "PDF сохранён в Загрузки/FreshSGO", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Не удалось скачать: " + fError, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void showSelectionDialog() {
        if (busy) {
            return;
        }
        final String[] ids = ReportsCatalog.ids();
        final String[] titles = ReportsCatalog.titles();
        final boolean[] checked = new boolean[ids.length];
        for (int i = 0; i < checked.length; i++) {
            checked[i] = true;
        }
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle("Какие отчёты скачать")
                .setMultiChoiceItems(titles, checked,
                        (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Скачать", (d, w) -> {
                    List<String> selected = new ArrayList<>();
                    for (int i = 0; i < ids.length; i++) {
                        if (checked[i]) {
                            selected.add(ids[i]);
                        }
                    }
                    if (selected.isEmpty()) {
                        Toast.makeText(this, "Ничего не выбрано", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    downloadMany(selected);
                })
                .setNegativeButton("Отмена", null)
                .create();
        dialog.setOnShowListener(d -> {
            try {
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                        .setTextColor(ThemeManager.accent(this));
                dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)
                        .setTextColor(ThemeManager.accent(this));
                ThemeManager.tintView(dialog.getWindow().getDecorView());
            } catch (Exception ignored) {
            }
        });
        dialog.show();
    }

    private void downloadMany(List<String> ids) {
        if (busy || ids.isEmpty()) {
            return;
        }
        busy = true;
        setProgress("Готовим отчёты…");
        new Thread(() -> {
            int ok = 0;
            String lastError = null;
            for (int i = 0; i < ids.size(); i++) {
                final String id = ids.get(i);
                final int index = i;
                ui.post(() -> setProgress("Скачиваем " + (index + 1) + " из " + ids.size()
                        + ": " + ReportsCatalog.title(id)));
                ui.post(() -> startArrow(id));
                try {
                    Uri uri = ReportWeb.download(this, id, ReportsCatalog.title(id));
                    ok++;
                    Notifier.reportReady(this, uri, ReportsCatalog.title(id));
                } catch (WebAuth.NeedLogin e) {
                    lastError = "Нужно снова войти в аккаунт";
                    ui.post(() -> stopArrow(id));
                    break;
                } catch (Exception e) {
                    Log.w(TAG, "report all failed: " + id, e);
                    lastError = LoginActivity.describe(e);
                }
                ui.post(() -> stopArrow(id));
            }
            final int fOk = ok;
            final String fError = lastError;
            final int total = ids.size();
            ui.post(() -> {
                busy = false;
                setProgress("");
                if (fError == null) {
                    Toast.makeText(this, "Скачано PDF: " + fOk + " из " + total,
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Скачано " + fOk + " из " + total + ", ошибка: " + fError,
                            Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void confirmClear() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Очистить старые PDF?")
                .setMessage("Будут удалены все PDF из «Загрузки / FreshSGO», "
                        + "скачанные ранее. При необходимости их можно скачать снова.")
                .setPositiveButton("Очистить", (d, w) -> clearOldReports())
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void clearOldReports() {
        if (busy) {
            return;
        }
        busy = true;
        setProgress("Удаляем старые PDF…");
        new Thread(() -> {
            int deleted = 0;
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    ContentResolver cr = getContentResolver();
                    String rel = Environment.DIRECTORY_DOWNLOADS + "/FreshSGO/";
                    String sel = MediaStore.Downloads.RELATIVE_PATH + "=? AND "
                            + MediaStore.Downloads.MIME_TYPE + "=?";
                    deleted += cr.delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI, sel,
                            new String[]{rel, "application/pdf"});
                } catch (Exception e) {
                    Log.w(TAG, "clear downloads failed", e);
                }
            }
            File pub = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "FreshSGO");
            deleted += deletePdfs(pub);
            File priv = getExternalFilesDir("reports");
            deleted += deletePdfs(priv);
            final int count = deleted;
            ui.post(() -> {
                busy = false;
                setProgress("");
                Toast.makeText(this, count > 0
                        ? "Удалено PDF: " + count
                        : "Старых PDF не найдено", Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private static int deletePdfs(File dir) {
        if (dir == null || !dir.isDirectory()) {
            return 0;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return 0;
        }
        int n = 0;
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase().endsWith(".pdf") && f.delete()) {
                n++;
            }
        }
        return n;
    }

    private void startArrow(String id) {
        TextView tv = arrows.get(id);
        if (tv == null) {
            return;
        }
        ObjectAnimator old = arrowAnimators.remove(id);
        if (old != null) {
            old.cancel();
        }
        ObjectAnimator anim = ObjectAnimator.ofFloat(tv, "alpha", 1f, 0.25f);
        anim.setDuration(450);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.start();
        arrowAnimators.put(id, anim);
    }

    private void stopArrow(String id) {
        ObjectAnimator anim = arrowAnimators.remove(id);
        if (anim != null) {
            anim.cancel();
        }
        TextView tv = arrows.get(id);
        if (tv != null) {
            tv.setAlpha(1f);
        }
    }

    private void setProgress(String text) {
        progress.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        progressText.setText(text);
        allButton.setEnabled(!busy);
        allButton.setAlpha(busy ? 0.5f : 1f);
    }
}
