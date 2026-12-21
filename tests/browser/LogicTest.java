package it.nascasa.browser;

import java.io.*;
import java.nio.file.*;

public class LogicTest {
    static int fails = 0;
    static void eq(Object a, Object b, String m) { if (!a.equals(b)) { fails++; System.out.println("FAIL " + m + ": " + a + " != " + b); } }
    public static void main(String[] a) throws Exception {
        eq(Search.resolve("gatti simpatici", 0), "https://www.google.com/search?q=gatti+simpatici&hl=it&gl=it", "ricerca");
        eq(Search.resolve("youtube.com", 0), "https://youtube.com", "dominio");
        eq(Search.resolve("it.wikipedia.org/wiki/Gatto", 0), "https://it.wikipedia.org/wiki/Gatto", "dominio+path");
        eq(Search.resolve("http://192.168.1.28:5005/x", 0), "http://192.168.1.28:5005/x", "url completo");
        eq(Search.resolve("192.168.1.28:8080", 0), "http://192.168.1.28:8080", "ip");
        eq(Search.resolve("localhost:3000", 0), "http://localhost:3000", "localhost");
        eq(Search.resolve("meteo milano", 1), "https://duckduckgo.com/?q=meteo+milano&kl=it-it", "ddg");
        eq(Search.resolve("a&b=c", 0), "https://www.google.com/search?q=a%26b%3Dc&hl=it&gl=it", "caratteri speciali");
        eq(Search.resolve("   ", 0), Search.START, "vuoto");
        eq(Search.resolve("prezzo 3.5 euro", 0).startsWith("https://www.google.com/search"), true, "numeri con spazio");

        Adblock ab = new Adblock(new FileReader(a[0]));
        eq(ab.isBlocked("doubleclick.net"), true, "doubleclick");
        eq(ab.isBlocked("securepubads.g.doubleclick.net"), true, "sottodominio");
        eq(ab.isBlocked("pagead2.googlesyndication.com"), true, "pagead");
        eq(ab.isBlocked("adservice.google.it"), true, "adservice it");
        eq(ab.isBlocked("www.google.com"), false, "google ok");
        eq(ab.isBlocked("www.youtube.com"), false, "youtube ok");
        eq(ab.isBlocked("it.wikipedia.org"), false, "wikipedia ok");
        eq(ab.isBlocked("fonts.gstatic.com"), false, "font ok");
        eq(ab.isBlocked("cdn.jsdelivr.net"), false, "cdn ok");
        eq(ab.isBlocked("com"), false, "tld");
        System.out.println("adblock: " + ab.size() + " domini");

        String[] tests = {"ciao", "a\"b'c\\d\nfine </script> \u2028", "caff\u00e8 \ud83d\ude00"};
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < tests.length; i++) sb.append(i > 0 ? "," : "").append(Js.quote(tests[i]));
        Files.write(Paths.get(a[1]), (sb + "]").getBytes("UTF-8"));
        Files.write(Paths.get(a[2]), Js.insertText("X\"y'z").getBytes("UTF-8"));
        Files.write(Paths.get(a[3]), Js.scroll(300f, 200f, 0f, 120f, 1000f).getBytes("UTF-8"));
        System.out.println(fails == 0 ? "LOGIC OK" : "LOGIC FAIL " + fails);
    }
}
