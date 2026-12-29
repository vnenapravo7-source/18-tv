package local.tvlinks;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ReleaseUpdater implements AutoCloseable {
    static final int INSTALL_ACCESS = 701;
    private static final long MAX_APK = 20 * 1024 * 1024;
    private static final int MAX_RELEASE_JSON = 512 * 1024;

    private final Activity activity;
    private final SharedPreferences preferences;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final String repository;
    private Release pendingPermission;
    private Release pendingOffer;
    private AlertDialog dialog;
    private boolean busy;
    private boolean closed;

    private record Release(String version, URI download, String digest, long bytes) {}

    ReleaseUpdater(Activity activity) {
        this.activity = activity;
        preferences = activity.getSharedPreferences("updates", Activity.MODE_PRIVATE);
        Properties config = new Properties();
        try (InputStream input = activity.getAssets().open("updates.properties")) {
            config.load(input);
        } catch (IOException ignored) {
            // Local builds can omit the release source.
        }
        String configured = config.getProperty("repository", "").trim();
        repository = configured.matches("[A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9_.-]+") ? configured : "";
    }

    void check(boolean manual) {
        if (closed || busy) return;
        if (repository.isEmpty()) {
            if (manual) message("Источник обновлений пока не настроен.");
            return;
        }
        busy = true;
        worker.execute(() -> {
            try {
                Release release = fetchLatest();
                PackageInfo installed = installedPackage(0);
                boolean newer = release != null && isNewer(release.version(), installed.versionName);
                boolean skipped = newer && release.version().equals(preferences.getString("skippedVersion", ""));
                activity.runOnUiThread(() -> {
                    busy = false;
                    if (closed || activity.isFinishing()) return;
                    if (newer && (manual || !skipped)) {
                        pendingOffer = release;
                        showPending();
                    }
                    else if (manual) message("Установлена актуальная версия.");
                });
            } catch (Exception ignored) {
                activity.runOnUiThread(() -> {
                    busy = false;
                    if (manual && !closed) message("Не удалось проверить обновления.");
                });
            }
        });
    }

    void showPending() {
        if (closed || pendingOffer == null || !activity.hasWindowFocus()) return;
        Release release = pendingOffer;
        pendingOffer = null;
        showRelease(release);
    }

    private Release fetchLatest() throws IOException, JSONException {
        URI endpoint = URI.create("https://api.github.com/repos/" + repository + "/releases/latest");
        HttpURLConnection connection = connect(endpoint, "application/vnd.github+json");
        try {
            int status = connection.getResponseCode();
            if (status == 404) return null;
            if (status != 200) throw new IOException("GitHub release status " + status);
            JSONObject response;
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                copy(input, bytes, MAX_RELEASE_JSON);
                response = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            }
            String tag = response.getString("tag_name");
            String version = tag.startsWith("v") ? tag.substring(1) : tag;
            if (!version.matches("[0-9]{1,6}(\\.[0-9]{1,6}){1,2}")) return null;
            JSONArray assets = response.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                String name = "18-TV-" + version + ".apk";
                if (!name.equals(asset.optString("name"))) continue;
                long size = asset.optLong("size");
                String digest = asset.optString("digest");
                String expected = "https://github.com/" + repository + "/releases/download/" + tag + "/" + name;
                if (size <= 0 || size > MAX_APK || !digest.matches("sha256:[0-9a-f]{64}")
                        || !expected.equals(asset.optString("browser_download_url"))) return null;
                return new Release(version, URI.create(expected), digest.substring(7), size);
            }
            return null;
        } finally {
            connection.disconnect();
        }
    }

    private void showRelease(Release release) {
        if (dialog != null && dialog.isShowing()) return;
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Доступна версия " + release.version())
                .setMessage("Приложение скачает обновление. Для установки Android запросит подтверждение.")
                .setPositiveButton("Обновить", (ignored, which) -> requestInstall(release))
                .setNegativeButton("Позже", null)
                .setNeutralButton("Пропустить", (ignored, which) ->
                        preferences.edit().putString("skippedVersion", release.version()).apply())
                .show();
    }

    private void requestInstall(Release release) {
        if (activity.getPackageManager().canRequestPackageInstalls()) {
            downloadAndInstall(release);
            return;
        }
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Разрешение на обновление")
                .setMessage("В настройках Android разрешите установку приложений из «" + activity.getString(R.string.app_name) + "».")
                .setPositiveButton("Открыть настройки", (ignored, which) -> {
                    pendingPermission = release;
                    try {
                        Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName()));
                        activity.startActivityForResult(settings, INSTALL_ACCESS);
                    } catch (RuntimeException unavailable) {
                        pendingPermission = null;
                        message("На телевизоре не открылись настройки установки.");
                    }
                })
                .setNegativeButton("Позже", null)
                .show();
    }

    void permissionReturned() {
        Release release = pendingPermission;
        pendingPermission = null;
        if (release != null && activity.getPackageManager().canRequestPackageInstalls()) downloadAndInstall(release);
    }

    private void downloadAndInstall(Release release) {
        if (busy || closed) return;
        busy = true;
        dialog = new AlertDialog.Builder(activity).setTitle("Скачивание обновления")
                .setMessage("Версия " + release.version())
                .setCancelable(false).show();
        worker.execute(() -> {
            File apk = null;
            try {
                apk = File.createTempFile("update-", ".apk", activity.getCacheDir());
                download(release, apk);
                verifyPackage(apk);
                File ready = apk;
                activity.runOnUiThread(() -> {
                    dismiss();
                    if (closed || activity.isFinishing()) {
                        ready.delete();
                        busy = false;
                        return;
                    }
                    worker.execute(() -> {
                        try {
                            install(ready);
                        } catch (Exception ignored) {
                            activity.runOnUiThread(() -> message("Не удалось запустить установку обновления."));
                        } finally {
                            ready.delete();
                            activity.runOnUiThread(() -> busy = false);
                        }
                    });
                });
            } catch (Exception ignored) {
                if (apk != null) apk.delete();
                activity.runOnUiThread(() -> {
                    dismiss();
                    busy = false;
                    if (!closed) message("Не удалось скачать или проверить обновление.");
                });
            }
        });
    }

    private static void download(Release release, File destination) throws IOException, GeneralSecurityException {
        URI next = release.download();
        for (int i = 0; i < 4; i++) {
            String host = next.getHost();
            if (!"https".equals(next.getScheme()) || next.getRawUserInfo() != null
                    || (next.getPort() != -1 && next.getPort() != 443)
                    || !List.of("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
                    "github-releases.githubusercontent.com").contains(host)) throw new IOException("Invalid download origin");
            HttpURLConnection connection = connect(next, "application/octet-stream");
            try {
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing download redirect");
                    next = next.resolve(location);
                    continue;
                }
                if (status != 200) throw new IOException("Download status " + status);
                MessageDigest hash = MessageDigest.getInstance("SHA-256");
                try (DigestInputStream input = new DigestInputStream(connection.getInputStream(), hash);
                     OutputStream output = new FileOutputStream(destination)) {
                    if (copy(input, output, release.bytes()) != release.bytes()) throw new IOException("Incomplete APK");
                }
                if (!hex(hash.digest()).equals(release.digest())) throw new IOException("APK digest mismatch");
                return;
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many download redirects");
    }

    private void verifyPackage(File apk) throws IOException, PackageManager.NameNotFoundException {
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo installed = installedPackage(flags);
        PackageInfo candidate = activity.getPackageManager().getPackageArchiveInfo(apk.getPath(), flags);
        Signature[] expected = signatures(installed);
        if (expected == null || expected.length == 0 || candidate == null || !installed.packageName.equals(candidate.packageName)
                || versionCode(candidate) <= versionCode(installed)
                || !Arrays.equals(expected, signatures(candidate))) throw new IOException("Not a signed app upgrade");
    }

    private void install(File apk) throws IOException {
        PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams options = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        options.setAppPackageName(activity.getPackageName());
        options.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= 31) options.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int id = installer.createSession(options);
        try (PackageInstaller.Session session = installer.openSession(id);
             InputStream input = new java.io.FileInputStream(apk)) {
            try (OutputStream output = session.openWrite("base.apk", 0, apk.length())) {
                copy(input, output, apk.length());
                session.fsync(output);
            }
            Intent callback = new Intent(activity, UpdateResultReceiver.class);
            PendingIntent result = PendingIntent.getBroadcast(activity, id, callback,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(result.getIntentSender());
        } catch (IOException | RuntimeException error) {
            installer.abandonSession(id);
            throw error;
        }
    }

    private static HttpURLConnection connect(URI uri, String accept) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(10000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", accept);
        connection.setRequestProperty("User-Agent", "18-TV-Android-TV");
        return connection;
    }

    private static long copy(InputStream input, OutputStream output, long limit) throws IOException {
        long count = 0;
        byte[] buffer = new byte[16384];
        for (int read; (read = input.read(buffer)) != -1; ) {
            count += read;
            if (count > limit) throw new IOException("Response exceeded size limit");
            output.write(buffer, 0, read);
        }
        return count;
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            text.append(Character.forDigit((value & 0xff) >>> 4, 16));
            text.append(Character.forDigit(value & 15, 16));
        }
        return text.toString();
    }

    private PackageInfo installedPackage(int flags) throws PackageManager.NameNotFoundException {
        return activity.getPackageManager().getPackageInfo(activity.getPackageName(), flags);
    }

    private static Signature[] signatures(PackageInfo info) {
        if (Build.VERSION.SDK_INT < 28) return info.signatures;
        return info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
    }

    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    static boolean isNewer(String offered, String installed) {
        List<Integer> candidate = versionParts(offered);
        List<Integer> current = versionParts(installed);
        if (candidate.size() != 3 || current.size() != 3) return false;
        for (int i = 0; i < 3; i++) {
            int delta = Integer.compare(candidate.get(i), current.get(i));
            if (delta != 0) return delta > 0;
        }
        return false;
    }

    private static List<Integer> versionParts(String value) {
        if (value == null || !value.matches("[0-9]{1,6}(\\.[0-9]{1,6}){1,2}")) return List.of();
        List<Integer> result = new ArrayList<>();
        for (String part : value.split("\\.")) result.add(Integer.valueOf(part));
        while (result.size() < 3) result.add(0);
        return result;
    }

    private void message(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show();
    }

    private void dismiss() {
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
    }

    @Override public void close() {
        closed = true;
        dismiss();
        worker.shutdownNow();
    }
}
