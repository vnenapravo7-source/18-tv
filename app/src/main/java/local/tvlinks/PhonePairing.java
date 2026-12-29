package local.tvlinks;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

final class PhonePairing implements AutoCloseable {
    private static final int PORT = 8765;
    private static final int MAX_BODY = 13000;

    final String address;
    final String pin = String.format(Locale.ROOT, "%08d", new SecureRandom().nextInt(100_000_000));
    private final String authority;
    private final ServerSocket server;
    private final Consumer<String> onLink;
    private int wrongPins;

    PhonePairing(Inet4Address ip, Consumer<String> onLink) throws IOException {
        this.onLink = onLink;
        server = new ServerSocket(PORT, 8, ip);
        authority = ip.getHostAddress() + ":" + PORT;
        address = "http://" + authority + "/";
    }

    void start() {
        new Thread(this::receive, "phone-pairing").start();
    }

    @Override public void close() {
        try {
            server.close();
        } catch (IOException ignored) {
            // The socket may already be closed after accepting a link.
        }
    }

    private void receive() {
        while (!server.isClosed()) {
            String link;
            try (Socket client = server.accept()) {
                client.setSoTimeout(1800);
                link = serve(client);
            } catch (IOException ignored) {
                continue;
            }
            if (link != null) {
                close();
                onLink.accept(link);
                return;
            }
        }
    }

    private String serve(Socket client) throws IOException {
        BufferedInputStream in = new BufferedInputStream(client.getInputStream());
        String request = readLine(in);
        Map<String, String> headers = new HashMap<>();
        for (int count = 0; ; count++) {
            String header = readLine(in);
            if (header.isEmpty()) break;
            int colon = header.indexOf(':');
            if (count >= 40 || colon < 1) return null;
            headers.put(header.substring(0, colon).toLowerCase(Locale.ROOT),
                    header.substring(colon + 1).trim());
        }
        String origin = headers.get("origin");
        if (!authority.equals(headers.get("host"))
                || (origin != null && !address.equals(origin + "/"))
                || headers.containsKey("transfer-encoding")) {
            reply(client, "403 Forbidden", "Откройте адрес с экрана телевизора.", false);
            return null;
        }
        if (request.startsWith("GET / HTTP/")) {
            reply(client, "200 OK", "", true);
            return null;
        }
        if (!request.startsWith("POST /send HTTP/")) {
            reply(client, "404 Not Found", "Страница не найдена.", false);
            return null;
        }
        if (wrongPins >= 15) {
            reply(client, "429 Too Many Requests", "Закройте подключение на ТВ и откройте его снова.", false);
            return null;
        }

        int length;
        try {
            length = Integer.parseInt(headers.getOrDefault("content-length", "-1"));
        } catch (NumberFormatException ignored) {
            length = -1;
        }
        String type = headers.getOrDefault("content-type", "");
        if (length < 0 || length > MAX_BODY || !type.equals("application/x-www-form-urlencoded")) {
            reply(client, "400 Bad Request", "Не удалось прочитать ссылку.", true);
            return null;
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream(length);
        for (int i = 0; i < length; i++) {
            int next = in.read();
            if (next < 0) return null;
            body.write(next);
        }
        Map<String, String> form = new HashMap<>();
        try {
            for (String field : new String(body.toByteArray(), StandardCharsets.US_ASCII).split("&")) {
                int equals = field.indexOf('=');
                if (equals > 0) {
                    form.put(field.substring(0, equals),
                            URLDecoder.decode(field.substring(equals + 1), "UTF-8"));
                }
            }
        } catch (IllegalArgumentException ignored) {
            reply(client, "400 Bad Request", "Не удалось прочитать ссылку.", true);
            return null;
        }
        if (!pin.equals(form.get("pin"))) {
            wrongPins++;
            reply(client, "403 Forbidden", "Проверьте код с экрана телевизора.", true);
            return null;
        }
        String link = SiteLinks.accepted(form.get("url"));
        if (link == null) {
            reply(client, "400 Bad Request", "Вставьте HTTPS-ссылку на один из двух сайтов.", true);
            return null;
        }
        reply(client, "200 OK", "Ссылка отправлена. Продолжайте на телевизоре.", false);
        return link;
    }

    private static String readLine(BufferedInputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        while (line.length() < 2048) {
            int next = in.read();
            if (next < 0) throw new IOException("Incomplete HTTP request");
            if (next == '\n') return line.toString();
            if (next != '\r') line.append((char) next);
        }
        throw new IOException("HTTP line too long");
    }

    private static void reply(Socket client, String status, String message, boolean showForm)
            throws IOException {
        String form = showForm ? """
                <form action="/send" method="post">
                  <label>Код с экрана ТВ<input name="pin" inputmode="numeric" pattern="[0-9]{8}" maxlength="8" autocomplete="off" required></label>
                  <label>Ссылка<input name="url" type="url" placeholder="https://…" maxlength="4096" autocomplete="off" required></label>
                  <button>Открыть на ТВ</button>
                </form>
                """ : "";
        String notice = message.isEmpty() ? "" : "<p role=\"status\">" + message + "</p>";
        byte[] body = ("""
                <!doctype html><html lang="ru"><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>ТВ Ссылки</title>
                <style>
                  *{box-sizing:border-box}body{margin:0;padding:32px 20px;background:#101813;color:#f0f7f1;font:17px system-ui}
                  main{max-width:420px;margin:auto}h1{font-size:30px;margin:12px 0 24px}p{color:#a6f3be}
                  label{display:block;margin:18px 0}input,button{width:100%;margin-top:8px;padding:13px;border-radius:10px;font:inherit}
                  input{background:#1d2b22;color:#f0f7f1;border:1px solid #6f8777}button{background:#a6f3be;color:#102017;border:0;font-weight:700}
                </style><main><h1>ТВ Ссылки</h1>
                """ + notice + form + "</main></html>").getBytes(StandardCharsets.UTF_8);
        String headers = "HTTP/1.1 " + status + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\nConnection: close\r\n"
                + "X-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n"
                + "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; "
                + "form-action 'self'; frame-ancestors 'none'\r\n\r\n";
        client.getOutputStream().write(headers.getBytes(StandardCharsets.US_ASCII));
        client.getOutputStream().write(body);
    }
}
