package app.pochette.tv.sonos;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * TEST APK ONLY. Checks what a Sonos system still answers, to know if Pochette can work with UPnP switched off:
 * mDNS (found by the caller), SSDP, UPnP SOAP on 1400, the local API on 1443, the local websocket
 * and undocumented read-only queue commands (to show the queue without UPnP).
 * Read-only: it never changes what the speakers play, their volume or their groups.
 * Plain Java (no Android), so it also runs on a computer against a fake speaker.
 */
public final class SonosProbe {
    private SonosProbe() {}

    public interface Log { void line(String s); }

    /** A speaker announced over mDNS (_sonos._tcp). */
    public static final class Host {
        public String ip;
        public int port = 1443;
        public String name = "";
        public final Map<String, String> txt = new LinkedHashMap<String, String>();
    }

    /** Same placeholder key as SonosWs (the local API does not check it). */
    private static final String KEY = "5d5b8c4a-1b6e-4e1a-9c2f-0f6a3c9d7a10";

    /** Tests on a computer only: plain-HTTP port of the fake speaker instead of 1400. */
    public static volatile int upnpPort = 1400;

    // ------------------------------------------------------------------ main

    /** Runs every check and returns the verdict lines. {@code mdns} = what the caller found over mDNS (may be empty). */
    public static List<String> run(List<Host> mdns, Log log) {
        List<String> verdict = new ArrayList<String>();
        log.line("== 1. mDNS (_sonos._tcp) : " + mdns.size() + " annonce(s)");
        for (Host h : mdns) log.line("   " + h.name + " -> " + h.ip + ":" + h.port + "  " + h.txt);

        log.line("== 2. SSDP (UPnP, 239.255.255.250:1900)");
        List<String> ssdp = ssdp(2500);
        log.line("   " + ssdp.size() + " réponse(s) " + ssdp);

        Map<String, Integer> cand = new LinkedHashMap<String, Integer>();
        for (Host h : mdns) if (h.ip != null && !cand.containsKey(h.ip)) cand.put(h.ip, h.port);
        for (String ip : ssdp) if (!cand.containsKey(ip)) cand.put(ip, 1443);
        if (cand.isEmpty()) {
            log.line("== 2b. Rien trouvé : balayage du port 1443 sur le réseau local");
            for (String ip : scan1443()) cand.put(ip, 1443);
            log.line("   " + cand.size() + " machine(s) avec le port 1443 ouvert " + cand.keySet());
        }
        if (cand.isEmpty()) {
            verdict.add("Aucune enceinte trouvée (ni mDNS, ni SSDP, ni port 1443). Vérifie que la TV est sur le même réseau.");
            return verdict;
        }

        int upnpOk = 0, upnp403 = 0, infoOk = 0;
        String wsIp = null, household = null;
        int n = 0;
        for (Map.Entry<String, Integer> e : cand.entrySet()) {
            if (++n > 12) { log.line("   (les autres machines ne sont pas testées)"); break; }
            String ip = e.getKey();
            int port = e.getValue();
            log.line("== 3. Enceinte " + ip);
            if (!SonosWs.isLan(ip)) { log.line("   adresse hors réseau local, ignorée"); continue; }

            String soap = soapTopology(ip);
            log.line("   UPnP GetZoneGroupState (1400) : " + soap);
            if (soap.startsWith("OK")) upnpOk++;
            else if (soap.contains("403")) upnp403++;
            log.line("   /xml/device_description.xml (1400) : " + httpCode("http://" + ip + ":" + upnpPort + "/xml/device_description.xml"));
            log.line("   /status/zp (1400) : " + httpCode("http://" + ip + ":" + upnpPort + "/status/zp"));

            try {
                JSONObject info = new JSONObject(get("https://" + ip + ":" + port + "/api/v1/players/local/info", ip));
                JSONObject dev = info.optJSONObject("device");
                infoOk++;
                log.line("   API locale " + port + " players/local/info : OK");
                log.line("     nom=" + (dev == null ? "?" : dev.optString("name")) + "  modèle=" + (dev == null ? "?" : dev.optString("modelDisplayName", dev.optString("model")))
                        + "  logiciel=" + (dev == null ? "?" : dev.optString("softwareVersion")) + "  swGen=" + (dev == null ? "?" : dev.opt("swGen")));
                log.line("     playerId=" + info.optString("playerId") + "  groupId=" + info.optString("groupId"));
                log.line("     websocketUrl=" + info.optString("websocketUrl"));
                if (wsIp == null && port == 1443 && info.optString("householdId").length() > 0) {
                    wsIp = ip;
                    household = info.optString("householdId");
                }
            } catch (Exception ex) {
                log.line("   API locale " + port + " players/local/info : ÉCHEC " + msg(ex));
            }
        }

        int[] gr = { 0, 0 };   // groups fully read, groups seen
        boolean wsOk = false;
        String[] play = new String[2];   // address and id of the group that plays (else the first group)
        if (wsIp != null) wsOk = websocket(wsIp, household, log, gr, play);
        else log.line("== 4. WebSocket : pas testé (aucune réponse de players/local/info sur le port 1443)");

        verdict.add("UPnP (port 1400) : " + (upnpOk > 0 ? "ACTIF" : upnp403 > 0 ? "DÉSACTIVÉ (refus 403)" : "injoignable"));
        verdict.add("Découverte mDNS : " + (mdns.isEmpty() ? "NON (aucune annonce reçue)" : "OUI (" + mdns.size() + ")"));
        verdict.add("Découverte SSDP : " + (ssdp.isEmpty() ? "NON" : "OUI (" + ssdp.size() + ")"));
        verdict.add("API locale 1443 : " + (infoOk > 0 ? "OUI (" + infoOk + " enceinte(s))" : "NON"));
        verdict.add("Lecture de l'état par WebSocket : " + (wsOk ? "OUI, " + gr[0] + " groupe(s) sur " + gr[1] + " lu(s) en entier" : "NON"));
        boolean noUpnp = !mdns.isEmpty() && infoOk > 0 && wsOk && gr[1] > 0 && gr[0] == gr[1];
        verdict.add("=> Pochette peut se passer de l'UPnP sur ce réseau : " + (noUpnp ? "OUI" : "NON"));
        if (play[1] != null) {
            List<String> found = queueProbe(play[0], household, play[1], log);
            verdict.add("File d'attente sans UPnP : " + (found.isEmpty() ? "aucune commande trouvée" : "PISTES " + found));
        }
        return verdict;
    }

    // ------------------------------------------------------------------ websocket (read-only commands)

    private static boolean websocket(String ip, String hh, Log log, int[] gr, String[] play) {
        log.line("== 4. WebSocket wss://" + ip + ":1443/websocket/api");
        boolean ok = false;
        try {
            JSONObject body = new JSONObject();
            body.put("includeDevices", false);
            JSONObject r = SonosWs.call(ip, "groups:1", "getGroups", hh, null, body).getJSONObject(1);
            ok = true;
            JSONArray groups = r.optJSONArray("groups");
            JSONArray players = r.optJSONArray("players");
            Map<String, String> names = new LinkedHashMap<String, String>();
            Map<String, String> hostOf = new LinkedHashMap<String, String>();   // player id -> its own address
            if (players != null) for (int i = 0; i < players.length(); i++) {
                JSONObject p = players.getJSONObject(i);
                names.put(p.optString("id"), p.optString("name"));
                String h = wsHost(p.optString("websocketUrl"));
                if (h != null) hostOf.put(p.optString("id"), h);
            }
            log.line("   getGroups : " + (groups == null ? 0 : groups.length()) + " groupe(s), " + names.size() + " pièce(s) " + names.values());
            if (players != null && players.length() > 0) {
                JSONObject p = players.getJSONObject(0);
                log.line("   exemple de pièce : websocketUrl=" + p.optString("websocketUrl", "-") + "  capacités=" + p.optJSONArray("capabilities"));
            }
            for (int i = 0; groups != null && i < groups.length() && i < 6; i++) {
                JSONObject g = groups.getJSONObject(i);
                String gid = g.optString("id");
                gr[1]++;
                boolean full = true;
                StringBuilder members = new StringBuilder();
                JSONArray pids = g.optJSONArray("playerIds");
                for (int k = 0; pids != null && k < pids.length(); k++) members.append(k > 0 ? ", " : "").append(names.containsKey(pids.optString(k)) ? names.get(pids.optString(k)) : pids.optString(k));
                // A player only answers for the group it leads: group commands go to the coordinator's own address.
                String coordId = g.optString("coordinatorId");
                String gip = hostOf.containsKey(coordId) ? hostOf.get(coordId) : ip;
                log.line("   Groupe « " + g.optString("name") + " » [" + members + "] état=" + g.optString("playbackState") + "  -> " + gip);
                if (play[1] == null || g.optString("playbackState").contains("PLAYING")) { play[0] = gip; play[1] = gid; }
                try {
                    JSONObject st = SonosWs.call(gip, "playback:1", "getPlaybackStatus", null, gid, null).getJSONObject(1);
                    log.line("     getPlaybackStatus : " + st.optString("playbackState") + "  position=" + st.optLong("positionMillis") / 1000 + " s  modes=" + st.optJSONObject("playModes"));
                    JSONObject act = st.optJSONObject("availablePlaybackActions");
                    if (act != null) log.line("     actions possibles : " + act);
                } catch (Exception ex) { full = false; log.line("     getPlaybackStatus : ÉCHEC " + msg(ex)); }
                try {
                    JSONObject m = SonosWs.call(gip, "playbackMetadata:1", "getMetadataStatus", null, gid, null).getJSONObject(1);
                    JSONObject c = m.optJSONObject("container");
                    JSONObject cur = m.optJSONObject("currentItem");
                    JSONObject t = cur == null ? null : cur.optJSONObject("track");
                    JSONObject ar = t == null ? null : t.optJSONObject("artist");
                    JSONObject al = t == null ? null : t.optJSONObject("album");
                    String img = t == null ? "" : t.optString("imageUrl", "");
                    log.line("     getMetadataStatus : source=« " + (c == null ? "-" : c.optString("name")) + " »  titre=« " + (t == null ? "-" : t.optString("name"))
                            + " »  artiste=« " + (ar == null ? "-" : ar.optString("name")) + " »  album=« " + (al == null ? "-" : al.optString("name")) + " »");
                    log.line("     pochette : " + (img.length() > 0 ? "oui" : "non") + "  durée=" + (t == null ? 0 : t.optLong("durationMillis") / 1000) + " s"
                            + "  morceau suivant : " + (m.optJSONObject("nextItem") != null ? "oui" : "non"));
                } catch (Exception ex) { full = false; log.line("     getMetadataStatus : ÉCHEC " + msg(ex)); }
                try {
                    JSONObject v = SonosWs.call(gip, "groupVolume:1", "getVolume", null, gid, null).getJSONObject(1);
                    log.line("     volume du groupe : " + v.optInt("volume", -1) + (v.optBoolean("muted") ? " (sourdine)" : ""));
                } catch (Exception ex) { full = false; log.line("     volume du groupe : ÉCHEC " + msg(ex)); }
                // A room's own volume: asked to that room itself.
                for (int k = 0; pids != null && k < pids.length(); k++) {
                    String pid = pids.optString(k);
                    String pip = hostOf.containsKey(pid) ? hostOf.get(pid) : gip;
                    try {
                        JSONObject v = SonosWs.call(pip, "playerVolume:1", "getVolume", null, null, pid, null).getJSONObject(1);
                        log.line("     volume de « " + names.get(pid) + " » : " + v.optInt("volume", -1));
                    } catch (Exception ex) { full = false; log.line("     volume de « " + names.get(pid) + " » : ÉCHEC " + msg(ex)); }
                }
                if (full) gr[0]++;
            }
        } catch (Exception ex) {
            log.line("   getGroups : ÉCHEC " + msg(ex));
        }
        try {
            JSONArray f = SonosWs.call(ip, "favorites:1", "getFavorites", hh, null, null).getJSONObject(1).optJSONArray("items");
            log.line("   favoris : " + (f == null ? 0 : f.length()));
        } catch (Exception ex) { log.line("   favoris : ÉCHEC " + msg(ex)); }
        try {
            JSONArray p = SonosWs.call(ip, "playlists:1", "getPlaylists", hh, null, null).getJSONObject(1).optJSONArray("playlists");
            log.line("   playlists Sonos : " + (p == null ? 0 : p.length()));
        } catch (Exception ex) { log.line("   playlists Sonos : ÉCHEC " + msg(ex)); }
        return ok;
    }


    // ------------------------------------------------------------------ queue: undocumented read-only commands

    /** Read-only guesses ("get" only): which of them does the speaker know? The error code tells a missing namespace apart from a missing command. */
    private static final String[][] QUEUE_WS = {
        { "queue:1", "getQueue" }, { "queue:1", "getItems" }, { "queue:1", "getQueueItems" }, { "queue:1", "getStatus" },
        { "queue:2", "getQueue" }, { "queues:1", "getQueue" }, { "groupQueue:1", "getQueue" }, { "playQueue:1", "getQueue" },
        { "localQueue:1", "getQueue" }, { "contentQueue:1", "getQueue" }, { "content:1", "getQueue" },
        { "playback:1", "getQueue" }, { "playback:2", "getPlaybackStatus" }, { "playbackMetadata:2", "getMetadataStatus" },
        { "playbackMetadata:1", "getQueue" }, { "playbackExtended:1", "getPlaybackStatus" }, { "playbackSession:1", "getSessionStatus" },
        { "musicServices:1", "getServices" }, { "musicServiceAccounts:1", "getAccounts" }, { "browse:1", "getRoot" },
    };

    /** The same guesses as REST paths on 1443 ({g} = group, {h} = household). */
    private static final String[] QUEUE_HTTP = {
        "/api/v1/groups/{g}/queue", "/api/v1/groups/{g}/playbackQueue", "/api/v1/groups/{g}/playback/queue",
        "/api/v1/households/{h}/groups/{g}/queue", "/api/v2/groups/{g}/queue", "/api/v1/queue", "/api/v1/players/local/queue",
        "/api/v1/groups/{g}/playbackMetadata", "/api/v1/households/{h}/musicServiceAccounts",
    };

    private static List<String> queueProbe(String ip, String hh, String gid, Log log) {
        List<String> found = new ArrayList<String>();
        log.line("== 5. File d'attente : commandes non documentées (lecture seule) sur " + ip);
        try {
            JSONObject m = SonosWs.call(ip, "playbackMetadata:1", "getMetadataStatus", null, gid, null).getJSONObject(1);
            log.line("   getMetadataStatus complet : " + cut(m.toString(), 900));
        } catch (Exception ex) { log.line("   getMetadataStatus complet : ÉCHEC " + msg(ex)); }
        for (String[] q : QUEUE_WS) {
            try {
                JSONObject body = new JSONObject();
                body.put("count", 5);
                JSONArray r = SonosWs.call(ip, q[0], q[1], hh, gid, body);
                log.line("   WS " + q[0] + " " + q[1] + " : RÉPONSE " + cut(r.toString(), 600));
                found.add(q[0] + " " + q[1]);
            } catch (Exception ex) {
                log.line("   WS " + q[0] + " " + q[1] + " : " + msg(ex));
            }
        }
        for (String path : QUEUE_HTTP) {
            String u = path.replace("{g}", gid).replace("{h}", hh == null ? "" : hh);
            try {
                String r = get("https://" + ip + ":1443" + u, ip);
                log.line("   GET " + u + " : RÉPONSE " + cut(r, 600));
                found.add("GET " + path);
            } catch (Exception ex) {
                log.line("   GET " + u + " : " + msg(ex));
            }
        }
        return found;
    }

    private static String cut(String s, int n) { return s.length() > n ? s.substring(0, n) + "…" : s; }

    // ------------------------------------------------------------------ UPnP and plain HTTP

    private static String soapTopology(String ip) {
        String svc = "urn:schemas-upnp-org:service:ZoneGroupTopology:1";
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:GetZoneGroupState xmlns:u=\"" + svc + "\"></u:GetZoneGroupState></s:Body></s:Envelope>";
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://" + ip + ":" + upnpPort + "/ZoneGroupTopology/Control").openConnection();
            c.setConnectTimeout(3000);
            c.setReadTimeout(4000);
            c.setDoOutput(true);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
            c.setRequestProperty("SOAPACTION", "\"" + svc + "#GetZoneGroupState\"");
            byte[] d = body.getBytes("UTF-8");
            c.setFixedLengthStreamingMode(d.length);
            OutputStream os = c.getOutputStream();
            os.write(d);
            os.close();
            int code = c.getResponseCode();
            String server = c.getHeaderField("Server");
            return (code == 200 ? "OK" : "REFUSÉ") + " (HTTP " + code + (server == null ? "" : ", " + server) + ")";
        } catch (Exception e) {
            return "injoignable (" + msg(e) + ")";
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String httpCode(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(3000);
            c.setReadTimeout(4000);
            return "HTTP " + c.getResponseCode();
        } catch (Exception e) {
            return "injoignable (" + msg(e) + ")";
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static SSLContext ssl;

    /** HTTPS GET to a speaker. Its certificate is self-signed: accepted, but only for the LAN address asked. */
    static String get(String url, final String ip) throws Exception {
        if (!SonosWs.isLan(ip)) throw new Exception("not a LAN address");
        synchronized (SonosProbe.class) {
            if (ssl == null) {
                SSLContext s = SSLContext.getInstance("TLS");
                s.init(null, new TrustManager[] { new X509TrustManager() {
                    @Override public void checkClientTrusted(X509Certificate[] chain, String authType) {}
                    @Override public void checkServerTrusted(X509Certificate[] chain, String authType) {}
                    @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                } }, new SecureRandom());
                ssl = s;
            }
        }
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        try {
            c.setSSLSocketFactory(ssl.getSocketFactory());
            c.setHostnameVerifier(new HostnameVerifier() {
                @Override public boolean verify(String host, SSLSession session) { return ip.equals(host); }
            });
            c.setConnectTimeout(3000);
            c.setReadTimeout(5000);
            c.setRequestProperty("X-Sonos-Api-Key", KEY);
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String s = in == null ? "" : read(in);
            if (code != 200) throw new Exception("HTTP " + code + (s.length() > 0 ? " " + (s.length() > 200 ? s.substring(0, 200) : s) : ""));
            return s;
        } finally {
            c.disconnect();
        }
    }

    // ------------------------------------------------------------------ discovery without mDNS

    static List<String> ssdp(int waitMs) {
        Set<String> ips = new LinkedHashSet<String>();
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setSoTimeout(400);
            byte[] d = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\n"
                    + "ST: urn:schemas-upnp-org:device:ZonePlayer:1\r\n\r\n").getBytes("UTF-8");
            InetAddress group = InetAddress.getByName("239.255.255.250");
            for (int i = 0; i < 2; i++) s.send(new DatagramPacket(d, d.length, group, 1900));
            long end = System.currentTimeMillis() + waitMs;
            byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < end) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try { s.receive(p); } catch (SocketTimeoutException e) { continue; }
                String r = new String(p.getData(), 0, p.getLength(), "UTF-8");
                if (r.toLowerCase().contains("sonos") || r.contains("ZonePlayer")) ips.add(p.getAddress().getHostAddress());
            }
        } catch (Exception ignored) {
            // no network or multicast refused: reported as "0 réponse"
        } finally {
            if (s != null) s.close();
        }
        return new ArrayList<String>(ips);
    }

    private static List<String> scan1443() {
        final List<String> found = Collections.synchronizedList(new ArrayList<String>());
        List<String> prefixes = new ArrayList<String>();
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en != null && en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        String h = a.getHostAddress();
                        String p = h.substring(0, h.lastIndexOf('.') + 1);
                        if (!prefixes.contains(p)) prefixes.add(p);
                    }
                }
            }
        } catch (Exception ignored) {
            // no interface: nothing to scan
        }
        ExecutorService ex = Executors.newFixedThreadPool(32);
        for (String prefix : prefixes) for (int i = 1; i < 255; i++) {
            final String ip = prefix + i;
            ex.execute(new Runnable() {
                @Override public void run() {
                    Socket so = new Socket();
                    try { so.connect(new InetSocketAddress(ip, 1443), 400); found.add(ip); }
                    catch (Exception ignored) { /* closed or no host */ }
                    finally { try { so.close(); } catch (Exception ignored) { /* already closed */ } }
                }
            });
        }
        ex.shutdown();
        try { ex.awaitTermination(20, TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        ex.shutdownNow();
        return new ArrayList<String>(found);
    }

    // ------------------------------------------------------------------ helpers

    /** "wss://192.168.1.20:1443/websocket/api" -> "192.168.1.20" (null when not a LAN address on port 1443). */
    static String wsHost(String url) {
        if (url == null || !url.startsWith("wss://")) return null;
        String rest = url.substring(6);
        int slash = rest.indexOf('/');
        if (slash >= 0) rest = rest.substring(0, slash);
        int colon = rest.lastIndexOf(':');
        String host = colon >= 0 ? rest.substring(0, colon) : rest;
        String port = colon >= 0 ? rest.substring(colon + 1) : "1443";
        return "1443".equals(port) && SonosWs.isLan(host) ? host : null;
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int r;
        while ((r = in.read(buf)) > 0 && b.size() < 500000) b.write(buf, 0, r);
        return b.toString("UTF-8");
    }

    private static String msg(Exception e) {
        String m = e.getMessage();
        return e.getClass().getSimpleName() + (m == null ? "" : " " + (m.length() > 160 ? m.substring(0, 160) : m));
    }
}
