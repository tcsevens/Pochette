package app.pochette.tv.menu;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.T;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.SonosClient;
import app.pochette.tv.sonos.SonosRadio;
import app.pochette.tv.ui.MenuOverlay;

import java.util.ArrayList;
import java.util.List;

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
    }

    // ---- Sonos Radio: its own list inside the section

    private static final class Folder { String title; String from; List<SonosRadio.Entry> list; String error; }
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

    private List<MenuOverlay.Row> radioRows() {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        Folder f = path.get(path.size() - 1);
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
            return out;
        }
        List<SonosClient.Item> l = favorites.list();
        if (l.size() == (radio ? 1 : 0)) out.add(MenuOverlay.Row.text(T.t("Aucun favori pour l'instant. Dans l'appli Sonos : ⋯ sur une playlist › « Ajouter à Mes favoris Sonos ».")));
        else {
            out.add(MenuOverlay.Row.toggle("fshuffle", T.t("Lecture aléatoire"), env.prefs().gameInt("favshuffle", 0) == 1));
            if (l.size() > 1) out.add(MenuOverlay.Row.button("farrange", T.t("Réorganiser")));
        }
        for (int i = 0; i < l.size(); i++) out.add(tile(l.get(i).kind == Favorites.RADIO ? "radio" : "f:" + i, l.get(i)));
        return out;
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
    public boolean covers() { return path.isEmpty(); }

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
