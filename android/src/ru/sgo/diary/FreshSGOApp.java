package ru.sgo.diary;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.View;

/** Ставит пружинистую анимацию на все кликабельные текстовые кнопки приложения. */
public class FreshSGOApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(final Activity activity) {
                final View decor = activity.getWindow().getDecorView();
                int theme = ThemeManager.index(activity);
                Object previousTheme = decor.getTag(R.id.theme_snapshot);
                if (previousTheme instanceof Integer && ((Integer) previousTheme) != theme) {
                    decor.setTag(R.id.theme_snapshot, theme);
                    activity.recreate();
                    return;
                }
                if (previousTheme == null) {
                    decor.setTag(R.id.theme_snapshot, theme);
                }
                ThemeManager.applyDark(activity);
                if (decor.getTag(R.id.press_fx) != null) {
                    Ui.attachPressFx(decor);
                    return;
                }
                decor.setTag(R.id.press_fx, Boolean.TRUE);
                decor.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                    Ui.attachPressFx(decor);
                    ThemeManager.applyDark(activity);
                });
                Ui.attachPressFx(decor);
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
    }
}
