package it.nascasa.music;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * Musica TV: involucro leggero attorno al sito di Apple Music (music.apple.com), pensato per il telecomando.
 * Il login e le playlist sono quelli del tuo account Apple. Tutto il resto (navigazione con le frecce,
 * tasti multimediali, musica che continua in sottofondo, zoom) lo fa questa app.
 */
public class MainActivity extends Activity {

    private static final String HOME = "https://music.apple.com/it/home";
    private static final String LIBRARY = "https://music.apple.com/it/library";
    private static final String SEARCH = "https://music.apple.com/it/search";
    // Browser "desktop" recente: il sito di Apple non offre il player ai browser che non riconosce.
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final int[] ZOOMS = {100, 115, 130, 150, 175, 200};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private WebView web;
    private WebView popup;
    private FrameLayout popupHolder;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private TextView splash;
    private TextView error;
    private String navJs = "";
    private volatile boolean playing;
    private boolean firstLoadDone;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        navJs = readAsset("tvnav.js");

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        web = new WebView(this);
        setup(web, true);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        popupHolder = new FrameLayout(this);
        popupHolder.setBackgroundColor(0xCC000000);
        popupHolder.setVisibility(View.GONE);
        root.addView(popupHolder, new FrameLayout.LayoutParams(-1, -1));

        splash = text("Musica TV\n\nCarico Apple Music...", 28, Color.WHITE);
        splash.setGravity(Gravity.CENTER);
        splash.setBackgroundColor(0xFF0E0E10);
        root.addView(splash, new FrameLayout.LayoutParams(-1, -1));

        error = text("", 26, Color.WHITE);
        error.setGravity(Gravity.CENTER);
        error.setBackgroundColor(0xF00E0E10);
        error.setFocusable(true);
        error.setVisibility(View.GONE);
        error.setOnClickListener(v -> reload());
        root.addView(error, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        web.requestFocus();
        web.loadUrl(HOME);
        // se dopo 25 secondi non e' comparso nulla, mostro l'errore invece di lasciare lo schermo nero
        ui.postDelayed(() -> {
            if (!firstLoadDone) showError("Apple Music non risponde.\nControlla la connessione.\n\nPremi OK per riprovare");
        }, 25000);
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ WebView

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void setup(final WebView w, boolean main) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUserAgentString(UA);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(true);
        s.setLoadWithOverviewMode(false);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 21) s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(w, true);
        w.setBackgroundColor(Color.BLACK);
        w.setOverScrollMode(View.OVER_SCROLL_NEVER);
        w.setVerticalScrollBarEnabled(false);
        w.setHorizontalScrollBarEnabled(false);
        w.setFocusable(true);
        w.setFocusableInTouchMode(true);
        if (Build.VERSION.SDK_INT >= 26) w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        w.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void playing(boolean p) {
                playing = p;
            }
        }, "TVBridge");

        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !allowed(r.getUrl());
            }

            @Override
            public void onPageStarted(WebView v, String url, Bitmap icon) {
                error.setVisibility(View.GONE);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                inject(v);
                if (v == web) {
                    firstLoadDone = true;
                    splash.setVisibility(View.GONE);
                }
            }

            @Override
            public void onPageCommitVisible(WebView v, String url) {
                inject(v);
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (v == web && r.isForMainFrame())
                    showError("Non riesco a collegarmi ad Apple Music.\nControlla internet.\n\nPremi OK per riprovare");
            }
        });

        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest req) {
                // Serve per la riproduzione protetta (DRM Widevine): lo concedo solo a pagine Apple.
                runOnUiThread(() -> {
                    if (allowed(req.getOrigin())) {
                        java.util.ArrayList<String> ok = new java.util.ArrayList<>();
                        for (String r : req.getResources())
                            if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(r)) ok.add(r);
                        if (ok.isEmpty()) req.deny();
                        else req.grant(ok.toArray(new String[0]));
                    } else {
                        req.deny();
                    }
                });
            }

            @Override
            public boolean onCreateWindow(WebView v, boolean isDialog, boolean userGesture, Message resultMsg) {
                // finestra di accesso Apple (e simili): la mostro sopra, nello stesso schermo
                closePopup();
                popup = new WebView(MainActivity.this);
                setup(popup, false);
                popup.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public void onCloseWindow(WebView window) {
                        ui.post(MainActivity.this::closePopup);
                    }
                });
                int m = (int) (getResources().getDisplayMetrics().density * 48);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
                lp.setMargins(m * 3, m, m * 3, m);
                popupHolder.addView(popup, lp);
                popupHolder.setVisibility(View.VISIBLE);
                popup.requestFocus();
                WebView.WebViewTransport t = (WebView.WebViewTransport) resultMsg.obj;
                t.setWebView(popup);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback cb) {
                if (customView != null) {
                    cb.onCustomViewHidden();
                    return;
                }
                customView = view;
                customCb = cb;
                root.addView(view, new FrameLayout.LayoutParams(-1, -1));
                view.requestFocus();
            }

            @Override
            public void onHideCustomView() {
                hideCustom();
            }
        });
    }

    private void hideCustom() {
        if (customView == null) return;
        root.removeView(customView);
        customView = null;
        if (customCb != null) customCb.onCustomViewHidden();
        customCb = null;
        web.requestFocus();
    }

    private void closePopup() {
        if (popup == null) return;
        popupHolder.removeView(popup);
        popupHolder.setVisibility(View.GONE);
        popup.destroy();
        popup = null;
        web.requestFocus();
    }

    private static boolean allowed(Uri u) {
        if (u == null) return false;
        String sch = u.getScheme() == null ? "" : u.getScheme();
        if (sch.equals("about") || sch.equals("blob") || sch.equals("data")) return true;
        String h = u.getHost();
        if (h == null) return false;
        return h.endsWith("apple.com") || h.endsWith("icloud.com") || h.endsWith("mzstatic.com")
                || h.endsWith("cdn-apple.com") || h.endsWith("apple-cloudkit.com") || h.endsWith("apple.news");
    }

    private static boolean allowed(String url) {
        return allowed(Uri.parse(url));
    }

    private void inject(WebView v) {
        v.evaluateJavascript(navJs, null);
        v.evaluateJavascript(zoomJs(), null);
    }

    private String zoomJs() {
        int z = zoom();
        return "document.documentElement.style.zoom='" + (z / 100.0) + "';";
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("musicatv", Context.MODE_PRIVATE);
    }

    private int zoom() {
        return prefs().getInt("zoom", 130);
    }

    private void changeZoom(int dir) {
        int z = zoom(), idx = 0;
        for (int i = 0; i < ZOOMS.length; i++) if (ZOOMS[i] <= z) idx = i;
        idx = Math.max(0, Math.min(ZOOMS.length - 1, idx + dir));
        prefs().edit().putInt("zoom", ZOOMS[idx]).apply();
        inject(web);
        toast("Dimensione " + ZOOMS[idx] + "%");
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void showError(String s) {
        splash.setVisibility(View.GONE);
        error.setText(s);
        error.setVisibility(View.VISIBLE);
        error.requestFocus();
    }

    private void reload() {
        error.setVisibility(View.GONE);
        if (web.getUrl() == null) web.loadUrl(HOME);
        else web.reload();
    }

    // ------------------------------------------------------------------ tasti

    private void media(String cmd) {
        web.evaluateJavascript("window.__tvMedia&&window.__tvMedia('" + cmd + "')", null);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0;
        switch (k) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                if (down) media("toggle");
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (down) media("play");
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_STOP:
                if (down) media("pause");
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (down) media("next");
                return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (down) media("prev");
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
            case KeyEvent.KEYCODE_BOOKMARK:
                if (down) showMenu();
                return true;
            default:
                return super.dispatchKeyEvent(e);
        }
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            hideCustom();
        } else if (popup != null) {
            if (popup.canGoBack()) popup.goBack();
            else closePopup();
        } else if (error.getVisibility() == View.VISIBLE) {
            error.setVisibility(View.GONE);
        } else if (web.canGoBack()) {
            web.goBack();
        } else {
            showMenu(); // niente da cui tornare indietro: apro il menu (utile se il telecomando non ha il tasto Menu)
        }
    }

    private void showMenu() {
        final String[] items = {
                "Home", "Cerca", "Libreria (le mie playlist)",
                "Metti in sottofondo (la musica continua)",
                "Ingrandisci", "Riduci",
                "Ricarica la pagina",
                "Esci dall'account Apple",
                "Chiudi l'app (ferma la musica)"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Musica TV")
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0: web.loadUrl(HOME); break;
                        case 1: web.loadUrl(SEARCH); break;
                        case 2: web.loadUrl(LIBRARY); break;
                        case 3: moveTaskToBack(true); break;
                        case 4: changeZoom(1); break;
                        case 5: changeZoom(-1); break;
                        case 6: web.reload(); break;
                        case 7: signOut(); break;
                        default: finishAndRemoveTask(); System.exit(0);
                    }
                })
                .show();
    }

    private void signOut() {
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
        WebStorage.getInstance().deleteAllData();
        web.clearCache(true);
        toast("Account scollegato");
        web.loadUrl(HOME);
    }

    // ------------------------------------------------------------------ ciclo di vita

    @Override
    protected void onPause() {
        super.onPause();
        // Non metto in pausa il WebView: la musica deve continuare. Se sta suonando tengo vivo il processo.
        if (playing) {
            try {
                Intent i = new Intent(this, KeepAliveService.class);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                else startService(i);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        stopService(new Intent(this, KeepAliveService.class));
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onDestroy() {
        stopService(new Intent(this, KeepAliveService.class));
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
