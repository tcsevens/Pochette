package app.pochette.tv.sonos;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * TEST APK ONLY (added by test/build-test-apk.sh, never in the Play Store build).
 * "Sonde Sonos": finds the speakers over mDNS, then runs SonosProbe and shows the result. OK = run again, Back = quit.
 * Every line also goes to the app journal (tag "Sonde").
 */
public final class SonosProbeActivity extends Activity {
    private TextView text;
    private ScrollView scroll;
    private volatile boolean running;
    private final StringBuilder all = new StringBuilder();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app.pochette.tv.core.Journal.init(getFilesDir());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(48, 32, 48, 32);
        TextView title = new TextView(this);
        title.setText("Sonde Sonos — OK : relancer · Retour : quitter");
        title.setTextColor(0xFFEDEDED);
        title.setTextSize(20);
        root.addView(title);
        scroll = new ScrollView(this);
        scroll.setFocusable(true);
        text = new TextView(this);
        text.setTextColor(0xFFCCCCCC);
        text.setTextSize(13);
        text.setTypeface(Typeface.MONOSPACE);
        scroll.addView(text);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        scroll.requestFocus();
        start();
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) { start(); return true; }
        return super.onKeyDown(code, e);
    }

    private void start() {
        if (running) return;
        running = true;
        synchronized (all) { all.setLength(0); }
        text.setText("");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    line("Pochette sonde " + app.pochette.tv.core.Journal.appVersion() + " — " + new java.util.Date());
                    List<SonosProbe.Host> hosts = mdns(6000);
                    List<String> verdict = SonosProbe.run(hosts, new SonosProbe.Log() {
                        @Override public void line(String s) { SonosProbeActivity.this.line(s); }
                    });
                    line("");
                    line("==================== RÉSULTAT ====================");
                    for (String v : verdict) line(v);
                    line("Prends l'écran en photo (flèches haut/bas pour faire défiler).");
                } catch (Throwable t) {
                    line("Erreur de la sonde : " + t);
                } finally {
                    running = false;
                }
            }
        }, "pochette-probe").start();
    }

    private void line(final String s) {
        app.pochette.tv.core.Journal.i("Sonde", s);
        synchronized (all) { all.append(s).append('\n'); }
        runOnUiThread(new Runnable() {
            @Override public void run() {
                synchronized (all) { text.setText(all.toString()); }
                scroll.post(new Runnable() { @Override public void run() { scroll.fullScroll(View.FOCUS_DOWN); } });
            }
        });
    }

    // ------------------------------------------------------------------ mDNS with NsdManager

    /** Listens for _sonos._tcp for {@code ms}, then resolves each service one after the other (NsdManager resolves one at a time). */
    private List<SonosProbe.Host> mdns(final long ms) {
        final List<SonosProbe.Host> out = new ArrayList<SonosProbe.Host>();
        final NsdManager nsd = (NsdManager) getSystemService(Context.NSD_SERVICE);
        if (nsd == null) { line("mDNS : NsdManager indisponible sur cette TV"); return out; }
        final List<NsdServiceInfo> found = new ArrayList<NsdServiceInfo>();
        NsdManager.DiscoveryListener dl = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String type, int err) { line("mDNS : échec du démarrage (code " + err + ")"); }
            @Override public void onStopDiscoveryFailed(String type, int err) { }
            @Override public void onDiscoveryStarted(String type) { line("mDNS : écoute de " + type + " pendant " + ms / 1000 + " s…"); }
            @Override public void onDiscoveryStopped(String type) { }
            @Override public void onServiceFound(NsdServiceInfo s) { synchronized (found) { found.add(s); } }
            @Override public void onServiceLost(NsdServiceInfo s) { }
        };
        try {
            nsd.discoverServices("_sonos._tcp", NsdManager.PROTOCOL_DNS_SD, dl);
        } catch (Exception e) {
            line("mDNS : " + e);
            return out;
        }
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        try { nsd.stopServiceDiscovery(dl); } catch (Exception ignored) { /* already stopped */ }

        List<NsdServiceInfo> list;
        synchronized (found) { list = new ArrayList<NsdServiceInfo>(found); }
        for (NsdServiceInfo s : list) {
            final CountDownLatch done = new CountDownLatch(1);
            final NsdServiceInfo[] res = new NsdServiceInfo[1];
            final int[] err = { 0 };
            try {
                nsd.resolveService(s, new NsdManager.ResolveListener() {
                    @Override public void onResolveFailed(NsdServiceInfo si, int code) { err[0] = code; done.countDown(); }
                    @Override public void onServiceResolved(NsdServiceInfo si) { res[0] = si; done.countDown(); }
                });
                done.await(4, TimeUnit.SECONDS);
            } catch (Exception e) {
                line("mDNS : résolution de " + s.getServiceName() + " impossible : " + e);
                continue;
            }
            if (res[0] == null || res[0].getHost() == null) {
                line("mDNS : " + s.getServiceName() + " non résolu" + (err[0] != 0 ? " (code " + err[0] + ")" : " (délai dépassé)"));
                continue;
            }
            SonosProbe.Host h = new SonosProbe.Host();
            h.name = s.getServiceName();
            h.ip = res[0].getHost().getHostAddress();
            h.port = res[0].getPort();
            for (Map.Entry<String, byte[]> a : res[0].getAttributes().entrySet()) {
                String v = a.getValue() == null ? "" : new String(a.getValue(), java.nio.charset.Charset.forName("UTF-8"));
                h.txt.put(a.getKey(), v);
            }
            out.add(h);
        }
        return out;
    }
}
