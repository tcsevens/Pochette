package app.pochette.tv.party;

import app.pochette.tv.core.Journal;
import app.pochette.tv.core.LocalNet;
import app.pochette.tv.core.T;
import app.pochette.tv.sonos.MusicServices;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.SecureRandom;

/**
 * Behind the QR codes of the music services: each code sends the phone straight to the authorisation page of one service.
 * Runs only while its screen is open; its address holds a secret, new each time.
 */
public final class ServiceSetupServer {
    /** A page is given again this long: scanning twice, or going back on the phone, must not spoil the code under way. */
    private static final long KEEP_MS = 8 * 60000L;
    private final MusicServices services;
    private final String token = Long.toHexString(new SecureRandom().nextLong() | 0x1000000000000000L);
    private volatile ServerSocket server;
    private int port;
    private volatile MusicServices.Service current;
    private volatile boolean checking;
    private volatile String failed = "";
    private String link = "";
    private long linkAt;
    /** Opened to change the server already connected. */
    private final boolean edit;
    private volatile boolean saved;
    /** The servers seen on the home network; null while looking. */
    private volatile java.util.List<String> found;
    private boolean looking;

    public ServiceSetupServer(MusicServices s) { this(s, false); }
    public ServiceSetupServer(MusicServices s, boolean edit) { services = s; this.edit = edit; }
    public boolean edit() { return edit; }
    /** The service on screen is connected (again, when it is being changed). */
    public boolean connected(MusicServices.Service v) { return edit ? saved : services.authorised(v); }
    /** The address of the server found by itself; "" when there is none, null while looking. */
    public String foundAt() { java.util.List<String> f = found; return f == null ? null : f.isEmpty() ? "" : f.get(0); }

    private synchronized void look() {
        if (looking) return;
        looking = true;
        daemon(new Runnable() { @Override public void run() { found = app.pochette.tv.sonos.Subsonic.find(); } });
    }

    public String url(MusicServices.Service v) { return "http://" + LocalNet.ip() + ":" + port + "/" + token + "/" + v.slug; }
    public MusicServices services() { return services; }
    /** The service on screen; the others are not served. */
    public synchronized void current(MusicServices.Service v) { current = v; link = ""; failed = ""; if (v != null && v.local()) look(); }
    /** The service gave no page. */
    public String failed() { return failed; }
    public boolean checking() { return checking; }

    public synchronized boolean start() {
        for (int p = 8090; p < 8110 && server == null; p++) {
            try { server = new ServerSocket(p); port = p; } catch (Exception ignored) { /* taken: next one */ }
        }
        final ServerSocket s = server;
        if (s == null) return false;
        services.scanLater();
        daemon(new Runnable() { @Override public void run() { loop(s); } });
        daemon(new Runnable() { @Override public void run() { ask(s); } });
        return true;
    }

    public void stop() {
        MusicServices.Service v = current;
        if (v != null) services.cancel(v);
        try { if (server != null) server.close(); } catch (Exception ignored) { /* closed */ }
    }

    private static void daemon(Runnable r) { Thread t = new Thread(r, "pochette-authorise"); t.setDaemon(true); t.start(); }

    /** The owner says it is accepted. */
    public void check(final MusicServices.Service v) {
        if (checking) return;
        checking = true;
        daemon(new Runnable() { @Override public void run() { try { services.check(v, true); } finally { checking = false; } } });
    }

    /** Asks the service on screen, every 4 s, whether the owner said yes. */
    private void ask(ServerSocket s) {
        while (!s.isClosed()) {
            MusicServices.Service v = current;
            if (v != null && !v.byHand && services.waiting(v)) services.check(v, false);
            android.os.SystemClock.sleep(4000);
        }
    }

    private void loop(ServerSocket s) {
        while (!s.isClosed()) {
            try {
                final Socket c = s.accept();
                daemon(new Runnable() { @Override public void run() {
                    try { c.setSoTimeout(5000); answer(c); } catch (Exception e) { Journal.w("Serveur", e); }
                    finally { try { c.close(); } catch (Exception ignored) { /* closed */ } }
                } });
            } catch (Exception ignored) { /* closed, or next visitor */ }
        }
    }

    private void answer(Socket c) throws Exception {
        InputStream in = c.getInputStream();
        StringBuilder b = new StringBuilder();
        int x;
        while (b.length() < 16000 && b.indexOf("\r\n\r\n") < 0 && (x = in.read()) >= 0) b.append((char) x);
        String head = b.toString();
        String[] l = head.split(" ");
        String path = l.length > 1 ? l[1] : "";
        MusicServices.Service v = current;
        if (v == null || !path.equals("/" + token + "/" + v.slug)) { page(c, T.t("Scanne le QR code affiché sur la télé.")); return; }
        if (connected(v)) { page(c, v.name + " : " + T.t("C'est connecté")); return; }
        if (v.local()) { own(c, in, head); return; }
        String to;
        try { to = link(v); failed = ""; }
        catch (Exception e) {
            Journal.w("Services", v.name + " page: " + e.getMessage());
            failed = v.slug;
            page(c, v.name + " : " + T.t("ce service n'a pas donné de page d'autorisation. Réessaie dans un instant."));
            return;
        }
        if (to.indexOf('\r') >= 0 || to.indexOf('\n') >= 0) throw new Exception("bad address");
        c.getOutputStream().write(("HTTP/1.1 302 Found\r\nLocation: " + to + "\r\nReferrer-Policy: no-referrer\r\nCache-Control: no-store\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
    }

    /** The owner's own server: its address and a login, typed on the phone. */
    private void own(Socket c, InputStream in, String head) throws Exception {
        String address = "", user = "", error = "";
        if (head.startsWith("POST ")) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)\r\ncontent-length: *(\\d{1,5})\r\n").matcher(head);
            byte[] d = new byte[m.find() ? Math.min(8000, Integer.parseInt(m.group(1))) : 0];
            int n = 0, x;
            while (n < d.length && (x = in.read(d, n, d.length - n)) > 0) n += x;
            String pass = "";
            for (String p : new String(d, 0, n, "UTF-8").split("&")) {
                int e = p.indexOf('=');
                if (e < 0) continue;
                String val = java.net.URLDecoder.decode(p.substring(e + 1), "UTF-8");
                if (p.startsWith("a=")) address = val; else if (p.startsWith("u=")) user = val; else if (p.startsWith("p=")) pass = val;
            }
            error = services.connect(address, user, pass);
            if (error == null) { saved = true; page(c, "Navidrome : " + T.t("C'est connecté")); return; }
        }
        String note = "", others = "";
        if (error.length() == 0) {
            for (int i = 0; i < 80 && found == null; i++) android.os.SystemClock.sleep(50);     // still looking: a moment more
            String at = foundAt();
            if (edit) { address = services.typed()[0]; user = services.typed()[1]; }
            else if (at != null && at.length() > 0) { address = at; note = T.t("Serveur trouvé sur ton réseau. Tu peux changer l'adresse."); }
            else note = T.t("Aucun serveur trouvé tout seul : entre son adresse.");
        }
        java.util.List<String> f = found;
        if (f != null) for (String a : f) others += "<option value=\"" + esc(a) + "\">";
        html(c, "<h1>Navidrome</h1>" + (note.length() == 0 ? "" : "<p class=\"n\">" + esc(note) + "</p>")
                + (error.length() == 0 ? "" : "<p class=\"e\">" + esc(error) + "</p>")
                + "<form method=\"post\"><label>" + esc(T.t("Adresse du serveur")) + "<input name=\"a\" list=\"l\" required autocapitalize=\"off\" autocorrect=\"off\" spellcheck=\"false\" inputmode=\"url\" placeholder=\"192.168.1.20:4533\" value=\"" + esc(address)
                + "\"></label><label>" + esc(T.t("Nom d'utilisateur")) + "<input name=\"u\" required autocapitalize=\"off\" autocorrect=\"off\" spellcheck=\"false\" value=\"" + esc(user)
                + "\"></label><label>" + esc(T.t("Mot de passe")) + "<input name=\"p\" type=\"password\" required autocapitalize=\"off\" autocorrect=\"off\"></label><label class=\"c\"><input type=\"checkbox\" onclick=\"this.form.p.type=this.checked?'text':'password'\">"
                + esc(T.t("Afficher le mot de passe")) + "</label><datalist id=\"l\">" + others + "</datalist><button>" + esc(T.t("Se connecter")) + "</button></form><p class=\"n\">"
                + esc(T.t("Un compte réservé à Pochette, sans droits d'administrateur, est le plus sûr. Rends tes playlists publiques dans Navidrome pour que ce compte les voie.")) + "</p>");
    }

    private synchronized String link(MusicServices.Service v) throws Exception {
        long now = System.nanoTime() / 1000000;
        if (link.length() > 0 && services.waiting(v) && now - linkAt < KEEP_MS) return link;
        link = services.link(v);
        linkAt = now;
        return link;
    }

    private static void page(Socket c, String text) throws Exception {
        html(c, "<h1>Pochette</h1><p>" + esc(text) + "</p>");
    }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }

    private static void html(Socket c, String body) throws Exception {
        byte[] d = ("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Pochette</title><style>"
                + "body{font-family:sans-serif;background:#16102e;color:#fff;margin:0;padding:24px;font-size:20px;line-height:1.45}h1{font-size:24px}label{display:block;margin:18px 0}input,button{display:block;box-sizing:border-box;width:100%;margin-top:6px;padding:14px;font-size:18px;border-radius:10px;border:0}"
                + "button{background:#f2c66b;color:#16102e;font-weight:bold}.c{display:flex;align-items:center;font-size:17px}.c input{width:24px;height:24px;margin:0 12px 0 0}.e{color:#ff7a5c}.n{font-size:15px;opacity:.75}</style></head><body>"
                + body + "</body></html>").getBytes("UTF-8");
        OutputStream o = c.getOutputStream();
        o.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Length: " + d.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        o.write(d);
        o.flush();
    }
}
