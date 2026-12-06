package app.pochette.tv.sonos;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * One websocket kept open to the coordinator of the group shown (UPnP switched off): Sonos sends a notification
 * when the playback state, the track or the volume changes, so the screen follows at once without asking every second.
 * Its own thread reads every message. Requests to refresh are sent from the poller thread (writes are synchronized).
 */
final class WsWatch {
    final String addr, groupId;
    private final Runnable onChange;
    private volatile SonosWs.Conn conn;
    private volatile JSONObject playback, metadata, volume;
    private volatile long playbackAt, lastMessageAt, askedAt;
    /** The connection broke: open a new one. */
    volatile boolean dead;
    /** The group moved to another coordinator or no longer exists: read the topology again. */
    volatile boolean moved;

    WsWatch(String addr, String groupId, Runnable onChange) {
        this.addr = addr;
        this.groupId = groupId;
        this.onChange = onChange;
    }

    void start() {
        Thread t = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "pochette-ws-watch");
        t.setDaemon(true);
        t.start();
    }

    private void loop() {
        try {
            SonosWs.Conn c = SonosWs.open(addr);
            conn = c;
            c.waitForever();
            for (String ns : new String[]{"playback:1", "playbackMetadata:1", "groupVolume:1"}) c.post(ns, "subscribe", groupId);
            ask();
            while (!dead) {
                JSONArray msg = c.next();
                lastMessageAt = SonosWs.clock();
                JSONObject h = msg.optJSONObject(0), b = msg.optJSONObject(1);
                String type = b == null ? "" : b.optString("_objectType", "");
                if (type.length() == 0 && h != null) type = h.optString("type", "");
                if ("playbackStatus".equals(type)) { playback = b; playbackAt = lastMessageAt; }
                else if ("metadataStatus".equals(type)) metadata = b;
                else if ("groupVolume".equals(type)) volume = b;
                else if ("groupCoordinatorChanged".equals(type)) { moved = true; break; }
                else continue;                       // subscribe replies and anything else
                onChange.run();
            }
        } catch (Exception e) {
            if (!dead) app.pochette.tv.core.Journal.i("Sonos", "websocket watch closed: " + e.getMessage());
        } finally {
            dead = true;
            SonosWs.Conn c = conn;
            if (c != null) c.close();
        }
    }

    /** Asks for the full state (on start, and every 30 s to re-sync the position and check the connection). */
    void ask() {
        SonosWs.Conn c = conn;
        if (c == null) return;
        askedAt = SonosWs.clock();
        try {
            c.post("playback:1", "getPlaybackStatus", groupId);
            c.post("playbackMetadata:1", "getMetadataStatus", groupId);
            c.post("groupVolume:1", "getVolume", groupId);
        } catch (Exception e) {
            dead = true;
        }
    }

    /**
     * What plays, from the last notifications; null until the first full state arrived.
     * Re-asks every 30 s; a connection that stays silent 10 s after a request is given up.
     */
    SonosWs.Now now(boolean withVolume) {
        long t = SonosWs.clock();
        if (askedAt > 0 && t - askedAt > 30000) ask();
        if (askedAt > 0 && t - askedAt > 10000 && lastMessageAt < askedAt) { dead = true; return null; }
        JSONObject p = playback, m = metadata, v = volume;
        if (p == null || m == null) return null;
        return SonosWs.parse(addr, p, playbackAt, m, withVolume ? v : null);
    }

    void close() {
        dead = true;
        SonosWs.Conn c = conn;
        if (c != null) c.close();
    }
}
