package app.pochette.tv;

import app.pochette.tv.core.Prefs;
import app.pochette.tv.core.T;
import app.pochette.tv.core.TrackState;
import app.pochette.tv.party.GameView;
import app.pochette.tv.party.PartyView;
import app.pochette.tv.menu.AmbianceMenu;
import app.pochette.tv.menu.FavMenu;
import app.pochette.tv.menu.GamesMenu;
import app.pochette.tv.menu.MenuEnv;
import app.pochette.tv.menu.RoomsMenu;
import app.pochette.tv.menu.SettingsMenu;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.SonosClient;
import app.pochette.tv.theme.ThemePreview;
import app.pochette.tv.theme.Themes;
import app.pochette.tv.ui.GuideView;
import app.pochette.tv.ui.WifiBigView;
import app.pochette.tv.ui.InfoView;
import app.pochette.tv.ui.MenuOverlay;
import app.pochette.tv.ui.NowPlayingView;
import app.pochette.tv.ui.ShareView;
import app.pochette.tv.ui.VideoBg;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements Poller.Listener, MenuOverlay.Host, MenuEnv {
    static volatile boolean visible;

    private NowPlayingView view;
    private GameView gameView;
    private InfoView infoView;
    private MenuOverlay menu;
    private Poller poller;
    private Prefs prefs;
    private Poller.Snapshot last;
    private long seekTarget = -1;
    private int heldDir;
    private boolean heldSeeking, soundsWarned;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        T.set(prefs.lang());
        view = new NowPlayingView(this);
        view.setMode(prefs.mode());
        view.setLyricsMode(prefs.lyricsMode());
        view.setKaraokeColor(prefs.karaokeColor());
        view.setVinylStyle(prefs.vinylStyle());
        view.setNoLyricsStyle(prefs.noLyricsStyle());
        view.setClockEnabled(prefs.showClock());
        view.setBurnIn(prefs.burnIn());
        menu = new MenuOverlay(this, this);
        menu.setTransparency(prefs.menuTransparency());
        menu.setAutoHide(prefs.stripSec());
        menu.setStripTransparency(prefs.stripTransparency());
        view.setLyricsOffset(prefs.lyricsOffset());
        app.pochette.tv.core.Journal.init(getFilesDir());
        try { app.pochette.tv.core.Journal.setVersion(getPackageManager().getPackageInfo(getPackageName(), 0).versionName); } catch (Exception ignored) {}
        app.pochette.tv.core.History.init(getFilesDir());
        app.pochette.tv.core.Journal.i("App", "démarrage v" + ver() + " Android " + android.os.Build.VERSION.RELEASE + " " + android.os.Build.MODEL);
        Themes.probe(this);
        ThemePreview.init(this, new Runnable() { @Override public void run() { runOnUiThread(new Runnable() { @Override public void run() { view.invalidate(); menu.invalidate(); } }); } });
        view.setWeatherCard(prefs.weatherCard(), app.pochette.tv.core.Weather.fahrenheit(prefs));
        if (prefs.theme() == app.pochette.tv.core.Ambiance.T_WEATHER) {      // the weather mode stays until it is switched off
            view.setTheme(prefs.theme(), "");
        } else if (prefs.theme() != 0 && System.currentTimeMillis() - prefs.themeAt() < 12 * 3600 * 1000L) {
            view.setTheme(prefs.theme(), prefs.themeName());
        } else if (prefs.theme() != 0) {
            prefs.theme(0, "");     // an ambiance screen does not stay forever
        }
        FrameLayout root = new FrameLayout(this);
        root.setSoundEffectsEnabled(false);
        videoBg = new VideoBg(this);
        root.addView(videoBg.view(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        view.setVideoHost(new NowPlayingView.VideoHost() {
            @Override public void video(String res) { videoBg.set(res); }
            @Override public void drift(boolean on) { videoBg.setDrift(on); }
        });
        root.addView(view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        dimView = new app.pochette.tv.ui.DimView(this);          // low brightness: over the music screen, under the menus
        dimView.setLevel(prefs.dim());
        root.addView(dimView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        remoteView = new app.pochette.tv.ui.RemoteView(this);    // remote mode: held-OK ring, badge, volume of all rooms
        app.pochette.tv.ui.RemoteView.Cover barCover = new app.pochette.tv.ui.RemoteView.Cover() {
            @Override public boolean covered() { return menu != null && (menu.isOpen() || menu.stripUp()); }
        };
        remoteView.setCover(barCover);
        view.setQueueCover(barCover, new app.pochette.tv.ui.RemoteView.Cover() {
            @Override public boolean covered() { return menu != null && menu.stripStays(); }
        });
        root.addView(remoteView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(menu, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        gameView = new GameView(this);
        root.addView(gameView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        shareView = new ShareView(this);
        root.addView(shareView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        partyView = new PartyView(this);
        partyView.setVolume(new PartyView.Volume() {                 // ▲ ▼ in the party games: volume of the playing group
            @Override public void step(int d) { if (poller != null) poller.volumeStep(d); }
            @Override public int get() { return poller != null ? poller.volume() : -1; }
        });
        partyView.setHost(new PartyView.Host() { @Override public void partyClosed() { backEaten = true; } });
        root.addView(partyView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        consiglieriView = new app.pochette.tv.party.ConsiglieriView(this);
        consiglieriView.setHost(new app.pochette.tv.party.ConsiglieriView.Host() {
            @Override public void consiglieriClosed() {
                backEaten = true;
                games.reopenInfiltrators(consiglieriView.themeId());   // after a game: back on its folder, not the wallpaper
            }
            @Override public void consiglieriDealt() { games.consiglieriMusic(); }
            @Override public void consiglieriVolume(int delta) { if (poller != null) poller.volumeStep(delta); }
            @Override public int consiglieriVolume() { return poller != null ? poller.volume() : -1; }
            @Override public void consiglieriSound(String url, Runnable fallback) {
                final Runnable onTv = fallback;
                if (poller != null) poller.clip(url, new Runnable() { @Override public void run() { new Thread(onTv, "consiglieri-beep").start(); } }, prefs.gameRooms());
                else new Thread(fallback, "consiglieri-beep").start();
            }
        });
        root.addView(consiglieriView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        infoView = new InfoView(this);
        root.addView(infoView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        infoView.setQueuer(new InfoView.Queuer() {          // OK on a song of the history: find it again, play it next
            @Override public boolean ready() { return queueAvailable(); }
            @Override public void queue(final String title, final String artist, final InfoView.Done done) {
                final Poller p = poller;
                new Thread(new Runnable() { @Override public void run() {
                    boolean ok = false;
                    try {
                        app.pochette.tv.sonos.MusicServices.Song g = p.services.find(title, artist);
                        if (g != null) { p.enqueue(g); ok = true; }
                    } catch (Exception e) { app.pochette.tv.core.Journal.w("Historique", "mise à suivre impossible : " + e); }
                    done.result(ok);
                } }, "history-queue").start();
            }
        });
        wifiBig = new WifiBigView(this);
        guideView = new GuideView(this);
        guideView.setHost(new GuideView.Host() {
            @Override public void guideClosed() { backEaten = true; guideClosedAt = android.os.SystemClock.uptimeMillis(); menu.invalidate(); view.invalidate(); showSoundsWarn(); }
            @Override public boolean wifiMissing() { return prefs.wifiSsid().length() == 0; }
            @Override public boolean setupWifi() { if (settings != null) settings.startWifiSetup(); return backToGuide(); }
            @Override public boolean setupServices() { if (settings != null) settings.startServicesSetup(); return backToGuide(); }
            @Override public boolean youtube() { return poller != null && poller.services.youtubeSeen(); }
            @Override public boolean servicesReady() { return poller != null && (!poller.services.withLists().isEmpty() || poller.services.hasLibrary()); }
            @Override public void connectServices() { addService(); }
            @Override public void showPlaylists() { fav.stay(); menu.showPlaylists(); }
            /** The set-up screen is there: the guide goes on when it closes. */
            private boolean backToGuide() {
                if (shareView == null || !shareView.active()) return false;
                shareView.whenClosed(new Runnable() { @Override public void run() { guideView.resume(); } });
                return true;
            }
        });
        root.addView(guideView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(wifiBig, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        birthdayView = new app.pochette.tv.ui.BirthdayView(this);        // a birthday ambiance: above the menus and games
        root.addView(birthdayView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        // New Year's Eve countdown, above everything (it draws nothing the rest of the year)
        root.addView(new app.pochette.tv.ui.NewYearView(this, prefs), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        amb = new AmbianceMenu(this);
        fav = new FavMenu(this);
        games = new GamesMenu(this, gameView, partyView, shareView);
        games.setConsiglieri(consiglieriView);
        games.setGuide(guideView);
        roomsMenu = new RoomsMenu(this);
        settings = new SettingsMenu(this, shareView, guideView);
        view.setShortcuts(amb.list());
        setContentView(root);
        hideSystemUi();
        dropOldWatchChannel();
        if (!prefs.guideSeen()) {
            prefs.guideSeen(true);
            prefs.plOnly(true);
            prefs.newsSeen(GuideView.NEWS_NUMBER);                  // the guide tells everything
            guideView.open();
        } else if (prefs.newsSeen() < GuideView.NEWS_NUMBER) {
            prefs.newsSeen(GuideView.NEWS_NUMBER);
            prefs.plSeen(true);                                     // the same news as the page of Playlists
            guideView.openNews();
        } else if (!prefs.hintShown()) {
            view.showToast(T.t("Appuie sur OK ou sur une flèche pour afficher le menu"), 8000);
            prefs.hintShown(true);
        }
    }

    private void hideSystemUi() {
        view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override protected void onStart() {
        super.onStart();
        resumeChecked = false;
        visible = true;
        bgHandler.removeCallbacks(bgStop);
        bgHandler.removeCallbacks(bgBeat);
        long since = prefs.getLong("bg_since", 0), beat = prefs.getLong("bg_beat", 0);
        if (since > 0) {                                       // the shared queue was kept running while Pochette was away
            long now = System.currentTimeMillis();
            if (poller == null && bgStopped == 0)               // the process was closed by Android before the hour
                app.pochette.tv.core.Journal.i("Queue", "background: Android closed Pochette after about " + Math.max(0, (beat - since) / 60000) + " min");
            else app.pochette.tv.core.Journal.i("Queue", "background: back after " + (now - since) / 60000 + " min" + (bgStopped > 0 ? " (stopped at 1 h)" : ", still running"));
            prefs.putLong("bg_since", 0);
        }
        bgStopped = 0;
        if (poller != null) { poller.setInterval(1000); }      // still running in the background: reuse it
        else { poller = new Poller(this, prefs, 1000, this); poller.start(); }
        games.keepQueue();
        queueQrChanged();
        if (consiglieriView != null) consiglieriView.wake();   // back from HOME: the phones find the table again
        weatherRefresh(false);
    }

    // ---- weather mode: refreshed at the chosen period while the screen is on
    private final android.os.Handler wxHandler = new android.os.Handler();
    private final Runnable wxTick = new Runnable() {
        @Override public void run() {
            if (visible && wxWanted()) {
                app.pochette.tv.core.Weather.refresh(prefs, new Runnable() { @Override public void run() { runOnUiThread(new Runnable() { @Override public void run() { view.weatherChanged(); } }); } });
            }
            wxHandler.postDelayed(this, app.pochette.tv.core.Weather.REFRESH_MIN[prefs.weatherRefresh()] * 60000L);
        }
    };

    // ---- kitchen timer: rings once when the time is up, music comes back on its own
    private final Runnable ktTick = new Runnable() {
        @Override public void run() {
            if (app.pochette.tv.core.KitchenTimer.expired()) {
                if (poller != null) poller.chime(new Runnable() { @Override public void run() { app.pochette.tv.core.Chime.play(); } });
                else app.pochette.tv.core.Chime.play();
                view.invalidate();
            }
            if (app.pochette.tv.core.KitchenTimer.running()) wxHandler.postDelayed(this, 500);
            else view.invalidate();
        }
    };
    @Override public int timerMin() { return prefs.timerMin(); }
    @Override public void timerMin(int minutes) { prefs.timerMin(minutes); }
    @Override public void timerStart(long ms) {
        app.pochette.tv.core.KitchenTimer.start(ms);
        wxHandler.removeCallbacks(ktTick);
        wxHandler.postDelayed(ktTick, 500);
        view.invalidate();
    }
    @Override public void timerCancel() {
        app.pochette.tv.core.KitchenTimer.cancel();
        wxHandler.removeCallbacks(ktTick);
        view.invalidate();
    }

    // ---- demo of the weather backgrounds
    private int wxDemoStep = -1, wxDemoPrevTheme;
    private final Runnable wxDemoTick = new Runnable() {
        @Override public void run() {
            if (wxDemoStep < 0) return;
            if (wxDemoStep >= app.pochette.tv.core.Weather.DEMO_STEPS) { weatherDemo(false); return; }
            app.pochette.tv.core.Weather.demoStep(wxDemoStep++);
            app.pochette.tv.core.Weather.Data d = app.pochette.tv.core.Weather.data();
            view.weatherChanged();
            view.showToast(T.t("Démo") + " : " + T.t(app.pochette.tv.core.Weather.COND_NAMES[d.cond]) + (d.cond == app.pochette.tv.core.Weather.SNOW || d.cond == app.pochette.tv.core.Weather.STORM ? "" : " · " + T.t(d.day ? "jour" : "nuit")), 2500);
            wxHandler.postDelayed(this, 6000);
        }
    };

    @Override public void weatherDemo(boolean on) {
        wxHandler.removeCallbacks(wxDemoTick);
        if (on) {
            wxDemoPrevTheme = view.getTheme();
            wxDemoStep = 0;
            view.setTheme(app.pochette.tv.core.Ambiance.T_WEATHER, "");
            menu.hide();
            wxHandler.post(wxDemoTick);
        } else {
            wxDemoStep = -1;
            app.pochette.tv.core.Weather.demoStep(-1);
            view.setTheme(wxDemoPrevTheme, prefs.themeName());
            view.weatherChanged();
            menu.refresh();
        }
    }

    private boolean wxWanted() { return view.getTheme() == app.pochette.tv.core.Ambiance.T_WEATHER || prefs.weatherCard(); }

    /** Refreshes now and restarts the timer; menuAfter redraws the menu when the answer is in. */
    @Override public void weatherRefresh(final boolean menuAfter) {
        wxHandler.removeCallbacks(wxTick);
        view.setWeatherCard(prefs.weatherCard(), app.pochette.tv.core.Weather.fahrenheit(prefs));
        if (visible && wxWanted()) {
            app.pochette.tv.core.Weather.refresh(prefs, new Runnable() {
                @Override public void run() { runOnUiThread(new Runnable() { @Override public void run() { view.weatherChanged(); if (menuAfter) menu.refresh(); } }); }
            });
        } else view.weatherChanged();
        wxHandler.postDelayed(wxTick, app.pochette.tv.core.Weather.REFRESH_MIN[prefs.weatherRefresh()] * 60000L);
    }

    @Override protected void onStop() {
        super.onStop();
        visible = false;
        remoteOff();                                           // the remote mode ends when Pochette is left
        wxHandler.removeCallbacks(wxTick);
        // The shared queue stays reachable for an hour after Pochette is left, so guests can come and go.
        boolean keep = games.queueRunning() && queueReady() && !isFinishing();
        games.shutdown(keep);
        if (infoView != null && infoView.active()) infoView.close();
        if (partyView != null && partyView.active()) partyView.close();
        if (consiglieriView != null && consiglieriView.active()) {
            consiglieriView.pause();                           // saved, port freed; the game stays on screen
            prefs.setGameInt("cport", consiglieriView.port());
        }
        settings.shutdown();
        if (keep && poller != null) {
            poller.setInterval(5000);                          // slower: only the queue needs it now
            long now = System.currentTimeMillis();
            prefs.putLong("bg_since", now); prefs.putLong("bg_beat", now);
            bgHandler.postDelayed(bgStop, BG_KEEP_MS);
            bgHandler.postDelayed(bgBeat, 60000);
            app.pochette.tv.core.Journal.i("Queue", "Pochette left: the shared queue stays up for 1 h");
        } else {
            if (poller != null) poller.stop();
            poller = null;
        }
        menu.hide();
    }

    private static final long BG_KEEP_MS = 3600000L;
    private long bgStopped;
    private final android.os.Handler bgHandler = new android.os.Handler();
    /** The hour is over: the queue page and the speakers link stop. */
    private final Runnable bgStop = new Runnable() {
        @Override public void run() {
            if (visible) return;
            bgHandler.removeCallbacks(bgBeat);
            games.stopQueue();
            if (poller != null) poller.stop();
            poller = null;
            bgStopped = System.currentTimeMillis();
            app.pochette.tv.core.Journal.i("Queue", "background hour over: shared queue stopped");
        }
    };
    /** Every minute in the background: tells the next launch how long the process lived. */
    private final Runnable bgBeat = new Runnable() {
        @Override public void run() {
            if (visible) return;
            prefs.putLong("bg_beat", System.currentTimeMillis());
            bgHandler.postDelayed(this, 60000);
        }
    };

    @Override protected void onPause() {
        super.onPause();
        videoBg.pause();
    }

    @Override protected void onResume() {
        super.onResume();
        videoBg.resume();
        // Shown at the first three launches only (a launch counts when the sounds were on); the menu row explains it any time.
        int warned = prefs.gameInt("soundwarn", 0);
        if (!soundsWarned && warned < 3 && settings.systemSoundsOn()) {
            soundsWarned = true;
            prefs.setGameInt("soundwarn", warned + 1);
            soundsWarnText = SettingsMenu.soundsName() + T.t(" : activé") + "  (" + T.t("avertissement ") + (warned + 1) + T.t(" sur ") + "3)";
            showSoundsWarn();                     // waits for the guide (and a Wi-Fi setup opened from it) to close
        }
        menu.refresh();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    private boolean resumeChecked;

    private boolean lastQueueOk = true, upnpWarnDone, okEaten;

    @Override public void onSnapshot(Poller.Snapshot s) {
        last = s;
        if (roomsMenu != null) roomsMenu.update();
        if (poller != null) {
            boolean qok = queueAvailable();          // UPnP or Spotify Connect changed: the queue's QR follows
            if (qok != lastQueueOk) { lastQueueOk = qok; queueQrChanged(); menu.refresh(); }
            wifiBig.note(poller.queueNote());
            if (guideView != null && guideView.active()) guideView.invalidate();      // its page of the services follows what is found
            if (!poller.upnpOff() && s.state != null) prefs.upnpWarnCount(0);     // on again: warn anew if it goes off later
            if (poller.upnpOff() && !upnpWarnDone && prefs.upnpWarnCount() < 2) {   // twice, at two starts
                upnpWarnDone = true;
                prefs.upnpWarnCount(prefs.upnpWarnCount() + 1);
                showUpnpWarning();
            }
        }
        if (!resumeChecked && s.state != null) {
            resumeChecked = true;
            boolean playing = s.state.hasMusic() && s.state.isPlaying();
            if (prefs.resumeOnOpen() && !playing) resume();
        }
        String tk = s.state != null && s.state.hasMusic() ? s.state.trackKey() : "";
        // "already played": a song counts once it has played 20 s (skipped songs are not kept)
        if (s.state != null && s.state.hasMusic() && s.state.isPlaying() && !s.state.isTv && !s.state.isLineIn) {
            long now = android.os.SystemClock.uptimeMillis();
            if (!tk.equals(histKey)) { histKey = tk; histSince = now; histSaved = false; }
            else if (!histSaved && now - histSince > 20000) {
                histSaved = true;
                app.pochette.tv.core.History.add(s.state.title, s.state.artist, s.state.roomName);
            }
        }
        boolean playingNow = s.state != null && s.state.hasMusic() && s.state.isPlaying();
        if (playingNow && !wasPlaying) musicStarted();      // music started, from Pochette or elsewhere: the remote mode may follow
        wasPlaying = playingNow;
        lastTrackKey = tk;   // the controls strip no longer pops up by itself when the track changes
        games.onSnapshot(s);
        view.setSnapshot(s);
        menu.invalidate();
        if (view.isShowingMusic()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    // ================================================================ remote control

    private String lastTrackKey = "";
    private String histKey = "";
    private long histSince;
    private boolean histSaved;

    private String ver() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }

    @Override public boolean stripOn() { return view.isShowingMusic() && !view.isSleeping(); }   // dark screen: the bar steps aside too

    @Override public int volume() { return poller == null ? -1 : poller.volume(); }
    @Override public boolean muted() { return poller != null && poller.muted(); }
    @Override public void volumeStep(int dir, int repeat) {
        if (poller == null) return;
        poller.volumeStep(dir * (repeat < 12 ? 2 : 4));
        menu.invalidate();
    }

    @Override public String[] roomNames() {
        if (poller == null) return new String[0];
        List<SonosClient.Room> r = poller.groupRooms();
        String[] n = new String[r.size()];
        for (int i = 0; i < n.length; i++) n[i] = r.get(i).name;
        return n;
    }
    @Override public int[] roomVolumes() { return poller == null ? new int[0] : poller.roomVolumes(); }
    @Override public void roomVolumeSet(int idx, int vol) { if (poller != null) { poller.setRoomVolume(idx, vol); menu.invalidate(); } }
    @Override public void roomVolumesLoad() {
        if (poller != null) poller.loadRoomVolumes(new Runnable() { @Override public void run() { menu.postInvalidate(); } });
    }

    @Override public String roomsLabel() {
        TrackState st = view.state();
        return st == null || st.roomsLabel == null ? "" : st.roomsLabel;
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (birthdayView != null && birthdayView.showing() && code == KeyEvent.KEYCODE_BACK) {   // Back ends the birthday early
            birthdayView.hide();
            backEaten = true;
            return true;
        }
        if (consiglieriView != null && consiglieriView.active()) {      // the game owns the remote, even over a dimmed screen
            view.touch();
            if (e.getRepeatCount() == 0 || ((code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) && e.getRepeatCount() % 2 == 0)) {
                consiglieriView.handleKey(code);
                if (code == KeyEvent.KEYCODE_BACK) backEaten = true;
            }
            return true;
        }
        if (view.isSleeping() || view.isCalm()) { view.touch(); menu.invalidate(); return true; }   // the first key only wakes the screen or leaves the calm ambiance view
        view.touch();
        if (wifiBig != null && wifiBig.active()) {                    // the big Wi-Fi QR code: OK or Back hides it
            if (e.getRepeatCount() == 0 && (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BACK)) {
                wifiBig.close();
                if (code == KeyEvent.KEYCODE_BACK) backEaten = true;
                wifiClosedAt = android.os.SystemClock.uptimeMillis();
            }
            return true;
        }
        if (guideView != null && guideView.active()) {
            if (e.getRepeatCount() == 0) guideView.handleKey(code);
            return true;
        }
        if (shareView != null && shareView.active()) {
            if (e.getRepeatCount() == 0) { shareView.handleKey(code); if (code == KeyEvent.KEYCODE_BACK) backEaten = true; }
            if (!shareView.active()) showSoundsWarn();
            return true;
        }
        if (partyView != null && partyView.active()) {
            if (e.getRepeatCount() == 0 || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || ((code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) && e.getRepeatCount() % 2 == 0)) partyView.handleKey(code);
            return true;
        }
        if (infoView != null && infoView.active()) {
            if (e.getRepeatCount() == 0 || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) infoView.handleKey(code);
            return true;
        }
        if (games.gameActive()) {
            if (e.getRepeatCount() == 0 || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || ((code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) && e.getRepeatCount() % 2 == 0)) games.gameKey(code);
            return true;
        }
        if (remoteKeyDown(code, e)) return true;
        boolean stripWasUp = menu.stripUp();
        // A first ◀ press may turn into the shortcut to the left menu: don't flash the bottom bar before we know (a hold wakes it as soon as it repeats).
        boolean quietLeft = code == KeyEvent.KEYCODE_DPAD_LEFT && e.getRepeatCount() == 0 && !menu.isOpen() && !stripWasUp && view.isShowingMusic();
        if (!quietLeft) menu.wake();
        // Media keys always act directly.
        switch (code) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (e.getRepeatCount() == 0) transport(1);
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (e.getRepeatCount() == 0) resume();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (e.getRepeatCount() == 0 && poller != null) { poller.playPause(true); view.flash("pause"); }
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (e.getRepeatCount() == 0) transport(2);
                return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (e.getRepeatCount() == 0) transport(0);
                return true;
        }
        boolean okKey = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (okKey && e.getRepeatCount() == 0 && view.noticeOk()) { okEaten = true; return true; }   // a notice closed by two OK presses
        if (e.getRepeatCount() == 0 && code != KeyEvent.KEYCODE_BACK) view.hideNotice();
        else if (code == KeyEvent.KEYCODE_BACK && e.getRepeatCount() == 0 && view.hideNotice()) { backEaten = true; return true; }
        if (code == KeyEvent.KEYCODE_BACK && stripWasUp && !menu.isOpen()) {   // first Back only hides the bottom bar
            if (e.getRepeatCount() == 0) { menu.dismissStrip(); backEaten = true; }
            return true;
        }
        if (view.homeOn() && !menu.isOpen()) {
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                    || ((code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) && !view.idleActive())) {
                if (e.getRepeatCount() == 0) view.setHome(false);   // back to the music
                return true;
            }
        } else if (code == KeyEvent.KEYCODE_BACK && e.getRepeatCount() == 0 && !menu.isOpen() && view.isShowingMusic() && view.hasShortcuts()) {
            view.setHome(true);   // Back on the music = the ambiance home; a second Back leaves the app
            backEaten = true;
            return true;
        }
        if (!menu.isOpen() && view.isIdle() && view.hasShortcuts()) {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                int d = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                if (e.getRepeatCount() == 0) {
                    if (view.idleAtEdge(d)) { view.idleClear(); menu.showRail(); }   // ◀ from the first tile: past the left edge, the left menu opens
                    else view.idleMove(d);
                }
                return true;
            }
            if ((code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) && view.idleActive()) {
                if (e.getRepeatCount() == 0) amb.launch(view.idleSelected());
                return true;
            }
        }
        if (!menu.isOpen()) {
            // Menu closed: ▲ ▼ change the display style, ◀ ▶ held = rewind / fast-forward, short ▶ = show controls, short ◀ = open the left menu.
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (e.getRepeatCount() == 0) {
                    int n = view.modeCount();
                    int[] ids = view.visibleModes();
                    view.setMode(ids[(view.modePosition() + (code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : n - 1)) % n]);
                    prefs.mode(view.getMode());
                    view.showToast(T.t("Affichage : ") + T.t(NowPlayingView.MODE_NAMES[view.getMode()]));
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                int dir = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                if (e.getRepeatCount() == 0) { heldDir = dir; heldSeeking = false; }
                else if (heldDir == dir && view.isShowingMusic()) { heldSeeking = true; seekStep(dir, e.getRepeatCount()); }
                return true;
            }
        }
        boolean wasOpen = menu.isOpen();
        if (menu.onKey(code, e)) {
            if (code == KeyEvent.KEYCODE_BACK && wasOpen) backEaten = true;   // this press only closed the menu: its key-up must not quit
            return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (remoteKeyUp(code)) return true;
        if (consiglieriView != null && consiglieriView.active()) return true;
        if (wifiBig != null && (wifiBig.active() || android.os.SystemClock.uptimeMillis() - wifiClosedAt < 500)) return true;
        if (infoView != null && infoView.active()) return true;
        if (games.gameActive()) return true;
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (heldDir != 0) {
                if (heldSeeking) seekCommit(); else if (heldDir < 0) menu.showRail(); else menu.show(false);   // short ◀ = shortcut to the left menu, short ▶ = the controls
                heldDir = 0;
                heldSeeking = false;
                return true;
            }
            if (menu.onKeyUp(code)) return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (okEaten) { okEaten = false; return true; }
            if (menu.onKeyUp(code)) return true;
        }
        if (guideView != null && guideView.active()) return true;
        if (android.os.SystemClock.uptimeMillis() - guideClosedAt < 500) return true;   // the key that closed the guide must not act again
        if (partyView != null && partyView.active()) return true;
        if (shareView != null && shareView.active()) return true;
        if (code == KeyEvent.KEYCODE_BACK && (backEaten || (!e.isCanceled() && menu.isOpen()))) { backEaten = false; return true; }
        return super.onKeyUp(code, e);
    }

    @Override public void insets(float left, float right, float bottom) {
        // The music stays where it is when the menu opens (the menu is drawn over it, semi-transparent).
        // The bottom panel has its own progress bar, so the one under the title steps aside.
        view.setHideProgress(bottom > 0);
        view.setInsets(0, 0, bottom);
    }

    // ================================================================ queue

    @Override public List<SonosClient.Item> upNext() {
        if (last == null || !view.isShowingMusic()) return new ArrayList<SonosClient.Item>();
        int max = prefs.upNextMax();             // Affichage > Titres à suivre
        List<SonosClient.Item> q = last.upNext;
        return q.size() <= max ? q : new ArrayList<SonosClient.Item>(q.subList(0, max));
    }

    @Override public void queueJump(int index) {
        List<SonosClient.Item> q = upNext();
        if (poller == null || index < 0 || index >= q.size()) return;
        if (q.get(index).kind == 5) poller.skip(Math.max(1, q.get(index).trackNr));
        else poller.jumpTo(q.get(index).trackNr);
    }

    // ================================================================ menu sections

    private VideoBg videoBg;
    private PartyView partyView;
    private app.pochette.tv.party.ConsiglieriView consiglieriView;
    private ShareView shareView;
    private GuideView guideView;
    private String soundsWarnText;        // the sounds warning, waiting for the guide to close

    /** Shows the waiting sounds warning once nothing covers the screen (guide, Wi-Fi setup…): its 15 s start then. */
    /** The UPnP warning (45 s, two OK presses close it). Also from Settings > Speakers > check. */
    @Override public void showUpnpWarning() {
        view.post(new Runnable() {
            @Override public void run() {
                view.showNotice(T.t("L'UPnP est désactivé sur tes enceintes"), T.t(UPNP_WARN), 45000, true, 2);
            }
        });
    }
    public static final String UPNP_WARN = "Pochette fonctionne, mais certaines fonctions sont limitées.\n"
            + "La Jam Party est indisponible : tes invités ne peuvent pas ajouter de chansons.\n"
            + "Par ailleurs, en lecture aléatoire, « À suivre » n'affiche qu'un seul titre.\n\n"
            + "Pour tout retrouver, active l'UPnP dans l'app Sonos :\n"
            + "1. Touche ton profil, en haut à droite.\n"
            + "2. Ouvre « Confidentialité et sécurité ».\n"
            + "3. Active « UPnP ».\n\n"
            + "Appuie deux fois sur OK pour fermer · Pour vérifier plus tard : Réglages › Enceintes › Vérifier l'accès aux enceintes";

    private void showSoundsWarn() {
        if (soundsWarnText == null) return;
        view.post(new Runnable() {
            @Override public void run() {
                if (soundsWarnText == null) return;
                if ((guideView != null && guideView.active()) || (shareView != null && shareView.active())) return;   // tried again when it closes
                view.showNotice(soundsWarnText, settings.soundsHelp(), 15000, true);
                soundsWarnText = null;
            }
        });
    }
    private WifiBigView wifiBig;
    private long wifiClosedAt;
    private long guideClosedAt;
    private AmbianceMenu amb;
    private FavMenu fav;
    private GamesMenu games;
    private RoomsMenu roomsMenu;
    private SettingsMenu settings;
    /** Set when a Back press only closed something: its key-up must not quit the app. */
    private boolean backEaten;

    @Override public boolean ambRows() { return amb.editing(); }
    @Override public boolean ambReorder() { return amb.reordering(); }
    @Override public boolean ambGrabbed() { return amb.grabbed(); }
    @Override public void ambGrab() { amb.grab(); }
    @Override public int ambMove(int from, int to) { return amb.move(from, to); }
    @Override public void ambReorderBack() { amb.reorderBack(); }
    @Override public List<MenuOverlay.Card> cards() { return amb.cards(); }
    @Override public void cardLaunch(int index) { amb.cardLaunch(index); }
    @Override public void cardEdit(int index) { amb.cardEdit(index); }
    @Override public boolean coverGrid() { return fav.covers(); }
    @Override public boolean ambCovers() { return amb.covers(); }
    @Override public boolean gameCovers() { return games.covers(); }
    @Override public boolean gameGrid() { return games.grid(); }
    @Override public String gameTitle() { return games.title(); }
    @Override public List<MenuOverlay.Card> gameCards() { return games.cards(); }
    @Override public void gamePick(int index) { games.pick(index); }
    @Override public String gameGridTitle() { return games.gridTitle(); }
    @Override public String gameGridSub() { return games.gridSub(); }
    @Override public String[] wifiInMenu() { return prefs.wifiShow() == 1 && prefs.wifiPayload().length() > 0 ? new String[]{prefs.wifiPayload(), prefs.wifiSsid()} : null; }
    @Override public void showWifi() {
        String q = queueAvailable() ? games.queueUrl() : "";           // the shared queue's code beside the Wi-Fi
        if (q.length() > 0) wifiBig.openQueue(q, prefs.wifiPayload(), prefs.wifiSsid());
        else wifiBig.open(prefs.wifiPayload(), prefs.wifiSsid());
    }
    @Override public android.graphics.Typeface gameFont(int which) { return consiglieriView == null ? null : which == 0 ? consiglieriView.serif() : consiglieriView.lutinsTitle(); }

    @Override public void onOpen(int section) {
        if (section == MenuOverlay.SEC_FAV) fav.open();
        else if (section == MenuOverlay.SEC_AMB) amb.open();
        else if (section == MenuOverlay.SEC_SETTINGS || section == MenuOverlay.SEC_HELP) settings.open();
        else if (section == MenuOverlay.SEC_ROOMS) roomsMenu.open();
    }

    @Override public void onEnter(int section) {
        if (section != MenuOverlay.SEC_FAV || prefs.plSeen() || guideView == null) return;
        prefs.plSeen(true);
        guideView.openPlaylists(!prefs.plOnly());
    }

    @Override public void addService() {
        settings.startServicesSetup();
        if (shareView == null || !shareView.active()) return;
        shareView.whenClosed(new Runnable() { @Override public void run() { fav.stay(); menu.showPlaylists(); } });
    }

    @Override public void appleGuide() { if (guideView != null) guideView.openApple(); }

    @Override public boolean onBack(int section) {
        switch (section) {
            case MenuOverlay.SEC_AMB: return amb.back();
            case MenuOverlay.SEC_GAMES: return games.back();
            case MenuOverlay.SEC_SETTINGS: case MenuOverlay.SEC_HELP: return settings.back();
            case MenuOverlay.SEC_FAV: return fav.back();
            default: return false;
        }
    }

    @Override public List<MenuOverlay.Row> rows(int section) {
        switch (section) {
            case MenuOverlay.SEC_AMB: return amb.rows();
            case MenuOverlay.SEC_FAV: return fav.rows();
            case MenuOverlay.SEC_GAMES: return games.rows();
            case MenuOverlay.SEC_ROOMS: return roomsMenu.rows();
            default: return settings.rows(section);
        }
    }

    @Override public void onChoice(int section, MenuOverlay.Row row, int index) {
        switch (section) {
            case MenuOverlay.SEC_AMB: amb.choice(row.id, index); break;
            case MenuOverlay.SEC_GAMES: games.choice(row.id, index); break;
            default: settings.choice(section, row, index);
        }
    }

    @Override public String sortMove(int section, MenuOverlay.Row row, int dir) {
        if (row.id == null) return null;
        if (section == MenuOverlay.SEC_FAV) return fav.sortMove(row.id, dir);
        if (section == MenuOverlay.SEC_GAMES) return games.sortMove(row.id, dir);
        return null;
    }

    @Override public void starToggle(int section, MenuOverlay.Row row) {
        if (section == MenuOverlay.SEC_ROOMS) roomsMenu.star(row.id);
    }

    @Override public String sortDelete(int section, MenuOverlay.Row row) {
        if (row.id == null) return null;
        if (section == MenuOverlay.SEC_GAMES) return games.sortDelete(row.id);
        return null;
    }

    @Override public void onActivate(int section, MenuOverlay.Row row) {
        if (row.id == null) return;
        switch (section) {
            case MenuOverlay.SEC_AMB: amb.activate(row.id); break;
            case MenuOverlay.SEC_FAV: fav.activate(row.id); break;
            case MenuOverlay.SEC_GAMES: games.activate(row.id); break;
            case MenuOverlay.SEC_ROOMS: roomsMenu.activate(row.id); break;
            default: settings.activate(row);
        }
    }

    // ---- what the sections need from the app

    @Override public Activity activity() { return this; }
    @Override public Prefs prefs() { return prefs; }
    @Override public NowPlayingView view() { return view; }
    @Override public MenuOverlay menu() { return menu; }
    private app.pochette.tv.ui.DimView dimView;
    private app.pochette.tv.ui.BirthdayView birthdayView;
    @Override public void birthdayForm(app.pochette.tv.party.BirthdayFormServer f) { if (shareView != null) shareView.openBirthday(f); }
    @Override public void celebrate(String name, int age) {
        if (birthdayView != null) birthdayView.show(name, age, app.pochette.tv.ui.Fonts.festive(this));
    }
    // ------------------------------------------------------------------ remote mode
    // OK held 3 s on the music screen turns it on or off; then ◀ ▶ change track and ▲ ▼ the volume of the rooms
    // that play the music. Only on the music screen: games, menus and other screens keep their keys. It ends when the app is left.

    private static final long REMOTE_HOLD_MS = 3000, REMOTE_RING_AFTER_MS = 350, REMOTE_AUTO_MS = 30000;
    private app.pochette.tv.ui.RemoteView remoteView;
    private boolean remoteOn, okHolding, okToggled, wasPlaying;
    private long okHoldAt;

    private final Runnable okHoldTick = new Runnable() {
        @Override public void run() {
            if (!okHolding) return;
            long held = android.os.SystemClock.uptimeMillis() - okHoldAt;
            if (held >= REMOTE_HOLD_MS) {
                okHolding = false;
                okToggled = true;
                remoteView.ring(-1);
                setRemote(!remoteOn);
                return;
            }
            if (held >= REMOTE_RING_AFTER_MS) remoteView.ring((held - REMOTE_RING_AFTER_MS) / (float) (REMOTE_HOLD_MS - REMOTE_RING_AFTER_MS));
            wxHandler.postDelayed(this, 40);
        }
    };

    private final Runnable remoteAuto = new Runnable() {
        @Override public void run() {
            if (!visible || remoteOn || !prefs.remoteAuto()) return;
            if (games.gameActive() || (consiglieriView != null && consiglieriView.active()) || (partyView != null && partyView.active())) return;   // never in a game
            if (menu.isOpen() || !view.isShowingMusic() || view.homeOn()) { wxHandler.postDelayed(this, 5000); return; }   // a menu is open: a bit later
            setRemote(true);
        }
    };

    /** The plain music screen: no menu, no bottom bar, not the ambiance home nor the idle tiles. */
    private boolean musicScreen() {
        return !menu.isOpen() && !menu.stripUp() && view.isShowingMusic() && !view.homeOn() && !(view.isIdle() && view.hasShortcuts());
    }

    private void setRemote(boolean on) {
        remoteOn = on;
        remoteView.setOn(on, prefs.remoteBadge());
        view.showToast(on ? T.t("Mode télécommande activé : ◀ ▶ titres · ▲ ▼ volume") : T.t("Mode télécommande désactivé"), 3500);
    }

    private void remoteOff() {
        okHolding = false;
        wxHandler.removeCallbacks(okHoldTick);
        wxHandler.removeCallbacks(remoteAuto);
        if (remoteView != null) remoteView.ring(-1);
        if (remoteOn) { remoteOn = false; if (remoteView != null) remoteView.setOn(false, prefs.remoteBadge()); }
    }

    @Override public void musicStarted() {
        wxHandler.removeCallbacks(remoteAuto);
        if (prefs.remoteAuto()) wxHandler.postDelayed(remoteAuto, REMOTE_AUTO_MS);
    }

    @Override public void remoteChanged() { if (remoteView != null) remoteView.setOn(remoteOn, prefs.remoteBadge()); }

    /** Keys of the music screen for the remote mode; true when used. */
    private boolean remoteKeyDown(int code, KeyEvent e) {
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (ok && okHolding) return true;                          // the repeats of the held OK
        if (!musicScreen()) return false;
        if (ok) {
            if (e.getRepeatCount() == 0) {
                okHolding = true;
                okToggled = false;
                okHoldAt = android.os.SystemClock.uptimeMillis();
                wxHandler.removeCallbacks(okHoldTick);
                wxHandler.postDelayed(okHoldTick, 40);
            }
            return true;
        }
        if (!remoteOn) return false;
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (e.getRepeatCount() == 0) transport(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 2 : 0);   // ▶ next, ◀ previous
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (poller != null && (e.getRepeatCount() == 0 || e.getRepeatCount() % 2 == 0)) {
                poller.volumeStep(code == KeyEvent.KEYCODE_DPAD_UP ? 2 : -2);     // the rooms that play this music, together
                remoteView.showVolume(poller.volume(), roomsLabel());
            }
            return true;
        }
        return false;
    }

    /** The release of a held OK: a short press does what OK always did (the controls), a long one already switched the mode. */
    private boolean remoteKeyUp(int code) {
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (!ok) return false;
        if (okToggled) { okToggled = false; return true; }
        if (!okHolding) return false;
        okHolding = false;
        wxHandler.removeCallbacks(okHoldTick);
        remoteView.ring(-1);
        menu.wake();
        menu.show(false);
        return true;
    }

    @Override public void setDim(int level) { if (dimView != null) dimView.setLevel(level); }
    @Override public Poller poller() { return poller; }
    @Override public String coordinatorUuid() { return last != null ? last.coordinatorUuid : null; }

    @Override public GamesMenu games() { return games; }
    @Override public void queueQrChanged() { view.setQueueQr(prefs.queueShow() && queueAvailable() ? games.queueUrl() : "", prefs.queuePos()); }
    @Override public boolean queueReady() { return poller != null && poller.services.anyReady(); }
    /** « File » in the bottom bar: there as soon as a music service is ready, whatever plays; its card says what is missing. */
    @Override public boolean queueButton() { return prefs.queueButton() && queueReady(); }
    /** The queue's QR code on screen, and the history: a music service is ready, and the queue can work (UPnP on, not Spotify Connect). */
    public boolean queueAvailable() { return queueReady() && poller.queueUsable(); }
    @Override public boolean queueQrToggle() {
        prefs.queuePos(prefs.queueShow() ? 0 : prefs.queuePosLast());
        queueQrChanged();
        menu.refresh();
        return prefs.queueShow();
    }
    @Override public void openQueueCard() {
        String u = games.queueCardUrl();
        if (u.length() == 0) return;
        menu.hide();
        wifiBig.note(poller.queueNote());
        wifiBig.openQueue(u, prefs.wifiQr(), prefs.wifiSsid());
    }
    @Override public void toast(String t) { view.showToast(t, 2500); }
    @Override public void queueHold(float p) {
        if (remoteView == null) return;
        if (p < 0) { remoteView.ring(-1); return; }
        remoteView.ring(p, prefs.queueShow() ? T.t("Masquer le QR de la Jam Party") : T.t("Afficher le QR de la Jam Party en permanence"));
    }
    /**
     * Versions up to 1.1 had a background watcher ("Show when music starts") with its own notification channel:
     * remove the channel left behind on Android 8+ (reflection: we compile against API 23).
     */
    private void dropOldWatchChannel() {
        if (android.os.Build.VERSION.SDK_INT < 26) return;
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            android.app.NotificationManager.class.getMethod("deleteNotificationChannel", String.class).invoke(nm, "watch");
        } catch (Exception ignored) { /* no channel, or nothing to remove */ }
    }

    // ================================================================ seeking

    @Override public long positionMs() {
        TrackState st = view.state();
        return st == null ? 0 : view.displayPositionMs(st);
    }

    @Override public long durationMs() {
        TrackState st = view.state();
        return st == null || !view.isShowingMusic() ? 0 : st.durationSec * 1000L;
    }

    @Override public void seekStep(int dir, int repeat) {
        TrackState st = view.state();
        if (st == null || st.durationSec <= 0) {
            if (repeat <= 1) view.showToast(T.t("Pas d'avance rapide sur un direct"));
            return;
        }
        if (seekTarget < 0) seekTarget = view.displayPositionMs(st);
        long step = repeat <= 1 ? 5000 : (repeat < 20 ? 1000 : (repeat < 50 ? 2000 : 4000));
        seekTarget = Math.max(0, Math.min(st.durationSec * 1000L - 1000, seekTarget + dir * step));
        view.setSeekPreview(seekTarget, true);
        menu.invalidate();
    }

    @Override public void seekCommit() {
        if (seekTarget < 0 || poller == null) return;
        poller.seek((int) (seekTarget / 1000));
        view.setSeekPreview(seekTarget, false);
        seekTarget = -1;
        menu.invalidate();
    }

    // ================================================================ menu host

    @Override public boolean isPlaying() {
        TrackState st = view.state();
        return st != null && st.isPlaying() && !st.isTv;
    }

    @Override public void transport(int which) {
        if (poller == null) return;
        TrackState st = view.state();
        if (which == 3) {
            if (poller != null) { poller.toggleMute(); menu.invalidate(); }
            return;
        }
        if (which == 4) {
            if (st == null || !view.isShowingMusic()) { view.showToast(T.t("Pas d'information disponible"), 2500); return; }
            menu.hide();
            infoView.open(st.title, st.artist, st.album, st.roomsLabel);
            return;
        }
        if (which == 1) {
            if (st != null && st.isPlaying() && !st.isTv) { poller.playPause(true); view.flash("pause"); }
            else { resume(); }
        } else if (view.isShowingMusic()) {
            if (which == 2) { poller.next();  }
            else { poller.previous(); }
        }
        menu.invalidate();
    }

    /** Play: resume the group, or bring back the last music (also when the soundbar is on TV). */
    private void resume() {
        if (poller == null) return;
        view.flash("play");
        poller.resumeLast(new Poller.Done() {
            @Override public void done(String error) {
                if (error != null) view.showToast(T.t("Impossible de relancer : ") + error, 3500);
            }
        });
    }

    private static final String[] LYR_OFF_NAMES = {"Plus tôt", "Un peu plus tôt", "Normal", "Un peu plus tard", "Plus tard"};
    private static final int[] LYR_OFF_MS = {-800, -400, 0, 400, 800};

    @Override public List<SonosClient.Room> rooms() {
        return last != null ? last.rooms : new ArrayList<SonosClient.Room>();
    }
}
