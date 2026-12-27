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
    /** The covers of the Sonos playlists are wanted too (the Favourites section). */
    boolean covers;

    Favorites(MenuEnv env) { this.env = env; }

    /** Null while loading. */
    List<SonosClient.Item> list() { return list; }
    String error() { return error; }

    /** Loads the favourites and refreshes the menu when they arrive. */
    void load() {
        list = null;
        reload();
    }

    /** Reads them again while the last ones stay on screen. */
    void reload() {
        error = null;
        if (env.poller() == null) return;
        env.poller().loadFavorites(new Poller.Favs() {
            @Override public void got(List<SonosClient.Item> l, String err) {
                if (err != null && list != null && !list.isEmpty()) return;     // no answer this time: the last ones stay
                List<SonosClient.Item> old = list;
                list = l == null ? null : sorted(l);
                error = err;
                if (list != null && old != null) for (SonosClient.Item n : list) if (n.kind == 2)
                    for (SonosClient.Item o : old) if (o.kind == 2 && o.objId.equals(n.objId)) n.arts = o.arts;
                env.menu().refresh();
                if (covers && list != null) env.poller().loadPlaylistCovers(new java.util.ArrayList<SonosClient.Item>(list), new Runnable() {
                    @Override public void run() { env.menu().refresh(); }
                });
            }
        });
    }

    /** Sonos Radio among the favourites (Favourites section only): put in at its place, or taken out. */
    void radio(boolean shown) {
        if (list == null) return;
        SonosClient.Item r = null;
        for (SonosClient.Item it : list) if (it.kind == RADIO) r = it;
        if (shown == (r != null)) return;
        if (!shown) { list.remove(r); return; }
        r = new SonosClient.Item();
        r.kind = RADIO;
        r.title = "Sonos Radio";
        String order = "\n" + env.prefs().favOrder() + "\n";
        list.add(0, r);                                        // first, until the owner moves it
        if (order.contains("\n" + Ambiance.keyOf(r) + "\n")) list = sorted(list);
        else if (list.size() > 1 && list.get(1).kind == 3) { list.remove(0); list.add(1, r); }
    }
    static final int RADIO = 4;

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
        if (step > 1 && k >= 0) to = Math.min(to, list.size() - 1);              // one row down from the last row but one
        if (k < 0 || to < 0 || to == k || to >= list.size() || list.get(to).kind == 3) return;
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
