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
 * The search for the speakers: typed address, last address, mDNS, SSDP, then a scan of the local network,
 * which is spaced out while nothing answers. Tells UPnP from the websocket API (UPnP switched off in the Sonos app).
 * Works on the Poller it belongs to (its state stays there).
 */
final class Discovery {
    private final Poller p;

    Discovery(Poller p) { this.p = p; }

    SonosClient.Topology findTopology() {
        Set<String> candidates = new LinkedHashSet<String>();
        String manual = p.prefs.manualIp().trim();
        if (manual.length() > 0) candidates.add(manual);
        if (p.prefs.lastIp().length() > 0) candidates.add(p.prefs.lastIp());
        SonosClient.Topology t = tryAll(candidates);
        if (t != null) return t;

        p.post(null, T.t("Recherche des enceintes Sonos…"));
        t = tryAll(new LinkedHashSet<String>(SonosMdns.find(p.ctx, 2500)));
        if (t != null) return t;
        t = tryAll(new LinkedHashSet<String>(SonosClient.ssdp(2500)));
        if (t != null) return t;
        // The scan (254 addresses per network) is heavy for a TV box: spaced out while it finds nothing,
        // 8 s, 30 s, 1 min, then every 2 min; back to every time as soon as a speaker answered.
        long now = android.os.SystemClock.elapsedRealtime();
        if (now < nextScanAt) return null;
        t = tryAll(new LinkedHashSet<String>(SonosClient.scanSubnets()));
        if (t != null) { scanMisses = 0; nextScanAt = 0; return t; }
        scanMisses++;
        nextScanAt = now + SCAN_WAIT_MS[Math.min(scanMisses, SCAN_WAIT_MS.length - 1)];
        app.pochette.tv.core.Journal.i("Sonos", "network scan found nothing (" + scanMisses + "): next one in " + (nextScanAt - now) / 1000 + " s");
        return null;
    }

    /** A new search asked for (Settings): the next scan runs at once. */
    void resetScan() { scanMisses = 0; nextScanAt = 0; }

    private static final long[] SCAN_WAIT_MS = {0, 8000, 30000, 60000, 120000};
    private int scanMisses;
    private long nextScanAt;

    SonosClient.Topology tryAll(Set<String> ips) {
        for (String ip : ips) {
            try {
                SonosClient.Topology t = SonosClient.topology(ip);
                p.prefs.lastIp(ip);
                if (p.upnpOff) app.pochette.tv.core.Journal.i("Sonos", "UPnP answers again");
                p.upnpOff = false;
                return t;
            } catch (SonosClient.HttpError e) {
                if (!e.upnpOff()) { app.pochette.tv.core.Journal.w("Sonos", e); continue; }
                try {
                    SonosClient.Topology t = SonosWs.topology(ip);
                    p.prefs.lastIp(ip);
                    if (!p.upnpOff) app.pochette.tv.core.Journal.i("Sonos", "UPnP is switched off: " + t.rooms.size() + " room(s) found over the websocket API");
                    p.upnpOff = true;
                    return t;
                } catch (Exception ex) { app.pochette.tv.core.Journal.w("Sonos", ex); }
            } catch (Exception ignored) { app.pochette.tv.core.Journal.w("Sonos", ignored); }
        }
        return null;
    }
}
