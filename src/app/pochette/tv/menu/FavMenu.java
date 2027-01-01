package app.pochette.tv.menu;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.T;
import app.pochette.tv.sonos.MusicServices;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.SonosClient;
import app.pochette.tv.sonos.SonosLibrary;
import app.pochette.tv.sonos.SonosRadio;
import app.pochette.tv.sonos.Subsonic;
import app.pochette.tv.ui.MenuOverlay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The Favourites section: plays a Sonos favourite or playlist in the rooms already playing, without touching volume, rooms or ambiance. */
public final class FavMenu {
    private final MenuEnv env;
    private final Favorites favorites;
    private boolean arrange;          // "Rearrange" mode: pick a favourite, then move it
    private String arrangeSel;        // key of the picked-up favourite

    public FavMenu(MenuEnv env) {
        this.env = env;
        favorites = new Favorites(env);
        favorites.covers = true;
    }

    /** The section was opened: reload the list. */
    public void open() {
        arrange = false; arrangeSel = null; path.clear();
        favorites.reload();
        if (env.poller() != null && !env.poller().services.hasRadio()) env.poller().services.scanLater();
        libraryCovers();
        sharedCovers();
        ownCovers();
        if (env.poller() != null) env.poller().findLists(new Runnable() { @Override public void run() { ownCovers(); env.menu().refresh(); } });
    }

    // ---- Sonos Radio: its own list inside the section

    private static final class Folder { String title; String from; List<SonosRadio.Entry> list; String error; List<Subsonic.Entry> own; String kind; boolean shared; MusicServices.Service svc; }
    /** The folders opened, the last one is on screen; empty: the favourites. */
    private final List<Folder> path = new ArrayList<Folder>();

    private void openRadio(SonosRadio.Entry e, String from) {
        final Folder f = new Folder();
        f.title = e == null ? "Sonos Radio" : e.title;
        f.from = from;
        path.add(f);
        env.poller().loadRadio(e, new Poller.Radios() {
            @Override public void got(List<SonosRadio.Entry> l, String error) {
                f.list = l; f.error = error;
                if (path.isEmpty() || path.get(path.size() - 1) != f) return;       // left meanwhile
                env.menu().refresh();
                env.menu().focusOn("r:0");
            }
        });
        env.menu().refresh();
    }

    // ---- the owner's music server, and the library shared in the Sonos app: covers, one list at a time

    /** The lists of the library, in the order of their buttons. */
    private static final String[] LISTS = { "newest", "albums", "playlists" };
    private static final String[] SHARED = { SonosLibrary.ALBUMS, SonosLibrary.ARTISTS, SonosLibrary.PLAYLISTS };
    private static final String OWN_PLAYLISTS = "S:playlists", OWN_ALBUMS = "S:albums";
    private static String listName(String k) {
        if (k.startsWith("S:")) return k.equals(OWN_ALBUMS) ? T.t("Albums") : T.t("Playlists");
        if (k.startsWith("A:")) return k.equals(SonosLibrary.ALBUMS) ? T.t("Albums") : k.equals(SonosLibrary.ARTISTS) ? T.t("Artistes") : T.t("Playlists");
        return k.equals("newest") ? T.t("Albums récents") : k.equals("albums") ? T.t("Tous les albums") : T.t("Playlists");
    }

    private void openLibrary(String kind, String title, boolean shared, String from) { openLibrary(kind, title, shared, null, from); }
    private void openLibrary(String kind, String title, boolean shared, MusicServices.Service svc, String from) {
        final Folder f = new Folder();
        f.svc = svc;
        f.title = title;
        f.shared = shared;
        f.kind = kind;
        f.from = from;
        path.add(f);
        loadLibrary(f, true);
    }

    private void loadLibrary(final Folder f, final boolean enter) {
        final String kind = f.kind;
        f.own = null; f.error = null;
        Poller.Library cb = new Poller.Library() {
            @Override public void got(List<Subsonic.Entry> l, String error) {
                if (!kind.equals(f.kind)) return;                                   // another list was chosen meanwhile
                f.own = l == null ? new ArrayList<Subsonic.Entry>() : l; f.error = error;
                if (path.isEmpty() || path.get(path.size() - 1) != f) return;       // left meanwhile
                env.menu().refresh();
                if (enter && !f.own.isEmpty()) env.menu().focusOn("n:0");
            }
        };
        if (f.svc != null) env.poller().loadOwn(f.svc, kind.equals(OWN_ALBUMS), cb); else if (f.shared) env.poller().loadShared(kind, Integer.MAX_VALUE, cb); else env.poller().loadLibrary(kind, cb);
        env.menu().refresh();
        focusLater("nl:" + kind);
    }

    private void playLibrary(Subsonic.Entry e, Folder f, String title) {
        final String label = title;
        boolean shuffle = env.prefs().gameInt("favshuffle", 0) == 1;
        env.view().showToast(T.t("Lecture : ") + label + "…", 4000);
        env.musicStarted();
        env.menu().hide();
        Poller.Done cb = new Poller.Done() {
            @Override public void done(String error) {
                if (error != null) env.view().showToast(T.t("Impossible de lancer « ") + label + T.t(" » : ") + error, 6000);
            }
        };
        if (f.svc != null) env.poller().playOwn(f.svc, e, shuffle, cb); else if (f.shared) env.poller().playShared(e, shuffle, cb); else env.poller().playLibrary(e, shuffle, cb);
    }

    private List<MenuOverlay.Row> libraryRows(Folder f) {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        out.add(MenuOverlay.Row.head(f.title));
        out.add(MenuOverlay.Row.toggle("fshuffle", T.t("Lecture aléatoire"), env.prefs().gameInt("favshuffle", 0) == 1));
        if (!f.kind.contains("/")) for (String k : f.svc != null ? new String[] { OWN_PLAYLISTS, OWN_ALBUMS } : f.shared ? SHARED : LISTS) {
            if (f.svc != null && !env.poller().services.hasOwn(f.svc, k.equals(OWN_ALBUMS)) && !k.equals(f.kind)) continue;
            MenuOverlay.Row b = MenuOverlay.Row.button("nl:" + k, listName(k));
            b.lit = k.equals(f.kind);
            out.add(b);
        }
        if (f.error != null) out.add(MenuOverlay.Row.text((f.svc != null ? f.svc.name + " : " : f.shared ? T.t("Impossible de lire la bibliothèque : ") : T.t("Impossible de lire Navidrome : ")) + f.error));
        else if (f.own == null) out.add(MenuOverlay.Row.text(T.t("Chargement…")));
        else if (f.own.isEmpty()) out.add(MenuOverlay.Row.text(f.shared || f.svc != null ? T.t("Rien ici pour le moment.") : f.kind.equals("playlists") ? T.t("Rien ici. Une playlist doit être publique dans Navidrome pour que le compte de Pochette la voie.") : T.t("Aucun album ici.")));
        else for (int i = 0; i < f.own.size(); i++) {
            Subsonic.Entry e = f.own.get(i);
            List<String> art = null;
            if (e.art.length() > 0) { art = new ArrayList<String>(); art.add(e.art); }
            out.add(MenuOverlay.Row.cover("n:" + i, e.title, e.sub, art));
        }
        return out;
    }

    private List<MenuOverlay.Row> radioRows() {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        Folder f = path.get(path.size() - 1);
        if (f.kind != null) return libraryRows(f);
        out.add(MenuOverlay.Row.head(f.title));
        if (f.error != null) out.add(MenuOverlay.Row.text(T.t("Impossible de lire Sonos Radio : ") + f.error));
        else if (f.list == null) out.add(MenuOverlay.Row.text(T.t("Chargement…")));
        else if (f.list.isEmpty()) out.add(MenuOverlay.Row.text(T.t("Aucune station ici.")));
        else for (int i = 0; i < f.list.size(); i++) {
            SonosRadio.Entry e = f.list.get(i);
            out.add(e.station() ? MenuOverlay.Row.action("r:" + i, e.title) : MenuOverlay.Row.action("r:" + i, e.title + "…"));
        }
        out.add(MenuOverlay.Row.button("rback", T.t("◀  Retour")));
        return out;
    }

    private void playStation(SonosRadio.Entry e) {
        final String label = e.title;
        env.view().showToast(T.t("Lecture : ") + label + "…", 4000);
        env.musicStarted();
        env.menu().hide();
        env.poller().playRadio(e, new Poller.Done() {
            @Override public void done(String error) {
                if (error != null) env.view().showToast(T.t("Impossible de lancer « ") + label + T.t(" » : ") + error, 6000);
            }
        });
    }

    public List<MenuOverlay.Row> rows() {
        if (!path.isEmpty()) return radioRows();
        boolean radio = env.prefs().favRadio() && env.poller() != null && env.poller().services.hasRadio();
        favorites.radio(radio);
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        if (arrange && favorites.list() != null && !favorites.list().isEmpty()) {
            out.add(MenuOverlay.Row.text(T.t("OK pour saisir un favori, les flèches pour le déplacer, OK pour le poser. Les nouveaux favoris arrivent à la fin.")));
            out.add(MenuOverlay.Row.button("fdone", T.t("✓  Terminer")));
            List<SonosClient.Item> l = favorites.list();
            for (int i = 0; i < l.size(); i++) {
                SonosClient.Item f = l.get(i);
                if (f.kind == 3) continue;
                MenuOverlay.Row r = tile("fsel:" + i, f);
                r.grabbed = Ambiance.keyOf(f).equals(arrangeSel);
                out.add(r);
            }
            return out;
        }
        if (favorites.list() == null && favorites.error() == null) {
            out.add(MenuOverlay.Row.text(T.t("Chargement des favoris…")));
            return out;
        }
        if (favorites.error() != null) {
            out.add(MenuOverlay.Row.text(T.t("Impossible de lire les favoris : ") + favorites.error()));
            if (radio) out.add(tile("radio", null));
            ownTiles(out);
            if (library()) out.add(own());
            if (shared()) out.add(sharedTile());
            return out;
        }
        List<SonosClient.Item> l = favorites.list();
        if (l.size() == (radio ? 1 : 0)) out.add(MenuOverlay.Row.text(T.t("Aucun favori pour l'instant. Dans l'appli Sonos : ⋯ sur une playlist › « Ajouter à Mes favoris Sonos ».")));
        else {
            out.add(MenuOverlay.Row.toggle("fshuffle", T.t("Lecture aléatoire"), env.prefs().gameInt("favshuffle", 0) == 1));
            if (l.size() > 1) out.add(MenuOverlay.Row.button("farrange", T.t("Réorganiser")));
        }
        for (int i = 0; i < l.size(); i++) out.add(tile(l.get(i).kind == Favorites.RADIO ? "radio" : "f:" + i, l.get(i)));
        ownTiles(out);
        if (library()) out.add(own());
        if (shared()) out.add(sharedTile());
        return out;
    }

    // the services the owner authorised: their playlists, without going through the Sonos favourites
    private final Map<String, List<String>> ownMosaics = new HashMap<String, List<String>>();
    private void ownTiles(List<MenuOverlay.Row> out) {
        if (env.poller() == null || env.poller().upnpOff()) return;
        for (MusicServices.Service s : env.poller().services.withLists())
            out.add(MenuOverlay.Row.cover("own:" + s.slug, s.name, T.t("Tes playlists et tes albums"), ownMosaics.get(s.slug)));
    }
    private void ownCovers() {
        if (env.poller() == null || env.poller().upnpOff()) return;
        for (final MusicServices.Service s : env.poller().services.withLists()) {
            if (ownMosaics.containsKey(s.slug)) continue;
            env.poller().loadOwn(s, !env.poller().services.hasOwn(s, false), new Poller.Library() {
                @Override public void got(List<Subsonic.Entry> l, String error) {
                    if (l == null) return;
                    List<String> a = new ArrayList<String>();
                    for (Subsonic.Entry e : l) if (e.art.length() > 0 && a.size() < 4 && !a.contains(e.art)) a.add(e.art);
                    if (!a.isEmpty()) ownMosaics.put(s.slug, a);
                    env.menu().refresh();
                }
            });
        }
    }

    private boolean shared() { return env.poller() != null && env.poller().services.hasShared() && !env.poller().upnpOff(); }
    private MenuOverlay.Row sharedTile() { return MenuOverlay.Row.cover("share", T.t("Bibliothèque musicale"), T.t("La musique partagée dans ton app Sonos"), sharedMosaic); }

    /** A few covers of the shared library, for its tile. */
    private List<String> sharedMosaic;
    private void sharedCovers() {
        if (!shared()) { sharedMosaic = null; return; }
        if (sharedMosaic != null) return;
        env.poller().loadShared(SonosLibrary.ALBUMS, 40, new Poller.Library() {
            @Override public void got(List<Subsonic.Entry> l, String error) {
                if (l == null) return;
                List<String> a = new ArrayList<String>();
                for (Subsonic.Entry e : l) if (e.art.length() > 0 && a.size() < 4) a.add(e.art);
                sharedMosaic = a.isEmpty() ? null : a;
                env.menu().refresh();
            }
        });
    }

    private boolean library() { return env.poller() != null && env.poller().services.hasLibrary() && !env.poller().upnpOff(); }
    private MenuOverlay.Row own() { return MenuOverlay.Row.cover("navi", "Navidrome", T.t("Tes playlists et tes albums"), mosaic); }

    /** The covers of the latest albums of the server, for its tile. */
    private List<String> mosaic;
    private void libraryCovers() {
        if (!library()) { mosaic = null; return; }
        env.poller().loadLibrary("newest", new Poller.Library() {
            @Override public void got(List<Subsonic.Entry> l, String error) {
                if (l == null) return;                                   // no answer: the last ones stay
                List<String> a = new ArrayList<String>();
                for (Subsonic.Entry e : l) if (e.art.length() > 0 && a.size() < 4) a.add(e.art);
                mosaic = a.isEmpty() ? null : a;
                env.menu().refresh();
            }
        });
    }

    /** One favourite with its cover; null: Sonos Radio. */
    private MenuOverlay.Row tile(String id, SonosClient.Item f) {
        if (f == null || f.kind == Favorites.RADIO) {
            MenuOverlay.Row r = MenuOverlay.Row.cover(id, "Sonos Radio", T.t("Des stations prêtes à écouter"), null);
            r.radio = true;
            return r;
        }
        List<String> arts = f.arts;
        String one = f.kind == 3 ? env.poller() == null ? null : env.poller().coverUrl() : f.artUrl;
        if (arts == null && one != null && one.length() > 0) { arts = new ArrayList<String>(); arts.add(one); }
        return MenuOverlay.Row.cover(id, f.kind == 3 ? Ambiance.label(Ambiance.NOW) : f.title, f.desc, arts);
    }

    /** The section shows the covers; false while a list of stations is open. */
    public boolean covers() { return path.isEmpty() || path.get(path.size() - 1).kind != null; }

    private void focusLater(final String... ids) {                    // after the menu has put the cursor at the top
        env.menu().post(new Runnable() { @Override public void run() { env.menu().focusOn(ids); } });
    }

    /** Back: puts a favourite down, then leaves the rearrange mode. */
    public boolean back() {
        if (!path.isEmpty()) {
            String from = path.remove(path.size() - 1).from;
            env.menu().refresh();
            focusLater(from);
            return true;
        }
        if (arrangeSel != null) {
            if (favorites.list() != null) for (int i = 0; i < favorites.list().size(); i++)
                if (Ambiance.keyOf(favorites.list().get(i)).equals(arrangeSel)) focusLater("fsel:" + i);
            arrangeSel = null;
            return true;
        }
        if (arrange) { arrange = false; focusLater("farrange"); return true; }
        return false;
    }

    /** ▲▼ on the picked-up favourite: moves it, returns the id of its row afterwards. */
    public String sortMove(String id, int dir) {
        if (!id.startsWith("fsel:") || favorites.list() == null) return null;
        int i = Integer.parseInt(id.substring(5));
        if (i >= favorites.list().size()) return null;
        SonosClient.Item f = favorites.list().get(i);
        favorites.move(f, dir);
        return "fsel:" + favorites.list().indexOf(f);
    }

    public void activate(String id) {
        if ("rback".equals(id)) { back(); return; }
        if ("radio".equals(id) && env.poller() != null) { openRadio(null, id); return; }
        if ("navi".equals(id) && env.poller() != null) { openLibrary("newest", "Navidrome", false, id); return; }
        if (id.startsWith("own:") && env.poller() != null) {
            for (MusicServices.Service s : env.poller().services.withLists()) if (id.equals("own:" + s.slug))
                openLibrary(env.poller().services.hasOwn(s, false) ? OWN_PLAYLISTS : OWN_ALBUMS, s.name, false, s, id);
            return;
        }
        if ("share".equals(id) && env.poller() != null) { openLibrary(SonosLibrary.ALBUMS, T.t("Bibliothèque musicale"), true, id); return; }
        if (id.startsWith("nl:") && !path.isEmpty() && env.poller() != null) {
            Folder f = path.get(path.size() - 1);
            String k = id.substring(3);
            if (k.equals(f.kind) && f.error == null) return;
            f.kind = k;
            loadLibrary(f, false);
            return;
        }
        if (id.startsWith("n:") && !path.isEmpty()) {
            Folder f = path.get(path.size() - 1);
            List<Subsonic.Entry> l = f.own;
            int i = Integer.parseInt(id.substring(2));
            if (l == null || i >= l.size() || env.poller() == null) return;
            Subsonic.Entry e = l.get(i);
            if (e.kind.equals("artist")) openLibrary(e.id, e.title, true, id);
            else playLibrary(e, f, e.kind.equals("every") ? f.title : e.title);
            return;
        }
        if (id.startsWith("r:") && !path.isEmpty()) {
            List<SonosRadio.Entry> l = path.get(path.size() - 1).list;
            int i = Integer.parseInt(id.substring(2));
            if (l == null || i >= l.size() || env.poller() == null) return;
            if (l.get(i).station()) playStation(l.get(i)); else openRadio(l.get(i), id);
            return;
        }
        if ("farrange".equals(id) || "fdone".equals(id)) {
            arrange = "farrange".equals(id);
            arrangeSel = null;
            env.menu().refresh();
            env.menu().focusOn(arrange ? new String[] { "fsel:0", "fsel:1" } : new String[] { "farrange" });
            return;
        }
        if (id.startsWith("fsel:") && favorites.list() != null) {
            int i = Integer.parseInt(id.substring(5));
            if (i < favorites.list().size()) {
                String k = Ambiance.keyOf(favorites.list().get(i));
                arrangeSel = k.equals(arrangeSel) ? null : k;
            }
            env.menu().refresh();
            return;
        }
        if ("fshuffle".equals(id)) {
            env.prefs().setGameInt("favshuffle", env.prefs().gameInt("favshuffle", 0) == 1 ? 0 : 1);
            env.menu().refresh();
        } else if (id.startsWith("f:") && favorites.list() != null && env.poller() != null) {
            int i = Integer.parseInt(id.substring(2));
            if (i >= favorites.list().size()) return;
            SonosClient.Item f = favorites.list().get(i);
            final String label = favorites.text(f);
            Ambiance a = new Ambiance();
            a.name = label;
            a.fav = Ambiance.keyOf(f);
            a.shuffle = env.prefs().gameInt("favshuffle", 0) == 1;
            a.randomStart = a.shuffle;
            a.volume = -1;
            env.view().showToast(T.t("Lecture : ") + label + "…", 4000);
            env.musicStarted();
            env.menu().hide();
            env.poller().launchAmbiance(a, new Poller.Done() {
                @Override public void done(String error) {
                    if (error != null) env.view().showToast(T.t("Impossible de lancer « ") + label + T.t(" » : ") + error, 6000);
                }
            });
        }
    }
}
