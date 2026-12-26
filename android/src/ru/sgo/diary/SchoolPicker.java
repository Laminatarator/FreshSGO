package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.List;

/** Единый список выбора школы с уточняющим поиском и читаемыми строками. */
public final class SchoolPicker {

    public interface OnPick {
        void pick(JSONObject school);
    }

    public interface OnSearch {
        void search(String query);
    }

    private SchoolPicker() {
    }

    public static void show(final Activity a, final List<JSONObject> schools, int selectedId,
                            String query, final OnPick onPick, final OnSearch onSearch) {
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 2);
        body.setPadding(pad, pad, pad, 0);
        final AlertDialog[] dialogRef = new AlertDialog[1];

        final EditText search = new EditText(a);
        search.setHint("Название школы или города");
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setText(query == null ? "" : query);
        search.setBackground(Ui.roundStroke(a, ThemeManager.fieldBackgroundColor(a), 12,
                ThemeManager.fieldBorderColor(a)));
        int hp = Ui.dp(a, 12);
        search.setPadding(hp, Ui.dp(a, 10), hp, Ui.dp(a, 10));
        body.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView found = Ui.text(a, schools.isEmpty()
                ? "Ничего не найдено. Попробуйте другое название."
                : "Найдено школ: " + schools.size(), 12, Ui.SECONDARY, false);
        found.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 8));
        body.addView(found);

        if (!schools.isEmpty()) {
            ScrollView scroll = new ScrollView(a);
            LinearLayout list = new LinearLayout(a);
            list.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(list, new ScrollView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            for (int i = 0; i < schools.size(); i++) {
                final JSONObject school = schools.get(i);
                if (school == null) {
                    continue;
                }
                String shortName = school.optString("shortName", "").trim();
                String fullName = school.optString("name", "").trim();
                if (shortName.isEmpty()) {
                    shortName = fullName;
                }
                if (shortName.isEmpty()) {
                    shortName = "Школа";
                }
                String address = school.optString("address", "").trim();
                if (address.isEmpty()) {
                    address = school.optString("legalAddress", "").trim();
                }
                if (address.startsWith("{")) {
                    address = "";
                }
                boolean selected = selectedId > 0 && selectedId == school.optInt("id", 0);

                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setClickable(true);
                row.setPadding(Ui.dp(a, 13), Ui.dp(a, 11), Ui.dp(a, 13), Ui.dp(a, 11));
                row.setBackground(Ui.roundStroke(a,
                        selected ? ThemeManager.light(a) : ThemeManager.cardColor(a), 14,
                        selected ? ThemeManager.accent(a) : ThemeManager.dividerColor(a)));
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.bottomMargin = Ui.dp(a, 8);
                row.setLayoutParams(rowLp);

                TextView title = Ui.text(a, selected ? shortName + "  ✓" : shortName,
                        16, Ui.TEXT, true);
                title.setMaxLines(2);
                row.addView(title);
                if (!fullName.isEmpty() && !fullName.equals(shortName)) {
                    TextView full = Ui.text(a, fullName, 12, Ui.SECONDARY, false);
                    full.setMaxLines(3);
                    full.setPadding(0, Ui.dp(a, 3), 0, 0);
                    row.addView(full);
                }
                if (!address.isEmpty()) {
                    TextView addr = Ui.text(a, address, 12, Ui.SECONDARY, false);
                    addr.setMaxLines(2);
                    addr.setPadding(0, Ui.dp(a, 3), 0, 0);
                    row.addView(addr);
                }
                row.setOnClickListener(v -> {
                    if (onPick != null) {
                        onPick.pick(school);
                    }
                    if (dialogRef[0] != null) {
                        dialogRef[0].dismiss();
                    }
                });
                list.addView(row);
            }

            int rows = Math.min(4, schools.size());
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, Math.min(330, 76 * rows + 10))));
            body.addView(scroll);
        }

        final AlertDialog dialog = Ui.alert(a)
                .setTitle("Выберите школу")
                .setView(body)
                .setPositiveButton("Найти", (d, which) -> {
                    if (onSearch != null) {
                        onSearch.search(search.getText().toString().trim());
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
        dialogRef[0] = dialog;
        // Мягко фокусируем поле, чтобы можно было сразу уточнить запрос.
        search.requestFocus();
    }
}
