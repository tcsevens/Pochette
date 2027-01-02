package app.pochette.tv.menu;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.T;
import app.pochette.tv.sonos.MusicServices;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.SonosClient;
import app.pochette.tv.sonos.SonosLibrary;
import app.pochette.tv.sonos.SonosRadio;
import app.pochette.tv.sonos.Source;
import app.pochette.tv.sonos.Subsonic;
import app.pochette.tv.ui.MenuOverlay;

import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/** The Playlists section: the music services as circles, the Sonos favourites underneath. Plays in the rooms already playing, without touching volume, rooms or ambiance. */
public final class FavMenu {
    private final MenuEnv env;
    private final Favorites favorites;
    private boolean arrange;          // "Rearrange" mode: pick a favourite, then move it
    private String arrangeSel;        // key of the picked-up favourite, or "@" and the id of the picked-up service

    /** Chooses music for something else instead of playing it: same screen, without what only makes sense in Playlists. */
    interface Picker {
        void picked(String key, String label);
        /** Above the covers: what the music is for. */
        String title();
        /** What is chosen now. */
        String now();
        /** A button for no music at all; null: none. */
        String none();
        /** The stations of Sonos Radio do too. */
        boolean radio();
    }
    private Picker picker;

    /** Opens as a picker, on all the services whatever the default one is. */
    void pick(Picker p) {
        picker = p;
        path.clear();
        favorites.reload();
        if (env.poller() == null) return;
        if (!env.poller().services.hasRadio()) env.poller().services.scanLater();
        env.poller().findLists(new Runnable() { @Override public void run() { env.menu().refresh(); } });
    }

    public FavMenu(MenuEnv env) {
        this.env = env;
        favorites = new Favorites(env);
        favorites.covers = true;
    }

    private boolean stay;
    /** The next opening shows all the services, whatever the default one. */
    public void stay() { stay = true; }

    /** The section was opened: reload the list, and go straight to the service the owner put first. */
    public void open() {
        arrange = false; arrangeSel = null;
        favorites.reload();
        if (env.poller() != null) {
            if (!env.poller().services.hasRadio()) env.poller().services.scanLater();
            env.poller().findLists(new Runnable() { @Override public void run() { env.menu().refresh(); } });
        }
        if (stay) { stay = false; path.clear(); return; }
        Folder f = path.size() == 1 ? path.get(0) : null;
        boolean fresh = f != null && f.error == null && first(f.from) && SystemClock.elapsedRealtime() - f.at < 60000;
        if (fresh) for (Place p : places()) if (p.id.equals(f.from)) return;        // the menu went over its name a moment ago: already there, or on its way
        path.clear();
        for (Place p : places()) if (first(p.id)) { enter(p); return; }
    }

    // ---- the services

    private static final class Place {
        final String id, name, logo;
        final MusicServices.Service svc;
        Place(String id, String name, String logo, MusicServices.Service svc) { this.id = id; this.name = name; this.logo = logo; this.svc = svc; }
    }

    private boolean first(String id) { return id.equals(env.prefs().plFirst()); }

    /** What can be opened here, in the owner's order; the new ones come last. */
    private List<Place> places() {
        List<Place> l = new ArrayList<Place>(), out = new ArrayList<Place>();
        if (env.poller() == null) return out;
        MusicServices ms = env.poller().services;
        boolean off = env.poller().upnpOff();
        if (!off) for (MusicServices.Service s : ms.withLists()) l.add(new Place("own:" + s.slug, s.name, s.slug, s));
        if (ms.hasApple() || first(APPLE) || !apples().isEmpty()) l.add(new Place(APPLE, "Apple Music", APPLE, null));
        if (ms.hasRadio() && (picker == null || picker.radio())) l.add(new Place("radio", "Sonos Radio", "radio", null));
        if (!off && ms.hasLibrary()) l.add(new Place("navi", "Navidrome", "navidrome", null));
        if (!off && ms.hasShared()) l.add(new Place("share", T.t("Bibliothèque"), "library", null));
        for (String k : env.prefs().plOrder().split("\n"))
            for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(k)) { out.add(l.remove(i)); break; }
        out.addAll(l);
        return out;
    }

    // ---- Apple Music: its playlists can't be read, only the ones kept in the Sonos favourites are there

    private static final String APPLE = "apple";

    /** Where the favourites from Apple Music are in the list. */
    private List<Integer> apples() {
        List<Integer> out = new ArrayList<Integer>();
        List<SonosClient.Item> l = favorites.list();
        if (l != null) for (int i = 0; i < l.size(); i++) if (l.get(i).kind == 1 && l.get(i).apple()) out.add(i);
        return out;
    }

    /** A radio kept in the favourites, while only playlists and albums will do. */
    private boolean radioOut(SonosClient.Item f) { return picker != null && !picker.radio() && f.isStream(); }

    private void openApple() {
        Folder f = new Folder();
        f.title = "Apple Music"; f.kind = f.from = APPLE;
        path.add(f);
        env.menu().refresh();
        List<Integer> l = apples();
        focusLater(l.isEmpty() ? "fwhy" : "f:" + l.get(0));
    }

    private boolean apple(String key) {
        for (int i : apples()) if (Ambiance.keyOf(favorites.list().get(i)).equals(key)) return true;
        return false;
    }

    private List<MenuOverlay.Row> appleRows(Folder f) {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        head(out, f);
        out.add(MenuOverlay.Row.button("fwhy", T.t("Pourquoi seulement mes favoris ?")));
        List<Integer> l = apples();
        if (favorites.error() != null) out.add(MenuOverlay.Row.text(T.t("Impossible de lire les favoris : ") + favorites.error()));
        else if (favorites.list() == null) out.add(MenuOverlay.Row.text(T.t("Chargement des favoris…")));
        else if (l.isEmpty()) out.add(MenuOverlay.Row.text(T.t("Aucune playlist Apple Music dans tes favoris Sonos. Dans l'appli Sonos : ⋯ sur une playlist › « Ajouter à Mes favoris Sonos ».")));
        for (int i : l) {
            if (radioOut(favorites.list().get(i))) continue;
            MenuOverlay.Row r = tile("f:" + i, favorites.list().get(i));
            r.lit = picker != null && Ambiance.keyOf(favorites.list().get(i)).equals(picker.now());
            out.add(r);
        }
        return out;
    }

    private void enter(Place p) {
        if (p.id.equals(APPLE)) { openApple(); return; }
        if (p.id.equals("radio")) openRadio(null, p.id);
        else if (p.id.equals("navi")) openLibrary("newest", p.name, false, p.id);
        else if (p.id.equals("share")) openLibrary(SonosLibrary.ALBUMS, T.t("Bibliothèque musicale"), true, p.id);
        else openLibrary(env.poller().services.hasOwn(p.svc, false) ? OWN_PLAYLISTS : OWN_ALBUMS, p.name, false, p.svc, p.id);
    }

    /** The service on screen, when it is one of the circles (not a list opened inside it). */
    private String place() { return path.size() == 1 ? path.get(0).from : null; }
    private String logo() {
        for (Place p : places()) if (p.id.equals(place())) return p.logo;
        return null;
    }

    // ---- Sonos Radio: its own list inside the section

    private static final class Folder { String title; String from; List<SonosRadio.Entry> list; String error; List<Subsonic.Entry> own; String kind; boolean shared; MusicServices.Service svc; final long at = SystemClock.elapsedRealtime(); }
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

    /** The name of the service, then the buttons every one of them has. */
    private void head(List<MenuOverlay.Row> out, Folder f) {
        MenuOverlay.Row head = MenuOverlay.Row.head(f.title);
        head.logo = logo();
        out.add(head);
        if (place() != null && picker == null) {
            boolean on = first(place());
            MenuOverlay.Row b = MenuOverlay.Row.button("fdef", on ? T.t("Par défaut") : T.t("Mettre par défaut"));
            b.star = on ? 2 : 1;
            out.add(b);
        }
        if (picker == null) out.add(MenuOverlay.Row.toggle("fshuffle", T.t("Lecture aléatoire"), env.prefs().gameInt("favshuffle", 0) == 1));
    }

    private List<MenuOverlay.Row> libraryRows(Folder f) {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        head(out, f);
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
            MenuOverlay.Row r = MenuOverlay.Row.cover("n:" + i, e.title, e.sub, art);
            r.lit = picker != null && Source.key(root(), e, title(f, e)).equals(picker.now());
            out.add(r);
        }
        return out;
    }

    /** The circle everything on screen comes from. */
    private String root() { return path.get(0).from; }
    private static String title(Folder f, Subsonic.Entry e) { return e.kind.equals("every") ? f.title : e.title; }

    private List<MenuOverlay.Row> radioRows() {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        Folder f = path.get(path.size() - 1);
        if (APPLE.equals(f.kind)) return appleRows(f);
        if (f.kind != null) return libraryRows(f);
        out.add(MenuOverlay.Row.head(f.title));
        if (f.error != null) out.add(MenuOverlay.Row.text(T.t("Impossible de lire Sonos Radio : ") + f.error));
        else if (f.list == null) out.add(MenuOverlay.Row.text(T.t("Chargement…")));
        else if (f.list.isEmpty()) out.add(MenuOverlay.Row.text(T.t("Aucune station ici.")));
        else for (int i = 0; i < f.list.size(); i++) {
            SonosRadio.Entry e = f.list.get(i);
            out.add(e.station() ? picker != null ? MenuOverlay.Row.check("r:" + i, e.title, Source.key(root(), e).equals(picker.now())) : MenuOverlay.Row.action("r:" + i, e.title) : MenuOverlay.Row.action("r:" + i, e.title + "…"));
        }
        out.add(MenuOverlay.Row.button("rback", T.t("◀  Retour")));
        if (place() != null && picker == null) out.add(MenuOverlay.Row.corner("fdef", first(place()) ? "✓  " + T.t("Par défaut") : T.t("Mettre par défaut")));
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
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        List<Place> places = places();
        List<SonosClient.Item> l = favorites.list();
        int favs = l == null ? 0 : l.size();
        boolean sort = arrange && (favs > 0 || !places.isEmpty());
        if (picker != null) {
            out.add(MenuOverlay.Row.head(picker.title()));
            if (picker.none() != null) { MenuOverlay.Row b = MenuOverlay.Row.button("favnone", picker.none()); b.lit = picker.now().length() == 0; out.add(b); }
        } else if (sort) out.add(MenuOverlay.Row.button("fdone", T.t("✓  Terminer")));
        else {
            if (favs > 0) out.add(MenuOverlay.Row.toggle("fshuffle", T.t("Lecture aléatoire"), env.prefs().gameInt("favshuffle", 0) == 1));
            if (favs > 1 || places.size() > 1) out.add(MenuOverlay.Row.button("farrange", T.t("Réorganiser")));
            out.add(MenuOverlay.Row.button("fadd", T.t("＋  Ajouter un service")));
        }
        for (Place p : places) {
            MenuOverlay.Row r = MenuOverlay.Row.round(sort ? "ssel:" + p.id : p.id, p.name, p.logo, picker == null && first(p.id));
            r.on = picker != null && p.id.equals(APPLE) ? apple(picker.now()) : picker != null && picker.now().startsWith(Ambiance.SRC + p.id + "\u0002");
            r.grabbed = sort && ("@" + p.id).equals(arrangeSel);
            out.add(r);
        }
        if (!places.isEmpty()) out.add(MenuOverlay.Row.part(T.t("Favoris Sonos")));
        if (favorites.error() != null) out.add(MenuOverlay.Row.text(T.t("Impossible de lire les favoris : ") + favorites.error()));
        else if (l == null) out.add(MenuOverlay.Row.text(T.t("Chargement des favoris…")));
        else if (favs == 0) out.add(MenuOverlay.Row.text(T.t("Aucun favori pour l'instant. Dans l'appli Sonos : ⋯ sur une playlist › « Ajouter à Mes favoris Sonos ».")));
        for (int i = 0; i < favs; i++) {
            SonosClient.Item f = l.get(i);
            if (sort && f.kind == 3 || radioOut(f)) continue;
            MenuOverlay.Row r = tile((sort ? "fsel:" : "f:") + i, f);
            r.grabbed = sort && Ambiance.keyOf(f).equals(arrangeSel);
            r.lit = picker != null && Ambiance.keyOf(f).equals(picker.now());
            out.add(r);
        }
        return out;
    }

    /** One favourite with its cover. */
    private MenuOverlay.Row tile(String id, SonosClient.Item f) {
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
            if (arrangeSel.startsWith("@")) focusLater("ssel:" + arrangeSel.substring(1));
            if (favorites.list() != null) for (int i = 0; i < favorites.list().size(); i++)
                if (Ambiance.keyOf(favorites.list().get(i)).equals(arrangeSel)) focusLater("fsel:" + i);
            arrangeSel = null;
            return true;
        }
        if (arrange) { arrange = false; focusLater("farrange"); return true; }
        return false;
    }

    /** The arrows on what was picked up: moves it, returns the id of its row afterwards. */
    public String sortMove(String id, int dir) {
        if (id.startsWith("ssel:")) {
            List<Place> l = places();
            int k = 0;
            while (k < l.size() && !id.equals("ssel:" + l.get(k).id)) k++;
            if (Math.abs(dir) != 1 || k == l.size() || k + dir < 0 || k + dir >= l.size()) return null;       // a single line: ▲ ▼ lead nowhere
            l.add(k + dir, l.remove(k));
            StringBuilder b = new StringBuilder();
            for (Place p : l) b.append(b.length() > 0 ? "\n" : "").append(p.id);
            for (String o : env.prefs().plOrder().split("\n")) if (o.length() > 0 && !("\n" + b + "\n").contains("\n" + o + "\n")) b.append("\n").append(o);    // away for now: they keep a place
            env.prefs().plOrder(b.toString());
            return id;
        }
        if (!id.startsWith("fsel:") || favorites.list() == null) return null;
        int i = Integer.parseInt(id.substring(5));
        if (i >= favorites.list().size()) return null;
        SonosClient.Item f = favorites.list().get(i);
        favorites.move(f, dir);
        return "fsel:" + favorites.list().indexOf(f);
    }

    public void activate(String id) {
        if ("rback".equals(id)) { back(); return; }
        if ("fdef".equals(id)) {
            if (place() == null) return;
            boolean on = first(place());
            env.prefs().plFirst(on ? "" : place());
            env.menu().say("", on ? T.t("Playlists s'ouvrira sur tous tes services.") : T.t("Playlists s'ouvrira directement ici."), 3500);
            env.menu().refresh();
            return;
        }
        if ("fadd".equals(id)) { env.addService(); return; }
        if ("fwhy".equals(id)) { env.appleGuide(); return; }
        for (Place p : places()) if (p.id.equals(id)) {
            enter(p);
            if (id.equals(APPLE) && !env.prefs().appleSeen()) { env.prefs().appleSeen(true); env.appleGuide(); }
            return;
        }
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
            else if (picker != null) picker.picked(Source.key(root(), e, title(f, e)), title(f, e));
            else playLibrary(e, f, title(f, e));
            return;
        }
        if (id.startsWith("r:") && !path.isEmpty()) {
            List<SonosRadio.Entry> l = path.get(path.size() - 1).list;
            int i = Integer.parseInt(id.substring(2));
            if (l == null || i >= l.size() || env.poller() == null) return;
            if (l.get(i).station() && picker != null) picker.picked(Source.key(root(), l.get(i)), l.get(i).title);
            else if (l.get(i).station()) playStation(l.get(i)); else openRadio(l.get(i), id);
            return;
        }
        if ("farrange".equals(id) || "fdone".equals(id)) {
            arrange = "farrange".equals(id);
            arrangeSel = null;
            env.menu().refresh();
            List<Place> l = places();
            env.menu().focusOn(!arrange ? new String[] { "farrange" } : new String[] { l.isEmpty() ? "fsel:0" : "ssel:" + l.get(0).id, "fsel:0", "fsel:1" });
            return;
        }
        if (id.startsWith("ssel:")) {
            String k = "@" + id.substring(5);
            arrangeSel = k.equals(arrangeSel) ? null : k;
            env.menu().refresh();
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
            if (picker != null) { picker.picked(Ambiance.keyOf(f), Ambiance.label(Ambiance.keyOf(f))); return; }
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
