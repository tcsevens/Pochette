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
            spotifyQueue(st, null);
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

    /**
     * Websocket mode (no UPnP), Spotify linked, a Spotify playlist or album played in order (no shuffle): the next
     * tracks come from the container itself, read once from Spotify. Returns false when this does not apply or does
     * not agree with the speaker (then the caller shows the speaker's single next track).
     */
    boolean linear(TrackState st, final SonosWs.Now n) {
        if (!st.hasMusic() || n.shuffle || p.spotify == null || !p.spotify.enabled()) return false;
        final String cid = n.containerId;
        if (!(cid.startsWith("spotify:playlist:") || cid.startsWith("spotify:album:"))) return false;
        if (cid.equals(p.linFailKey)) return false;
        List<SonosClient.Item> all = cid.equals(p.linKey) ? p.linTracks : null;
        if (all == null) {
            if (!p.linLoading) {
                p.linLoading = true;
                final String art = n.artUrl;
                p.exec(new Runnable() {
                    @Override public void run() {
                        try {
                            List<SonosClient.Item> l = p.spotify.containerTracks(cid, 500);
                            if (cid.startsWith("spotify:album:")) for (SonosClient.Item it : l) if (it.artUrl == null) it.artUrl = art;
                            app.pochette.tv.core.Journal.i("Sonos", "up next from the " + (cid.startsWith("spotify:album:") ? "album" : "playlist") + ": " + l.size() + " tracks read");
                            if (l.isEmpty()) p.linFailKey = cid;
                            else { p.linTracks = l; p.linKey = cid; }
                        } catch (Exception e) {
                            app.pochette.tv.core.Journal.w("Sonos", "up next from the container: " + e.getMessage());
                            p.linFailKey = cid;
                        }
                        p.linLoading = false;
                        p.poke();
                    }
                });
            }
            return false;      // until the list is read: the speaker's next track
        }
        // Where are we in the list? By the track's Spotify id, else by its title and artist.
        String tid = n.objectId;
        int at = tid.lastIndexOf(':');
        String key = at >= 0 ? tid.substring(at + 1) : tid;
        int cur = -1;
        for (int i = 0; i < all.size() && cur < 0; i++) {
            String u = all.get(i).uri;
            if (key.length() > 0 && u != null && u.endsWith(":" + key)) cur = i;
        }
        for (int i = 0; i < all.size() && cur < 0; i++) {
            SonosClient.Item it = all.get(i);
            if (it.title.equalsIgnoreCase(st.title) && (st.artist.length() == 0 || it.artist.toLowerCase().contains(st.artist.toLowerCase()))) cur = i;
        }
        if (cur < 0 || cur + 1 >= all.size()) return false;
        // The speaker must agree on the very next track (a song added by hand, repeat one…): else trust the speaker.
        SonosClient.Item first = all.get(cur + 1);
        if (n.next != null && !n.next.title.equalsIgnoreCase(first.title)) return false;
        List<SonosClient.Item> old = p.upNext;
        List<SonosClient.Item> up = new ArrayList<SonosClient.Item>();
        for (int i = cur + 1; i < all.size() && up.size() < 3; i++) {
            SonosClient.Item src = all.get(i), it = null;
            for (SonosClient.Item o : old) if (o.kind == 5 && o.title.equals(src.title) && o.artist.equals(src.artist)) it = o;
            if (it == null) {
                it = new SonosClient.Item();
                it.title = src.title; it.artist = src.artist; it.album = src.album; it.artUrl = src.artUrl; it.uri = src.uri;
                it.kind = 5;
                if (src.thumb != null) it.thumb = src.thumb;
                else p.coverArt.thumbLater(it);
            }
            it.trackNr = up.size() + 1;      // skips needed to reach it
            up.add(it);
        }
        p.upNext = up;
        return true;
    }

    /**
     * "Up next" while Spotify Connect plays: the queue comes from the Spotify Web API.
     * {@code fallback} = the next track the speaker announced itself (websocket mode), shown when Spotify gives nothing:
     * music started from the Sonos app does not play through Spotify Connect, so its Spotify queue is empty.
     */
    void spotifyQueue(TrackState st, final SonosClient.Item fallback) {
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
                    p.spQueueEmpty = l.isEmpty();
                    if (l.isEmpty()) {
                        // Nothing from Spotify: never blank "up next", keep the speaker's next track (the websocket mode fills it in).
                        if (fallback != null && p.upNext.isEmpty()) {
                            List<SonosClient.Item> one = new ArrayList<SonosClient.Item>();
                            one.add(fallback);
                            p.upNext = one;
                            p.coverArt.thumbLater(fallback);
                        }
                        p.poke();
                        return;
                    }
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
                    p.spQueueEmpty = true;
                    if (fallback != null && p.upNext.isEmpty()) {
                        List<SonosClient.Item> l = new ArrayList<SonosClient.Item>();
                        l.add(fallback);
                        p.upNext = l;
                        p.coverArt.thumbLater(fallback);
                        p.poke();
                    }
                }
            }
        });
    }
}
