package app.pochette.tv.party;

import app.pochette.tv.core.LocalNet;
import app.pochette.tv.core.T;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;

/**
 * A small web page on the local network where the first name (and the age, if wanted) of the person celebrated by
 * a birthday ambiance is typed from a phone (typing with a remote is painful). Runs only while its screen is open.
 */
public final class BirthdayFormServer {

    /** Where the answer goes (the ambiance being edited). */
    public interface Target {
        String name();
        int age();
        void save(String name, int age);
    }

    private final Target target;
    private ServerSocket server;
    private volatile boolean running, saved;
    private int port;

    public BirthdayFormServer(Target target) { this.target = target; }

    public boolean isRunning() { return running; }
    /** The phone has sent the form. */
    public boolean saved() { return saved; }
    public String url() { return "http://" + LocalNet.ip() + ":" + port; }
    /** What was saved, for the TV screen. */
    public String savedText() {
        String n = target.name();
        if (n.length() == 0) return T.t("Anniversaire retiré de cette ambiance.");
        return n + (target.age() > 0 ? " · " + target.age() + " " + T.t("ans") : "");
    }

    public synchronized boolean start() {
        if (running) return true;
        for (int p = 8100; p < 8110; p++) {
            try { server = new ServerSocket(p); port = p; break; } catch (Exception e) { server = null; }
        }
        if (server == null) return false;
        saved = false;
        running = true;
        Thread t = new Thread(new Runnable() { @Override public void run() { loop(); } }, "pochette-birthday");
        t.setDaemon(true);
        t.start();
        return true;
    }

    public synchronized void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { /* already closed */ }
        server = null;
    }

    private void loop() {
        while (running) {
            try {
                Socket s = server.accept();
                s.setSoTimeout(5000);
                try { handle(s); } catch (Exception e) { app.pochette.tv.core.Journal.w("Anniversaire", e); }
                try { s.close(); } catch (Exception ignored) { /* the phone left */ }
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

    private void handle(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        String line = readLine(in);
        if (line.length() == 0) return;
        String[] rl = line.split(" ");
        String method = rl[0], path = rl.length > 1 ? rl[1] : "/";
        int len = 0;
        String h;
        while ((h = readLine(in)).length() > 0) if (h.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(h.substring(15).trim());
        String body = "";
        if (len > 0 && len < 4000) {
            byte[] b = new byte[len];
            int got = 0;
            while (got < len) { int n = in.read(b, got, len - got); if (n < 0) break; got += n; }
            body = new String(b, 0, got, "UTF-8");
        }
        OutputStream out = s.getOutputStream();
        if ("POST".equals(method) && path.startsWith("/save")) {
            // control characters (and the separators of the saved ambiances) are not kept
            String name = form(body, "name").replaceAll("[\\p{Cntrl}\u001e\u001f]", " ").trim();
            if (name.length() > 24) name = name.substring(0, 24).trim();
            int age = 0;
            try { age = Integer.parseInt(form(body, "age").trim()); } catch (NumberFormatException e) { age = 0; }
            if (age < 0 || age > 120) age = 0;
            target.save(name, age);
            saved = true;
            out.write("HTTP/1.1 303 See Other\r\nLocation: /\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("UTF-8"));
        } else {
            byte[] b = page().getBytes("UTF-8");
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
            out.write(b);
        }
        out.flush();
    }

    private static String form(String body, String name) throws Exception {
        for (String kv : body.split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(name)) return URLDecoder.decode(kv.substring(e + 1), "UTF-8");
        }
        return "";
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private String page() {
        StringBuilder h = new StringBuilder();
        h.append("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
         .append("<title>Pochette · ").append(esc(T.t("Anniversaire"))).append("</title><style>body{font-family:sans-serif;background:#1a0b2e;color:#eee;margin:0;padding:18px;max-width:640px}")
         .append("h1{font-size:22px;color:#ffd36b}input{width:100%;box-sizing:border-box;padding:12px;font-size:18px;margin:6px 0 14px}")
         .append("button{padding:12px 18px;background:#ffc65c;color:#2a1400;border:0;font-size:16px;margin-right:8px}.g{background:#3a2a5a;color:#eee}")
         .append(".m{background:#2a2250;padding:10px;margin:12px 0}p{line-height:1.45}</style></head><body>")
         .append("<h1>").append(esc(T.t("Anniversaire"))).append("</h1>");
        if (saved) h.append("<div class=\"m\">").append(esc(T.t("Enregistré. Tu peux fermer cette page."))).append("</div>");
        h.append("<p>").append(esc(T.t("Quand cette ambiance sera lancée, la télé fêtera cette personne : son prénom en grand, des confettis et des ballons."))).append("</p>")
         .append("<form method=\"post\" action=\"/save\"><label>").append(esc(T.t("Prénom"))).append("</label>")
         .append("<input type=\"text\" name=\"name\" maxlength=\"24\" autocomplete=\"off\" value=\"").append(esc(target.name())).append("\">")
         .append("<label>").append(esc(T.t("Âge (facultatif)"))).append("</label>")
         .append("<input type=\"number\" name=\"age\" min=\"1\" max=\"120\" inputmode=\"numeric\" value=\"").append(target.age() > 0 ? String.valueOf(target.age()) : "").append("\">")
         .append("<button>").append(esc(T.t("Enregistrer"))).append("</button>")
         .append("<button class=\"g\" name=\"clear\" value=\"1\" onclick=\"this.form.name.value='';this.form.age.value=''\">")
         .append(esc(T.t("Retirer l'anniversaire"))).append("</button></form></body></html>");
        return h.toString();
    }
}
