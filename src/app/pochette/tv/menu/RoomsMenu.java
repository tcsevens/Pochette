package app.pochette.tv.menu;

import app.pochette.tv.core.T;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.SonosClient;
import app.pochette.tv.ui.MenuOverlay;

import android.os.SystemClock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The Rooms section: tick the rooms that should play, then apply. */
public final class RoomsMenu {
    private final MenuEnv env;
    /** Rooms ticked in the menu, not applied yet. */
    private final Map<String, Boolean> pendingRooms = new HashMap<String, Boolean>();

    public RoomsMenu(MenuEnv env) { this.env = env; }

    /** The section opens: tick the rooms that play now. */
    public void open() {
        pendingRooms.clear();
        touched.clear();
        seen = groups();
        order.clear();
        if (env.poller() != null) env.poller().readRooms();
        String coord = env.coordinatorUuid();
        for (SonosClient.Room r : env.rooms()) pendingRooms.put(r.uuid, coord != null && coord.equals(r.coordinatorUuid));
    }

    /** Rooms ticked or unticked by hand since the section opened, and the groups last shown. */
    private final java.util.Set<String> touched = new java.util.HashSet<String>();
    private String seen = "";

    /** Sonos lists the rooms group by group: they keep their place while the section is open. */
    private final List<String> order = new ArrayList<String>();

    private List<SonosClient.Room> inOrder() {
        List<SonosClient.Room> left = new ArrayList<SonosClient.Room>(env.rooms()), out = new ArrayList<SonosClient.Room>();
        for (String u : order) for (SonosClient.Room r : left) if (r.uuid.equals(u)) { out.add(r); left.remove(r); break; }
        for (SonosClient.Room r : left) { order.add(r.uuid); out.add(r); }
        return out;
    }

    private String groups() {
        StringBuilder b = new StringBuilder().append(env.coordinatorUuid());
        for (SonosClient.Room r : env.rooms()) b.append('|').append(r.uuid).append('>').append(r.coordinatorUuid);
        return b.toString();
    }

    /** News from the speakers: the section follows at once, the ticks changed by hand stay. */
    public void update() {
        if (!env.menu().shows(MenuOverlay.SEC_ROOMS)) return;
        String g = groups();
        if (g.equals(seen)) return;
        seen = g;
        String coord = env.coordinatorUuid();
        for (SonosClient.Room r : env.rooms()) if (!touched.contains(r.uuid)) pendingRooms.put(r.uuid, coord != null && coord.equals(r.coordinatorUuid));
        env.menu().refresh();
    }

    public List<MenuOverlay.Row> rows() {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        List<SonosClient.Room> rs = inOrder();
        if (rs.isEmpty() || env.coordinatorUuid() == null) {
            out.add(MenuOverlay.Row.text(T.t("Aucune enceinte trouvée pour l'instant.")));
            return out;
        }
        out.add(MenuOverlay.Row.text(T.t("Coche les pièces où jouer.")));
        for (SonosClient.Room r : rs) {
            Boolean on = pendingRooms.get(r.uuid);
            out.add(MenuOverlay.Row.room("room:" + r.uuid, r.name, on != null && on, env.coordinatorUuid().equals(r.coordinatorUuid)).starred(env.prefs().isDefaultRoom(r.uuid)));
        }
        out.add(MenuOverlay.Row.corner("apply", busy ? T.t("Changement…") : SystemClock.uptimeMillis() - doneAt < DONE_MS ? T.t("C'est fait ✓") : T.t("Appliquer")));
        return out;
    }

    /** ▶ on a room: stars or unstars it as a default room (saved at once, no need to apply). */
    public void star(String id) {
        if (!id.startsWith("room:")) return;
        env.prefs().toggleDefaultRoom(id.substring(5));
        if (env.poller() != null) env.poller().poke();
    }

    public void activate(String id) {
        if (id.startsWith("room:")) {
            String uuid = id.substring(5);
            Boolean on = pendingRooms.get(uuid);
            pendingRooms.put(uuid, on == null || !on);
            touched.add(uuid);
            doneAt = -100000;
        } else if ("apply".equals(id)) {
            applyRooms();
        }
    }

    /** The button itself tells how it goes; the menu stays open. */
    private boolean busy;
    private long doneAt = -100000;
    private static final long DONE_MS = 2500;

    private void again() { if (env.menu().shows(MenuOverlay.SEC_ROOMS)) env.menu().refresh(); }

    private void applyRooms() {
        if (busy) return;
        final String coord = env.coordinatorUuid();
        if (coord == null || env.poller() == null) return;
        List<String> wanted = new ArrayList<String>();
        if (Boolean.TRUE.equals(pendingRooms.get(coord))) wanted.add(coord);
        for (SonosClient.Room r : env.rooms()) {
            if (!r.uuid.equals(coord) && Boolean.TRUE.equals(pendingRooms.get(r.uuid))) wanted.add(r.uuid);
        }
        if (wanted.isEmpty()) {
            env.menu().say("", T.t("Choisis au moins une pièce"), 3000);
            return;
        }
        touched.clear();
        busy = true;
        env.poller().applyGroup(coord, wanted, new Poller.Done() {
            @Override public void done(String error) {
                busy = false;
                if (error == null) {
                    doneAt = SystemClock.uptimeMillis();
                    env.menu().postDelayed(new Runnable() { @Override public void run() { again(); } }, DONE_MS + 50);
                } else {
                    seen = "";                                    // the ticks go back to what really plays
                    update();
                    env.menu().say("", T.t("Impossible : ") + error, 4000);
                }
                again();
            }
        });
    }
}
