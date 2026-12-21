package it.nascasa.browser;

import android.os.Build;
import android.os.Bundle;
import android.webkit.WebView;

/** "Musica TV": Apple Music a misura di televisore. Stessa app del browser, con la sua icona e un processo a parte. */
public class MusicActivity extends MainActivity {
    @Override
    protected boolean music() {
        return true;
    }

    @Override
    protected void onCreate(Bundle b) {
        // cookie e accesso separati dal browser (processo ":music")
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                WebView.setDataDirectorySuffix("music");
            } catch (Exception ignored) {
            }
        }
        super.onCreate(b);
    }
}
