package app.pochette.tv.party;

import app.pochette.tv.core.LocalNet;
import app.pochette.tv.core.T;
import app.pochette.tv.sonos.MusicServices;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared queue: guests scan a QR code, search a song on a small web page served by the TV box and add it to the
 * Sonos queue. Nothing to install or sign in to for the guests; the search uses the owner's music services.
 */
public final class QueueServer {
    public interface Listener { void added(String title, String artist); void enqueue(MusicServices.Song song) throws Exception; }

    private final MusicServices services;
    private final Listener listener;
    private ServerSocket server;
    private volatile boolean running;
    private final java.util.concurrent.atomic.AtomicInteger visitors = new java.util.concurrent.atomic.AtomicInteger();
    private int port;
    public final String token;
    private final List<String> recent = new ArrayList<String>();
    private int songs;
    private final Map<String, MusicServices.Song> known = new LinkedHashMap<String, MusicServices.Song>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, MusicServices.Song> e) { return size() > 1500; }
    };
    private final Map<String, Long> lastAdd = new HashMap<String, Long>();

    public QueueServer(MusicServices s, String token, Listener l) { services = s; this.token = token; listener = l; }

    public boolean isRunning() { return running; }

    public boolean start() {
        if (running) return true;
        for (int p = 8110; p < 8130; p++) {
            try { server = new ServerSocket(p); port = p; break; } catch (Exception ignored) { server = null; }
        }
        if (server == null) return false;
        running = true;
        Thread t = new Thread(new Runnable() { @Override public void run() { loop(); } }, "pochette-queue");
        t.setDaemon(true);
        t.start();
        return true;
    }

    public void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        server = null;
    }

    public String url() { return "http://" + LocalNet.ip() + ":" + port + "/?t=" + token; }
    public synchronized List<String> recent() { return new ArrayList<String>(recent); }

    private void loop() {
        while (running) {
            try {
                final Socket s = server.accept();
                if (visitors.incrementAndGet() > 24) { visitors.decrementAndGet(); s.close(); continue; }
                Thread t = new Thread(new Runnable() { @Override public void run() {       // a search takes a while: one guest does not hold up the others
                    try { s.setSoTimeout(5000); handle(s); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Serveur", ignored); }
                    finally { visitors.decrementAndGet(); try { s.close(); } catch (Exception ignored) { } }
                } }, "pochette-guest");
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
        while ((c = in.read()) >= 0 && c != '\n') if (c != '\r') b.write(c);
        return b.toString("UTF-8");
    }

    private static String query(String path, String name) throws Exception {
        int q = path.indexOf('?');
        if (q < 0) return "";
        for (String kv : path.substring(q + 1).split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(name)) return URLDecoder.decode(kv.substring(e + 1), "UTF-8");
        }
        return "";
    }

    private void handle(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        String line = readLine(in);
        if (line.length() == 0) return;
        String[] rl = line.split(" ");
        String method = rl[0], path = rl.length > 1 ? rl[1] : "/";
        String h;
        while ((h = readLine(in)).length() > 0) { }
        OutputStream out = s.getOutputStream();
        String p = path.contains("?") ? path.substring(0, path.indexOf('?')) : path;
        boolean ok = token.equals(query(path, "t"));
        if ("/".equals(p)) { send(out, "text/html; charset=utf-8", ok ? page() : "<meta charset=utf-8><body style='font:20px sans-serif;padding:24px'>" + T.t("Scanne le QR code affiché sur la télé.")); return; }
        if (!ok) { send(out, "text/plain", "no"); return; }
        if ("/q".equals(p)) {
            String q = query(path, "s").trim();
            StringBuilder j = new StringBuilder("{\"r\":[");
            String bad = "";
            if (q.length() > 1) {
                MusicServices.Result r = services.search(q.length() > 100 ? q.substring(0, 100) : q, query(path, "v"), 15);
                for (int i = 0; i < r.songs.size(); i++) {
                    MusicServices.Song g = r.songs.get(i);
                    j.append(i > 0 ? "," : "").append("{\"u\":\"").append(keep(g)).append("\",\"t\":\"").append(js(g.title)).append("\",\"a\":\"").append(js(g.artist)).append("\",\"v\":\"").append(js(g.service.name)).append("\"}");
                }
                StringBuilder f = new StringBuilder();
                for (String n : r.failed) f.append(f.length() > 0 ? ", " : "").append(n);
                if (f.length() > 0) bad = T.t("Pas de réponse : ") + f;
                else if (r.songs.isEmpty()) bad = T.t("Rien trouvé.");
            }
            send(out, "application/json", j.append("],\"m\":\"").append(js(bad)).append("\"}").toString());
        } else if ("POST".equals(method) && "/add".equals(p)) {
            MusicServices.Song g;
            String ip = s.getInetAddress().getHostAddress();
            long now = System.currentTimeMillis();
            synchronized (this) { g = known.get(query(path, "u")); }
            if (g == null) { send(out, "text/plain", T.t("Recherche ce morceau de nouveau.")); return; }
            synchronized (this) {
                Long last = lastAdd.get(ip);
                if (last != null && now - last < 1000) { send(out, "text/plain", T.t("Doucement : un morceau par seconde.")); return; }
                lastAdd.put(ip, now);
            }
            try {
                listener.enqueue(g);
                synchronized (this) {
                    recent.add(0, g.title + " — " + g.artist);
                    while (recent.size() > 8) recent.remove(recent.size() - 1);
                }
                listener.added(g.title, g.artist);
                send(out, "text/plain", "ok");
            } catch (Exception e) {
                String m = String.valueOf(e.getMessage());
                send(out, "text/plain", e instanceof app.pochette.tv.sonos.Poller.QueueRefused ? m : T.t("Impossible d'ajouter ce morceau.") + " (" + m + ")");
            }
        } else send(out, "text/plain", "no");
    }

    /** The page only gets a short name for each song found: nothing else can be added from it. */
    private synchronized String keep(MusicServices.Song g) {
        String k = Integer.toString(++songs, 36);
        known.put(k, g);
        return k;
    }

    private static String js(String s) { return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("<", "\\u003c").replace("\n", " "); }
    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }

    private void send(OutputStream out, String type, String body) throws Exception {
        byte[] b = body.getBytes("UTF-8");
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: " + type + "\r\nCache-Control: no-store\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        out.write(b);
        out.flush();
    }

    private String page() {
        List<MusicServices.Service> on = services.ready();
        StringBuilder chips = new StringBuilder();
        if (on.size() > 1) {
            chips.append("<div id=\"c\"><i class=\"on\" data-v=\"\">").append(esc(T.t("Tous"))).append("</i>");
            for (MusicServices.Service v : on) chips.append("<i data-v=\"").append(v.slug).append("\">").append(esc(v.name)).append("</i>");
            chips.append("</div>");
        }
        String none = on.isEmpty() ? "<p style=\"padding:0 14px\">" + esc(T.t("Aucun service de musique n'est prêt : l'hôte peut en activer dans Réglages › Tes services de contenus.")) + "</p>" : "";
        return "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Pochette</title><style>"
            + "body{margin:0;font-family:sans-serif;background:#16102e;color:#fff}h1{font-size:22px;margin:0;padding:18px}#b{padding:0 14px}"
            + "input{width:100%;box-sizing:border-box;padding:14px;font-size:18px;border:0}"
            + "#c{margin-top:10px}#c i{display:inline-block;font-style:normal;font-size:15px;background:#2a2250;color:#b8a8f0;padding:9px 13px;margin:0 6px 6px 0}#c i.on{background:#f2c66b;color:#16102e;font-weight:bold}"
            + ".r{display:flex;align-items:center;justify-content:space-between;background:#2a2250;margin:8px 0;padding:10px 12px}.r div{min-width:0;flex:1}"
            + ".r b,.r span{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.r b{font-size:17px}.r span{font-size:14px;color:#b8a8f0}.r small{font-size:12px;color:#f2c66b}"
            + "button{border:0;padding:12px 16px;margin-left:10px;font-size:16px;font-weight:bold;background:#ff7a5c;color:#200}#m{padding:10px 14px;color:#ffe9a8;min-height:22px}</style></head><body>"
            + "<h1>" + esc(T.t("Ajoute une chanson")) + "</h1>" + none + "<div id=\"b\"><input id=\"s\" placeholder=\"" + esc(T.t("Titre ou artiste")) + "\" autocomplete=\"off\">" + chips + "<div id=\"m\"></div><div id=\"l\"></div></div><p style=\"padding:6px 14px;color:#b8a8f0;font-size:13px\">" + esc(T.t("Astuce : ajoute cette page à tes favoris ou à l'écran d'accueil pour revenir quand tu veux.")) + "</p>"
            + "<script>var T=new URLSearchParams(location.search).get('t'),tm=null,res=[],V='',n=0;function $(i){return document.getElementById(i)}"
            + "$('s').oninput=function(){clearTimeout(tm);tm=setTimeout(go,600)};"
            + "if($('c'))$('c').onclick=function(e){var v=e.target.getAttribute('data-v');if(v===null)return;V=v;[].forEach.call($('c').children,function(x){x.className=x===e.target?'on':''});clearTimeout(tm);go()};"
            + "function go(){var v=$('s').value.trim(),k=++n;if(v.length<2){$('l').innerHTML='';$('m').textContent='';return}$('m').textContent='" + jq(T.t("Recherche…")) + "';"
            + "fetch('/q?t='+T+'&v='+V+'&s='+encodeURIComponent(v)).then(function(r){return r.json()}).then(function(o){if(k!=n)return;var a=o.r;res=a;$('m').textContent=o.m;var h='';a.forEach(function(x,i){h+='<div class=\"r\"><div><b></b><span></span><small></small></div><button onclick=\"add('+i+')\">+</button></div>'});$('l').innerHTML=h;"
            + "var d=$('l').children;a.forEach(function(x,i){d[i].querySelector('b').textContent=x.t;d[i].querySelector('span').textContent=x.a;d[i].querySelector('small').textContent=x.v})}).catch(function(){if(k==n)$('m').textContent='" + jq(T.t("La télé ne répond pas.")) + "'})}"
            + "function add(i){var x=res[i];$('m').textContent='…';window.scrollTo(0,0);fetch('/add?t='+T+'&u='+x.u,{method:'POST'}).then(function(r){return r.text()}).then(function(t){$('m').textContent=t=='ok'?'" + jq(T.t("Ajouté à la file d'attente !")) + " '+x.t:t}).catch(function(){$('m').textContent='" + jq(T.t("La télé ne répond pas.")) + "'})}"
            + "</script></body></html>";
    }
    private static String jq(String s) { return esc(s).replace("\\", "\\\\").replace("'", "\\'"); }
}
