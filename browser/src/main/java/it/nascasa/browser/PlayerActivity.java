package it.nascasa.browser;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

/**
 * Lettore video integrato (ExoPlayer, decodifica hardware). Senza barra: Sinistra/Destra = -10 s / +30 s,
 * OK = pausa, Su/Giu = mostra la barra. Si comanda anche dal telefono (scheda Video).
 */
public class PlayerActivity extends Activity {

    static final String EXTRA_URL = "url";
    static final String EXTRA_TITLE = "title";
    static volatile PlayerActivity instance;

    private PlayerView view;
    private ExoPlayer player;
    private TextView title;
    private TextView error;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        view = new PlayerView(this);
        view.setControllerShowTimeoutMs(4000);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));

        title = new TextView(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setBackgroundColor(0xB0000000);
        int p = (int) (getResources().getDisplayMetrics().density * 20);
        title.setPadding(p, p / 2, p, p / 2);
        root.addView(title, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        error = new TextView(this);
        error.setTextColor(Color.WHITE);
        error.setTextSize(22);
        error.setGravity(Gravity.CENTER);
        error.setBackgroundColor(0xCC000000);
        error.setPadding(p * 2, p, p * 2, p);
        error.setVisibility(View.GONE);
        root.addView(error, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        setContentView(root);
        instance = this;
    }

    @Override
    protected void onStart() {
        super.onStart();
        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url == null) {
            finish();
            return;
        }
        String t = getIntent().getStringExtra(EXTRA_TITLE);
        title.setText(t == null || t.isEmpty() ? url : t);
        player = new ExoPlayer.Builder(this)
                .setSeekBackIncrementMs(10000)
                .setSeekForwardIncrementMs(30000)
                .build();
        view.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException e) {
                error.setText("Impossibile riprodurre questo video.\n" + e.getErrorCodeName());
                error.setVisibility(View.VISIBLE);
            }
        });
        player.setMediaItem(MediaItem.fromUri(url));
        player.prepare();
        player.setPlayWhenReady(true);
        title.postDelayed(() -> title.setVisibility(View.GONE), 4000);
    }

    @Override
    protected void onStop() {
        if (player != null) {
            view.setPlayer(null);
            player.release();
            player = null;
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    /** Comandi dal telefono (thread principale). */
    void command(String c, int seconds) {
        if (player == null) return;
        switch (c) {
            case "toggle":
                if (player.isPlaying()) player.pause(); else player.play();
                break;
            case "play":
                player.play();
                break;
            case "pause":
                player.pause();
                break;
            case "seek":
                player.seekTo(Math.max(0, player.getCurrentPosition() + seconds * 1000L));
                break;
            case "stop":
                finish();
                break;
            default:
                break;
        }
        view.showController();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (player != null && !view.isControllerFullyVisible()) {
            boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
            switch (e.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (down) player.seekBack();
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (down) player.seekForward();
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                    if (down && e.getRepeatCount() == 0) {
                        if (player.isPlaying()) player.pause(); else player.play();
                        view.showController();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (down) view.showController();
                    return true;
                default:
                    break;
            }
        }
        return view.dispatchKeyEvent(e) || super.dispatchKeyEvent(e);
    }
}
