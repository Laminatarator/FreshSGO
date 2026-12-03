package ru.sgo.diary;

import android.app.Activity;

/** Быстрый туториал при первом запуске. Показывается поверх экрана с подсветкой элементов. */
public final class Tutorial {

    private static final String FLAG = "tutorialV1";

    private Tutorial() {
    }

    public static void maybeShow(Activity activity) {
        if ("1".equals(Store.get(activity, FLAG, ""))) {
            return;
        }
        Store.set(activity, FLAG, "1");
        TutorialOverlay.show(activity);
    }

    public static void show(Activity activity) {
        TutorialOverlay.show(activity);
    }
}
