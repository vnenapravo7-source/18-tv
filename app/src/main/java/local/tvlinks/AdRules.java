package local.tvlinks;

import java.util.Locale;
import java.util.Set;

final class AdRules {
    // Advertising hosts used by the sites, cross-checked against EasyList.
    private static final Set<String> AD_HOSTS = Set.of(
            "trafficjunky.net", "aniview.com", "octo25.me", "exoclick.com", "juicyads.com");
    // Dedicated ad-loader paths identified by the AdGuard Russian filter.
    private static final Set<String> SECOND_AD_PATHS = Set.of(
            "/front/js/vads.js", "/front/js/all_a.js", "/mapsview/gomaps5.js");

    static boolean blocks(String host, String path) {
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        for (String domain : AD_HOSTS) {
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        }
        return (host.equals("sex-studentki.live") || host.endsWith(".sex-studentki.live"))
                && path != null && SECOND_AD_PATHS.contains(path);
    }
}
