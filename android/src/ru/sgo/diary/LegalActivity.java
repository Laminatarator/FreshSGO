package ru.sgo.diary;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** Встроенные документы: политика конфиденциальности и условия использования. */
public class LegalActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.applyWindow(this);

        String doc = getIntent().getStringExtra("doc");
        boolean terms = "terms".equals(doc);
        String titleText = terms ? "Условия использования" : "Политика конфиденциальности";
        int res = terms ? R.raw.terms_of_use : R.raw.privacy_policy;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bg(this));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(ThemeManager.accent(this));
        header.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));

        TextView back = Ui.text(this, "‹", 26, ThemeManager.onAccent(this), true);
        back.setPadding(0, 0, Ui.dp(this, 12), 0);
        back.setOnClickListener(v -> finish());
        header.addView(back);

        TextView title = Ui.text(this, titleText, 18, ThemeManager.onAccent(this), true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 28));

        TextView text = Ui.text(this, read(res), 13, Ui.TEXT, false);
        text.setTextIsSelectable(true);
        text.setLineSpacing(Ui.dp(this, 3), 1f);
        body.addView(text);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private String read(int res) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(getResources().openRawResource(res), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (Exception e) {
            return "Не удалось открыть документ.";
        }
        return sb.toString();
    }
}
