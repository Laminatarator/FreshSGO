package ru.sgo.diary;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

/** Квадратный вариант виджета FreshSGO. */
public class ScheduleWidgetSquareProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        ScheduleWidgetProvider.updateWidgets(context, manager, appWidgetIds, true);
    }

    @Override
    public void onEnabled(Context context) {
        ScheduleWidgetProvider.scheduleNext(context);
    }

    @Override
    public void onDisabled(Context context) {
        ScheduleWidgetProvider.cancelIfEmpty(context);
    }
}
