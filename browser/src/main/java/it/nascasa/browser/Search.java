package it.nascasa.browser;

import java.net.URLEncoder;

/** Trasforma quello che scrivi in un indirizzo o in una ricerca. */
final class Search {
    private Search() {}

    static final String START = "file:///android_asset/start.html";
    static final String[] NAMES = {"Google", "DuckDuckGo", "Brave", "Startpage", "Bing"};
    static final String[] URLS = {
            "https://www.google.com/search?q=%s&hl=it&gl=it",
            "https://duckduckgo.com/?q=%s&kl=it-it",
            "https://search.brave.com/search?q=%s",
            "https://www.startpage.com/do/search?q=%s",
            "https://www.bing.com/search?q=%s&setlang=it"};

    static String resolve(String in, int engine) {
        String t = in.trim();
        if (t.isEmpty()) return START;
        if (t.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) return t;
        boolean noSpace = t.indexOf(' ') < 0;
        boolean host = noSpace && t.matches("(?i)^([a-z0-9-]+\\.)+[a-z]{2,}(:\\d+)?([/?#].*)?$");
        boolean ip = noSpace && t.matches("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?([/?#].*)?$");
        if (host) return "https://" + t;
        if (ip || (noSpace && t.matches("(?i)^localhost(:\\d+)?([/?#].*)?$"))) return "http://" + t;
        int e = Math.max(0, Math.min(URLS.length - 1, engine));
        try {
            return URLS[e].replace("%s", URLEncoder.encode(t, "UTF-8"));
        } catch (Exception x) {
            return URLS[0].replace("%s", t);
        }
    }
}
