package local.tvlinks;

import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public final class PairingSmoke {
    public static void main(String[] args) throws Exception {
        assert AdRules.blocks("media.trafficjunky.net", "/delivery/ad.js");
        assert AdRules.blocks("static.trafficjunky.com", "/invocation/embeddedads/production/embeddedads.es6.min.js");
        assert AdRules.blocks("rt.pornhub.com", "/_xa/ads");
        assert AdRules.blocks("ep.phncdn.com", "/prod/9.2.7/outstream-player.min.js");
        assert !AdRules.blocks("ep.phncdn.com", "/prod/9.2.7/mobile-player.min.js");
        assert AdRules.blocks("sex-studentki.live", "/front/js/vads.js");
        assert !AdRules.blocks("sex-studentki.live", "/front/js/plyr.polyfilled.js");
        assert !AdRules.blocks("ew.phncdn.com", "/preview.mp4");
        assert !AdRules.blocks("fake-trafficjunky.net", "/video.mp4");
        assert SiteLinks.accepted("https://rt.pornhub.com/view?name=video%20example") != null;
        assert SiteLinks.accepted("https://www.sex-studentki.live/пример").contains("%D0");
        assert SiteLinks.accepted("https://rt.pornhub.com.other.example/") == null;
        assert SiteLinks.accepted("https://rt.pornhub.com@other.example/") == null;
        assert SiteLinks.accepted("http://rt.pornhub.com/") == null;
        assert SiteLinks.accepted("https://rt.pornhub.com:444/") == null;

        var received = new LinkedBlockingQueue<String>();
        try (var pairing = new PhonePairing((Inet4Address) InetAddress.getByName("127.0.0.1"), received::add)) {
            pairing.start();
            assert request(pairing, null, null, null) == 200;
            assert request(pairing, pairing.pin, "https://rt.pornhub.com/", "https://other.example") == 403;
            assert request(pairing, "invalid", "https://rt.pornhub.com/", null) == 403;
            assert request(pairing, pairing.pin, "https://other.example/", null) == 400;
            assert received.isEmpty();
            String link = "https://sex-studentki.live/?example=a%2Bb%26c";
            assert request(pairing, pairing.pin, link, null) == 200;
            assert link.equals(received.poll(2, TimeUnit.SECONDS));
        }
        System.out.println("Site allowlist and phone pairing passed.");
    }

    private static int request(PhonePairing pairing, String pin, String link, String origin) throws Exception {
        var connection = (HttpURLConnection) URI.create(pairing.address + (pin == null ? "" : "send"))
                .toURL().openConnection();
        connection.setReadTimeout(3000);
        connection.setConnectTimeout(2000);
        try {
            if (origin != null) connection.setRequestProperty("Origin", origin);
            if (pin != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                String body = "pin=" + pin + "&url=" + URLEncoder.encode(link, StandardCharsets.UTF_8);
                try (var output = connection.getOutputStream()) {
                    output.write(body.getBytes(StandardCharsets.US_ASCII));
                }
            }
            int status = connection.getResponseCode();
            try (var body = status >= 400 ? connection.getErrorStream() : connection.getInputStream()) {
                String html = new String(body.readAllBytes(), StandardCharsets.UTF_8);
                assert html.contains("<h1>ТВ Ссылки</h1>");
            }
            return status;
        } finally {
            connection.disconnect();
        }
    }
}
