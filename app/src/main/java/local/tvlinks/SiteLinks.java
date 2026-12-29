package local.tvlinks;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

final class SiteLinks {
    static final String FIRST = "https://rt.pornhub.com/";
    static final String SECOND = "https://sex-studentki.live/";

    static String accepted(String input) {
        if (input == null || input.length() > 4096) return null;
        String link = input.trim();
        try {
            URI uri = new URI(link);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null
                    || uri.getRawUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) return null;
            host = host.toLowerCase(Locale.ROOT);
            if (isDomain(host, "pornhub.com") || isDomain(host, "sex-studentki.live")) {
                return uri.toASCIIString();
            }
        } catch (URISyntaxException ignored) {
            return null;
        }
        return null;
    }

    private static boolean isDomain(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }

    static boolean firstSite(String link) {
        String host = URI.create(link).getHost();
        return host != null && isDomain(host.toLowerCase(Locale.ROOT), "pornhub.com");
    }
}
