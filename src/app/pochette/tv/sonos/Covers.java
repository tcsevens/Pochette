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
 * Album covers: the large one (with the blurred background and its colours) and the small ones of "up next".
 * Without UPnP they load in the background, from every address the speaker gives, with a public search as a fallback,
 * and the next track's cover is fetched ahead.
 * Works on the Poller it belongs to (its state stays there).
 */
final class Covers {
    private final Poller p;

    Covers(Poller p) { this.p = p; }

    /** Downloads the small cover of an "up next" item in the background (public cover search if needed), then redraws. */
    void thumbLater(final SonosClient.Item it) {
        if (!p.fetchArt) return;
        p.background(new Runnable() {
            @Override public void run() {
                if (it.artUrl != null) it.thumb = ImageUtil.download(it.artUrl, 160);
                if (it.thumb == null) {
                    String u = app.pochette.tv.core.CoverLookup.find(it.artist, it.title, it.album);
                    if (u != null) it.thumb = ImageUtil.download(u, 160);
                    app.pochette.tv.core.Journal.i("Sonos", "Up next cover: " + (it.thumb != null ? "from the public search" : "unavailable") + " (speaker: " + it.artUrl + ")");
                }
                if (it.thumb != null) p.poke();
            }
        });
    }

    /** A cover ready to show: the image and what is drawn from it. */
    static final class Cover {
        String url; Bitmap art, bg; int accent; int[] palette;
    }

    Cover cachedCover(String title, String artist, List<String> urls) {
        synchronized (p.covers) {
            Cover c = p.covers.get(p.coverKey(title, artist));
            if (c != null) return c;
            for (String u : urls) { c = p.covers.get("u:" + u); if (c != null) return c; }
        }
        return null;
    }

    void keepCover(String title, String artist, Cover c) {
        synchronized (p.covers) {
            p.covers.put(p.coverKey(title, artist), c);
            if (c.url != null) p.covers.put("u:" + c.url, c);
        }
    }

    static Cover makeCover(String url, Bitmap a) {
        Cover c = new Cover();
        c.url = url;
        c.art = a;
        c.bg = ImageUtil.blurred(a);
        c.accent = ImageUtil.accent(a);
        c.palette = ImageUtil.palette(a, c.accent);
        return c;
    }

    /** Downloads, in the background, the full cover of the track that comes next. */
    void prefetchCover(final SonosClient.Item it) {
        if (!p.fetchArt || it == null || it.title.length() == 0) return;
        final String k = p.coverKey(it.title, it.artist);
        synchronized (p.covers) { if (p.covers.containsKey(k)) return; }
        if (!p.prefetching.add(k)) return;
        p.background(new Runnable() {
            @Override public void run() {
                try {
                    Bitmap a = null;
                    String used = it.artUrl;
                    if (used != null) a = ImageUtil.download(used, 1200);
                    if (a == null) {
                        used = app.pochette.tv.core.CoverLookup.find(it.artist, it.title, it.album);
                        if (used != null) a = ImageUtil.download(used, 1200);
                    }
                    if (a != null) keepCover(it.title, it.artist, makeCover(used, a));
                    app.pochette.tv.core.Journal.i("Sonos", "next cover fetched ahead: " + (a != null ? "ok" : "none") + " (" + it.title + ")");
                } finally {
                    p.prefetching.remove(k);
                }
            }
        });
    }

    /**
     * Like updateArt, but the download runs in the background: the title changes at once, the cover follows.
     * Tries every address the speaker gave (internet ones first), then the public cover search.
     */
    void updateArtWs(TrackState st) {
        if (!p.fetchArt) return;
        final String key = st.hasMusic() ? st.trackKey() + "\u0001" + st.artUrl : null;
        if (key == null) {
            if (p.artKey != null) {
                p.artKey = null;
                synchronized (p.artLock) { p.artUrl = null; p.art = null; p.bg = null; p.accent = 0xFFEDEDED; p.palette = null; }
            }
            return;
        }
        if (key.equals(p.artKey)) return;
        p.artKey = key;
        final List<String> urls = new ArrayList<String>(p.wsArtUrls);
        Cover ready = cachedCover(st.title, st.artist, urls);
        if (ready != null) {      // fetched ahead while the previous track played
            synchronized (p.artLock) { p.artUrl = ready.url; p.art = ready.art; p.bg = ready.bg; p.accent = ready.accent; p.palette = ready.palette; }
            return;
        }
        synchronized (p.artLock) { p.artUrl = null; p.art = null; p.bg = null; p.accent = 0xFFEDEDED; p.palette = null; }
        final String artist = st.artist, title = st.title, album = st.album;
        final boolean radio = st.isRadio;
        p.background(new Runnable() {
            @Override public void run() {
                if (!key.equals(p.artKey)) return;                  // the song already changed again
                Bitmap a = null;
                String used = null;
                for (String u : urls) {
                    a = ImageUtil.download(u, 1200);
                    if (a != null) { used = u; break; }
                    if (!key.equals(p.artKey)) return;
                }
                if (a == null && !radio && title.length() > 0) {
                    String u = app.pochette.tv.core.CoverLookup.find(artist, title, album);
                    if (u != null) { a = ImageUtil.download(u, 1200); used = u; }
                }
                app.pochette.tv.core.Journal.i("Sonos", "cover (websocket): " + (a != null ? "ok " + used : "none") + " (" + urls.size() + " address(es))");
                if (a == null) return;
                Cover c = makeCover(used, a);
                keepCover(title, artist, c);
                if (!key.equals(p.artKey)) return;
                synchronized (p.artLock) { p.artUrl = c.url; p.art = c.art; p.bg = c.bg; p.accent = c.accent; p.palette = c.palette; }
                p.poke();
            }
        });
    }

    void updateArt(TrackState st) {
        if (!p.fetchArt) return;
        String url = st.hasMusic() ? st.artUrl : null;
        if (url == null) {
            if (p.artUrl != null) { p.artUrl = null; p.art = null; p.bg = null; p.accent = 0xFFEDEDED; p.palette = null; }
            return;
        }
        if (url.equals(p.artUrl)) return;
        Bitmap a = ImageUtil.download(url, 1200);
        p.artUrl = url;
        if (a == null) { p.art = null; p.bg = null; p.accent = 0xFFEDEDED; p.palette = null; return; }
        p.art = a;
        p.bg = ImageUtil.blurred(a);
        p.accent = ImageUtil.accent(a);
        p.palette = ImageUtil.palette(a, p.accent);
    }
}
