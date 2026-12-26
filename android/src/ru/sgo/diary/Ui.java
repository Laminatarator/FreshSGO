package ru.sgo.diary;

import android.content.Context;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.animation.OvershootInterpolator;

/** Мелкие помощники для программного UI. */
public final class Ui {

    public static final int TEXT = 0xFF1F1B0A;
    public static final int SECONDARY = 0xFF7A7059;
    public static final int PRIMARY = 0xFF5C4A00;
    public static final int GREEN = 0xFF2E7D32;
    public static final int ORANGE = 0xFFEF6C00;
    public static final int RED = 0xFFC62828;
    public static final int LINK = 0xFF1565C0;

    private Ui() {
    }

    /** Диалог в теме приложения: в тёмной теме получает тёмную системную подложку. */
    public static AlertDialog.Builder alert(Activity activity) {
        return new ThemedAlertBuilder(activity);
    }

    private static final class ThemedAlertBuilder extends AlertDialog.Builder {
        private final boolean dark;

        ThemedAlertBuilder(Activity activity) {
            super(ThemeManager.isDark(activity)
                    ? new android.view.ContextThemeWrapper(activity, android.R.style.Theme_Material_Dialog_Alert)
                    : activity);
            dark = ThemeManager.isDark(activity);
        }

        @Override
        public AlertDialog show() {
            AlertDialog dialog = super.show();
            if (dark && dialog.getWindow() != null) {
                ThemeManager.tintView(dialog.getWindow().getDecorView());
            }
            return dialog;
        }

        @Override
        public AlertDialog create() {
            AlertDialog dialog = super.create();
            if (dark && dialog.getWindow() != null) {
                final View decor = dialog.getWindow().getDecorView();
                decor.post(() -> ThemeManager.tintView(decor));
            }
            return dialog;
        }
    }

    /** Пружинистый отклик на нажатие для кнопок ToBe и AI-чата. */
    public static void pressFx(View v) {
        if (v == null) return;
        if (v.getTag(R.id.press_fx) == null) v.setTag(R.id.press_fx, Boolean.TRUE);
        v.setOnTouchListener((view, event) -> {
            if (!view.isEnabled()) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().cancel();
                    view.animate().scaleX(0.94f).scaleY(0.94f).rotation(-1.3f)
                            .setDuration(75).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f).rotation(0f)
                            .setDuration(240).setInterpolator(new OvershootInterpolator(3.2f)).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** Рекурсивно вешает pressFx на кнопки-TextView (кроме полей ввода). */
    public static void attachPressFx(View root) {
        if (root == null) return;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) attachPressFx(g.getChildAt(i));
        }
        if (root.isClickable() && root instanceof TextView && !(root instanceof android.widget.EditText)
                && !((TextView) root).isTextSelectable()
                && !Boolean.FALSE.equals(root.getTag(R.id.press_fx))
                && root.getTag(R.id.press_fx) == null) {
            pressFx(root);
        }
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(ThemeManager.adaptBackgroundColor(c, color));
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable avatarBg(Context c, int accent) {
        GradientDrawable d = round(c, 0xFFFFFFFF, 100);
        d.setStroke(dp(c, 2), accent);
        return d;
    }
    public static GradientDrawable roundStroke(Context c, int color, float radiusDp, int strokeColor) {
        GradientDrawable d = round(c, color, radiusDp);
        d.setStroke(dp(c, 1), ThemeManager.adaptBorderColor(c, strokeColor));
        return d;
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(ThemeManager.adaptTextColor(c, color));
        t.setLineSpacing(dp(c, ThemeManager.isDark(c) ? 3 : 2), 1f);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        } else if (ThemeManager.isDark(c)) {
            // На тёмном фоне тонкий обычный шрифт выглядит «просвечивающим».
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        return t;
    }

    public static TextView chip(Context c, String s, int bg, int fg, float sp) {
        TextView t = text(c, s, sp, fg, true);
        t.setBackground(round(c, bg, 7));
        int px = dp(c, 7);
        t.setPadding(px, dp(c, 2), px, dp(c, 2));
        return t;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        if (ThemeManager.isDark(c)) {
            l.setBackground(roundStroke(c, ThemeManager.cardColor(c), 18,
                    ThemeManager.dividerColor(c)));
        } else {
            l.setBackgroundResource(R.drawable.bg_card);
        }
        int p = dp(c, 12);
        l.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 8);
        l.setLayoutParams(lp);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return l;
    }

    public static void marginBottom(View v, Context c, float dp) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) lp).bottomMargin = dp(c, dp);
        }
    }

    public static int markColor(String mark) {
        if (mark == null) {
            return SECONDARY;
        }
        String m = mark.trim();
        if (m.startsWith("5") || m.equalsIgnoreCase("отл")) {
            return GREEN;
        }
        if (m.startsWith("4") || m.equalsIgnoreCase("хор")) {
            return 0xFF558B2F;
        }
        if (m.startsWith("3") || m.equalsIgnoreCase("удовл")) {
            return ORANGE;
        }
        if (m.startsWith("2") || m.startsWith("1") || m.equalsIgnoreCase("неуд")) {
            return RED;
        }
        return PRIMARY;
    }

    public static int markBg(String mark) {
        int c = markColor(mark);
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return Color.rgb((r + 255 * 4) / 5, (g + 255 * 4) / 5, (b + 255 * 4) / 5);
    }

    /** HTML в текст с кликабельными синими ссылками. */
    /** Тематический диалог с закруглённой карточкой и кнопками в цвет темы. */
    public static android.app.Dialog dialog(final android.app.Activity a, String title,
                                             CharSequence message, View extra,
                                             String positive, final Runnable onPositive,
                                             String negative) {
        final android.app.Dialog dialog = new android.app.Dialog(a);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        android.widget.FrameLayout wrapper = new android.widget.FrameLayout(a);
        int outer = dp(a, 18);
        wrapper.setPadding(outer, outer, outer, outer);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(a, 0xFFFFFFFF, 22));
        int pad = dp(a, 18);
        card.setPadding(pad, pad, pad, dp(a, 10));
        wrapper.addView(card, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (title != null && !title.isEmpty()) {
            card.addView(text(a, title, 18, TEXT, true));
        }
        if (message != null && message.length() > 0) {
            TextView body = text(a, message.toString(), 14, TEXT, false);
            body.setPadding(0, dp(a, 8), 0, 0);
            body.setLineSpacing(dp(a, 2), 1f);
            if (message instanceof android.text.Spanned) {
                body.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
                body.setLinkTextColor(LINK);
            }
            card.addView(body);
        }
        if (extra != null) {
            card.addView(extra);
        }

        LinearLayout buttons = new LinearLayout(a);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        buttons.setPadding(0, dp(a, 12), 0, 0);
        if (negative != null && !negative.isEmpty()) {
            TextView neg = text(a, negative, 14, SECONDARY, true);
            neg.setPadding(dp(a, 10), dp(a, 10), dp(a, 10), dp(a, 10));
            neg.setOnClickListener(v -> dialog.dismiss());
            buttons.addView(neg);
        }
        if (positive != null && !positive.isEmpty()) {
            TextView pos = text(a, positive, 14, ThemeManager.dark(a), true);
            pos.setPadding(dp(a, 12), dp(a, 10), dp(a, 4), dp(a, 10));
            pos.setOnClickListener(v -> {
                dialog.dismiss();
                if (onPositive != null) {
                    onPositive.run();
                }
            });
            buttons.addView(pos);
        }
        card.addView(buttons);

        dialog.setContentView(wrapper);
        android.view.Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(android.view.Gravity.CENTER);
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.55f);
        }
        return dialog;
    }

    public static CharSequence rich(String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        String src = html.replaceAll("(?i)<br\\s*/?>", "\n");
        CharSequence parsed;
        try {
            parsed = android.text.Html.fromHtml(src, android.text.Html.FROM_HTML_MODE_LEGACY);
        } catch (Throwable t) {
            parsed = src.replaceAll("<[^>]+>", "");
        }
        android.text.SpannableString ss = new android.text.SpannableString(parsed);
        try {
            android.text.util.Linkify.addLinks(ss, android.text.util.Linkify.WEB_URLS
                    | android.text.util.Linkify.EMAIL_ADDRESSES);
        } catch (Throwable ignored) {
        }
        android.text.style.URLSpan[] spans =
                ss.getSpans(0, ss.length(), android.text.style.URLSpan.class);
        for (android.text.style.URLSpan span : spans) {
            int s = ss.getSpanStart(span);
            int e = ss.getSpanEnd(span);
            if (s >= 0 && e > s) {
                ss.setSpan(new android.text.style.ForegroundColorSpan(LINK), s, e,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return ss;
    }

    public static void enableLinks(TextView t) {
        t.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        t.setLinkTextColor(ThemeManager.adaptTextColor(t.getContext(), LINK));
    }
    public static String stripHtml(String s) {
        if (s == null) {
            return "";
        }
        String src = s.replaceAll("(?i)<br\\s*/?>", "\n");
        String out;
        try {
            out = android.text.Html.fromHtml(src, android.text.Html.FROM_HTML_MODE_LEGACY).toString();
        } catch (Throwable t) {
            out = src.replaceAll("<[^>]+>", "");
        }
        out = out.replace('\u00A0', ' ');
        out = out.replaceAll("\\n{3,}", "\n\n");
        return out.trim();
    }
}
