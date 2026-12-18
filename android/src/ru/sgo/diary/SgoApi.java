package ru.sgo.diary;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** Протокол «Сетевого города»: веб-вход -> мобильный токен -> /api/mobile. */
public final class SgoApi {

    public static final String APP_VERSION = "2.0.3";
    private static final String CLIENT_ID = "parent-mobile";
    private static final String CLIENT_SECRET = "04064338-13df-4747-8dea-69849f9ecdf0";
    private static final String IDENTITY = "https://identity.ir-tech.ru";

    private SgoApi() {
    }

    public static class Session {
        public String accessToken = "";
        public String refreshToken = "";
        public long expiresAt = 0L;

        /** Веб-сессия для официальных отчётов. */
        public String webAt = "";
        public String webRefresh = "";
        public long webExpiresAt = 0L;
        public String webCookies = "";
    }

    public static class ApiException extends Exception {
        public final int status;

        public ApiException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    public static class SessionExpired extends ApiException {
        public SessionExpired() {
            super(401, "Сессия истекла");
        }
    }

    // ─────────────── вход ───────────────

    public static List<JSONObject> searchSchools(String base, String query) throws Exception {
        String url = base + "/webapi/schools/search?name=" + Http.enc(query) + "&withAddress=true";
        String body = Http.get(url, Http.headers("User-Agent", Http.UA_WEB));
        Object v = new JSONTokener(body).nextValue();
        List<JSONObject> out = new ArrayList<>();
        JSONArray arr = v instanceof JSONArray ? (JSONArray) v : new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                out.add(o);
            }
        }
        return out;
    }

    public static Session login(String base, int schoolId, String login, String password) throws Exception {
        Http.get(base + "/login?mobile=&appVer=" + APP_VERSION,
                Http.headers("User-Agent", Http.UA_WEB,
                        "Referer", base + "/authorize/login?mobile&appVer=" + APP_VERSION));
        Http.get(base + "/webapi/logindata", Http.headers("User-Agent", Http.UA_WEB));

        String stateRaw = Http.postForm(base + "/webapi/auth/login-state", "mobile=1",
                Http.headers("User-Agent", Http.UA_WEB));
        String loginState = stateRaw.trim();
        Object stateVal = new JSONTokener(loginState).nextValue();
        if (stateVal instanceof String) {
            loginState = (String) stateVal;
        }

        String accessToken = null;
        String lastError = "Не удалось войти";
        int rolegroup = 0;
        String webRefresh = "";
        long webTtl = 900_000L;

        for (int attempt = 0; attempt < 2; attempt++) {
            JSONObject meta = new JSONObject(Http.postForm(base + "/webapi/auth/getdata", "",
                    Http.headers("User-Agent", Http.UA_WEB)));
            String salt = meta.optString("salt", "");
            String lt = meta.optString("lt", "");
            String ver = meta.optString("ver", "");
            if (salt.isEmpty()) {
                throw new ApiException(0, "Сервер не готов к входу (нет salt). Попробуйте позже.");
            }
            String pw2 = md5hex(salt + md5hexCp1251(password));
            StringBuilder form = new StringBuilder();
            form.append("loginState=").append(Http.enc(loginState))
                    .append("&loginType=1")
                    .append("&lt=").append(Http.enc(lt))
                    .append("&ver=").append(Http.enc(ver))
                    .append("&scid=").append(schoolId)
                    .append("&un=").append(Http.enc(login))
                    .append("&pw2=").append(pw2)
                    .append("&mobile=1");
            if (rolegroup > 0) {
                form.append("&rolegroup=").append(rolegroup);
            }

            String respBody;
            try {
                respBody = Http.postForm(base + "/webapi/auth/login", form.toString(),
                        Http.headers("User-Agent", Http.UA_WEB));
            } catch (Http.HttpError e) {
                String msg = e.body;
                try {
                    msg = new JSONObject(e.body).optString("message", e.body);
                } catch (Exception ignored) {
                }
                throw new ApiException(e.status, msg.isEmpty() ? "Ошибка входа" : msg);
            }

            JSONObject res = new JSONObject(respBody);
            String entry = res.optString("entryPoint", "");
            if (rolegroup == 0 && entry.contains("choose-session-role")) {
                rolegroup = pickRole(res.optJSONObject("accountInfo"));
                if (rolegroup > 0) {
                    try {
                        Http.postForm(base + "/webapi/auth/logout", "",
                                Http.headers("User-Agent", Http.UA_WEB));
                    } catch (Exception ignored) {
                    }
                    continue;
                }
            }
            accessToken = res.optString("at", "");
            String r = res.optString("refreshToken", "");
            if (!r.isEmpty()) {
                webRefresh = r;
            }
            webTtl = res.optLong("timeOut", webTtl);
            if (accessToken.isEmpty()) {
                lastError = res.optString("errorMessage",
                        res.optString("message", "Неверный логин или пароль"));
            }
            break;
        }

        if (accessToken == null || accessToken.isEmpty()) {
            throw new ApiException(401, lastError);
        }

        // Мобильная оболочка и одноразовый код
        Http.postForm(base + "/app/simple/mobile", "at=" + Http.enc(accessToken),
                Http.headers("User-Agent", Http.UA_WEB));
        String pinBody = Http.get(base + "/webapi/mysettings/mobile/pincode",
                Http.headers("User-Agent", Http.UA_WEB, "at", accessToken));
        JSONObject pin = new JSONObject(pinBody);
        String userCode = pin.optString("userCode", "");
        if (userCode.isEmpty()) {
            throw new ApiException(0, "Сервер не выдал код для мобильного входа");
        }

        Session session = exchange(userCode);
        session.webAt = accessToken;
        session.webRefresh = webRefresh;
        session.webExpiresAt = System.currentTimeMillis() + webTtl;
        session.webCookies = Http.cookieHeader("volganet");
        return session;
    }

    private static int pickRole(JSONObject accountInfo) {
        if (accountInfo == null) {
            return 0;
        }
        JSONArray roles = accountInfo.optJSONArray("userRoles");
        if (roles == null || roles.length() == 0) {
            return 0;
        }
        int fallback = 0;
        for (int i = 0; i < roles.length(); i++) {
            JSONObject item = roles.optJSONObject(i);
            if (item == null) {
                continue;
            }
            JSONObject role = item.optJSONObject("role");
            if (role == null) {
                role = item;
            }
            int id = role.optInt("id", 0);
            String name = role.optString("name", "").toLowerCase();
            if (fallback == 0) {
                fallback = id;
            }
            if (name.contains("родител") || name.contains("parent")) {
                return id;
            }
        }
        return fallback;
    }

    private static Session exchange(String userCode) throws Exception {
        StringBuilder form = new StringBuilder();
        form.append("grant_type=").append(Http.enc("urn:ietf:params:oauth:grant-type:device_code"))
                .append("&device_code=").append(Http.enc(userCode))
                .append("&client_id=").append(CLIENT_ID)
                .append("&client_secret=").append(CLIENT_SECRET)
                .append("&appVersion=").append(APP_VERSION);
        String body;
        try {
            body = Http.postForm(IDENTITY + "/connect/token", form.toString(),
                    Http.headers("User-Agent", Http.UA_APP));
        } catch (Http.HttpError e) {
            throw new ApiException(e.status, "Мобильный вход отклонён сервером (код " + e.status + ")");
        }
        return parseToken(body);
    }

    private static Session parseToken(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        Session s = new Session();
        s.accessToken = o.optString("access_token", "");
        s.refreshToken = o.optString("refresh_token", "");
        long ttl = o.optLong("expires_in", 0);
        s.expiresAt = System.currentTimeMillis() + ttl * 1000L;
        if (s.accessToken.isEmpty()) {
            throw new ApiException(401, "Сервер не вернул токен");
        }
        return s;
    }

    public static Session refresh(Session old) throws Exception {
        if (old.refreshToken == null || old.refreshToken.isEmpty()) {
            throw new SessionExpired();
        }
        StringBuilder form = new StringBuilder();
        form.append("grant_type=refresh_token")
                .append("&refresh_token=").append(Http.enc(old.refreshToken))
                .append("&client_id=").append(CLIENT_ID)
                .append("&client_secret=").append(CLIENT_SECRET)
                .append("&appVersion=").append(APP_VERSION);
        String body = Http.postForm(IDENTITY + "/connect/token", form.toString(),
                Http.headers("User-Agent", Http.UA_APP));
        Session s = parseToken(body);
        if (s.refreshToken.isEmpty()) {
            s.refreshToken = old.refreshToken;
        }
        return s;
    }

    // ─────────────── мобильное API ───────────────

    public static Object apiGet(String base, String token, String path, String... params) throws Exception {
        StringBuilder url = new StringBuilder(base).append("/api/mobile").append(path).append("?lng=ru&appVersion=").append(APP_VERSION);
        for (int i = 0; i + 1 < params.length; i += 2) {
            url.append('&').append(params[i]).append('=').append(Http.enc(params[i + 1]));
        }
        String body;
        try {
            body = Http.get(url.toString(), Http.headers(
                    "User-Agent", Http.UA_APP,
                    "Authorization", "Bearer " + token,
                    "Accept", "application/json, text/plain, */*"));
        } catch (Http.HttpError e) {
            if (e.status == 401) {
                throw new SessionExpired();
            }
            throw new ApiException(e.status, "Ошибка API (" + e.status + ")");
        }
        return new JSONTokener(body).nextValue();
    }

    public static JSONObject mailSend(String base, String token, long userId, String subject,
                                      String text, java.util.List<String> to,
                                      java.util.List<String> attachmentIds) throws Exception {
        JSONArray toArr = new JSONArray();
        for (String id : to) {
            toArr.put(id);
        }
        JSONArray files = new JSONArray();
        for (String id : attachmentIds) {
            files.put(id);
        }
        JSONObject body = new JSONObject();
        body.put("to", toArr);
        body.put("cc", new JSONArray());
        body.put("bcc", new JSONArray());
        body.put("text", text);
        body.put("subject", subject);
        body.put("notify", false);
        body.put("draft", false);
        body.put("authorId", userId);
        body.put("fileAttachmentIds", files);
        Object v = apiPost(base, token, "/mail/messages", body.toString());
        return v instanceof JSONObject ? (JSONObject) v : new JSONObject();
    }

    public static String mailUpload(String base, String token, byte[] data, String name, String mime)
            throws Exception {
        String[] paths = {"/mail/attachments", "/attachments", "/mail/files"};
        Exception last = null;
        for (String path : paths) {
            try {
                String url = base + "/api/mobile" + path + "?lng=ru&appVersion=" + APP_VERSION;
                String resp = Http.postMultipart(url, "file", name,
                        mime == null || mime.isEmpty() ? "application/octet-stream" : mime, data,
                        Http.headers("User-Agent", Http.UA_APP,
                                "Authorization", "Bearer " + token,
                                "Accept", "application/json"));
                Object v = new JSONTokener(resp).nextValue();
                String id = attachmentId(v);
                if (!id.isEmpty()) {
                    return id;
                }
                last = new ApiException(0, "Сервер не вернул id вложения");
            } catch (Exception e) {
                last = e;
            }
        }
        throw last == null ? new ApiException(0, "Не удалось загрузить файл") : last;
    }

    private static String attachmentId(Object v) {
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            for (String key : new String[]{"id", "attachmentId", "fileId", "value"}) {
                String s = o.optString(key, "");
                if (!s.isEmpty() && !"0".equals(s)) {
                    return s;
                }
            }
        } else if (v instanceof JSONArray) {
            JSONArray arr = (JSONArray) v;
            for (int i = 0; i < arr.length(); i++) {
                String s = attachmentId(arr.opt(i));
                if (!s.isEmpty()) {
                    return s;
                }
            }
        } else if (v != null && v != JSONObject.NULL) {
            return String.valueOf(v);
        }
        return "";
    }

    public static JSONArray addressBook(String base, String token, long userId, long orgId) throws Exception {
        Object v = apiGet(base, token, "/address-book",
                "userId", String.valueOf(userId), "orgId", String.valueOf(orgId));
        if (v instanceof JSONArray) {
            return (JSONArray) v;
        }
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            String[] keys = {"groups", "items", "recipients", "data", "result"};
            for (String k : keys) {
                JSONArray a = o.optJSONArray(k);
                if (a != null) {
                    return a;
                }
            }
        }
        return new JSONArray();
    }

    public static Object apiPost(String base, String token, String path, String... params) throws Exception {
        StringBuilder url = new StringBuilder(base).append("/api/mobile").append(path)
                .append("?lng=ru&appVersion=").append(APP_VERSION);
        for (int i = 0; i + 1 < params.length; i += 2) {
            url.append('&').append(params[i]).append('=').append(Http.enc(params[i + 1]));
        }
        String body;
        try {
            body = Http.postForm(url.toString(), "", Http.headers(
                    "User-Agent", Http.UA_APP,
                    "Authorization", "Bearer " + token,
                    "Accept", "application/json, text/plain, */*"));
        } catch (Http.HttpError e) {
            if (e.status == 401) {
                throw new SessionExpired();
            }
            throw new ApiException(e.status, "Ошибка API (" + e.status + ")");
        }
        if (body == null || body.trim().isEmpty()) {
            return new JSONObject();
        }
        return new JSONTokener(body).nextValue();
    }

    public static JSONObject mailMessages(String base, String token, long userId, String box,
                                          int page, int pageSize) throws Exception {
        Object v = apiGet(base, token, "/mail/messages",
                "userId", String.valueOf(userId),
                "boxType", box,
                "page", String.valueOf(page),
                "pageSize", String.valueOf(pageSize),
                "expand", "text",
                "expand", "subject",
                "expand", "author",
                "OrderInfo.Field", "Sent",
                "OrderInfo.Ascending", "false");
        return v instanceof JSONObject ? (JSONObject) v : new JSONObject();
    }

    public static int mailUnreadCount(String base, String token, long userId) throws Exception {
        Object v = apiGet(base, token, "/mail/messages/unread-count", "userId", String.valueOf(userId));
        if (v instanceof Number) {
            return ((Number) v).intValue();
        }
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            return o.optInt("count", o.optInt("unreadCount", o.optInt("value", 0)));
        }
        return 0;
    }

    public static JSONObject mailRead(String base, String token, long userId, long messageId) throws Exception {
        Object v = apiPost(base, token, "/mail/messages/" + messageId + "/read",
                "userId", String.valueOf(userId));
        return v instanceof JSONObject ? (JSONObject) v : new JSONObject();
    }
    public static byte[] photo(String base, String token, long userId) throws Exception {
        String url = base + "/api/mobile/users/photo?userId=" + userId
                + "&lng=ru&appVersion=" + APP_VERSION;
        try {
            return Http.getBytes(url, Http.headers(
                    "User-Agent", Http.UA_APP,
                    "Authorization", "Bearer " + token,
                    "Accept", "image/*,*/*"));
        } catch (Http.HttpError e) {
            if (e.status == 401) {
                throw new SessionExpired();
            }
            throw new ApiException(e.status, "Не удалось загрузить аватар: " + e.status);
        }
    }
    public static JSONArray users(String base, String token) throws Exception {
        Object v = apiGet(base, token, "/users", "v", "2");
        return v instanceof JSONArray ? (JSONArray) v : new JSONArray();
    }

    public static JSONArray education(String base, String token, long studentId) throws Exception {
        Object v = apiGet(base, token, "/education", "studentId", String.valueOf(studentId));
        return v instanceof JSONArray ? (JSONArray) v : new JSONArray();
    }

    public static JSONArray classmeetings(String base, String token, long studentId,
                                          String startDate, String endDate) throws Exception {
        Object v = apiGet(base, token, "/classmeetings",
                "studentIds", String.valueOf(studentId),
                "startDate", startDate, "endDate", endDate);
        return v instanceof JSONArray ? (JSONArray) v : new JSONArray();
    }

    public static JSONArray assignments(String base, String token, long studentId,
                                        List<Long> ids) throws Exception {
        JSONArray all = new JSONArray();
        for (int from = 0; from < ids.size(); from += 50) {
            List<String> params = new ArrayList<>();
            params.add("studentId");
            params.add(String.valueOf(studentId));
            for (int i = from; i < Math.min(ids.size(), from + 50); i++) {
                params.add("assignmentId");
                params.add(String.valueOf(ids.get(i)));
            }
            Object v = apiGet(base, token, "/assignments", params.toArray(new String[0]));
            if (v instanceof JSONArray) {
                JSONArray arr = (JSONArray) v;
                for (int i = 0; i < arr.length(); i++) {
                    all.put(arr.opt(i));
                }
            }
        }
        return all;
    }

    public static Object totals(String base, String token, long studentId, long yearId) throws Exception {
        return apiGet(base, token, "/totals",
                "studentId", String.valueOf(studentId),
                "schoolYearId", String.valueOf(yearId));
    }

    public static JSONArray attachments(String base, String token, long assignmentId) throws Exception {
        Object v = apiGet(base, token, "/attachments", "assignmentId", String.valueOf(assignmentId));
        return v instanceof JSONArray ? (JSONArray) v : new JSONArray();
    }

    public static String attachmentUrl(String base, long attachmentId) {
        return base + "/api/mobile/attachments/" + attachmentId + "?lng=ru&appVersion=" + APP_VERSION;
    }
    public static JSONArray terms(String base, String token, long studentId, long yearId) throws Exception {
        Object v = apiGet(base, token, "/terms",
                "studentId", String.valueOf(studentId),
                "schoolYearId", String.valueOf(yearId));
        return v instanceof JSONArray ? (JSONArray) v : new JSONArray();
    }
    public static JSONArray subjects(String base, String token, long studentId, long yearId) throws Exception {
        Object v = apiGet(base, token, "/subjects",
                "studentId", String.valueOf(studentId),
                "schoolYearId", String.valueOf(yearId));
        return v instanceof JSONArray ? (JSONArray) v : new JSONArray();
    }
    public static JSONArray currentTermAssignments(String base, String token, long studentId) throws Exception {
        Object v = apiGet(base, token, "/assignments/for-current-term",
                "studentId", String.valueOf(studentId),
                "withoutMarks", "false",
                "withExpiredClassAssign", "true",
                "onlyHomeWorks", "false");
        return v instanceof JSONArray ? (JSONArray) v : new JSONArray();
    }
    public static Object periodEvents(String base, String token, long studentId, int periodDays, int limit) throws Exception {
        return apiGet(base, token, "/period-events",
                "studentId", String.valueOf(studentId),
                "limit", String.valueOf(limit),
                "offset", "0",
                "PeriodDays", String.valueOf(periodDays),
                "Types", "ResultInfo");
    }
    public static JSONArray announcements(String base, String token, long studentId) throws Exception {
        Object v = apiGet(base, token, "/announcements", "studentId", String.valueOf(studentId));
        return v instanceof JSONArray ? (JSONArray) v : new JSONArray();
    }

    // ─────────────── утилиты ───────────────

    /** «Итоги по предмету»: средний балл ученика и класса, результаты, посещаемость. */
    public static JSONObject subjectPerformance(String base, String token, long studentId,
                                                long subjectId, long termId) throws Exception {
        Object v = apiGet(base, token, "/analytics/subject-performance",
                "studentId", String.valueOf(studentId),
                "subjectId", String.valueOf(subjectId),
                "termId", String.valueOf(termId));
        return v instanceof JSONObject ? (JSONObject) v : new JSONObject();
    }

    public static String md5hex(String s) {
        return md5hex(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public static String md5hexCp1251(String s) {
        Charset cs;
        try {
            cs = Charset.forName("windows-1251");
        } catch (Exception e) {
            cs = java.nio.charset.StandardCharsets.UTF_8;
        }
        return md5hex(s.getBytes(cs));
    }

    private static String md5hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
