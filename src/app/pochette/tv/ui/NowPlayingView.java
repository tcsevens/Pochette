package app.pochette.tv.ui;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.T;
import app.pochette.tv.core.TrackState;
import app.pochette.tv.media.Lyrics;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.VolumeRamp;
import app.pochette.tv.theme.Scenes2;
import app.pochette.tv.theme.ThemePreview;
import app.pochette.tv.theme.Themes;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Full-screen "now playing" canvas. Everything is drawn by hand and scaled to the screen height. */
public class NowPlayingView extends View {
    public static final int MODE_CLASSIC = 0, MODE_ILLUSTRATED = 1, MODE_LYRICS = 2, MODE_BARE = 3, MODE_CLEAN = 4, MODE_IMMERSIVE = -1;   // immersive layout retired (never selected)
    public static final String[] MODE_NAMES = {"Classique", "Illustré", "Paroles", "Fond d'écran", "Épuré"};
    /** Order shown in the style picker (ids; the wallpaper-only style stays id 3 so saved ambiances keep working). */
    private static final int[] MODE_ORDER = {MODE_CLASSIC, MODE_ILLUSTRATED, MODE_LYRICS, MODE_CLEAN, MODE_BARE};
    public static final String[] VINYL_NAMES = {"Noir", "Couleur de l'album", "Marbré"};
    public static final String[] KARAOKE_COLOR_NAMES = {"Vert", "Blanc", "Jaune", "Corail", "Cyan", "Rose"};
    public static final int[] KARAOKE_COLORS = {0xFF3FD17A, 0xFFFFFFFF, 0xFFFFE066, 0xFFFF7A5C, 0xFF4FD8F0, 0xFFFF8FC8};
    public static final String[] LYRICS_NAMES = {"Karaoké", "Ligne par ligne", "Désactivées"};
    public static final String[] NO_LYRICS_NAMES = {"Grande pochette", "Pochette + vinyle"};

    private static final long FADE_MS = 800;

    /** Everything needed to draw one state; two of them exist during a cross-fade. */
    private static final class Scene {
        TrackState st;
        Bitmap art, bg;
        int accent = 0xFFEDEDED;
        int[] palette;
        boolean idle;
        String status;
        String idleSub;
        // cached layouts
        String layoutKey;
        StaticLayout label, title, artist, album;
        Bitmap disc;
        int discStyle = -1;
        // lyrics, per track (so a cross-fade never shows the wrong layout)
        Lyrics.Result lyr;
        boolean lyrRequested;
        List<StaticLayout> lyrLayouts;
        int lyrLayoutsW;
        float lyrScroll = Float.NaN;
        int lyrView = -1, prevLyrView = -1;   // 0 = lyrics layout, 1 = cover (no lyrics)
        long lyrViewAt;
    }

    private Scene cur = new Scene(), prev;
    private long fadeStart = -1;
    private boolean gotSnap, introDone;
    private long bootAt = SystemClock.uptimeMillis(), introStart = -1;
    private int mode;
    private boolean clockEnabled = true;
    private int lyricsMode = 0, vinylStyle = 1, noLyricsStyle = 1, lyricsOffset = 0;
    private long holdSince = -1;
    private int theme = Ambiance.T_NORMAL;
    private String themeName = "";
    private final Themes themes = new Themes();
    private float insL, insR, insB, tInsL, tInsR, tInsB, insT, tInsT;
    private float vinylAngle;
    private long lastFrame;
    private long pausedSince = -1;
    private String toast;
    private long toastUntil;
    private String flash;
    private long flashUntil;
    private long seekPreviewMs = -1, seekPreviewUntil;
    private boolean seekHeld;
    private String notice, noticeBody;
    private long noticeUntil;

    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface thin = Typeface.create("sans-serif-thin", Typeface.NORMAL);

    private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final RadioScene radio = new RadioScene();
    private final Rect rs = new Rect();
    private Bitmap sheen;
    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm", T.locale());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat(T.datePattern(), T.locale());

    private final Runnable tick = new Runnable() {
        @Override public void run() { invalidate(); }
    };

    public NowPlayingView(Context c) {
        super(c);
        setSoundEffectsEnabled(false);
        setKeepScreenOn(false);
        cur.idle = true;
        cur.status = T.t("Recherche des enceintes Sonos…");
    }

    // ================================================================ public API

    private int wantMode;

    /** Display styles on offer: the wallpaper-only style needs a wallpaper, so the plain screen has three. */
    public int modeCount() { return visibleModes().length; }

    /** Style ids on offer, in picker order. */
    public int[] visibleModes() {
        int[] out = new int[theme == Ambiance.T_NORMAL ? MODE_ORDER.length - 1 : MODE_ORDER.length];
        int n = 0;
        for (int id : MODE_ORDER) if (!(id == MODE_BARE && theme == Ambiance.T_NORMAL)) out[n++] = id;
        return out;
    }

    /** Picker position of the current style. */
    public int modePosition() {
        int[] v = visibleModes();
        for (int i = 0; i < v.length; i++) if (v[i] == mode) return i;
        return 0;
    }

    /** Burn-in protection (slow drift of the music screen and small position steps); can be turned off for LCD screens. */
    private boolean burnIn = true;
    public void setBurnIn(boolean on) { burnIn = on; if (videoHost != null) videoHost.drift(on); invalidate(); }

    public void setMode(int m) {
        int n = MODE_NAMES.length;
        wantMode = ((m % n) + n) % n;
        applyMode();
    }

    private void applyMode() {
        mode = wantMode == MODE_BARE && theme == Ambiance.T_NORMAL ? MODE_CLASSIC : wantMode;
        cur.layoutKey = null;
        if (mode == MODE_LYRICS) maybeFetchLyrics(cur);
        invalidate();
    }

    public int getMode() { return mode; }

    private int karaokeColor = KARAOKE_COLORS[0];
    public void setKaraokeColor(int i) { karaokeColor = KARAOKE_COLORS[Math.max(0, Math.min(KARAOKE_COLORS.length - 1, i))]; invalidate(); }
    public void setLyricsMode(int m) { lyricsMode = m; cur.lyrLayouts = null; maybeFetchLyrics(cur); invalidate(); }

    /** Space taken by the menu (px): the music moves aside instead of being covered. */
    private boolean hideProgress;
    public void setHideProgress(boolean h) { if (h != hideProgress) { hideProgress = h; invalidate(); } }

    public void setInsets(float left, float right, float bottom) {
        tInsL = left; tInsR = right; tInsB = bottom;
        invalidate();
    }

    /** Ambiance screen (Ambiance.T_*); name is shown in the small label above the title. */
    public void setTheme(int t, String name) {
        theme = t < 0 || t >= Ambiance.THEME_NAMES.length ? 0 : Ambiance.valid(t);
        if (wantMode == MODE_BARE) applyMode();
        themeName = name == null ? "" : name;
        cur.layoutKey = null;
        cur.lyrLayouts = null;
        notifyVideo();
        invalidate();
    }

    public int getTheme() { return theme; }

    /** MainActivity sets this when a video layer sits behind the view. */
    public interface VideoHost { void video(String res); void drift(boolean on); }
    private VideoHost videoHost;
    private String videoNow;
    public void setVideoHost(VideoHost h) { videoHost = h; if (h != null) h.drift(burnIn); notifyVideo(); }
    private boolean videoOn() { return videoHost != null && Themes.video(theme) != null && !cur.idle && !sleeping; }
    private void notifyVideo() {
        if (videoHost == null) return;
        String r = videoOn() ? Themes.video(theme) : null;
        if (r == null ? videoNow == null : r.equals(videoNow)) return;
        videoNow = r;
        videoHost.video(r);
    }

    /** White text colours become dark ink on light themes. */
    private int ink(int white) {
        return Themes.darkText(theme) ? (white & 0xFF000000) | 0x2B1D2A : white;
    }

    private int acc(Scene sc) { return Themes.accent(theme, sc.accent); }

    public void setLyricsOffset(int ms) { lyricsOffset = ms; invalidate(); }

    public void setVinylStyle(int v) { vinylStyle = v >= 0 && v < VINYL_NAMES.length ? v : 1; invalidate(); }

    public void setNoLyricsStyle(int v) { noLyricsStyle = v; invalidate(); }

    public void setClockEnabled(boolean b) { clockEnabled = b; invalidate(); }

    private int wifiPos;
    private String wifiPayload = "", wifiSsid = "";
    /** The guest Wi-Fi QR code in a bottom corner (2 left, 3 right), or not (other values). */
    public void setWifi(int pos, String payload, String ssid) { wifiPos = pos; wifiPayload = payload; wifiSsid = ssid; invalidate(); }
    private String queueUrl = "";
    private int queuePos;
    private RemoteView.Cover queueCover;
    /** The shared queue's code, always on screen; pos 1 top right (under the clock), 2 bottom right; "" = hidden. */
    public void setQueueQr(String url, int pos) { queueUrl = url == null ? "" : url; queuePos = pos; invalidate(); }
    /** While the menu or its bar is up, the code steps aside (like the remote mode badge). */
    public void setQueueCover(RemoteView.Cover c) { queueCover = c; }

    // ---- weather mode
    private final WeatherCard weatherCard = new WeatherCard();
    private final TimerPill timerPill = new TimerPill();
    private float timerMaxBottom = Float.MAX_VALUE;   // above the queue code when it sits bottom right
    private void drawTimer(Canvas c, int W, int H) {
        if (timerPill.draw(c, tp, regular, bold, W, H, insB, timerMaxBottom)) postInvalidateDelayed(250);
    }
    private boolean wxCard = true, wxF;
    public void setWeatherCard(boolean show, boolean fahrenheit) { wxCard = show; wxF = fahrenheit; invalidate(); }
    /** New weather data: the background clip may change. */
    private boolean weatherCardShown() { return wxCard && app.pochette.tv.core.Weather.data() != null && !cur.idle; }
    public void weatherChanged() { notifyVideo(); invalidate(); }

    public void showToast(String t) { showToast(t, 1800); }

    public void showToast(String t, long ms) {
        toast = t;
        toastUntil = SystemClock.uptimeMillis() + ms;
        invalidate();
    }

    /** Big transient icon in the middle (play/pause/next feedback). */
    public void flash(String glyph) {
        flash = glyph;
        flashUntil = SystemClock.uptimeMillis() + 700;
        invalidate();
    }

    /** Show where a fast-forward / rewind will land, while the key is held (held=true) and briefly after. */
    public void setSeekPreview(long ms, boolean held) {
        seekPreviewMs = ms;
        seekHeld = held;
        seekPreviewUntil = ms < 0 ? 0 : SystemClock.uptimeMillis() + (held ? 60000 : 2500);
        invalidate();
    }

    /** Position to display: the seek preview while it is active, else the live position. */
    public long displayPositionMs(TrackState st) {
        if (seekPreviewMs >= 0 && SystemClock.uptimeMillis() < seekPreviewUntil) return seekPreviewMs;
        return st.positionMs();
    }

    /** A help card at the bottom of the screen (dismissed by time or by hideNotice). */
    public void showNotice(String title, String body, long ms) { showNotice(title, body, ms, false); }

    /** Sticky: keys do not dismiss it, it stays its whole time (centred, higher on the screen). */
    public void showNotice(String title, String body, long ms, boolean sticky) { showNotice(title, body, ms, sticky, 0); }

    /** {@code okPresses} > 0: that many OK presses close it early (other keys do not), and its text may be long. */
    public void showNotice(String title, String body, long ms, boolean sticky, int okPresses) {
        notice = title;
        noticeBody = body;
        noticeUntil = SystemClock.uptimeMillis() + ms;
        noticeSticky = sticky;
        noticeOkLeft = okPresses;
        noticeLines = okPresses > 0 ? 16 : 6;
        invalidate();
    }
    private boolean noticeSticky;
    private int noticeOkLeft, noticeLines = 6;

    /** An OK press while a notice closed by OK presses shows: counts it (closes it at the last one). True = OK used. */
    public boolean noticeOk() {
        if (notice == null || noticeOkLeft <= 0 || SystemClock.uptimeMillis() >= noticeUntil) return false;
        if (--noticeOkLeft == 0) { notice = null; noticeSticky = false; }
        invalidate();
        return true;
    }

    public boolean hideNotice() {
        if (noticeSticky && notice != null && SystemClock.uptimeMillis() < noticeUntil) return false;
        boolean was = notice != null && SystemClock.uptimeMillis() < noticeUntil;
        notice = null;
        invalidate();
        return was;
    }

    /** True when the screen currently shows music (not the clock). */
    public boolean isShowingMusic() { return !cur.idle; }

    public TrackState state() { return cur.st; }

    // ---- "home": the clock + ambiance tiles shown over a playing track (music keeps playing underneath)
    private boolean home;
    private Poller.Snapshot lastSnap;
    public boolean homeOn() { return home; }
    private long launchUntil;
    /** An ambiance is being started: the speaker stops and reloads, so keep the current screen (and video) instead of flashing the clock. */
    public void holdForLaunch(long ms) { launchUntil = ms > 0 ? SystemClock.uptimeMillis() + ms : 0; }

    public void setHome(boolean on) {
        if (home == on) return;
        home = on;
        idle.clearSelection();
        if (lastSnap != null) setSnapshot(lastSnap);
    }

    public void setSnapshot(Poller.Snapshot s) {
        lastSnap = s;
        boolean first = !gotSnap;
        if (first) { gotSnap = true; if (SystemClock.uptimeMillis() - bootAt < 2500) introStart = SystemClock.uptimeMillis(); }   // else a screen is already showing: no black dip
        Scene n = new Scene();
        n.st = s.state;
        n.art = s.art;
        n.bg = s.bg;
        n.accent = s.accent;
        n.palette = s.palette;
        n.status = s.status;
        long now = SystemClock.uptimeMillis();
        TrackState st = s.state;
        if (st != null && st.transport == TrackState.PAUSED) {
            if (pausedSince < 0) pausedSince = now;
        } else {
            pausedSince = -1;
        }
        boolean longPause = false;   // a paused player stays on screen, however long the pause lasts
        n.idle = st == null || !st.hasMusic() || st.transport == TrackState.STOPPED || longPause;
        boolean homing = home && !n.idle;
        if (homing) {
            n.idle = true;
            n.idleSub = "♪  " + st.title + (st.artist.length() > 0 ? "  —  " + st.artist : "");
        } else if (n.idle) {
            if (st == null) n.idleSub = s.status;
            else if (st.isTv) n.idleSub = st.roomName + T.t(" · son de la TV");
            else n.idleSub = T.t("En attente de musique · ") + st.roomName;
        }

        if (launchUntil > 0) {
            if (now >= launchUntil || !n.idle) launchUntil = 0;
            else if (!cur.idle && !home) { invalidate(); return; }
        }
        boolean changed = n.idle != cur.idle
                || (!n.idle && (!cur.st.trackKey().equals(st.trackKey()) || n.art != cur.art));
        // While Sonos switches tracks it briefly reports an empty/half-filled state (no title, no artwork yet):
        // keep the current screen for up to 3 s instead of flashing through it.
        boolean transient_ = !home && !cur.idle && st != null && (st.transport == TrackState.TRANSITIONING
                || (n.idle && !st.isTv && st.transport != TrackState.STOPPED && st.transport != TrackState.PAUSED)
                || (!n.idle && changed && n.art == null && cur.art != null && st.artUrl == null));
        if (changed && transient_) {
            if (holdSince < 0) holdSince = now;
            if (now - holdSince < 3000) { invalidate(); return; }
        }
        holdSince = -1;
        if (changed) {
            n.lyrView = cur.lyrView >= 0 ? cur.lyrView : 0;
            prev = cur;
            cur = n;
            fadeStart = now;
            if (first) { prev = null; fadeStart = -1; }   // the first screen fades in from black, not from the clock
            maybeFetchLyrics(cur);
        } else {
            // Same scene: refresh the live data but keep caches.
            if (!n.idle && (cur.st == null || cur.st.transport != st.transport || !cur.st.roomName.equals(st.roomName)
                    || !cur.st.source.equals(st.source))) {
                cur.layoutKey = null;
            }
            cur.st = st;
            cur.status = n.status;
            cur.idleSub = n.idleSub;
            cur.accent = n.accent;
            cur.palette = n.palette;
            cur.bg = n.bg;
        }
        invalidate();
    }

    // ================================================================ lyrics

    private void maybeFetchLyrics(final Scene sc) {
        if (sc.idle || sc.st == null || lyricsMode == 2 || mode != MODE_LYRICS || sc.lyrRequested) return;
        sc.lyrRequested = true;
        if (sc.lyrView < 0) sc.lyrView = 0;
        Lyrics.fetch(sc.st, new Lyrics.Callback() {
            @Override public void onLyrics(Lyrics.Result r) {
                if (sc.st == null || !r.key.equals(sc.st.trackKey())) return;
                sc.lyr = r;
                sc.lyrLayouts = null;
                int v = hasLyrics(sc) ? 0 : 1;
                if (v != sc.lyrView) {
                    sc.prevLyrView = sc.lyrView;
                    sc.lyrView = v;
                    sc.lyrViewAt = SystemClock.uptimeMillis();
                }
                invalidate();
            }
        });
    }

    private int lyrViewOf(Scene sc) {
        if (lyricsMode == 2) return 1;
        return sc.lyrView < 0 ? 0 : sc.lyrView;
    }

    // ================================================================ drawing

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(tick);
    }

    @Override protected void onDraw(Canvas c) {
        notifyVideo();
        long now = SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        int W = getWidth(), H = getHeight();
        lyricsAnimating = false;
        if (!videoOn()) c.drawColor(Color.BLACK);   // with a clip behind the view, paint nothing so it shows through

        float fade = fadeStart < 0 ? 1f : Math.min(1f, (now - fadeStart) / (float) FADE_MS);
        fade = fade * fade * (3 - 2 * fade);
        if (fade >= 1f) prev = null;

        if (!cur.idle && cur.st != null && cur.st.isPlaying()) vinylAngle = (vinylAngle + dt * 200f) % 360f;

        tInsT = weatherCardShown() ? H * 0.2f : 0f;   // the music sits below the weather card instead of under it
        boolean insetsMoving = Math.abs(tInsL - insL) + Math.abs(tInsR - insR) + Math.abs(tInsB - insB) + Math.abs(tInsT - insT) > 0.5f;
        float ease = 1f - (float) Math.pow(0.001, dt == 0 ? 0.016 : dt);   // ~frame-rate independent smoothing
        insL += (tInsL - insL) * ease; insR += (tInsR - insR) * ease; insB += (tInsB - insB) * ease; insT += (tInsT - insT) * ease;
        if (!insetsMoving) { insL = tInsL; insR = tInsR; insB = tInsB; insT = tInsT; }

        updateSleep(now);
        boolean booting = !gotSnap && now - bootAt < 2500;   // plain black while Sonos is being found
        if (booting) {
            postInvalidateDelayed(120);
            return;
        }
        if (!gotSnap && introStart < 0 && !introDone) { introStart = now; }   // nothing found yet: fade the calm screen in once
        introDone = true;
        if (prev != null) {
            // Backgrounds cross-dissolve (no dip to black); the old text/cover fades out first,
            // then the new one fades in, so two titles are never on screen at the same time.
            if (videoOn()) {
                // A clip plays behind the view and the "background" is only a dimming veil: layering the old and the new
                // one made the screen darker during the fade and brighter again after it. Draw the veil once.
                drawScene(c, cur, W, H, 1f, now, PART_BG);
            } else {
                drawScene(c, prev, W, H, 1f, now, PART_BG);
                drawScene(c, cur, W, H, fade, now, PART_BG);
            }
            float out = Math.max(0f, 1f - fade * 2f), in = Math.max(0f, fade * 2f - 1f);
            if (out > 0.001f) drawScene(c, prev, W, H, out, now, PART_FG);
            if (in > 0.001f) drawScene(c, cur, W, H, in, now, PART_FG);
        } else {
            drawScene(c, cur, W, H, 1f, now, PART_ALL);
        }

        drawPersistent(c, W, H);
        boolean anim = drawOverlays(c, W, H, now);
        if (introStart >= 0) {
            float k = Math.min(1f, (now - introStart) / 1100f);
            if (k >= 1f) introStart = -1;
            else {
                fill.setShader(null);
                fill.setColor(Color.argb((int) (255 * (1f - k * k * (3 - 2 * k))), 0, 0, 0));
                c.drawRect(0, 0, W, H, fill);
                anim = true;
            }
        }

        boolean radioScene = !cur.idle && mode == MODE_ILLUSTRATED && cur.st != null && (cur.st.isPodcast || cur.st.isRadio);
        boolean playingNow = !cur.idle && cur.st != null && cur.st.isPlaying();
        boolean spinning = radioScene || (playingNow && mode == MODE_ILLUSTRATED)
                || (playingNow && mode == MODE_LYRICS && lyrViewOf(cur) == 1 && noLyricsStyle == 1)
                || (playingNow && mode == MODE_LYRICS && hasLyrics(cur) && lyricsMode == 0);
        boolean scrolling = !cur.idle && mode == MODE_LYRICS && lyricsAnimating;
        removeCallbacks(tick);
        boolean themeAnim = cur.idle || (Themes.animated(theme) || (theme == Ambiance.T_WAKE && VolumeRamp.fraction() >= 0f));
        if (sleeping && prev == null && !insetsMoving) {
            postDelayed(tick, 1000);
            lastFrame = 0;
        } else if (prev != null || spinning || scrolling || anim || insetsMoving || holdSince >= 0 || themeAnim) {
            postInvalidateOnAnimation();
        } else {
            postDelayed(tick, 250);
            lastFrame = 0;
        }
    }

    private static final int PART_ALL = 0, PART_BG = 1, PART_FG = 2;

    private void drawScene(Canvas c, Scene sc, int W, int H, float alpha, long now, int part) {
        int save = -1;
        if (alpha < 0.999f) save = c.saveLayerAlpha(0, 0, W, H, (int) (alpha * 255), Canvas.ALL_SAVE_FLAG);
        if (sleeping) {
            if (part != PART_BG) drawSleepClock(c, W, H);
        } else if (sc.idle) {
            if (part != PART_FG) {
                if (theme != Ambiance.T_NORMAL && Themes.video(theme) == null) {      // the chosen ambiance (e.g. Météo) also shows behind the clock
                    themes.drawBackground(c, theme, W, H, now); themes.drawEffects(c, theme, W, H, now);
                } else idle.drawBackground(c, W, H);
            }
            if (part != PART_BG) { shifted(c, H, true); idle.drawForeground(c, sc.idleSub != null ? sc.idleSub : sc.status, W, H); c.restore(); }
        } else if (part == PART_ALL) {
            drawPlaying(c, sc, W, H, now, PART_BG);
            shifted(c, H, true);
            drawPlaying(c, sc, W, H, now, PART_FG);
            c.restore();
        } else if (part == PART_FG) {
            shifted(c, H, true);
            drawPlaying(c, sc, W, H, now, part);
            c.restore();
        } else drawPlaying(c, sc, W, H, now, part);
        if (save >= 0) c.restoreToCount(save);
    }

    // ---------------------------------------------------------------- burn-in protection

    /** After this long with nothing playing the welcome screen gives way to a dark screen and a drifting clock. */
    private static final long SLEEP_AFTER_MS = 10 * 60 * 1000L;
    private long idleSince;
    private boolean sleeping;

    /** Any key press: leaves the sleep screen and restarts the countdown. */
    public boolean isSleeping() { return sleeping; }
    public boolean isCalm() { return idle.isCalm(); }

    /** Right after choosing an ambiance with nothing playing: wallpaper, big clock and weather card only. */
    public void setCalm(boolean on) { idle.setCalm(on); invalidate(); }

    public void touch() {
        idleSince = SystemClock.uptimeMillis();
        if (idle.isCalm()) { idle.setCalm(false); invalidate(); }
        if (sleeping) { sleeping = false; notifyVideo(); invalidate(); }
    }

    /** Nothing playing, or a player left paused: after SLEEP_AFTER_MS the screen goes dark (a still cover is the real burn-in risk). */
    private void updateSleep(long now) {
        idle.setAlwaysOn(cur.idle && !idle.isCalm());
        boolean was = sleeping;
        boolean paused = !cur.idle && cur.st != null && cur.st.transport == TrackState.PAUSED;
        boolean idleShown = (cur.idle || paused) && !home;
        if (idle.isCalm() && !cur.idle) idle.setCalm(false);      // music started: back to normal
        if (!idleShown) { idleSince = 0; sleeping = false; }
        else {
            if (idleSince == 0) idleSince = now;
            sleeping = now - idleSince > SLEEP_AFTER_MS;
        }
        if (was != sleeping) notifyVideo();
    }

    /** Saves the canvas and nudges the fixed foreground (clock, titles, bars) by a few pixels that change every few minutes. */
    private void shifted(Canvas c, int H, boolean on) {
        c.save();
        if (!on || !burnIn) return;
        double t = SystemClock.uptimeMillis() / 1000.0;
        float s = H / 720f;
        c.translate(Math.round(Math.sin(t / 400.0) * 6f * s), Math.round(Math.cos(t / 620.0) * 5f * s));
    }

    /** Dark screen with a dim clock drifting slowly over the whole display. */
    private void drawSleepClock(Canvas c, int W, int H) {
        double t = System.currentTimeMillis() / 1000.0;
        // whole pixels, so the digits move together (see the burn-in drift in onDraw)
        float x = Math.round(W * (0.5f + 0.28f * (float) Math.sin(t / 240.0))), y = Math.round(H * (0.5f + 0.22f * (float) Math.cos(t / 330.0)));
        resetTp();
        tp.setAntiAlias(true);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(thin);
        tp.setTextSize(H * 0.14f);
        tp.setColor(0x80FFFFFF);
        c.drawText(clockFmt.format(new Date()), Math.round(x), Math.round(y), tp);
    }

    // ---------------------------------------------------------------- idle (clock)

    private final IdleScreen idle = new IdleScreen();

    public void setShortcuts(List<Ambiance> l) { idle.setShortcuts(l); }
    public boolean isIdle() { return cur.idle; }
    public boolean idleActive() { return cur.idle && idle.active(); }
    public boolean idleAtEdge(int dir) { return cur.idle && idle.atEdge(dir); }
    public void idleClear() { idle.clearSelection(); invalidate(); }
    public void idleMove(int dir) { idle.move(dir); invalidate(); }
    public Ambiance idleSelected() { return idleActive() ? idle.selected() : null; }
    public boolean hasShortcuts() { return idle.hasShortcuts(); }

    // ---------------------------------------------------------------- playing

    private void drawPlaying(Canvas c, Scene sc, int W, int H, long now, int part) {
        partyNow = now;
        TrackState st = sc.st;
        if (part != PART_FG) {
            if (theme == Ambiance.T_NORMAL) drawBackground(c, sc, W, H);
            else if (videoOn()) {                                  // the clip plays behind this view: only dim it for the text
                fill.setShader(null); fill.setColor(0x55000000); c.drawRect(0, 0, W, H, fill);
                Scenes2.sh(fill, Shaders.rad(W / 2f, H / 2f, W * 0.8f, 0x00000000, 0x77000000));
                c.drawRect(0, 0, W, H, fill); fill.setShader(null);
            } else if (Themes.video(theme) != null) drawBackground(c, sc, W, H);
            else { themes.drawBackground(c, theme, W, H, now); themes.drawEffects(c, theme, W, H, now); }
        }
        if (part == PART_BG) return;
        if (theme == Ambiance.T_WAKE) { drawWake(c, sc, W, H); return; }
        if (mode == MODE_BARE) return;     // wallpaper only: nothing drawn over it (the weather card, clock and timer come from drawPersistent)

        // When the menu is open the music shrinks into the free space instead of being covered.
        int outer = c.save();
        float aw = W - insL - insR, ah = H - insB - insT;
        float k = Math.min(1f, Math.min(aw / W, ah / H));
        if (k < 0.999f || insL > 0.5f || insT > 0.5f) {
            c.translate(insL + (aw - W * k) / 2f, insT + (ah - H * k) / 2f);
            c.scale(k, k);
        }

        double t = System.currentTimeMillis() / 1000.0;
        // Whole pixels: the screen moves as one block. A fraction of a pixel would place each letter on its own
        // rounding, so the gaps between letters would change from moment to moment (the text seems to crawl).
        float dx = burnIn ? Math.round(H * 0.012 * Math.sin(t / 37.0)) : 0f;
        float dy = burnIn ? Math.round(H * 0.009 * Math.sin(t / 53.0 + 0.7)) : 0f;
        c.save();
        c.translate(dx, dy);

        String key = mode + "|" + theme + themeName + "|" + W + "|" + H + "|" + st.trackKey() + "|" + st.transport + "|" + st.roomName + "|" + st.source;
        boolean paused = st.transport == TrackState.PAUSED;

        if (mode == MODE_IMMERSIVE) {
            float A = H * 0.56f;
            float ax = (W - A) / 2f, ay = H * 0.085f;
            drawArt(c, sc, ax, ay, A, paused);
            int tw = (int) (W * 0.7f);
            buildLayouts(sc, key, tw, H, Layout.Alignment.ALIGN_CENTER, 1);
            float y = ay + A + H * 0.045f;
            float x = (W - tw) / 2f;
            y = drawLayout(c, sc.title, x, y) + H * 0.008f;
            y = drawLayout(c, sc.artist, x, y) + H * 0.03f;
            float pw = W * 0.30f;
            drawProgress(c, sc, (W - pw) / 2f, y, pw, H, true);
        } else if (mode == MODE_CLEAN) {
            // As clean as possible: the cover alone, centred, over its own blurred background.
            float A = H * 0.70f;
            drawArt(c, sc, (W - A) / 2f, (H - A) / 2f, A, paused);
        } else if (mode == MODE_LYRICS) {
            int v = lyrViewOf(sc);
            long since = now - sc.lyrViewAt;
            if (sc.prevLyrView >= 0 && sc.prevLyrView != v && since < 500 && lyricsMode != 2) {
                float f = since / 500f;
                f = f * f * (3 - 2 * f);
                drawLyricsView(c, sc, sc.prevLyrView, key, W, H, paused, 1f);
                drawLyricsView(c, sc, v, key, W, H, paused, f);
                lyricsAnimating = true;
            } else {
                drawLyricsView(c, sc, v, key, W, H, paused, 1f);
            }
        } else {
            float A, ax, ay, textX, cover = 0;
            boolean radioScene = mode == MODE_ILLUSTRATED && (st.isPodcast || st.isRadio);
            if (radioScene) {
                A = H * 0.60f;
                ay = (H - A) / 2f;
                float right = radio.draw(c, sc.st, sc.accent, W * 0.06f, H);
                textX = right + W * 0.045f;
                cover = H * 0.15f;
            } else if (mode == MODE_ILLUSTRATED) {
                // Sleeve with the record sliding out of it, spinning.
                A = H * 0.60f;
                ax = W * 0.06f;
                ay = (H - A) / 2f;
                float D = A * 0.94f;
                float dcx = ax + A * 1.0f;
                drawVinyl(c, sc, dcx - D / 2f, ay + (A - D) / 2f, D);
                drawArt(c, sc, ax, ay, A, paused);
                textX = dcx + D / 2f + W * 0.045f;
            } else {
                A = H * 0.58f;
                ax = W * 0.09f;
                ay = (H - A) / 2f;
                drawArt(c, sc, ax, ay, A, paused);
                textX = ax + A + W * 0.06f;
            }
            int tw = (int) (W * 0.93f - textX);
            buildLayouts(sc, key, tw, H, Layout.Alignment.ALIGN_NORMAL, 2);
            float blockH = sc.label.getHeight() + H * 0.025f + sc.title.getHeight() + H * 0.012f + sc.artist.getHeight()
                    + (sc.album != null ? H * 0.008f + sc.album.getHeight() : 0) + H * 0.06f + H * 0.04f
                    + (cover > 0 ? cover + H * 0.035f : 0);
            float y = ay + A / 2f - blockH / 2f;
            if (cover > 0) {
                drawArt(c, sc, textX, y, cover, paused);
                y += cover + H * 0.035f;
            }
            y = drawLayout(c, sc.label, textX, y) + H * 0.025f;
            y = drawLayout(c, sc.title, textX, y) + H * 0.012f;
            y = drawLayout(c, sc.artist, textX, y);
            if (sc.album != null) y = drawLayout(c, sc.album, textX, y + H * 0.008f);
            y += H * 0.06f;
            drawProgress(c, sc, textX, y, Math.min(tw, W * 0.42f), H, false);
        }
        c.restore();

        c.restoreToCount(outer);
    }

    /**
     * What stays the same from one track to the next (clock, weather card, timer): drawn once over the scenes, so it does
     * not fade out and back in with the cover and the titles when the music changes.
     */
    private void drawPersistent(Canvas c, int W, int H) {
        if ((cur.idle && !idle.isCalm()) || sleeping || theme == Ambiance.T_WAKE) return;
        shifted(c, H, true);
        if (clockEnabled && mode != MODE_BARE && !cur.idle) {   // drawn outside the scaled content so it stays in the real corner
            resetTp();
            tp.setAntiAlias(true);
            tp.setTypeface(light);
            tp.setTextSize(H * 0.036f);
            tp.setColor(ink(0x99FFFFFF));
            tp.setTextAlign(Paint.Align.RIGHT);
            c.drawText(clockFmt.format(new Date()), W * 0.985f, H * 0.075f, tp);
        }
        if (weatherCardShown()) weatherCard.draw(c, tp, light, regular, W, H, wxF);
        float qRight = W * 0.975f;
        timerMaxBottom = Float.MAX_VALUE;
        if ((wifiPos == 2 || wifiPos == 3) && wifiPayload.length() > 0) {   // guests scan it to join the Wi-Fi
            float s = H / 1080f, qs = 150f * s, w = qs + 20f * s;
            float x = wifiPos == 2 ? W * 0.025f : W * 0.975f - w, y = H * 0.965f - WifiCard.height(qs, s);
            WifiCard.draw(c, x, y, qs, wifiPayload, wifiSsid, bold, regular, s, 235);
            if (wifiPos == 3) { qRight = x - 16f * s; timerMaxBottom = y - 30f * s; }
        }
        if (queueUrl.length() > 0 && queuePos > 0 && !cur.idle) {        // guests scan it to add a song, any time
            float s = H / 1080f, qs = 150f * s, w = qs + 20f * s;
            if (queuePos == 1) {
                // top right, under the clock and flush with its right edge; always there (it hides nothing)
                float qy = clockEnabled && mode != MODE_BARE ? H * 0.095f : H * 0.035f;
                WifiCard.drawLabeled(c, W * 0.985f - w, qy, qs, queueUrl, T.t("File partagée"), T.t("Ajoute ta chanson"), bold, regular, s, 235);
            } else if (queueCover != null && queueCover.covered()) {
                postInvalidateDelayed(250);                               // bottom right: back when the bar goes away
            } else {
                float qy = H * 0.965f - WifiCard.height(qs, s);
                WifiCard.drawLabeled(c, qRight - w, qy, qs, queueUrl, T.t("File partagée"), T.t("Ajoute ta chanson"), bold, regular, s, 235);
                timerMaxBottom = qy - 30f * s;                            // the kitchen timer goes a good 2 cm above it
                if (queueCover != null) postInvalidateDelayed(250);       // notices the bar opening
            }
        }
        drawTimer(c, W, H);
        c.restore();
    }

    /** view 0 = cover + lyrics, 1 = big cover (no lyrics). */
    private void drawLyricsView(Canvas c, Scene sc, int view, String key, int W, int H, boolean paused, float alpha) {
        int save = -1;
        if (alpha < 0.999f) save = c.saveLayerAlpha(0, 0, W, H, (int) (alpha * 255), Canvas.ALL_SAVE_FLAG);
        if (view == 1) {
            drawNoLyrics(c, sc, key, W, H, paused);
        } else {
            float A = H * 0.40f;
            float ax = W * 0.075f, ay = H * 0.17f;
            drawArt(c, sc, ax, ay, A, paused);
            buildLayouts(sc, key, (int) A, H, Layout.Alignment.ALIGN_NORMAL, 2);
            float y = ay + A + H * 0.04f;
            y = drawLayout(c, sc.title, ax, y) + H * 0.006f;
            y = drawLayout(c, sc.artist, ax, y) + H * 0.03f;
            drawProgress(c, sc, ax, y, A, H, false);
            float lx = ax + A + W * 0.07f;
            if (hasLyrics(sc)) drawLyrics(c, sc, lx, W * 0.95f - lx, H);
        }
        if (save >= 0) c.restoreToCount(save);
    }

    /** Wake-up: big clock, greeting, the slow volume rise and a small card for the track. */
    private void drawWake(Canvas c, Scene sc, int W, int H) {
        TrackState st = sc.st;
        Date d = new Date();
        resetTp();
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(thin);
        tp.setTextSize(H * 0.25f);
        tp.setColor(0xFFFFFFFF);
        c.drawText(clockFmt.format(d), W / 2f, H * 0.33f, tp);
        tp.setTypeface(regular);
        tp.setTextSize(H * 0.04f);
        tp.setColor(0xE6FFFFFF);
        String date = dateFmt.format(d);
        if (date.length() > 0) date = Character.toUpperCase(date.charAt(0)) + date.substring(1);
        int hour = Integer.parseInt(new SimpleDateFormat("H", T.locale()).format(d));
        String hello = hour < 12 ? T.t("Bonjour !") : (hour < 18 ? T.t("Bon après-midi !") : T.t("Bonsoir !"));
        c.drawText(hello + "  " + date, W / 2f, H * 0.41f, tp);

        float rampF = VolumeRamp.fraction();
        if (rampF >= 0f) {
            float bw = H * 0.72f, bx = (W - bw) / 2f, by = H * 0.53f, bh = H * 0.014f;
            resetTp();
            tp.setTypeface(medium);
            tp.setTextSize(H * 0.021f);
            tp.setLetterSpacing(0.1f);
            tp.setColor(0xFFFFFFFF);
            c.drawText(T.t("LE VOLUME MONTE DOUCEMENT"), bx, by - H * 0.02f, tp);
            tp.setTextAlign(Paint.Align.RIGHT);
            c.drawText("vers " + VolumeRamp.rampTo + " %", bx + bw, by - H * 0.02f, tp);
            rf.set(bx, by, bx + bw, by + bh);
            fill.setColor(0x40FFFFFF);
            c.drawRoundRect(rf, bh / 2, bh / 2, fill);
            float cur = VolumeRamp.rampFrom + (VolumeRamp.rampTo - VolumeRamp.rampFrom) * rampF;
            rf.set(bx, by, bx + Math.max(bh, bw * cur / Math.max(1, VolumeRamp.rampTo)), by + bh);
            fill.setColor(0xFFFFFFFF);
            c.drawRoundRect(rf, bh / 2, bh / 2, fill);
        }

        // track card
        float ch = H * 0.14f, a = H * 0.10f, pad = H * 0.02f;
        String title = st.title.length() > 0 ? st.title : T.t("Titre inconnu");
        String sub = st.artist.length() > 0 ? st.artist + "  ·  " + st.roomName : st.roomName;
        resetTp();
        tp.setTypeface(bold);
        tp.setTextSize(H * 0.031f);
        float maxW = W * 0.5f;
        String tt = TextUtils.ellipsize(title, tp, maxW, TextUtils.TruncateAt.END).toString();
        float tw = tp.measureText(tt);
        tp.setTypeface(regular);
        tp.setTextSize(H * 0.023f);
        String ss = TextUtils.ellipsize(sub, tp, maxW, TextUtils.TruncateAt.END).toString();
        tw = Math.max(tw, tp.measureText(ss));
        float cw = pad + a + pad + tw + pad * 1.6f;
        float cx = (W - cw) / 2f, cy = H - H * 0.08f - ch;
        rf.set(cx, cy, cx + cw, cy + ch);
        fill.setColor(0x59281432);
        c.drawRoundRect(rf, H * 0.028f, H * 0.028f, fill);
        if (sc.art != null) {
            c.save();
            Path p = clipPath; p.reset();
            RectF r = clipRect; r.set(cx + pad, cy + pad, cx + pad + a, cy + pad + a);
            p.addRoundRect(r, H * 0.014f, H * 0.014f, Path.Direction.CW);
            c.clipPath(p);
            centerCropSrc(sc.art);
            bmp.setAlpha(255);
            c.drawBitmap(sc.art, rs, r, bmp);
            c.restore();
        }
        float tx = cx + pad + a + pad;
        tp.setTypeface(bold);
        tp.setTextSize(H * 0.031f);
        tp.setColor(0xFFFFFFFF);
        c.drawText(tt, tx, cy + ch * 0.46f, tp);
        tp.setTypeface(regular);
        tp.setTextSize(H * 0.023f);
        tp.setColor(0xD9FFFFFF);
        c.drawText(ss, tx, cy + ch * 0.72f, tp);
    }

    private void drawBackground(Canvas c, Scene sc, int W, int H) {
        if (sc.bg != null) {
            int bw = sc.bg.getWidth(), bh = sc.bg.getHeight();
            float want = (float) H / W;
            int sh = Math.min(bh, Math.round(bw * want));
            rs.set(0, (bh - sh) / 2, bw, (bh - sh) / 2 + sh);
            rf.set(0, 0, W, H);
            bmp.setAlpha(255);
            c.drawBitmap(sc.bg, rs, rf, bmp);
            fill.setShader(Shaders.lin(0, 0, 0, H, 0x8C000000, 0xC8000000));
            c.drawRect(0, 0, W, H, fill);
            fill.setShader(Shaders.rad(W / 2f, H / 2f, W * 0.75f, 0x00000000, 0x80000000));
            c.drawRect(0, 0, W, H, fill);
            fill.setShader(null);
        } else {
            c.drawColor(0xFF101010);
            int a = (sc.accent & 0x00FFFFFF) | 0x30000000;
            fill.setShader(Shaders.rad(W * 0.25f, H * 0.4f, W * 0.7f, a, 0x00000000));
            c.drawRect(0, 0, W, H, fill);
            fill.setShader(null);
        }
    }

    private long partyNow;

    private void drawArt(Canvas c, Scene sc, float x, float y, float A, boolean paused) {
        boolean pulse = theme == Ambiance.T_PARTY && !paused;
        if (pulse) { float k = 1f + 0.02f * Scenes2.beat(partyNow / 1000.0); c.save(); c.scale(k, k, x + A / 2f, y + A / 2f); }
        float rad = A * 0.022f;
        Bitmap sh = DiscArt.shadow("sq", (int) A, rad);
        float pad = (sh.getWidth() - A) / 2f;
        bmp.setAlpha(255);
        c.drawBitmap(sh, x - pad, y - pad + A * 0.025f, bmp);

        c.save();
        Path p = clipPath; p.reset();
        rf.set(x, y, x + A, y + A);
        p.addRoundRect(rf, rad, rad, Path.Direction.CW);
        c.clipPath(p);
        if (sc.art != null) {
            centerCropSrc(sc.art);
            c.drawBitmap(sc.art, rs, rf, bmp);
        } else {
            fill.setShader(Shaders.lin(x, y, x + A, y + A, 0xFF2C2C2C, 0xFF1A1A1A));
            c.drawRect(rf, fill);
            fill.setShader(null);
            resetTp();
            tp.setAntiAlias(true);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(A * 0.32f);
            tp.setColor(0x55FFFFFF);
            String g = sc.st != null && sc.st.isRadio ? "📻" : "♪";
            c.drawText(g, x + A / 2f, y + A / 2f + A * 0.11f, tp);
        }
        if (paused) {
            fill.setColor(0x73000000);
            c.drawRect(rf, fill);
        }
        c.restore();
        if (pulse) c.restore();
    }

    private void centerCropSrc(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), s = Math.min(w, h);
        rs.set((w - s) / 2, (h - s) / 2, (w - s) / 2 + s, (h - s) / 2 + s);
    }

    private void drawVinyl(Canvas c, Scene sc, float x, float y, float D) {
        int d = (int) D;
        if (sc.disc == null || sc.disc.getWidth() != d || sc.discStyle != vinylStyle) {
            sc.disc = DiscArt.makeDisc(sc.art, sc.accent, sc.palette, sc.st, vinylStyle, d);
            sc.discStyle = vinylStyle;
        }
        Bitmap sh = DiscArt.shadow("ci", d, 0);
        float pad = (sh.getWidth() - D) / 2f;
        bmp.setAlpha(255);
        c.drawBitmap(sh, x - pad, y - pad + D * 0.02f, bmp);
        c.save();
        c.rotate(vinylAngle, x + D / 2f, y + D / 2f);
        c.drawBitmap(sc.disc, x, y, bmp);
        c.restore();
        if (sheen == null || sheen.getWidth() != d) sheen = DiscArt.makeSheen(d);
        c.drawBitmap(sheen, x, y, bmp);
    }

    // ---------------------------------------------------------------- lyrics view without lyrics

    private boolean hasLyrics(Scene sc) {
        Lyrics.Result l = sc.lyr;
        return lyricsMode != 2 && l != null && !l.notFound && !l.instrumental && !l.lines.isEmpty();
    }

    /** Big centred cover (optionally with the record sliding out of it), title and progress below. */
    private void drawNoLyrics(Canvas c, Scene sc, String key, int W, int H, boolean paused) {
        float s = H / 720f;
        float A = (noLyricsStyle == 1 ? 420f : 440f) * s;
        float groupW = noLyricsStyle == 1 ? 640f * s : A;
        float gx = (W - groupW) / 2f, gy = (noLyricsStyle == 1 ? 60f : 56f) * s;
        if (noLyricsStyle == 1) {
            float D = 400f * s;
            drawVinyl(c, sc, gx + 290f * s, gy + 10f * s, D);
        }
        drawArt(c, sc, gx, gy, A, paused);
        int tw = (int) (W * 0.7f);
        buildLayouts(sc, key + "|nolyr", tw, H, Layout.Alignment.ALIGN_CENTER, 1);
        float y = gy + A + 26f * s;
        float x = (W - tw) / 2f;
        y = drawLayout(c, sc.title, x, y) + 6f * s;
        y = drawLayout(c, sc.artist, x, y) + 18f * s;
        float pw = 420f * s;
        drawProgress(c, sc, (W - pw) / 2f, y, pw, H, true);
    }


    // ---------------------------------------------------------------- text

    private void buildLayouts(Scene sc, String key, int width, int H, Layout.Alignment al, int titleLines) {
        if (key.equals(sc.layoutKey)) return;
        sc.layoutKey = key;
        TrackState st = sc.st;
        boolean big = mode == MODE_CLASSIC || mode == MODE_ILLUSTRATED;
        boolean small = mode == MODE_LYRICS;

        String lab = st.roomName;
        if (theme != Ambiance.T_NORMAL && themeName.length() > 0) lab = T.t("Ambiance ") + themeName + "  ·  " + lab;
        else if (st.source.length() > 0) lab += "  ·  " + st.source;
        if (st.transport == TrackState.PAUSED) lab = T.t("En pause  ·  ") + lab;
        sc.label = Draw.layout(lab.toUpperCase(T.locale()), medium, H * 0.024f, theme == Ambiance.T_SNOW ? 0xFFF2C66B : ink(0xA6FFFFFF), width, 1, al, 0.14f);

        boolean noLyr = key.endsWith("|nolyr");
        if (noLyr) { big = false; small = false; }
        String title = st.title.length() > 0 ? st.title : (st.isLineIn ? T.t("Entrée ligne") : T.t("Titre inconnu"));
        float ts = big ? H * 0.068f : (small ? H * 0.036f : (noLyr ? H * 0.05f : H * 0.058f));
        if (big && title.length() > 34) ts = H * 0.056f;
        sc.title = Draw.layout(title, bold, ts, ink(0xFFFFFFFF), width, titleLines, al, -0.01f);

        String artist = st.artist;
        if (artist.length() == 0 && st.isRadio && st.album.length() > 0) artist = st.album;
        sc.artist = Draw.layout(artist, regular, big ? H * 0.042f : (small ? H * 0.028f : (noLyr ? H * 0.032f : H * 0.036f)), ink(0xE6FFFFFF), width, 1, al, 0f);

        String album = st.album;
        if (album.equals(artist)) album = "";
        sc.album = big && album.length() > 0 ? Draw.layout(album, light, H * 0.032f, ink(0x99FFFFFF), width, 1, al, 0f) : null;
    }

    private float drawLayout(Canvas c, StaticLayout l, float x, float y) {
        if (l == null) return y;
        c.save();
        c.translate(x, y);
        l.draw(c);
        c.restore();
        return y + l.getHeight();
    }

    // ---------------------------------------------------------------- progress

    private void drawProgress(Canvas c, Scene sc, float x, float y, float w, int H, boolean centered) {
        TrackState st = sc.st;
        float bh = Math.max(3f, H * 0.0065f);
        resetTp();
        tp.setAntiAlias(true);
        if (st.isLineIn || hideProgress) return;
        if (st.durationSec <= 0) {
            // Live radio: small pill instead of a progress bar.
            tp.setTypeface(medium);
            tp.setTextSize(H * 0.022f);
            tp.setLetterSpacing(0.15f);
            String s = "● EN DIRECT";
            float tw = tp.measureText(s);
            float px = centered ? x + (w - tw) / 2f - H * 0.02f : x;
            rf.set(px, y, px + tw + H * 0.04f, y + H * 0.045f);
            fill.setColor(ink(0x26FFFFFF));
            c.drawRoundRect(rf, rf.height() / 2, rf.height() / 2, fill);
            tp.setColor(acc(sc));
            c.drawText(s, px + H * 0.02f, y + H * 0.031f, tp);
            return;
        }
        long pos = displayPositionMs(st);
        float frac = Math.max(0f, Math.min(1f, pos / (st.durationSec * 1000f)));
        rf.set(x, y, x + w, y + bh);
        fill.setColor(ink(0x33FFFFFF));
        c.drawRoundRect(rf, bh / 2, bh / 2, fill);
        rf.set(x, y, x + Math.max(bh, w * frac), y + bh);
        fill.setColor(acc(sc));
        c.drawRoundRect(rf, bh / 2, bh / 2, fill);

        tp.setTypeface(regular);
        tp.setTextSize(H * 0.024f);
        tp.setColor(ink(0x99FFFFFF));
        float ty = y + bh + H * 0.036f;
        tp.setTextAlign(Paint.Align.RIGHT);                    // only the remaining time
        c.drawText("-" + fmt(Math.max(0, st.durationSec - pos / 1000)), x + w, ty, tp);
        tp.setTextAlign(Paint.Align.LEFT);
    }

    private static String fmt(long s) {
        long m = s / 60, r = s % 60;
        if (m >= 60) return (m / 60) + ":" + two(m % 60) + ":" + two(r);
        return m + ":" + two(r);
    }

    private static String two(long v) { return v < 10 ? "0" + v : String.valueOf(v); }

    // ---------------------------------------------------------------- lyrics

    private boolean lyricsAnimating;

    private void drawLyrics(Canvas c, Scene sc, float x, float w, int H) {
                resetTp();
        tp.setAntiAlias(true);
        tp.setTypeface(medium);
        tp.setTextSize(H * 0.04f);
        tp.setColor(0x80FFFFFF);
        float midY = H * 0.5f;
        int lw = (int) w;
        if (sc.lyrLayouts == null || sc.lyrLayoutsW != lw) {
            sc.lyrLayouts = new ArrayList<StaticLayout>();
            sc.lyrLayoutsW = lw;
            for (Lyrics.Line ln : sc.lyr.lines) {
                String s = ln.text.length() == 0 ? "♪" : ln.text;
                sc.lyrLayouts.add(Draw.layout(s, bold, H * 0.052f, ink(0xFFFFFFFF), lw, 4, Layout.Alignment.ALIGN_NORMAL, -0.01f));
            }
            sc.lyrScroll = Float.NaN;
        }
        float gap = H * 0.03f;
        long lpos = sc.st.positionMs() - lyricsOffset;
        int idx = sc.lyr.indexAt(lpos);
        float target = 0, acc = 0;
        float[] tops = new float[sc.lyrLayouts.size()];
        for (int i = 0; i < sc.lyrLayouts.size(); i++) {
            tops[i] = acc;
            if (i == Math.max(0, idx)) target = acc + sc.lyrLayouts.get(i).getHeight() / 2f;
            acc += sc.lyrLayouts.get(i).getHeight() + gap;
        }
        if (idx < 0) target -= H * 0.12f;
        if (Float.isNaN(sc.lyrScroll)) sc.lyrScroll = target;
        float diff = target - sc.lyrScroll;
        if (Math.abs(diff) > 0.5f) {
            sc.lyrScroll += diff * 0.14f;
            lyricsAnimating = true;
        } else {
            sc.lyrScroll = target;
        }

        c.save();
        c.clipRect(x - H * 0.05f, H * (clockEnabled ? 0.13f : 0.06f), x + w + H * 0.05f, H * 0.94f);
        for (int i = 0; i < sc.lyrLayouts.size(); i++) {
            StaticLayout l = sc.lyrLayouts.get(i);
            float top = midY + tops[i] - sc.lyrScroll;
            if (top > H || top + l.getHeight() < 0) continue;
            float centerDist = Math.abs(top + l.getHeight() / 2f - midY) / (H * 0.5f);
            int a;
            if (i == idx) a = 255;
            else a = (int) (255 * Math.max(0.06f, 0.42f - centerDist * 0.45f));
            if (!sc.lyr.synced && i != idx) a = (int) (a * 0.9f);
            float scale = i == idx ? 1f : 0.92f;
            Lyrics.Line ln = sc.lyr.lines.get(i);
            boolean karaoke = i == idx && lyricsMode == 0 && sc.lyr.synced && ln.text.length() > 0;
            if (karaoke) {
                // Unsung part dimmed, sung part bright: the fill sweeps through the words.
                float sung = ln.sungChars(lpos);
                int s1 = c.saveLayerAlpha(x - H * 0.05f, top - H * 0.02f, x + w + H * 0.05f, top + l.getHeight() + H * 0.02f, 105,
                        Canvas.ALL_SAVE_FLAG);
                c.translate(x, top);
                l.draw(c);
                c.restoreToCount(s1);
                if (sung > 0f) {
                    int len = ln.text.length();
                    int off = Math.min(len, (int) sung);
                    float frac = sung - off;
                    int li;
                    float fx;
                    if (off >= len) {
                        li = l.getLineCount() - 1;
                        fx = w + H;
                    } else {
                        li = l.getLineForOffset(off);
                        float x0 = l.getPrimaryHorizontal(off);
                        fx = x0 + frac * l.getPaint().measureText(ln.text.substring(off, off + 1));
                    }
                    int origColor = l.getPaint().getColor();
                    l.getPaint().setColor(karaokeColor);      // the sung part takes the chosen colour
                    c.save();
                    c.translate(x, top);
                    if (li > 0) {
                        c.save();
                        c.clipRect(-H, -H, w + H, l.getLineTop(li));
                        l.draw(c);
                        c.restore();
                    }
                    c.save();
                    c.clipRect(-H, l.getLineTop(li), fx, l.getLineBottom(li));
                    l.draw(c);
                    c.restore();
                    c.restore();
                    l.getPaint().setColor(origColor);
                }
                continue;
            }
            int s = c.saveLayerAlpha(x - H * 0.05f, top - H * 0.02f, x + w + H * 0.05f, top + l.getHeight() + H * 0.02f, a,
                    Canvas.ALL_SAVE_FLAG);
            c.translate(x, top);
            c.scale(scale, scale, 0, l.getHeight() / 2f);
            l.draw(c);
            c.restoreToCount(s);
        }
        c.restore();
        if (!sc.lyr.synced) {
            tp.setTextSize(H * 0.022f);
            tp.setColor(0x66FFFFFF);
            c.drawText(T.t("Défilement approximatif (paroles non synchronisées)"), x, H * 0.97f, tp);
        }
    }

    // ---------------------------------------------------------------- overlays

    private boolean drawOverlays(Canvas c, int W, int H, long now) {
        boolean anim = false;
        if (toast != null && now < toastUntil) {
            float a = Math.min(1f, (toastUntil - now) / 300f);
            resetTp();
            tp.setAntiAlias(true);
            tp.setTypeface(medium);
            tp.setTextSize(H * 0.032f);
            tp.setTextAlign(Paint.Align.CENTER);
            float tw = tp.measureText(toast);
            rf.set(W / 2f - tw / 2f - H * 0.035f, H * 0.05f, W / 2f + tw / 2f + H * 0.035f, H * 0.05f + H * 0.07f);
            fill.setColor(Color.argb((int) (190 * a), 20, 20, 20));
            c.drawRoundRect(rf, rf.height() / 2, rf.height() / 2, fill);
            tp.setColor(Color.argb((int) (255 * a), 255, 255, 255));
            c.drawText(toast, W / 2f, H * 0.05f + H * 0.047f, tp);
            anim = true;
        }
        if (seekPreviewMs >= 0 && seekHeld && cur.st != null && cur.st.durationSec > 0) {
            String txt = fmt(seekPreviewMs / 1000) + "  /  " + fmt(cur.st.durationSec);
            resetTp();
            tp.setAntiAlias(true);
            tp.setTypeface(bold);
            tp.setTextSize(H * 0.05f);
            tp.setTextAlign(Paint.Align.CENTER);
            float tw = tp.measureText(txt);
            rf.set(W / 2f - tw / 2f - H * 0.04f, H * 0.045f, W / 2f + tw / 2f + H * 0.04f, H * 0.045f + H * 0.09f);
            fill.setColor(0xCC000000);
            c.drawRoundRect(rf, rf.height() / 2, rf.height() / 2, fill);
            tp.setColor(0xFFFFFFFF);
            c.drawText(txt, W / 2f, H * 0.045f + H * 0.064f, tp);
            anim = true;
        }
        if (notice != null && now < noticeUntil) {
            float cw = W * 0.56f, pad = H * 0.03f;
            StaticLayout body = Draw.layout(noticeBody, regular, H * 0.026f, 0xE6FFFFFF, (int) (cw - 2 * pad - H * 0.05f), noticeLines,
                    Layout.Alignment.ALIGN_NORMAL, 0f);
            float ch = pad * 2 + H * 0.04f + H * 0.012f + body.getHeight();
            float cx = (W - cw) / 2f, cy = noticeSticky ? Math.max(H * 0.04f, (noticeLines > 6 ? H * 0.5f : H * 0.30f) - ch / 2f) : H - H * 0.06f - ch;
            rf.set(cx, cy, cx + cw, cy + ch);
            fill.setColor(0xF0201418);
            c.drawRoundRect(rf, H * 0.02f, H * 0.02f, fill);
            fill.setColor(0xFFE8A33A);
            c.drawCircle(cx + pad + H * 0.018f, cy + pad + H * 0.02f, H * 0.018f, fill);
            resetTp();
            tp.setAntiAlias(true);
            tp.setTypeface(bold);
            tp.setTextSize(H * 0.024f);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setColor(0xFF201418);
            c.drawText("!", cx + pad + H * 0.018f, cy + pad + H * 0.029f, tp);
            tp.setTextAlign(Paint.Align.LEFT);
            tp.setTextSize(H * 0.032f);
            tp.setColor(0xFFFFFFFF);
            c.drawText(notice, cx + pad + H * 0.05f, cy + pad + H * 0.032f, tp);
            c.save();
            c.translate(cx + pad + H * 0.05f, cy + pad + H * 0.04f + H * 0.012f);
            body.draw(c);
            c.restore();
            postDelayed(tick, 500);
        }
        if (flash != null && now < flashUntil) {
            float p = 1f - (flashUntil - now) / 700f;
            float a = p < 0.2f ? p / 0.2f : 1f - (p - 0.2f) / 0.8f;
            float R = H * (0.09f + 0.02f * p);
            fill.setColor(Color.argb((int) (150 * a), 0, 0, 0));
            c.drawCircle(W / 2f, H / 2f, R, fill);
            fill.setColor(Color.argb((int) (255 * a), 255, 255, 255));
            drawGlyph(c, flash, W / 2f, H / 2f, R * 0.42f);
            anim = true;
        }
        return anim;
    }

    /** Transport icons drawn as shapes (no font/emoji dependency). kind: play, pause, next, prev. */
    private final Path glyphPath = new Path(), clipPath = new Path();
    private final RectF clipRect = new RectF();

    private void drawGlyph(Canvas c, String kind, float cx, float cy, float s) {
        Path p = glyphPath; p.reset();
        if ("pause".equals(kind)) {
            float bw = s * 0.42f, gap = s * 0.36f;
            rf.set(cx - gap / 2 - bw, cy - s, cx - gap / 2, cy + s);
            c.drawRoundRect(rf, bw * 0.2f, bw * 0.2f, fill);
            rf.set(cx + gap / 2, cy - s, cx + gap / 2 + bw, cy + s);
            c.drawRoundRect(rf, bw * 0.2f, bw * 0.2f, fill);
            return;
        }
        if ("play".equals(kind)) {
            p.moveTo(cx - s * 0.7f, cy - s);
            p.lineTo(cx + s, cy);
            p.lineTo(cx - s * 0.7f, cy + s);
            p.close();
            c.drawPath(p, fill);
            return;
        }
        float dir = "next".equals(kind) ? 1f : -1f;
        float h = s * 0.8f;
        for (int i = 0; i < 2; i++) {
            float ox = cx + dir * (i == 0 ? -s * 0.85f : -s * 0.05f);
            p.reset();
            p.moveTo(ox, cy - h);
            p.lineTo(ox + dir * s * 0.8f, cy);
            p.lineTo(ox, cy + h);
            p.close();
            c.drawPath(p, fill);
        }
        float bx = cx + dir * s * 0.8f;
        rf.set(Math.min(bx, bx + dir * s * 0.18f), cy - h, Math.max(bx, bx + dir * s * 0.18f), cy + h);
        c.drawRect(rf, fill);
    }

    /** Paint.reset() does not reliably restore the text alignment on every TV: set everything explicitly. */
    private void resetTp() {
        tp.reset();
        tp.setAntiAlias(true);
        tp.setTextAlign(Paint.Align.LEFT);
        tp.setLetterSpacing(0f);
        tp.setShader(null);
        tp.setStyle(Paint.Style.FILL);
    }
}
