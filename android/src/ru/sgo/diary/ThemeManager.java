package ru.sgo.diary;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.PorterDuff;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Цветовые темы приложения (акцентные) и их применение. */
public final class ThemeManager {

    public static final String[] NAMES = {"Жёлтая", "Синяя", "Зелёная", "Фиолетовая", "Тёмная"};
    private static final int[] ACCENT = {0xFFFFD60A, 0xFF2F80ED, 0xFF27AE60, 0xFF9B51E0, 0xFF365A86};
    private static final int[] ON_ACCENT = {0xFF1F1B0A, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFF3F7FE};
    private static final int[] LIGHT = {0xFFFFF7DA, 0xFFE8F1FF, 0xFFE6F6EE, 0xFFF3E9FF, 0xFF1D2939};
    private static final int[] DARK = {0xFFE0B000, 0xFF1C64C4, 0xFF1E8449, 0xFF7B3FBF, 0xFFA9C6F5};
    private static final int[] BG = {0xFFFFF9E8, 0xFFF4F9FF, 0xFFF2FBF6, 0xFFFAF4FF, 0xFF0D131B};
    private static final int[] SWATCH = {0xFFFFD60A, 0xFF2F80ED, 0xFF27AE60, 0xFF9B51E0, 0xFF1F3148};

    public static final int GREEN = 0xFF00E676;
    public static final int RED = 0xFFFF1744;

    private ThemeManager() {
    }

    public static int index(Context c) {
        if (!Store.sp(c).contains("theme") || !"1".equals(Store.get(c, "themeMigrated", ""))) {
            Store.setInt(c, "theme", 1);
            Store.set(c, "themeMigrated", "1");
        }
        int i = Store.getInt(c, "theme", 1);
        return i < 0 || i >= NAMES.length ? 1 : i;
    }

    /** Отдельная тёмная тема — последняя в списке. */
    public static boolean isDark(Context c) {
        return index(c) == NAMES.length - 1;
    }

    /** Цвет кружка-переключателя темы (для тёмной темы — тёмный образец). */
    public static int swatch(int index) {
        return SWATCH[Math.max(0, Math.min(SWATCH.length - 1, index))];
    }

    public static int cardColor(Context c) {
        return isDark(c) ? 0xFF171E29 : 0xFFFFFFFF;
    }

    public static int dividerColor(Context c) {
        return isDark(c) ? 0xFF2B394B : 0xFFE4DCC6;
    }

    public static int fieldBackgroundColor(Context c) {
        return isDark(c) ? 0xFF101823 : 0xFFFFFDF4;
    }

    public static int fieldBorderColor(Context c) {
        return isDark(c) ? 0xFF3A4D64 : 0xFFE4DCC6;
    }

    public static void set(Context c, int i) {
        Store.setInt(c, "theme", Math.max(0, Math.min(NAMES.length - 1, i)));
        ScheduleWidgetProvider.updateAll(c);
    }

    public static int accent(Context c) {
        return ACCENT[index(c)];
    }

    public static int onAccent(Context c) {
        return ON_ACCENT[index(c)];
    }

    public static int dark(Context c) {
        return DARK[index(c)];
    }
    public static int light(Context c) {
        return LIGHT[index(c)];
    }

    public static int bg(Context c) {
        return BG[index(c)];
    }

    /** Максимально контрастная пара для главной кнопки: жёлтая — тёмный текст, остальные — тёмный акцент + белый. */
    public static int strongBg(Context c) {
        int i = index(c);
        return i == 0 || i == NAMES.length - 1 ? ACCENT[i] : DARK[i];
    }

    public static int strongFg(Context c) {
        int i = index(c);
        return i == 0 || i == NAMES.length - 1 ? ON_ACCENT[i] : 0xFFFFFFFF;
    }

    /** Цвета текста на виджете: в тёмной теме фон тёмный, поэтому текст светлый. */
    public static int widgetForeground(Context c) {
        return isDark(c) ? 0xFFF2F6FC : onAccent(c);
    }

    /** Применить тему ко всему экрану: статус-бар, фон, жёлтые элементы. */
    public static void applyWindow(Activity a) {
        try {
            a.getWindow().setStatusBarColor(accent(a));
            a.getWindow().setNavigationBarColor(bg(a));
        } catch (Exception ignored) {
        }
    }
    public static void apply(Activity a) {
        try {
            a.getWindow().setStatusBarColor(accent(a));
            a.getWindow().setNavigationBarColor(bg(a));
        } catch (Exception ignored) {
        }
        View content = a.findViewById(android.R.id.content);
        if (content == null) {
            return;
        }
        if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() > 0) {
            View root = ((ViewGroup) content).getChildAt(0);
            root.setBackgroundColor(bg(a));
        }
        tintTree(content, accent(a), light(a));
        if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() > 0) {
            View root = ((ViewGroup) content).getChildAt(0);
            View header = root instanceof ViewGroup && ((ViewGroup) root).getChildCount() > 0
                    ? ((ViewGroup) root).getChildAt(0) : null;
            if (header instanceof ViewGroup) {
                colorHeaderTexts((ViewGroup) header, onAccent(a));
            }
        }
        if (isDark(a)) {
            applyDark(a);
        }
    }

    /** Перекрашивает экран для тёмной темы: фон, карточки и светлый текст. */
    public static void applyDark(Activity a) {
        if (!isDark(a)) {
            return;
        }
        try {
            a.getWindow().setStatusBarColor(accent(a));
            a.getWindow().setNavigationBarColor(bg(a));
        } catch (Exception ignored) {
        }
        View content = a.findViewById(android.R.id.content);
        if (content == null) {
            return;
        }
        if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() > 0) {
            ((ViewGroup) content).getChildAt(0).setBackgroundColor(bg(a));
        }
        applyDarkTree(content);
    }

    private static void applyDarkTree(View view) {
        if (view == null) {
            return;
        }
        Context c = view.getContext();
        Drawable background = view.getBackground();
        if (background instanceof GradientDrawable) {
            try {
                android.content.res.ColorStateList colors =
                        ((GradientDrawable) background).getColor();
                if (colors != null) {
                    int original = colors.getDefaultColor();
                    if (original == 0xFFFFFDF4) {
                        view.setBackground(Ui.roundStroke(c, fieldBackgroundColor(c), 12,
                                fieldBorderColor(c)));
                    } else {
                        int mapped = adaptBackgroundColor(c, original);
                        if (mapped != original) {
                            background.setColorFilter(mapped, PorterDuff.Mode.SRC_IN);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        } else if (background instanceof ColorDrawable) {
            int original = ((ColorDrawable) background).getColor();
            int mapped = adaptBackgroundColor(c, original);
            if (mapped != original) {
                ((ColorDrawable) background).setColor(mapped);
            }
        }
        // XML-кнопки используют StateListDrawable: его нельзя перекрасить colorFilter'ом.
        // В тёмной теме заменяем такой фон на акцентную GradientDrawable-кнопку.
        if (view instanceof Button && "sgo_button".equals(view.getTag())
                && background instanceof StateListDrawable) {
            ((Button) view).setBackgroundTintList(
                    android.content.res.ColorStateList.valueOf(ACCENT[NAMES.length - 1]));
            GradientDrawable button = new GradientDrawable();
            button.setColor(ACCENT[NAMES.length - 1]);
            button.setCornerRadius(Ui.dp(c, 14));
            view.setBackground(button);
        }

        if (view instanceof EditText) {
            // В тёмной теме поля ввода должны иметь собственную подложку и рамку,
            // иначе они сливаются с карточкой входа.
            Drawable fieldDrawable = view.getBackground();
            boolean alreadyField = false;
            if (fieldDrawable instanceof GradientDrawable) {
                try {
                    android.content.res.ColorStateList fieldColors =
                            ((GradientDrawable) fieldDrawable).getColor();
                    alreadyField = fieldColors != null
                            && fieldColors.getDefaultColor() == fieldBackgroundColor(c);
                } catch (Throwable ignored) {
                }
            }
            if (!alreadyField) {
                view.setBackground(Ui.roundStroke(c, fieldBackgroundColor(c), 12,
                        fieldBorderColor(c)));
            }
        }

        if (view instanceof TextView) {
            TextView text = (TextView) view;
            int original = text.getCurrentTextColor();
            int mapped = adaptTextColor(c, original);
            if (mapped != original) {
                text.setTextColor(mapped);
            }
            if (view instanceof EditText) {
                int hint = text.getCurrentHintTextColor();
                int mappedHint = adaptTextColor(c, hint);
                if (mappedHint != hint) {
                    text.setHintTextColor(mappedHint);
                }
            }
        }
        if (view instanceof ProgressBar) {
            ((ProgressBar) view).setIndeterminateTintList(
                    android.content.res.ColorStateList.valueOf(DARK[NAMES.length - 1]));
            ((ProgressBar) view).setProgressTintList(
                    android.content.res.ColorStateList.valueOf(DARK[NAMES.length - 1]));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyDarkTree(group.getChildAt(i));
            }
        }
    }

    /** Делает тёмный текст светлым, сохраняя оттенок (red/green/link остаются различимыми). */
    public static int adaptTextColor(Context c, int color) {
        if (!isDark(c) || Color.alpha(color) == 0) {
            return color;
        }
        if (color == ON_ACCENT[NAMES.length - 1]) {
            return color; // контрастный текст на цветных кнопках и в шапке
        }
        int alpha = Color.alpha(color);
        if (color == 0xFF1F1B0A || color == 0xFF000000) {
            return (0xFFF1F4FA & 0x00FFFFFF) | (alpha << 24);
        }
        if (color == 0xFF7A7059 || color == 0xFF8A7A55) {
            return (0xFFC8D2E1 & 0x00FFFFFF) | (alpha << 24);
        }
        if (color == 0xFF5C4A00 || color == 0xFF3F3413) {
            return (0xFFD5DFEF & 0x00FFFFFF) | (alpha << 24);
        }
        if (color == 0xFFB3AA93) {
            return (0xFFD0D9E7 & 0x00FFFFFF) | (alpha << 24);
        }
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        float luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b;
        if (luminance >= 150f) {
            return color;
        }
        float factor = (232f - luminance) / (255f - luminance);
        return Color.argb(Color.alpha(color),
                Math.min(255, Math.round(r + (255 - r) * factor)),
                Math.min(255, Math.round(g + (255 - g) * factor)),
                Math.min(255, Math.round(b + (255 - b) * factor)));
    }

    /** Светлые нейтральные подложки в тёмной теме становятся тёмными карточками. */
    public static int adaptBackgroundColor(Context c, int color) {
        if (!isDark(c) || Color.alpha(color) != 255) {
            return color;
        }
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        float luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b;
        if (luminance < 150f) {
            return color;
        }
        for (int i = 0; i < NAMES.length - 1; i++) {
            if (color == BG[i]) {
                return BG[NAMES.length - 1];
            }
        }
        if (isAccentYellow(color)) {
            return ACCENT[NAMES.length - 1];
        }
        if (isLightYellow(color)) {
            return LIGHT[NAMES.length - 1];
        }
        float[] hsv = new float[3];
        Color.RGBToHSV(r, g, b, hsv);
        if (hsv[1] > 0.35f) {
            return color; // яркий акцент (жёлтый, синий, зелёный, красный) сохраняем
        }
        return 0xFF171E29;
    }

    public static int adaptBorderColor(Context c, int color) {
        if (!isDark(c) || Color.alpha(color) != 255) {
            return color;
        }
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        return hsv[2] > 0.75f && hsv[1] < 0.35f ? 0xFF2B394B : color;
    }

    private static void colorHeaderTexts(ViewGroup group, int color) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof TextView) {
                CharSequence text = ((TextView) child).getText();
                if (text != null && !text.toString().startsWith("●")
                        && child.getId() != R.id.avatar) {
                    ((TextView) child).setTextColor(color);
                }
            } else if (child instanceof ViewGroup) {
                colorHeaderTexts((ViewGroup) child, color);
            }
        }
    }

    public static void tintView(View v) {
        if (v != null) {
            tintTree(v, accent(v.getContext()), light(v.getContext()));
            if (isDark(v.getContext())) {
                applyDarkTree(v);
            }
        }
    }

    private static void tintTree(View v, int accent, int light) {
        Drawable d = v.getBackground();
        if (d instanceof GradientDrawable) {
            try {
                android.content.res.ColorStateList csl = ((GradientDrawable) d).getColor();
                int color = csl == null ? 0 : csl.getDefaultColor();
                if (isAccentYellow(color)) {
                    d.setColorFilter(accent, PorterDuff.Mode.SRC_ATOP);
                } else if (isLightYellow(color)) {
                    d.setColorFilter(light, PorterDuff.Mode.SRC_ATOP);
                }
            } catch (Throwable ignored) {
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                tintTree(g.getChildAt(i), accent, light);
            }
        }
    }

    private static boolean isAccentYellow(int c) {
        return c == 0xFFFFD60A || c == 0xFFFFC400 || c == 0xFFFFCC00 || c == 0xFFFFE066;
    }

    private static boolean isLightYellow(int c) {
        return c == 0xFFFFF7DA || c == 0xFFFFF3B0 || c == 0xFFFFED9E
                || c == 0xFFFFF6C8 || c == 0xFFFFF9E8;
    }

    /** Обновить цвет шапки (gradient-фон) и текстов на ней. */
    public static void styleHeader(Activity a, View header, TextView... texts) {
        if (header != null) {
            header.setBackgroundColor(accent(a));
        }
        int color = onAccent(a);
        for (TextView t : texts) {
            if (t != null) {
                t.setTextColor(color);
            }
        }
    }
}
