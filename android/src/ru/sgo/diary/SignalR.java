package ru.sgo.diary;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;

/** Минимальный SignalR-клиент (long polling) для очереди отчётов report-v2. */
final class SignalR {

    private static final String SEP = "\u001e";

    private final String base;
    private final String at;
    private final String cookie;
    private final String hubUrl;

    private SignalR(String base, String at, String cookie, String token) {
        this.base = base;
        this.at = at;
        this.cookie = cookie;
        this.hubUrl = base + "/signalr/queueHub?id=" + Http.enc(token) + "&at=" + Http.enc(at);
    }

    static SignalR open(String base, String at, String cookie) throws Exception {
        Map<String, String> headers = headers(base, at, cookie);
        headers.put("Content-Type", "text/plain;charset=UTF-8");
        String url = base + "/webapi/signalr/queueHub/negotiate?at=" + Http.enc(at)
                + "&negotiateVersion=1";
        String body = Http.postForm(url, "", headers);
        JSONObject o = new JSONObject(body);
        String token = o.optString("connectionToken", "");
        if (token.isEmpty()) {
            throw new Exception("Нет соединения с очередью отчётов");
        }
        SignalR hub = new SignalR(base, at, cookie, token);
        hub.handshake();
        hub.getConnectionId();
        return hub;
    }

    private void handshake() throws Exception {
        post("{\"protocol\":\"json\",\"version\":1}" + SEP);
        get(); // {};
    }

    private void getConnectionId() throws Exception {
        invoke("1", "getConnectionId", "[]");
        long deadline = System.currentTimeMillis() + 15_000L;
        while (System.currentTimeMillis() < deadline) {
            String msg = poll(10_000);
            if (msg != null && msg.contains("\"invocationId\":\"1\"")) {
                return;
            }
        }
        throw new Exception("Не удалось подключиться к очереди отчётов");
    }

    /** Запускает задачу и ждёт complete; возвращает fileId. */
    String runTask(long taskId, String queueKey) throws Exception {
        invoke("2", "startTask", "[" + taskId + ",\"" + queueKey.replace("\"", "\\\"") + "\"]");
        long deadline = System.currentTimeMillis() + 90_000L;
        while (System.currentTimeMillis() < deadline) {
            String msg = poll(30_000);
            if (msg == null || msg.isEmpty()) {
                continue;
            }
            for (String part : msg.split(SEP)) {
                if (part.trim().isEmpty()) {
                    continue;
                }
                JSONObject o = new JSONObject(part);
                int type = o.optInt("type", 0);
                if (type != 1) {
                    continue;
                }
                String target = o.optString("target", "");
                JSONArray args = o.optJSONArray("arguments");
                if ("complete".equals(target) && args != null && args.length() > 0) {
                    Object first = args.opt(0);
                    if (first instanceof JSONObject) {
                        String data = ((JSONObject) first).optString("data", "");
                        if (!data.isEmpty()) {
                            return data;
                        }
                    } else if (first != null) {
                        return String.valueOf(first);
                    }
                    throw new Exception("Сервер не вернул файл отчёта");
                }
                if ("error".equals(target)) {
                    String details = "Не удалось построить отчёт";
                    if (args != null && args.length() > 0 && args.opt(0) instanceof JSONObject) {
                        String d = ((JSONObject) args.opt(0)).optString("details", "");
                        if (!d.isEmpty()) {
                            details = d;
                        }
                    }
                    throw new Exception(details);
                }
            }
        }
        throw new Exception("Сервер не успел построить отчёт");
    }

    private void invoke(String id, String target, String argsJson) {
        final String body = "{\"type\":1,\"invocationId\":\"" + id + "\",\"target\":\""
                + target + "\",\"arguments\":" + argsJson + "}" + SEP;
        // POST в long polling держится до ответа — отправляем в фоне.
        Thread t = new Thread(() -> {
            try {
                post(body);
            } catch (Exception ignored) {
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private String poll(int timeoutMs) throws Exception {
        return get();
    }

    private String get() throws Exception {
        Map<String, String> headers = headers(base, at, cookie);
        try {
            return Http.get(hubUrl, headers);
        } catch (java.net.SocketTimeoutException e) {
            return "";
        }
    }

    private void post(String body) throws Exception {
        Map<String, String> headers = headers(base, at, cookie);
        headers.put("Content-Type", "text/plain;charset=UTF-8");
        Http.requestFull("POST", hubUrl, body, headers);
    }

    private static Map<String, String> headers(String base, String at, String cookie) {
        Map<String, String> h = Http.headers(
                "User-Agent", Http.UA_WEB,
                "Accept", "*/*",
                "Origin", base,
                "Referer", base + "/app/diary/reports",
                "at", at,
                "ver-front", "0.0.0");
        if (cookie != null && !cookie.isEmpty()) {
            h.put("Cookie", cookie);
        }
        return h;
    }
}
