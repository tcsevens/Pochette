package app.pochette.tv.sonos;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Minimal client for the Sonos local websocket API (wss://speaker:1443/websocket/api).
 * One short connection per command. The speaker's certificate is self-signed, so it is accepted,
 * but only for private LAN addresses. The API key is a fixed placeholder: the local API does not check it.
 */
public final class SonosWs {
    private SonosWs() {}

    private static final String KEY = "5d5b8c4a-1b6e-4e1a-9c2f-0f6a3c9d7a10";
    private static SSLContext ctx;

    private static synchronized SSLContext ctx() throws Exception {
        if (ctx == null) {
            SSLContext c = SSLContext.getInstance("TLS");
            c.init(null, new TrustManager[] { new X509TrustManager() {
                @Override public void checkClientTrusted(X509Certificate[] chain, String authType) {}
                @Override public void checkServerTrusted(X509Certificate[] chain, String authType) {}
                @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            } }, new SecureRandom());
            ctx = c;
        }
        return ctx;
    }

    /** Tests only: lets the app talk to a simulated speaker on this machine. Never set in the app. */
    public static volatile boolean allowLoopback;

    static boolean isLan(String ip) {
        if (ip == null) return false;
        if (allowLoopback && ip.startsWith("127.")) return true;
        if (ip.startsWith("192.168.") || ip.startsWith("10.")) return true;
        if (ip.startsWith("172.")) {
            try { int b = Integer.parseInt(ip.split("\\.")[1]); return b >= 16 && b <= 31; } catch (Exception e) { return false; }
        }
        return false;
    }

    /** Sends one command and returns the reply: [header, body]. */
    public static JSONArray call(String ip, String namespace, String command, String household, String groupId, JSONObject body) throws Exception {
        return call(ip, namespace, command, household, groupId, null, body);
    }

    /** Same, aimed at one player (the audio clip API works on a player, not a group). */
    public static JSONArray call(String ip, String namespace, String command, String household, String groupId, String playerId, JSONObject body) throws Exception {
        Conn c = open(ip);
        try { return c.send(namespace, command, household, groupId, playerId, body); }
        finally { c.close(); }
    }

    /** One websocket connection to a speaker: several commands in a row, one TLS handshake. */
    public static final class Conn {
        private final SSLSocket s;
        private final InputStream in;
        private final OutputStream out;

        private Conn(SSLSocket s, InputStream in, OutputStream out) { this.s = s; this.in = in; this.out = out; }

        /** Sends one command and returns the reply: [header, body]. Throws when the speaker answers with an error. */
        public JSONArray send(String namespace, String command, String household, String groupId, String playerId, JSONObject body) throws Exception {
            JSONObject h = new JSONObject();
            h.put("namespace", namespace);
            h.put("command", command);
            if (household != null) h.put("householdId", household);
            if (groupId != null) h.put("groupId", groupId);
            if (playerId != null) h.put("playerId", playerId);
            String msg = "[" + h.toString() + "," + (body == null ? "{}" : body.toString()) + "]";
            writeText(out, msg.getBytes("UTF-8"));
            JSONArray arr = new JSONArray(readText(in, out));
            JSONObject hd = arr.getJSONObject(0);
            if (!hd.optBoolean("success", false)) throw new Exception(hd.optString("errorCode", "error") + " " + (arr.length() > 1 ? arr.optJSONObject(1) : ""));
            return arr;
        }

        /** Sends a command without waiting for its reply (the watcher reads every message on its own thread). */
        void post(String namespace, String command, String groupId) throws Exception {
            JSONObject h = new JSONObject();
            h.put("namespace", namespace);
            h.put("command", command);
            if (groupId != null) h.put("groupId", groupId);
            writeText(out, ("[" + h.toString() + ",{}]").getBytes("UTF-8"));
        }

        /** Waits for the next message (a reply or a notification), as [header, body]. */
        JSONArray next() throws Exception {
            return new JSONArray(readText(in, out));
        }

        /** No read timeout: the watcher waits for notifications as long as the connection lives. */
        void waitForever() throws Exception { s.setSoTimeout(0); }

        public void close() {
            try { writeClose(out); } catch (Exception ignored) { /* the speaker may have closed first */ }
            try { s.close(); } catch (Exception ignored) { /* already closed */ }
        }
    }

    /** "192.168.1.20:1444" -> "192.168.1.20" (an address without port is returned as is). */
    static String host(String addr) {
        int c = addr == null ? -1 : addr.indexOf(':');
        return c < 0 ? addr : addr.substring(0, c);
    }

    /** "192.168.1.20:1444" -> 1444; 1443 when no port is given. */
    static int port(String addr) {
        int c = addr == null ? -1 : addr.indexOf(':');
        if (c < 0) return 1443;
        try { return Integer.parseInt(addr.substring(c + 1)); } catch (NumberFormatException e) { return 1443; }
    }

    /** Opens the websocket of a speaker: "ip" or "ip:port" (LAN addresses only). Close it after use. */
    public static Conn open(String addr) throws Exception {
        String ip = host(addr);
        int port = port(addr);
        if (!isLan(ip)) throw new Exception("not a LAN address");
        SSLSocket s = (SSLSocket) ctx().getSocketFactory().createSocket();
        try {
            s.connect(new java.net.InetSocketAddress(ip, port), 4000);
            s.setSoTimeout(7000);
            s.startHandshake();
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();
            byte[] rnd = new byte[16];
            new SecureRandom().nextBytes(rnd);
            String req = "GET /websocket/api HTTP/1.1\r\nHost: " + ip + ":" + port + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: " + b64(rnd) + "\r\n"
                    + "Sec-WebSocket-Version: 13\r\nSec-WebSocket-Protocol: v1.api.smartspeaker.audio\r\nX-Sonos-Api-Key: " + KEY + "\r\n\r\n";
            out.write(req.getBytes("UTF-8"));
            out.flush();
            String head = readHead(in);
            if (!head.startsWith("HTTP/1.1 101")) throw new Exception("websocket refused: " + head.split("\r\n")[0]);
            return new Conn(s, in, out);
        } catch (Exception e) {
            try { s.close(); } catch (Exception ignored) { /* already closed */ }
            throw e;
        }
    }

    /** The group moved to another coordinator, or no longer exists: the topology must be read again. */
    public static boolean groupChanged(Exception e) {
        return String.valueOf(e.getMessage()).contains("groupCoordinatorChanged");
    }

    private static String b64(byte[] d) {
        String a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i += 3) {
            int n = (d[i] & 255) << 16 | (i + 1 < d.length ? (d[i + 1] & 255) << 8 : 0) | (i + 2 < d.length ? d[i + 2] & 255 : 0);
            sb.append(a.charAt(n >> 18 & 63)).append(a.charAt(n >> 12 & 63));
            sb.append(i + 1 < d.length ? a.charAt(n >> 6 & 63) : '=').append(i + 2 < d.length ? a.charAt(n & 63) : '=');
        }
        return sb.toString();
    }

    private static String readHead(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0) {
            sb.append((char) c);
            int n = sb.length();
            if (n >= 4 && sb.charAt(n - 1) == '\n' && sb.charAt(n - 2) == '\r' && sb.charAt(n - 3) == '\n' && sb.charAt(n - 4) == '\r') break;
            if (n > 8192) throw new Exception("bad handshake");
        }
        return sb.toString();
    }

    private static void writeText(OutputStream out, byte[] p) throws Exception { writeFrame(out, 0x1, p); }
    private static void writeClose(OutputStream out) throws Exception { writeFrame(out, 0x8, new byte[] { 0x03, (byte) 0xE8 }); }

    /** Synchronized on the stream: a reader thread may answer a ping while another thread sends a command. */
    private static void writeFrame(OutputStream out, int op, byte[] p) throws Exception {
        synchronized (out) {
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            f.write(0x80 | op);
            if (p.length < 126) f.write(0x80 | p.length);
            else if (p.length < 65536) { f.write(0x80 | 126); f.write(p.length >> 8); f.write(p.length & 255); }
            else { f.write(0x80 | 127); for (int i = 7; i >= 0; i--) f.write((int) (((long) p.length >> (8 * i)) & 255)); }
            byte[] mask = new byte[4];
            new SecureRandom().nextBytes(mask);
            f.write(mask);
            for (int i = 0; i < p.length; i++) f.write(p[i] ^ mask[i & 3]);
            out.write(f.toByteArray());
            out.flush();
        }
    }

    private static void readFully(InputStream in, byte[] b) throws Exception {
        int o = 0;
        while (o < b.length) { int r = in.read(b, o, b.length - o); if (r < 0) throw new Exception("connection closed"); o += r; }
    }

    private static String readText(InputStream in, OutputStream out) throws Exception {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        while (true) {
            byte[] h = new byte[2];
            readFully(in, h);
            boolean fin = (h[0] & 0x80) != 0;
            int op = h[0] & 0x0F;
            long len = h[1] & 0x7F;
            if (len == 126) { byte[] e = new byte[2]; readFully(in, e); len = ((e[0] & 255) << 8) | (e[1] & 255); }
            else if (len == 127) { byte[] e = new byte[8]; readFully(in, e); len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | (e[i] & 255); }
            if (len > 4 * 1024 * 1024) throw new Exception("reply too large");
            byte[] mask = null;
            if ((h[1] & 0x80) != 0) { mask = new byte[4]; readFully(in, mask); }
            byte[] p = new byte[(int) len];
            readFully(in, p);
            if (mask != null) for (int i = 0; i < p.length; i++) p[i] ^= mask[i & 3];
            if (op == 0x9) { writeFrame(out, 0xA, p); continue; }
            if (op == 0xA) continue;
            if (op == 0x8) throw new Exception("closed by speaker");
            msg.write(p);
            if (fin) return new String(msg.toByteArray(), "UTF-8");
        }
    }

    // ---------------------------------------------------------------- helpers

    private static final java.util.Map<String, String> households = new java.util.concurrent.ConcurrentHashMap<String, String>();

    /** What the speaker says about itself on the local API (https, port 1443): ids, name, websocket address. Works without UPnP. */
    public static JSONObject localInfo(String addr) throws Exception {
        final String ip = host(addr);
        if (!isLan(ip)) throw new Exception("not a LAN address");
        javax.net.ssl.HttpsURLConnection c = (javax.net.ssl.HttpsURLConnection) new URL("https://" + ip + ":1443/api/v1/players/local/info").openConnection();
        try {
            c.setSSLSocketFactory(ctx().getSocketFactory());
            c.setHostnameVerifier(new javax.net.ssl.HostnameVerifier() {
                @Override public boolean verify(String host, javax.net.ssl.SSLSession session) { return ip.equals(host); }   // self-signed, LAN only
            });
            c.setConnectTimeout(3000);
            c.setReadTimeout(4000);
            c.setRequestProperty("X-Sonos-Api-Key", KEY);
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("players/local/info: HTTP " + code);
            return new JSONObject(readAll(c.getInputStream()));
        } finally { c.disconnect(); }
    }

    /** The household id: from the local API, else from the status page (port 1400). Kept per speaker. */
    public static String household(String addr) throws Exception {
        String ip = host(addr);
        String h = households.get(ip);
        if (h != null) return h;
        try {
            h = localInfo(ip).optString("householdId", "");
        } catch (Exception e) {
            app.pochette.tv.core.Journal.w("Sonos", "local info " + ip + ": " + e.getMessage());
        }
        if (h == null || h.length() == 0) h = householdFromStatus(ip);
        households.put(ip, h);
        return h;
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int r;
        while ((r = in.read(buf)) > 0 && b.size() < 200000) b.write(buf, 0, r);
        return b.toString("UTF-8");
    }

    /** The rooms and groups, from the websocket API (when UPnP is switched off). Rooms take the address of their own websocket. */
    public static SonosClient.Topology topology(String ip) throws Exception {
        JSONObject body = new JSONObject();
        body.put("includeDevices", false);
        JSONObject r = call(ip, "groups:1", "getGroups", household(ip), null, body).getJSONObject(1);
        java.util.Map<String, JSONObject> players = new java.util.HashMap<String, JSONObject>();
        JSONArray ps = r.optJSONArray("players");
        if (ps != null) for (int i = 0; i < ps.length(); i++) players.put(ps.getJSONObject(i).optString("id"), ps.getJSONObject(i));
        SonosClient.Topology t = new SonosClient.Topology();
        JSONArray gs = r.optJSONArray("groups");
        if (gs != null) for (int i = 0; i < gs.length(); i++) {
            JSONObject g = gs.getJSONObject(i);
            JSONArray ids = g.optJSONArray("playerIds");
            if (ids == null) continue;
            for (int k = 0; k < ids.length(); k++) {
                JSONObject p = players.get(ids.optString(k));
                if (p == null) continue;
                SonosClient.Room room = new SonosClient.Room();
                room.uuid = p.optString("id");
                room.name = p.optString("name");
                room.ip = hostOf(p.optString("websocketUrl"));
                room.port = port(p.optString("websocketUrl").replaceFirst("^wss://", "").replaceFirst("/.*$", ""));
                room.groupId = g.optString("id");
                room.coordinatorUuid = g.optString("coordinatorId");
                if (room.ip == null || t.byUuid.containsKey(room.uuid)) continue;
                t.rooms.add(room);
                t.byUuid.put(room.uuid, room);
            }
        }
        if (t.rooms.isEmpty()) throw new Exception("websocket: no room");
        return t;
    }

    /** "wss://192.168.1.20:1443/websocket/api" -> "192.168.1.20", or null when it is not a LAN address. */
    static String hostOf(String url) {
        if (url == null || !url.startsWith("wss://")) return null;
        String rest = url.substring(6);
        int slash = rest.indexOf('/');
        if (slash >= 0) rest = rest.substring(0, slash);
        int colon = rest.lastIndexOf(':');
        String host = colon >= 0 ? rest.substring(0, colon) : rest;
        return isLan(host) ? host : null;
    }

    /** The household id, read from the speaker's status page (needs port 1400). */
    private static String householdFromStatus(String ip) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://" + ip + ":1400/status/zp").openConnection();
        c.setConnectTimeout(3000);
        c.setReadTimeout(4000);
        try {
            InputStream in = c.getInputStream();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int r;
            while ((r = in.read(buf)) > 0 && b.size() < 200000) b.write(buf, 0, r);
            String x = b.toString("UTF-8");
            int i = x.indexOf("<HouseholdControlID>");
            int j = x.indexOf("</HouseholdControlID>");
            if (i < 0 || j < 0) throw new Exception("no household");
            return x.substring(i + 20, j);
        } finally { c.disconnect(); }
    }

    /** The group whose coordinator is the given player. */
    public static String groupFor(String ip, String household, String coordUuid) throws Exception {
        JSONObject body = new JSONObject();
        body.put("includeDevices", false);
        JSONArray r = call(ip, "groups:1", "getGroups", household, null, body);
        JSONArray gs = r.getJSONObject(1).optJSONArray("groups");
        if (gs != null) for (int i = 0; i < gs.length(); i++) {
            JSONObject g = gs.getJSONObject(i);
            if (coordUuid == null || coordUuid.equals(g.optString("coordinatorId"))) return g.getString("id");
        }
        throw new Exception("group not found");
    }

    /** The favourites the speaker knows, with the playable ones only. */
    public static List<SonosClient.Item> favorites(String ip, String household) throws Exception {
        JSONArray r = call(ip, "favorites:1", "getFavorites", household, null, null);
        JSONArray items = r.getJSONObject(1).optJSONArray("items");
        List<SonosClient.Item> out = new ArrayList<SonosClient.Item>();
        if (items == null) return out;
        for (int i = 0; i < items.length(); i++) {
            JSONObject f = items.getJSONObject(i);
            JSONObject res = f.optJSONObject("resource");
            if (res == null || !res.optBoolean("playable", true)) continue;
            SonosClient.Item it = new SonosClient.Item();
            it.title = f.optString("name");
            it.desc = f.optString("description");
            it.artUrl = f.optString("imageUrl", null);
            it.wsId = f.optString("id");
            if (it.title.length() > 0 && it.wsId.length() > 0) out.add(it);
        }
        return out;
    }

    public static void loadFavorite(String ip, String groupId, String favoriteId) throws Exception {
        JSONObject body = new JSONObject();
        body.put("favoriteId", favoriteId);
        body.put("playOnCompletion", true);
        call(ip, "favorites:1", "loadFavorite", null, groupId, body);
    }

    /** Starts a favourite with shuffle on or off (websocket only, UPnP not needed). */
    public static void loadFavorite(String ip, String groupId, String favoriteId, boolean shuffle) throws Exception {
        JSONObject body = new JSONObject();
        body.put("favoriteId", favoriteId);
        body.put("playOnCompletion", true);
        body.put("playModes", new JSONObject().put("shuffle", shuffle));
        call(ip, "favorites:1", "loadFavorite", null, groupId, body);
    }

    /** The Sonos playlists (saved queues), as items of kind 2 whose wsId is the playlist id. */
    public static List<SonosClient.Item> playlists(String ip, String household) throws Exception {
        JSONArray ps = call(ip, "playlists:1", "getPlaylists", household, null, null).getJSONObject(1).optJSONArray("playlists");
        List<SonosClient.Item> out = new ArrayList<SonosClient.Item>();
        if (ps == null) return out;
        for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.getJSONObject(i);
            SonosClient.Item it = new SonosClient.Item();
            it.kind = 2;
            it.title = p.optString("name");
            it.wsId = p.optString("id");
            if (it.title.length() > 0 && it.wsId.length() > 0) out.add(it);
        }
        return out;
    }

    public static void loadPlaylist(String ip, String groupId, String playlistId, boolean shuffle) throws Exception {
        JSONObject body = new JSONObject();
        body.put("playlistId", playlistId);
        body.put("playOnCompletion", true);
        body.put("action", "REPLACE");
        body.put("playModes", new JSONObject().put("shuffle", shuffle));
        call(ip, "playlists:1", "loadPlaylist", null, groupId, body);
    }

    public static void setShuffle(String ip, String groupId, boolean shuffle) throws Exception {
        JSONObject body = new JSONObject();
        body.put("playModes", new JSONObject().put("shuffle", shuffle));
        call(ip, "playback:1", "setPlayModes", null, groupId, body);
    }

    /** The group led by groupId gets exactly these rooms. */
    public static void setGroupMembers(String ip, String groupId, List<String> playerIds) throws Exception {
        JSONObject body = new JSONObject();
        body.put("playerIds", new JSONArray(playerIds));
        call(ip, "groups:1", "setGroupMembers", null, groupId, body);
    }

    /**
     * Adds then removes rooms in one command (Sonos adds first, then removes). Removing the coordinator is allowed:
     * Sonos hands the music over to another room of the group, which keeps playing.
     */
    public static void modifyGroupMembers(String ip, String groupId, List<String> add, List<String> remove) throws Exception {
        JSONObject body = new JSONObject();
        body.put("playerIdsToAdd", new JSONArray(add));
        body.put("playerIdsToRemove", new JSONArray(remove));
        call(ip, "groups:1", "modifyGroupMembers", null, groupId, body);
    }

    /** A new group made of these rooms (they leave their groups). Returns the new group: id, coordinatorId. */
    public static JSONObject createGroup(String ip, String household, List<String> playerIds) throws Exception {
        JSONObject body = new JSONObject();
        body.put("playerIds", new JSONArray(playerIds));
        JSONObject r = call(ip, "groups:1", "createGroup", household, null, body).getJSONObject(1);
        JSONObject g = r.optJSONObject("group");
        return g != null ? g : r;
    }

    /** What the group is playing now, for the journal: "container | track". */
    public static String nowPlaying(String ip, String groupId) throws Exception {
        JSONArray r = call(ip, "playbackMetadata:1", "getMetadataStatus", null, groupId, null);
        JSONObject b = r.getJSONObject(1);
        JSONObject c = b.optJSONObject("container");
        JSONObject cur = b.optJSONObject("currentItem");
        JSONObject tr = cur == null ? null : cur.optJSONObject("track");
        return (c == null ? "?" : c.optString("name", "?")) + " | " + (tr == null ? "?" : tr.optString("name", "?"));
    }

    /** The track after the current one, or null. */
    public static SonosClient.Item nextTrack(String ip, String groupId) throws Exception {
        JSONArray r = call(ip, "playbackMetadata:1", "getMetadataStatus", null, groupId, null);
        JSONObject n = r.getJSONObject(1).optJSONObject("nextItem");
        JSONObject t = n == null ? null : n.optJSONObject("track");
        if (t == null) return null;
        SonosClient.Item it = new SonosClient.Item();
        it.title = t.optString("name");
        JSONObject ar = t.optJSONObject("artist");
        it.artist = ar == null ? "" : ar.optString("name");
        JSONObject al = t.optJSONObject("album");
        it.album = al == null ? "" : al.optString("name");
        it.artUrl = artOf(ip, t);
        return it.title.length() == 0 ? null : it;
    }

    /**
     * All the cover addresses of a track or container, internet ones first: the speaker's own art service (port 1400)
     * may be refused when UPnP is switched off.
     */
    static void artsOf(String ip, JSONObject t, List<String> out) {
        List<String> local = new ArrayList<String>();
        List<String> all = new ArrayList<String>();
        String u = t.optString("imageUrl", "");
        if (u.length() > 0) all.add(u);
        JSONArray ims = t.optJSONArray("images");
        for (int i = 0; ims != null && i < ims.length(); i++) {
            JSONObject im = ims.optJSONObject(i);
            String v = im == null ? "" : im.optString("url", "");
            if (v.length() > 0 && !all.contains(v)) all.add(v);
        }
        String built = artOf(ip, t);
        if (built != null && !all.contains(built)) all.add(built);
        for (String v : all) {
            if (v.contains(":1400/")) local.add(v);
            else if (!out.contains(v)) out.add(v);
        }
        for (String v : local) if (!out.contains(v)) out.add(v);
    }

    /** Cover of a track from the metadata, or null. */
    static String artOf(String addr, JSONObject t) {
        String ip = host(addr);
        String art = t.optString("imageUrl", "");
        if (art.length() == 0) {
            JSONArray ims = t.optJSONArray("images");
            JSONObject im = ims == null ? null : ims.optJSONObject(0);
            art = im == null ? "" : im.optString("url", "");
        }
        if (art.length() == 0) {
            // No cover given (Spotify Connect): the speaker serves it from its own art service, built from the track id
            JSONObject id = t.optJSONObject("id");
            String obj = id == null ? "" : id.optString("objectId");
            if (obj.startsWith("spotify:track:")) {
                String sid = id.optString("serviceId", "9");
                String acc = id.optString("accountId", "sn_2");
                String sn = acc.startsWith("sn_") ? acc.substring(3) : "2";
                art = "http://" + ip + ":1400/getaa?s=1&u=x-sonos-spotify%3aspotify%253atrack%253a" + obj.substring(14)
                        + "%3fsid%3d" + sid + "%26flags%3d8232%26sn%3d" + sn;
            }
        }
        return art.length() == 0 ? null : art;
    }

    // ---------------------------------------------------------------- what plays, and the remote (used when UPnP is off)

    /** What a group plays, read in one connection to its coordinator. */
    public static final class Now {
        public String state = "";              // PLAYBACK_STATE_PLAYING, _PAUSED, _IDLE, _BUFFERING
        public long positionMs, durationMs;
        public long stampMs;                   // elapsedRealtime when the position was read
        public String title = "", artist = "", album = "", artUrl, trackType = "", objectId = "";
        /** Every cover address offered for the current track, best first (artUrl is the first one). */
        public final List<String> artUrls = new ArrayList<String>();
        public String containerName = "", containerType = "", containerId = "", serviceName = "", serviceId = "";
        public String streamInfo = "";
        public SonosClient.Item next;
        public int volume = -1;
        public boolean muted;
    }

    public static Now now(String ip, String groupId, boolean withVolume) throws Exception {
        Conn c = open(ip);
        try {
            JSONObject st = c.send("playback:1", "getPlaybackStatus", null, groupId, null, null).getJSONObject(1);
            long stamp = clock();
            JSONObject m = c.send("playbackMetadata:1", "getMetadataStatus", null, groupId, null, null).getJSONObject(1);
            JSONObject v = withVolume ? c.send("groupVolume:1", "getVolume", null, groupId, null, null).getJSONObject(1) : null;
            return parse(ip, st, stamp, m, v);
        } finally {
            c.close();
        }
    }

    /**
     * What a group plays, from its playback status (read at {@code stampMs}), its metadata and, if given, its volume.
     * Same objects whether they come from a request or from a notification (see WsWatch).
     */
    static Now parse(String ip, JSONObject st, long stampMs, JSONObject m, JSONObject v) {
        Now n = new Now();
        n.stampMs = stampMs;
        n.state = st.optString("playbackState");
        n.positionMs = st.optLong("positionMillis");
        JSONObject con = m.optJSONObject("container");
        if (con != null) {
            n.containerName = con.optString("name");
            n.containerType = con.optString("type");
            JSONObject cid = con.optJSONObject("id");
            if (cid != null) { n.containerId = cid.optString("objectId"); n.serviceId = cid.optString("serviceId"); }
            JSONObject svc = con.optJSONObject("service");
            if (svc != null) n.serviceName = svc.optString("name");
        }
        n.streamInfo = m.optString("streamInfo");
        JSONObject cur = m.optJSONObject("currentItem");
        JSONObject t = cur == null ? null : cur.optJSONObject("track");
        if (t != null) {
            n.title = t.optString("name");
            n.trackType = t.optString("type");
            JSONObject ar = t.optJSONObject("artist");
            n.artist = ar == null ? "" : ar.optString("name");
            JSONObject al = t.optJSONObject("album");
            n.album = al == null ? "" : al.optString("name");
            n.durationMs = t.optLong("durationMillis");
            JSONObject id = t.optJSONObject("id");
            if (id != null) { n.objectId = id.optString("objectId"); if (n.serviceId.length() == 0) n.serviceId = id.optString("serviceId"); }
            JSONObject svc = t.optJSONObject("service");
            if (svc != null && n.serviceName.length() == 0) n.serviceName = svc.optString("name");
            artsOf(ip, t, n.artUrls);
        }
        if (con != null) artsOf(ip, con, n.artUrls);
        n.artUrl = n.artUrls.isEmpty() ? null : n.artUrls.get(0);
        JSONObject nx = m.optJSONObject("nextItem");
        JSONObject nt = nx == null ? null : nx.optJSONObject("track");
        if (nt != null && nt.optString("name").length() > 0) {
            SonosClient.Item it = new SonosClient.Item();
            it.title = nt.optString("name");
            JSONObject ar = nt.optJSONObject("artist");
            it.artist = ar == null ? "" : ar.optString("name");
            JSONObject al = nt.optJSONObject("album");
            it.album = al == null ? "" : al.optString("name");
            List<String> na = new ArrayList<String>();
            artsOf(ip, nt, na);
            it.artUrl = na.isEmpty() ? null : na.get(0);
            it.kind = 5;      // jump = skip to next
            n.next = it;
        }
        if (v != null) {
            n.volume = v.optInt("volume", -1);
            n.muted = v.optBoolean("muted");
        }
        return n;
    }

    /** The device clock used by TrackState (falls back to the JVM clock when tests run off Android). */
    static long clock() {
        try { return android.os.SystemClock.elapsedRealtime(); } catch (RuntimeException | LinkageError e) { return System.nanoTime() / 1000000L; }
    }

    /** Is the group playing? (one short request) */
    public static boolean playing(String ip, String groupId) throws Exception {
        String s = call(ip, "playback:1", "getPlaybackStatus", null, groupId, null).getJSONObject(1).optString("playbackState");
        return "PLAYBACK_STATE_PLAYING".equals(s) || "PLAYBACK_STATE_BUFFERING".equals(s);
    }

    /** playback:1 command without parameters: play, pause, skipToNextTrack, skipToPreviousTrack. */
    public static void playback(String ip, String groupId, String command) throws Exception {
        call(ip, "playback:1", command, null, groupId, null);
    }

    public static void seek(String ip, String groupId, long ms) throws Exception {
        JSONObject b = new JSONObject();
        b.put("positionMillis", Math.max(0, ms));
        call(ip, "playback:1", "seek", null, groupId, b);
    }

    public static void setGroupVolume(String ip, String groupId, int v) throws Exception {
        JSONObject b = new JSONObject();
        b.put("volume", Math.max(0, Math.min(100, v)));
        call(ip, "groupVolume:1", "setVolume", null, groupId, b);
    }

    public static void setGroupMute(String ip, String groupId, boolean m) throws Exception {
        JSONObject b = new JSONObject();
        b.put("muted", m);
        call(ip, "groupVolume:1", "setMute", null, groupId, b);
    }

    /** A room's own volume: asked to that room itself. */
    public static int playerVolume(String ip, String playerId) throws Exception {
        return call(ip, "playerVolume:1", "getVolume", null, null, playerId, null).getJSONObject(1).optInt("volume", -1);
    }

    public static void setPlayerVolume(String ip, String playerId, int v) throws Exception {
        JSONObject b = new JSONObject();
        b.put("volume", Math.max(0, Math.min(100, v)));
        call(ip, "playerVolume:1", "setVolume", null, null, playerId, b);
    }
}
