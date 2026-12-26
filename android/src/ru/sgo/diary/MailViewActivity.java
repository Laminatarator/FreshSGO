package ru.sgo.diary;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.webkit.WebView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Просмотр письма: текст со ссылками, вложения. */
public class MailViewActivity extends Activity {

    private static final String TAG = "FreshSGO";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout content;
    private View loading;
    private TextView title;
    private String base;
    private String token;
    private long userId;
    private long mailId;
    private FrameLayout frame;
    private WebView reportView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mail);
        ThemeManager.apply(this);
        new android.os.Handler(getMainLooper()).postDelayed(() -> ThemeManager.apply(this), 900);

        base = Store.base(this);
        token = Store.get(this, "token", "");
        userId = Store.getLong(this, "userId", 0);
        mailId = getIntent().getLongExtra("mailId", 0);

        frame = findViewById(R.id.mailFrame);
        content = findViewById(R.id.mailContent);
        loading = findViewById(R.id.mailLoading);
        title = findViewById(R.id.mailTitle);

        findViewById(R.id.mailBack).setOnClickListener(v -> goBack());
        load();
    }

    private void load() {
        if (mailId <= 0 || token.isEmpty() || userId <= 0) {
            loading.setVisibility(View.GONE);
            Toast.makeText(this, "Не удалось открыть письмо", Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            try {
                final JSONObject m = SgoApi.mailRead(base, token, userId, mailId);
                ui.post(() -> {
                    loading.setVisibility(View.GONE);
                    render(m);
                });
            } catch (Exception e) {
                Log.w(TAG, "mail read failed", e);
                ui.post(() -> {
                    loading.setVisibility(View.GONE);
                    Toast.makeText(this, "Не удалось загрузить письмо", Toast.LENGTH_SHORT).show();
                    finish();
                });
            }
        }).start();
    }

    private void render(JSONObject m) {
        content.removeAllViews();
        String subject = clean(m, "subject");
        if (subject.isEmpty()) {
            subject = "(без темы)";
        }
        title.setText("Письмо");

        TextView subjectView = Ui.text(this, subject, 20, Ui.TEXT, true);
        subjectView.setLineSpacing(Ui.dp(this, 3), 1f);
        content.addView(subjectView);

        JSONObject author = m.optJSONObject("author");
        String authorName = author == null ? "" : clean(author, "name");
        String sent = postDate(clean(m, "sent"));
        String toNames = clean(m, "toNames");
        if (toNames.isEmpty()) {
            toNames = clean(m, "to");
        }

        String metaText = (authorName.isEmpty() ? "" : "От: " + authorName)
                + (sent.isEmpty() ? "" : (authorName.isEmpty() ? "" : " · ") + sent);
        TextView meta = Ui.text(this, metaText, 12, Ui.SECONDARY, false);
        meta.setPadding(0, Ui.dp(this, 6), 0, 0);
        content.addView(meta);

        if (!toNames.isEmpty()) {
            TextView to = Ui.text(this, "Кому: " + toNames, 12, Ui.SECONDARY, false);
            to.setPadding(0, Ui.dp(this, 3), 0, 0);
            content.addView(to);
        }

        View div = new View(this);
        div.setBackgroundColor(0xFFF1E7C8);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        dlp.topMargin = Ui.dp(this, 12);
        dlp.bottomMargin = Ui.dp(this, 12);
        div.setLayoutParams(dlp);
        content.addView(div);

        TextView body = Ui.text(this, "", 14, 0xFF3F3413, false);
        body.setText(Ui.rich(clean(m, "text")));
        Ui.enableLinks(body);
        body.setLineSpacing(Ui.dp(this, 4), 1f);
        content.addView(body);

        JSONArray files = m.optJSONArray("fileAttachments");
        if (files == null) {
            files = m.optJSONArray("attachments");
        }
        if (files != null && files.length() > 0) {
            TextView fl = Ui.text(this, "Вложения", 12, Ui.SECONDARY, true);
            fl.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 2));
            content.addView(fl);
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.optJSONObject(i);
                if (f == null) {
                    continue;
                }
                String name = clean(f, "originalFileName");
                if (name.isEmpty()) {
                    name = clean(f, "fileName");
                }
                if (name.isEmpty()) {
                    name = clean(f, "name");
                }
                long id = f.optLong("id", f.optLong("attachmentId", 0));
                if (name.isEmpty() && id <= 0) {
                    continue;
                }
                TextView row = Ui.text(this, "📎  " + (name.isEmpty() ? ("Файл " + id) : name),
                        13, Ui.LINK, false);
                row.setPadding(0, Ui.dp(this, 8), 0, 0);
                final long fid = id;
                final String fname = name;
                row.setOnClickListener(v -> Files.download(this, base, token, fid, fname));
                content.addView(row);
            }
        }

        JSONObject report = m.optJSONObject("attachedReport");
        if (report != null) {
            final String reportName = clean(report, "title");
            final String reportHtml = clean(report, "attachment");
            if (!reportHtml.isEmpty()) {
                TextView row = Ui.text(this, "📄  " + (reportName.isEmpty() ? "Отчёт" : reportName),
                        14, Ui.LINK, true);
                row.setPadding(0, Ui.dp(this, 14), 0, 0);
                row.setOnClickListener(v -> showReport(reportHtml, reportName));
                content.addView(row);
            }
        }

        if (clean(m, "text").isEmpty() && (files == null || files.length() == 0)) {
            TextView empty = Ui.text(this, "Письмо пустое", 13, Ui.SECONDARY, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 20), 0, 0);
            content.addView(empty);
        }
    }

    private void showReport(String html, String name) {
        try {
            WebView web = new WebView(this);
            web.getSettings().setJavaScriptEnabled(false);
            web.getSettings().setAllowFileAccess(false);
            web.getSettings().setAllowContentAccess(false);
            web.getSettings().setUseWideViewPort(true);
            web.getSettings().setLoadWithOverviewMode(true);
            String reportHtml = html;
            if (ThemeManager.isDark(this)) {
                web.setBackgroundColor(ThemeManager.bg(this));
                reportHtml = "<style>"
                        + "html,body{background:#0D131B !important;color:#F1F4FA !important;}"
                        + "a{color:#A9C6F5 !important;}"
                        + "table,td,th{border-color:#38485C !important;}"
                        + "</style>" + html;
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    try {
                        web.getSettings().setForceDark(
                                android.webkit.WebSettings.FORCE_DARK_ON);
                    } catch (Throwable ignored) {
                    }
                }
            } else {
                web.setBackgroundColor(0xFFFFF9E8);
            }
            web.loadDataWithBaseURL(null, reportHtml, "text/html", "utf-8", null);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            web.setLayoutParams(lp);
            if (reportView != null) {
                frame.removeView(reportView);
            }
            reportView = web;
            frame.addView(web);
            title.setText(name == null || name.isEmpty() ? "Отчёт" : name);
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось открыть отчёт", Toast.LENGTH_SHORT).show();
        }
    }

    private void goBack() {
        if (reportView != null) {
            frame.removeView(reportView);
            reportView = null;
            title.setText("Письмо");
            return;
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        goBack();
    }

    private static String clean(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL) {
            return "";
        }
        String s = String.valueOf(v);
        if ("null".equalsIgnoreCase(s)) {
            return "";
        }
        return s.trim();
    }

    private static String postDate(String iso) {
        if (iso == null || iso.length() < 10) {
            return iso == null ? "" : iso;
        }
        try {
            String d = iso.substring(8, 10);
            int m = Integer.parseInt(iso.substring(5, 7)) - 1;
            String[] months = {"января", "февраля", "марта", "апреля", "мая", "июня",
                    "июля", "августа", "сентября", "октября", "ноября", "декабря"};
            String time = iso.length() >= 16 ? " " + iso.substring(11, 16) : "";
            return d + " " + months[m] + time;
        } catch (Exception e) {
            return iso;
        }
    }
}
