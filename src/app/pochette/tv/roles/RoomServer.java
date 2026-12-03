package app.pochette.tv.roles;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;

/**
 * Local web server of the hidden-role game: one page for every phone, each with its own token. Same approach as
 * the party server (plain sockets, ports 8090-8109), but for up to ten players. Pure Java so it can be tested on
 * the JVM; the Android side passes the page and the LAN address.
 *
 * <pre>
 * GET  /                      the phone page (it finds its token in localStorage)
 * GET  /who                   stage and players (to join or to take a seat back)
 * POST /join          body    name → token, or "no"
 * GET  /s?t=TOKEN             state of that player (JSON), or "no" when the token is unknown
 * POST /a?t=TOKEN&a=..&v=..   an action → "ok" or "no"
 * POST /claim?s=SEAT          ask to take a seat back → request id, or "no"
 * GET  /claim?c=ID            "wait", "no" or "ok:TOKEN"
 * POST /unclaim?c=ID          give up the request
 * GET  /f/NAME                a file added with {@link #addFile} (fonts of the page)
 * </pre>
 */
public final class RoomServer {
    public static final int FIRST_PORT = 8090, LAST_PORT = 8109;

    private final Room room;
    private final String page;
    private ServerSocket server;
    private volatile boolean running;
    private int port;
    private Thread acceptor;
    private final java.util.Map<String, byte[]> files = new java.util.HashMap<>();
    private final java.util.Map<String, String> types = new java.util.HashMap<>();

    public RoomServer(Room room, String page) {
        this.room = room;
        this.page = page;
    }

    /** Starts on {@code preferred} if free (to keep the same address after a resume), else the first free port. */
    public boolean start(int preferred) {
        if (running) return true;
        server = null;
        // The old socket may take a moment to be released after a stop: try the preferred port a few times.
        for (int tries = 0; server == null && tries < 10 && preferred >= FIRST_PORT && preferred <= LAST_PORT; tries++) {
            server = open(preferred);
            if (server == null) try { Thread.sleep(100); } catch (InterruptedException e) { break; }
        }
        for (int p = FIRST_PORT; server == null && p <= LAST_PORT; p++) server = open(p);
        if (server == null) return false;
        running = true;
        acceptor = new Thread(new Runnable() { @Override public void run() { loop(); } }, "pochette-roles");
        acceptor.setDaemon(true);
        acceptor.start();
        return true;
    }

    /** Binds with SO_REUSEADDR so a resumed game gets its old port back even with connections still closing. */
    private ServerSocket open(int p) {
        try {
            ServerSocket ss = new ServerSocket();
            ss.setReuseAddress(true);
            ss.bind(new java.net.InetSocketAddress(p));
            port = p;
            return ss;
        } catch (Exception e) {
            return null;
        }
    }

    public void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        server = null;
        if (acceptor != null) {
            try { acceptor.join(1000); } catch (InterruptedException ignored) { }
            acceptor = null;
        }
    }

    public int port() { return port; }

    /** Serves {@code bytes} at /f/{@code name} (cached by the phone). */
    public void addFile(String name, String type, byte[] bytes) {
        files.put(name, bytes);
        types.put(name, type);
    }

    /** Address to show as text and QR code. */
    public String url(String lanIp) { return "http://" + lanIp + ":" + port + "/"; }

    // ------------------------------------------------------------------ http

    private void loop() {
        while (running) {
            try {
                final Socket s = server.accept();
                Thread t = new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            s.setSoTimeout(4000);
                            handle(s);
                        } catch (Exception ignored) {
                        } finally {
                            try { s.close(); } catch (Exception ignored) { }
                        }
                    }
                }, "pochette-roles-req");
                t.setDaemon(true);
                t.start();
            } catch (Exception e) {
                if (!running) break;
            }
        }
    }

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0 && c != '\n') {
            if (c != '\r') b.write(c);
            if (b.size() > 8192) throw new IllegalStateException("line too long");
        }
        return b.toString("UTF-8");
    }

    static String query(String path, String name) {
        int q = path.indexOf('?');
        if (q < 0) return "";
        for (String kv : path.substring(q + 1).split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(name)) {
                try { return URLDecoder.decode(kv.substring(e + 1), "UTF-8"); } catch (Exception x) { return ""; }
            }
        }
        return "";
    }

    static int intOr(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }

    private void handle(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        String line = readLine(in);
        if (line.length() == 0) return;
        String[] rl = line.split(" ");
        String method = rl[0], path = rl.length > 1 ? rl[1] : "/";
        int len = 0;
        String h;
        while ((h = readLine(in)).length() > 0) {
            if (h.toLowerCase().startsWith("content-length:")) len = intOr(h.substring(15).trim(), 0);
        }
        String body = "";
        if (len > 0 && len < 2000) {
            byte[] b = new byte[len];
            int got = 0;
            while (got < len) { int n = in.read(b, got, len - got); if (n < 0) break; got += n; }
            body = new String(b, 0, got, "UTF-8");
        }
        OutputStream out = s.getOutputStream();
        String p = path.contains("?") ? path.substring(0, path.indexOf('?')) : path;
        boolean post = "POST".equals(method);

        if ("/".equals(p)) { send(out, "text/html; charset=utf-8", page); return; }
        if (p.startsWith("/f/") && files.containsKey(p.substring(3))) {
            String n = p.substring(3);
            sendBytes(out, types.get(n), files.get(n), !"HEAD".equals(method));   // the Sonos may ask HEAD before fetching a sound
            return;
        }
        if ("/who".equals(p)) {
            send(out, "application/json", "{\"stage\":\"" + room.stage().name() + "\",\"players\":" + room.playersJson() + "}");
            return;
        }
        if (post && "/join".equals(p)) {
            String t = room.join(body);
            send(out, "text/plain", t == null ? "no" : t);
            return;
        }
        if ("/s".equals(p)) {
            int seat = room.seatOf(query(path, "t"));
            send(out, "application/json", seat < 0 ? "\"no\"" : room.state(seat));
            return;
        }
        if (post && "/a".equals(p)) {
            int seat = room.seatOf(query(path, "t"));
            boolean ok = seat >= 0 && room.act(seat, query(path, "a"), intOr(query(path, "v"), -1));
            send(out, "text/plain", ok ? "ok" : "no");
            return;
        }
        if (post && "/claim".equals(p)) {
            String id = room.claim(intOr(query(path, "s"), -1));
            send(out, "text/plain", id == null ? "no" : id);
            return;
        }
        if ("/claim".equals(p)) { send(out, "text/plain", room.claimStatus(query(path, "c"))); return; }
        if (post && "/unclaim".equals(p)) { room.cancelClaim(query(path, "c")); send(out, "text/plain", "ok"); return; }
        send(out, "text/plain", "no");
    }

    private static void send(OutputStream out, String type, String body) throws Exception {
        byte[] b = body.getBytes("UTF-8");
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: " + type + "\r\nCache-Control: no-store\r\nContent-Length: "
                + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        out.write(b);
        out.flush();
    }

    private static void sendBytes(OutputStream out, String type, byte[] b, boolean body) throws Exception {
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: " + type + "\r\nCache-Control: max-age=86400\r\nContent-Length: "
                + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        if (body) out.write(b);
        out.flush();
    }
}
