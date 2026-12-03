package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;

/** Справка/первый запуск: одинаковый текст из беты и из профиля. */
public final class Help {

    private Help() {
    }

    public static void show(Activity activity) {
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("FreshSGO — бета-версия")
                .setMessage("Это бета-версия приложения: что-то может работать нестабильно.\n\n"
                        + "Если заметили ошибку — отправьте отчет: Профиль (тап по аватару) → "
                        + "«Отчет об ошибке». Отчёт уходит разработчику вместе с версией приложения "
                        + "и вашим ID.\n\n"
                        + "Добавляя школу, вводите только тип учреждения без номера — например, "
                        + "«МОУ СШ» или «МБОУ СОШ» — и выбирайте нужную школу из списка.\n\n"
                        + "Скоро в приложении появятся функции ИИ.")
                .setPositiveButton("Понятно", (d, w) -> Tutorial.maybeShow(activity))
                .setNegativeButton("Отчет об ошибке", (d, w) -> BugReport.show(activity))
                .create();
        dialog.setOnShowListener(d -> {
            try {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                        .setTextColor(ThemeManager.accent(activity));
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                        .setTextColor(ThemeManager.accent(activity));
                ThemeManager.tintView(dialog.getWindow().getDecorView());
            } catch (Exception ignored) {
            }
        });
        dialog.show();
    }
}
