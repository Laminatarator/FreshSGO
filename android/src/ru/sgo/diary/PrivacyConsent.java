package ru.sgo.diary;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.security.MessageDigest;

/** Согласие с Политикой конфиденциальности при первом запуске и после её изменения. */
public final class PrivacyConsent {

    /** Версия старого согласия; нужна только для бесшовного перехода на проверку по содержимому. */
    private static final String LEGACY_VERSION = "2026-12-24-tobe-ai";
    private static final String HASH_KEY = "privacyConsentHash";
    private static final String VERSION_KEY = "privacyConsentVersion";

    private PrivacyConsent() {
    }

    public static boolean accepted(Context c) {
        String current = policyHash(c);
        String accepted = Store.get(c, HASH_KEY, "");
        if (!accepted.isEmpty()) {
            return current.equals(accepted);
        }
        // Пользователи, принявшие актуальную редакцию до появления хеша,
        // не должны увидеть окно повторно без изменения текста политики.
        if (LEGACY_VERSION.equals(Store.get(c, VERSION_KEY, ""))) {
            Store.set(c, HASH_KEY, current);
            return true;
        }
        return false;
    }

    public static void ensure(final Activity a, final Runnable onAccepted) {
        if (accepted(a)) {
            if (onAccepted != null) onAccepted.run();
            return;
        }

        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout wrapper = new FrameLayout(a);
        int outer = Ui.dp(a, 18);
        wrapper.setPadding(outer, outer, outer, outer);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(a, 0xFFFFFFFF, 24));
        int pad = Ui.dp(a, 22);
        card.setPadding(pad, pad, pad, pad);
        wrapper.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView eyebrow = Ui.text(a, "FRESHSGO · ПРИВАТНОСТЬ", 11, ThemeManager.dark(a), true);
        eyebrow.setLetterSpacing(0.06f);
        card.addView(eyebrow);

        TextView title = Ui.text(a, "Политика конфиденциальности", 22, Ui.TEXT, true);
        title.setPadding(0, Ui.dp(a, 8), 0, 0);
        card.addView(title);

        TextView body = Ui.text(a,
                "Рассказываем, какие данные использует приложение, зачем они нужны и как защищаются.\n\n"
                        + "Чтобы продолжить, подтвердите согласие с Политикой конфиденциальности.",
                14, Ui.TEXT, false);
        body.setPadding(0, Ui.dp(a, 10), 0, 0);
        body.setLineSpacing(Ui.dp(a, 3), 1f);
        card.addView(body);

        // Небольшая и намеренно малозаметная ссылка: основной акцент — на кнопке согласия.
        TextView policyLink = Ui.text(a, "Открыть политику", 12, Ui.SECONDARY, false);
        policyLink.setPaintFlags(policyLink.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        policyLink.setPadding(0, Ui.dp(a, 14), 0, 0);
        policyLink.setOnClickListener(v -> a.startActivity(
                new Intent(a, LegalActivity.class).putExtra("doc", "privacy")));
        card.addView(policyLink);

        TextView agree = Ui.text(a, "Я согласен", 16, 0xFFFFFFFF, true);
        agree.setGravity(Gravity.CENTER);
        agree.setClickable(true);
        agree.setFocusable(true);
        agree.setBackground(Ui.round(a, 0xFF137A3A, 16));
        LinearLayout.LayoutParams agreeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 54));
        agreeLp.topMargin = Ui.dp(a, 18);
        agree.setLayoutParams(agreeLp);
        agree.setOnClickListener(v -> {
            Store.set(a, HASH_KEY, policyHash(a));
            Store.set(a, VERSION_KEY, LEGACY_VERSION);
            dialog.dismiss();
            if (onAccepted != null) onAccepted.run();
        });
        card.addView(agree);

        dialog.setContentView(wrapper);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0x00000000));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.CENTER);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.55f);
        }
        dialog.show();
    }

    /** SHA-256 текущего текста политики: обновление без изменения текста не вызывает окно. */
    private static String policyHash(Context c) {
        try (InputStream in = c.getResources().openRawResource(R.raw.privacy_policy)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) {
                md.update(buffer, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return "legacy:" + LEGACY_VERSION;
        }
    }
}
