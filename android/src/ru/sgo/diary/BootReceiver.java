package ru.sgo.diary;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** После перезагрузки телефона снова ставим проверку раз в 20 минут. */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if ("1".equals(Store.get(context, "notifEnabled", "1"))) {
            PollReceiver.scheduleNext(context);
        }
        ScheduleWidgetProvider.updateAll(context);
    }
}
