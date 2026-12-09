package ru.sgo.diary;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

/** Подтверждение аккаунта на сервере и токен для друзей. */
public final class FriendAuth {

    private static final Handler UI = new Handler(Looper.getMainLooper());

    private FriendAuth() {
    }

    public static void ensure(final Context context, final Runnable after) {
        final int code = versionCode(context);
        if (Store.getLong(context, "friendClaimVersion", 0) != code) {
            // После обновления приложения переоформляем серверный токен: так сервер
            // заново получает подтверждённые СГО школу и класс (проверка «одноклассников»).
            Store.remove(context, "friendToken");
        }
        String existing = Store.get(context, "friendToken", "");
        if (!existing.isEmpty()) {
            AdminApi.setAuthToken(existing);
            if (after != null) {
                after.run();
            }
            return;
        }
        new Thread(() -> {
            String token = "";
            try {
                JSONObject res = AdminApi.claim(Store.get(context, "token", ""),
                        Store.base(context), Store.getLong(context, "userId", 0));
                if (res.optBoolean("ok", false)) {
                    token = res.optString("token", "");
                }
            } catch (Exception ignored) {
            }
            if (!token.isEmpty()) {
                Store.set(context, "friendToken", token);
                Store.setLong(context, "friendClaimVersion", code);
            }
            AdminApi.setAuthToken(token);
            if (after != null) {
                UI.post(after);
            }
        }).start();
    }

    private static int versionCode(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }
}
