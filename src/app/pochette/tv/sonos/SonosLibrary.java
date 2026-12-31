package app.pochette.tv.sonos;

import app.pochette.tv.core.Journal;
import app.pochette.tv.core.T;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The music library of the Sonos system: the folder of a computer or a NAS shared in the Sonos app. The speakers keep its
 * index and answer for it, so there is nothing to connect here.
 */
public final class SonosLibrary {
    public static final String ALBUMS = "A:ALBUM", ARTISTS = "A:ALBUMARTIST", PLAYLISTS = "A:PLAYLISTS";
    private static final int PAGE = 200, MAX = 3000;

    private SonosLibrary() { }

    /** A folder is shared, and it holds songs. */
    static boolean there(String ip) throws Exception { return !SonosClient.browse(ip, "A:TRACKS", 0, 1).isEmpty(); }

    /** The albums, the artists or the playlists; or what an artist has, with the id of that artist. */
    static List<Subsonic.Entry> list(String ip, String id, int max) throws Exception {
        List<Subsonic.Entry> l = new ArrayList<Subsonic.Entry>();
        for (int from = 0; from < Math.min(max, MAX); from += PAGE) {
            List<SonosClient.Item> page = SonosClient.browse(ip, SonosClient.escape(id), from, Math.min(PAGE, max));
            for (SonosClient.Item it : page) {
                String at = SonosClient.unescape(it.objId);
                if (at == null || at.length() == 0 || it.title.length() == 0) continue;
                boolean artist = id.equals(ARTISTS), every = id.startsWith(ARTISTS + "/") && at.endsWith("/");
                Subsonic.Entry e = new Subsonic.Entry(artist ? "artist" : every ? "every" : id.equals(PLAYLISTS) ? "playlist" : "album", at,
                        every ? T.t("Toutes les chansons") : it.title, artist || every || id.equals(PLAYLISTS) ? "" : it.artist);
                e.uri = it.uri;
                if (it.artUrl != null) e.art = it.artUrl;
                l.add(e);
            }
            if (page.size() < Math.min(PAGE, max)) break;
        }
        return l;
    }

    /** What the speaker needs to put it in its queue. */
    static SonosClient.Item item(Subsonic.Entry e) {
        SonosClient.Item it = new SonosClient.Item();
        it.title = e.title;
        it.uri = e.uri;
        it.meta = meta("container", e.id, e.title, e.kind.equals("album") ? "object.container.album.musicAlbum" : "object.container.playlistContainer");
        return it;
    }

    static boolean owns(SonosClient.Item it) { return it.meta.contains("RINCON_AssociatedZPUDN"); }

    /**
     * Plays the queue just written. The speakers list the albums from their index even when the computer or the NAS does not
     * answer: the song may only fail here, so a second try, then the reason is told.
     */
    static void start(String ip) throws Exception {
        String state = "", status = "", refused = "";
        for (int go = 0; go < 2; go++) {
            try { SonosClient.play(ip); refused = ""; } catch (SonosClient.HttpError e) { refused = e.getMessage(); }
            for (int i = 0; i < 8; i++) {
                android.os.SystemClock.sleep(500);
                String r = SonosClient.avt(ip, "GetTransportInfo", null);
                state = SonosClient.tag(r, "CurrentTransportState"); status = SonosClient.tag(r, "CurrentTransportStatus");
                if ("PLAYING".equals(state)) { Journal.i("Library", "playing" + (go > 0 ? " at the second try" : "")); return; }
                if (refused.length() > 0 && i == 2) break;
            }
        }
        String queue = "?";
        try {
            List<SonosClient.Item> l = SonosClient.browse(ip, "Q:0", 0, 100);
            String u = l.isEmpty() ? "" : l.get(0).uri;
            int dot = u.lastIndexOf('.');
            queue = l.size() + " songs" + (u.length() == 0 ? "" : ", " + u.substring(0, Math.max(0, u.indexOf(':'))) + (dot > 0 && u.length() - dot < 7 ? " " + u.substring(dot) : ""));   // never the path
        } catch (Exception e) { Journal.w("Library", e); }
        Journal.w("Library", "not playing: state=" + state + " status=" + status + " queue=" + queue + (refused.length() > 0 ? " play=" + refused : ""));
        throw new Exception(T.t("Sonos n'arrive pas à lire le dossier partagé"));
    }

    /** Songs by title, then those of the artists of that name, then those that have every word somewhere. */
    static List<Subsonic.Track> search(String ip, String q, int max) throws Exception {
        List<Subsonic.Track> out = new ArrayList<Subsonic.Track>();
        Set<String> seen = new HashSet<String>();
        add(out, seen, SonosClient.browse(ip, "A:TRACKS:" + Smapi.enc(q), 0, max), null, max);
        String[] words = MusicServices.plain(q).split(" ");
        if (out.size() < max) byArtist(ip, q, null, out, seen, max);
        if (out.isEmpty() && words.length > 1) {
            List<String> l = new ArrayList<String>();
            for (String w : q.trim().split("\\s+")) if (w.length() > 2) l.add(w);
            java.util.Collections.sort(l, new java.util.Comparator<String>() { @Override public int compare(String a, String b) { return b.length() - a.length(); } });
            for (int i = 0; i < l.size() && i < 3 && out.isEmpty(); i++) {
                add(out, seen, SonosClient.browse(ip, "A:TRACKS:" + Smapi.enc(l.get(i)), 0, PAGE), words, max);
                if (out.isEmpty()) byArtist(ip, l.get(i), words, out, seen, max);
            }
        }
        return out;
    }

    private static void byArtist(String ip, String name, String[] words, List<Subsonic.Track> out, Set<String> seen, int max) throws Exception {
        for (SonosClient.Item a : SonosClient.browse(ip, ARTISTS + ":" + Smapi.enc(name), 0, 3)) {
            if (out.size() >= max) return;
            if (a.objId != null && a.objId.length() > 0) add(out, seen, SonosClient.browse(ip, a.objId + "/", 0, words == null ? max : PAGE), words, max);
        }
    }

    private static void add(List<Subsonic.Track> out, Set<String> seen, List<SonosClient.Item> l, String[] words, int max) {
        for (SonosClient.Item it : l) {
            if (out.size() >= max) return;
            String id = SonosClient.unescape(it.objId);
            if (id == null || it.title.length() == 0 || it.uri.length() == 0 || it.uri.startsWith("x-rincon-playlist:")) continue;
            String all = MusicServices.plain(it.title + " " + it.artist + " " + it.album);
            boolean fits = true;
            if (words != null) for (String w : words) if (!all.contains(w)) fits = false;
            if (!fits || !seen.add(id)) continue;
            Subsonic.Track t = new Subsonic.Track();
            t.id = id; t.title = it.title; t.artist = it.artist; t.album = it.album;
            t.uri = it.uri;
            t.meta = meta("item", id, it.title, "object.item.audioItem.musicTrack");
            out.add(t);
        }
    }

    private static String meta(String tag, String id, String title, String cls) {
        int cut = id.lastIndexOf('/');
        return "<DIDL-Lite xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\" "
                + "xmlns:r=\"urn:schemas-rinconnetworks-com:metadata-1-0/\" xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\">"
                + "<" + tag + " id=\"" + SonosClient.escape(id) + "\" parentID=\"" + (id.startsWith("A:") && cut > 0 ? SonosClient.escape(id.substring(0, cut)) : tag.equals("item") ? "A:TRACKS" : PLAYLISTS)
                + "\" restricted=\"true\"><dc:title>" + SonosClient.escape(title) + "</dc:title><upnp:class>" + cls
                + "</upnp:class><desc id=\"cdudn\" nameSpace=\"urn:schemas-rinconnetworks-com:metadata-1-0/\">RINCON_AssociatedZPUDN</desc></" + tag + "></DIDL-Lite>";
    }
}
