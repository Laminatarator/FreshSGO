package ru.sgo.diary;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Раз в 20 минут просыпается, тихо обновляет данные по сохранённому токену
 * и присылает уведомления о новых оценках и объявлениях.
 */
public class PollReceiver extends BroadcastReceiver {

    private static final String TAG = "FreshSGO";
    public static final long INTERVAL = 20L * 60L * 1000L;
    private static final String ACTION = "ru.sgo.diary.POLL";

    @Override
    public void onReceive(Context context, Intent intent) {
        scheduleNext(context);
        if (!"1".equals(Store.get(context, "notifEnabled", "1"))) {
            return;
        }
        if (Store.get(context, "token", "").isEmpty()) {
            return;
        }
        final PendingResult pending = goAsync();
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                poll(app);
                VersionCheck.checkAndNotify(app);
            } catch (Throwable t) {
                Log.w(TAG, "poll failed", t);
            } finally {
                pending.finish();
            }
        }).start();
    }

    public static void scheduleNext(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        long at = System.currentTimeMillis() + INTERVAL;
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c));
        } catch (Exception e) {
            am.set(AlarmManager.RTC_WAKEUP, at, pending(c));
        }
    }

    public static void cancel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(pending(c));
        }
    }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, PollReceiver.class);
        i.setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(c, 1, i, flags);
    }

    private static void poll(Context c) {
        String base = Store.base(c);
        long studentId = Store.getLong(c, "studentId", -1);
        if (studentId <= 0) {
            return;
        }
        String token = Store.get(c, "token", "");
        JSONArray term;
        JSONArray anns;
        try {
            try {
                term = SgoApi.currentTermAssignments(base, token, studentId);
                anns = SgoApi.announcements(base, token, studentId);
            } catch (SgoApi.SessionExpired se) {
                token = refresh(c);
                term = SgoApi.currentTermAssignments(base, token, studentId);
                anns = SgoApi.announcements(base, token, studentId);
            }
        } catch (Exception e) {
            Log.w(TAG, "poll network failed", e);
            return;
        }

        boolean first = "0".equals(Store.get(c, "pollInit", "0"));
        Set<String> seenMarks = split(Store.get(c, "seenMarks", ""));
        Set<String> seenAnn = split(Store.get(c, "seenAnn", ""));

        List<String> newMarks = new ArrayList<>();
        Set<String> keysMarks = new HashSet<>();
        for (int i = 0; i < term.length(); i++) {
            JSONObject a = term.optJSONObject(i);
            if (a == null) {
                continue;
            }
            String mark = markOf(a);
            if (mark.isEmpty()) {
                continue;
            }
            String key = a.optLong("assignmentId", 0) + "|" + mark;
            keysMarks.add(key);
            if (!first && !seenMarks.contains(key)) {
                String subject = clean(a, "subjectName");
                newMarks.add((subject.isEmpty() ? "Оценка" : subject) + ": " + mark);
            }
        }

        List<String> newAnn = new ArrayList<>();
        Set<String> keysAnn = new HashSet<>();
        for (int i = 0; i < anns.length(); i++) {
            JSONObject a = anns.optJSONObject(i);
            if (a == null) {
                continue;
            }
            long id = a.optLong("announcementId", 0);
            String title = clean(a, "title");
            String key = id > 0 ? String.valueOf(id) : "t" + (title.hashCode() & 0x7fffffff);
            keysAnn.add(key);
            if (!first && !seenAnn.contains(key) && !title.isEmpty()
                    && SchoolFilter.matches(c, a)) {
                newAnn.add(title.length() > 90 ? title.substring(0, 90) + "…" : title);
            }
        }

        List<String> newMail = new ArrayList<>();
        Set<String> keysMail = new HashSet<>();
        String rawMail = Store.get(c, "seenMail", "");
        boolean mailBaseline = rawMail.isEmpty();
        Set<String> seenMail = split(rawMail);
        try {
            long uid = Store.getLong(c, "userId", 0);
            if (uid > 0) {
                JSONObject inbox = SgoApi.mailMessages(base, token, uid, "INBOX", 1, 27);
                JSONArray items = inbox.optJSONArray("items");
                if (items != null) {
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject m = items.optJSONObject(i);
                        if (m == null) {
                            continue;
                        }
                        String key = String.valueOf(m.optLong("id", 0));
                        keysMail.add(key);
                        if (!mailBaseline && !seenMail.contains(key)) {
                            String subj = clean(m, "subject");
                            Object a = m.opt("author");
                            String author = a instanceof JSONObject ? clean((JSONObject) a, "name") : "";
                            newMail.add((subj.isEmpty() ? "Письмо" : subj)
                                    + (author.isEmpty() ? "" : " - " + author));
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "mail poll failed", e);
        }

        if (!keysMail.isEmpty()) {
            Set<String> allMail = new HashSet<>(seenMail);
            allMail.addAll(keysMail);
            Store.set(c, "seenMail", join(limit(allMail, 400)));
        }

        Store.set(c, "seenMarks", join(limit(keysMarks, 400)));
        Store.set(c, "seenAnn", join(limit(keysAnn, 300)));
        Store.set(c, "pollInit", "1");

        if (!newMarks.isEmpty()) {
            Notifier.notifyMarks(c, newMarks);
        }
        if (!newAnn.isEmpty()) {
            Notifier.notifyAnnouncements(c, newAnn);
        }
        if (!newMail.isEmpty()) {
            Notifier.notifyMails(c, newMail);
        }
    }

    private static String refresh(Context c) throws Exception {
        SgoApi.Session old = new SgoApi.Session();
        old.refreshToken = Store.get(c, "refresh", "");
        SgoApi.Session fresh = SgoApi.refresh(old);
        Store.set(c, "token", fresh.accessToken);
        Store.set(c, "refresh", fresh.refreshToken);
        Store.setLong(c, "tokenExpires", fresh.expiresAt);
        return fresh.accessToken;
    }

    private static List<String> limit(Set<String> keys, int max) {
        List<String> list = new ArrayList<>(keys);
        if (list.size() > max) {
            return list.subList(list.size() - max, list.size());
        }
        return list;
    }

    private static Set<String> split(String raw) {
        Set<String> out = new HashSet<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String part : raw.split("\n")) {
            if (!part.isEmpty()) {
                out.add(part);
            }
        }
        return out;
    }

    private static String join(List<String> keys) {
        StringBuilder sb = new StringBuilder();
        for (String k : keys) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(k);
        }
        return sb.toString();
    }

    private static String markOf(JSONObject a) {
        Object r = a.opt("result");
        if (r == null || r == JSONObject.NULL) {
            return "";
        }
        if (r instanceof Number) {
            double d = ((Number) r).doubleValue();
            if (d == Math.rint(d)) {
                return String.valueOf((int) d);
            }
            return String.valueOf(d);
        }
        String s = String.valueOf(r).trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static String clean(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL) {
            return "";
        }
        String s = String.valueOf(v);
        return "null".equalsIgnoreCase(s) ? "" : s.trim();
    }
}
