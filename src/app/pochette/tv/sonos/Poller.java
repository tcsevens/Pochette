package app.pochette.tv.sonos;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.ImageUtil;
import app.pochette.tv.core.Prefs;
import app.pochette.tv.core.T;
import app.pochette.tv.core.TrackState;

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
 * Background loop that follows a Sonos group and reports what it plays.
 * One instance per screen (activity or screensaver).
 */
public final class Poller {
    public static final class Snapshot {
        public TrackState state;      // null while searching / disconnected
        public Bitmap art, bg;
        public int accent = 0xFFEDEDED;
        public int[] palette;
        /** Next tracks of the queue (empty when unknown, e.g. Spotify Connect or radio). */
        public List<SonosClient.Item> upNext = new ArrayList<SonosClient.Item>();
        public String status;         // human readable status when state is null
        public String coordinatorUuid; // group currently shown
        public List<SonosClient.Room> rooms = new ArrayList<SonosClient.Room>();
    }

    public interface Listener { void onSnapshot(Snapshot s); }

    final Prefs prefs;
    final android.content.Context ctx;
    final Listener listener;
    /** The music services of the shared queue. */
    public final MusicServices services;
    final Handler main = new Handler(Looper.getMainLooper());
    /** Remote commands, one at a time. Replaced on each start: a stopped loop shuts down only its own. */
    private volatile ExecutorService cmd = Executors.newSingleThreadExecutor();
    final Object wake = new Object();
    volatile boolean running;
    volatile long intervalMs;
    Thread thread;

    volatile SonosClient.Topology topo;
    volatile long topoAt;
    /** Next light read of the rooms and groups, between two full ones. */
    private volatile long quickAt;
    private static final long QUICK_MS = 4000, SETTLE_MS = 8000;

    /** The group asked for just now: read again quickly until the speakers report it. */
    private static final class Expect { List<String> rooms; long until; boolean shown; }
    private volatile Expect expect;

    /** Reads the rooms again now. */
    public void readRooms() { quickAt = 0; poke(); }

    /** shown: the screen shows it already, so an older answer of the speakers is left aside meanwhile. */
    void expectGroup(List<String> rooms, boolean shown) {
        Expect e = new Expect();
        e.rooms = new ArrayList<String>(rooms); e.until = SystemClock.elapsedRealtime() + SETTLE_MS; e.shown = shown;
        expect = e;
        quickAt = 0;
    }

    private static boolean grouped(SonosClient.Topology t, List<String> rooms) {
        SonosClient.Room first = rooms.isEmpty() ? null : t.byUuid.get(rooms.get(0));
        if (first == null || first.coordinatorUuid == null) return false;
        for (SonosClient.Room r : t.rooms) if (first.coordinatorUuid.equals(r.coordinatorUuid) != rooms.contains(r.uuid)) return false;
        return true;
    }

    /** The rooms as they will be once the speakers have regrouped. */
    private static SonosClient.Topology regrouped(SonosClient.Topology t, String oldCoord, String newCoord, List<String> wanted) {
        SonosClient.Topology out = new SonosClient.Topology();
        for (SonosClient.Room r : t.rooms) {
            SonosClient.Room n = new SonosClient.Room();
            n.uuid = r.uuid; n.name = r.name; n.ip = r.ip; n.port = r.port; n.groupId = r.groupId; n.coordinatorUuid = r.coordinatorUuid;
            if (wanted.contains(r.uuid)) n.coordinatorUuid = newCoord;
            else if (oldCoord.equals(r.coordinatorUuid)) n.coordinatorUuid = r.uuid;
            out.rooms.add(n);
            out.byUuid.put(n.uuid, n);
        }
        for (SonosClient.Room r : out.rooms) {                          // left behind by the room that led their group
            SonosClient.Room c = out.byUuid.get(r.coordinatorUuid);
            if (c != null && !c.isCoordinator()) r.coordinatorUuid = r.uuid;
        }
        return out;
    }

    private void takeTopology(SonosClient.Topology t) {
        long now = SystemClock.elapsedRealtime();
        Expect e = expect;
        topoAt = now;
        quickAt = now + QUICK_MS;
        if (e != null) {
            if (grouped(t, e.rooms) || now > e.until) { if (expect == e) expect = null; }
            else {
                quickAt = now + 500;
                if (e.shown && topo != null) return;                    // not regrouped yet: the screen is ahead
            }
        }
        topo = t;
        List<String> ips = new ArrayList<String>();
        for (SonosClient.Room r : t.coordinators()) ips.add(r.ip);
        services.rooms = ips;
    }
    volatile String currentCoordUuid;
    volatile String currentIp;
    String lastUri = "", mediaTitle = "", mediaArt = null, mediaUri = "", mediaMeta = "";
    long lastSavedAt;
    String lastSavedKey = "";
    String artUrl;
    Bitmap art, bg;
    int accent = 0xFFEDEDED;
    int[] palette;
    int failures;
    volatile boolean fetchArt = true;

    /** The background watcher only needs the transport state, not the artwork. */
    public void setFetchArt(boolean b) { fetchArt = b; }

    // The parts of the work, each in its own class (they read and write the state kept here)
    final Discovery discovery = new Discovery(this);
    final Covers coverArt = new Covers(this);
    final UpNext nextUp = new UpNext(this);
    final WsMode ws = new WsMode(this);

    public Poller(android.content.Context ctx, Prefs prefs, long intervalMs, Listener l) {
        this.ctx = ctx == null ? null : ctx.getApplicationContext();
        this.prefs = prefs;
        this.services = new MusicServices(prefs);
        this.intervalMs = intervalMs;
        this.listener = l;
    }

    public void start() {
        if (running) return;
        running = true;
        if (cmd.isShutdown()) cmd = Executors.newSingleThreadExecutor();
        if (artExec.isShutdown()) artExec = Executors.newSingleThreadExecutor();
        thread = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "pochette-poller");
        thread.start();
    }

    public void stop() {
        running = false;
        poke();
    }

    public void setInterval(long ms) { intervalMs = ms; poke(); }

    /** Forget topology (after settings change). */
    public void reset() {
        discovery.resetScan();
        synchronized (wake) { topo = null; }
        poke();
    }

    public void poke() {
        synchronized (wake) { wake.notifyAll(); }
    }

    // ------------------------------------------------------------ commands

    public void playPause(final boolean playing) { command(playing ? 1 : 0); }
    // ------------------------------------------------------------ volume (group volume, like the Sonos app)
    volatile int vol = -1;
    volatile boolean mute;
    volatile long volHold;

    /** Group volume 0..100, -1 while unknown. */
    public int volume() { return vol; }
    public boolean muted() { return mute; }

    public void volumeStep(int delta) {
        final String ip = currentIp;
        if (ip == null || vol < 0) return;
        final int v = Math.max(0, Math.min(100, vol + delta));
        final String gid = currentGroupId();
        vol = v;
        volHold = SystemClock.elapsedRealtime() + 2500;
        exec(new Runnable() {
            @Override public void run() {
                try {
                    if (upnpOff) SonosWs.setGroupVolume(ip, gid, v);
                    else SonosClient.setGroupVolume(ip, v);
                } catch (Exception e) { app.pochette.tv.core.Journal.w("Sonos", "volume: " + e.getMessage()); }
            }
        });
    }

    // ------------------------------------------------------------ per-room volume (only the rooms of the playing group)
    volatile int[] roomVol = new int[0];

    /** The rooms of the group that is playing, the coordinator first. */
    public List<SonosClient.Room> groupRooms() {
        List<SonosClient.Room> out = new ArrayList<SonosClient.Room>();
        SonosClient.Topology t = topo;
        String coord = currentCoordUuid;
        if (t == null || coord == null) return out;
        for (SonosClient.Room r : t.rooms) if (coord.equals(r.coordinatorUuid) && r.uuid.equals(coord)) out.add(r);
        for (SonosClient.Room r : t.rooms) if (coord.equals(r.coordinatorUuid) && !r.uuid.equals(coord)) out.add(r);
        return out;
    }

    public int[] roomVolumes() { return roomVol; }

    /** Reads each room's own volume, then calls back (the caller redraws). */
    public void loadRoomVolumes(final Runnable done) {
        final List<SonosClient.Room> rooms = groupRooms();
        roomVol = new int[rooms.size()];
        for (int i = 0; i < roomVol.length; i++) roomVol[i] = -1;
        exec(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < rooms.size(); i++) {
                    try { roomVol[i] = upnpOff ? SonosWs.playerVolume(rooms.get(i).ws(), rooms.get(i).uuid) : SonosClient.getVolume(rooms.get(i).ip); } catch (Exception e) { app.pochette.tv.core.Journal.w("Sonos", "room volume: " + e.getMessage()); }
                    if (done != null) done.run();
                }
            }
        });
    }

    public void setRoomVolume(final int idx, int v) {
        final List<SonosClient.Room> rooms = groupRooms();
        if (idx < 0 || idx >= rooms.size() || idx >= roomVol.length) return;
        final int nv = Math.max(0, Math.min(100, v));
        roomVol[idx] = nv;
        volHold = SystemClock.elapsedRealtime() + 2500;
        final String ip = upnpOff ? rooms.get(idx).ws() : rooms.get(idx).ip;
        final String pid = rooms.get(idx).uuid;
        exec(new Runnable() {
            @Override public void run() {
                try { if (upnpOff) SonosWs.setPlayerVolume(ip, pid, nv); else SonosClient.setVolume(ip, nv); } catch (Exception e) { app.pochette.tv.core.Journal.w("Sonos", "room volume: " + e.getMessage()); }
            }
        });
    }

    // ------------------------------------------------------------ kitchen timer chime
    /**
     * Rings the speakers' own chime on each room of the playing group: the speaker lowers the music, rings, and
     * brings the music back by itself. {@code fallback} runs on a worker thread when that is not possible.
     */
    public void chime(final Runnable fallback) {
        final String ip = currentIp;
        final List<SonosClient.Room> rooms = groupRooms();
        exec(new Runnable() {
            @Override public void run() {
                try {
                    if (ip == null || rooms.isEmpty()) throw new Exception("no speaker");
                    String hh = SonosWs.household(ip);
                    for (int pass = 0; pass < 2; pass++) {
                        for (SonosClient.Room r : rooms) {
                            org.json.JSONObject b = new org.json.JSONObject();
                            b.put("name", "Pochette");
                            b.put("appId", "app.pochette.tv");
                            b.put("clipType", "CHIME");
                            SonosWs.call(r.ws(), "audioClip:1", "loadAudioClip", hh, null, r.uuid, b);
                        }
                        if (pass == 0) SystemClock.sleep(2600);
                    }
                } catch (Exception e) {
                    app.pochette.tv.core.Journal.w("Minuteur", "clip: " + e.getMessage());
                    if (fallback != null) fallback.run();
                }
            }
        });
    }

    /**
     * Plays a short sound file (http URL on the local network) on each room of the playing group, over the music:
     * the speaker lowers the music during the clip. {@code fallback} runs on a worker thread when it cannot.
     */
    public void clip(final String url, final Runnable fallback) { clip(url, fallback, null); }

    /** Same, on the rooms given (UUIDs) instead of the playing group; null or empty = the playing group. No grouping needed. */
    public void clip(final String url, final Runnable fallback, List<String> roomUuids) {
        final String ip = currentIp;
        List<SonosClient.Room> chosen = new ArrayList<SonosClient.Room>();
        SonosClient.Topology t = topo;
        if (roomUuids != null && t != null) for (String u : roomUuids) { SonosClient.Room r = t.byUuid.get(u); if (r != null) chosen.add(r); }
        final List<SonosClient.Room> rooms = chosen.isEmpty() ? groupRooms() : chosen;
        exec(new Runnable() {
            @Override public void run() {
                try {
                    if (ip == null || rooms.isEmpty()) throw new Exception("no speaker");
                    String hh = SonosWs.household(ip);
                    for (SonosClient.Room r : rooms) {
                        org.json.JSONObject b = new org.json.JSONObject();
                        b.put("name", "Pochette");
                        b.put("appId", "app.pochette.tv");
                        b.put("streamUrl", url);
                        b.put("priority", "HIGH");
                        SonosWs.call(r.ws(), "audioClip:1", "loadAudioClip", hh, null, r.uuid, b);
                    }
                } catch (Exception e) {
                    app.pochette.tv.core.Journal.w("Consiglieri", "clip: " + e.getMessage());
                    if (fallback != null) fallback.run();
                }
            }
        });
    }

    public void toggleMute() {
        final String ip = currentIp;
        if (ip == null) return;
        final boolean m = !mute;
        final String gid = currentGroupId();
        mute = m;
        volHold = SystemClock.elapsedRealtime() + 2500;
        exec(new Runnable() {
            @Override public void run() {
                try { if (upnpOff) SonosWs.setGroupMute(ip, gid, m); else SonosClient.setGroupMute(ip, m); } catch (Exception e) { app.pochette.tv.core.Journal.w("Sonos", "mute: " + e.getMessage()); }
            }
        });
    }

    public void next() { command(2); }

    /** Skips {@code times} tracks forward (an "up next" title further down the list). */
    public void skip(final int times) {
        if (times <= 1) { next(); return; }
        final String ip = currentIp;
        if (ip == null) return;
        final String gid = currentGroupId();
        exec(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < times; i++) {
                    try { nextOn(ip, gid); } catch (Exception e) { app.pochette.tv.core.Journal.w("Sonos", e); break; }
                    if (i + 1 < times) SystemClock.sleep(350);
                }
                SystemClock.sleep(200);
                poke();
            }
        });
    }
    public void previous() { command(3); }

    public void seek(final int seconds) {
        final String ip = currentIp;
        if (ip == null) return;
        final String gid = currentGroupId();
        exec(new Runnable() {
            @Override public void run() {
                try {
                    if (upnpOff) SonosWs.seek(ip, gid, Math.max(0, seconds) * 1000L);
                    else SonosClient.seek(ip, Math.max(0, seconds));
                } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                SystemClock.sleep(200);
                poke();
            }
        });
    }

    /** The websocket id of the group shown (UPnP switched off), or null. */
    String currentGroupId() {
        SonosClient.Topology t = topo;
        String c = currentCoordUuid;
        SonosClient.Room r = t == null || c == null ? null : t.byUuid.get(c);
        return r == null ? null : r.groupId;
    }

    void command(final int what) {
        final String ip = currentIp;
        if (ip == null) return;
        final String gid = currentGroupId();
        exec(new Runnable() {
            @Override public void run() {
                try {
                    if (upnpOff) SonosWs.playback(ip, gid, what == 0 ? "play" : what == 1 ? "pause" : what == 2 ? "skipToNextTrack" : "skipToPreviousTrack");
                    else if (what == 0) SonosClient.play(ip);
                    else if (what == 1) SonosClient.pause(ip);
                    else if (what == 2) SonosClient.next(ip);
                    else SonosClient.previous(ip);
                } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                SystemClock.sleep(150);
                poke();
            }
        });
    }

    // ------------------------------------------------------------ grouping

    public interface Done { void done(String error); }

    /**
     * Make the group led by {@code coordUuid} contain exactly the rooms in {@code wanted}.
     * If the current coordinator is removed, the music is handed over to another wanted room first.
     */
    private interface Step { void run() throws Exception; }

    /** One order to a speaker. A slow answer is not a failure: the speaker goes on. False = no answer in time. */
    private static boolean answered(Step s) throws Exception {
        try { s.run(); return true; }
        catch (java.net.SocketTimeoutException e) { app.pochette.tv.core.Journal.i("Sonos", "rooms: a speaker is slow to answer, checking the result"); return false; }
    }

    /** Reads the rooms until these play together, alone; the last word on whether a change worked. */
    boolean settled(SonosClient.Topology t, List<String> rooms, long ms) {
        long end = System.nanoTime() + ms * 1000000L;
        do {
            for (SonosClient.Room r : t.rooms) {
                try {
                    SonosClient.Topology now = upnpOff ? SonosWs.topology(r.ip) : SonosClient.topology(r.ip);
                    if (grouped(now, rooms)) {
                        topo = now; topoAt = SystemClock.elapsedRealtime(); quickAt = topoAt + QUICK_MS;
                        return true;
                    }
                    break;
                } catch (Exception e) { app.pochette.tv.core.Journal.w("Sonos", "rooms check: " + e.getMessage()); }
            }
            try { Thread.sleep(400); } catch (InterruptedException e) { return false; }
        } while (System.nanoTime() < end);
        return false;
    }

    public void applyGroup(final String coordUuid, final List<String> wanted, final Done cb) {
        final SonosClient.Topology t = topo;
        if (upnpOff) { ws.applyGroupWs(t, coordUuid, wanted, cb); return; }
        exec(new Runnable() {
            @Override public void run() {
                String err = null;
                boolean ordered = false, late = false;
                try {
                    if (t == null || wanted.isEmpty()) throw new Exception(T.t("rien à faire"));
                    final SonosClient.Room coord = t.byUuid.get(coordUuid);
                    if (coord == null) throw new Exception("groupe introuvable");
                    ordered = true;
                    // 1. add the new rooms to the current group
                    for (String u : wanted) {
                        final SonosClient.Room r = t.byUuid.get(u);
                        if (r == null || coordUuid.equals(r.coordinatorUuid)) continue;
                        late |= !answered(new Step() { @Override public void run() throws Exception { SonosClient.joinGroup(r.ip, coordUuid, 2500); } });
                    }
                    // 2. remove members that are no longer wanted (except the coordinator)
                    for (final SonosClient.Room r : t.rooms) {
                        if (!coordUuid.equals(r.coordinatorUuid) || r.uuid.equals(coordUuid)) continue;
                        if (!wanted.contains(r.uuid)) late |= !answered(new Step() { @Override public void run() throws Exception { SonosClient.leaveGroup(r.ip, 2500); } });
                    }
                    // 3. coordinator removed: hand the music over to another wanted room
                    if (!wanted.contains(coordUuid)) {
                        if (late) {                                              // first the joining and leaving, then the hand-over
                            List<String> all = new ArrayList<String>(wanted);
                            all.add(coordUuid);
                            settled(t, all, 6000);
                        }
                        late |= !answered(new Step() { @Override public void run() throws Exception { SonosClient.delegate(coord.ip, wanted.get(0), 2500); } });
                        currentCoordUuid = wanted.get(0);
                    }
                    expectGroup(wanted, true);
                    topo = regrouped(t, coordUuid, wanted.contains(coordUuid) ? coordUuid : wanted.get(0), wanted);
                    topoAt = SystemClock.elapsedRealtime();
                    quickAt = topoAt + 500;
                } catch (Exception e) {
                    err = String.valueOf(e.getMessage());
                    app.pochette.tv.core.Journal.w("Sonos", "rooms: " + err);
                }
                if (late || err != null) {
                    poke();
                    if (ordered && settled(t, wanted, late ? 10000 : 3000)) {
                        err = null;
                        if (!wanted.contains(coordUuid)) currentCoordUuid = wanted.get(0);
                    } else {
                        if (err == null) err = T.t("les enceintes ne répondent pas");
                        expect = null;
                        synchronized (wake) { topoAt = 0; }
                    }
                }
                poke();
                final String fe = err;
                main.post(new Runnable() { @Override public void run() { cb.done(fe); } });
            }
        });
    }

    // ------------------------------------------------------------ loop

    /** Journal what the speaker really plays 5 s after a favourite was started. */
    /** A random track number of the queue loaded on the speaker (1 when it cannot be read). */
    int randomTrack(String ip) {
        try {
            String mi = SonosClient.avt(ip, "GetMediaInfo", null);
            int n = Integer.parseInt(SonosClient.tag(mi, "NrTracks").trim());
            if (n > 1) { int r = 1 + new java.util.Random().nextInt(n); app.pochette.tv.core.Journal.i("Sonos", "game: starting on track " + r + " of " + n); return r; }
        } catch (Exception ex) { app.pochette.tv.core.Journal.w("Sonos", ex); }
        return 1;
    }

    void verifyLater(final String ip, final String coordUuid, final String fav, final boolean shuffle) {
        new Thread(new Runnable() { @Override public void run() {
            try {
                Thread.sleep(5000);
                String hh = SonosWs.household(ip);
                app.pochette.tv.core.Journal.i("Sonos", "5 s after \"" + fav + "\": playing " + SonosWs.nowPlaying(ip, SonosWs.groupFor(ip, hh, coordUuid))
                        + " (shuffle asked: " + (shuffle ? "on" : "off") + ", speaker play mode: " + playMode(ip) + ")");
            } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
        } }).start();
    }

    static String playMode(String ip) {
        try { return SonosClient.tag(SonosClient.avt(ip, "GetTransportSettings", null), "PlayMode"); }
        catch (Exception e) { return "?"; }
    }

    /** The speaker we polled is no longer the group coordinator (the group changed): refresh the topology, show nothing meanwhile. */
    static final class StaleTopology extends Exception {
        StaleTopology(String m) { super(m); }
    }

    void loop() {
        final ExecutorService myCmd = cmd, myArt = artExec;      // shut down at the end: only this loop's own
        while (running) {
            long wait = intervalMs;
            try {
                if (topo == null || SystemClock.elapsedRealtime() - topoAt > 30000 || (upnpOff && expect != null && SystemClock.elapsedRealtime() >= quickAt)) {
                    SonosClient.Topology t = discovery.findTopology();
                    if (t == null) {
                        post(null, T.t("Aucune enceinte Sonos trouvée sur le réseau.\nMaintiens OK pour les réglages."));
                        wait = 8000;
                        sleep(wait);
                        continue;
                    }
                    takeTopology(t);
                } else if (!upnpOff && SystemClock.elapsedRealtime() >= quickAt && prefs.lastIp().length() > 0) {
                    try { takeTopology(SonosClient.topology(prefs.lastIp())); }          // rooms regrouped here or in the Sonos app
                    catch (Exception e) { quickAt = SystemClock.elapsedRealtime() + 30000; }     // the full search takes over if it lasts
                }
                SonosClient.Room coord = chooseTarget();
                if (coord == null) throw new Exception(T.t("pas de pièce"));
                if (!upnpOff) ws.closeWatch();
                else ws.checkSleep();
                TrackState st = upnpOff ? ws.fetchWs(coord) : fetch(coord);
                if (upnpOff) coverArt.updateArtWs(st);
                else coverArt.updateArt(st);
                failures = 0;
                post(st, null);
            } catch (StaleTopology e) {
                app.pochette.tv.core.Journal.i("Sonos", "group changed (" + e.getMessage() + "): refreshing the speakers");
                synchronized (wake) { topoAt = 0; }
                wait = 300;
            } catch (Exception e) {
                boolean settling = expect != null && SystemClock.elapsedRealtime() < expect.until;
                if (!settling) failures++;
                if (failures >= 3) {
                    topo = null;
                    post(null, T.t("Connexion à la Sonos perdue… nouvelle recherche."));
                }
                wait = settling ? 500 : Math.max(wait, 2000);
            }
            if (expect != null) wait = Math.min(wait, 500);
            sleep(wait);
        }
        if (!running) {                                              // not restarted meanwhile
            myCmd.shutdownNow();
            myArt.shutdownNow();
        }
        ws.closeWatch();
    }

    void sleep(long ms) {
        synchronized (wake) {
            try { wake.wait(ms); } catch (InterruptedException ignored) {}
        }
    }


    /** True when the speakers refuse UPnP ("UPnP" switched off in the Sonos app): the rooms then come from the websocket API. */
    volatile boolean upnpOff;
    /** UPnP refused by the speakers (Sonos app > Privacy & Security): Pochette runs over the websocket API. */
    public boolean upnpOff() { return upnpOff; }

    /** A shared-queue add that cannot work, with the reason to show to the guest. */
    public static final class QueueRefused extends Exception { public QueueRefused(String m) { super(m); } }

    /**
     * The shared queue can work: UPnP on (to write into the Sonos queue) and not Spotify Connect (Spotify refuses
     * adds on a Sonos speaker, "Restricted device").
     */
    public boolean queueUsable() { return !upnpOff && !mediaUri.startsWith("x-sonos-vli:"); }

    /** For the owner, on the TV: what to do so that guests can add songs right now; empty when they can. */
    public String queueNote() {
        if (upnpOff) return T.t("Pour ajouter des chansons, active l'UPnP dans l'app Sonos.");
        if (mediaUri == null || !mediaUri.startsWith("x-rincon-queue:")) return T.t("Pour ajouter des chansons, lance d'abord une playlist ou un album depuis un favori.");
        return "";
    }

    /** Why a guest's song cannot go into the queue right now. */
    String queueWhyNot() {
        if (upnpOff) return T.t("L'ajout n'est pas possible pour le moment : l'hôte doit activer l'UPnP dans l'app Sonos.");
        if (mediaUri.startsWith("x-sonos-vli:")) return T.t("L'ajout n'est pas possible quand la musique vient de l'app Spotify. Demande à l'hôte de la lancer depuis un favori.");
        return T.t("L'ajout n'est possible que pendant une playlist ou un album lancé depuis un favori.");
    }

    /** Asks a speaker at once whether UPnP answers; {@code done} gets true (on), false (off) or null (no answer). */
    public void checkUpnp(final UpnpDone done) {
        exec(new Runnable() {
            @Override public void run() {
                Boolean on = null;
                String ip = currentIp;
                if (ip == null || ip.length() == 0) ip = prefs.lastIp();
                if (ip != null && ip.length() > 0) {
                    try { SonosClient.topology(ip); on = true; }
                    catch (SonosClient.HttpError e) { if (e.upnpOff()) on = false; }
                    catch (Exception ignored) {}
                }
                if (on != null && on == upnpOff) {
                    app.pochette.tv.core.Journal.i("Sonos", on ? "UPnP answers again (check)" : "UPnP is switched off (check)");
                    upnpOff = !on;
                    poke();
                }
                done.result(on);
            }
        });
    }
    public interface UpnpDone { void result(Boolean upnpOn); }


    SonosClient.Room chooseTarget() throws Exception {
        // Default rooms first: their group while it plays music.
        SonosClient.Room def = null;
        for (String u : prefs.defaultRooms()) {
            if (!topo.byUuid.containsKey(u)) continue;
            SonosClient.Room c = topo.coordinatorFor(u);
            if (c == null) continue;
            if (def == null) def = c;
            if (isPlayingMusic(c)) return c;
        }
        // Automatic: stick with the current group while it plays, otherwise take any group playing music
        // (silent default rooms do not hide music playing elsewhere); nothing plays: back to the default rooms.
        List<SonosClient.Room> coords = topo.coordinators();
        SonosClient.Room current = currentCoordUuid == null ? null : topo.byUuid.get(currentCoordUuid);
        if (current != null && !current.isCoordinator()) current = topo.coordinatorFor(current.uuid);
        if (coords.size() <= 1) return coords.isEmpty() ? (def != null ? def : current) : coords.get(0);
        if (current != null && current != def && isPlayingMusic(current)) return current;
        for (SonosClient.Room r : coords) {
            if (r == current || r == def) continue;
            if (isPlayingMusic(r)) return r;
        }
        return def != null ? def : current != null ? current : coords.get(0);
    }

    /** Rooms for a launch that has none of its own: the default rooms when the current group plays nothing, else none (= the playing group). */
    List<String> launchRooms(SonosClient.Topology t) {
        List<String> out = new ArrayList<String>();
        SonosClient.Room cur = currentCoordUuid != null && t.byUuid.containsKey(currentCoordUuid) ? t.coordinatorFor(currentCoordUuid) : null;
        if (cur != null && isPlayingMusic(cur)) return out;
        for (String u : prefs.defaultRooms()) if (t.byUuid.containsKey(u)) out.add(u);
        return out;
    }

    boolean isPlayingMusic(SonosClient.Room r) {
        try {
            if (upnpOff) return SonosWs.playing(r.ws(), r.groupId);
            String ti = SonosClient.avt(r.ip, "GetTransportInfo", null);
            if (TrackState.parseTransport(SonosClient.tag(ti, "CurrentTransportState")) != TrackState.PLAYING) return false;
            String pi = SonosClient.avt(r.ip, "GetPositionInfo", null);
            return !SonosClient.tag(pi, "TrackURI").startsWith("x-sonos-htastream:");
        } catch (Exception e) {
            return false;
        }
    }

    // Sleep timer without UPnP: Pochette pauses the group itself. Static, so it holds while any screen of the app polls
    // (main screen or screensaver); it is lost if the app is closed.
    static volatile long sleepAt;
    static volatile String sleepAddr, sleepGid;


    /** The connection kept open to the coordinator shown (UPnP switched off), or null. */
    volatile WsWatch watch;




    // ------------------------------------------------------------ covers without UPnP: in the background, with fallbacks

    /** Covers are downloaded here, so a slow or refused address never holds up the screen (websocket mode). */
    /** Cover downloads, off the loop and off the commands. Replaced on each start, like cmd. */
    private volatile ExecutorService artExec = Executors.newSingleThreadExecutor();

    /**
     * Runs a remote command. A command that arrives while the loop is stopping (its executor already shut down)
     * is dropped with a line in the journal instead of crashing the app.
     */
    void exec(Runnable r) {
        try { cmd.execute(r); }
        catch (java.util.concurrent.RejectedExecutionException e) {
            if (running) {                       // restarted just as the old loop shut its executor down: a fresh one
                synchronized (this) { if (cmd.isShutdown()) cmd = Executors.newSingleThreadExecutor(); }
                cmd.execute(r);
            } else app.pochette.tv.core.Journal.w("Sonos", "command dropped: the poller is stopping");
        }
    }

    /** Runs a cover download in the background (dropped the same way while stopping). */
    void background(Runnable r) {
        try { artExec.execute(r); }
        catch (java.util.concurrent.RejectedExecutionException e) { /* stopping: the cover is not needed any more */ }
    }
    volatile List<String> wsArtUrls = new ArrayList<String>();
    volatile String artKey;
    final Object artLock = new Object();


    /** The last covers, by "title|artist" and by address: the next track's cover is fetched ahead, so it shows at once. */
    final java.util.Map<String, Covers.Cover> covers = new java.util.LinkedHashMap<String, Covers.Cover>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Covers.Cover> e) { return size() > 6; }
    };
    final java.util.Set<String> prefetching = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    static String coverKey(String title, String artist) { return "t:" + title + "\u0001" + artist; }









    TrackState fetch(SonosClient.Room coord) throws Exception {
        String ip = coord.ip;
        String ti = SonosClient.avt(ip, "GetTransportInfo", null);
        long t0 = SystemClock.elapsedRealtime();
        String pi = SonosClient.avt(ip, "GetPositionInfo", null);
        long t1 = SystemClock.elapsedRealtime();

        TrackState st = new TrackState();
        st.coordinatorIp = ip;
        st.roomName = topo.groupName(coord);
        st.roomsLabel = topo.roomsLabel(coord);
        if (SystemClock.elapsedRealtime() >= volHold) {      // a local change is not overwritten by an older reading
            try { vol = SonosClient.getGroupVolume(ip); mute = SonosClient.getGroupMute(ip); }
            catch (Exception ex) {
                if (String.valueOf(ex.getMessage()).contains("701")) throw new StaleTopology("not the coordinator any more");
                app.pochette.tv.core.Journal.w("Sonos", ex);
            }
        }
        st.transport = TrackState.parseTransport(SonosClient.tag(ti, "CurrentTransportState"));
        st.uri = SonosClient.unescape(SonosClient.tag(pi, "TrackURI"));
        st.durationSec = SonosClient.hms(SonosClient.tag(pi, "TrackDuration"));
        st.positionSec = SonosClient.hms(SonosClient.tag(pi, "RelTime"));
        st.stampMs = (t0 + t1) / 2;
        lockPosition(st, SonosClient.tag(pi, "TrackURI") + "#" + SonosClient.tag(pi, "Track"));

        String didl = SonosClient.unescape(SonosClient.tag(pi, "TrackMetaData"));
        if ("NOT_IMPLEMENTED".equals(didl)) didl = "";
        st.title = clean(SonosClient.tag(didl, "title"));
        st.artist = clean(SonosClient.tag(didl, "creator"));
        st.album = clean(SonosClient.tag(didl, "album"));
        String art = clean(SonosClient.tag(didl, "albumArtURI"));
        String stream = clean(SonosClient.tag(didl, "streamContent"));

        st.isTv = st.uri.startsWith("x-sonos-htastream:");
        st.isLineIn = st.uri.startsWith("x-rincon-stream:");

        // Media info (station / container) – only when the container URI may have changed.
        if (!st.uri.equals(lastUri) || st.durationSec == 0) {
            try {
                String mi = SonosClient.avt(ip, "GetMediaInfo", null);
                String cur = SonosClient.unescape(SonosClient.tag(mi, "CurrentURI"));
                String md = SonosClient.unescape(SonosClient.tag(mi, "CurrentURIMetaData"));
                mediaUri = cur;
                mediaMeta = md;
                mediaTitle = clean(SonosClient.tag(md, "title"));
                mediaArt = clean(SonosClient.tag(md, "albumArtURI"));
                if (cur.startsWith("x-sonos-htastream:")) st.isTv = true;
                if (st.uri.length() == 0) st.uri = cur;
            } catch (Exception ignored) {
                mediaTitle = "";
                mediaArt = null;
                mediaUri = "";
                mediaMeta = "";
            }
            lastUri = st.uri;
        }
        if (mediaUri.startsWith("x-rincon:")) throw new StaleTopology("this speaker follows another one");

        st.source = services.fromServer(st.uri) ? "Navidrome" : TrackState.sourceFor(st.uri);
        String cls = SonosClient.tag(didl, "class").toLowerCase();
        String lu = st.uri.toLowerCase();
        st.isPodcast = cls.contains("podcast") || cls.contains("audiobook") || lu.contains("episode") || lu.contains("podcast");
        st.isRadio = st.durationSec == 0 && !st.isLineIn && !st.isTv && st.uri.length() > 0
                && (stream.length() > 0 || "Radio".equals(st.source) || "TuneIn".equals(st.source)
                    || "Sonos Radio".equals(st.source) || st.uri.startsWith("x-sonosapi-stream:")
                    || st.uri.startsWith("x-rincon-mp3radio:") || st.uri.startsWith("aac:"));

        if (st.isRadio) {
            String station = mediaTitle.startsWith("x-") ? "" : mediaTitle;
            if (stream.length() > 0) applyStream(st, stream);
            else if (st.title.startsWith("x-") || st.title.length() == 0) st.title = station;
            if (station.length() > 0 && !station.equals(st.title)) st.album = station;
            if (st.source.length() == 0) st.source = "Radio";
            if (art.length() == 0 && mediaArt != null) art = mediaArt;
        }
        if (st.isLineIn && st.title.length() == 0) st.title = T.t("Entrée ligne");
        if (st.title.startsWith("x-") || st.title.startsWith("http")) st.title = "";

        if (art.length() > 0) st.artUrl = art.startsWith("/") ? "http://" + ip + ":1400" + art : art;
        rememberLast(st, coord, SonosClient.tag(pi, "Track"));
        nextUp.updateQueue(st, ip, SonosClient.tag(pi, "Track"));
        currentIp = ip;
        currentCoordUuid = coord.uuid;
        services.seenPlaying(ip, st.uri, st.transport == TrackState.PLAYING);
        return st;
    }

    // Sonos reports the position in whole seconds. Each poll says: true position = clock + offset, with
    // offset in [RelTime - clock, RelTime + 999 - clock]. Intersecting these windows over successive polls
    // narrows the offset to a few tens of ms after ~10 s (instead of up to a full second): what karaoke needs.
    String syncKey = "";
    long offLo, offHi;
    boolean syncPlaying;

    void lockPosition(TrackState st, String key) {
        boolean playing = st.transport == TrackState.PLAYING;
        long lo = st.positionSec * 1000L - st.stampMs, hi = lo + 999;
        if (key.equals(syncKey) && syncPlaying && playing) {
            offLo -= 2; offHi += 2;                  // allow slow clock drift
            long nLo = Math.max(offLo, lo), nHi = Math.min(offHi, hi);
            if (nLo > nHi) { nLo = lo; nHi = hi; }   // seek or jump: start over
            offLo = nLo; offHi = nHi;
        } else {
            offLo = lo; offHi = hi;
        }
        syncKey = key;
        syncPlaying = playing;
        st.baseMs = st.stampMs + (offLo + offHi) / 2;
        if (!playing) st.baseMs = st.positionSec * 1000L;
    }

    // ------------------------------------------------------------ queue ("À suivre")

    volatile List<SonosClient.Item> upNext = new ArrayList<SonosClient.Item>();
    volatile String queueKey = "";
    String lastLoggedUri = "";
    long queueAt;

    volatile int curTrackNr;
    int ourAhead, ourLastTrack;

    /** Shared queue: when Sonos plays from its own queue, a guest's song goes right after the current track
     *  (and after the guests' songs already waiting), so "Next" really plays it. */
    public synchronized void enqueue(MusicServices.Song song) throws Exception {
        final String ip = currentIp;
        int track = curTrackNr;
        // Not the Sonos queue (no UPnP, Spotify Connect, radio…): say why.
        if (upnpOff || ip == null || track <= 0 || mediaUri == null || !mediaUri.startsWith("x-rincon-queue:")) throw new QueueRefused(queueWhyNot());
        if (track > ourLastTrack && ourLastTrack > 0) ourAhead = Math.max(0, ourAhead - (track - ourLastTrack));
        else if (ourLastTrack == 0 || track < ourLastTrack) ourAhead = 0;
        ourLastTrack = track;
        services.enqueue(ip, song, track + 1 + ourAhead);
        ourAhead++;
        queueKey = "";
        poke();
    }


    /** Diagnostic switch (Settings > Troubleshooting): UPnP only, with the 1004206c container prefix. */
    String wsNextKey = "";
    long wsNextAt, wsThumbAt;


    /** Jump to a track of the queue (1-based number). */
    public void jumpTo(final int trackNr) {
        final String ip = currentIp;
        if (ip == null) return;
        exec(new Runnable() {
            @Override public void run() {
                try { SonosClient.seekTrack(ip, trackNr); SonosClient.play(ip); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                SystemClock.sleep(200);
                poke();
            }
        });
    }

    // ------------------------------------------------------------ games

    /** Pauses and (unless it is the first round) moves to the next track, silently. */
    // The games' remote: UPnP, or the websocket API when UPnP is switched off.
    void playOn(String ip, String gid) throws Exception { if (upnpOff) SonosWs.playback(ip, gid, "play"); else SonosClient.play(ip); }
    void pauseOn(String ip, String gid) throws Exception { if (upnpOff) SonosWs.playback(ip, gid, "pause"); else SonosClient.pause(ip); }
    void nextOn(String ip, String gid) throws Exception { if (upnpOff) SonosWs.playback(ip, gid, "skipToNextTrack"); else SonosClient.next(ip); }
    void seekOn(String ip, String gid, int sec) throws Exception { if (upnpOff) SonosWs.seek(ip, gid, sec * 1000L); else SonosClient.seek(ip, sec); }

    public void gameNext(final boolean first) {
        final String ip = currentIp;
        if (ip == null) return;
        final String gid = currentGroupId();
        exec(new Runnable() {
            @Override public void run() {
                try { pauseOn(ip, gid); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                if (!first) {
                    try { nextOn(ip, gid); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                    SystemClock.sleep(450);
                    try { pauseOn(ip, gid); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                }
                SystemClock.sleep(150);
                poke();
            }
        });
    }

    /** Jumps to a position of the current track and plays from there. */
    public void gamePlayAt(final int seconds) {
        final String ip = currentIp;
        if (ip == null) return;
        final String gid = currentGroupId();
        exec(new Runnable() {
            @Override public void run() {
                try { seekOn(ip, gid, Math.max(0, seconds)); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                SystemClock.sleep(120);
                try { playOn(ip, gid); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                SystemClock.sleep(300);
                poke();
            }
        });
    }

    public void gamePause() {
        final String ip = currentIp;
        if (ip == null) return;
        final String gid = currentGroupId();
        exec(new Runnable() {
            @Override public void run() {
                try { pauseOn(ip, gid); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                SystemClock.sleep(150);
                poke();
            }
        });
    }

    public void gamePlay() {
        final String ip = currentIp;
        if (ip == null) return;
        final String gid = currentGroupId();
        exec(new Runnable() {
            @Override public void run() {
                try { playOn(ip, gid); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                SystemClock.sleep(150);
                poke();
            }
        });
    }

    // ------------------------------------------------------------ ambiances

    public interface Favs { void got(List<SonosClient.Item> favs, String error); }

    /** Cover of the song playing now, null when there is none. */
    public String coverUrl() { return artUrl; }

    /** The Sonos playlists have no cover of their own: takes those of their first songs, then calls back on the main thread. */
    public void loadPlaylistCovers(final List<SonosClient.Item> l, final Runnable done) {
        final SonosClient.Topology t = topo;
        final String ip = currentIp != null ? currentIp : (t != null && !t.rooms.isEmpty() ? t.rooms.get(0).ip : null);
        if (ip == null || upnpOff) return;
        Thread th = new Thread(new Runnable() {
            @Override public void run() {
                int n = 0, with = 0;
                for (SonosClient.Item it : l) {
                    if (it.kind != 2 || !it.objId.startsWith("SQ:") || ++n > 40) continue;
                    List<String> a = new ArrayList<String>(), albums = new ArrayList<String>();
                    try {
                        for (SonosClient.Item s : SonosClient.browse(ip, it.objId, 0, 25)) {
                            String al = s.album.length() > 0 ? s.album + "\n" + s.artist : s.artUrl;
                            if (s.artUrl == null || albums.contains(al)) continue;
                            albums.add(al); a.add(s.artUrl);
                            if (a.size() == 4) break;
                        }
                    } catch (Exception e) { app.pochette.tv.core.Journal.w("Sonos", e); }
                    if (!a.isEmpty()) { it.arts = a; with++; }
                }
                if (n == 0) return;
                app.pochette.tv.core.Journal.i("Sonos", "playlist covers: " + with + " of " + n);
                main.post(done);
            }
        }, "playlist-covers");
        th.setDaemon(true);
        th.start();
    }

    public void loadFavorites(final Favs cb) {
        final SonosClient.Topology t = topo;
        exec(new Runnable() {
            @Override public void run() {
                List<SonosClient.Item> l = new ArrayList<SonosClient.Item>();
                String err = null;
                try {
                    String ip = currentIp != null ? currentIp : (t != null && !t.rooms.isEmpty() ? t.rooms.get(0).ip : null);
                    if (ip == null) throw new Exception(T.t("aucune enceinte trouvée"));
                    if (upnpOff) {
                        // UPnP switched off: the websocket API lists the favourites and the Sonos playlists
                        String hh = SonosWs.household(ip);
                        l.addAll(SonosWs.favorites(ip, hh));
                        try {
                            for (SonosClient.Item it : SonosWs.playlists(ip, hh)) { it.desc = T.t("Playlist Sonos"); l.add(it); }
                        } catch (Exception ex) { app.pochette.tv.core.Journal.w("Sonos", ex); }
                    } else {
                    if (lastUri != null && lastUri.startsWith("x-rincon-queue:")) {
                        SonosClient.Item now = new SonosClient.Item();
                        now.kind = 3;
                        now.title = Ambiance.NOW;
                        now.desc = T.t("la file d'attente actuelle");
                        l.add(now);
                    }
                    for (SonosClient.Item it : SonosClient.browse(ip, "FV:2", 0, 100)) {
                        if (it.uri.length() > 0) l.add(it);   // shortcuts to Sonos menus (e.g. "Discover Sonos Radio") can't be played
                    }
                    try {
                        // favourites UPnP cannot see or open (Spotify ones with an empty resource): ask the websocket API
                        for (SonosClient.Item w : SonosWs.favorites(ip, SonosWs.household(ip))) {
                            boolean have = false;
                            for (SonosClient.Item e : l) if (e.kind == 1 && e.title.equals(w.title)) { have = true; break; }
                            if (!have) l.add(w);
                        }
                    } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                    try {
                        for (SonosClient.Item it : SonosClient.browse(ip, "SQ:", 0, 100)) {
                            if (it.uri.length() == 0) continue;
                            it.kind = 2;
                            it.desc = T.t("Playlist Sonos");
                            l.add(it);
                        }
                    } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                    }
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final List<SonosClient.Item> fl = l;
                final String fe = err;
                main.post(new Runnable() { @Override public void run() { cb.got(fl, fe); } });
            }
        });
    }

    /** Rooms, volume, playlist, shuffle and sleep timer in one go. */
    public void launchAmbiance(final Ambiance a, final Done cb) {
        Source src = Source.of(a.fav);
        if (src == null) launchAmbiance(a, null, cb); else launchSource(a, src, cb);
    }

    /** An ambiance whose music comes from a service, not from the Sonos favourites. */
    private void launchSource(Ambiance from, final Source src, final Done cb) {
        if (upnpOff) { cb.done(T.t("active l'UPnP dans l'app Sonos")); return; }
        final Ambiance a = new Ambiance();
        a.name = from.name; a.fav = src.title;
        a.rooms.addAll(from.rooms);
        a.volume = from.volume; a.ramp = from.ramp; a.sleepMin = from.sleepMin;
        a.shuffle = a.randomStart = from.shuffle;
        if (src.place.equals("navi")) { playLibrary(src.entry(), a, cb); return; }
        new Thread(new Runnable() { @Override public void run() {
            SonosClient.Item it = null;
            String err = null;
            try {
                if (src.place.equals("share")) it = SonosLibrary.item(src.entry());
                else if (src.place.equals("radio")) {
                    for (int i = 0; i < 20 && !services.hasRadio(); i++) { if (i == 0) services.scanLater(); SystemClock.sleep(400); }   // the app has just started
                    if (services.hasRadio()) it = services.radio().item(src.station());
                } else for (MusicServices.Service s : services.all) if (src.place.equals("own:" + s.slug)) it = services.item(s, src.entry());
                if (it == null) err = T.t("le service ne répond pas");
            } catch (Exception ex) {
                app.pochette.tv.core.Journal.w("Sonos", ex);
                err = ex.getMessage() == null ? T.t("erreur réseau") : ex.getMessage();
            }
            final SonosClient.Item fi = it;
            final String fe = err;
            main.post(new Runnable() { @Override public void run() { if (fe != null) cb.done(fe); else launchAmbiance(a, fi, cb); } });
        } }, "pochette-source").start();
    }

    /** What a folder of Sonos Radio holds ({@code e} null: what is shown first). */
    public void loadRadio(final SonosRadio.Entry e, final Radios cb) {
        final SonosClient.Topology t = topo;
        new Thread(new Runnable() { @Override public void run() {
            List<SonosRadio.Entry> l = null;
            String err = null;
            try {
                SonosRadio r = services.radio();
                if (r == null) throw new Exception(T.t("aucune enceinte trouvée"));
                l = e == null ? r.home(currentIp != null ? currentIp : t != null && !t.rooms.isEmpty() ? t.rooms.get(0).ip : "") : r.open(e);
            } catch (Exception ex) {
                app.pochette.tv.core.Journal.w("Radio", ex);
                err = ex.getMessage() == null ? T.t("erreur réseau") : ex.getMessage();
            }
            final List<SonosRadio.Entry> fl = l;
            final String fe = err;
            main.post(new Runnable() { @Override public void run() { cb.got(fl, fe); } });
        } }, "pochette-radio").start();
    }
    public interface Radios { void got(List<SonosRadio.Entry> l, String error); }

    /** Plays a station of Sonos Radio in the rooms already playing. */
    public void playRadio(SonosRadio.Entry e, Done cb) {
        if (upnpOff) { cb.done(T.t("active l'UPnP dans l'app Sonos")); return; }
        Ambiance a = new Ambiance();
        a.name = a.fav = e.title;
        a.volume = -1;
        try { launchAmbiance(a, services.radio().item(e), cb); } catch (Exception ex) { cb.done(ex.getMessage()); }
    }

    /** What the owner's music server holds. */
    public void loadLibrary(final String kind, final Library cb) {
        new Thread(new Runnable() { @Override public void run() {
            List<Subsonic.Entry> l = null;
            String err = null;
            try {
                Subsonic s = services.server();
                if (s == null) throw new Exception(T.t("serveur non connecté"));
                l = s.list(kind);
            } catch (Exception ex) {
                app.pochette.tv.core.Journal.w("Navidrome", ex);
                err = T.t("ton serveur ne répond pas");
            }
            final List<Subsonic.Entry> fl = l;
            final String fe = err;
            main.post(new Runnable() { @Override public void run() { cb.got(fl, fe); } });
        } }, "pochette-library").start();
    }
    public interface Library { void got(List<Subsonic.Entry> l, String error); }

    /** The services whose own playlists can be shown, looked for in the background; {@code found} when there is something new to show. */
    public void findLists(final Runnable found) {
        if (upnpOff) return;
        Thread t = new Thread(new Runnable() { @Override public void run() { if (services.findLists()) main.post(found); } }, "pochette-lists");
        t.setDaemon(true);
        t.start();
    }

    /** The owner's playlists or albums in a service they authorised. */
    public void loadOwn(final MusicServices.Service s, final boolean albums, final Library cb) {
        new Thread(new Runnable() { @Override public void run() {
            List<Subsonic.Entry> l = null;
            String err = null;
            try { l = services.own(s, albums); }
            catch (Exception ex) {
                app.pochette.tv.core.Journal.w("Lists", s.name + ": " + (ex instanceof Smapi.Fault ? ((Smapi.Fault) ex).code : ex.getClass().getSimpleName()));
                err = services.expired(s) ? T.t("à autoriser de nouveau") : T.t("le service ne répond pas");
            }
            final List<Subsonic.Entry> fl = l;
            final String fe = err;
            main.post(new Runnable() { @Override public void run() { cb.got(fl, fe); } });
        } }, "pochette-library").start();
    }

    /** Plays one of them in the rooms already playing. */
    public void playOwn(MusicServices.Service s, Subsonic.Entry e, boolean shuffle, Done cb) {
        if (upnpOff) { cb.done(T.t("active l'UPnP dans l'app Sonos")); return; }
        Ambiance a = new Ambiance();
        a.name = a.fav = e.title;
        a.volume = -1;
        a.shuffle = a.randomStart = shuffle;
        try { launchAmbiance(a, services.item(s, e), cb); } catch (Exception ex) { cb.done(ex.getMessage()); }
    }

    /** What the library shared in the Sonos app holds: a list of {@link SonosLibrary}, or the id of an artist. */
    public void loadShared(final String id, final int max, final Library cb) {
        final String ip = currentIp;
        new Thread(new Runnable() { @Override public void run() {
            List<Subsonic.Entry> l = null;
            String err = null;
            try {
                if (ip == null || ip.length() == 0) throw new Exception("no speaker");
                l = SonosLibrary.list(ip, id, max);
            } catch (Exception ex) {
                app.pochette.tv.core.Journal.w("Library", ex);
                err = T.t("l'enceinte ne répond pas");
            }
            final List<Subsonic.Entry> fl = l;
            final String fe = err;
            main.post(new Runnable() { @Override public void run() { cb.got(fl, fe); } });
        } }, "pochette-library").start();
    }

    /** Plays an album, a playlist or an artist of that library in the rooms already playing. */
    public void playShared(Subsonic.Entry e, boolean shuffle, Done cb) {
        if (upnpOff) { cb.done(T.t("active l'UPnP dans l'app Sonos")); return; }
        Ambiance a = new Ambiance();
        a.name = a.fav = e.title;
        a.volume = -1;
        a.shuffle = a.randomStart = shuffle;
        launchAmbiance(a, SonosLibrary.item(e), cb);
    }

    /** Plays an album or a playlist of the owner's server in the rooms already playing, from the Sonos queue. */
    public void playLibrary(final Subsonic.Entry e, final boolean shuffle, final Done cb) {
        if (upnpOff) { cb.done(T.t("active l'UPnP dans l'app Sonos")); return; }
        Ambiance a = new Ambiance();
        a.name = a.fav = e.title;
        a.volume = -1;
        a.shuffle = shuffle;
        playLibrary(e, a, cb);
    }

    private void playLibrary(final Subsonic.Entry e, final Ambiance a, final Done cb) {
        final boolean shuffle = a.shuffle;
        a.randomStart = false;                                              // the first song is drawn here
        new Thread(new Runnable() { @Override public void run() {
            final SonosClient.Item it = new SonosClient.Item();
            String err = null;
            try {
                Subsonic s = services.server();
                if (s == null) throw new Exception("no server");
                it.title = e.title;
                it.uri = "navidrome:" + e.kind;
                it.songs = new ArrayList<String[]>();
                for (Subsonic.Track t : s.songs(e)) it.songs.add(new String[] { s.uri(t), s.meta(t) });
                if (it.songs.isEmpty()) err = T.t("aucune chanson ici");
                else if (shuffle) it.songs.add(0, it.songs.remove(new java.util.Random().nextInt(it.songs.size())));
            } catch (Exception ex) {
                app.pochette.tv.core.Journal.w("Navidrome", ex);
                err = T.t("ton serveur ne répond pas");
            }
            final String fe = err;
            main.post(new Runnable() { @Override public void run() {
                if (fe != null) cb.done(fe); else launchAmbiance(a, it, cb);
            } });
        } }, "pochette-library").start();
    }

    /** Changes at each launch: a queue still being filled for the one before stops there. */
    private final java.util.concurrent.atomic.AtomicInteger filling = new java.util.concurrent.atomic.AtomicInteger();

    /** The first song plays already: adds the others behind it. Stops when the queue is no longer ours (it became shorter). */
    private void fillQueue(final String ip, final List<String[]> songs) {
        final int mine = filling.get();
        Thread th = new Thread(new Runnable() { @Override public void run() {
            int length = 1, n = 1, no = 0;
            for (; n < songs.size() && filling.get() == mine && no < 3; n++) {
                try {
                    int now = SonosClient.append(ip, songs.get(n)[0], songs.get(n)[1]);
                    if (now > 0 && now <= length) { app.pochette.tv.core.Journal.i("Queue", "replaced by something else"); break; }
                    if (now > 0) length = now;
                    no = 0;
                } catch (Exception ex) { no++; app.pochette.tv.core.Journal.w("Queue", "song left out: " + ex.getMessage()); }
            }
            app.pochette.tv.core.Journal.i("Queue", n + " of " + songs.size() + " songs in the queue");
            queueKey = "";
            poke();
        } }, "pochette-fill");
        th.setDaemon(true);
        th.start();
    }

    /** {@code direct}: play this instead of looking for the ambiance's favourite. */
    private void launchAmbiance(final Ambiance a, final SonosClient.Item direct, final Done cb) {
        filling.incrementAndGet();
        if (upnpOff) { ws.launchAmbianceWs(a, cb); return; }
        exec(new Runnable() {
            @Override public void run() {
                String err = null;
                try {
                    VolumeRamp.cancel();
                    sleepAt = 0;                       // the speaker keeps its own timer with UPnP
                    SonosClient.Topology t = topo;
                    if (t == null || t.rooms.isEmpty()) throw new Exception(T.t("aucune enceinte trouvée"));
                    String anyIp = currentIp != null ? currentIp : t.rooms.get(0).ip;
                    SonosClient.Item fav = null;
                    if (direct != null) fav = direct;
                    else if (Ambiance.NOW.equals(a.fav)) {
                        if (lastUri == null || !lastUri.startsWith("x-rincon-queue:"))
                            throw new Exception(T.t("ce qui joue n'est pas une file d'attente Sonos (Spotify Connect, radio ou TV) : lance d'abord une playlist ou un album"));
                        fav = new SonosClient.Item();
                        fav.kind = 3;
                        fav.uri = lastUri;
                    } else if (a.fav.startsWith(Ambiance.PL)) {
                        String want = a.fav.substring(Ambiance.PL.length());
                        for (SonosClient.Item it : SonosClient.browse(anyIp, "SQ:", 0, 100)) if (it.title.equals(want)) { fav = it; break; }
                        if (fav == null) throw new Exception(T.t("la playlist Sonos « ") + want + T.t(" » n'existe plus"));
                        fav.kind = 2;
                        fav.meta = SonosClient.playlistMeta(fav);
                    } else {
                        for (SonosClient.Item it : SonosClient.browse(anyIp, "FV:2", 0, 100)) if (it.title.equals(a.fav)) { fav = it; break; }
                    }
                    String wsId = null;
                    boolean spotifyFav = false;
                    if ((fav == null || fav.uri.length() == 0) && !Ambiance.NOW.equals(a.fav) && !a.fav.startsWith(Ambiance.PL)) {
                        // Spotify favourites are refused by UPnP on many setups (HTTP 500 / error 804): the local websocket API opens them
                        try {
                            for (SonosClient.Item w : SonosWs.favorites(anyIp, SonosWs.household(anyIp))) if (w.title.equals(a.fav)) { wsId = w.wsId; break; }
                        } catch (Exception ex) { app.pochette.tv.core.Journal.w("Sonos", ex); }
                        app.pochette.tv.core.Journal.i("Sonos", "websocket lookup for favourite \"" + a.fav + "\": " + (wsId == null ? "not found" : "id " + wsId) + (spotifyFav ? " (Spotify favourite)" : ""));
                    }
                    app.pochette.tv.core.Journal.i("Sonos", "launch \"" + a.fav + "\": " + (fav == null ? "not in UPnP list" : "kind=" + fav.kind + " uri=" + fav.uri + " meta=" + fav.meta.length() + " chars") + " ws=" + (wsId == null ? "no" : "yes") + " rooms=" + t.rooms.size() + " shuffle=" + (a.shuffle ? "on" : "off"));
                    if (wsId == null && fav == null) throw new Exception(T.t("le favori « ") + a.fav + T.t(" » n'est plus dans tes favoris Sonos"));
                    if (wsId == null && fav.uri.length() == 0) throw new Exception(T.t("le favori « ") + a.fav + T.t(" » est un raccourci de menu Sonos, pas une musique : choisis une playlist ou une radio dans l'ambiance"));

                    // 1. rooms
                    List<SonosClient.Room> wanted = new ArrayList<SonosClient.Room>();
                    for (String u : a.rooms.isEmpty() ? launchRooms(t) : a.rooms) { SonosClient.Room r = t.byUuid.get(u); if (r != null) wanted.add(r); }
                    SonosClient.Room coord = null;
                    if (wanted.isEmpty()) {
                        coord = currentCoordUuid != null ? t.coordinatorFor(currentCoordUuid) : null;
                        if (coord == null) coord = t.coordinators().get(0);
                        for (SonosClient.Room r : t.rooms) if (coord.uuid.equals(r.coordinatorUuid)) wanted.add(r);
                    } else {
                        for (SonosClient.Room r : wanted) if (r.isCoordinator() && r.uuid.equals(currentCoordUuid)) coord = r;
                        if (coord == null) for (SonosClient.Room r : wanted) if (r.isCoordinator()) { coord = r; break; }
                        boolean wasCoord = coord != null;
                        if (coord == null) {
                            coord = wanted.get(0);
                            SonosClient.leaveGroup(coord.ip);
                            SystemClock.sleep(500);
                        }
                        for (SonosClient.Room r : wanted) {
                            if (r == coord) continue;
                            if (!wasCoord || !coord.uuid.equals(r.coordinatorUuid)) SonosClient.joinGroup(r.ip, coord.uuid);
                        }
                        if (wasCoord) {
                            for (SonosClient.Room r : t.rooms) {
                                if (r != coord && coord.uuid.equals(r.coordinatorUuid) && !wanted.contains(r)) SonosClient.leaveGroup(r.ip);
                            }
                        }
                    }
                    String ip = coord.ip;
                    List<String> together = new ArrayList<String>();
                    for (SonosClient.Room r : wanted) together.add(r.uuid);
                    expectGroup(together, false);

                    // 2. volume (before the music starts)
                    List<String> ips = new ArrayList<String>();
                    for (SonosClient.Room r : wanted) ips.add(r.ip);
                    if (a.ramp) {
                        int target = a.volume;
                        if (target < 0) { try { target = SonosClient.getVolume(ips.get(0)); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); } }
                        if (target <= 0) target = 30;
                        int from = Math.min(5, target);
                        for (String i : ips) { try { SonosClient.setVolume(i, from); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); } }
                        VolumeRamp.start(ips, from, target, 180000);
                    } else if (a.volume >= 0) {
                        for (String i : ips) { try { SonosClient.setVolume(i, a.volume); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); } }
                    }

                    // 3. music
                    boolean wsDone = false;
                    if (wsId != null) {
                        try {
                            String hh = SonosWs.household(ip);
                            SonosWs.loadFavorite(ip, SonosWs.groupFor(ip, hh, coord.uuid), wsId);
                            wsDone = true;
                            app.pochette.tv.core.Journal.i("Sonos", "favourite started through the websocket API: " + a.fav);
                            try { SonosClient.setShuffle(ip, a.shuffle); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                            if (a.randomStart) { SystemClock.sleep(1200); try { SonosClient.seekTrack(ip, randomTrack(ip)); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); } }
                        } catch (Exception ex) {
                            app.pochette.tv.core.Journal.w("Sonos", ex);
                            if (fav == null || fav.uri.length() == 0) throw ex;      // nothing else to try; otherwise fall back to UPnP
                        }
                    }
                    if (wsDone) {
                        // started
                    } else if (fav.kind == 3) {
                        // keep the queue that is already loaded: only reshuffle and start from its first track
                        SonosClient.setUri(ip, "x-rincon-queue:" + coord.uuid + "#0", "");
                        try { SonosClient.setShuffle(ip, a.shuffle); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                        try { SonosClient.seekTrack(ip, a.randomStart ? randomTrack(ip) : 1); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                    } else if (fav.songs != null) {
                        SonosClient.clearQueue(ip);
                        SonosClient.append(ip, fav.songs.get(0)[0], fav.songs.get(0)[1]);
                        SonosClient.setUri(ip, "x-rincon-queue:" + coord.uuid + "#0", "");
                        try { SonosClient.setShuffle(ip, a.shuffle); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                    } else if (fav.isStream()) {
                        SonosClient.setUri(ip, fav.uri, fav.meta);
                    } else {
                        boolean queued = false;
                        String errs = "";
                        List<String[]> ways = new ArrayList<String[]>();
                        if (fav.ways != null) ways.addAll(fav.ways);
                        else ways.add(new String[] { fav.uri, fav.meta });
                        String rebuilt = fav.ways != null ? null : SonosClient.rebuildMeta(fav);
                        if (rebuilt != null && !rebuilt.equals(fav.meta)) ways.add(new String[] { fav.uri, rebuilt });
                        for (String[] way : ways) {
                            try {
                                SonosClient.clearQueue(ip);
                                SonosClient.addToQueue(ip, way[0], way[1]);
                                queued = true;
                                if (fav.more != null) fav.more.took(way);
                                break;
                            } catch (Exception ex) { errs += (errs.length() > 0 ? " · " : "") + ex.getMessage(); }
                            try {
                                SonosClient.addToQueueAlt(ip, way[0], way[1]);
                                queued = true;
                                if (fav.more != null) fav.more.took(way);
                                break;
                            } catch (Exception ex) { errs += " · " + ex.getMessage(); }
                        }
                        if (!queued && fav.more != null) {
                            fav.songs = fav.more.start(ip, a.shuffle);
                            queued = true;
                        }
                        if (!queued) {
                            app.pochette.tv.core.Journal.e("Sonos", T.t("Ambiance « ") + a.fav + " » : uri=" + fav.uri + " meta=" + fav.meta + " rebuilt=" + rebuilt + " erreurs=" + errs);
                            // the speaker refuses it over UPnP (error 804 on some setups): the local websocket API can still open it
                            try {
                                String wid = null;
                                for (SonosClient.Item w : SonosWs.favorites(anyIp, SonosWs.household(anyIp))) if (w.title.equals(a.fav)) { wid = w.wsId; break; }
                                if (wid != null) {
                                    String hh2 = SonosWs.household(ip);
                                    SonosWs.loadFavorite(ip, SonosWs.groupFor(ip, hh2, coord.uuid), wid);
                                    SonosClient.setShuffle(ip, a.shuffle);
                                    wsDone = true;
                                    app.pochette.tv.core.Journal.i("Sonos", "UPnP refused it, favourite started through the websocket API: " + a.fav);
                                }
                            } catch (Exception ex) { app.pochette.tv.core.Journal.w("Sonos", ex); }
                            if (!wsDone) {
                            String u = fav.uri;
                            throw new Exception(errs + T.t(" · favori : ") + u.substring(0, Math.min(60, u.length())) + T.t(" · métadonnées ") + fav.meta.length() + " car.");
                            }
                        }
                        if (!wsDone) {
                            SonosClient.setUri(ip, "x-rincon-queue:" + coord.uuid + "#0", "");
                            try { SonosClient.setShuffle(ip, a.shuffle); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                            try { SonosClient.seekTrack(ip, a.randomStart ? randomTrack(ip) : 1); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                        }
                    }
                    if (direct != null && SonosLibrary.owns(direct)) SonosLibrary.start(ip);
                    else SonosClient.play(ip);
                    if (!wsDone && fav.songs != null) fillQueue(ip, fav.songs);
                    verifyLater(ip, coord.uuid, a.fav, a.shuffle);
                    try { SonosClient.sleepTimer(ip, a.sleepMin); } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }

                    currentIp = ip;
                    currentCoordUuid = coord.uuid;
                    queueKey = "";
                } catch (Exception e) {
                    err = e.getMessage() == null ? T.t("erreur réseau") : e.getMessage();
                }
                SystemClock.sleep(600);
                synchronized (wake) { topoAt = 0; }
                poke();
                final String fe = err;
                main.post(new Runnable() { @Override public void run() { cb.done(fe); } });
            }
        });
    }


    void rememberLast(TrackState st, SonosClient.Room coord, String trackNr) {
        if (!st.isPlaying() || !st.hasMusic() || st.isTv || mediaUri.length() == 0) return;
        if (mediaUri.startsWith("x-sonos-vli:") || mediaUri.startsWith("x-sonos-htastream:") || mediaUri.startsWith("x-rincon:")) return;
        int track = 0;
        try { track = Integer.parseInt(trackNr.trim()); } catch (Exception ignored) {}
        String key = mediaUri + "#" + track;
        long now = SystemClock.elapsedRealtime();
        if (key.equals(lastSavedKey) && now - lastSavedAt < 15000) return;
        lastSavedKey = key;
        lastSavedAt = now;
        prefs.saveLast(mediaUri, mediaMeta, track, st.positionSec, coord.uuid);
    }

    /**
     * Play: resume what the group has loaded, or reload the last music Pochette saw
     * (the queue, a playlist or a radio) when the soundbar is on TV or nothing is loaded.
     */
    public void resumeLast(final Done cb) {
        final SonosClient.Topology t = topo;
        exec(new Runnable() {
            @Override public void run() {
                String err = null;
                try {
                    String ip = currentIp;
                    String uuid = currentCoordUuid;
                    String saved = prefs.lastCoord();
                    if (t != null && saved.length() > 0 && t.byUuid.containsKey(saved)) {
                        SonosClient.Room c = t.coordinatorFor(saved);
                        ip = c.ip;
                        uuid = c.uuid;
                    }
                    if (ip == null) throw new Exception(T.t("aucune enceinte trouvée"));
                    if (upnpOff) {
                        // UPnP switched off: resume what the group has loaded (Spotify Connect included);
                        // nothing loaded: start again the favourite or Sonos playlist that played last.
                        SonosClient.Room c = t == null || uuid == null ? null : t.byUuid.get(uuid);
                        if (c == null) throw new Exception(T.t("aucune enceinte trouvée"));
                        try {
                            SonosWs.playback(c.ws(), c.groupId, "play");
                        } catch (Exception nothing) {
                            app.pochette.tv.core.Journal.i("Sonos", "resume: nothing loaded (" + nothing.getMessage() + ")");
                            String want = prefs.lastWsName();
                            String hh = SonosWs.household(c.ws());
                            boolean done = false;
                            if (want.length() > 0) {
                                for (SonosClient.Item it : SonosWs.favorites(c.ws(), hh))
                                    if (it.title.equals(want)) { SonosWs.loadFavorite(c.ws(), c.groupId, it.wsId); done = true; break; }
                                if (!done) for (SonosClient.Item it : SonosWs.playlists(c.ws(), hh))
                                    if (it.title.equals(want)) { SonosWs.loadPlaylist(c.ws(), c.groupId, it.wsId, false); done = true; break; }
                            }
                            if (!done) throw new Exception(T.t("aucune musique récente à relancer"));
                        }
                        SystemClock.sleep(300);
                        poke();
                        final String fe = null;
                        main.post(new Runnable() { @Override public void run() { cb.done(fe); } });
                        return;
                    }
                    String mi = SonosClient.avt(ip, "GetMediaInfo", null);
                    String cur = SonosClient.unescape(SonosClient.tag(mi, "CurrentURI"));
                    boolean loaded = cur.length() > 0 && !cur.startsWith("x-sonos-htastream:") && !cur.startsWith("x-sonos-vli:")
                            && !cur.startsWith("x-rincon:");
                    boolean vli = cur.startsWith("x-sonos-vli:");
                    // vli: the Spotify Connect session is still there (paused), a plain Play resumes it
                    if (loaded || vli) {
                        SonosClient.play(ip);
                    } else {
                        String uri = prefs.lastUri();
                        if (uri.length() == 0) throw new Exception(T.t("aucune musique récente à relancer"));
                        boolean queue = uri.startsWith("x-rincon-queue:");
                        if (queue && uuid != null) uri = "x-rincon-queue:" + uuid + "#0";
                        SonosClient.avt(ip, "SetAVTransportURI", "<CurrentURI>" + SonosClient.escape(uri) + "</CurrentURI><CurrentURIMetaData>"
                                + SonosClient.escape(queue ? "" : prefs.lastMeta()) + "</CurrentURIMetaData>");
                        if (queue && prefs.lastTrack() > 0) {
                            try {
                                SonosClient.avt(ip, "Seek", "<Unit>TRACK_NR</Unit><Target>" + prefs.lastTrack() + "</Target>");
                                if (prefs.lastPos() > 5) SonosClient.seek(ip, prefs.lastPos());
                            } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
                        }
                        SonosClient.play(ip);
                    }
                } catch (Exception e) {
                    err = e.getMessage();
                }
                SystemClock.sleep(300);
                poke();
                final String fe = err;
                if (cb != null) main.post(new Runnable() { @Override public void run() { cb.done(fe); } });
            }
        });
    }

    static void applyStream(TrackState st, String stream) {
        if (stream.contains("|TITLE ") || stream.startsWith("TYPE=")) {
            for (String part : stream.split("\\|")) {
                if (part.startsWith("TITLE ")) st.title = part.substring(6).trim();
                else if (part.startsWith("ARTIST ")) st.artist = part.substring(7).trim();
                else if (part.startsWith("ALBUM ")) st.album = part.substring(6).trim();
            }
            return;
        }
        int dash = stream.indexOf(" - ");
        if (dash > 0) {
            st.artist = stream.substring(0, dash).trim();
            st.title = stream.substring(dash + 3).trim();
        } else {
            st.title = stream;
        }
    }

    static String clean(String s) {
        if (s == null) return "";
        s = SonosClient.unescape(s).trim();
        return s;
    }


    void post(TrackState st, String status) {
        final Snapshot s = new Snapshot();
        s.state = st;
        s.status = status;
        synchronized (artLock) {
            s.art = st == null ? null : art;
            s.bg = st == null ? null : bg;
            s.accent = accent;
            s.palette = st == null ? null : palette;
        }
        s.coordinatorUuid = currentCoordUuid;
        if (st != null && st.hasMusic()) s.upNext = upNext;
        SonosClient.Topology t = topo;
        if (t != null) s.rooms.addAll(t.rooms);
        main.post(new Runnable() {
            @Override public void run() { if (running) listener.onSnapshot(s); }
        });
    }
}
