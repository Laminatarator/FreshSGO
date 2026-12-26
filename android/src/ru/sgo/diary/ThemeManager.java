package ru.sgo.diary;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.PorterDuff;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Цветовые темы приложения (акцентные) и их применение. */
public final class ThemeManager {

    public static final String[] NAMES = {"Жёлтая", "Синяя", "Зелёная", "Фиолетовая"};
    private static final int[] ACCENT = {0xFFFFD60A, 0xFF2F80ED, 0xFF27AE60, 0xFF9B51E0};
    private static final int[] ON_ACCENT = {0xFF1F1B0A, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF};
    private static final int[] LIGHT = {0xFFFFF7DA, 0xFFE8F1FF, 0xFFE6F6EE, 0xFFF3E9FF};
    private static final int[] DARK = {0xFFE0B000, 0xFF1C64C4, 0xFF1E8449, 0xFF7B3FBF};
    private static final int[] BG = {0xFFFFF9E8, 0xFFF4F9FF, 0xFFF2FBF6, 0xFFFAF4FF};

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
        return i == 0 ? ACCENT[0] : DARK[i];
    }

    public static int strongFg(Context c) {
        return index(c) == 0 ? ON_ACCENT[0] : 0xFFFFFFFF;
    }

    /** Применить тему ко всему экрану: статус-бар, фон, жёлтые элементы. */
    public static void applyWindow(Activity a) {
        try {
            a.getWindow().setStatusBarColor(accent(a));
        } catch (Exception ignored) {
        }
    }
    public static void apply(Activity a) {
        try {
            a.getWindow().setStatusBarColor(accent(a));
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
