package it.nascasa.browser;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.view.Window;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.util.regex.Pattern;

/**
 * Browser TV: browser leggero senza pubblicita', col puntatore mosso dalle frecce del telecomando
 * (o dal telefono, che si collega direttamente alla TV sulla rete di casa), e lettore video integrato.
 */
public class MainActivity extends Activity {

    private static final String START = "file:///android_asset/start.html";
    private static final int PORT = 8765;
    private static final String UA_PC = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String UA_PHONE = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final int[] ZOOMS = {90, 100, 115, 130, 150, 175, 200};
    private static final Pattern VIDEO = Pattern.compile(
            "(?i)\\.(mp4|m4v|mkv|webm|m3u8|mpd|mov|avi|ts)$");

    private final Handler ui = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private WebView web;
    private PointerView pointer;
    private LinearLayout bar;
    private View fab;
    private TextView barUrl;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private Adblock ads;
    private RemoteServer server;
    private int serverPort;
    private String token;
    private boolean pointerMode = true;
    private float density = 1f;
    private long lastHover;
    private final Runnable hideBar = this::maybeHideBar;
    private final Runnable hidePointer = () -> {
        if (pointerMode) pointer.setVisibility(View.INVISIBLE);
    };
    private final Runnable stateTick = new Runnable() {
        @Override public void run() {
            pushState();
            ui.postDelayed(this, 2500);
        }
    };

    // ------------------------------------------------------------------ avvio

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        density = getResources().getDisplayMetrics().density;
        ads = new Adblock(this);
        ads.enabled = prefs().getBoolean("adblock", true);
        pointerMode = prefs().getBoolean("pointer", true);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        web = new WebView(this);
        setupWeb();
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        bar = buildBar();
        bar.setVisibility(View.GONE);
        root.addView(bar, new FrameLayout.LayoutParams(-1, dp(84), Gravity.TOP));

        fab = new Ico(this, "menu", BLUE, Color.WHITE);
        fab.setClickable(true);
        fab.setElevation(dp(8));
        fab.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
        });
        fab.setOnClickListener(v -> showMenu());
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.TOP | Gravity.END);
        flp.setMargins(0, dp(16), dp(20), 0);
        root.addView(fab, flp);

        pointer = new PointerView(this);
        root.addView(pointer, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        root.post(() -> {
            pointer.moveTo(root.getWidth() / 2f, root.getHeight() / 2f);
            pointer.setVisibility(pointerMode ? View.VISIBLE : View.GONE);
        });

        startServer();
        ui.post(this::loadStart);
        web.requestFocus();
    }

    private int dp(int v) {
        return (int) (v * density + 0.5f);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("browsertv", Context.MODE_PRIVATE);
    }

    /** Tasto tondo con etichetta sotto. */
    private LinearLayout tile(String icon, String label, int bg, int fg, int circleDp, int textSp, int widthDp, View.OnClickListener l) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setFocusable(true);
        t.setClickable(true);
        t.setPadding(dp(4), dp(6), dp(4), dp(6));
        Ico ic = new Ico(this, icon, bg, fg);
        t.addView(ic, new LinearLayout.LayoutParams(dp(circleDp), dp(circleDp)));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(0xFF1C1C1E);
        tv.setTextSize(textSp);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(4);
        t.addView(tv, lp);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(widthDp), -2));
        t.setOnClickListener(l);
        t.setOnFocusChangeListener((v, has) -> {
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(dp(18));
            if (has) { g.setColor(0xFFE5F0FF); g.setStroke(dp(3), 0xFF007AFF); }
            else g.setColor(Color.TRANSPARENT);
            v.setBackground(g);
        });
        return t;
    }

    private static final int GREY = 0xFFEFEFF4, BLUE = 0xFF007AFF;

    private LinearLayout buildBar() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackgroundColor(0xFAFFFFFF);
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setElevation(dp(6));
        b.addView(tile("back", "Indietro", GREY, BLUE, 40, 12, 80, v -> { if (web.canGoBack()) web.goBack(); else loadStart(); }));
        b.addView(tile("home", "Home", GREY, BLUE, 40, 12, 72, v -> loadStart()));
        b.addView(tile("reload", "Ricarica", GREY, BLUE, 40, 12, 80, v -> web.reload()));
        barUrl = new TextView(this);
        barUrl.setTextColor(0xFF3C3C43);
        barUrl.setTextSize(20);
        barUrl.setSingleLine(true);
        barUrl.setEllipsize(android.text.TextUtils.TruncateAt.END);
        barUrl.setGravity(Gravity.CENTER_VERTICAL);
        barUrl.setPadding(dp(22), 0, dp(22), 0);
        barUrl.setOnClickListener(v -> askAddress());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        lp.setMargins(dp(14), 0, dp(14), dp(14));
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setColor(0xFFF2F2F7);
        pill.setCornerRadius(dp(22));
        barUrl.setBackground(pill);
        b.addView(barUrl, lp);
        b.addView(tile("phone", "Telefono", BLUE, Color.WHITE, 40, 12, 80, v -> showQr()));
        b.addView(tile("menu", "Altro", 0xFF8E8E93, Color.WHITE, 40, 12, 64, v -> showMenu()));
        return b;
    }

    // ------------------------------------------------------------------ WebView

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void setupWeb() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setBuiltInZoomControls(false);
        s.setAllowFileAccess(true);
        s.setUserAgentString(prefs().getBoolean("phoneua", false) ? UA_PHONE : UA_PC);
        s.setTextZoom(prefs().getInt("zoom", 130));
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, false); // niente cookie di terze parti: meno tracciamento
        web.setBackgroundColor(Color.BLACK);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public String links() { return linksJson(); }
            @JavascriptInterface public int engine() { return prefs().getInt("engine", 0); }
            @JavascriptInterface public void setEngine(int i) { prefs().edit().putInt("engine", i).apply(); }
            @JavascriptInterface public void search(final String q) {
                ui.post(() -> { if (isStart(web.getUrl())) openUrl(resolve(q)); });
            }
        }, "Native");

        web.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                if ((mime != null && (mime.startsWith("video/") || mime.contains("mpegurl"))) || isVideoUrl(url))
                    playVideo(url, null);
                else toast("Questo tipo di file non si puo' scaricare qui");
            }
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (ads.isBlocked(u.getHost())) {
                    ads.blocked++;
                    return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                String sch = r.getUrl().getScheme();
                if (!"http".equals(sch) && !"https".equals(sch) && !"file".equals(sch) && !"about".equals(sch)) {
                    return true; // niente app esterne / intent
                }
                if (isVideoUrl(u) && r.hasGesture()) {
                    playVideo(u, null);
                    return true;
                }
                return false;
            }

            @Override
            public void onPageStarted(WebView v, String url, Bitmap icon) {
                barUrl.setText(isStart(url) ? "Cerca o scrivi un indirizzo" : url);
            }

            @Override
            public void onPageCommitVisible(WebView v, String url) {
                afterPage(v, url);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                afterPage(v, url);
                pushState();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView v, boolean isDialog, boolean userGesture, Message resultMsg) {
                if (!userGesture) {   // popup pubblicitari: bloccati
                    ads.blocked++;
                    return false;
                }
                // link che si apre in una "nuova scheda": lo apro qui
                final WebView tmp = new WebView(MainActivity.this);
                tmp.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
                        final String u = r.getUrl().toString();
                        ui.post(() -> {
                            openUrl(u);
                            tmp.destroy();
                        });
                        return true;
                    }
                });
                ((WebView.WebViewTransport) resultMsg.obj).setWebView(tmp);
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
                fab.setVisibility(View.GONE);
                customCb = cb;
                root.addView(view, root.indexOfChild(pointer), new FrameLayout.LayoutParams(-1, -1));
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
        if (!barShown()) fab.setVisibility(View.VISIBLE);
        if (customCb != null) customCb.onCustomViewHidden();
        customCb = null;
        web.requestFocus();
    }

    private void afterPage(WebView v, String url) {
        if (!isStart(url)) {
            v.evaluateJavascript(ads.injectJs(), null);
        }
        if (!pointerMode) {
            v.evaluateJavascript(readAssetText("tvnav.js"), null);
        }
        if (url != null && !isStart(url)) barUrl.setText(url);
    }

    private static boolean isStart(String url) {
        return url != null && url.startsWith(START);
    }

    private static boolean isVideoUrl(String url) {
        try {
            String p = Uri.parse(url).getPath();
            return p != null && VIDEO.matcher(p).find();
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ indirizzi e ricerca

    private void loadStart() {
        web.loadUrl(START);
    }

    private String resolve(String in) {
        return Search.resolve(in, prefs().getInt("engine", 0));
    }

    private void openUrl(String input) {
        String u = resolve(input);
        if (isVideoUrl(u)) playVideo(u, null);
        else web.loadUrl(u);
    }

    private void askAddress() {
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setTextSize(22);
        et.setImeOptions(EditorInfo.IME_ACTION_GO);
        String cur = web.getUrl();
        et.setText(isStart(cur) ? "" : cur);
        et.setSelectAllOnFocus(true);
        et.setHint("Cerca con " + Search.NAMES[prefs().getInt("engine", 0)] + " o scrivi un indirizzo");
        final AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Cerca o vai a")
                .setView(et)
                .setPositiveButton("Vai", (x, w) -> openUrl(et.getText().toString()))
                .setNegativeButton("Annulla", null)
                .create();
        et.setOnEditorActionListener((v, action, ev) -> {
            if (action == EditorInfo.IME_ACTION_GO || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                openUrl(et.getText().toString());
                d.dismiss();
                return true;
            }
            return false;
        });
        d.show();
    }

    private String linksJson() {
        String saved = prefs().getString("links", null);
        if (saved != null) return saved;
        return "[{\"t\":\"YouTube\",\"u\":\"https://www.youtube.com/\"},{\"t\":\"Wikipedia\",\"u\":\"https://it.wikipedia.org/\"},"
                + "{\"t\":\"ANSA\",\"u\":\"https://www.ansa.it/\"},{\"t\":\"Meteo\",\"u\":\"https://www.3bmeteo.com/\"},"
                + "{\"t\":\"Twitch\",\"u\":\"https://www.twitch.tv/\"},{\"t\":\"Reddit\",\"u\":\"https://www.reddit.com/\"}]";
    }

    private void addFavorite() {
        String u = web.getUrl();
        if (u == null || isStart(u)) {
            toast("Apri prima una pagina");
            return;
        }
        try {
            JSONArray a = new JSONArray(linksJson());
            JSONObject o = new JSONObject();
            String t = web.getTitle();
            o.put("t", t == null || t.isEmpty() ? Uri.parse(u).getHost() : t);
            o.put("u", u);
            a.put(o);
            while (a.length() > 12) a.remove(0);
            prefs().edit().putString("links", a.toString()).apply();
            toast("Aggiunta alla Home");
        } catch (Exception e) {
            toast("Non riesco a salvarla");
        }
    }

    // ------------------------------------------------------------------ puntatore

    private void showPointer() {
        if (!pointerMode) return;
        pointer.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hidePointer);
        ui.postDelayed(hidePointer, 7000);
    }

    private void movePointer(float dx, float dy) {
        float w = root.getWidth(), h = root.getHeight();
        float nx = Math.max(0, Math.min(w - 1, pointer.px + dx));
        float ny = Math.max(0, Math.min(h - 1, pointer.py + dy));
        pointer.moveTo(nx, ny);
        showPointer();
        long now = SystemClock.uptimeMillis();
        if (now - lastHover > 25) {
            lastHover = now;
            MotionEvent e = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE, nx, ny, 0);
            e.setSource(InputDevice.SOURCE_MOUSE);
            root.dispatchGenericMotionEvent(e);
            e.recycle();
        }
    }

    /** Clic nel punto dove si trova il puntatore (sulla barra in alto o sulla pagina). */
    private void click() {
        if (customView != null) {
            customView.requestFocus();
        }
        final float x = pointer.px, y = pointer.py;
        long t = SystemClock.uptimeMillis();
        MotionEvent d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        root.dispatchTouchEvent(d);
        d.recycle();
        ui.postDelayed(() -> {
            MotionEvent u = MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0);
            root.dispatchTouchEvent(u);
            u.recycle();
        }, 45);
        showPointer();
    }

    /** Con il telefono collegato la tastiera a schermo della TV non serve: la nascondo. */
    private void hideImeIfRemote() {
        if (server == null || server.clientCount() == 0) return;
        Runnable r = () -> {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(web.getWindowToken(), 0);
        };
        ui.postDelayed(r, 250);
        ui.postDelayed(r, 800);
    }

    /** Dito del telefono: muove il puntatore; se spinge oltre il bordo, la pagina scorre. */
    private void remoteMove(float dx, float dy) {
        float ox = pointer.px, oy = pointer.py;
        movePointer(dx, dy);
        if (isStart(web.getUrl())) return;
        float lx = dx - (pointer.px - ox), ly = dy - (pointer.py - oy);   // quanto non si e' potuto muovere
        float edge = dp(36), h = root.getHeight();
        if (Math.abs(ly) > 0.5f) {
            if (ly < 0 && pointer.py <= 1f && !barShown()) showBar();
            scrollBy(0, ly * 2.5f);
        } else if (dy > 0 && pointer.py >= h - edge) {
            scrollBy(0, dy * 2f);
        } else if (dy < 0 && pointer.py <= edge && !barShown()) {
            scrollBy(0, dy * 2f);
        }
        if (Math.abs(lx) > 0.5f) scrollBy(lx * 2.5f, 0);
    }

    /** Scorre la pagina (o il riquadro sotto il puntatore). dy > 0 = verso il basso. */
    private void scrollBy(float dxPx, float dyPx) {
        String js = Js.scroll(pointer.px, pointer.py, dxPx, dyPx, Math.max(1, web.getWidth()));
        web.evaluateJavascript(js, null);
    }

    private void pointerKey(int key, int repeat) {
        float step = dp(11) * (1f + Math.min(repeat, 28) * 0.2f);
        float edge = dp(36);
        boolean page = !isStart(web.getUrl());
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                movePointer(-step, 0);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                movePointer(step, 0);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (pointer.py <= 1f) showBar();            // di nuovo "su" in cima: compare la barra
                movePointer(0, -step);
                if (page && pointer.py <= edge) scrollBy(0, -step * 3);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                movePointer(0, step);
                if (page && pointer.py >= root.getHeight() - edge) scrollBy(0, step * 3);
                break;
            default:
                break;
        }
    }

    private boolean barShown() {
        return bar.getVisibility() == View.VISIBLE;
    }

    private void showBar() {
        bar.setVisibility(View.VISIBLE);
        fab.setVisibility(View.GONE);
        ui.removeCallbacks(hideBar);
        ui.postDelayed(hideBar, 3000);
    }

    private void maybeHideBar() {
        if (pointer.py < dp(90) && pointerMode) {
            ui.postDelayed(hideBar, 1500);
            return;
        }
        bar.setVisibility(View.GONE);
        fab.setVisibility(customView == null ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ tasti del telecomando

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (customView != null) return super.dispatchKeyEvent(e);
        switch (k) {
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
            case KeyEvent.KEYCODE_BOOKMARK:
                if (down && e.getRepeatCount() == 0) showMenu();
                return true;
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (down) scrollBy(0, web.getHeight() * 0.8f);
                return true;
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                if (down) scrollBy(0, -web.getHeight() * 0.8f);
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (down) pageMedia("toggle");
                return true;
            default:
                break;
        }
        if (pointerMode) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (down) pointerKey(k, e.getRepeatCount());
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    if (down && e.getRepeatCount() == 0) click();
                    return true;
                default:
                    break;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (customView != null) hideCustom();
        else if (web.canGoBack()) web.goBack();
        else if (!isStart(web.getUrl())) loadStart();
        else showMenu();
    }

    private void webKey(int code) {
        web.requestFocus();
        long t = SystemClock.uptimeMillis();
        web.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        web.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
    }

    private void pageMedia(String cmd) {
        web.evaluateJavascript("(function(c){var v=document.querySelector('video,audio');if(!v)return;"
                + "if(c==='toggle'){if(v.paused)v.play();else v.pause()}})('" + cmd + "')", null);
    }

    private void insertText(String t) {
        web.evaluateJavascript(Js.insertText(t), null);
    }

    // ------------------------------------------------------------------ video

    private void playVideo(String url, String title) {
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra(PlayerActivity.EXTRA_URL, url);
        i.putExtra(PlayerActivity.EXTRA_TITLE, title);
        startActivity(i);
    }

    /** Cerca un video "vero" (non protetto) nella pagina e lo apre nel lettore veloce. */
    private void openPageVideo() {
        web.evaluateJavascript("(function(){var v=document.querySelector('video');if(!v)return '';"
                + "var u=v.currentSrc||v.src||'';if(!u){var s=v.querySelector('source');u=s?s.src:''}return u})()", value -> {
            String u = value == null ? "" : value.replace("\"", "");
            if (u.isEmpty() || u.startsWith("blob:")) {
                toast("Questo video e' protetto: lo guardi nella pagina (premi OK per avviarlo)");
            } else {
                playVideo(u.replace("\\u0026", "&").replace("\\/", "/"), web.getTitle());
            }
        });
    }

    // ------------------------------------------------------------------ menu

    private Dialog cardDialog(View content) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        android.graphics.drawable.GradientDrawable card = new android.graphics.drawable.GradientDrawable();
        card.setColor(Color.WHITE);
        card.setCornerRadius(dp(28));
        content.setBackground(card);
        d.setContentView(content);
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        return d;
    }

    private TextView title(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(0xFF1C1C1E);
        v.setTextSize(26);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, 0, 0, dp(14));
        return v;
    }

    private void showMenu() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(22), dp(24), dp(18));
        box.addView(title("Cosa vuoi fare?"));
        final Dialog[] dlg = new Dialog[1];
        android.widget.GridLayout g = new android.widget.GridLayout(this);
        g.setColumnCount(5);
        final String ad = ads.enabled ? "Pubblicità: bloccata" : "Pubblicità: sì";
        Object[][] it = {
                {"phone", "Usa il telefono", BLUE, (Runnable) this::showQr},
                {"search", "Cerca", 0xFF34C759, (Runnable) this::askAddress},
                {"star", "Salva nei preferiti", 0xFFFF9500, (Runnable) this::addFavorite},
                {"plus", "Testo più grande", 0xFF5AC8FA, (Runnable) () -> changeZoom(1)},
                {"minus", "Testo più piccolo", 0xFF5AC8FA, (Runnable) () -> changeZoom(-1)},
                {"shield", ad, ads.enabled ? 0xFFAF52DE : 0xFF8E8E93, (Runnable) () -> {
                    ads.enabled = !ads.enabled;
                    prefs().edit().putBoolean("adblock", ads.enabled).apply();
                    toast(ads.enabled ? "Pubblicità bloccata" : "Blocco pubblicità spento");
                    web.reload();
                }},
                {"vid", "Video veloce", 0xFFFF3B30, (Runnable) this::openPageVideo},
                {"home", "Pagina iniziale", 0xFF8E8E93, (Runnable) this::loadStart},
                {"menu", "Altre opzioni", 0xFF8E8E93, (Runnable) this::showMore},
                {"power", "Chiudi l'app", 0xFFFF3B30, (Runnable) () -> { finishAndRemoveTask(); System.exit(0); }},
        };
        View first = null;
        for (Object[] o : it) {
            final Runnable act = (Runnable) o[3];
            LinearLayout t = tile((String) o[0], (String) o[1], (Integer) o[2], Color.WHITE, 64, 14, 150, v -> {
                dlg[0].dismiss();
                ui.post(act);
            });
            if (first == null) first = t;
            g.addView(t);
        }
        box.addView(g);
        dlg[0] = cardDialog(box);
        dlg[0].show();
        if (first != null) first.requestFocus();
    }

    /** Opzioni meno usate, in una lista semplice. */
    private void showMore() {
        final int engine = prefs().getInt("engine", 0);
        final String[] items = {
                pointerMode ? "Muovi con: puntatore  (cambia in: frecce tra i link)" : "Muovi con: frecce tra i link  (cambia in: puntatore)",
                "Motore di ricerca: " + Search.NAMES[engine] + "  (cambia)",
                prefs().getBoolean("phoneua", false) ? "Versione sito: telefono  (cambia in: PC)" : "Versione sito: PC  (cambia in: telefono)",
                "Cancella cronologia e cookie"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)
                .setTitle("Altre opzioni")
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0: togglePointerMode(); break;
                        case 1:
                            prefs().edit().putInt("engine", (engine + 1) % Search.NAMES.length).apply();
                            toast("Ricerca con " + Search.NAMES[(engine + 1) % Search.NAMES.length]);
                            break;
                        case 2: toggleUa(); break;
                        default: clearData();
                    }
                })
                .show();
    }

    private void togglePointerMode() {
        pointerMode = !pointerMode;
        prefs().edit().putBoolean("pointer", pointerMode).apply();
        pointer.setVisibility(pointerMode ? View.VISIBLE : View.GONE);
        toast(pointerMode ? "Puntatore: frecce = muovi, OK = clic" : "Frecce: saltano da un link all'altro");
        web.reload();
    }

    private void toggleUa() {
        boolean phone = !prefs().getBoolean("phoneua", false);
        prefs().edit().putBoolean("phoneua", phone).apply();
        web.getSettings().setUserAgentString(phone ? UA_PHONE : UA_PC);
        toast(phone ? "Sito per telefono" : "Sito per PC");
        web.reload();
    }

    private void changeZoom(int dir) {
        int z = prefs().getInt("zoom", 130), idx = 0;
        for (int i = 0; i < ZOOMS.length; i++) if (ZOOMS[i] <= z) idx = i;
        idx = Math.max(0, Math.min(ZOOMS.length - 1, idx + dir));
        prefs().edit().putInt("zoom", ZOOMS[idx]).apply();
        web.getSettings().setTextZoom(ZOOMS[idx]);
        toast("Testo " + ZOOMS[idx] + "%");
    }

    private void clearData() {
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
        WebStorage.getInstance().deleteAllData();
        web.clearCache(true);
        web.clearHistory();
        toast("Cronologia e cookie cancellati");
        loadStart();
    }

    // ------------------------------------------------------------------ telefono come telecomando

    private String remoteUrl() {
        String ip = RemoteServer.localIp();
        return ip == null ? null : "http://" + ip + ":" + serverPort + "/?k=" + token;
    }

    private void startServer() {
        SharedPreferences p = prefs();
        token = p.getString("token", null);
        if (token == null) {
            String abc = "abcdefghjkmnpqrstuvwxyz23456789";
            SecureRandom r = new SecureRandom();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) sb.append(abc.charAt(r.nextInt(abc.length())));
            token = sb.toString();
            p.edit().putString("token", token).apply();
        }
        try {
            server = new RemoteServer(token, readAssetBytes("remote.html"), new RemoteServer.Listener() {
                @Override public void onMessage(final String text) { ui.post(() -> handle(text)); }
                @Override public void onClientConnected() {
                    ui.post(() -> { toast("Telefono collegato"); pushState(); });
                }
            });
            serverPort = server.start(PORT);
            ui.postDelayed(stateTick, 2500);
        } catch (Exception e) {
            toast("Telecomando dal telefono non disponibile: " + e.getMessage());
        }
    }

    private void showQr() {
        String url = remoteUrl();
        if (url == null || server == null) {
            toast("La TV non e' collegata alla rete (Wi-Fi/cavo)");
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(32), dp(26), dp(32), dp(22));
        box.addView(title("Usa il telefono come telecomando"));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(qr(url, 512));
        row.addView(iv, new LinearLayout.LayoutParams(dp(220), dp(220)));
        LinearLayout steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.VERTICAL);
        steps.setPadding(dp(30), 0, 0, 0);
        String[] st = {"Apri la fotocamera del telefono", "Inquadra questo codice", "Tocca il link che appare"};
        for (int i = 0; i < 3; i++) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            TextView n = new TextView(this);
            n.setText(String.valueOf(i + 1));
            n.setTextColor(Color.WHITE);
            n.setTextSize(20);
            n.setTypeface(Typeface.DEFAULT_BOLD);
            n.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable o = new android.graphics.drawable.GradientDrawable();
            o.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            o.setColor(BLUE);
            n.setBackground(o);
            r.addView(n, new LinearLayout.LayoutParams(dp(40), dp(40)));
            TextView t = new TextView(this);
            t.setText(st[i]);
            t.setTextColor(0xFF1C1C1E);
            t.setTextSize(20);
            t.setPadding(dp(16), 0, 0, 0);
            r.addView(t);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.bottomMargin = dp(16);
            steps.addView(r, lp);
        }
        TextView note = new TextView(this);
        note.setText("Telefono e TV devono essere sullo stesso Wi-Fi\n" + url);
        note.setTextColor(0xFF6B6B70);
        note.setTextSize(14);
        steps.addView(note);
        row.addView(steps);
        box.addView(row);
        final Dialog[] dlg = new Dialog[1];
        TextView ok = new TextView(this);
        ok.setText("Chiudi");
        ok.setTextColor(Color.WHITE);
        ok.setTextSize(20);
        ok.setTypeface(Typeface.DEFAULT_BOLD);
        ok.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setColor(BLUE);
        pill.setCornerRadius(dp(26));
        ok.setBackground(pill);
        ok.setFocusable(true);
        ok.setClickable(true);
        ok.setOnClickListener(v -> dlg[0].dismiss());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(220), dp(52));
        blp.gravity = Gravity.CENTER_HORIZONTAL;
        blp.topMargin = dp(10);
        box.addView(ok, blp);
        dlg[0] = cardDialog(box);
        dlg[0].show();
        ok.requestFocus();
    }

    private static Bitmap qr(String text, int size) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size);
            int[] px = new int[size * size];
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++) px[y * size + x] = m.get(x, y) ? Color.BLACK : Color.WHITE;
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            b.setPixels(px, 0, size, 0, 0, size, size);
            return b;
        } catch (Exception e) {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        }
    }

    private void pushState() {
        if (server == null || server.clientCount() == 0) return;
        try {
            JSONObject o = new JSONObject();
            String u = web.getUrl();
            o.put("url", u == null || isStart(u) ? "" : u);
            o.put("title", web.getTitle());
            o.put("player", PlayerActivity.instance != null);
            server.broadcast(o.toString());
        } catch (Exception ignored) {
        }
    }

    /** Un comando arrivato dal telefono (thread principale). */
    private void handle(String text) {
        try {
            JSONObject m = new JSONObject(text);
            String t = m.optString("t");
            float scale = Math.max(1f, root.getWidth() / 960f);   // da pixel del telefono a pixel della TV
            switch (t) {
                case "move":
                    if (!pointerMode) { pointerMode = true; pointer.setVisibility(View.VISIBLE); }
                    remoteMove((float) m.optDouble("dx") * scale, (float) m.optDouble("dy") * scale);
                    break;
                case "click": click(); hideImeIfRemote(); break;
                case "rclick": onBackPressed(); break;
                case "scroll":
                    scrollBy((float) m.optDouble("dx") * scale, (float) m.optDouble("dy") * scale);
                    break;
                case "text": insertText(m.optString("s")); break;
                case "edit":
                    web.evaluateJavascript(Js.edit(Math.max(0, Math.min(500, m.optInt("d"))), m.optString("s")), null);
                    hideImeIfRemote();
                    break;
                case "go": openUrl(m.optString("u")); break;
                case "nav": remoteNav(m.optString("a")); break;
                case "zoom": changeZoom(m.optInt("d")); break;
                case "play": playVideo(m.optString("u"), null); break;
                case "seek":
                    if (PlayerActivity.instance != null) PlayerActivity.instance.command("seek", m.optInt("s"));
                    break;
                case "media": remoteMedia(m.optString("c")); break;
                case "key": remoteKey(m.optString("k")); break;
                default: break;
            }
        } catch (Exception ignored) {
        }
    }

    private void remoteNav(String a) {
        switch (a) {
            case "home": loadStart(); break;
            case "reload": web.reload(); break;
            case "back": onBackPressed(); break;
            case "fwd": if (web.canGoForward()) web.goForward(); break;
            default: break;
        }
    }

    private void remoteMedia(String c) {
        PlayerActivity p = PlayerActivity.instance;
        if (p != null) {
            p.command(c.equals("stop") ? "stop" : c.equals("toggle") ? "toggle" : "none", 0);
        } else if (c.equals("page")) {
            openPageVideo();
        } else if (c.equals("toggle")) {
            pageMedia("toggle");
        }
    }

    private void remoteKey(String k) {
        PlayerActivity p = PlayerActivity.instance;
        if (p != null) {
            switch (k) {
                case "left": p.command("seek", -10); return;
                case "right": p.command("seek", 30); return;
                case "ok": p.command("toggle", 0); return;
                case "back": p.command("stop", 0); return;
                default: break;
            }
        }
        float step = dp(11) * 2f;
        switch (k) {
            case "up": if (pointerMode) pointerKey(KeyEvent.KEYCODE_DPAD_UP, 0); else webKey(KeyEvent.KEYCODE_DPAD_UP); break;
            case "down": if (pointerMode) pointerKey(KeyEvent.KEYCODE_DPAD_DOWN, 0); else webKey(KeyEvent.KEYCODE_DPAD_DOWN); break;
            case "left": if (pointerMode) pointerKey(KeyEvent.KEYCODE_DPAD_LEFT, 0); else webKey(KeyEvent.KEYCODE_DPAD_LEFT); break;
            case "right": if (pointerMode) pointerKey(KeyEvent.KEYCODE_DPAD_RIGHT, 0); else webKey(KeyEvent.KEYCODE_DPAD_RIGHT); break;
            case "ok": if (pointerMode) { click(); hideImeIfRemote(); } else webKey(KeyEvent.KEYCODE_DPAD_CENTER); break;
            case "back": onBackPressed(); break;
            case "home": loadStart(); break;
            case "menu": showMenu(); break;
            case "pgup": scrollBy(0, -web.getHeight() * 0.8f); break;
            case "pgdn": scrollBy(0, web.getHeight() * 0.8f); break;
            case "bs": web.evaluateJavascript(Js.edit(1, ""), null); break;
            case "enter": webKey(KeyEvent.KEYCODE_ENTER); break;
            case "tab": webKey(KeyEvent.KEYCODE_TAB); break;
            default: break;
        }
    }

    // ------------------------------------------------------------------ varie

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private byte[] readAssetBytes(String name) throws java.io.IOException {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    private String readAssetText(String name) {
        try {
            return new String(readAssetBytes(name), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (server != null) server.stop();
        web.destroy();
        super.onDestroy();
    }
}
