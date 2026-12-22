package ru.sgo.diary;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Связь с сервером FreshSGO (админ-панель, регистрация установок).
 * Сертификат сервера закреплён по SHA-256 — подмена сервера не пройдёт.
 */
public final class AdminApi {

    public static final String BASE = "https://217.154.78.162:11022";
    /** Запасной сервер: доступен через PHP-прокси на основном домене. */
    public static final String BACKUP_BASE = "https://fedyasbirthday.ru/freshsgo/api.php?p=";
    private static final String PRIMARY_HOST = "217.154.78.162";
    private static final String BACKUP_HOST = "5.231.118.37";
    private static final String[] BASES = { BASE, BACKUP_BASE };
    private static volatile String activeBase = BASE;
    private static final String PIN =
            "B60D75942C49F57DDECE0CB287B85513B895CF90A3C0AF0C77D0A178BF4CDC44";

    private static String authToken = "";

    public static void setAuthToken(String token) {
        authToken = token == null ? "" : token;
    }

    /** Есть ли уже серверный токен (без него запросы к друзьям уйдут в 401). */
    public static boolean hasAuthToken() {
        return authToken != null && !authToken.isEmpty();
    }

    public static JSONObject claim(String sgoToken, String baseUrl, long userId) throws Exception {
        JSONObject body = new JSONObject();
        body.put("sgoToken", sgoToken);
        body.put("baseUrl", baseUrl);
        body.put("userId", userId);
        return post("/api/v1/auth/claim", body);
    }

    private AdminApi() {
    }

    public static JSONObject login(String password) throws Exception {
        JSONObject body = new JSONObject();
        body.put("password", password);
        return post("/api/v1/admin/login", body);
    }

    public static void bugReport(String text, long userId, String version) throws Exception {
        bugReport(text, userId, version, "");
    }

    public static void bugReport(String text, long userId, String version, String log) throws Exception {
        JSONObject body = new JSONObject();
        body.put("text", text);
        body.put("userId", userId);
        body.put("version", version);
        body.put("platform", "android");
        body.put("log", log == null ? "" : log);
        post("/api/v1/bug", body);
    }

    public static JSONObject versionInfo() throws Exception {
        return get("/api/v1/version");
    }

    public static JSONObject stats(String token) throws Exception {
        String old = authToken;
        try {
            setAuthToken(token);
            return get("/api/v1/admin/stats");
        } finally {
            setAuthToken(old);
        }
    }

    public static void register(String accountHash, long userId, String version) throws Exception {
        JSONObject body = new JSONObject();
        body.put("account", accountHash);
        body.put("userId", userId);
        body.put("version", version);
        body.put("platform", "android");
        post("/api/v1/register", body);
    }

    public static String accountHash(long userId, long orgId) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(("freshsgo|" + userId + "|" + orgId).getBytes(StandardCharsets.UTF_8));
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

    public static JSONObject profile(long userId) throws Exception {
        return get("/api/v1/profile?userId=" + userId);
    }

    public static JSONObject friends(long userId) throws Exception {
        return get("/api/v1/friends?userId=" + userId);
    }

    public static JSONObject setVisibility(long userId, String visibility) throws Exception {
        JSONObject body = new JSONObject();
        body.put("userId", userId);
        body.put("visibility", visibility);
        return post("/api/v1/profile/visibility", body);
    }

    public static JSONObject friendRequest(long from, long to) throws Exception {
        JSONObject body = new JSONObject();
        body.put("from", from);
        body.put("to", to);
        return post("/api/v1/friends/request", body);
    }

    public static JSONObject friendAccept(long userId, long from) throws Exception {
        JSONObject body = new JSONObject();
        body.put("userId", userId);
        body.put("from", from);
        return post("/api/v1/friends/accept", body);
    }

    public static JSONObject friendRemove(long userId, long friendId) throws Exception {
        JSONObject body = new JSONObject();
        body.put("userId", userId);
        body.put("friendId", friendId);
        return post("/api/v1/friends/remove", body);
    }

    public static JSONObject syncGrades(long userId, String className, String school,
                                        JSONObject payload) throws Exception {
        JSONObject body = new JSONObject();
        body.put("userId", userId);
        body.put("className", className == null ? "" : className);
        body.put("school", school == null ? "" : school);
        body.put("payload", payload);
        return post("/api/v1/grades/snapshot", body);
    }

    public static JSONObject grades(long owner, long viewer, String className,
                                    String school) throws Exception {
        return get("/api/v1/grades?userId=" + owner + "&viewer=" + viewer
                + "&className=" + Http.enc(className == null ? "" : className)
                + "&school=" + Http.enc(school == null ? "" : school));
    }

    public static JSONObject tobeAccess(long userId) throws Exception {
        return get("/api/v1/tobe/access?userId=" + userId);
    }

    public static JSONObject tobeClaim(long userId) throws Exception {
        JSONObject body = new JSONObject();
        body.put("userId", userId);
        return post("/api/v1/tobe/access/claim", body);
    }

    public static JSONObject tobeReport(long userId, JSONObject data) throws Exception {
        JSONObject body = new JSONObject();
        body.put("userId", userId);
        body.put("data", data);
        return postLong("/api/v1/tobe/report", body);
    }

    private static JSONObject get(String path) throws Exception {
        return request("GET", path, null);
    }

    private static JSONObject post(String path, JSONObject body) throws Exception {
        return request("POST", path, body == null ? "" : body.toString());
    }

    private static JSONObject postLong(String path, JSONObject body) throws Exception {
        return request("POST", path, body == null ? "" : body.toString(), 100000);
    }

    private static JSONObject request(String method, String path, String json) throws Exception {
        return request(method, path, json, 20000);
    }

    private static JSONObject request(String method, String path, String json, int readTimeoutMs) throws Exception {
        Exception last = null;
        String first = activeBase;
        String[] order = BACKUP_BASE.equals(first) ? new String[]{BACKUP_BASE, BASE} : BASES;
        for (int attempt = 0; attempt < order.length; attempt++) {
            final String baseUrl = order[attempt];
            HttpsURLConnection c = null;
            boolean sent = false;
            try {
                android.util.Log.i("FreshSGO-ADMIN", "try " + baseUrl + " " + method + " " + path);
                c = connection(baseUrl, path);
                c.setRequestMethod(method);
                c.setConnectTimeout(4000);
                c.setReadTimeout(readTimeoutMs);
                c.setRequestProperty("Accept", "application/json");
                c.setRequestProperty("User-Agent", Http.UA_APP);
                if (authToken != null && !authToken.isEmpty()) {
                    c.setRequestProperty("Authorization", "Bearer " + authToken);
                }
                byte[] data = null;
                if ("POST".equals(method)) {
                    data = (json == null ? "" : json).getBytes(StandardCharsets.UTF_8);
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                    c.setFixedLengthStreamingMode(data.length);
                }
                c.connect();
                if (data != null) {
                    OutputStream os = c.getOutputStream();
                    os.write(data);
                    os.close();
                    sent = true;
                }
                int code = c.getResponseCode();
                sent = true;
                android.util.Log.i("FreshSGO-ADMIN", "HTTP " + code + " " + baseUrl + " " + path);
                InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
                String body = readAll(in);
                if (code == 403 || code == 409 || code == 429) {
                    activeBase = baseUrl;
                    return new JSONObject(body == null || body.isEmpty() ? "{\"ok\":false}" : body);
                }
                if (code < 200 || code >= 300) {
                    throw new IOException("HTTP " + code + ": " + body);
                }
                activeBase = baseUrl;
                if (body == null || body.trim().isEmpty()) {
                    return new JSONObject();
                }
                return new JSONObject(body);
            } catch (IOException e) {
                last = e;
                android.util.Log.w("FreshSGO-ADMIN", "FAIL " + baseUrl + " " + method + " " + path + ": " + e, e);
                boolean answered = e.getMessage() != null && e.getMessage().startsWith("HTTP ");
                boolean mayRetry = answered ? false : (!"POST".equals(method) || !sent);
                if (!mayRetry || attempt == order.length - 1) {
                    throw e;
                }
            } finally {
                if (c != null) c.disconnect();
            }
        }
        if (last != null) throw last;
        throw new IOException("no FreshSGO servers configured");
    }

    private static HttpsURLConnection connection(String baseUrl, String path) throws Exception {
        boolean viaDomain = baseUrl.startsWith("https://fedyasbirthday.ru/");
        String fullUrl = viaDomain ? baseUrl + URLEncoder.encode(path, "UTF-8") : baseUrl + path;
        HttpsURLConnection c = (HttpsURLConnection) new URL(fullUrl).openConnection();
        if (viaDomain) {
            c.setHostnameVerifier((hostname, session) -> hostname != null && hostname.equals("fedyasbirthday.ru"));
            return c;
        }
        final MessageDigest sha = MessageDigest.getInstance("SHA-256");
        final X509TrustManager tm = new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                throw new CertificateException("not a client");
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                if (chain == null || chain.length == 0) {
                    throw new CertificateException("no certificate");
                }
                try {
                    byte[] d = sha.digest(chain[0].getEncoded());
                    StringBuilder sb = new StringBuilder();
                    for (byte b : d) {
                        sb.append(String.format("%02X", b));
                    }
                    if (!PIN.equals(sb.toString())) {
                        throw new CertificateException("pinned certificate mismatch");
                    }
                } catch (CertificateException e) {
                    throw e;
                } catch (Exception e) {
                    throw new CertificateException("pin check failed");
                }
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[]{tm}, new java.security.SecureRandom());
        c.setSSLSocketFactory(ctx.getSocketFactory());
        c.setHostnameVerifier((hostname, session) -> hostname != null
                && (hostname.equals(PRIMARY_HOST) || hostname.equals(BACKUP_HOST)));
        return c;
    }

    public static boolean health() {
        try {
            JSONObject o = get("/health");
            return o.optBoolean("ok", false);
        } catch (Exception e) {
            return false;
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        in.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
