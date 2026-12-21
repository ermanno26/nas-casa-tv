package it.nascasa.browser;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Set;

/** Blocco delle pubblicita': domini noti (rete) e pezzi di pagina pubblicitari (stile). */
final class Adblock {
    private final Set<String> hosts = new HashSet<>();
    volatile int blocked;
    volatile boolean enabled = true;

    /** Nasconde gli annunci di Google e i riquadri pubblicitari piu' comuni. */
    static final String CSS =
            "#tads,#tadsb,#bottomads,#tvcap,[data-text-ad],.uEierd,.commercial-unit-desktop-top,"
            + ".commercial-unit-desktop-rhs,.pla-unit,.cu-container,ins.adsbygoogle,[id^=google_ads_iframe],"
            + "iframe[src*='doubleclick.net'],iframe[src*='googlesyndication'],div[id^='div-gpt-ad'],"
            + "[data-google-query-id],.ad-banner,.advert,.adsbox{display:none!important}";

    Adblock(Context c) {
        try (InputStream in = c.getAssets().open("blocklist.txt")) {
            load(new InputStreamReader(in, "UTF-8"));
        } catch (Exception ignored) {
        }
    }

    Adblock(java.io.Reader list) {
        try {
            load(list);
        } catch (Exception ignored) {
        }
    }

    private void load(java.io.Reader rd) throws java.io.IOException {
        BufferedReader r = new BufferedReader(rd);
        String l;
        while ((l = r.readLine()) != null) {
            l = l.trim().toLowerCase();
            if (!l.isEmpty() && !l.startsWith("#")) hosts.add(l);
        }
    }

    int size() {
        return hosts.size();
    }

    /** Vero se l'host (o un suo dominio superiore) e' nell'elenco. */
    boolean isBlocked(String host) {
        if (!enabled || host == null) return false;
        String h = host.toLowerCase();
        if (h.startsWith("adservice.google.")) return true;
        while (true) {
            if (hosts.contains(h)) return true;
            int dot = h.indexOf('.');
            if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false; // non controllo il solo TLD
            h = h.substring(dot + 1);
        }
    }

    String injectJs() {
        return "(function(){if(document.getElementById('__noads'))return;var s=document.createElement('style');"
                + "s.id='__noads';s.textContent=\"" + CSS.replace("\"", "\\\"") + "\";"
                + "(document.head||document.documentElement).appendChild(s);})();";
    }
}
