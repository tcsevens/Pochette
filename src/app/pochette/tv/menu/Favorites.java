package app.pochette.tv.menu;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.SonosClient;

import java.util.List;

/** The Sonos favourites and playlists offered when picking music for an ambiance or a game. */
final class Favorites {
    private final MenuEnv env;
    private List<SonosClient.Item> list;
    private String error;

    Favorites(MenuEnv env) { this.env = env; }

    /** Null while loading. */
    List<SonosClient.Item> list() { return list; }
    String error() { return error; }

    /** Loads the favourites and refreshes the menu when they arrive. */
    void load() {
        list = null;
        error = null;
        if (env.poller() == null) return;
        env.poller().loadFavorites(new Poller.Favs() {
            @Override public void got(List<SonosClient.Item> l, String err) {
                list = l == null ? null : sorted(l);
                error = err;
                env.menu().refresh();
            }
        });
    }

    /** The favourites in the owner's order ("what is playing now" stays first, new ones come last). */
    List<SonosClient.Item> sorted(List<SonosClient.Item> l) {
        List<SonosClient.Item> out = new java.util.ArrayList<SonosClient.Item>(), rest = new java.util.ArrayList<SonosClient.Item>(l);
        for (SonosClient.Item it : l) if (it.kind == 3) { out.add(it); rest.remove(it); }
        for (String k : env.prefs().favOrder().split("\n")) {
            for (int i = 0; i < rest.size(); i++) if (Ambiance.keyOf(rest.get(i)).equals(k)) { out.add(rest.remove(i)); break; }
        }
        out.addAll(rest);
        return out;
    }

    /** Moves a favourite one step up or down and saves the order. */
    void move(SonosClient.Item it, int step) {
        if (list == null) return;
        int k = list.indexOf(it), to = k + step;
        if (k < 0 || to < 0 || to >= list.size() || list.get(to).kind == 3) return;
        list.add(to, list.remove(k));
        StringBuilder b = new StringBuilder();
        for (SonosClient.Item f : list) if (f.kind != 3) b.append(b.length() > 0 ? "\n" : "").append(Ambiance.keyOf(f));
        env.prefs().favOrder(b.toString());
    }

    /** One-line label of a favourite. */
    String text(SonosClient.Item f) {
        if (f.kind == 3) return Ambiance.label(Ambiance.NOW) + "  ·  " + f.desc;
        return f.desc.length() > 0 ? f.title + "  ·  " + f.desc : f.title;
    }
}
