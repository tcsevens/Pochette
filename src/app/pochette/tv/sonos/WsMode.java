package app.pochette.tv.sonos;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.ImageUtil;
import app.pochette.tv.core.Prefs;
import app.pochette.tv.core.T;
import app.pochette.tv.core.TrackState;
import app.pochette.tv.spotify.SpotifyClient;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Everything that works without UPnP, over the websocket API: reading what plays (a connection kept open with
 * notifications), the rooms, the ambiances, and the sleep timer kept by Pochette.
 * Works on the Poller it belongs to (its state stays there).
 */
final class WsMode {
    private final Poller p;

    WsMode(Poller p) { this.p = p; }

    void checkSleep() {
        long at = p.sleepAt;
        if (at == 0 || SystemClock.elapsedRealtime() < at) return;
        p.sleepAt = 0;
        try {
            SonosWs.playback(p.sleepAddr, p.sleepGid, "pause");
            app.pochette.tv.core.Journal.i("Sonos", "sleep timer: paused");
        } catch (Exception e) {
            app.pochette.tv.core.Journal.w("Sonos", "sleep timer: " + e.getMessage());
        }
        p.poke();
    }

    void closeWatch() {
        WsWatch w = p.watch;
        p.watch = null;
        if (w != null) w.close();
    }

    /** Same as fetch(), over the websocket API (UPnP switched off). */
    TrackState fetchWs(SonosClient.Room coord) throws Exception {
        String ip = coord.ws();      // "ip:port" on an Amp Multi zone
        boolean withVolume = SystemClock.elapsedRealtime() >= p.volHold;
        // A connection kept open to the coordinator brings the changes as they happen; until it has the full state
        // (or if it broke), one request reads it.
        WsWatch w = p.watch;
        if (w == null || w.dead || !w.addr.equals(ip) || !w.groupId.equals(coord.groupId)) {
            if (w != null) w.close();
            w = new WsWatch(ip, coord.groupId, new Runnable() { @Override public void run() { p.poke(); } });
            p.watch = w;
            w.start();
        }
        if (w.moved) { w.close(); p.watch = null; throw new Poller.StaleTopology("group moved (websocket)"); }
        SonosWs.Now n = w.now(withVolume);
        if (n == null) {
            try {
                n = SonosWs.now(ip, coord.groupId, withVolume);
            } catch (Exception e) {
                if (SonosWs.groupChanged(e)) throw new Poller.StaleTopology("group moved (websocket)");
                throw e;
            }
        }
        TrackState st = new TrackState();
        st.coordinatorIp = ip;
        st.roomName = p.topo.groupName(coord);
        if (p.spotify != null) p.spotify.room = st.roomName;
        st.roomsLabel = p.topo.roomsLabel(coord);
        if (n.volume >= 0) { p.vol = n.volume; p.mute = n.muted; }
        if ("PLAYBACK_STATE_PLAYING".equals(n.state)) st.transport = TrackState.PLAYING;
        else if ("PLAYBACK_STATE_PAUSED".equals(n.state)) st.transport = TrackState.PAUSED;
        else if ("PLAYBACK_STATE_BUFFERING".equals(n.state)) st.transport = TrackState.TRANSITIONING;
        else st.transport = TrackState.STOPPED;
        st.durationSec = (int) (n.durationMs / 1000);
        st.positionSec = (int) (n.positionMs / 1000);
        st.stampMs = n.stampMs;
        st.baseMs = st.transport == TrackState.PLAYING ? n.positionMs : st.positionSec * 1000L;   // the websocket gives milliseconds
        st.title = n.title;
        st.artist = n.artist;
        st.album = n.album;
        // No UPnP address here: a stand-in that still carries the music service (sid) for the source label.
        String id = n.objectId.length() > 0 ? n.objectId : n.containerId.length() > 0 ? n.containerId : n.title;
        st.uri = id.length() == 0 && n.containerType.length() == 0 ? "" : "ws:" + id + (n.serviceId.length() > 0 ? "?sid=" + n.serviceId : "");
        String ct = n.containerType.toLowerCase();
        st.isTv = ct.contains("hometheater") || ct.contains("tv");
        st.isLineIn = !st.isTv && ct.startsWith("linein");
        st.source = n.serviceName.length() > 0 ? n.serviceName : st.isLineIn ? T.t("Entrée ligne") : TrackState.sourceFor(st.uri);
        if (ct.contains("airplay")) st.source = "AirPlay";
        String tt = n.trackType.toLowerCase();
        st.isPodcast = tt.contains("episode") || tt.contains("podcast") || tt.contains("audiobook");
        st.isRadio = st.durationSec == 0 && !st.isLineIn && !st.isTv && st.uri.length() > 0
                && (ct.contains("station") || n.streamInfo.length() > 0);
        if (st.isRadio) {
            if (n.streamInfo.length() > 0 && st.title.length() == 0) p.applyStream(st, n.streamInfo);
            if (st.title.length() == 0) st.title = n.containerName;
            if (n.containerName.length() > 0 && !n.containerName.equals(st.title)) st.album = n.containerName;
            if (st.source.length() == 0) st.source = "Radio";
        }
        if (st.isLineIn && st.title.length() == 0) st.title = T.t("Entrée ligne");
        st.artUrl = n.artUrl;
        p.wsArtUrls = n.artUrls;
        boolean lin = p.nextUp.linear(st, n);        // a Spotify playlist / album played in order: its next tracks
        boolean sp = !lin && st.hasMusic() && "Spotify".equals(st.source) && p.spotify.enabled();
        if (sp) p.nextUp.spotifyQueue(st, n.next);      // Spotify linked: the Spotify queue, as with UPnP
        // Not linked, or Spotify answered nothing (music started from the Sonos app, not through Spotify Connect):
        // the next track the speaker announces.
        if (!lin && (!sp || p.spQueueEmpty)) {
            if (sp && n.next != null && !n.next.title.equals(p.wsNextLogged)) {
                p.wsNextLogged = n.next.title;
                app.pochette.tv.core.Journal.i("Sonos", "Spotify queue empty: the speaker's next track is shown (" + n.next.title + ")");
            }
            List<SonosClient.Item> up = new ArrayList<SonosClient.Item>();
            List<SonosClient.Item> before = p.upNext;
            SonosClient.Item prev = before.isEmpty() ? null : before.get(0);
            if (n.next != null) {
                boolean same = prev != null && prev.title.equals(n.next.title) && prev.artist.equals(n.next.artist);
                up.add(same ? prev : n.next);
                if (!same) p.coverArt.thumbLater(n.next);
            }
            p.upNext = up;
        }
        List<SonosClient.Item> nextUp = p.upNext;
        if (st.hasMusic() && !st.isRadio && !nextUp.isEmpty()) p.coverArt.prefetchCover(nextUp.get(0));
        rememberLastWs(st, coord, n.containerName);
        p.lastUri = st.uri;
        p.mediaUri = "";
        p.currentIp = ip;
        p.currentCoordUuid = coord.uuid;
        return st;
    }

    /** Pièces › Appliquer, over the websocket API (UPnP switched off). */
    void applyGroupWs(final SonosClient.Topology t, final String coordUuid, final List<String> wanted, final Poller.Done cb) {
        p.exec(new Runnable() {
            @Override public void run() {
                String err = null;
                try {
                    if (t == null || wanted.isEmpty()) throw new Exception(T.t("rien à faire"));
                    SonosClient.Room coord = t.byUuid.get(coordUuid);
                    if (coord == null) throw new Exception("groupe introuvable");
                    // Same as with UPnP: the music follows the rooms. Rooms join the playing group first, then the others
                    // leave it, the coordinator included (Sonos then hands the music over to a remaining room).
                    List<String> add = new ArrayList<String>(), remove = new ArrayList<String>();
                    for (String u : wanted) {
                        SonosClient.Room r = t.byUuid.get(u);
                        if (r != null && !coordUuid.equals(r.coordinatorUuid)) add.add(u);
                    }
                    for (SonosClient.Room r : t.rooms)
                        if (coordUuid.equals(r.coordinatorUuid) && !wanted.contains(r.uuid)) remove.add(r.uuid);
                    if (!add.isEmpty() || !remove.isEmpty()) SonosWs.modifyGroupMembers(coord.ws(), coord.groupId, add, remove);
                    if (!wanted.contains(coordUuid)) {
                        p.currentCoordUuid = wanted.get(0);      // the new coordinator shows in the next topology read
                    }
                } catch (Exception e) {
                    err = e.getMessage();
                }
                SystemClock.sleep(800);
                synchronized (p.wake) { p.topoAt = 0; }
                p.poke();
                final String fe = err;
                p.main.post(new Runnable() { @Override public void run() { cb.done(fe); } });
            }
        });
    }

    /** The group returned by createGroup. */
    static final class NewGroup {
        final org.json.JSONObject o;
        NewGroup(org.json.JSONObject o) { this.o = o; }
        String coordinator(String fallback) { String c = o == null ? "" : o.optString("coordinatorId"); return c.length() > 0 ? c : fallback; }
        String id() { return o == null ? "" : o.optString("id"); }
    }

    /**
     * Ambiance or favourite over the websocket API (UPnP switched off): rooms, volume, then the favourite or Sonos playlist
     * with shuffle (Sonos then starts on a random track by itself). Sleep timer: kept by Pochette. Not available: "what plays now".
     */
    void launchAmbianceWs(final Ambiance a, final Poller.Done cb) {
        p.exec(new Runnable() {
            @Override public void run() {
                String err = null;
                try {
                    VolumeRamp.cancel();
                    SonosClient.Topology t = p.topo;
                    if (t == null || t.rooms.isEmpty()) throw new Exception(T.t("aucune enceinte trouvée"));
                    String anyIp = p.currentIp != null ? p.currentIp : t.rooms.get(0).ip;
                    String hh = SonosWs.household(anyIp);
                    if (Ambiance.NOW.equals(a.fav)) throw new Exception(T.t("« ce qui joue maintenant » a besoin de l'UPnP (désactivé sur tes enceintes)"));
                    String favId = null, plId = null;
                    if (a.fav.startsWith(Ambiance.PL)) {
                        String want = a.fav.substring(Ambiance.PL.length());
                        for (SonosClient.Item it : SonosWs.playlists(anyIp, hh)) if (it.title.equals(want)) { plId = it.wsId; break; }
                        if (plId == null) throw new Exception(T.t("la playlist Sonos « ") + want + T.t(" » n'existe plus"));
                    } else {
                        for (SonosClient.Item it : SonosWs.favorites(anyIp, hh)) if (it.title.equals(a.fav)) { favId = it.wsId; break; }
                        if (favId == null) throw new Exception(T.t("le favori « ") + a.fav + T.t(" » n'est plus dans tes favoris Sonos"));
                    }

                    // 1. rooms
                    List<String> wanted = new ArrayList<String>();
                    for (String u : a.rooms.isEmpty() ? p.launchRooms(t) : a.rooms) if (t.byUuid.containsKey(u)) wanted.add(u);
                    SonosClient.Room coord;
                    String gid;
                    if (wanted.isEmpty()) {
                        coord = p.currentCoordUuid != null ? t.coordinatorFor(p.currentCoordUuid) : null;
                        if (coord == null) coord = t.coordinators().get(0);
                        gid = coord.groupId;
                        for (SonosClient.Room r : t.rooms) if (coord.uuid.equals(r.coordinatorUuid)) wanted.add(r.uuid);
                    } else {
                        coord = null;
                        for (String u : wanted) { SonosClient.Room r = t.byUuid.get(u); if (r.isCoordinator() && (coord == null || u.equals(p.currentCoordUuid))) coord = r; }
                        if (coord != null) {
                            gid = coord.groupId;
                            SonosWs.setGroupMembers(coord.ws(), gid, wanted);
                        } else {
                            NewGroup g = new NewGroup(SonosWs.createGroup(anyIp, hh, wanted));
                            coord = t.byUuid.get(g.coordinator(wanted.get(0)));
                            gid = g.id();
                            if (coord == null || gid.length() == 0) throw new Exception("createGroup: " + T.t("groupe introuvable"));
                        }
                    }

                    // 2. volume (before the music starts): fixed, or a slow rise over 3 minutes as with UPnP
                    List<SonosClient.Room> rs = new ArrayList<SonosClient.Room>();
                    for (String u : wanted) if (t.byUuid.get(u) != null) rs.add(t.byUuid.get(u));
                    if (a.ramp && !rs.isEmpty()) {
                        int target = a.volume;
                        if (target < 0) { try { target = SonosWs.playerVolume(rs.get(0).ws(), rs.get(0).uuid); } catch (Exception ex) { app.pochette.tv.core.Journal.w("Sonos", ex); } }
                        if (target <= 0) target = 30;
                        int from = Math.min(5, target);
                        for (SonosClient.Room r : rs) { try { SonosWs.setPlayerVolume(r.ws(), r.uuid, from); } catch (Exception ex) { app.pochette.tv.core.Journal.w("Sonos", ex); } }
                        VolumeRamp.startWs(rs, from, target, 180000);
                    } else if (a.volume >= 0) {
                        for (SonosClient.Room r : rs) { try { SonosWs.setPlayerVolume(r.ws(), r.uuid, a.volume); } catch (Exception ex) { app.pochette.tv.core.Journal.w("Sonos", ex); } }
                    }

                    // 3. music
                    try {
                        if (plId != null) SonosWs.loadPlaylist(coord.ws(), gid, plId, a.shuffle);
                        else SonosWs.loadFavorite(coord.ws(), gid, favId, a.shuffle);
                    } catch (Exception ex) {
                        if (!SonosWs.groupChanged(ex)) throw ex;
                        // the group id changed while regrouping: ask the coordinator for its new group, once
                        gid = SonosWs.groupFor(coord.ws(), hh, coord.uuid);
                        if (plId != null) SonosWs.loadPlaylist(coord.ws(), gid, plId, a.shuffle);
                        else SonosWs.loadFavorite(coord.ws(), gid, favId, a.shuffle);
                    }
                    app.pochette.tv.core.Journal.i("Sonos", "started through the websocket API (UPnP off): " + a.fav + " rooms=" + wanted.size() + " shuffle=" + (a.shuffle ? "on" : "off"));
                    // Sleep timer: the speaker's own timer needs UPnP, so Pochette pauses the group itself (only while it runs)
                    p.sleepAt = a.sleepMin > 0 ? SystemClock.elapsedRealtime() + a.sleepMin * 60000L : 0;
                    p.sleepAddr = coord.ws();
                    p.sleepGid = gid;
                    if (a.sleepMin > 0) app.pochette.tv.core.Journal.i("Sonos", "sleep timer kept by Pochette (UPnP off): pause in " + a.sleepMin + " min");
                    p.currentIp = coord.ws();
                    p.currentCoordUuid = coord.uuid;
                } catch (Exception e) {
                    err = e.getMessage() == null ? T.t("erreur réseau") : e.getMessage();
                }
                SystemClock.sleep(600);
                synchronized (p.wake) { p.topoAt = 0; }
                p.poke();
                final String fe = err;
                p.main.post(new Runnable() { @Override public void run() { cb.done(fe); } });
            }
        });
    }

    /** Remember what is playing so Play can bring it back later (also after the soundbar switched to TV). */
    /** Without UPnP: what plays (its name, to find it again among the favourites) and on which group, every 15 s at most. */
    void rememberLastWs(TrackState st, SonosClient.Room coord, String name) {
        if (!st.isPlaying() || !st.hasMusic() || st.isTv || st.isLineIn || name == null || name.length() == 0) return;
        String key = name + "#" + coord.uuid;
        long now = SystemClock.elapsedRealtime();
        if (key.equals(p.lastSavedKey) && now - p.lastSavedAt < 15000) return;
        p.lastSavedKey = key;
        p.lastSavedAt = now;
        p.prefs.saveLastWs(name, coord.uuid);
    }
}
