package ru.sgo.diary;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieHandler;
import java.net.HttpCookie;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Минимальный HTTP-клиент: HTTPS, куки, формы, UTF-8. */
public final class Http {

    public static final String UA_WEB =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/120.0.0.0 Mobile Safari/537.36";
    public static final String UA_APP = "NetSchool/231 CFNetwork/3896.200.41 Darwin/27.2.0";

    static {
        CookieHandler.setDefault(new CookieManager(null, CookiePolicy.ACCEPT_ALL));
    }

    private Http() {
    }

    public static class HttpError extends IOException {
        public final int status;
        public final String body;

        public HttpError(int status, String body, String url) {
            super("HTTP " + status + " " + url + " : " + body);
            this.status = status;
            this.body = body == null ? "" : body;
        }
    }

    public static Map<String, String> headers(String... pairs) {
        Map<String, String> h = new HashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            h.put(pairs[i], pairs[i + 1]);
        }
        return h;
    }

    public static class Full {
        public final int code;
        public final String body;
        public final java.util.Map<String, java.util.List<String>> headers;

        Full(int code, String body, java.util.Map<String, java.util.List<String>> headers) {
            this.code = code;
            this.body = body == null ? "" : body;
            this.headers = headers;
        }
    }

    /** Как request(), но возвращает статус и заголовки (в т.ч. Set-Cookie). */
    public static Full requestFull(String method, String url, String body,
                                   Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        final long netStart = System.currentTimeMillis();
        int netCode = 0;
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8");
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    c.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            if (body != null && ("POST".equals(method) || "PUT".equals(method))) {
                byte[] data = body.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(data.length);
                OutputStream os = c.getOutputStream();
                os.write(data);
                os.close();
            }
            int code = c.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
            String text = readAll(in);
            return new Full(code, text, c.getHeaderFields());
        } finally {
            c.disconnect();
        }
    }

    public static String get(String url, Map<String, String> headers) throws IOException {
        return request("GET", url, null, headers);
    }

    public static String postForm(String url, String body, Map<String, String> headers) throws IOException {
        return request("POST", url, body == null ? "" : body, headers);
    }

    public static String request(String method, String url, String body, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        final long netStart = System.currentTimeMillis();
        int netCode = 0;
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8");
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    c.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            if ("POST".equals(method)) {
                byte[] data = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                c.setFixedLengthStreamingMode(data.length);
                OutputStream os = c.getOutputStream();
                os.write(data);
                os.close();
            }
            int code = c.getResponseCode();
            netCode = code;
            InputStream in;
            if (code >= 200 && code < 300) {
                in = c.getInputStream();
            } else {
                in = c.getErrorStream();
            }
            String text = readAll(in);
            if (code < 200 || code >= 300) {
                throw new HttpError(code, text, url);
            }
            return text;
        } finally {
            try {
                String clean = url == null ? "" : url.split("\\?")[0];
                android.util.Log.i("FreshSGO-NET", method + " " + clean + " -> " + netCode
                        + " (" + (System.currentTimeMillis() - netStart) + "ms)");
            } catch (Exception ignored) {
            }
            c.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        in.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    public static String postJson(String url, String json, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        final long netStart = System.currentTimeMillis();
        int netCode = 0;
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8");
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    c.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            byte[] data = (json == null ? "" : json).getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            c.setFixedLengthStreamingMode(data.length);
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.close();
            int code = c.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
            String text = readAll(in);
            if (code < 200 || code >= 300) {
                throw new HttpError(code, text, url);
            }
            return text;
        } finally {
            c.disconnect();
        }
    }
    public static String postMultipart(String url, String field, String fileName, String mime,
                                       byte[] data, Map<String, String> headers) throws IOException {
        String boundary = "----FreshSGO" + System.currentTimeMillis();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        final long netStart = System.currentTimeMillis();
        int netCode = 0;
        try {
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    c.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
            String head = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + field + "\"; filename=\"" + fileName + "\"\r\n"
                    + "Content-Type: " + mime + "\r\n\r\n";
            body.write(head.getBytes("UTF-8"));
            body.write(data);
            body.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));
            byte[] payload = body.toByteArray();
            c.setFixedLengthStreamingMode(payload.length);
            java.io.OutputStream os = c.getOutputStream();
            os.write(payload);
            os.close();
            int code = c.getResponseCode();
            java.io.InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while (in != null && (n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            String text = out.toString("UTF-8");
            if (code < 200 || code >= 300) {
                throw new HttpError(code, text, url);
            }
            return text;
        } finally {
            c.disconnect();
        }
    }

    public static byte[] getBytes(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        final long netStart = System.currentTimeMillis();
        int netCode = 0;
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(25000);
            c.setInstanceFollowRedirects(true);
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    c.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            int code = c.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while (in != null && (n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            if (in != null) {
                in.close();
            }
            if (code < 200 || code >= 300) {
                throw new HttpError(code, "", url);
            }
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }
    public static String cookieHeader(String hostPart) {
        StringBuilder sb = new StringBuilder();
        try {
            java.net.CookieStore store = cookieStore();
            if (store != null) {
                for (HttpCookie c : store.getCookies()) {
                    String d = c.getDomain();
                    if (d == null || !d.contains(hostPart)) {
                        continue;
                    }
                    if (sb.length() > 0) {
                        sb.append("; ");
                    }
                    sb.append(c.getName()).append("=").append(c.getValue());
                }
            }
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }

    public static java.net.CookieStore cookieStore() {
        CookieHandler h = CookieHandler.getDefault();
        return h instanceof CookieManager ? ((CookieManager) h).getCookieStore() : null;
    }

    public static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }
}
