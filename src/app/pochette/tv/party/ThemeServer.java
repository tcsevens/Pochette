package app.pochette.tv.party;

import app.pochette.tv.core.LocalNet;
import app.pochette.tv.roles.Theme;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.List;

/**
 * The page of « Mes thèmes » on the local network (phone or computer): export a theme as a .infiltrators file,
 * import one, delete one of the owner's. Runs only while its screen is open on the TV.
 */
public final class ThemeServer {
    private ServerSocket server;
    private volatile boolean running;
    private volatile int changes;                 // imports and deletions since start (the menu reloads its tiles)
    private volatile String last = "", error = "";
    private int port;

    public boolean isRunning() { return running; }
    public int changes() { return changes; }
    /** Name of the last theme received, "" if none. */
    public String last() { return last; }
    public String error() { return error; }
    public String url() { return "http://" + LocalNet.ip() + ":" + port; }

    public synchronized boolean start() {
        if (running) return true;
        for (int p = 8090; p < 8100; p++) {
            try { server = new ServerSocket(p); port = p; break; } catch (Exception ignored) { server = null; }
        }
        if (server == null) return false;
        changes = 0; last = ""; error = "";
        running = true;
        Thread t = new Thread(new Runnable() { @Override public void run() { loop(); } }, "pochette-themes");
        t.setDaemon(true);
        t.start();
        return true;
    }

    public synchronized void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        server = null;
    }

    private void loop() {
        while (running) {
            try {
                final Socket s = server.accept();
                s.setSoTimeout(20000);
                new Thread(new Runnable() {
                    @Override public void run() {
                        try { handle(s); } catch (Exception e) { app.pochette.tv.core.Journal.w("Thèmes", e); }
                        try { s.close(); } catch (Exception ignored) { }
                    }
                }).start();
            } catch (Exception e) {
                if (!running) break;
            }
        }
    }

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0 && c != '\n') if (c != '\r') b.write(c);
        return b.toString("UTF-8");
    }

    private static String param(String path, String key) {
        int q = path.indexOf('?');
        if (q < 0) return null;
        for (String kv : path.substring(q + 1).split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(key)) try { return URLDecoder.decode(kv.substring(e + 1), "UTF-8"); } catch (Exception ex) { return null; }
        }
        return null;
    }

    private static String js(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    private void reply(OutputStream out, String status, String type, byte[] b, String extra) throws Exception {
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length + "\r\nCache-Control: no-store\r\n"
                + extra + "Connection: close\r\n\r\n").getBytes("UTF-8"));
        out.write(b);
        out.flush();
    }

    private void json(OutputStream out, String body) throws Exception { reply(out, "200 OK", "application/json; charset=utf-8", body.getBytes("UTF-8"), ""); }

    private void handle(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        String line = readLine(in);
        if (line.length() == 0) return;
        String[] rl = line.split(" ");
        String method = rl[0], path = rl.length > 1 ? rl[1] : "/";
        long len = 0;
        String h;
        while ((h = readLine(in)).length() > 0) if (h.toLowerCase().startsWith("content-length:")) len = Long.parseLong(h.substring(15).trim());
        OutputStream out = s.getOutputStream();
        if (path.startsWith("/list")) {
            StringBuilder b = new StringBuilder("[");
            for (String id : ThemeStore.BUILT_IN) b.append(b.length() > 1 ? "," : "").append("{\"id\":").append(js(id)).append(",\"name\":").append(js(ThemeStore.name(id))).append(",\"builtin\":true}");
            for (String[] t : ThemeStore.mine()) b.append(b.length() > 1 ? "," : "").append("{\"id\":").append(js(t[0])).append(",\"name\":").append(js(t[1])).append(",\"builtin\":false}");
            json(out, b.append("]").toString());
        } else if (path.startsWith("/export/")) {
            String id = path.substring(8).replaceAll("[^a-z0-9_].*", "");
            byte[] b = ThemeStore.bytes(id);
            if (b == null) { reply(out, "404 Not Found", "text/plain", "no".getBytes("UTF-8"), ""); return; }
            reply(out, "200 OK", "application/zip", b, "Content-Disposition: attachment; filename=\"" + id + ".infiltrators\"\r\n");
        } else if ("POST".equals(method) && path.startsWith("/import")) {
            if (len <= 0 || len > Theme.MAX_FILE) { json(out, "{\"ok\":false,\"error\":" + js("Fichier vide ou trop gros (25 Mo maximum).") + "}"); return; }
            byte[] b = new byte[(int) len];
            int got = 0;
            while (got < len) { int n = in.read(b, got, (int) len - got); if (n < 0) break; got += n; }
            if (got < len) { json(out, "{\"ok\":false,\"error\":" + js("Envoi interrompu, réessaie.") + "}"); return; }
            String rep = param(path, "replace");
            try {
                Theme t = Theme.read(b);
                if (rep == null && ThemeStore.exists(t.id)) {           // ask the owner: replace it or keep both
                    json(out, "{\"ok\":false,\"exists\":true,\"name\":" + js(t.name) + "}");
                    return;
                }
                t = ThemeStore.add(b, "1".equals(rep));
                last = t.name; error = ""; changes++;
                json(out, "{\"ok\":true,\"name\":" + js(t.name) + ",\"images\":" + t.imageSlots().size() + "}");
            } catch (IllegalArgumentException e) {
                error = "Fichier refusé";
                json(out, "{\"ok\":false,\"error\":" + js("Ce fichier n'est pas un thème valide : " + e.getMessage()) + "}");
            }
        } else if (path.startsWith("/help/")) {
            byte[] im = ThemeStore.helpImage(path.substring(6).replaceAll("[^a-z0-9.-]", ""));
            if (im == null) { reply(out, "404 Not Found", "text/plain", "no".getBytes("UTF-8"), ""); return; }
            reply(out, "200 OK", "image/jpeg", im, "");
        } else if (path.startsWith("/base")) {
            json(out, ThemeStore.baseJson());
        } else if (path.startsWith("/spec")) {
            json(out, Theme.specJson());
        } else if (path.startsWith("/theme")) {
            byte[] z = ThemeStore.bytes(String.valueOf(param(path, "id")));
            if (z == null) { reply(out, "404 Not Found", "text/plain", "no".getBytes("UTF-8"), ""); return; }
            Theme t = Theme.read(z);
            String j = "{\"builtin\":" + ThemeStore.builtIn(t.id) + ",\"images\":" + slotsJson(t) + ",\"theme\":" + t.json() + "}";
            json(out, j);
        } else if (path.startsWith("/img")) {
            byte[] z = ThemeStore.bytes(String.valueOf(param(path, "id")));
            byte[] im = z == null ? null : Theme.read(z).image(String.valueOf(param(path, "slot")));
            if (im == null) { reply(out, "404 Not Found", "text/plain", "no".getBytes("UTF-8"), ""); return; }
            reply(out, "200 OK", (im[0] & 0xFF) == 0x89 ? "image/png" : im.length > 12 && im[8] == 'W' ? "image/webp" : "image/jpeg", im, "");
        } else if ("POST".equals(method) && (path.startsWith("/copy") || path.startsWith("/create") || path.startsWith("/save") || path.startsWith("/setimg") || path.startsWith("/delimg"))) {
            byte[] b = new byte[(int) Math.max(0, Math.min(len, Theme.MAX_FILE))];
            int got = 0;
            while (got < b.length) { int n = in.read(b, got, b.length - got); if (n < 0) break; got += n; }
            String id = String.valueOf(param(path, "id"));
            try {
                if (path.startsWith("/copy")) {
                    Theme t = "1".equals(param(path, "blank")) ? ThemeStore.blank(String.valueOf(param(path, "name"))) : ThemeStore.copy(id, param(path, "name"));
                    changes++; last = t.name;
                    json(out, "{\"ok\":true,\"id\":" + js(t.id) + "}");
                    return;
                }
                if (path.startsWith("/create")) {
                    Theme t = ThemeStore.fromJson(new String(b, 0, got, "UTF-8"));
                    changes++; last = t.name;
                    json(out, "{\"ok\":true,\"id\":" + js(t.id) + "}");
                    return;
                }
                if (path.startsWith("/save")) ThemeStore.saveJson(id, new String(b, 0, got, "UTF-8"));
                else if (path.startsWith("/setimg")) ThemeStore.image(id, String.valueOf(param(path, "slot")), java.util.Arrays.copyOf(b, got));
                else ThemeStore.image(id, String.valueOf(param(path, "slot")), null);
                changes++;
                json(out, "{\"ok\":true}");
            } catch (IllegalArgumentException e) {
                json(out, "{\"ok\":false,\"error\":" + js(String.valueOf(e.getMessage())) + "}");
            }
        } else if ("POST".equals(method) && path.startsWith("/del")) {
            String id = param(path, "id");
            if (id != null && !ThemeStore.builtIn(id)) { ThemeStore.delete(id); changes++; }
            json(out, "{\"ok\":true}");
        } else {
            reply(out, "200 OK", "text/html; charset=utf-8", ThemeStore.editorPage().getBytes("UTF-8"), "");
        }
    }

    private static String slotsJson(Theme t) {
        StringBuilder b = new StringBuilder("[");
        for (String sl : t.imageSlots()) b.append(b.length() > 1 ? "," : "").append('"').append(sl).append('"');
        return b.append("]").toString();
    }
}
