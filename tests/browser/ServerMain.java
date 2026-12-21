package it.nascasa.browser;

import java.nio.file.*;

/** Avvia il server vero con la pagina vera e stampa ogni messaggio ricevuto (per il test con browser headless). */
public class ServerMain {
    public static void main(String[] a) throws Exception {
        byte[] page = Files.readAllBytes(Paths.get(a[0]));
        final RemoteServer[] holder = new RemoteServer[1];
        RemoteServer s = new RemoteServer("tok123", page, new RemoteServer.Listener() {
            public void onMessage(String t) { System.out.println("MSG " + t); System.out.flush(); }
            public void onClientConnected() { System.out.println("CONNECTED"); System.out.flush(); }
        });
        int port = s.start(Integer.parseInt(a[1]));
        s.broadcast("{\"url\":\"https://www.google.com/\",\"player\":false}");
        System.out.println("READY " + port); System.out.flush();
        Thread.sleep(60000);
    }
}
