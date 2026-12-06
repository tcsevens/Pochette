package app.pochette.tv.sonos;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Finds the speakers by their mDNS announce (_sonos._tcp), as the Sonos app does.
 * Unlike SSDP, this keeps working when "UPnP" is switched off in the Sonos app.
 */
public final class SonosMdns {
    private SonosMdns() {}

    /** IPv4 addresses of the speakers that announced themselves within {@code listenMs}. Blocking: call it off the main thread. */
    public static List<String> find(Context ctx, final long listenMs) {
        Set<String> out = new LinkedHashSet<String>();
        final NsdManager nsd = ctx == null ? null : (NsdManager) ctx.getApplicationContext().getSystemService(Context.NSD_SERVICE);
        if (nsd == null) return new ArrayList<String>(out);
        final List<NsdServiceInfo> found = new ArrayList<NsdServiceInfo>();
        NsdManager.DiscoveryListener dl = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String type, int err) { app.pochette.tv.core.Journal.w("Sonos", "mDNS: start failed " + err); }
            @Override public void onStopDiscoveryFailed(String type, int err) { }
            @Override public void onDiscoveryStarted(String type) { }
            @Override public void onDiscoveryStopped(String type) { }
            @Override public void onServiceFound(NsdServiceInfo s) { synchronized (found) { found.add(s); } }
            @Override public void onServiceLost(NsdServiceInfo s) { }
        };
        try {
            nsd.discoverServices("_sonos._tcp", NsdManager.PROTOCOL_DNS_SD, dl);
        } catch (Exception e) {
            app.pochette.tv.core.Journal.w("Sonos", "mDNS: " + e.getMessage());
            return new ArrayList<String>(out);
        }
        SystemClock.sleep(listenMs);
        try { nsd.stopServiceDiscovery(dl); } catch (Exception ignored) { /* already stopped */ }

        List<NsdServiceInfo> list;
        synchronized (found) { list = new ArrayList<NsdServiceInfo>(found); }
        long deadline = SystemClock.elapsedRealtime() + 5000;
        // NsdManager resolves one service at a time: one after the other, within a global time limit.
        for (NsdServiceInfo s : list) {
            long left = deadline - SystemClock.elapsedRealtime();
            if (left <= 0) break;
            final CountDownLatch done = new CountDownLatch(1);
            final NsdServiceInfo[] res = new NsdServiceInfo[1];
            try {
                nsd.resolveService(s, new NsdManager.ResolveListener() {
                    @Override public void onResolveFailed(NsdServiceInfo si, int code) { done.countDown(); }
                    @Override public void onServiceResolved(NsdServiceInfo si) { res[0] = si; done.countDown(); }
                });
                done.await(Math.min(left, 2000), TimeUnit.MILLISECONDS);
            } catch (Exception e) {
                app.pochette.tv.core.Journal.w("Sonos", "mDNS resolve: " + e.getMessage());
                continue;
            }
            if (res[0] == null || res[0].getHost() == null) continue;
            String ip = res[0].getHost().getHostAddress();
            if (SonosWs.isLan(ip)) out.add(ip);
        }
        app.pochette.tv.core.Journal.i("Sonos", "mDNS: " + list.size() + " announce(s), " + out.size() + " address(es)");
        return new ArrayList<String>(out);
    }
}
