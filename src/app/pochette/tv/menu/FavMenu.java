package app.pochette.tv.menu;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.T;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.SonosClient;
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
    }

    /** The section was opened: reload the list. */
    public void open() { arrange = false; arrangeSel = null; favorites.load(); }

    public List<MenuOverlay.Row> rows() {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        if (arrange && favorites.list() != null && !favorites.list().isEmpty()) {
            out.add(MenuOverlay.Row.text(T.t("OK pour saisir un favori, ▲▼ pour le déplacer, OK pour le poser. Les nouveaux favoris arrivent à la fin.")));
            List<SonosClient.Item> l = favorites.list();
            int n = 0;
            for (int i = 0; i < l.size(); i++) {
                SonosClient.Item f = l.get(i);
                if (f.kind == 3) continue;
                out.add(MenuOverlay.Row.sortItem("fsel:" + i, favorites.text(f), ++n, Ambiance.keyOf(f).equals(arrangeSel)));
            }
            out.add(MenuOverlay.Row.button("fdone", T.t("✓  Terminer")));
            return out;
        }
        out.add(MenuOverlay.Row.text(T.t("Lance une playlist ou un favori Sonos dans les pièces qui jouent déjà. Le volume, le fond d'écran et l'affichage ne changent pas.")));
        out.add(MenuOverlay.Row.toggle("fshuffle", T.t("Lecture aléatoire"), env.prefs().gameInt("favshuffle", 0) == 1));
        if (favorites.list() == null && favorites.error() == null) {
            out.add(MenuOverlay.Row.text(T.t("Chargement des favoris…")));
        } else if (favorites.error() != null) {
            out.add(MenuOverlay.Row.text(T.t("Impossible de lire les favoris : ") + favorites.error()));
        } else if (favorites.list().isEmpty()) {
            out.add(MenuOverlay.Row.text(T.t("Aucun favori pour l'instant. Dans l'appli Sonos : ⋯ sur une playlist › « Ajouter à Mes favoris Sonos ».")));
        } else {
            for (int i = 0; i < favorites.list().size(); i++) out.add(MenuOverlay.Row.action("f:" + i, favorites.text(favorites.list().get(i))));
            if (favorites.list().size() > 1) out.add(MenuOverlay.Row.button("farrange", T.t("▲▼  Réorganiser les favoris")));
        }
        return out;
    }

    /** Back: puts a favourite down, then leaves the rearrange mode. */
    public boolean back() {
        if (arrangeSel != null) { arrangeSel = null; return true; }
        if (arrange) { arrange = false; return true; }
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
        if ("farrange".equals(id) || "fdone".equals(id)) {
            arrange = "farrange".equals(id);
            arrangeSel = null;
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
