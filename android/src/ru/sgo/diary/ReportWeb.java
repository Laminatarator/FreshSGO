package ru.sgo.diary;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/** Скачивание официальных PDF-отчётов «Сетевого города» (report-v2). */
public final class ReportWeb {

    private ReportWeb() {
    }

    public static Uri download(Context c, String slug, String title) throws Exception {
        String base = Store.base(c);
        String at = WebAuth.at(c);
        String cookie = WebAuth.cookie(c);

        JSONObject ctx = getJson(base, "/webapi/context", at, cookie);
        long userId = ctx.optLong("userId", 0);
        long yearId = ctx.optLong("schoolYearId", 0);
        String school = ctx.optString("organizationName", "");
        String dateFormat = ctx.optString("dateFormat", "dd\u0001mm\u0001yyyy\u0001.");
        long classId = resolveClassId(base, at, cookie, c);
        String className = Store.get(c, "className", "");
        String studentName = ctx.optJSONObject("user") != null
                ? ctx.optJSONObject("user").optString("name", "") : "";

        JSONArray filterIds = reportFilters(base, at, cookie, slug);

        JSONArray initial = new JSONArray();
        if (contains(filterIds, "SID") && userId > 0) {
            initial.put(filter("SID", String.valueOf(userId), studentName));
        }
        if (contains(filterIds, "PCLID") && classId > 0) {
            initial.put(filter("PCLID", String.valueOf(classId), className));
        }
        if (contains(filterIds, "PCLID_IUP")) {
            initial.put(filter("PCLID_IUP", classId + "_0", className));
        }

        Map<String, JSONObject> defaults = initFilters(base, at, cookie, slug, initial);

        JSONArray selected = new JSONArray();
        if (filterIds.length() == 0) {
            // Нет метаданных — минимальный набор.
            selected.put(filter("SID", String.valueOf(userId), studentName));
            selected.put(filter("PCLID", String.valueOf(classId), className));
        } else {
            for (int i = 0; i < filterIds.length(); i++) {
                String id = filterIds.optString(i, "");
                if (id.isEmpty()) {
                    continue;
                }
                if ("SID".equals(id)) {
                    selected.put(filter(id, String.valueOf(userId), studentName));
                } else if ("PCLID".equals(id)) {
                    selected.put(filter(id, String.valueOf(classId), className));
                } else if ("PCLID_IUP".equals(id)) {
                    selected.put(filter(id, classId + "_0", className));
                } else {
                    JSONObject d = defaults.get(id);
                    if (d == null) {
                        continue;
                    }
                    String value = d.optString("value", "");
                    String text = d.optString("text", "");
                    if (!value.isEmpty()) {
                        selected.put(filter(id, value, text));
                    }
                }
            }
        }

        JSONArray params = new JSONArray();
        params.put(param("SCHOOLYEARID", String.valueOf(yearId)));
        params.put(param("SERVERTIMEZONE", ""));
        params.put(param("FULLSCHOOLNAME", school));
        params.put(param("DATEFORMAT", dateFormat));

        JSONObject body = new JSONObject();
        body.put("selectedData", selected);
        body.put("params", params);

        JSONObject task = postJson(base, "/webapi/reports/" + slug + "/queue?output=Pdf",
                body.toString(), at, cookie);
        long taskId = task.optLong("taskId", 0);
        String queueKey = task.optString("queueKey", "report-v2");
        if (taskId <= 0) {
            throw new Exception("Сервер не создал задачу отчёта");
        }

        SignalR hub = SignalR.open(base, at, cookie);
        String fileId = hub.runTask(taskId, queueKey);

        byte[] pdf = getBytes(base, "/webapi/files/" + fileId, at, cookie);
        if (pdf.length < 4 || pdf[0] != '%' || pdf[1] != 'P' || pdf[2] != 'D' || pdf[3] != 'F') {
            throw new Exception("Сервер вернул не PDF");
        }
        return save(c, pdf, title);
    }

    private static long resolveClassId(String base, String at, String cookie, Context c) {
        long id = Store.getLong(c, "classId", 0);
        if (id > 0) {
            return id;
        }
        String name = Store.get(c, "className", "");
        try {
            String body = Http.get(base + "/webapi/classes", headers(at, cookie));
            JSONArray arr = new JSONArray(body);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && name.equalsIgnoreCase(o.optString("name", ""))) {
                    id = o.optLong("id", 0);
                    if (id > 0) {
                        Store.setLong(c, "classId", id);
                        return id;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    private static JSONArray reportFilters(String base, String at, String cookie, String slug) {
        try {
            JSONObject o = getJson(base, "/webapi/reports/" + slug, at, cookie);
            JSONObject rep = o.optJSONObject("report");
            JSONObject fp = rep == null ? null : rep.optJSONObject("filterPanel");
            JSONArray filters = fp == null ? null : fp.optJSONArray("filters");
            JSONArray out = new JSONArray();
            if (filters != null) {
                for (int i = 0; i < filters.length(); i++) {
                    JSONObject f = filters.optJSONObject(i);
                    if (f != null) {
                        out.put(f.optString("id", ""));
                    }
                }
            }
            return out;
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    /** @return filterId -> {value, text} */
    private static Map<String, JSONObject> initFilters(String base, String at, String cookie,
                                                       String slug, JSONArray selected) {
        Map<String, JSONObject> out = new LinkedHashMap<>();
        try {
            JSONObject body = new JSONObject();
            body.put("selectedData", selected);
            body.put("params", JSONObject.NULL);
            JSONArray arr = new JSONArray(postRaw(base,
                    "/webapi/reports/" + slug + "/initfilters", body.toString(), at, cookie));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject f = arr.optJSONObject(i);
                if (f == null) {
                    continue;
                }
                String id = f.optString("filterId", "");
                String value = f.optString("defaultValue", "");
                String text = "";
                JSONArray items = f.optJSONArray("items");
                if (items != null) {
                    for (int j = 0; j < items.length(); j++) {
                        JSONObject item = items.optJSONObject(j);
                        if (item == null) {
                            continue;
                        }
                        if (value.isEmpty()) {
                            value = item.optString("value", "");
                        }
                        if (String.valueOf(item.optString("value", "")).equals(value)) {
                            text = item.optString("title", "");
                            break;
                        }
                    }
                }
                if (!id.isEmpty() && !value.isEmpty()) {
                    JSONObject v = new JSONObject();
                    v.put("value", value);
                    v.put("text", text);
                    out.put(id, v);
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static JSONObject getJson(String base, String path, String at, String cookie)
            throws Exception {
        String body = Http.get(base + path, headers(at, cookie));
        return new JSONObject(body);
    }

    private static JSONObject postJson(String base, String path, String body, String at,
                                       String cookie) throws Exception {
        return new JSONObject(postRaw(base, path, body, at, cookie));
    }

    private static String postRaw(String base, String path, String body, String at,
                                  String cookie) throws Exception {
        return Http.postJson(base + path, body, headers(at, cookie));
    }

    private static Map<String, String> headers(String at, String cookie) {
        Map<String, String> h = Http.headers(
                "User-Agent", Http.UA_WEB,
                "Accept", "application/json, text/plain, */*",
                "at", at,
                "ver-front", "0.0.0");
        if (cookie != null && !cookie.isEmpty()) {
            h.put("Cookie", cookie);
        }
        return h;
    }

    private static JSONObject filter(String id, String value, String text) {
        JSONObject o = new JSONObject();
        try {
            o.put("filterId", id);
            o.put("filterValue", value);
            o.put("filterText", text == null ? "" : text);
        } catch (Exception ignored) {
        }
        return o;
    }

    private static JSONObject param(String name, String value) {
        JSONObject o = new JSONObject();
        try {
            o.put("name", name);
            if (value != null && !value.isEmpty()) {
                o.put("value", value);
            }
        } catch (Exception ignored) {
        }
        return o;
    }

    private static boolean contains(JSONArray arr, String value) {
        for (int i = 0; i < arr.length(); i++) {
            if (value.equals(arr.optString(i, ""))) {
                return true;
            }
        }
        return false;
    }

    private static byte[] getBytes(String base, String path, String at, String cookie)
            throws Exception {
        return Http.getBytes(base + path, headers(at, cookie));
    }

    private static Uri save(Context c, byte[] data, String title) throws Exception {
        String name = safe(title) + ".pdf";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
            v.put(MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/FreshSGO");
            Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) {
                throw new Exception("Не удалось создать файл");
            }
            OutputStream os = c.getContentResolver().openOutputStream(uri);
            os.write(data);
            os.close();
            return uri;
        }
        File dir = c.getExternalFilesDir("reports");
        if (dir == null) {
            dir = new File(c.getFilesDir(), "reports");
        }
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File out = new File(dir, name);
        FileOutputStream fos = new FileOutputStream(out);
        fos.write(data);
        fos.close();
        return Uri.fromFile(out);
    }

    private static String safe(String s) {
        String out = s == null ? "report" : s.trim();
        out = out.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (out.isEmpty()) {
            out = "report";
        }
        return out.length() > 80 ? out.substring(0, 80) : out;
    }
}
