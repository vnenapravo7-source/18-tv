package local.tvlinks;

import java.util.Locale;
import java.util.Set;

final class AdRules {
    // Advertising hosts used by the sites, cross-checked against EasyList.
    private static final Set<String> AD_HOSTS = Set.of(
            "trafficjunky.net", "trafficjunky.com", "aniview.com", "octo25.me", "exoclick.com", "exosrv.com",
            "juicyads.com", "bebi.com", "video.videonow.ru");
    // Dedicated ad-loader paths identified by the AdGuard Russian filter.
    private static final Set<String> SECOND_AD_PATHS = Set.of(
            "/front/js/vads.js", "/front/js/all_a.js", "/mapsview/gomaps5.js");

    static boolean blocks(String host, String path) {
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        for (String domain : AD_HOSTS) {
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        }
        if (path == null) return false;
        if ((host.equals("pornhub.com") || host.endsWith(".pornhub.com"))
                && (path.equals("/_xa/ads") || path.startsWith("/_xa/ads/"))) return true;
        if (host.equals("ep.phncdn.com") && path.endsWith("/outstream-player.min.js")) return true;
        return (host.equals("sex-studentki.live") || host.endsWith(".sex-studentki.live"))
                && (SECOND_AD_PATHS.contains(path) || path.equals("/unwanted/index.php"));
    }
}
