package ru.sgo.diary;

import android.app.ProgressDialog;
import android.content.Context;

/** Простая обёртка над ProgressDialog (только для коротких операций). */
public class ProgressDialogHelper {

    private final Context context;
    private final String message;
    private ProgressDialog dialog;

    public ProgressDialogHelper(Context context, String message) {
        this.context = context;
        this.message = message;
    }

    public void show() {
        try {
            dialog = ThemeManager.isDark(context)
                    ? new ProgressDialog(context, android.R.style.Theme_Material_Dialog_Alert)
                    : new ProgressDialog(context);
            dialog.setMessage(message);
            dialog.setCancelable(false);
            dialog.show();
            if (ThemeManager.isDark(context) && dialog.getWindow() != null) {
                ThemeManager.tintView(dialog.getWindow().getDecorView());
            }
        } catch (Exception ignored) {
        }
    }

    public void dismiss() {
        try {
            if (dialog != null && dialog.isShowing()) {
                dialog.dismiss();
            }
        } catch (Exception ignored) {
        }
        dialog = null;
    }
}
