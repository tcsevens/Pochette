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
 * "Up next": the Sonos queue, the next track of Spotify Connect, or the Spotify queue when Spotify is linked.
 * Works on the Poller it belongs to (its state stays there).
 */
final class UpNext {
    private final Poller p;

    UpNext(Poller p) { this.p = p; }

    void updateQueue(TrackState st, final String ip, String trackNr) {
        try { p.curTrackNr = Integer.parseInt(trackNr.trim()); } catch (Exception ignored) { p.curTrackNr = 0; }
        if (!p.fetchArt) return;
        int track = 0;
        try { track = Integer.parseInt(trackNr.trim()); } catch (Exception ignored) {}
        if (!p.mediaUri.equals(p.lastLoggedUri)) {
            p.lastLoggedUri = p.mediaUri;
            app.pochette.tv.core.Journal.i("Sonos", "queue: uri=" + (p.mediaUri.length() > 40 ? p.mediaUri.substring(0, 40) : p.mediaUri)
                + " spotifyEnabled=" + p.spotify.enabled() + " connected=" + p.spotify.connected() + " music=" + st.hasMusic());
        }
        if (p.mediaUri.startsWith("x-sonos-vli:") && p.spotify.enabled() && st.hasMusic()) {
            spotifyQueue(st);
            return;
        }
        if (p.mediaUri.startsWith("x-sonos-vli:") && st.hasMusic() && !p.spotify.enabled()) {
            wsNext(st);       // Spotify Connect without the Spotify link: the speaker still knows the next track
            return;
        }
        if (p.mediaUri.startsWith("x-sonos-vli:") || p.mediaUri.startsWith("x-rincon:") || p.mediaUri.startsWith("x-sonos-htastream:")
                || st.isTv || st.isLineIn || st.isRadio || st.isPodcast || p.mediaUri.length() == 0 || track <= 0 || !st.hasMusic()) {
            p.queueKey = "";
            if (!p.upNext.isEmpty()) p.upNext = new ArrayList<SonosClient.Item>();
            return;
        }
        final String key = ip + "#" + track;
        long now = SystemClock.elapsedRealtime();
        if (key.equals(p.queueKey) && now - p.queueAt < 60000) return;
        p.queueKey = key;
        p.queueAt = now;
        final int start = track;   // 0-based index of the next track
        final List<SonosClient.Item> old = p.upNext;
        p.exec(new Runnable() {
            @Override public void run() {
                try {
                    List<SonosClient.Item> l = SonosClient.browse(ip, "Q:0", start, 4);
                    for (SonosClient.Item it : l) {
                        for (SonosClient.Item o : old) if (o.thumb != null && o.artUrl != null && o.artUrl.equals(it.artUrl)) it.thumb = o.thumb;
                    }
                    p.upNext = l;
                    p.poke();
                    for (SonosClient.Item it : l) if (it.thumb == null && it.artUrl != null) it.thumb = ImageUtil.download(it.artUrl, 160);
                    p.poke();
                } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
            }
        });
    }

    /** "Up next" with one track, from the speaker's own websocket API (no Spotify link needed). */
    void wsNext(final TrackState st) {
        final String ip = p.currentIp;
        final String coord = p.currentCoordUuid;
        if (ip == null) return;
        String key = st.title + "|" + st.artist;
        long now = SystemClock.elapsedRealtime();
        if (key.equals(p.wsNextKey) && now - p.wsNextAt < 30000) {
            // same track: only retry the cover (the speaker may not have it yet for an upcoming title)
            final List<SonosClient.Item> cur = p.upNext;
            if (!cur.isEmpty() && cur.get(0).thumb == null && cur.get(0).artUrl != null && now - p.wsThumbAt > 8000) {
                p.wsThumbAt = now;
                p.exec(new Runnable() {
                    @Override public void run() {
                        SonosClient.Item it = cur.get(0);
                        it.thumb = ImageUtil.download(it.artUrl, 160);
                        app.pochette.tv.core.Journal.i("Sonos", "Up next cover " + (it.thumb != null ? "ok" : "unavailable") + ": " + it.artUrl);
                        if (it.thumb != null) p.poke();
                    }
                });
            }
            return;
        }
        p.wsNextKey = key;
        p.wsNextAt = now;
        p.queueKey = "";
        p.exec(new Runnable() {
            @Override public void run() {
                try {
                    String hh = SonosWs.household(ip);
                    SonosClient.Item n = SonosWs.nextTrack(ip, SonosWs.groupFor(ip, hh, coord));
                    List<SonosClient.Item> l = new ArrayList<SonosClient.Item>();
                    if (n != null && (n.artUrl == null || n.artUrl.length() == 0))
                        n.artUrl = app.pochette.tv.core.CoverLookup.find(n.artist, n.title, n.album);      // the speaker gives no cover for this one
                    if (n != null) {
                        n.kind = 5;      // jump = skip to next
                        l.add(n);
                    }
                    p.upNext = l;
                    p.poke();
                    app.pochette.tv.core.Journal.i("Sonos", "Up next (websocket): " + (n == null ? "none" : n.title + " | cover " + n.artUrl));
                    for (SonosClient.Item it : l) if (it.thumb == null && it.artUrl != null) {
                        it.thumb = ImageUtil.download(it.artUrl, 160);
                        app.pochette.tv.core.Journal.i("Sonos", "Up next cover " + (it.thumb != null ? "ok" : "unavailable"));
                    }
                    p.poke();
                } catch (Exception e) { app.pochette.tv.core.Journal.w("Sonos", e); }
            }
        });
    }

    /** "Up next" while Spotify Connect plays: the queue comes from the Spotify Web API. */
    void spotifyQueue(TrackState st) {
        p.prefs.spLast(true);
        String key = st.title + "|" + st.artist;
        long now = SystemClock.elapsedRealtime();
        if (key.equals(p.spQueueKey) && now - p.spQueueAt < 45000) return;
        p.spQueueKey = key;
        p.spQueueAt = now;
        p.queueKey = "";
        final List<SonosClient.Item> old = p.upNext;
        // The track that just started was the first of "up next": show the rest at once, the Spotify answer follows.
        if (!old.isEmpty() && old.get(0).title.equals(st.title)) p.upNext = new ArrayList<SonosClient.Item>(old.subList(1, old.size()));
        p.exec(new Runnable() {
            @Override public void run() {
                try {
                    List<SonosClient.Item> l = p.spotify.queue(4);
                    app.pochette.tv.core.Journal.i("Sonos", "Spotify queue: " + l.size() + " items");
                    for (SonosClient.Item it : l) {
                        for (SonosClient.Item o : old) if (o.thumb != null && o.artUrl != null && o.artUrl.equals(it.artUrl)) it.thumb = o.thumb;
                    }
                    p.upNext = l;
                    p.poke();
                    // the small covers load in the background: the remote's commands do not wait for them
                    final List<SonosClient.Item> fl = l;
                    p.background(new Runnable() {
                        @Override public void run() {
                            for (SonosClient.Item it : fl) if (it.thumb == null && it.artUrl != null) it.thumb = ImageUtil.download(it.artUrl, 160);
                            p.poke();
                        }
                    });
                } catch (Exception e) {
                    app.pochette.tv.core.Journal.w("Sonos", "Spotify queue: " + e.getMessage());
                }
            }
        });
    }
}
