package ru.sgo.diary;

import android.app.Activity;
import android.content.Intent;
import android.app.Dialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Написание письма: получатели из адресной книги по группам, тема, текст. */
public class MailComposeActivity extends Activity {

    private static final String TAG = "FreshSGO";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<String> recipientIds = new ArrayList<>();
    private final List<String> recipientNames = new ArrayList<>();

    private final List<BookGroup> bookGroups = new ArrayList<>();
    private final List<String> bookIds = new ArrayList<>();
    private final List<String> bookNames = new ArrayList<>();
    private final List<CheckBox> checkBoxes = new ArrayList<>();

    private TextView recipientsView;
    private EditText subjectView;
    private EditText textView;
    private Button sendButton;
    private final java.util.List<String> attachmentIds = new java.util.ArrayList<>();
    private final java.util.List<String> attachmentNames = new java.util.ArrayList<>();
    private LinearLayout attachRow;
    private ProgressBar progress;

    private String base;
    private String token;
    private long userId;
    private long orgId;

    static class BookRec {
        String id;
        String name;
    }

    static class BookSub {
        String name;
        final List<BookRec> recs = new ArrayList<>();
    }

    static class BookGroup {
        String name;
        final List<BookSub> subs = new ArrayList<>();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_compose);
        ThemeManager.apply(this);
        new android.os.Handler(getMainLooper()).postDelayed(() -> ThemeManager.apply(this), 900);

        base = Store.base(this);
        token = Store.get(this, "token", "");
        userId = Store.getLong(this, "userId", 0);
        orgId = Store.getLong(this, "orgId", Store.getInt(this, "schoolId", 0));

        recipientsView = findViewById(R.id.composeRecipients);
        subjectView = findViewById(R.id.composeSubject);
        textView = findViewById(R.id.composeText);
        sendButton = findViewById(R.id.composeSend);
        progress = findViewById(R.id.composeProgress);

        findViewById(R.id.composeBack).setOnClickListener(v -> finish());
        findViewById(R.id.composePick).setOnClickListener(v -> pickRecipient());
        sendButton.setOnClickListener(v -> send());

        TextView webOnly = Ui.text(this,
                "📎 Письма с файлами отправляются только в веб-версии «Сетевого города» — здесь вложение добавить нельзя.",
                12, 0xFF7A5A00, false);
        webOnly.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        webOnly.setBackground(Ui.round(this, 0xFFFFF3CD, 12));
        LinearLayout.LayoutParams webLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        webLp.leftMargin = Ui.dp(this, 12);
        webLp.rightMargin = Ui.dp(this, 12);
        webLp.topMargin = Ui.dp(this, 6);
        webOnly.setLayoutParams(webLp);
        ViewGroup noticeParent = (ViewGroup) subjectView.getParent();
        int noticeIndex = noticeParent.indexOfChild(subjectView);
        noticeParent.addView(webOnly, noticeIndex + 1);

    }

    private void pickRecipient() {
        if (!bookGroups.isEmpty()) {
            showRecipientDialog();
            return;
        }
        progress.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                JSONArray groups = SgoApi.addressBook(base, token, userId, orgId);
                final List<BookGroup> parsed = parseGroups(groups);
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    bookGroups.clear();
                    bookGroups.addAll(parsed);
                    bookIds.clear();
                    bookNames.clear();
                    for (BookGroup g : parsed) {
                        for (BookSub s : g.subs) {
                            for (BookRec r : s.recs) {
                                if (!bookIds.contains(r.id)) {
                                    bookIds.add(r.id);
                                    bookNames.add(r.name);
                                }
                            }
                        }
                    }
                    if (bookGroups.isEmpty()) {
                        Toast.makeText(this, "Адресная книга пуста", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    showRecipientDialog();
                });
            } catch (Exception e) {
                Log.w(TAG, "address book failed", e);
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    Toast.makeText(this, "Не удалось загрузить адресную книгу", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private static List<BookGroup> parseGroups(JSONArray groups) {
        List<BookGroup> out = new ArrayList<>();
        if (groups == null) {
            return out;
        }
        for (int i = 0; i < groups.length(); i++) {
            JSONObject g = groups.optJSONObject(i);
            if (g == null) {
                continue;
            }
            BookGroup group = new BookGroup();
            group.name = clean(g, "groupName");
            if (group.name.isEmpty()) {
                group.name = "Группа";
            }
            JSONArray subs = g.optJSONArray("subGroups");
            if (subs != null) {
                for (int j = 0; j < subs.length(); j++) {
                    JSONObject sg = subs.optJSONObject(j);
                    if (sg == null) {
                        continue;
                    }
                    BookSub sub = new BookSub();
                    sub.name = clean(sg, "groupName");
                    JSONArray recs = sg.optJSONArray("recipients");
                    if (recs != null) {
                        for (int k = 0; k < recs.length(); k++) {
                            BookRec r = readRec(recs.optJSONObject(k));
                            if (r != null) {
                                sub.recs.add(r);
                            }
                        }
                    }
                    if (!sub.recs.isEmpty()) {
                        group.subs.add(sub);
                    }
                }
            }
            JSONArray direct = g.optJSONArray("recipients");
            if (direct != null) {
                BookSub sub = new BookSub();
                sub.name = "";
                for (int k = 0; k < direct.length(); k++) {
                    BookRec r = readRec(direct.optJSONObject(k));
                    if (r != null) {
                        sub.recs.add(r);
                    }
                }
                if (!sub.recs.isEmpty()) {
                    group.subs.add(sub);
                }
            }
            JSONArray users = g.optJSONArray("users");
            if (users != null) {
                BookSub sub = new BookSub();
                for (int k = 0; k < users.length(); k++) {
                    BookRec r = readRec(users.optJSONObject(k));
                    if (r != null) {
                        sub.recs.add(r);
                    }
                }
                if (!sub.recs.isEmpty()) {
                    group.subs.add(sub);
                }
            }
            if (!group.subs.isEmpty()) {
                out.add(group);
            }
        }
        return out;
    }

    private static BookRec readRec(JSONObject o) {
        if (o == null) {
            return null;
        }
        String id = clean(o, "id");
        String name = clean(o, "name");
        if (name.isEmpty()) {
            name = clean(o, "fullName");
        }
        if (id.isEmpty() || name.isEmpty()) {
            return null;
        }
        BookRec r = new BookRec();
        r.id = id;
        r.name = name;
        return r;
    }

    private void showRecipientDialog() {
        checkBoxes.clear();
        Dialog dialog = new Dialog(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFFFF9E8);

        TextView title = Ui.text(this, "Получатели", 18, Ui.TEXT, true);
        title.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 10));
        root.addView(title);

        ScrollView scroll = new ScrollView(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 8));

        for (BookGroup group : bookGroups) {
            TextView header = Ui.text(this, group.name, 14, 0xFF5C4A00, true);
            header.setBackground(Ui.round(this, 0xFFFFF1B8, 10));
            header.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Ui.dp(this, 10);
            header.setLayoutParams(hlp);
            column.addView(header);

            for (BookSub sub : group.subs) {
                if (!sub.name.isEmpty()) {
                    TextView subHeader = Ui.text(this, sub.name, 12, Ui.SECONDARY, true);
                    subHeader.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), 0, Ui.dp(this, 2));
                    column.addView(subHeader);
                }
                for (BookRec rec : sub.recs) {
                    CheckBox cb = new CheckBox(this);
                    cb.setText(rec.name);
                    cb.setTextSize(14);
                    cb.setTextColor(Ui.TEXT);
                    cb.setPadding(Ui.dp(this, 6), 0, 0, 0);
                    cb.setChecked(recipientIds.contains(rec.id));
                    cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        if (isChecked) {
                            if (!recipientIds.contains(rec.id)) {
                                recipientIds.add(rec.id);
                                recipientNames.add(rec.name);
                            }
                        } else {
                            int idx = recipientIds.indexOf(rec.id);
                            if (idx >= 0) {
                                recipientIds.remove(idx);
                                recipientNames.remove(idx);
                            }
                        }
                    });
                    checkBoxes.add(cb);
                    column.addView(cb);
                }
            }
        }

        scroll.addView(column);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 10));

        TextView clear = Ui.text(this, "Очистить", 14, 0xFF5C4A00, true);
        clear.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        clear.setOnClickListener(v -> {
            recipientIds.clear();
            recipientNames.clear();
            for (CheckBox cb : checkBoxes) {
                cb.setChecked(false);
            }
            updateRecipients();
        });
        buttons.addView(clear);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        buttons.addView(spacer);

        TextView cancel = Ui.text(this, "Отмена", 14, Ui.SECONDARY, false);
        cancel.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        cancel.setOnClickListener(v -> dialog.dismiss());
        buttons.addView(cancel);

        TextView ok = Ui.text(this, "Готово", 15, 0xFF5C4A00, true);
        ok.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        ok.setOnClickListener(v -> {
            updateRecipients();
            dialog.dismiss();
        });
        buttons.addView(ok);

        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buttons);

        dialog.setContentView(root);
        dialog.show();
        if (ThemeManager.isDark(this) && dialog.getWindow() != null) {
            ThemeManager.tintView(dialog.getWindow().getDecorView());
        }
        Window w = dialog.getWindow();
        if (w != null) {
            int height = (int) (getResources().getDisplayMetrics().heightPixels * 0.82f);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, height);
        }
    }

    private void updateRecipients() {
        if (recipientNames.isEmpty()) {
            recipientsView.setText("Получатель не выбран");
            recipientsView.setTextColor(0xFF7A7059);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (String name : recipientNames) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(name);
        }
        recipientsView.setText(sb.toString());
        recipientsView.setTextColor(Ui.TEXT);
    }

    private static final int REQ_ATTACH = 51;

    private void pickAttachment() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_ATTACH);
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось открыть файлы", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_ATTACH || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final android.net.Uri uri = data.getData();
        String name = "file";
        try {
            android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null);
            if (cursor != null) {
                int nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (cursor.moveToFirst() && nameIdx >= 0) {
                    name = cursor.getString(nameIdx);
                }
                cursor.close();
            }
        } catch (Exception ignored) {
        }
        final String fileName = name;
        new Thread(() -> {
            try {
                java.io.InputStream in = getContentResolver().openInputStream(uri);
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while (in != null && (n = in.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                }
                if (in != null) {
                    in.close();
                }
                String mime = getContentResolver().getType(uri);
                final String id = SgoApi.mailUpload(base, token, bos.toByteArray(), fileName, mime);
                ui.post(() -> {
                    attachmentIds.add(id);
                    attachmentNames.add(fileName);
                    TextView chip = Ui.text(this, "📎 " + fileName + "  ✕", 12, 0xFF1565C0, false);
                    chip.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
                    chip.setOnClickListener(v -> {
                        int index = attachmentIds.indexOf(id);
                        if (index >= 0) {
                            attachmentIds.remove(index);
                            attachmentNames.remove(index);
                        }
                        ((ViewGroup) chip.getParent()).removeView(chip);
                    });
                    attachRow.addView(chip);
                    Toast.makeText(this, "Файл прикреплён", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                Log.w(TAG, "attach failed", e);
                ui.post(() -> Toast.makeText(this, "Не удалось прикрепить файл", Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void send() {
        if (recipientIds.isEmpty()) {
            Toast.makeText(this, "Выберите получателя", Toast.LENGTH_SHORT).show();
            return;
        }
        String subject = subjectView.getText().toString().trim();
        String text = textView.getText().toString().trim();
        if (subject.isEmpty()) {
            Toast.makeText(this, "Введите тему", Toast.LENGTH_SHORT).show();
            return;
        }
        if (text.isEmpty()) {
            Toast.makeText(this, "Введите текст письма", Toast.LENGTH_SHORT).show();
            return;
        }
        sendButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                SgoApi.mailSend(base, token, userId, subject, text, recipientIds, attachmentIds);
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    Toast.makeText(this, "Письмо отправлено", Toast.LENGTH_SHORT).show();
                    finish();
                });
            } catch (Exception e) {
                Log.w(TAG, "send mail failed", e);
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    sendButton.setEnabled(true);
                    Toast.makeText(this, "Не удалось отправить письмо", Toast.LENGTH_LONG).show();
                });
            }
        }).start();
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
