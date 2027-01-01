package app.pochette.tv.sonos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The owner's own playlists and albums in a music service they authorised: the same menus the Sonos app shows, so nothing has
 * to be added to the Sonos favourites first. The menus are found once by their id, each service has its own.
 */
final class ServiceLists {
    static final int MAX = 1000;
    private static final Pattern MINE = Pattern.compile("(?i)\\b(my|your|mes|ma|mon|tes|ta|vos|votre|mis?|tus?)\\b|library|biblioth|bibliotec|collection|colecci");

    /** Ids of the menus that hold the playlists and the albums; several are shown as one list. */
    final List<String> playlists = new ArrayList<String>(), albums = new ArrayList<String>();

    boolean none() { return playlists.isEmpty() && albums.isEmpty(); }

    String save() { return join(playlists) + "\n" + join(albums); }
    private static String join(List<String> l) { StringBuilder b = new StringBuilder(); for (String s : l) b.append(b.length() > 0 ? "\t" : "").append(s); return b.toString(); }
    static ServiceLists saved(String s) {
        String[] p = s.split("\n", -1);
        if (p.length != 2) return null;
        ServiceLists l = new ServiceLists();
        for (String x : p[0].split("\t")) if (x.length() > 0) l.playlists.add(x);
        for (String x : p[1].split("\t")) if (x.length() > 0) l.albums.add(x);
        return l.none() ? null : l;
    }

    static ServiceLists find(String slug, Smapi api) throws Exception {
        ServiceLists l = new ServiceLists();
        List<Smapi.Found> root = api.browse("root", 100, true);
        if ("qobuz".equals(slug)) {
            for (Smapi.Found f : root) {
                if (f.id.equals("playlists")) l.playlists.add(f.id);
                if (f.id.equals("favorites")) l.albums.add("favorites:albums");
            }
        } else if ("tidal".equals(slug)) {
            for (Smapi.Found f : root) if (f.id.endsWith("my_collection")) for (Smapi.Found g : api.browse(f.id, 50, true)) {
                if (g.id.endsWith("/favorites/albums")) l.albums.add(g.id);
                if (g.id.endsWith("user/playlists")) for (Smapi.Found h : api.browse(g.id, 20, true))
                    if (h.id.endsWith("/favorites/playlists")) l.playlists.add(h.id); else if (h.id.endsWith("/playlists")) l.playlists.add(0, h.id);   // their own first
            }
        }
        if (!l.none()) return l;
        // the others, and those above should they move their menus: « Your music » › « Playlists », « Albums »
        for (int pass = 0; pass < 2 && l.none(); pass++) for (Smapi.Found f : root) {
            if (!f.folder || MINE.matcher(f.title).find() != (pass == 0) || pass == 1 && !"spotify".equals(slug)) continue;
            for (Smapi.Found g : api.browse(f.id, 50, true)) {
                if (!g.folder) continue;
                boolean sure = "spotify".equals(slug);
                if (l.playlists.isEmpty() && (sure ? g.id.equals("playlists") : g.title.matches("(?i).*(playlist|listas).*"))) l.playlists.add(g.id);
                if (l.albums.isEmpty() && (sure ? g.id.endsWith("albums") : g.title.matches("(?i).*([aá]lbum).*"))) l.albums.add(g.id);
            }
            if (pass == 1 && l.playlists.isEmpty()) l.albums.clear();             // the albums of the catalogue, not theirs
            if (!l.none()) break;
        }
        return l;
    }

    List<Subsonic.Entry> list(Smapi api, boolean album) throws Exception {
        List<Subsonic.Entry> out = new ArrayList<Subsonic.Entry>();
        Set<String> seen = new HashSet<String>();
        for (String id : album ? albums : playlists) add(out, seen, api, id, album, 0);
        return out;
    }

    private static void add(List<Subsonic.Entry> out, Set<String> seen, Smapi api, String id, boolean album, int depth) throws Exception {
        for (Smapi.Found f : api.browse(id, MAX, true)) {
            if (!f.folder || out.size() >= MAX || !seen.add(f.id)) continue;
            if (!album && f.type.matches("(?i)container|collection|favorites")) {                   // playlists the owner filed in a folder
                if (depth < 2) try { add(out, seen, api, f.id, false, depth + 1); } catch (Smapi.Fault e) { if (e.auth()) throw e; }
                continue;
            }
            Subsonic.Entry e = new Subsonic.Entry(album ? "album" : "playlist", f.id, f.title, album ? f.artist : "");
            if (f.art.startsWith("http")) e.art = f.art;
            out.add(e);
        }
    }

    /** What the speaker needs: the address Sonos writes itself when the account number is known, else the short one. */
    static SonosClient.Item item(MusicServices.Service s, Subsonic.Entry e) throws Exception {
        boolean album = e.kind.equals("album");
        String id = (album ? "1004206c" : "1006206c") + Smapi.enc(e.id), uri = "x-rincon-cpcontainer:" + id;
        SonosClient.Item it = new SonosClient.Item();
        it.title = e.title;
        it.meta = "<DIDL-Lite xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\" "
                + "xmlns:r=\"urn:schemas-rinconnetworks-com:metadata-1-0/\" xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\">"
                + "<item id=\"" + id + "\" parentID=\"-1\" restricted=\"true\"><dc:title>" + SonosClient.escape(e.title) + "</dc:title><upnp:class>"
                + (album ? "object.container.album.musicAlbum" : "object.container.playlistContainer")
                + "</upnp:class><desc id=\"cdudn\" nameSpace=\"urn:schemas-rinconnetworks-com:metadata-1-0/\">SA_RINCON" + s.type() + "_X_#Svc" + s.type() + "-0-Token</desc></item></DIDL-Lite>";
        it.uris = new ArrayList<String>();
        if (s.sn.length() > 0) it.uris.add(uri + "?sid=" + s.sid + "&flags=8300&sn=" + s.sn);
        it.uris.add(uri);
        it.uri = it.uris.get(0);
        return it;
    }
}
