package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.Toast;

/** Выбор режима приложения: ученик или родитель. */
public final class UserRole {
    public static final String STUDENT = "student";
    public static final String PARENT = "parent";

    private UserRole() {
    }

    public static String get(Context c) {
        String role = Store.get(c, "userRole", "");
        return PARENT.equals(role) ? PARENT : (STUDENT.equals(role) ? STUDENT : "");
    }

    public static boolean isParent(Context c) {
        return PARENT.equals(get(c));
    }

    public static String label(Context c) {
        return isParent(c) ? "Родитель" : "Ученик";
    }

    /** Спрашивает один раз после входа в аккаунт. Ответить «назад» нельзя. */
    public static void ensureSelected(final Activity a, final Runnable onChosen) {
        if (!get(a).isEmpty()) {
            if (onChosen != null) onChosen.run();
            return;
        }
        show(a, null, onChosen);
    }

    /** Изменение режима из профиля (здесь отмена разрешена). */
    public static void choose(final Activity a, final Runnable onChosen) {
        show(a, get(a), onChosen);
    }

    private static void show(final Activity a, final String current, final Runnable onChosen) {
        final int[] selected = {-1};
        if (STUDENT.equals(current)) selected[0] = 0;
        if (PARENT.equals(current)) selected[0] = 1;

        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle("Кто ты в FreshSGO?")
                .setSingleChoiceItems(new String[]{"Ученик", "Родитель"}, selected[0],
                        (d, which) -> selected[0] = which)
                .setPositiveButton("Продолжить", null);
        if (current != null) b.setNegativeButton("Отмена", null);
        final AlertDialog dialog = b.create();
        dialog.setCancelable(current != null);
        dialog.setCanceledOnTouchOutside(current != null);
        dialog.setOnShowListener(d -> {
            try {
                ThemeManager.tintView(dialog.getWindow().getDecorView());
            } catch (Exception ignored) {
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (selected[0] < 0) {
                    Toast.makeText(a, "Выберите: ученик или родитель", Toast.LENGTH_SHORT).show();
                    return;
                }
                Store.set(a, "userRole", selected[0] == 1 ? PARENT : STUDENT);
                dialog.dismiss();
                if (onChosen != null) onChosen.run();
            });
        });
        dialog.show();
    }
}
