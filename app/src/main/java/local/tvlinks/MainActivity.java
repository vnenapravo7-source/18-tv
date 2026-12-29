package local.tvlinks;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public final class MainActivity extends Activity {
    private static final int BACKGROUND = 0xff101813;
    private static final int PANEL = 0xff1d2b22;
    private static final int TEXT = 0xffeff8f1;
    private static final int MUTED = 0xffb7c8bc;
    private static final int ACCENT = 0xffa6f3be;

    private FrameLayout root;
    private WebView browser;
    private View video;
    private WebChromeClient.CustomViewCallback videoCallback;
    private Pointer pointer;
    private PhonePairing pairing;
    private int pairingGeneration;
    private String remoteScript;
    private String currentSite;
    private String firstPage = SiteLinks.FIRST;
    private String secondPage = SiteLinks.SECOND;
    private boolean pointerMode;
    private volatile boolean blockAds;
    private ReleaseUpdater updater;
    private boolean remoteReady;
    private int documentGeneration;
    private long lastRepeat;
    private View drawer;
    private Runnable previewTask;
    private int remoteGeneration;
    private int heldKey;
    private boolean heldAction;
    private TextView seekFeedback;
    private final Runnable hideSeekFeedback = () -> {
        if (seekFeedback != null) {
            root.removeView(seekFeedback);
            seekFeedback = null;
        }
    };
    private Bitmap secondIcon;
    private Button secondTile;
    private boolean iconLoading;
    private final Runnable expirePairing = () -> {
        stopPairing();
        showHome();
        toast("Код истёк. Откройте подключение снова.");
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xff1a3024, BACKGROUND, 0xff0a110e}));
        setContentView(root);
        try (var script = new BufferedReader(new InputStreamReader(getAssets().open("remote.js"), StandardCharsets.UTF_8))) {
            remoteScript = script.lines().collect(Collectors.joining("\n"));
        } catch (IOException ignored) {
            pointerMode = true;
        }
        pointerMode |= getPreferences(MODE_PRIVATE).getBoolean("pointer", false);
        blockAds = getPreferences(MODE_PRIVATE).getBoolean("blockAds", true);
        String last = getPreferences(MODE_PRIVATE).getString("lastSite", null);
        if (last == null || getPreferences(MODE_PRIVATE).getBoolean("showHome", false)) showHome();
        else open(last);
        updater = new ReleaseUpdater(this);
        updater.check(false);
    }

    private void showHome() {
        stopPairing();
        closeBrowser();
        root.removeAllViews();
        LinearLayout page = page();
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.icon);
        mark.setContentDescription("18+");
        LinearLayout.LayoutParams markSize = new LinearLayout.LayoutParams(dp(54), dp(54));
        markSize.rightMargin = dp(15);
        header.addView(mark, markSize);
        header.addView(label(getString(R.string.app_name), 42, TEXT, true));
        page.addView(header);
        addSpace(page, 8);
        page.addView(label("Откройте сайт или отправьте ссылку с телефона", 17, MUTED, false));
        addSpace(page, 30);

        LinearLayout sites = new LinearLayout(this);
        page.addView(sites);
        Button first = button("rt.pornhub.com", () -> open(SiteLinks.FIRST));
        Button second = button("sex-studentki.live", () -> open(SiteLinks.SECOND));
        styleSite(first, true);
        styleSite(second, false);
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, dp(91), 1);
        left.rightMargin = dp(18);
        sites.addView(first, left);
        sites.addView(second, new LinearLayout.LayoutParams(0, dp(91), 1));
        addSpace(page, 16);

        LinearLayout actions = new LinearLayout(this);
        page.addView(actions);
        Button send = button("Ссылка с телефона", this::showPairing);
        Button keyboard = button("Настройки", this::showSettings);
        addAction(actions, send);
        addAction(actions, keyboard);
        addSpace(page, 18);
        page.addView(label("На сайте удерживайте ← или → для переключения и OK для меню", 15, MUTED, false));
        for (Button control : new Button[] {first, second, send, keyboard}) control.setId(View.generateViewId());
        first.setNextFocusRightId(second.getId());
        second.setNextFocusLeftId(first.getId());
        first.setNextFocusDownId(send.getId());
        second.setNextFocusDownId(keyboard.getId());
        send.setNextFocusUpId(first.getId());
        keyboard.setNextFocusUpId(second.getId());
        send.setNextFocusRightId(keyboard.getId());
        keyboard.setNextFocusLeftId(send.getId());
        first.setFocusableInTouchMode(true);
        first.requestFocus();
    }

    private void showKeyboardHelp() {
        new AlertDialog.Builder(this).setTitle("Вход и клавиатура")
                .setMessage("Откройте сайт и выберите вход. Стрелки пульта перемещают фокус, OK выбирает элемент.\n\n"
                        + "На iPhone или Android откройте приложение Google TV → Пульт. Выберите телевизор "
                        + "и введите код с экрана при первом подключении. Затем выберите поле на сайте "
                        + "и печатайте с телефона. Телевизор и телефон должны быть в одной сети.\n\n"
                        + "Вход выполняется на странице сайта. Сайт может сохранить сессию на ТВ.")
                .setPositiveButton("Понятно", null)
                .show();
    }

    private void showSettings() {
        var preferences = getPreferences(MODE_PRIVATE);
        new AlertDialog.Builder(this).setTitle("Настройки")
                .setMultiChoiceItems(new String[] {"Показывать главную при запуске", "Использовать указатель на сайтах",
                                "Открывать версию сайтов для ПК", "Превью на выделенных карточках", "Блокировать рекламу"},
                        new boolean[] {preferences.getBoolean("showHome", false), pointerMode,
                                preferences.getBoolean("desktop", false), preferences.getBoolean("previews", true), blockAds},
                        (dialog, index, enabled) -> {
                            if (index == 0) {
                                preferences.edit().putBoolean("showHome", enabled).apply();
                            } else if (index == 2) {
                                preferences.edit().putBoolean("desktop", enabled).apply();
                                if (browser != null) {
                                    applySiteLayout(browser);
                                    browser.reload();
                                }
                            } else if (index == 3) {
                                preferences.edit().putBoolean("previews", enabled).apply();
                                if (browser != null) browser.getSettings().setMediaPlaybackRequiresUserGesture(!enabled);
                                if (!enabled) stopPreview();
                            } else if (index == 4) {
                                blockAds = enabled;
                                preferences.edit().putBoolean("blockAds", enabled).apply();
                                if (browser != null) browser.reload();
                            } else if (remoteScript != null) {
                                pointerMode = enabled;
                                preferences.edit().putBoolean("pointer", enabled).apply();
                                if (pointer != null) pointer.setVisibility(enabled ? View.VISIBLE : View.GONE);
                                webRemote(enabled ? "clear" : "prepare");
                            }
                        })
                .setNeutralButton("Обновления", (dialog, which) -> updater.check(true))
                .setNegativeButton("Клавиатура", (dialog, which) -> showKeyboardHelp())
                .setPositiveButton("Готово", null)
                .show();
    }

    private void showSiteMenu() {
        if (drawer != null || browser == null) return;
        stopPreview();
        FrameLayout overlay = new FrameLayout(this);
        drawer = overlay;
        overlay.setBackgroundColor(0x87000000);
        overlay.setOnClickListener(view -> closeDrawer());
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xff16251c);
        overlay.addView(scroll, new FrameLayout.LayoutParams(dp(325), -1, Gravity.START));
        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setPadding(dp(18), dp(18), dp(18), dp(14));
        scroll.addView(items);
        items.addView(label(currentSite.equals(SiteLinks.FIRST) ? "rt.pornhub.com" : "sex-studentki.live", 21, ACCENT, true));
        addSpace(items, 10);
        String other = SiteLinks.FIRST.equals(currentSite) ? "sex-studentki.live" : "rt.pornhub.com";
        Button swap = drawerItem(items, "Переключить на " + other,
                () -> switchSite(SiteLinks.FIRST.equals(currentSite) ? 1 : -1));
        drawerItem(items, video != null ? "Выйти из полного экрана" : "Развернуть видео", () -> {
            if (video != null) hideVideo();
            else webRemote("fullscreen");
        });
        drawerItem(items, "Управление видео", this::showPlayerControls);
        boolean first = SiteLinks.FIRST.equals(currentSite);
        if (first) {
            drawerItem(items, "Видео сайта", () -> openFirstSection("video"));
            drawerItem(items, "Категории", () -> openFirstSection("categories"));
        }
        drawerItem(items, "Главная", this::showHome);
        drawerItem(items, "Ссылка с телефона", () -> {
            showHome();
            showPairing();
        });
        drawerItem(items, "Настройки", this::showSettings);
        swap.setFocusableInTouchMode(true);
        swap.requestFocus();
        if (!remoteReady) return;

        browser.evaluateJavascript("window.__tvLinksRun('sections')", result -> {
            if (drawer != overlay || result == null || !result.startsWith("[")) return;
            try {
                JSONArray sections = new JSONArray(result);
                if (sections.length() == 0) return;
                addSpace(items, 12);
                items.addView(label("Разделы сайта", 15, MUTED, true));
                addSpace(items, 6);
                for (int i = 0; i < sections.length(); i++) {
                    int index = i;
                    String title = sections.getString(i);
                    if (first && title.matches("(?iu)категории|видео|все видео")) continue;
                    drawerItem(items, title, () -> webRemote("section:" + index));
                }
            } catch (JSONException ignored) {
                // The native controls remain available while the page is changing.
            }
        });
    }

    private void openFirstSection(String path) {
        if (browser == null) return;
        if (video != null) hideVideo();
        browser.loadUrl(SiteLinks.FIRST + path, Map.of("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.7"));
    }

    private void showPlayerControls() {
        if (browser == null) return;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(12), dp(24), dp(16));
        TextView time = label("Позиция видео", 16, TEXT, false);
        panel.addView(time);
        SeekBar timeline = new SeekBar(this);
        timeline.setContentDescription("Позиция видео");
        timeline.setProgressTintList(ColorStateList.valueOf(ACCENT));
        timeline.setThumbTintList(ColorStateList.valueOf(ACCENT));
        timeline.setFocusable(true);
        timeline.setFocusableInTouchMode(true);
        timeline.setEnabled(false);
        panel.addView(timeline, new LinearLayout.LayoutParams(-1, dp(52)));
        LinearLayout actions = new LinearLayout(this);
        panel.addView(actions);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Управление видео")
                .setView(panel).setNegativeButton("Закрыть", null).create();
        Button play = button("Пауза / Продолжить", () -> playback("media", null));
        Button fullscreen = button(video == null ? "На весь экран" : "Выйти из полного экрана", () -> {
            dialog.dismiss();
            if (video != null) hideVideo();
            else webRemote("fullscreen");
        });
        addAction(actions, play);
        addAction(actions, fullscreen);
        Button skip = button("Пропустить рекламу", () -> playback("skipAd", null));
        skip.setVisibility(View.GONE);
        panel.addView(skip, new LinearLayout.LayoutParams(-1, dp(46)));

        final long[] lastScrub = {0};
        Runnable submitSeek = () -> playback("seek:" + timeline.getProgress(), null);
        timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                lastScrub[0] = SystemClock.uptimeMillis();
                time.setText(playbackTime(progress, timeline.getMax()));
                timeline.removeCallbacks(submitSeek);
                timeline.postDelayed(submitSeek, 180);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        Runnable refresh = new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing()) return;
                playback("playback", info -> {
                    if (!dialog.isShowing() || info == null) return;
                    play.setText(info.paused() ? "Воспроизвести" : "Пауза");
                    boolean wasSkippable = skip.isShown() && skip.isEnabled();
                    skip.setVisibility(info.ad() ? View.VISIBLE : View.GONE);
                    skip.setEnabled(info.skippable());
                    if (!wasSkippable && info.skippable()) skip.requestFocus();
                    boolean seekable = info.duration() > 0;
                    if (seekable && !timeline.isEnabled()) {
                        timeline.setEnabled(true);
                        timeline.setMax(info.duration());
                        timeline.setKeyProgressIncrement(10);
                        timeline.requestFocus();
                    } else if (!seekable) {
                        timeline.setEnabled(false);
                    }
                    if (seekable && SystemClock.uptimeMillis() - lastScrub[0] >= 800) {
                        timeline.setProgress(info.position());
                        time.setText(playbackTime(info.position(), info.duration()));
                    } else if (!seekable) {
                        time.setText(info.ad() ? "Сейчас идёт реклама" : "Перемотка пока недоступна");
                    }
                });
                panel.postDelayed(this, 750);
            }
        };
        dialog.setOnDismissListener(ignored -> {
            panel.removeCallbacks(refresh);
            timeline.removeCallbacks(submitSeek);
            if (lastScrub[0] != 0 && SystemClock.uptimeMillis() - lastScrub[0] < 180) submitSeek.run();
        });
        dialog.show();
        refresh.run();
    }

    private record Playback(int position, int duration, boolean paused, boolean ad, boolean skippable) {}

    private void playback(String command, Consumer<Playback> complete) {
        if (!remoteReady || browser == null) return;
        WebView view = browser;
        int document = documentGeneration;
        view.evaluateJavascript("window.__tvLinksRun('" + command + "')", result -> {
            if (view != browser || document != documentGeneration) return;
            Playback info = null;
            if (result != null && result.startsWith("[")) {
                try {
                    JSONArray values = new JSONArray(result);
                    if ("activate".equals(values.optString(4))) {
                        View target = video == null ? view : video;
                        tap(target, (float) (values.getDouble(0) * target.getWidth() / values.getDouble(2)),
                                (float) (values.getDouble(1) * target.getHeight() / values.getDouble(3)));
                        return;
                    }
                    info = new Playback(values.getInt(0), values.getInt(1), values.getBoolean(2),
                            values.getBoolean(3), values.getBoolean(4));
                } catch (JSONException ignored) { }
            }
            if ("skipAd".equals(command) && !"true".equals(result)) toast("Кнопка пропуска пока недоступна.");
            if (complete != null) complete.accept(info);
        });
    }

    private void showSeekFeedback(Playback info) {
        if (video == null || info == null || info.duration() <= 0) return;
        if (seekFeedback == null) {
            seekFeedback = label("", 17, TEXT, true);
            seekFeedback.setBackground(rounded(0xe0212a24));
            seekFeedback.setPadding(dp(16), dp(8), dp(16), dp(8));
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            params.bottomMargin = dp(26);
            root.addView(seekFeedback, params);
        }
        seekFeedback.setText(playbackTime(info.position(), info.duration()));
        root.removeCallbacks(hideSeekFeedback);
        root.postDelayed(hideSeekFeedback, 1700);
    }

    private static String playbackTime(int position, int duration) {
        return clockTime(position) + " / " + clockTime(duration);
    }

    private static String clockTime(int seconds) {
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private Button drawerItem(LinearLayout items, String text, Runnable click) {
        Button button = button(text, () -> {
            closeDrawer();
            click.run();
        });
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setTextSize(15);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(45));
        params.bottomMargin = dp(5);
        items.addView(button, params);
        return button;
    }

    private void closeDrawer() {
        if (drawer == null) return;
        root.removeView(drawer);
        drawer = null;
        if (browser != null) browser.requestFocus();
    }

    private void switchSite(int direction) {
        String next = direction < 0 ? SiteLinks.FIRST : SiteLinks.SECOND;
        if (!next.equals(currentSite)) open(direction < 0 ? firstPage : secondPage);
    }

    private void showPairing() {
        Inet4Address ip = localAddress();
        if (ip == null) {
            toast("Подключите телевизор к домашней сети.");
            return;
        }
        int generation = ++pairingGeneration;
        try {
            pairing = new PhonePairing(ip, link -> runOnUiThread(() -> {
                if (pairing != null && pairingGeneration == generation) open(link);
            }));
        } catch (IOException ignored) {
            toast("Не удалось открыть подключение. Повторите попытку.");
            return;
        }
        root.removeAllViews();
        LinearLayout page = page();
        page.addView(label("Ссылка с телефона", 32, TEXT, true));
        addSpace(page, 20);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(row);
        LinearLayout instructions = new LinearLayout(this);
        instructions.setOrientation(LinearLayout.VERTICAL);
        row.addView(instructions, new LinearLayout.LayoutParams(0, -2, 1));
        instructions.addView(label("Подключите телефон к той же сети.\nОткройте адрес в Safari или Chrome либо наведите камеру на QR.", 17, MUTED, false));
        addSpace(instructions, 9);
        instructions.addView(label(pairing.address, 23, TEXT, true));
        addSpace(instructions, 9);
        instructions.addView(label("Код для телефона  " + pairing.pin, 23, ACCENT, true));
        addSpace(instructions, 9);
        instructions.addView(label("Вставьте ссылку и нажмите «Открыть на ТВ».\nАдрес можно сохранить в закладках телефона.", 16, MUTED, false));
        try {
            ImageView image = new ImageView(this);
            image.setImageBitmap(qr(pairing.address));
            image.setContentDescription("QR-код для открытия адреса");
            row.addView(image, new LinearLayout.LayoutParams(dp(160), dp(160)));
        } catch (WriterException ignored) {
            // The address and code remain visible if QR encoding fails.
        }
        addSpace(page, 22);
        Button cancel = button("Закрыть", this::showHome);
        page.addView(cancel, new LinearLayout.LayoutParams(dp(160), dp(48)));
        cancel.setFocusableInTouchMode(true);
        cancel.requestFocus();
        pairing.start();
        root.postDelayed(expirePairing, 5 * 60 * 1000);
    }

    private Inet4Address localAddress() {
        ConnectivityManager manager = getSystemService(ConnectivityManager.class);
        Inet4Address active = localAddress(manager, manager.getActiveNetwork());
        if (active != null) return active;
        for (Network network : manager.getAllNetworks()) {
            Inet4Address address = localAddress(manager, network);
            if (address != null) return address;
        }
        return null;
    }

    private Inet4Address localAddress(ConnectivityManager manager, Network network) {
        if (network == null) return null;
        NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
        LinkProperties properties = manager.getLinkProperties(network);
        if (capabilities == null || properties == null || !(capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) return null;
        for (LinkAddress link : properties.getLinkAddresses()) {
            if (link.getAddress() instanceof Inet4Address ipv4 && !ipv4.isLinkLocalAddress()) return ipv4;
        }
        return null;
    }

    private static Bitmap qr(String address) throws WriterException {
        BitMatrix code = new QRCodeWriter().encode(address, BarcodeFormat.QR_CODE, 240, 240);
        int width = code.getWidth();
        int[] pixels = new int[width * width];
        for (int y = 0; y < width; y++) {
            for (int x = 0; x < width; x++) pixels[y * width + x] = code.get(x, y) ? Color.BLACK : Color.WHITE;
        }
        return Bitmap.createBitmap(pixels, width, width, Bitmap.Config.ARGB_8888);
    }

    private void stopPairing() {
        root.removeCallbacks(expirePairing);
        if (pairing != null) {
            pairing.close();
            pairing = null;
        }
    }

    private void open(String link) {
        stopPairing();
        closeBrowser();
        root.removeAllViews();
        currentSite = SiteLinks.firstSite(link) ? SiteLinks.FIRST : SiteLinks.SECOND;
        getPreferences(MODE_PRIVATE).edit().putString("lastSite", currentSite).apply();
        browser = new WebView(this);
        WebSettings settings = browser.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(!getPreferences(MODE_PRIVATE).getBoolean("previews", true));
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        applySiteLayout(browser);
        CookieManager.getInstance().setAcceptCookie(true);
        browser.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (blockAds && !request.isForMainFrame()
                        && AdRules.blocks(request.getUrl().getHost(), request.getUrl().getPath())) {
                    return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                if (SiteLinks.accepted(request.getUrl().toString()) != null) return false;
                toast("Переход за пределы двух сайтов заблокирован.");
                return true;
            }

            @Override public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                if (view == browser && SiteLinks.accepted(url) != null) {
                    if (SiteLinks.firstSite(url)) firstPage = url;
                    else secondPage = url;
                    installRemote(view);
                }
            }

            @Override public void onPageStarted(WebView view, String url, Bitmap icon) {
                remoteReady = false;
                documentGeneration++;
                stopPreview();
            }

            @Override public void onPageCommitVisible(WebView view, String url) {
                if (view == browser && SiteLinks.accepted(url) != null) installRemote(view);
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) toast("Страница не загрузилась. Проверьте сеть и доступность сайта.");
            }
        });
        browser.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (video != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                video = view;
                videoCallback = callback;
                video.setContentDescription("Полный экран плеера");
                video.setFocusableInTouchMode(true);
                browser.setVisibility(View.INVISIBLE);
                root.addView(video, new FrameLayout.LayoutParams(-1, -1));
                pointer.bringToFront();
                video.requestFocus();
            }

            @Override public void onHideCustomView() {
                hideVideo();
            }
        });
        root.addView(browser, new FrameLayout.LayoutParams(-1, -1));
        pointer = new Pointer(this);
        root.addView(pointer, new FrameLayout.LayoutParams(-1, -1));
        pointer.setVisibility(pointerMode ? View.VISIBLE : View.GONE);
        browser.requestFocus();
        if (SiteLinks.firstSite(link)) {
            browser.loadUrl(link, Map.of("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.7"));
        } else {
            browser.loadUrl(link);
        }
    }

    private void applySiteLayout(WebView view) {
        boolean desktop = getPreferences(MODE_PRIVATE).getBoolean("desktop", false);
        WebSettings settings = view.getSettings();
        String chrome = WebSettings.getDefaultUserAgent(this).replaceFirst(".*?(Chrome/[^ ]+).*", "$1");
        if (!chrome.startsWith("Chrome/")) {
            settings.setUserAgentString(null);
        } else if (desktop) {
            settings.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + chrome + " Safari/537.36");
        } else {
            settings.setUserAgentString("Mozilla/5.0 (Linux; Android " + Build.VERSION.RELEASE
                    + "; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) " + chrome + " Mobile Safari/537.36");
        }
        settings.setUseWideViewPort(desktop);
        settings.setLoadWithOverviewMode(desktop);
    }

    private void hideVideo() {
        if (video == null) return;
        root.removeCallbacks(hideSeekFeedback);
        hideSeekFeedback.run();
        root.removeView(video);
        video = null;
        WebChromeClient.CustomViewCallback callback = videoCallback;
        videoCallback = null;
        browser.setVisibility(View.VISIBLE);
        browser.requestFocus();
        callback.onCustomViewHidden();
    }

    private void closeBrowser() {
        if (browser == null) return;
        closeDrawer();
        stopPreview();
        hideVideo();
        CookieManager.getInstance().flush();
        root.removeView(browser);
        root.removeView(pointer);
        browser.stopLoading();
        browser.destroy();
        browser = null;
        pointer = null;
        remoteReady = false;
    }

    private void installRemote(WebView view) {
        if (remoteScript == null) return;
        int document = documentGeneration;
        view.evaluateJavascript("window.__tvLinksRun ||= (" + remoteScript + "); !!document.body", result -> {
            if (view != browser || document != documentGeneration || !"true".equals(result)) return;
            remoteReady = true;
            view.evaluateJavascript("window.__tvLinksRun('" + (blockAds ? "adsOn" : "adsOff") + "')", null);
            if (!pointerMode && drawer == null) webRemote("prepare");
        });
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (drawer != null) {
            if (key == KeyEvent.KEYCODE_DPAD_CENTER && heldAction && heldKey == key) {
                if (event.getAction() == KeyEvent.ACTION_UP) heldAction = false;
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (event.getAction() == KeyEvent.ACTION_UP) closeDrawer();
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
        if (browser == null || keyboardVisible()
                || !(key >= KeyEvent.KEYCODE_DPAD_UP && key <= KeyEvent.KEYCODE_DPAD_CENTER
                || key == KeyEvent.KEYCODE_MENU)) return super.dispatchKeyEvent(event);

        if (key == KeyEvent.KEYCODE_MENU) {
            if (event.getAction() == KeyEvent.ACTION_UP) showSiteMenu();
            return true;
        }
        boolean holdable = key == KeyEvent.KEYCODE_DPAD_CENTER || (video == null || pointerMode)
                && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT);
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            heldKey = key;
            heldAction = false;
        }
        if (holdable && event.getAction() == KeyEvent.ACTION_DOWN
                && heldKey == key && !heldAction
                && (event.isLongPress() || event.getEventTime() - event.getDownTime() >= 500)) {
            heldAction = true;
            if (key == KeyEvent.KEYCODE_DPAD_CENTER) showSiteMenu();
            else switchSite(key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            return true;
        }
        if (holdable && event.getAction() == KeyEvent.ACTION_UP && (heldAction || event.isCanceled())) {
            return true;
        }
        if (video != null && !pointerMode) {
            if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (event.getAction() == KeyEvent.ACTION_DOWN
                        && (event.getRepeatCount() == 0 || event.getEventTime() - lastRepeat >= 260)) {
                    lastRepeat = event.getEventTime();
                    playback(key == KeyEvent.KEYCODE_DPAD_LEFT ? "rewind" : "forward", this::showSeekFeedback);
                }
            } else if (event.getAction() == KeyEvent.ACTION_UP) {
                switch (key) {
                    case KeyEvent.KEYCODE_DPAD_CENTER -> playback("media", null);
                    default -> showPlayerControls();
                }
            }
            return true;
        }
        if (!remoteReady && !pointerMode) return super.dispatchKeyEvent(event);
        if (key == KeyEvent.KEYCODE_DPAD_CENTER) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                if (pointerMode) pointer.tap();
                else webRemote("ok");
            }
        } else if ((!holdable && event.getAction() == KeyEvent.ACTION_DOWN)
                || (holdable && event.getAction() == KeyEvent.ACTION_UP)) {
            if (event.getRepeatCount() > 0 && event.getEventTime() - lastRepeat < 95) return true;
            lastRepeat = event.getEventTime();
            if (pointerMode) pointer.move(key, event.getRepeatCount());
            else webRemote(switch (key) {
                case KeyEvent.KEYCODE_DPAD_UP -> "up";
                case KeyEvent.KEYCODE_DPAD_DOWN -> "down";
                case KeyEvent.KEYCODE_DPAD_LEFT -> "left";
                default -> "right";
            });
        }
        return true;
    }

    private void webRemote(String command) {
        if (!remoteReady || browser == null) return;
        WebView view = browser;
        if (!"media".equals(command)) stopPreview();
        int generation = ++remoteGeneration;
        int document = documentGeneration;
        view.evaluateJavascript("window.__tvLinksRun('" + command + "')", result -> {
            if (view != browser || documentGeneration != document) return;
            boolean activate = "fullscreen".equals(command) || "ok".equals(command) || command.startsWith("section:");
            if (!activate && remoteGeneration != generation) return;
            if ("prepare".equals(command)) {
                if (!pointerMode && drawer == null) webRemote("initial");
                return;
            }
            if ("\"player\"".equals(result) && "ok".equals(command)) {
                showPlayerControls();
                return;
            }
            if ("\"menu\"".equals(result) && "left".equals(command)) {
                showSiteMenu();
                return;
            }
            if (result == null || !result.startsWith("[")) {
                if ("fullscreen".equals(command) && "null".equals(result)) toast("На странице нет доступного плеера.");
                return;
            }
            try {
                JSONArray point = new JSONArray(result);
                float x = (float) (point.getDouble(0) * view.getWidth() / point.getDouble(2));
                float y = (float) (point.getDouble(1) * view.getHeight() / point.getDouble(3));
                if (activate) {
                    tap(view, x, y);
                } else if (drawer == null && getPreferences(MODE_PRIVATE).getBoolean("previews", true)) {
                    previewTask = () -> {
                        if (browser != view || drawer != null || remoteGeneration != generation) return;
                        hover(view, MotionEvent.ACTION_HOVER_MOVE, x, y);
                        view.evaluateJavascript("window.__tvLinksRun('preview')", null);
                    };
                    root.postDelayed(previewTask, 380);
                }
            } catch (JSONException ignored) {
                // The focused control can disappear during navigation.
            }
        });
    }

    private void stopPreview() {
        if (previewTask == null) return;
        root.removeCallbacks(previewTask);
        previewTask = null;
        if (browser != null) {
            hover(browser, MotionEvent.ACTION_HOVER_EXIT, 0, 0);
            if (remoteReady) browser.evaluateJavascript("window.__tvLinksRun('stopPreview')", null);
        }
    }

    private static void hover(View target, int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent motion = MotionEvent.obtain(now, now, action, x, y, 0);
        motion.setSource(android.view.InputDevice.SOURCE_MOUSE);
        target.dispatchGenericMotionEvent(motion);
        motion.recycle();
    }

    private static void tap(View target, float x, float y) {
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent touch = MotionEvent.obtain(now, now, action, x, y, 0);
            touch.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            target.dispatchTouchEvent(touch);
            touch.recycle();
        }
    }

    private boolean keyboardVisible() {
        WindowInsets insets = root.getRootWindowInsets();
        return Build.VERSION.SDK_INT >= 30 && insets != null && insets.isVisible(WindowInsets.Type.ime());
    }

    @Override public void onBackPressed() {
        if (drawer != null) closeDrawer();
        else if (pairing != null) showHome();
        else if (video != null) hideVideo();
        else if (browser != null && browser.canGoBack()) browser.goBack();
        else if (browser != null) showHome();
        else super.onBackPressed();
    }

    @Override protected void onPause() {
        if (pairing != null) showHome();
        if (browser != null) {
            browser.onPause();
            CookieManager.getInstance().flush();
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (browser != null) browser.onResume();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && updater != null) updater.showPending();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ReleaseUpdater.INSTALL_ACCESS && updater != null) updater.permissionReturned();
    }

    @Override protected void onDestroy() {
        if (updater != null) updater.close();
        stopPairing();
        closeBrowser();
        super.onDestroy();
    }

    private LinearLayout page() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(42), dp(16), dp(42), dp(16));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        root.addView(page, params);
        return page;
    }

    private TextView label(String content, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(content);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private Button button(String text, Runnable click) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setTextSize(17);
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setFocusable(true);
        int[][] states = {{android.R.attr.state_focused}, {}};
        button.setTextColor(new ColorStateList(states, new int[] {BACKGROUND, TEXT}));
        StateListDrawable background = new StateListDrawable();
        background.addState(states[0], rounded(ACCENT));
        background.addState(states[1], rounded(PANEL));
        button.setBackground(background);
        button.setOnClickListener(view -> click.run());
        return button;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(12));
        return shape;
    }

    private void styleSite(Button button, boolean first) {
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setPadding(dp(24), 0, dp(16), 0);
        button.setCompoundDrawablePadding(dp(14));
        button.setTextSize(20);
        button.setStateListAnimator(null);
        button.setElevation(0f);
        button.setTranslationZ(0f);
        button.setTextColor(TEXT);
        StateListDrawable outline = new StateListDrawable();
        GradientDrawable highlighted = rounded(PANEL);
        highlighted.setStroke(dp(3), ACCENT);
        outline.addState(new int[] {android.R.attr.state_focused}, highlighted);
        outline.addState(new int[0], rounded(PANEL));
        button.setBackground(outline);
        if (!first) {
            secondTile = button;
            applySecondIcon();
            if (secondIcon == null && !iconLoading) {
                iconLoading = true;
                new Thread(() -> {
                    Bitmap icon;
                    try {
                        icon = SiteIcon.load();
                    } catch (IOException ignored) {
                        icon = null;
                    }
                    Bitmap ready = icon;
                    runOnUiThread(() -> {
                        iconLoading = false;
                        if (!isDestroyed() && ready != null) {
                            secondIcon = ready;
                            applySecondIcon();
                        }
                    });
                }, "site-favicon").start();
            }
            return;
        }
        Drawable symbol = new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override public void draw(Canvas canvas) {
                canvas.save();
                canvas.translate(getBounds().left, getBounds().top);
                canvas.scale(getBounds().width() / 40f, getBounds().height() / 40f);
                paint.setColor(0xfff5aa5e);
                canvas.drawRoundRect(0, 0, 40, 40, 10, 10, paint);
                paint.setColor(0xff201b23);
                Path play = new Path();
                play.moveTo(15, 11);
                play.lineTo(30, 20);
                play.lineTo(15, 29);
                play.close();
                canvas.drawPath(play, paint);
                canvas.restore();
            }

            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(android.graphics.ColorFilter filter) {}
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
        symbol.setBounds(0, 0, dp(40), dp(40));
        button.setCompoundDrawablesRelative(symbol, null, null, null);
    }

    private void applySecondIcon() {
        if (secondTile == null) return;
        Drawable favicon = secondIcon == null ? getDrawable(R.drawable.icon) : new BitmapDrawable(getResources(), secondIcon);
        favicon.setBounds(0, 0, dp(40), dp(40));
        secondTile.setCompoundDrawablesRelative(favicon, null, null, null);
    }

    private void addAction(LinearLayout row, Button button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(48));
        params.rightMargin = dp(12);
        row.addView(button, params);
    }

    private void addSpace(LinearLayout layout, int height) {
        layout.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private final class Pointer extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float x;
        private float y;
        private boolean visible = true;
        private final Runnable fade = () -> {
            visible = false;
            invalidate();
        };

        Pointer(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            postDelayed(fade, 2500);
        }

        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            if (oldWidth == 0 || oldHeight == 0) {
                x = width / 2f;
                y = height / 2f;
            } else {
                x = x * width / oldWidth;
                y = y * height / oldHeight;
            }
        }

        void move(int direction, int repeat) {
            float step = dp(repeat < 2 ? 18 : 34);
            float edge = dp(12);
            float right = getWidth() - edge;
            float bottom = getHeight() - edge;
            switch (direction) {
                case KeyEvent.KEYCODE_DPAD_LEFT -> x = Math.max(edge, x - step);
                case KeyEvent.KEYCODE_DPAD_RIGHT -> x = Math.min(right, x + step);
                case KeyEvent.KEYCODE_DPAD_UP -> {
                    if (y <= edge && video == null) browser.scrollBy(0, (int) -step);
                    y = Math.max(edge, y - step);
                }
                case KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (y >= bottom && video == null) browser.scrollBy(0, (int) step);
                    y = Math.min(bottom, y + step);
                }
                default -> { }
            }
            visible = true;
            invalidate();
            removeCallbacks(fade);
            postDelayed(fade, 2500);
        }

        void tap() {
            MainActivity.tap(video == null ? browser : video, x, y);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (!visible || keyboardVisible()) return;
            paint.setColor(Color.BLACK);
            canvas.drawCircle(x, y, dp(8), paint);
            paint.setColor(ACCENT);
            canvas.drawCircle(x, y, dp(5), paint);
        }
    }
}
