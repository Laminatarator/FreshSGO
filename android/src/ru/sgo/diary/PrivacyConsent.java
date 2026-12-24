package ru.sgo.diary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.widget.Button;

/** Согласие с Политикой конфиденциальности при первом запуске. */
public final class PrivacyConsent {

    public static final String VERSION = "2026-12-24-tobe-ai";

    private PrivacyConsent() {
    }

    public static boolean accepted(Context c) {
        return VERSION.equals(Store.get(c, "privacyConsentVersion", ""));
    }

    public static void ensure(final Activity a, final Runnable onAccepted) {
        if (accepted(a)) {
            if (onAccepted != null) onAccepted.run();
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Политика конфиденциальности")
                .setMessage("Перед использованием FreshSGO ознакомьтесь с Политикой конфиденциальности. "
                        + "Нажимая «Принимаю», вы подтверждаете, что прочитали её и согласны с ней.\n\n"
                        + "Политика описывает, какие данные обрабатываются, как они защищаются и какие есть ограничения ответственности.")
                .setPositiveButton("Принимаю", (d, w) -> {
                    Store.set(a, "privacyConsentVersion", VERSION);
                    if (onAccepted != null) onAccepted.run();
                })
                .setNeutralButton("Открыть политику", (d, w) ->
                        a.startActivity(new Intent(a, LegalActivity.class).putExtra("doc", "privacy")))
                .setNegativeButton("Выйти", (d, w) -> a.finishAffinity())
                .setCancelable(false)
                .create();
        dialog.setOnShowListener(d -> {
            try {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ThemeManager.accent(a));
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(ThemeManager.accent(a));
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(ThemeManager.accent(a));
                ThemeManager.tintView(dialog.getWindow().getDecorView());
            } catch (Exception ignored) {
            }
        });
        dialog.show();
    }
}
