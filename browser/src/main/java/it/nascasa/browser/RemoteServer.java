package it.nascasa.browser;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Mini server per il telecomando sul telefono, senza librerie esterne:
 *  - GET /?k=CODICE   -> la pagina del telecomando (remote.html)
 *  - WebSocket /ws?k=CODICE -> comandi dal telefono (testo JSON) e stato verso il telefono.
 * Funziona solo sulla rete di casa; il CODICE (dentro il QR) impedisce ad altri dispositivi di comandare la TV.
 */
final class RemoteServer {

    interface Listener {
        /** Un messaggio di testo dal telefono (thread del client). */
        void onMessage(String text);

        /** Un telefono si e' appena collegato. */
        void onClientConnected();
    }

    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    private final String token;
    private final Listener listener;
    private final byte[] page;
    private final List<Client> clients = new CopyOnWriteArrayList<>();
    private volatile ServerSocket server;
    private volatile boolean running;
    private volatile String lastState = "{}";

    RemoteServer(String token, byte[] page, Listener listener) {
        this.token = token;
        this.page = page;
        this.listener = listener;
    }

    /** Avvia sulla porta indicata (o su una libera se occupata). Restituisce la porta effettiva. */
    int start(int preferred) throws IOException {
        try {
            server = new ServerSocket(preferred, 16);
        } catch (IOException busy) {
            server = new ServerSocket(0, 16);
        }
        running = true;
        Thread t = new Thread(this::acceptLoop, "remote-accept");
        t.setDaemon(true);
        t.start();
        return server.getLocalPort();
    }

    void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        for (Client c : clients) c.close();
        clients.clear();
    }

    int clientCount() {
        return clients.size();
    }

    /** Manda lo stato (JSON) a tutti i telefoni collegati. */
    void broadcast(String json) {
        lastState = json;
        for (Client c : clients) c.send(json);
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = server.accept();
                s.setTcpNoDelay(true);
                Thread t = new Thread(() -> handle(s), "remote-conn");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (!running) return;
            }
        }
    }

    private void handle(Socket s) {
        try {
            s.setSoTimeout(15000);
            InputStream in = new BufferedInputStream(s.getInputStream(), 4096);
            OutputStream out = s.getOutputStream();
            String requestLine = readLine(in);
            if (requestLine == null) {
                s.close();
                return;
            }
            Map<String, String> h = new HashMap<>();
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int c = line.indexOf(':');
                if (c > 0) h.put(line.substring(0, c).trim().toLowerCase(), line.substring(c + 1).trim());
            }
            String[] parts = requestLine.split(" ");
            String target = parts.length > 1 ? parts[1] : "/";
            String path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) {
                path = target.substring(0, q);
                query = target.substring(q + 1);
            }
            boolean ok = token.equals(param(query, "k"));

            if ("websocket".equalsIgnoreCase(h.get("upgrade")) && path.equals("/ws")) {
                if (!ok) {
                    reply(out, 403, "text/plain; charset=utf-8", "Codice non valido".getBytes(StandardCharsets.UTF_8));
                    s.close();
                    return;
                }
                String key = h.get("sec-websocket-key");
                String accept = base64(MessageDigest.getInstance("SHA-1")
                        .digest((key + GUID).getBytes(StandardCharsets.US_ASCII)));
                String resp = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n";
                out.write(resp.getBytes(StandardCharsets.US_ASCII));
                out.flush();
                s.setSoTimeout(0);
                Client c = new Client(s, out);
                clients.add(c);
                c.send(lastState);
                listener.onClientConnected();
                try {
                    c.readLoop(in);
                } finally {
                    clients.remove(c);
                    c.close();
                }
                return;
            }

            if (path.equals("/") || path.equals("/index.html")) {
                if (!ok) {
                    String msg = "<meta name=viewport content='width=device-width'><body style='font:20px sans-serif;"
                            + "background:#111;color:#eee;padding:32px'>Apri il telecomando <b>dal codice QR</b> "
                            + "che compare sulla TV (Menu &rsaquo; Telecomando dal telefono).";
                    reply(out, 403, "text/html; charset=utf-8", msg.getBytes(StandardCharsets.UTF_8));
                } else {
                    reply(out, 200, "text/html; charset=utf-8", page);
                }
            } else {
                reply(out, 404, "text/plain; charset=utf-8", "Non trovato".getBytes(StandardCharsets.UTF_8));
            }
            s.close();
        } catch (Exception e) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void reply(OutputStream out, int code, String type, byte[] body) throws IOException {
        String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " Error") + "\r\nContent-Type: " + type
                + "\r\nContent-Length: " + body.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private static String param(String query, String name) {
        for (String kv : query.split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(name)) {
                try {
                    return URLDecoder.decode(kv.substring(e + 1), "UTF-8");
                } catch (Exception x) {
                    return "";
                }
            }
        }
        return "";
    }

    static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        boolean any = false;
        while ((c = in.read()) >= 0) {
            any = true;
            if (c == '\n') break;
            if (c != '\r') sb.append((char) c);
            if (sb.length() > 8192) throw new IOException("riga troppo lunga");
        }
        return any ? sb.toString() : null;
    }

    static String base64(byte[] b) {
        final String t = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length; i += 3) {
            int n = (b[i] & 255) << 16 | (i + 1 < b.length ? (b[i + 1] & 255) << 8 : 0) | (i + 2 < b.length ? b[i + 2] & 255 : 0);
            sb.append(t.charAt(n >> 18 & 63)).append(t.charAt(n >> 12 & 63));
            sb.append(i + 1 < b.length ? t.charAt(n >> 6 & 63) : '=');
            sb.append(i + 2 < b.length ? t.charAt(n & 63) : '=');
        }
        return sb.toString();
    }

    private final class Client {
        private final Socket socket;
        private final OutputStream out;

        Client(Socket s, OutputStream out) {
            this.socket = s;
            this.out = out;
        }

        void readLoop(InputStream in) throws IOException {
            ByteArrayOutputStream msg = new ByteArrayOutputStream();
            int msgOp = 0;
            while (running) {
                int b0 = in.read();
                if (b0 < 0) return;
                int b1 = in.read();
                if (b1 < 0) return;
                int op = b0 & 15;
                boolean fin = (b0 & 128) != 0;
                boolean masked = (b1 & 128) != 0;
                long len = b1 & 127;
                if (len == 126) len = (in.read() << 8) | in.read();
                else if (len == 127) {
                    len = 0;
                    for (int i = 0; i < 8; i++) len = (len << 8) | in.read();
                }
                if (len > 1_000_000) return;
                byte[] mask = new byte[4];
                if (masked) readFully(in, mask, 4);
                byte[] data = new byte[(int) len];
                readFully(in, data, data.length);
                if (masked) for (int i = 0; i < data.length; i++) data[i] ^= mask[i & 3];

                if (op == 8) return;                       // chiusura
                if (op == 9) { sendFrame(10, data); continue; } // ping -> pong
                if (op == 10) continue;
                if (op == 1 || op == 2) { msg.reset(); msgOp = op; }
                msg.write(data);
                if (fin) {
                    if (msgOp == 1) listener.onMessage(new String(msg.toByteArray(), StandardCharsets.UTF_8));
                    msg.reset();
                }
            }
        }

        void send(String text) {
            try {
                sendFrame(1, text.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                close();
            }
        }

        private synchronized void sendFrame(int op, byte[] d) throws IOException {
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            f.write(0x80 | op);
            if (d.length < 126) f.write(d.length);
            else if (d.length < 65536) { f.write(126); f.write(d.length >> 8); f.write(d.length & 255); }
            else {
                f.write(127);
                for (int i = 7; i >= 0; i--) f.write((int) ((long) d.length >> (8 * i)) & 255);
            }
            f.write(d);
            out.write(f.toByteArray());
            out.flush();
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
            clients.remove(this);
        }
    }

    private static void readFully(InputStream in, byte[] b, int n) throws IOException {
        int off = 0;
        while (off < n) {
            int r = in.read(b, off, n - off);
            if (r < 0) throw new IOException("connessione chiusa");
            off += r;
        }
    }

    /** Indirizzi della TV utili per il QR (primo IPv4 di rete locale). */
    static String localIp() {
        try {
            for (java.util.Enumeration<java.net.NetworkInterface> e = java.net.NetworkInterface.getNetworkInterfaces();
                 e.hasMoreElements(); ) {
                java.net.NetworkInterface ni = e.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (java.util.Enumeration<InetAddress> a = ni.getInetAddresses(); a.hasMoreElements(); ) {
                    InetAddress ia = a.nextElement();
                    if (ia instanceof java.net.Inet4Address && ia.isSiteLocalAddress()) return ia.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
