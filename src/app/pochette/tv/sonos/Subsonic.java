package app.pochette.tv.sonos;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The owner's own music server (Navidrome, or another one that speaks the Subsonic protocol). The speakers read the songs
 * straight from it, so the address of a song carries the access key. The password itself is never kept: only a key made from it.
 */
public final class Subsonic {
    /** What the owner reads when the connection fails. */
    static final class No extends Exception {
        final boolean login;
        No(boolean login, String m) { super(m); this.login = login; }
    }

    public static final class Track { String id = "", title = "", artist = "", album = "", cover = "", type = "", suffix = ""; int sec, rate; String uri = "", meta = ""; }

    /** An album or a playlist of the library; {@code kind}: "album" or "playlist". */
    public static final class Entry {
        public final String kind, id, title, sub;
        /** Address of the cover, "" when there is none. */
        public String art = "";
        /** For the library of the Sonos system: how the speaker calls it. */
        String uri = "";
        public Entry(String kind, String id, String title, String sub) { this.kind = kind; this.id = id; this.title = title; this.sub = sub; }
    }

    static final int MAX_SONGS = 1000;
    private static final int PAGE = 500, MAX_ALBUMS = 3000;
    final String base, user, salt, token;

    Subsonic(String base, String user, String salt, String token) { this.base = base; this.user = user; this.salt = salt; this.token = token; }

    static Subsonic saved(String s) {
        String[] k = s.split("\n", -1);
        return k.length == 4 && k[0].length() > 0 ? new Subsonic(k[0], k[1], k[2], k[3]) : null;
    }
    String save() { return base + "\n" + user + "\n" + salt + "\n" + token; }

    /** Finds the server from what was typed: with or without http://, the port, or the end of the page's address. */
    static Subsonic connect(String address, String user, String password) throws Exception {
        String a = address.trim();
        if (a.length() == 0 || user.trim().length() == 0 || a.matches("(?s).*[\\s<>\"\\\\].*")) throw new No(false, "address");
        int cut = a.indexOf("/app");
        if (cut > 8 || cut > 0 && !a.contains("://")) a = a.substring(0, cut);
        a = a.replaceAll("[?#].*$", "").replaceAll("/+$", "");
        String low = a.toLowerCase(Locale.ROOT);
        List<String> tries = new ArrayList<String>();
        if (low.startsWith("http://") || low.startsWith("https://")) tries.add(a);
        else { tries.add("http://" + a); tries.add("https://" + a); }
        String first = tries.get(0), host = first.substring(first.indexOf("://") + 3);
        if (host.matches("[^/:]+")) tries.add(1, "http://" + host + ":4533");      // the port of Navidrome was left out
        byte[] r = new byte[8];
        new SecureRandom().nextBytes(r);
        String salt = hex(r);
        String token = hex(MessageDigest.getInstance("MD5").digest((password + salt).getBytes("UTF-8")));
        No no = null;
        for (String t : tries) {
            Subsonic s = new Subsonic(t, user.trim(), salt, token);
            try { s.ask("ping", ""); return s; }
            catch (No e) { if (e.login) throw e; no = e; }
            catch (Exception e) { if (no == null) no = new No(false, e.getClass().getSimpleName()); }
        }
        throw no;
    }

    static List<String> nets;                                                       // the tests look elsewhere
    /** The Navidrome servers of the home network, on their usual port (they tell their name without a login). About 2 s. */
    public static List<String> find() {
        final List<String> found = java.util.Collections.synchronizedList(new ArrayList<String>());
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(48);
        for (String prefix : nets != null ? nets : SonosClient.localPrefixes()) for (int i = 1; i < 255; i++) {
            final String at = prefix + i;
            ex.execute(new Runnable() { @Override public void run() {
                java.net.Socket so = new java.net.Socket();
                try {
                    so.connect(new java.net.InetSocketAddress(at, 4533), 350);
                    so.close();
                    if (Smapi.http("http://" + at + ":4533/rest/ping?v=1.16.1&c=Pochette&f=json", null, null).toLowerCase(Locale.ROOT).contains("\"navidrome\"")) found.add(at + ":4533");
                } catch (Exception ignored) { /* nothing there */
                } finally { try { so.close(); } catch (Exception ignored) { /* closed */ } }
            } });
        }
        ex.shutdown();
        try { ex.awaitTermination(12, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { /* what was found so far */ }
        ex.shutdownNow();
        List<String> l = new ArrayList<String>(found);
        java.util.Collections.sort(l);
        app.pochette.tv.core.Journal.i("Navidrome", "servers found: " + l.size());
        return l;
    }

    private static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x & 0xFF)); return s.toString(); }

    private String url(String method, String more) throws Exception {
        return base + "/rest/" + method + "?u=" + Smapi.enc(user) + "&t=" + token + "&s=" + salt + "&v=1.16.1&c=Pochette" + more;
    }

    private JSONObject ask(String method, String more) throws Exception {
        JSONObject o;
        String r = Smapi.http(url(method, more + "&f=json"), null, null);
        try { o = new JSONObject(r).getJSONObject("subsonic-response"); } catch (org.json.JSONException e) { throw new No(false, "not a Subsonic server"); }
        if ("ok".equals(o.optString("status"))) return o;
        JSONObject e = o.optJSONObject("error");
        int code = e == null ? 0 : e.optInt("code");
        throw new No(code >= 40 && code <= 50, "Subsonic error " + code);
    }

    List<Track> search(String q, int max) throws Exception {
        JSONObject o = ask("search3", "&artistCount=0&albumCount=0&songCount=" + max + "&query=" + Smapi.enc(q)).optJSONObject("searchResult3");
        return tracks(o == null ? null : o.optJSONArray("song"));
    }

    List<Entry> list(String kind) throws Exception {
        List<Entry> l = new ArrayList<Entry>();
        if (kind.equals("playlists")) {
            JSONObject o = ask("getPlaylists", "").optJSONObject("playlists");
            JSONArray a = o == null ? null : o.optJSONArray("playlist");
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject p = a.getJSONObject(i);
                if (p.optInt("songCount") > 0) l.add(cover(new Entry("playlist", p.optString("id"), p.optString("name"), ""), p));
            }
            return l;
        }
        boolean recent = kind.equals("newest");
        for (int from = 0; from < MAX_ALBUMS; from += PAGE) {
            JSONObject o = ask("getAlbumList2", recent ? "&type=newest&size=60" : "&type=alphabeticalByName&size=" + PAGE + "&offset=" + from).optJSONObject("albumList2");
            JSONArray a = o == null ? null : o.optJSONArray("album");
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject p = a.getJSONObject(i);
                l.add(cover(new Entry("album", p.optString("id"), p.optString("name"), p.optString("artist")), p));
            }
            if (recent || a == null || a.length() < PAGE) break;
        }
        return l;
    }

    private Entry cover(Entry e, JSONObject p) throws Exception {
        if (p.optString("coverArt").length() > 0) e.art = url("getCoverArt", "&size=300&id=" + Smapi.enc(p.optString("coverArt")));
        return e;
    }

    List<Track> songs(Entry e) throws Exception {
        boolean album = e.kind.equals("album");
        JSONObject o = ask(album ? "getAlbum" : "getPlaylist", "&id=" + Smapi.enc(e.id)).optJSONObject(album ? "album" : "playlist");
        return tracks(o == null ? null : o.optJSONArray(album ? "song" : "entry"));
    }

    private static List<Track> tracks(JSONArray a) throws Exception {
        List<Track> l = new ArrayList<Track>();
        for (int i = 0; a != null && i < a.length() && l.size() < MAX_SONGS; i++) {
            JSONObject o = a.getJSONObject(i);
            Track t = new Track();
            t.id = o.optString("id"); t.title = o.optString("title"); t.artist = o.optString("artist"); t.album = o.optString("album"); t.cover = o.optString("coverArt");
            t.type = o.optString("contentType"); t.suffix = o.optString("suffix").toLowerCase(Locale.ROOT); t.sec = o.optInt("duration"); t.rate = o.optInt("samplingRate");
            if (t.id.length() > 0 && t.title.length() > 0) l.add(t);
        }
        return l;
    }

    /** Sonos reads these as they are, up to 48 kHz; the server turns the others into MP3. */
    private static boolean plays(Track t) {
        return t.rate <= 48000 && (t.suffix.equals("mp3") || t.suffix.equals("flac") || t.suffix.equals("m4a") || t.suffix.equals("ogg"));
    }

    /** The end of the address tells the speaker what sound it is. */
    String uri(Track t) throws Exception {
        boolean as = plays(t);
        return url("stream", "&id=" + Smapi.enc(t.id) + (as ? "&format=raw" : "&format=mp3&maxBitRate=320&estimateContentLength=true") + "&x=." + (as ? t.suffix : "mp3"));
    }

    String meta(Track t) throws Exception {
        String type = !plays(t) ? "audio/mpeg" : t.type.length() > 0 ? t.type : "audio/mpeg";
        return "<DIDL-Lite xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\" xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\">"
                + "<item id=\"" + SonosClient.escape(t.id) + "\" parentID=\"-1\" restricted=\"true\"><dc:title>" + SonosClient.escape(t.title) + "</dc:title><dc:creator>" + SonosClient.escape(t.artist)
                + "</dc:creator><upnp:album>" + SonosClient.escape(t.album) + "</upnp:album>"
                + (t.cover.length() == 0 ? "" : "<upnp:albumArtURI>" + SonosClient.escape(url("getCoverArt", "&size=600&id=" + Smapi.enc(t.cover))) + "</upnp:albumArtURI>")
                + "<upnp:class>object.item.audioItem.musicTrack</upnp:class><res protocolInfo=\"http-get:*:" + SonosClient.escape(type) + ":*\" duration=\""
                + String.format(Locale.ROOT, "%d:%02d:%02d", t.sec / 3600, t.sec / 60 % 60, t.sec % 60) + "\">" + SonosClient.escape(uri(t)) + "</res></item></DIDL-Lite>";
    }
}
