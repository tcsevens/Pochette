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

    public ServiceSetupServer(MusicServices s) { services = s; }

    public String url(MusicServices.Service v) { return "http://" + LocalNet.ip() + ":" + port + "/" + token + "/" + v.slug; }
    public MusicServices services() { return services; }
    /** The service on screen; the others are not served. */
    public synchronized void current(MusicServices.Service v) { current = v; link = ""; failed = ""; }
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
        String[] l = b.toString().split(" ");
        String path = l.length > 1 ? l[1] : "";
        MusicServices.Service v = current;
        if (v == null || !path.equals("/" + token + "/" + v.slug)) { page(c, T.t("Scanne le QR code affiché sur la télé.")); return; }
        if (services.authorised(v)) { page(c, v.name + " : " + T.t("C'est connecté")); return; }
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

    private synchronized String link(MusicServices.Service v) throws Exception {
        long now = System.nanoTime() / 1000000;
        if (link.length() > 0 && services.waiting(v) && now - linkAt < KEEP_MS) return link;
        link = services.link(v);
        linkAt = now;
        return link;
    }

    private static void page(Socket c, String text) throws Exception {
        byte[] d = ("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Pochette</title><style>"
                + "body{font-family:sans-serif;background:#16102e;color:#fff;margin:0;padding:24px;font-size:20px;line-height:1.45}h1{font-size:24px}</style></head><body><h1>Pochette</h1><p>"
                + text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</p></body></html>").getBytes("UTF-8");
        OutputStream o = c.getOutputStream();
        o.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Length: " + d.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        o.write(d);
        o.flush();
    }
}
