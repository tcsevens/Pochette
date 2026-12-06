package app.pochette.tv.party;

import app.pochette.tv.R;
import app.pochette.tv.core.LocalNet;
import app.pochette.tv.core.QrCode;
import app.pochette.tv.core.T;
import app.pochette.tv.core.WebI18n;
import app.pochette.tv.roles.Game;
import app.pochette.tv.roles.Pack;
import app.pochette.tv.roles.Room;
import app.pochette.tv.roles.RoomServer;
import app.pochette.tv.roles.Rules;
import app.pochette.tv.roles.Theme;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * « Les Consiglieri », hidden-role game where the TV is the board and the game master (screens of the validated
 * mockups: lobby with the Riservato card, cards, eyes-closed ritual, board v3, moments of speech, reveals, end).
 * Rules live in {@link Room} / {@link Game}; phones talk to {@link RoomServer}. The game is saved to a file at
 * every change, so leaving with HOME or a crash never loses the evening.
 */
public final class ConsiglieriView extends View {
    public interface Host {
        /** The view closed (game over or quit). */
        void consiglieriClosed();
        /** Roles were dealt: start the ambiance music, if one is chosen. */
        void consiglieriDealt();
        /**
         * Plays the sound at {@code url} (a WAV served by the game) on the Sonos, which lowers the music and brings it
         * back. Runs {@code fallback} (TV speaker) when no speaker can play it.
         */
        void consiglieriSound(String url, Runnable fallback);
    }

    // palette: the colour roles of the theme (names from the first theme, Mafia)
    private int WOOD, WOOD2, RUNNER, BORDEAUX, CREAM, CREAM2, KRAFT, STAMP, BRASS, GOLD, MUTED, GREEN, KRAFT_BOARD, INK, ORANGE;

    private static final String SAVE = "consiglieri.save";

    // ritual steps
    private static final int R_EXPLAIN = 0, R_CLOSE = 1, R_WAIT = 5, R_CANDLE = 2, R_SHUT = 3, R_BIPS = 4;
    /** Ritual timing: countdown (eyes closed), wait before the long beep, candle, « Indics, fermez les yeux », 3 beeps, « Ouvrez les yeux ». */
    private static final long CLOSE_MS = 5000, WAIT_MS = 3000, CANDLE_MS = 9000, SHUT_MS = 3000, BIPS_MS = 3000, AWAKE_MS = 3500;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface sans = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Path path = new Path();
    private final RectF rf = new RectF();
    private Typeface serif, type, playfair;
    private byte[] serifBytes, typeBytes;

    private Host host;
    /** Themed texts (Mafia for now). */
    private Pack pack;
    private Room room;
    private RoomServer server;
    private String page;
    private int pageLang = -1;
    private int port;
    private String url = "";
    private boolean serverOk = true;

    // TV-only state
    private boolean qrOverlay, quitAsk;
    private int lobbySel = -1;              // -1: the start button, else a seat (OK removes it)
    private int ritual = R_EXPLAIN;
    private long ritualAt;
    private int bipsDone;
    /** Deliberation before a vote: the vote opens after VOTE_AFTER s, the card leaves the screen after PANEL_MS. */
    private static final int VOTE_AFTER = 5;
    private static final long PANEL_MS = 8000;
    private static final int RATE = 22050;
    private String lastSaved = "";
    private long lastSaveCheck, lastBot;
    private final Random botRnd = new Random();
    private Room.Stage lastStage;

    public ConsiglieriView(Context c) {
        super(c);
        setFocusable(false);
        setSoundEffectsEnabled(false);
        setVisibility(GONE);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        ThemeStore.init(c);
        playfair = font("consiglieri_serif.ttf", raw(R.raw.consiglieri_serif), Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC));
        setTheme("mafia");
    }

    // ------------------------------------------------------------------ theme

    /** Built-in themes, by id: the same .infiltrators files users import and export. */
    public static final String[] BUILT_IN = {"mafia", "lutins"};
    private Theme theme;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();

    /** Dresses the game in a theme (built-in id); an unknown or broken theme falls back to Mafia. */
    public void setTheme(String id) {
        if (theme != null && theme.id.equals(id) && themeStamp == ThemeStore.stamp(id)) return;   // edited since: reload
        Theme t;
        byte[] b = ThemeStore.bytes(id);
        try { t = Theme.read(b != null ? b : raw(R.raw.theme_mafia)); }
        catch (IllegalArgumentException e) { t = Theme.read(raw(R.raw.theme_mafia)); }
        themeStamp = ThemeStore.stamp(id);
        applyTheme(t);
    }
    private long themeStamp;

    public String themeId() { return theme.id; }

    /** The opening story of the current theme. */
    public String story() { pack.lang(T.locale().getLanguage()); return pack.s("story"); }

    private void applyTheme(Theme t) {
        theme = t;
        pack = t.pack;
        pack.lang(T.locale().getLanguage());
        WOOD = t.color("bg"); WOOD2 = t.color("bg2"); RUNNER = t.color("runner"); BORDEAUX = t.color("band");
        CREAM = t.color("text"); CREAM2 = t.color("paper"); KRAFT = t.color("kraft"); STAMP = t.color("stamp");
        BRASS = t.color("metal"); GOLD = t.color("accent"); MUTED = t.color("muted"); GREEN = t.color("good");
        KRAFT_BOARD = t.color("bad"); INK = t.color("ink"); ORANGE = t.color("alert");
        setBackgroundColor(WOOD);               // never see-through, even between two frames
        serifBytes = fontBytes(t.titleFont);
        typeBytes = fontBytes(t.typeFont);
        serif = t.titleFont.equals("consiglieri_serif") ? playfair
                : serifBytes != null ? font(t.titleFont + ".ttf", serifBytes, playfair) : Typeface.create("sans-serif", Typeface.BOLD);
        type = typeBytes != null ? font(t.typeFont + ".ttf", typeBytes, Typeface.MONOSPACE)
                : t.typeFont.equals("mono") ? Typeface.MONOSPACE : sans;
        for (Bitmap b : bitmaps.values()) if (b != null) b.recycle();
        bitmaps.clear();
        invalidate();
    }

    private byte[] fontBytes(String id) {
        if (id.equals("consiglieri_serif")) return raw(R.raw.consiglieri_serif);
        if (id.equals("consiglieri_type")) return raw(R.raw.consiglieri_type);
        if (id.equals("lutins_title")) return raw(R.raw.lutins_title);
        return null;                            // a system font: nothing to send to the phones
    }

    /** The theme's picture for a slot, or null: the screen then draws its own (neutral) version. */
    private Bitmap img(String slot) {
        if (bitmaps.containsKey(slot)) return bitmaps.get(slot);
        byte[] b = theme.image(slot);
        Bitmap bm = null;
        if (b != null) try { bm = BitmapFactory.decodeByteArray(b, 0, b.length); } catch (Throwable ignored) { }
        bitmaps.put(slot, bm);
        return bm;
    }

    private boolean mafiaArt() { return theme.art.equals("mafia"); }

    /** The slot's picture over a rectangle of the 1920×1080 layout, cropped to fill, rounded corners; false without picture. */
    private boolean pic(String slot, float x0, float y0, float x1, float y1, float r) {
        Bitmap b = img(slot);
        if (b == null) return false;
        c.save();
        if (r > 0) {
            Path p = new Path();
            rf.set(X(x0), Y(y0), X(x1), Y(y1));
            p.addRoundRect(rf, r * s, r * s, Path.Direction.CW);
            c.clipPath(p);
        }
        picture(b, X(x0), Y(y0), X(x1), Y(y1));
        c.restore();
        return true;
    }

    /** A cut-out picture (icon) fitted in a square of the layout, faded by {@code a}; false without picture. */
    private boolean icon(String slot, float cx, float cy, float size, float a) {
        Bitmap b = img(slot);
        if (b == null) return false;
        float sc = size * s / Math.max(b.getWidth(), b.getHeight()), w = b.getWidth() * sc, h = b.getHeight() * sc;
        rf.set(X(cx) - w / 2, Y(cy) - h / 2, X(cx) + w / 2, Y(cy) + h / 2);
        fill.setShader(null); fill.setColor(0xFFFFFFFF); fill.setAlpha((int) (255 * Math.max(0, Math.min(1, a)))); fill.setFilterBitmap(true);
        c.drawBitmap(b, null, rf, fill);
        fill.setAlpha(255);
        return true;
    }

    /** Draws a slot's picture over a rectangle, cropped to fill it (centre kept). */
    private void picture(Bitmap b, float x0, float y0, float x1, float y1) {
        float sc = Math.max((x1 - x0) / b.getWidth(), (y1 - y0) / b.getHeight());
        float w = (x1 - x0) / sc, h = (y1 - y0) / sc;
        android.graphics.Rect src = new android.graphics.Rect((int) ((b.getWidth() - w) / 2), (int) ((b.getHeight() - h) / 2),
                (int) ((b.getWidth() + w) / 2), (int) ((b.getHeight() + h) / 2));
        rf.set(x0, y0, x1, y1);
        fill.setShader(null); fill.setColor(0xFFFFFFFF); fill.setFilterBitmap(true);
        c.drawBitmap(b, src, rf, fill);
    }

    public void setHost(Host h) { host = h; }

    /** The title font of Les Consiglieri, also used by the menu tiles. */
    public Typeface serif() { return playfair; }

    private Typeface lutinsTitle;
    /** Title font of Lutins &amp; Leprechauns (Mountains of Christmas), loaded the first time it is asked for. */
    public Typeface lutinsTitle() {
        if (lutinsTitle == null) lutinsTitle = font("lutins_title.ttf", raw(R.raw.lutins_title), playfair);
        return lutinsTitle;
    }

    /** Text of the pack. */
    private String P(String key) { return pack.s(key); }

    /** App sentence (translated by T) with the pack's words put in its {@code {@key}} slots. */
    private String X(String fr) { return pack.expand(T.t(fr)); }
    public boolean active() { return getVisibility() == VISIBLE; }

    // ------------------------------------------------------------------ saved game

    public static boolean hasSave(Context c) { return new File(c.getFilesDir(), SAVE).isFile(); }
    public static void dropSave(Context c) { new File(c.getFilesDir(), SAVE).delete(); }

    /** Theme of the saved game (older saves are Mafia), or null without a save. */
    public static String savedTheme(Context c) {
        File f = new File(c.getFilesDir(), SAVE);
        if (!f.isFile()) return null;
        try {
            byte[] b = readAll(new java.io.FileInputStream(f));
            String s = new String(b, 0, Math.min(b.length, 64), "UTF-8");
            return s.startsWith("theme:") && s.indexOf('\n') > 6 ? s.substring(6, s.indexOf('\n')) : "mafia";
        } catch (Exception e) {
            return null;
        }
    }

    /** New game (lobby). No timer before a vote: the table talks, the host's OK opens the vote. */
    public void start() {
        dropSave(getContext());
        room = new Room(new Random());
        room.setDeliberation(VOTE_AFTER, VOTE_AFTER);
        open(0);
    }

    /** Resumes the saved game; false when there is none or it cannot be read. */
    public boolean resume(int preferredPort) {
        try {
            File f = new File(getContext().getFilesDir(), SAVE);
            byte[] b = readAll(new java.io.FileInputStream(f));
            String s = new String(b, "UTF-8");
            if (s.startsWith("theme:")) {                           // the theme of the saved game, then the game
                setTheme(s.substring(6, s.indexOf('\n')));
                s = s.substring(s.indexOf('\n') + 1);
            } else setTheme("mafia");
            room = Room.load(s, new Random());
        } catch (Exception e) {
            return false;
        }
        open(preferredPort);
        return true;
    }

    private void open(int preferredPort) {
        lastSaved = "";
        qrOverlay = quitAsk = false;
        lobbySel = -1;
        lastStage = room.stage();
        ritual = R_EXPLAIN;
        if (page == null || pageLang != T.lang()) {        // the phone page follows the app language
            page = WebI18n.apply(text(R.raw.consiglieri_phone), text(R.raw.phone_i18n));
            pageLang = T.lang();
        }
        startServer(preferredPort);
        setKeepScreenOn(true);                  // a long discussion must not start the TV screensaver
        setVisibility(VISIBLE);
        postInvalidateOnAnimation();
    }

    private void startServer(int preferredPort) {
        if (server != null) server.stop();
        server = new RoomServer(room, page);
        if (serifBytes != null) server.addFile("serif.ttf", "font/ttf", serifBytes);
        if (typeBytes != null) server.addFile("type.ttf", "font/ttf", typeBytes);
        pack.lang(T.locale().getLanguage());
        try {
            server.addFile("pack.json", "application/json; charset=utf-8", pack.phoneJson().getBytes("UTF-8"));
            StringBuilder imgs = new StringBuilder();
            for (String slot : theme.imageSlots()) imgs.append(imgs.length() > 0 ? "," : "").append('"').append(slot).append('"');
            String look = "{\"colors\":" + theme.colorsJson() + ",\"images\":[" + imgs + "],\"art\":\"" + theme.art + "\"}";
            server.addFile("look.json", "application/json; charset=utf-8", look.getBytes("UTF-8"));
        } catch (Exception e) {
            app.pochette.tv.core.Journal.w("Rôles", "phone files: " + e.getMessage());
        }
        for (String slot : theme.imageSlots()) {                    // the phones show the theme's pictures too
            byte[] b = theme.image(slot);
            String ext = b.length > 3 && (b[0] & 0xFF) == 0x89 ? "image/png" : b.length > 12 && b[8] == 'W' ? "image/webp" : "image/jpeg";
            server.addFile("img/" + slot, ext, b);
        }
        server.addFile("bip-long.wav", "audio/wav", wav(tone(1200, 660, 0)));
        server.addFile("bip-3.wav", "audio/wav", wav(threeBeeps()));
        serverOk = server.start(preferredPort > 0 ? preferredPort : RoomServer.FIRST_PORT);
        port = serverOk ? server.port() : 0;
        url = serverOk ? server.url(LocalNet.ip()) : "";
    }

    /** Port of the phone page, to get the same address back after a resume. */
    public int port() { return port; }

    /** App goes to the background (HOME, screen off): save, free the port. The view stays as it is. */
    public void pause() {
        if (room == null) return;
        saveNow();
        if (server != null) server.stop();
        server = null;
    }

    /** Back in the app: the phones find the table again (same port when possible). */
    public void wake() {
        if (room == null || !active() || server != null) return;
        startServer(port);
        invalidate();
    }

    /** Leaves the game; the saved file stays unless the game is over. */
    public void close() {
        if (room != null) {
            if (room.stage() == Room.Stage.PLAY && room.game().phase() == Game.Phase.OVER) dropSave(getContext());
            else saveNow();
        }
        if (server != null) server.stop();
        server = null;
        room = null;
        setKeepScreenOn(false);
        setVisibility(GONE);
        if (host != null) host.consiglieriClosed();
    }

    private void saveNow() {
        if (room == null) return;
        if (room.stage() == Room.Stage.LOBBY) { dropSave(getContext()); lastSaved = ""; return; }   // nothing to keep yet
        if (room.stage() == Room.Stage.PLAY && room.game().phase() == Game.Phase.OVER) { dropSave(getContext()); return; }
        String s = room.save();
        if (s.equals(lastSaved)) return;
        try {
            File tmp = new File(getContext().getFilesDir(), SAVE + ".tmp");
            FileOutputStream o = new FileOutputStream(tmp);
            o.write(("theme:" + theme.id + "\n" + s).getBytes("UTF-8"));
            o.getFD().sync();
            o.close();
            if (tmp.renameTo(new File(getContext().getFilesDir(), SAVE))) lastSaved = s;
        } catch (Exception e) {
            app.pochette.tv.core.Journal.w("Rôles", "save: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ keys

    public void handleKey(int code) {
        if (room == null) return;
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean back = code == KeyEvent.KEYCODE_BACK;
        boolean left = code == KeyEvent.KEYCODE_DPAD_LEFT, right = code == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean up = code == KeyEvent.KEYCODE_DPAD_UP, down = code == KeyEvent.KEYCODE_DPAD_DOWN;
        invalidate();
        if (quitAsk) {
            if (ok) { quitAsk = false; close(); }
            else if (back) quitAsk = false;
            return;
        }
        if (room.pendingClaim() >= 0) {                     // a phone asks for a seat: the table decides
            if (ok) room.answerClaim(true);
            else if (back) room.answerClaim(false);
            return;
        }
        if (qrOverlay) { if (back || ok || left) qrOverlay = false; return; }
        Room.Stage st = room.stage();
        if (st == Room.Stage.PLAY && room.game().phase() == Game.Phase.OVER) {
            if (ok || back) close();
            return;
        }
        if (back) { quitAsk = true; return; }
        if (st == Room.Stage.LOBBY) {
            int n = room.seats();
            if (down && n > 0 && lobbySel < 0) lobbySel = 0;
            else if (up && lobbySel < 0) room.addBot();             // fictitious player, to test with few phones
            else if (up) lobbySel = -1;
            else if (left && lobbySel > 0) lobbySel--;
            else if (right && lobbySel >= 0 && lobbySel < n - 1) lobbySel++;
            else if (ok) {
                if (lobbySel >= 0 && lobbySel < n) { room.kick(lobbySel); lobbySel = Math.min(lobbySel, room.seats() - 1); }
                else if (room.start()) { saveNow(); if (host != null) host.consiglieriDealt(); }
            }
            return;
        }
        if (left) { qrOverlay = true; return; }
        if (st == Room.Stage.RITUAL) {
            if (ok && ritual == R_EXPLAIN) setRitual(R_CLOSE);
            return;
        }
        if (st != Room.Stage.PLAY || !ok) return;
        if (room.showingReveal() || room.showingExplain() || room.showingExile() >= 0) { room.tvContinue(); return; }
        if (room.game().phase() == Game.Phase.VOTE && !room.voteOpen()) room.openVoteNow();
    }

    // ------------------------------------------------------------------ ritual

    private void setRitual(int r) {
        ritual = r;
        ritualAt = SystemClock.uptimeMillis();
        bipsDone = 0;
        if (r == R_CANDLE) sound("bip-long.wav", tone(1200, 660, 600));   // the long beep: informants open their eyes
        if (r == R_BIPS) sound("bip-3.wav", threeBeeps());
    }

    /** PCM of a soft sine beep of {@code ms} at {@code hz}, after {@code leadMs} of silence. */
    private static short[] tone(int ms, double hz, int leadMs) {
        int lead = RATE * leadMs / 1000, n = RATE * ms / 1000;
        short[] pcm = new short[lead + n];
        double len = ms / 1000.0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double env = Math.min(1.0, t * 100) * Math.min(1.0, (len - t) * 25);
            pcm[lead + i] = (short) (Math.sin(2 * Math.PI * hz * t) * env * 0.6 * 32767);
        }
        return pcm;
    }

    /** Three short beeps one second apart (one clip: the Sonos keeps the rhythm). */
    private static short[] threeBeeps() {
        short[] out = new short[RATE * 23 / 10];
        short[] b = tone(300, 880, 0);
        for (int k = 0; k < 3; k++) System.arraycopy(b, 0, out, k * RATE, b.length);
        return out;
    }

    private static byte[] wav(short[] pcm) {
        int data = pcm.length * 2;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + data).put("WAVE".getBytes()).put("fmt ".getBytes()).putInt(16)
         .putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16)
         .put("data".getBytes()).putInt(data);
        for (short v : pcm) b.putShort(v);
        return b.array();
    }

    /** Sound of the ritual: on the Sonos (music lowered during the clip), else on the TV. */
    private void sound(String file, final short[] tvPcm) {
        Runnable tv = new Runnable() { @Override public void run() { playOnTv(tvPcm); } };
        if (host != null && serverOk && url.length() > 0) host.consiglieriSound(url + "f/" + file, tv);
        else new Thread(tv, "consiglieri-beep").start();
    }

    /** TV speaker, like the kitchen-timer chime (alarm stream). Runs on a worker thread. */
    private static void playOnTv(short[] pcm) {
        AudioTrack t = null;
        try {
            t = new AudioTrack(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    pcm.length * 2, AudioTrack.MODE_STATIC, 0);
            t.write(pcm, 0, pcm.length);
            t.play();
            Thread.sleep(pcm.length * 1000L / RATE + 200);
        } catch (Exception ignored) {
        } finally {
            try { if (t != null) t.release(); } catch (Exception ignored) { }
        }
    }

    private void tickRitual() {
        long t = SystemClock.uptimeMillis() - ritualAt;
        if (ritual == R_CLOSE && t >= CLOSE_MS) setRitual(R_WAIT);
        else if (ritual == R_WAIT && t >= WAIT_MS) setRitual(R_CANDLE);
        else if (ritual == R_CANDLE && t >= CANDLE_MS) setRitual(R_SHUT);
        else if (ritual == R_SHUT && t >= SHUT_MS) setRitual(R_BIPS);
        else if (ritual == R_BIPS) {
            bipsDone = (int) Math.min(3, t / 1000 + 1);
            if (t >= BIPS_MS + AWAKE_MS) { room.ritualDone(); ritual = R_EXPLAIN; }   // « Ouvrez les yeux » stays a moment
        }
    }

    // ------------------------------------------------------------------ drawing helpers

    private float s;
    private int W, H;
    private Canvas c;

    private float X(float x) { return W / 2f + (x - 960) * s; }
    private float Y(float y) { return y * s; }

    /** French typography: no line break before ? ! : ; » */
    private static String nb(String t) {
        return t.replace(" ?", "\u00A0?").replace(" !", "\u00A0!").replace(" :", "\u00A0:").replace(" ;", "\u00A0;");
    }

    private void txt(String t, float x, float y, float size, int color, Typeface tf, Paint.Align a) {
        tp.setTypeface(tf); tp.setTextSize(size * s); tp.setColor(color); tp.setTextAlign(a);
        c.drawText(t, X(x), Y(y), tp);
    }

    /** Text fitted to {@code maxW} design pixels (shrinks, never below 20). */
    private void fit(String t, float x, float y, float size, float maxW, int color, Typeface tf, Paint.Align a) {
        fit(t, x, y, size, maxW, color, tf, a, 20);
    }

    private void fit(String t, float x, float y, float size, float maxW, int color, Typeface tf, Paint.Align a, float min) {
        tp.setTypeface(tf); tp.setTextSize(size * s);
        float w = tp.measureText(t);
        if (w > maxW * s) size = Math.max(Math.min(min, size), size * maxW * s / w);
        txt(t, x, y, size, color, tf, a);
    }

    private float wrap(String t, float x, float y, float w, float size, int color, Typeface tf, Layout.Alignment al) {
        t = nb(t);
        tp.setTypeface(tf); tp.setTextSize(size * s); tp.setColor(color); tp.setTextAlign(Paint.Align.LEFT);
        StaticLayout l = StaticLayout.Builder.obtain(t, 0, t.length(), tp, Math.max(1, (int) (w * s))).setAlignment(al)
                .setIncludePad(false).setLineSpacing(0f, 1.12f).build();
        c.save(); c.translate(X(x), Y(y)); l.draw(c); c.restore();
        return l.getHeight() / s;
    }

    private void rect(float x0, float y0, float x1, float y1, int color) {
        fill.setShader(null); fill.setColor(color);
        c.drawRect(X(x0), Y(y0), X(x1), Y(y1), fill);
    }

    private void rrect(float x0, float y0, float x1, float y1, float r, int color) {
        fill.setShader(null); fill.setColor(color);
        rf.set(X(x0), Y(y0), X(x1), Y(y1));
        c.drawRoundRect(rf, r * s, r * s, fill);
    }

    private void frame(float x0, float y0, float x1, float y1, float r, float w, int color) {
        line.setColor(color); line.setStrokeWidth(w * s);
        rf.set(X(x0), Y(y0), X(x1), Y(y1));
        c.drawRoundRect(rf, r * s, r * s, line);
    }

    private void circle(float x, float y, float r, int color) {
        fill.setShader(null); fill.setColor(color);
        c.drawCircle(X(x), Y(y), r * s, fill);
    }

    private void ring(float x, float y, float r, float w, int color) {
        line.setColor(color); line.setStrokeWidth(w * s);
        c.drawCircle(X(x), Y(y), r * s, line);
    }

    private void diamond(float x, float y, float r, int color) {
        path.reset();
        path.moveTo(X(x), Y(y - r)); path.lineTo(X(x + r), Y(y)); path.lineTo(X(x), Y(y + r)); path.lineTo(X(x - r), Y(y)); path.close();
        fill.setShader(null); fill.setColor(color);
        c.drawPath(path, fill);
    }

    private static int alpha(int color, float a) {
        int al = Math.max(0, Math.min(255, (int) (((color >>> 24) & 0xFF) * a)));
        return (color & 0x00FFFFFF) | (al << 24);
    }

    private String name(int seat) { return seat >= 0 && seat < room.seats() ? room.name(seat) : "?"; }

    // ------------------------------------------------------------------ frame

    @Override protected void onDraw(Canvas canvas) {
        if (room == null) return;
        c = canvas;
        W = getWidth(); H = getHeight(); s = Math.min(H / 1080f, W / 1920f);
        synchronized (room) {                // the phones change the room from the server threads
            try {
                drawFrame();
            } catch (RuntimeException e) {
                // a phone changed the game between two reads: the next frame is consistent
            }
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastSaveCheck > 1000) { lastSaveCheck = now; saveNow(); }
        if (now - lastBot > 1300 && room != null) { lastBot = now; room.botStep(botRnd); }
        postInvalidateDelayed(33);
    }

    private void drawFrame() {
        Room.Stage st = room.stage();
        if (st != lastStage) {
            if (st == Room.Stage.RITUAL) ritual = R_EXPLAIN;
            lastStage = st;
        }
        table();
        if (!serverOk) {
            txt(T.t("Impossible de démarrer la page pour téléphone"), 960, 520, 40, CREAM, serif, Paint.Align.CENTER);
            txt(T.t("RETOUR pour quitter"), 960, 590, 28, MUTED, sans, Paint.Align.CENTER);
            if (quitAsk) drawQuit();
            return;
        }
        if (st == Room.Stage.LOBBY) drawLobby();
        else if (st == Room.Stage.CARDS) drawCards();
        else if (st == Room.Stage.RITUAL) { tickRitual(); drawRitual(); }
        else if (room.game().phase() == Game.Phase.OVER) drawEnd();
        else { endAt = 0; drawPlay(); }
        if (qrOverlay) drawQrOverlay();
        if (room.pendingClaim() >= 0) drawClaim();
        if (quitAsk) drawQuit();
    }

    /** Dark wood under a warm lamp. */
    private void table() {
        Bitmap bg = img("table");
        if (bg != null) { picture(bg, 0, 0, W, H); return; }
        fill.setShader(new LinearGradient(0, 0, 0, H, WOOD2, WOOD, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, fill);
        fill.setShader(null);
        line.setStrokeWidth(2 * s);
        for (int i = 0; i < 26; i++) {                      // wood grain
            float y = (i * 43 + (i * i * 7) % 29) * s;
            line.setColor(0x10000000 | (i % 3 == 0 ? 0x00140800 : 0x003A1E10));
            c.drawLine(0, y, W, y + ((i % 5) - 2) * 6 * s, line);
        }
        fill.setShader(new RadialGradient(W / 2f, H * 0.42f, Math.max(W, H) * 0.62f, 0x26FFD8A0, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, fill);
        fill.setShader(null);
    }

    /** A colour three times darker: the night of a theme. */
    private static int darker(int c) { return 0xFF000000 | (((c >> 16) & 0xFF) / 3 << 16) | (((c >> 8) & 0xFF) / 3 << 8) | ((c & 0xFF) / 3); }

    private void dim(float a) {
        fill.setShader(null); fill.setColor(alpha(mafiaArt() ? 0xFF0C0604 : darker(WOOD), a));
        c.drawRect(0, 0, W, H, fill);
    }

    /** Cream card with a bordeaux band: the frame of every announcement. */
    private void panel(float x0, float y0, float x1, float y1, String band) {
        rrect(x0 + 8, y0 + 12, x1 + 8, y1 + 12, 10, 0x66000000);
        rrect(x0, y0, x1, y1, 10, CREAM2);
        frame(x0 + 14, y0 + 14, x1 - 14, y1 - 14, 6, 3, BORDEAUX);
        frame(x0 + 22, y0 + 22, x1 - 22, y1 - 22, 4, 1.5f, BRASS);
        if (band != null) {
            rect(x0 + 14, y0 + 14, x1 - 14, y0 + 78, BORDEAUX);
            fit(band.toUpperCase(T.locale()), (x0 + x1) / 2, y0 + 58, 30, x1 - x0 - 80, GOLD, sansMedium, Paint.Align.CENTER);
        }
    }

    private void hint(String t) {
        if (qrOverlay || quitAsk || room.pendingClaim() >= 0) return;   // the overlay says what the keys do
        fit(t, 960, 1052, 24, 1700, MUTED, sans, Paint.Align.CENTER);
    }

    // ------------------------------------------------------------------ lobby

    private void drawLobby() {
        txt(P("title"), 120, 170, 86, CREAM, serif, Paint.Align.LEFT);
        rect(120, 196, 520, 199, BRASS);
        wrap(P("story"),
                120, 228, 860, 32, MUTED, sans, Layout.Alignment.ALIGN_NORMAL);
        int n = room.seats();
        txt(T.t("À table") + "  ·  " + n + " / " + Rules.MAX_PLAYERS, 120, 470, 34, GOLD, serif, Paint.Align.LEFT);
        for (int i = 0; i < Rules.MAX_PLAYERS; i++) {
            float x = 120 + (i % 5) * 176, y = 500 + (i / 5) * 132;
            if (i < n) {
                boolean sel = lobbySel == i;
                placeCard(x, y, 160, 104, room.name(i), sel ? T.t("OK : retirer") : room.isBot(i) ? T.t("fictif") : (room.connected(i) ? "" : T.t("hors ligne")), sel);
            } else {
                line.setPathEffect(new android.graphics.DashPathEffect(new float[]{10 * s, 8 * s}, 0));
                frame(x, y, x + 160, y + 104, 6, 2, 0x55CDB89A);
                line.setPathEffect(null);
            }
        }
        boolean can = room.canStart();
        String startText = can ? T.t("OK : distribuer les rôles") : T.t("Il faut entre 5 et 10 joueurs");
        float bx0 = 120, bx1 = 960;
        rrect(bx0, 790, bx1, 870, 8, lobbySel < 0 && can ? BORDEAUX : 0x40000000);
        frame(bx0, 790, bx1, 870, 8, 2, lobbySel < 0 ? GOLD : 0x55B8924A);
        fit(startText, (bx0 + bx1) / 2, 843, 34, 800, can ? CREAM : MUTED, sansMedium, Paint.Align.CENTER);
        // Riservato card with the QR code
        riservato(1180, 150, 620, T.t("Scannez pour prendre place"));
        hint(n > 0 ? T.t("▲ ajouter un joueur fictif (pour tester) · ▼ ◀ ▶ choisir un joueur, OK pour le retirer · RETOUR quitter")
                : T.t("Même Wi-Fi que la télé · ▲ ajouter un joueur fictif (pour tester) · RETOUR quitter"));
    }

    private void riservato(float x, float y, float w, String caption) {
        float h = w * 1.25f;
        rrect(x + 10, y + 14, x + w + 10, y + h + 14, 8, 0x66000000);
        rrect(x, y, x + w, y + h, 8, CREAM2);
        frame(x + 16, y + 16, x + w - 16, y + h - 16, 4, 2.5f, BORDEAUX);
        fit(P("lobby.card"), x + w / 2, y + 100, 64, w - 60, BORDEAUX, serif, Paint.Align.CENTER);
        diamond(x + w / 2, y + 128, 7, BRASS);
        rect(x + w / 2 - 120, y + 127, x + w / 2 - 20, y + 129, BRASS);
        rect(x + w / 2 + 20, y + 127, x + w / 2 + 120, y + 129, BRASS);
        float q = w - 220;
        qr(x + 110, y + 160, q);
        fit(caption, x + w / 2, y + 160 + q + 58, 32, w - 60, INK, sansMedium, Paint.Align.CENTER);
        fit(url.replace("http://", ""), x + w / 2, y + 160 + q + 100, 26, w - 60, 0xFF6A5040, type, Paint.Align.CENTER);
    }

    private boolean[][] qrCache;
    private String qrFor = "";

    private void qr(float x, float y, float size) {
        if (!url.equals(qrFor)) { qrCache = QrCode.encode(url); qrFor = url; }
        boolean[][] m = qrCache;
        if (m == null) return;
        int n = m.length;
        float q = size / (n + 4);
        rect(x, y, x + size, y + size, 0xFFFFFFFF);
        fill.setColor(0xFF1A0E08);
        for (int r = 0; r < n; r++) for (int k = 0; k < n; k++)
            if (m[r][k]) c.drawRect(X(x + (k + 2) * q), Y(y + (r + 2) * q), X(x + (k + 3) * q) + 0.5f, Y(y + (r + 3) * q) + 0.5f, fill);
    }

    /** Place card (name card at the table). */
    private void placeCard(float x, float y, float w, float h, String name, String sub, boolean selected) {
        rrect(x + 4, y + 6, x + w + 4, y + h + 6, 6, 0x55000000);
        rrect(x, y, x + w, y + h, 6, CREAM);
        frame(x + 6, y + 6, x + w - 6, y + h - 6, 4, 1.5f, BRASS);
        if (selected) frame(x - 5, y - 5, x + w + 5, y + h + 5, 8, 4, GOLD);
        fit(name, x + w / 2, y + h / 2 + (sub.length() > 0 ? 4 : 12), 34, w - 20, INK, serif, Paint.Align.CENTER);
        if (sub.length() > 0) fit(sub, x + w / 2, y + h - 18, 20, w - 16, BORDEAUX, sansMedium, Paint.Align.CENTER);
    }

    // ------------------------------------------------------------------ cards

    private void drawCards() {
        txt(T.t("Regardez votre carte en secret"), 960, 190, 64, CREAM, serif, Paint.Align.CENTER);
        txt(T.t("Touchez la carte sur votre téléphone pour la retourner. Gardez-la pour vous."), 960, 250, 30, MUTED, sans, Paint.Align.CENTER);
        roleBack(960 - 110, 300, 220);
        int n = room.seats();
        float w = 160, gap = 16, total = n * w + (n - 1) * gap, x0 = 960 - total / 2;
        for (int i = 0; i < n; i++) {
            boolean seen = room.sawCard(i);
            placeCard(x0 + i * (w + gap), 680, w, 110, room.name(i), seen ? T.t("Vue ✓") : T.t("En attente"), false);
        }
        txt(room.cardsSeen() + " / " + n, 960, 880, 40, GOLD, serif, Paint.Align.CENTER);
        hint(T.t("Le rituel commence quand tout le monde a vu sa carte · ◀ QR code pour (re)joindre"));
    }

    /** Back of a role card: bordeaux, brass edge, « LA FAMIGLIA » and a C. */
    private void roleBack(float x, float y, float w) {
        float h = w * 1.45f;
        rrect(x + 8, y + 10, x + w + 8, y + h + 10, 10, 0x66000000);
        if (pic("card_back", x, y, x + w, y + h, 10)) return;
        rrect(x, y, x + w, y + h, 10, BORDEAUX);
        frame(x + 10, y + 10, x + w - 10, y + h - 10, 6, 2.5f, BRASS);
        ring(x + w / 2, y + h / 2, w * 0.28f, 2.5f, BRASS);
        txt(P("card.back.letter"), x + w / 2, y + h / 2 + w * 0.12f, w * 0.34f, GOLD, serif, Paint.Align.CENTER);
        fit(P("card.back"), x + w / 2, y + 52, 22, w - 40, GOLD, sansMedium, Paint.Align.CENTER);
    }

    // ------------------------------------------------------------------ ritual

    private void drawRitual() {
        long t = SystemClock.uptimeMillis() - ritualAt;
        if (ritual == R_EXPLAIN) {
            panel(300, 140, 1620, 900, T.t("Le rituel"));
            txt(T.t("Tout le monde ferme les yeux"), 960, 300, 56, INK, serif, Paint.Align.CENTER);
            boolean blind = Rules.chiefBlind(room.seats());
            String body = blind ? P("ritual.explain.blind") : P("ritual.explain");
            wrap(body, 400, 360, 1120, 34, INK, sans, Layout.Alignment.ALIGN_CENTER);
            txt(T.t("Posez vos téléphones. Pas un bruit."), 960, 760, 32, BORDEAUX, sansMedium, Paint.Align.CENTER);
            rrect(620, 800, 1300, 864, 8, BORDEAUX);
            txt(T.t("OK quand tout le monde est prêt"), 960, 843, 26, CREAM, sansMedium, Paint.Align.CENTER);
            hint(T.t("Les bips passent par le Sonos (ou la télé sans Sonos)"));
            return;
        }
        if (ritual == R_CLOSE) {
            dim(0.55f + 0.35f * Math.min(1f, t / (float) CLOSE_MS));
            int sec = (int) Math.max(1, 5 - t / 1000);
            float frac = 1f - (t % 1000) / 1000f;
            watch(960, 470, 280, sec, (sec - 1 + frac) / 5f);
            txt(T.t("Fermez les yeux"), 960, 930, 60, CREAM, serif, Paint.Align.CENTER);
            txt(P("ritual.close.sub"), 960, 990, 32, MUTED, sans, Paint.Align.CENTER);
            return;
        }
        if (ritual == R_WAIT) {
            dim(0.92f);
            caption(T.t("Fermez les yeux"), P("ritual.close.sub"), t, WAIT_MS + 100000, CREAM);
            return;
        }
        if (ritual == R_CANDLE || ritual == R_SHUT) {
            float light = ritual == R_CANDLE ? Math.min(1f, t / 600f) : Math.max(0f, 1f - t / 1500f);
            dim(0.92f);
            fill.setShader(new RadialGradient(X(960), Y(560), 520 * s, alpha(mafiaArt() ? 0x55FFB050 : (GOLD & 0x00FFFFFF) | 0x55000000, light), 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, H, fill);
            fill.setShader(null);
            float wick = ritual == R_CANDLE ? 1f - t / (float) CANDLE_MS : 0f;
            if (!icon("light", 960, 640, 440, light)) {
                if (mafiaArt()) candle(960, 800, wick, light);
                else { circle(960, 640, 120, alpha(GOLD, 0.25f * light)); circle(960, 640, 70, alpha(GOLD, light)); }   // a night light
            }
            if (ritual == R_CANDLE) {
                txt(P("ritual.look"), 960, 220, 72, alpha(GOLD, light), serif, Paint.Align.CENTER);
                if (Rules.chiefBlind(room.seats()))
                    txt(P("ritual.blind.hint"), 960, 285, 34, alpha(MUTED, light), sans, Paint.Align.CENTER);
            } else {
                float a = Math.max(0f, Math.min(1f, Math.min(t / 600f, (SHUT_MS - t) / 400f)));
                txt(P("ritual.shut"), 960, 220, 72, alpha(GOLD, a), serif, Paint.Align.CENTER);
            }
            return;
        }
        // three beeps: light comes back
        float back = Math.min(1f, t / (float) BIPS_MS);
        dim(0.92f - 0.6f * back);
        for (int i = 0; i < 3; i++) circle(960 + (i - 1) * 70, 540, 18, i < bipsDone ? GOLD : 0x40E3C27A);
        if (t >= 2000) {
            float a = Math.min(1f, (t - 2000) / 600f);
            txt(T.t("Ouvrez les yeux"), 960, 680, 80, alpha(CREAM, a), serif, Paint.Align.CENTER);
        }
    }

    /** Big centred sentence that fades in and out over {@code dur}: the step changes are visible from the sofa. */
    private void caption(String title, String sub, long t, long dur, int color) {
        float a = Math.min(1f, Math.min(t / 600f, (dur - t) / 600f));
        a = Math.max(0f, a);
        fit(title, 960, 530, 84, 1700, alpha(color, a), serif, Paint.Align.CENTER);
        fit(sub, 960, 610, 34, 1600, alpha(MUTED, a), sans, Paint.Align.CENTER);
    }

    /** Antique pocket watch: Roman numerals, bordeaux ring that empties, huge digit. */
    private void watch(float cx, float cy, float r, int digit, float left) {
        circle(cx + 10, cy + 14, r + 34, 0x66000000);
        circle(cx, cy - r - 40, 26, BRASS);
        ring(cx, cy - r - 40, 14, 6, 0xFF8A6A30);
        circle(cx, cy, r + 30, BRASS);
        circle(cx, cy, r + 16, 0xFF8A6A30);
        circle(cx, cy, r + 8, CREAM2);
        line.setColor(BORDEAUX); line.setStrokeWidth(18 * s); line.setStrokeCap(Paint.Cap.BUTT);
        rf.set(X(cx - r + 26), Y(cy - r + 26), X(cx + r - 26), Y(cy + r - 26));
        c.drawArc(rf, -90, 360 * Math.max(0, Math.min(1, left)), false, line);
        String[] rom = {"XII", "I", "II", "III", "IIII", "V", "VI", "VII", "VIII", "IX", "X", "XI"};
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * i / 12 - Math.PI / 2;
            txt(rom[i], cx + (float) Math.cos(a) * (r - 64), cy + (float) Math.sin(a) * (r - 64) + 9, 24, INK, serif, Paint.Align.CENTER);
        }
        txt(String.valueOf(digit), cx, cy + 92, 260, BORDEAUX, serif, Paint.Align.CENTER);
    }

    private void candle(float cx, float base, float wick, float light) {
        float h = 140 + 160 * Math.max(0, wick);
        rrect(cx - 34, base - h, cx + 34, base, 6, CREAM);
        rect(cx - 70, base, cx + 70, base + 16, BRASS);
        rect(cx - 2, base - h - 18, cx + 2, base - h, INK);
        if (light > 0.02f) {
            float flick = (float) Math.sin(SystemClock.uptimeMillis() / 90.0) * 3;
            path.reset();
            float fy = base - h - 18;
            path.moveTo(X(cx), Y(fy - 60 - flick));
            path.quadTo(X(cx + 22), Y(fy - 20), X(cx), Y(fy + 4));
            path.quadTo(X(cx - 22), Y(fy - 20), X(cx), Y(fy - 60 - flick));
            fill.setShader(null); fill.setColor(alpha(0xFFFFC860, light));
            c.drawPath(path, fill);
        }
    }

    // ------------------------------------------------------------------ board

    private void drawPlay() {
        Game g = room.game();
        board(g);
        players(g);
        status(g);
        hint(T.t("◀ QR code pour (re)joindre · RETOUR quitter"));
        // moments that need the whole table
        if (room.showingExile() >= 0) drawExile(room.showingExile());
        else if (room.showingReveal()) drawReveal(g);
        else if (room.showingExplain()) drawExplain(g);
        else if (room.intent() != Room.Intent.NONE) drawIntent(g);
        else if (room.deliberationMs() >= 0 && room.deliberationMs() < PANEL_MS) drawDeliberation(g);
        else if (g.phase() == Game.Phase.OMERTA) drawOmerta(g);
    }

    private void status(Game g) {
        String t;
        int cons = g.consigliere();
        switch (g.phase()) {
            case NOMINATION:
                t = String.format(X("%s choisit {@second.a}"), name(cons));
                if (g.decisiveNomination()) t += "  ·  " + T.t("choix décisif");
                break;
            case VOTE:
                t = room.voteOpen() ? String.format(T.t("Vote en cours  ·  %d sur %d"), g.votesCast(), g.alivePlayers())
                        : T.t("La table délibère");
                break;
            case DISCARD: t = String.format(T.t("%s écarte une carte en secret  ·  silence"), name(cons)); break;
            case ENACT: t = String.format(T.t("%s pose une carte  ·  silence"), name(g.nominee())); break;
            case OMERTA: t = P("power.veto") + " : " + String.format(T.t("%s décide"), name(cons)); break;
            case POWER: t = powerLine(g); break;
            default: t = "";
        }
        fit(t, 960, 58, 36, 1700, GOLD, serif, Paint.Align.CENTER);
    }

    private String powerLine(Game g) {
        String n = name(g.consigliere());
        switch (g.pendingPower()) {
            case FILATURE: return pack.f("power.filature.tv", "c", n);
            case RENSEIGNEMENT: return pack.f("power.renseignement.tv", "c", n);
            case SUCCESSION: return pack.f("power.succession.tv", "c", n);
            case EXECUTION: return pack.f("power.execution.tv", "c", n);
            default: return "";
        }
    }

    private static final float FAM_Y0 = 104, FAM_Y1 = 430, IND_Y0 = 448, IND_Y1 = 798, BX0 = 120, BX1 = 1800;

    private void board(Game g) {
        // ---- La Famiglia
        rrect(BX0 + 8, FAM_Y0 + 10, BX1 + 8, FAM_Y1 + 10, 10, 0x66000000);
        rrect(BX0, FAM_Y0, BX1, FAM_Y1, 10, GREEN);
        frame(BX0 + 8, FAM_Y0 + 8, BX1 - 8, FAM_Y1 - 8, 6, 3, BRASS);
        frame(BX0 + 16, FAM_Y0 + 16, BX1 - 16, FAM_Y1 - 16, 4, 1.5f, BRASS);
        for (float[] p : new float[][]{{BX0 + 8, FAM_Y0 + 8}, {BX1 - 8, FAM_Y0 + 8}, {BX0 + 8, FAM_Y1 - 8}, {BX1 - 8, FAM_Y1 - 8}}) diamond(p[0], p[1], 10, GOLD);
        ribbon(960, FAM_Y0 + 4, 380, BORDEAUX, P("board.family"), serif, GOLD);
        // deck and discard
        pile(BX0 + 40, 160, T.t("Pioche"), g.deckSize(), BORDEAUX);
        pile(BX1 - 40 - 130, 160, T.t("Défausse"), g.discardSize(), 0xFF3A2A20);
        float sx0 = BX0 + 210, sx1 = BX1 - 210, sw = (sx1 - sx0) / 5;
        for (int i = 0; i < Rules.FAMILY_TO_WIN; i++) {
            float x = sx0 + i * sw + 10, x1 = x + sw - 20;
            rrect(x, 146, x1, 346, 6, 0x33000000);
            frame(x, 146, x1, 346, 6, 2, 0x88E3C27A);
            if (i < g.familyCards()) familyCard((x + x1) / 2, 246, 186);
            else if (i == Rules.FAMILY_TO_WIN - 1) {
                if (!icon("win_good", (x + x1) / 2, 222, 110, 0.85f)) crown((x + x1) / 2, 226, alpha(GOLD, 0.6f));
                fit(P("board.family.win"), (x + x1) / 2, 300, 22, sw - 34, 0x99E3C27A, sansMedium, Paint.Align.CENTER);
            }
        }
        // refusals: 3 linked circles
        float ry = 388, rx0 = 960 - 110;
        rect(rx0, ry - 1.5f, rx0 + 220, ry + 1.5f, 0x88E3C27A);
        for (int i = 0; i < Rules.MAX_REFUSALS; i++) {
            boolean on = i < g.refusals();
            circle(rx0 + i * 110, ry, 17, on ? ORANGE : GREEN);
            ring(rx0 + i * 110, ry, 17, 2.5f, on ? 0xFFFFC080 : GOLD);
        }
        txt(T.t("Refus"), rx0 - 40, ry + 9, 24, CREAM, sansMedium, Paint.Align.RIGHT);
        txt(T.t("au 3e : la pioche décide"), rx0 + 260, ry + 9, 22, MUTED, sans, Paint.Align.LEFT);

        // ---- Les indics
        rrect(BX0 + 8, IND_Y0 + 10, BX1 + 8, IND_Y1 + 10, 10, 0x66000000);
        rrect(BX0, IND_Y0, BX1, IND_Y1, 10, KRAFT_BOARD);
        frame(BX0 + 8, IND_Y0 + 8, BX1 - 8, IND_Y1 - 8, 6, 3, 0xFF4A2E14);
        ribbon(960, IND_Y0 + 4, 340, 0xFF4A2E14, P("board.informant"), type, KRAFT);
        float ix0 = BX0 + 40, ix1 = BX1 - 40, iw = (ix1 - ix0) / 6;
        // danger band above the last three slots
        float dx0 = ix0 + 3 * iw + 8, dx1 = ix1 - 8;
        rrect(dx0, 480, dx1, 516, 4, 0xFF4A2E14);
        fit(P("board.danger"), (dx0 + dx1) / 2, 507, 22, dx1 - dx0 - 20, KRAFT, type, Paint.Align.CENTER);
        int n = g.players();
        for (int i = 0; i < Rules.INFORMANT_TO_WIN; i++) {
            float x = ix0 + i * iw + 8, x1 = x + iw - 16, y0 = 526, y1 = 782;
            rrect(x, y0, x1, y1, 6, i >= 3 ? 0x40000000 : 0x22000000);
            frame(x, y0, x1, y1, 6, 2, 0x884A2E14);
            float cx = (x + x1) / 2;
            if (i < g.informantCards()) { informantCard(cx, (y0 + y1) / 2, 236); continue; }
            if (i == Rules.INFORMANT_TO_WIN - 1) {
                if (!icon("win_bad", cx, 616, 130, 1f)) { if (mafiaArt()) handcuffs(cx, 620); else crown(cx, 620, STAMP); }
                String win = P("board.informant.win");
                int cut = win.indexOf(", ");                              // two lines at the comma when there is one
                if (cut > 0) {
                    fit(win.substring(0, cut + 1), cx, 716, 22, iw - 30, 0xFF2A1A10, type, Paint.Align.CENTER);
                    fit(win.substring(cut + 2), cx, 744, 22, iw - 30, 0xFF2A1A10, type, Paint.Align.CENTER);
                } else fit(win, cx, 730, 22, iw - 30, 0xFF2A1A10, type, Paint.Align.CENTER);
                continue;
            }
            Rules.Power p = Rules.power(n, i + 1);
            boolean omerta = i + 1 >= Rules.OMERTA_FROM;
            if (p == Rules.Power.NONE) continue;
            if (!icon(p == Rules.Power.FILATURE ? "power_peek" : p == Rules.Power.RENSEIGNEMENT ? "power_three" : p == Rules.Power.SUCCESSION ? "power_pick" : "power_exile", cx, 610, 120, 1f))
                if (mafiaArt() || p != Rules.Power.EXECUTION) powerIcon(cx, 610, p);
                else { ring(cx, 610, 40, 5, 0xFF2A1A10); rect(cx - 28, 607, cx + 28, 613, 0xFF2A1A10); }     // neutral « goodbye »
            fit(powerName(p), cx, 690, 28, iw - 30, 0xFF2A1A10, serif, Paint.Align.CENTER);
            fit(powerSub(p), cx, 724, 20, iw - 30, 0xFF3A2614, sans, Paint.Align.CENTER);
            if (omerta) fit("+ " + P("power.veto"), cx, 758, 22, iw - 30, BORDEAUX, sansMedium, Paint.Align.CENTER);
        }
    }

    private String powerName(Rules.Power p) {
        switch (p) {
            case FILATURE: return P("power.filature");
            case RENSEIGNEMENT: return P("power.renseignement");
            case SUCCESSION: return P("power.succession");
            case EXECUTION: return P("power.execution");
            default: return "";
        }
    }

    private String powerSub(Rules.Power p) {
        switch (p) {
            case FILATURE: return P("power.filature.board");
            case RENSEIGNEMENT: return P("power.renseignement.board");
            case SUCCESSION: return P("power.succession.board");
            case EXECUTION: return P("power.execution.board");
            default: return "";
        }
    }

    private void ribbon(float cx, float y, float w, int color, String t, Typeface tf, int textColor) {
        path.reset();
        float h = 44;
        path.moveTo(X(cx - w / 2 - 24), Y(y - h / 2));
        path.lineTo(X(cx + w / 2 + 24), Y(y - h / 2));
        path.lineTo(X(cx + w / 2 + 8), Y(y));
        path.lineTo(X(cx + w / 2 + 24), Y(y + h / 2));
        path.lineTo(X(cx - w / 2 - 24), Y(y + h / 2));
        path.lineTo(X(cx - w / 2 - 8), Y(y));
        path.close();
        fill.setShader(null); fill.setColor(color);
        c.drawPath(path, fill);
        line.setColor(BRASS); line.setStrokeWidth(1.5f * s);
        c.drawPath(path, line);
        fit(t, cx, y + 11, 32, w, textColor, tf, Paint.Align.CENTER);
    }

    private void pile(float x, float y, String label, int count, int color) {
        for (int k = Math.min(3, Math.max(0, count)) - 1; k >= 0; k--) {
            rrect(x + k * 4, y + 14 - k * 4, x + 130 + k * 4, y + 194 - k * 4, 6, color);
            frame(x + k * 4 + 6, y + 20 - k * 4, x + 124 + k * 4, y + 188 - k * 4, 4, 1.5f, BRASS);
        }
        if (count == 0) frame(x, y + 14, x + 130, y + 194, 6, 2, 0x55E3C27A);
        txt(String.valueOf(count), x + 65, y + 120, 48, GOLD, serif, Paint.Align.CENTER);
        txt(label, x + 65, y + 232, 22, CREAM, sansMedium, Paint.Align.CENTER);
    }

    /** Family card: cream, bordeaux frame, gold corners, laurel around a signet F. */
    private void familyCard(float cx, float cy, float h) {
        float w = h * 0.7f, x0 = cx - w / 2, y0 = cy - h / 2;
        rrect(x0 + 4, y0 + 6, x0 + w + 4, y0 + h + 6, 6, 0x55000000);
        if (pic("card_good", x0, y0, x0 + w, y0 + h, 6)) { motto(cx, x0, w, y0 + h, h, P("card.family.motto"), CREAM2, BORDEAUX); return; }
        rrect(x0, y0, x0 + w, y0 + h, 6, CREAM2);
        frame(x0 + 6, y0 + 6, x0 + w - 6, y0 + h - 6, 4, 2.5f * h / 186, BORDEAUX);
        float k = h / 186f;
        for (float[] p : new float[][]{{x0 + 6, y0 + 6}, {x0 + w - 6, y0 + 6}, {x0 + 6, y0 + h - 6}, {x0 + w - 6, y0 + h - 6}}) diamond(p[0], p[1], 6 * k, GOLD);
        laurel(cx, cy - 14 * k, 40 * k);
        txt(P("card.family").substring(0, 1), cx, cy - 2 * k, 40 * k, BORDEAUX, serif, Paint.Align.CENTER);
        fit(P("card.family.motto"), cx, y0 + h - 20 * k, 16 * k, w - 16 * k, BORDEAUX, serif, Paint.Align.CENTER, 0);
    }

    /** The motto of a card drawn from a picture: a band at the bottom. */
    private void motto(float cx, float x0, float w, float bottom, float h, String t, int bg, int fg) {
        float k = h / 186f;
        rrect(x0 + 8 * k, bottom - 34 * k, x0 + w - 8 * k, bottom - 8 * k, 4 * k, bg);
        fit(t, cx, bottom - 15 * k, 14 * k, w - 24 * k, fg, serif, Paint.Align.CENTER, 0);
    }

    /** Traitors' card without picture nor Mafia drawings: kraft card, dashed frame, its initial. */
    private void neutralBadCard(float cx, float cy, float h) {
        float w = h * 0.7f, x0 = cx - w / 2, y0 = cy - h / 2, k = h / 186f;
        rrect(x0, y0, x0 + w, y0 + h, 6, KRAFT);
        frame(x0 + 6, y0 + 6, x0 + w - 6, y0 + h - 6, 4, 2.5f * k, STAMP);
        ring(cx, cy - 14 * k, 34 * k, 3 * k, STAMP);
        txt(P("card.informant").substring(0, 1), cx, cy - 2 * k, 40 * k, STAMP, serif, Paint.Align.CENTER);
        fit(P("card.informant.motto"), cx, y0 + h - 20 * k, 16 * k, w - 16 * k, STAMP, serif, Paint.Align.CENTER, 0);
    }

    private void laurel(float cx, float cy, float r) {
        fill.setShader(null); fill.setColor(0xFF6A7A3A);
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 6; i++) {
                double a = Math.PI / 2 + side * (0.35 + i * 0.42);
                float lx = cx + (float) Math.cos(a) * r, ly = cy + (float) Math.sin(a) * r;
                rf.set(X(lx - r * 0.12f), Y(ly - r * 0.22f), X(lx + r * 0.12f), Y(ly + r * 0.22f));
                c.save();
                c.rotate((float) Math.toDegrees(a) + 90 * side, X(lx), Y(ly));
                c.drawOval(rf, fill);
                c.restore();
            }
        }
    }

    /** Informant card: kraft file, « CONFIDENTIEL » stamp, hidden mic. */
    private void informantCard(float cx, float cy, float h) {
        float w = h * 0.7f, x0 = cx - w / 2, y0 = cy - h / 2, k = h / 236f;
        rrect(x0 + 4, y0 + 6, x0 + w + 4, y0 + h + 6, 4, 0x55000000);
        if (pic("card_bad", x0, y0, x0 + w, y0 + h, 6)) { motto(cx, x0, w, y0 + h, h * 186f / 236f, P("card.informant"), INK, KRAFT); return; }
        if (!mafiaArt()) { neutralBadCard(cx, cy, h); return; }
        rrect(x0, y0 + 12 * k, x0 + w, y0 + h, 4, KRAFT);
        rrect(x0, y0, x0 + w * 0.45f, y0 + 20 * k, 4, KRAFT);                 // folder tab
        rect(x0 + 10 * k, y0 + 40 * k, x0 + w - 10 * k, y0 + 41.5f * k, 0x664A2E14);
        rect(x0 + 10 * k, y0 + 54 * k, x0 + w - 30 * k, y0 + 55.5f * k, 0x664A2E14);
        // pinstriped jacket, lapel with a carnation, a wire to the hidden mic
        float jx0 = x0 + 12 * k, jx1 = x0 + w - 12 * k, jy0 = y0 + 68 * k, jy1 = y0 + 180 * k;
        rect(jx0, jy0, jx1, jy1, 0xFF34343C);
        for (float px = jx0 + 7 * k; px < jx1; px += 9 * k) rect(px, jy0, px + Math.max(0.8f, 1.2f * k), jy1, 0x22FFFFFF);
        path.reset();
        path.moveTo(X(jx0), Y(jy0));
        path.lineTo(X(x0 + w * 0.58f), Y(jy0));
        path.lineTo(X(x0 + w * 0.34f), Y(y0 + 128 * k));
        path.lineTo(X(x0 + w * 0.46f), Y(jy1));
        path.lineTo(X(jx0), Y(jy1));
        path.close();
        fill.setShader(null); fill.setColor(0xFF24242A);
        c.drawPath(path, fill);
        line.setColor(0x55FFFFFF); line.setStrokeWidth(Math.max(1f, 1.2f * k) * s);
        c.drawPath(path, line);
        for (int i = 0; i < 5; i++) {                   // carnation petals
            double a = Math.PI * 2 * i / 5;
            circle(x0 + 34 * k + (float) Math.cos(a) * 5 * k, y0 + 92 * k + (float) Math.sin(a) * 5 * k, 4.5f * k, 0xFFC8455A);
        }
        circle(x0 + 34 * k, y0 + 92 * k, 3 * k, 0xFF8A2A3A);
        line.setColor(0xFFD8C8A8); line.setStrokeWidth(Math.max(1f, 1.4f * k) * s);
        path.reset();
        path.moveTo(X(x0 + 34 * k), Y(y0 + 98 * k));
        path.quadTo(X(x0 + 40 * k), Y(y0 + 150 * k), X(x0 + w * 0.68f), Y(y0 + 140 * k));
        c.drawPath(path, line);
        rrect(x0 + w * 0.68f - 4 * k, y0 + 132 * k, x0 + w * 0.68f + 12 * k, y0 + 148 * k, 3 * k, 0xFF101014);
        txt("● REC", jx1 - 6 * k, jy0 + 18 * k, 13 * k, 0xFFE05040, type, Paint.Align.RIGHT);
        c.save();
        c.rotate(-12, X(cx), Y(y0 + 212 * k));
        frame(cx - w * 0.42f, y0 + 196 * k, cx + w * 0.42f, y0 + 226 * k, 3, 2, STAMP);
        fit(T.t("CONFIDENTIEL"), cx, y0 + 218 * k, 16 * k, w * 0.8f, STAMP, type, Paint.Align.CENTER);
        c.restore();
    }

    private void crown(float cx, float cy, int color) {
        path.reset();
        path.moveTo(X(cx - 40), Y(cy + 22));
        path.lineTo(X(cx - 46), Y(cy - 20));
        path.lineTo(X(cx - 22), Y(cy));
        path.lineTo(X(cx), Y(cy - 30));
        path.lineTo(X(cx + 22), Y(cy));
        path.lineTo(X(cx + 46), Y(cy - 20));
        path.lineTo(X(cx + 40), Y(cy + 22));
        path.close();
        fill.setShader(null); fill.setColor(color);
        c.drawPath(path, fill);
    }

    /** Opens a drawing in the coordinates of a mockup SVG ({@code vb} units wide), centred on (cx, cy). */
    private void beginIcon(float cx, float cy, float size, float vb) {
        c.save();
        c.translate(X(cx - size / 2), Y(cy - size / 2));
        float k = size * s / vb;
        c.scale(k, k);
    }

    private void iconStroke(int color, float w) {
        line.setShader(null); line.setColor(color); line.setStrokeWidth(w); line.setStrokeCap(Paint.Cap.ROUND);
    }

    private void iconFill(int color) { fill.setShader(null); fill.setColor(color); }

    /** Full handcuffs of the mockup (« iWin », 100 units). */
    private void handcuffs(float cx, float cy) {
        handcuffs(cx, cy, 118, 0xFF2A1A10);
    }

    private void handcuffs(float cx, float cy, float size, int col) {
        beginIcon(cx, cy, size, 100);
        iconFill(col);
        iconStroke(col, 8);
        line.setStrokeCap(Paint.Cap.BUTT);
        c.drawRect(22, 47, 38, 60, fill);
        c.drawCircle(30, 74, 15.5f, line);
        c.save();
        c.rotate(-22, 72, 62);
        c.drawRect(64, 35, 80, 48, fill);
        c.drawCircle(72, 62, 15.5f, line);
        c.restore();
        iconStroke(col, 4);
        link(26, 30, 8, 18, 0, 0, 0);
        link(29, 15, 18, 8, -35, 38, 19);
        link(44, 10, 18, 8, 8, 53, 14);
        link(59, 16, 8, 18, -40, 63, 25);
        c.restore();
        line.setStrokeCap(Paint.Cap.BUTT);
    }

    private void link(float x, float y, float w, float h, float deg, float px, float py) {
        c.save();
        if (deg != 0) c.rotate(deg, px, py);
        rf.set(x, y, x + w, y + h);
        c.drawRoundRect(rf, 4, 4, line);
        c.restore();
    }

    /** Power pictograms of the mockup (24-unit icons, stroke 1.7). */
    private void powerIcon(float cx, float cy, Rules.Power p) {
        beginIcon(cx, cy, 78, 24);
        iconStroke(0xFF2A1A10, 1.7f);
        switch (p) {
            case FILATURE:          // eye
                path.reset();
                path.moveTo(2, 12);
                path.cubicTo(2, 12, 5.5f, 5, 12, 5);
                path.cubicTo(18.5f, 5, 22, 12, 22, 12);
                path.cubicTo(22, 12, 18.5f, 19, 12, 19);
                path.cubicTo(5.5f, 19, 2, 12, 2, 12);
                path.close();
                c.drawPath(path, line);
                c.drawCircle(12, 12, 3, line);
                break;
            case RENSEIGNEMENT:     // three cards
                card(3, 6, -12, 7, 12);
                card(8, 5, 0, 0, 0);
                card(12, 6, 12, 16, 12);
                break;
            case SUCCESSION:        // signet ring
                c.drawCircle(12, 15, 6, line);
                path.reset();
                path.moveTo(9, 6); path.lineTo(12, 3); path.lineTo(15, 6); path.lineTo(12, 9); path.close();
                c.drawPath(path, line);
                break;
            case EXECUTION:         // palm
                path.reset();
                path.moveTo(12, 22); path.cubicTo(12, 16, 13, 11, 14, 8);
                path.moveTo(14, 8); path.cubicTo(10, 5, 6, 6, 4, 9);
                path.moveTo(14, 8); path.cubicTo(17, 4, 21, 5, 22, 8);
                path.moveTo(14, 8); path.cubicTo(12, 4, 13, 2, 16, 2);
                path.moveTo(14, 8); path.cubicTo(18, 8, 20, 11, 20, 13);
                path.moveTo(14, 8); path.cubicTo(10, 9, 8, 12, 8, 14);
                path.moveTo(6, 22); path.lineTo(18, 22);
                c.drawPath(path, line);
                break;
            default:
        }
        c.restore();
        line.setStrokeCap(Paint.Cap.BUTT);
    }

    private void card(float x, float y, float deg, float px, float py) {
        c.save();
        if (deg != 0) c.rotate(deg, px, py);
        rf.set(x, y, x + 9, y + 13);
        c.drawRoundRect(rf, 1.5f, 1.5f, line);
        c.restore();
    }

    // ------------------------------------------------------------------ players

    private void players(Game g) {
        int n = g.players();
        float w = Math.min(160, (1720 - (n - 1) * 12f) / n), gap = 12, total = n * w + (n - 1) * gap, x0 = 960 - total / 2;
        List<Integer> eligible = g.phase() == Game.Phase.NOMINATION ? g.eligibleNominees() : null;
        boolean voting = g.phase() == Game.Phase.VOTE && room.voteOpen();
        for (int i = 0; i < n; i++) {
            float x = x0 + i * (w + gap), y = 846;
            if (!g.alive(i)) {
                c.save();
                c.rotate(-4, X(x + w / 2), Y(y + 50));
                rrect(x, y, x + w, y + 104, 6, 0x553A2A20);
                fit(room.name(i), x + w / 2, y + 52, 30, w - 20, 0x88CDB89A, serif, Paint.Align.CENTER);
                fit(P("exile.gone"), x + w / 2, y + 84, 20, w - 16, 0x88CDB89A, sans, Paint.Align.CENTER);
                c.restore();
                continue;
            }
            String sub = "";
            if (voting) sub = g.vote(i) != 0 ? T.t("a voté") : T.t("réfléchit…");
            else if (eligible != null && i != g.consigliere() && !eligible.contains(i)) sub = T.t("pas éligible");
            placeCard(x, y, w, 104, room.name(i), sub, false);
            if (!room.connected(i)) circle(x + w - 14, y + 14, 7, 0xFFB0A090);
            if (i == g.consigliere()) token(x + w / 2, y - 10, P("leader").toUpperCase(T.locale()), BORDEAUX, CREAM);
            else if (i == g.nominee() && g.phase() != Game.Phase.NOMINATION)
                token(x + w / 2, y - 10, P("second").toUpperCase(T.locale()) + (g.phase() == Game.Phase.VOTE ? " ?" : ""), BRASS, INK);
        }
    }

    private void token(float cx, float cy, String t, int color, int textColor) {
        tp.setTypeface(sansMedium); tp.setTextSize(20 * s);
        float w = tp.measureText(t) / s + 26;
        rrect(cx - w / 2, cy - 16, cx + w / 2, cy + 16, 16, color);
        txt(t, cx, cy + 7, 20, textColor, sansMedium, Paint.Align.CENTER);
    }

    // ------------------------------------------------------------------ moments


    private void drawDeliberation(Game g) {
        dim(0.55f);
        boolean last = g.lastChance();
        panel(360, 200, 1560, 760, last ? T.t("Dernière chance") : T.t("La table délibère"));
        String cn = name(g.consigliere()), pn = name(g.nominee());
        fit(String.format(X("%1$s propose %2$s comme {@second}"), cn, pn), 960, 350, 50, 1100, INK, serif, Paint.Align.CENTER);
        float y = 395;
        if (last) { fit(T.t("Si ce vote échoue, la pioche décide."), 960, y + 24, 30, 1100, BORDEAUX, sansMedium, Paint.Align.CENTER); y += 50; }
        if (g.decisiveNomination()) {
            fit(pack.f("decisive.warning", "t", pn), 960, y + 24, 26, 1100, BORDEAUX, sans, Paint.Align.CENTER);
            y += 46;
        }
        // three questions picked for this round
        Random r = new Random(g.round() * 7919L + g.nominee());
        int nq = pack.questionCount();
        int a = r.nextInt(nq), b = (a + 1 + r.nextInt(nq - 1)) % nq, k;
        do { k = r.nextInt(nq); } while (k == a || k == b);
        int[] qs = {a, b, k};
        for (int i = 0; i < 3; i++) {
            diamond(470, y + 70 + i * 60 - 9, 7, BRASS);
            fit(pack.question(qs[i], cn, pn), 494, y + 70 + i * 60, 32, 960, INK, sans, Paint.Align.LEFT);
        }
        boolean open = room.voteOpen();
        int in = room.voteOpensIn();
        rrect(520, 650, 1400, 716, 8, open ? GREEN : BORDEAUX);
        fit(open ? T.t("Le vote est ouvert sur les téléphones") : String.format(T.t("Le vote s'ouvre dans %d s  ·  OK pour l'ouvrir maintenant"), in),
                960, 694, 28, 840, CREAM, sansMedium, Paint.Align.CENTER);
    }

    private void drawReveal(Game g) {
        dim(0.6f);
        boolean passed = room.shownPassed();
        panel(300, 130, 1620, 930, T.t("Résultat du vote"));
        String cn = name(room.shownConsigliere()), pn = name(room.shownNominee());
        fit(passed ? String.format(X("%s devient {@second}"), pn) : String.format(T.t("Refusé : %1$s et %2$s ne gouverneront pas"), cn, pn),
                960, 280, 50, 1160, passed ? INK : BORDEAUX, serif, Paint.Align.CENTER);
        int n = g.players(), col = 0, shown = 0;
        for (int i = 0; i < n; i++) if (room.shownVote(i) != 0) shown++;
        int perRow = shown > 5 ? (shown + 1) / 2 : shown;
        float w = 190, gap = 20;
        for (int i = 0; i < n; i++) {
            int v = room.shownVote(i);
            if (v == 0) continue;
            int row = col / Math.max(1, perRow), idx = col % Math.max(1, perRow);
            int inRow = row == 0 ? perRow : shown - perRow;
            float x0 = 960 - (inRow * w + (inRow - 1) * gap) / 2 + idx * (w + gap), y0 = 340 + row * 230;
            rrect(x0, y0, x0 + w, y0 + 200, 8, v == 1 ? CREAM : 0xFFE2D2B4);
            frame(x0 + 6, y0 + 6, x0 + w - 6, y0 + 194, 4, 2, v == 1 ? GREEN : BORDEAUX);
            fit(room.name(i), x0 + w / 2, y0 + 62, 32, w - 20, INK, serif, Paint.Align.CENTER);
            txt(v == 1 ? T.t("OUI") : T.t("NON"), x0 + w / 2, y0 + 150, 58, v == 1 ? GREEN : BORDEAUX, serif, Paint.Align.CENTER);
            col++;
        }
        String sub;
        if (passed) sub = "";
        else if (g.refusals() == 0 && g.familyCards() + g.informantCards() > 0) sub = T.t("Troisième refus : la pioche décide.");
        else sub = String.format(T.t("Refus %1$d sur %2$d"), g.refusals(), Rules.MAX_REFUSALS);
        if (sub.length() > 0) txt(sub, 960, 830, 30, BORDEAUX, sansMedium, Paint.Align.CENTER);
        txt(T.t("OK pour continuer"), 960, 880, 24, 0xFF6A5040, sans, Paint.Align.CENTER);
    }

    private void drawExplain(Game g) {
        dim(0.6f);
        boolean deck = room.explainByDeck();
        Rules.Card card = room.shownCard();
        panel(300, 130, 1620, 930, deck ? T.t("La pioche décide") : T.t("Expliquez-vous"));
        if (card == Rules.Card.FAMILY) familyCard(620, 540, 520);
        else informantCard(620, 540, 520);
        float tx = 900;
        fit(card == Rules.Card.FAMILY ? X("Une carte {@card.family} est posée") : X("Une carte {@card.informant} est posée"), tx, 300, 44, 640, INK, serif, Paint.Align.LEFT);
        if (deck) {
            wrap(T.t("Trois refus de suite : la carte du dessus de la pioche est posée d'office, sans pouvoir. Le compteur de refus repart à zéro."),
                    tx, 340, 620, 32, INK, sans, Layout.Alignment.ALIGN_NORMAL);
        } else {
            String cn = name(room.shownConsigliere()), pn = name(room.shownNominee());
            float y = 350;
            y += wrap(String.format(T.t("%s, qu'as-tu pioché ?"), cn), tx, y, 620, 36, INK, sansMedium, Layout.Alignment.ALIGN_NORMAL) + 20;
            y += wrap(String.format(T.t("%s, qu'as-tu reçu ?"), pn), tx, y, 620, 36, INK, sansMedium, Layout.Alignment.ALIGN_NORMAL) + 30;
            wrap(T.t("Mentir est permis. À la table de juger."), tx, y, 620, 28, BORDEAUX, sans, Layout.Alignment.ALIGN_NORMAL);
        }
        txt(T.t("OK pour continuer"), 960, 880, 24, 0xFF6A5040, sans, Paint.Align.CENTER);
    }

    private void drawIntent(Game g) {
        dim(0.6f);
        Room.Intent i = room.intent();
        String who = name(g.consigliere()), target = name(room.intentSeat());
        panel(360, 200, 1560, 860, T.t("Choix décisif"));
        String title, body;
        if (i == Room.Intent.EXECUTION) {
            title = pack.f("power.execution.intent", "c", who, "t", target);
            body = T.t("Rien n'est encore décidé. La table a la parole.");
        } else if (i == Room.Intent.NOMINATE) {
            title = String.format(X("%1$s envisage de proposer %2$s comme {@second}"), who, target);
            body = pack.f("decisive.warning", "t", target) + " " + T.t("La table a la parole.");
        } else {
            title = pack.f("power.succession.intent", "c", who, "t", target);
            body = X("Le {@leader} nommé proposera le prochain {@second}. La table a la parole.");
        }
        wrap(title, 440, 320, 1040, 50, INK, serif, Layout.Alignment.ALIGN_CENTER);
        wrap(body, 460, 470, 1000, 34, INK, sans, Layout.Alignment.ALIGN_CENTER);
        txt(String.format(T.t("En attente de la décision finale de %s"), who), 960, 790, 28, BORDEAUX, sansMedium, Paint.Align.CENTER);
    }

    private void drawOmerta(Game g) {
        dim(0.6f);
        panel(360, 220, 1560, 840, P("power.veto"));
        String cn = name(g.consigliere()), pn = name(g.nominee());
        fit(pack.f("power.veto.ask", "p", pn), 960, 380, 56, 1080, INK, serif, Paint.Align.CENTER);
        fit(String.format(T.t("%s a le dernier mot"), cn), 960, 450, 38, 1080, BORDEAUX, serif, Paint.Align.CENTER);
        wrap(pack.f("power.veto.explain", "c", cn, "p", pn),
                460, 510, 1000, 30, INK, sans, Layout.Alignment.ALIGN_CENTER);
    }

    private void drawExile(int seat) {
        Game g = room.game();
        StringBuilder before = new StringBuilder();
        int dead = 0;
        for (int i = 0; i < g.players(); i++) {
            if (g.alive(i)) continue;
            dead++;
            if (i == seat) continue;
            if (before.length() > 0) before.append(T.t(" et "));
            before.append(name(i));
        }
        boolean again0 = dead > 1;
        Bitmap scene = again0 && img("exile_again") != null ? img("exile_again") : img("exile");   // a second one joins the first
        if (scene != null) {                                        // the theme's picture, darker at the top for the words
            picture(scene, 0, 0, W, H);
            fill.setShader(new LinearGradient(0, 0, 0, Y(420), 0xB0000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, Y(420), fill);
            fill.setShader(new LinearGradient(0, Y(900), 0, H, 0x00000000, 0xC0000000, Shader.TileMode.CLAMP));
            c.drawRect(0, Y(900), W, H, fill);
            fill.setShader(null);
        } else {
            fill.setShader(null); fill.setColor(mafiaArt() ? 0xFF2A160C : WOOD);
            c.drawRect(0, 0, W, H, fill);
            fill.setShader(new RadialGradient(X(960), Y(648), 700 * s, alpha(mafiaArt() ? 0xFFF0A55A : GOLD, 0.35f), 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, H, fill);
            fill.setShader(null);
        }
        txt(P("power.execution").toUpperCase(T.locale()), 960, 128, 24, MUTED, sansMedium, Paint.Align.CENTER);
        boolean again = before.length() > 0;
        fit(again ? pack.f("exile.again", "n", name(seat), "others", before.toString()) : pack.f("exile.title", "n", name(seat)),
                960, 260, 120, 1760, GOLD, serif, Paint.Align.CENTER);
        wrap(again ? pack.f("exile.again.sub", "n", name(seat), "others", before.toString()) : pack.f("exile.sub", "n", name(seat)),
                160, 310, 1600, 38, CREAM, sans, Layout.Alignment.ALIGN_CENTER);
        if (scene == null && mafiaArt()) sunset(960, 640, 640, dead);
        else if (scene == null) for (int i = 0; i < dead; i++) ring(960 + (i - (dead - 1) / 2f) * 90, 680, 30, 4, alpha(GOLD, 0.7f));
        txt(X("Ce n'était pas {@role.chief.the}. La partie continue."), 960, 980, 30, MUTED, sans, Paint.Align.CENTER);
        txt(T.t("OK pour continuer"), 960, 1040, 24, 0x99CDB89A, sans, Paint.Align.CENTER);
    }

    /** Palm and tombstones in silhouette on the setting sun (mockup « Pouvoir-Tv-Floride », 220×160). */
    private void sunset(float cx, float cy, float width, int stones) {
        float hgt = width * 160 / 220;
        c.save();
        c.translate(X(cx - width / 2), Y(cy - hgt / 2));
        float k = width * s / 220;
        c.scale(k, k);
        int ink = 0xFF1A0D08;
        c.save();
        c.clipRect(0, 0, 220, 132);                           // the sun sets behind the horizon
        iconFill(0xFFF0A55A);
        c.drawCircle(110, 110, 70, fill);
        c.restore();
        iconFill(0xFF1A0D08);
        c.drawRect(-400, 130, 620, 133, fill);                // horizon line
        tombstone(50, 100, 1f, ink);                       // the first one, as validated
        if (stones >= 2) tombstone(76, 112, 0.7f, ink);     // the next ones, smaller, in front of the palm
        if (stones >= 3) tombstone(28, 116, 0.55f, ink);
        iconStroke(ink, 9);
        path.reset();
        path.moveTo(112, 140); path.cubicTo(110, 110, 114, 80, 126, 58);
        c.drawPath(path, line);
        iconFill(ink);
        frond(100, 40, 70, 46, 56, 66, 82, 58, 104, 60);
        frond(150, 34, 182, 38, 196, 58, 172, 52, 150, 54);
        frond(120, 28, 136, 10, 160, 12, 144, 24, 134, 40);
        frond(150, 64, 166, 84, 166, 104, 152, 84, 140, 72);
        frond(104, 68, 92, 86, 94, 104, 104, 84, 114, 72);
        c.restore();
        line.setStrokeCap(Paint.Cap.BUTT);
    }

    private void frond(float a, float b, float c1, float d, float e, float f, float g, float h, float i, float j) {
        path.reset();
        path.moveTo(126, 58);
        path.cubicTo(a, b, c1, d, e, f);
        path.cubicTo(g, h, i, j, 126, 58);
        path.close();
        c.drawPath(path, fill);
    }

    /** Tombstone 22 units wide with « RIP », top-left at (x, y), scaled by {@code k}. */
    private void tombstone(float x, float y, float k, int ink) {
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        path.reset();
        path.moveTo(0, 32); path.lineTo(0, 12); path.quadTo(0, 0, 11, 0); path.quadTo(22, 0, 22, 12); path.lineTo(22, 32); path.close();
        iconFill(ink);
        c.drawPath(path, fill);
        tp.setTypeface(type); tp.setTextSize(8); tp.setColor(0xFFF0A55A); tp.setTextAlign(Paint.Align.CENTER);
        c.drawText("RIP", 11, 17, tp);
        c.restore();
    }

    // ------------------------------------------------------------------ end

    private long endAt;
    private static final long END_PICTURE_MS = 6000, SUSPENSE_MS = 6000;

    /**
     * A few seconds of suspense before the result: the TV must not reveal the winner before the players
     * have had time to say it (chief elected, chief sent away, last card).
     */
    private void suspense(Game g, Game.Outcome o, long t) {
        board(g);
        dim(0.9f);
        int who = -1;
        if (o == Game.Outcome.CHIEF_ELECTED) who = g.nominee();
        else if (o == Game.Outcome.CHIEF_EXECUTED) for (int i = 0; i < g.players(); i++) if (!g.alive(i) && g.role(i) == Rules.Role.CHIEF) who = i;
        String title, sub;
        if (o == Game.Outcome.CHIEF_ELECTED) { title = name(who) + X(" devient {@second}…"); sub = T.t("Mais qui est vraiment ") + name(who) + " ?"; }
        else if (o == Game.Outcome.CHIEF_EXECUTED) { title = name(who) + T.t(" s'en va…"); sub = X("Était-ce {@role.chief.the} ?"); }
        else { title = T.t("La dernière carte est posée…"); sub = T.t("La partie est-elle finie ?"); }
        float a = Math.min(1f, t / 700f);
        fit(title, 960, 420, 84, 1700, alpha(GOLD, a), serif, Paint.Align.CENTER);
        fit(sub, 960, 500, 40, 1600, alpha(CREAM, a), sans, Paint.Align.CENTER);
        // a heartbeat: rings that beat faster as the reveal comes
        float beat = (float) ((t / (900.0 - t / 12.0)) % 1.0);
        for (int i = 0; i < 3; i++) {
            float k = (beat + i / 3f) % 1f;
            ring(960, 700, 40 + 160 * k, 4, alpha(GOLD, (1 - k) * 0.8f));
        }
        circle(960, 700, 30 + 6 * (float) Math.abs(Math.sin(t / 160.0)), GOLD);
        int left = (int) Math.ceil((SUSPENSE_MS - t) / 1000.0);
        for (int i = 0; i < 6; i++) circle(960 + (i - 2.5f) * 40, 900, 8, i < 6 - left ? GOLD : alpha(GOLD, 0.25f));
    }

    private void drawEnd() {
        Game g = room.game();
        Game.Outcome o = g.outcome();
        boolean fell = o.informants;
        if (endAt == 0) endAt = SystemClock.uptimeMillis();
        long te = SystemClock.uptimeMillis() - endAt;
        if (te < SUSPENSE_MS) { suspense(g, o, te); postInvalidateDelayed(50); return; }
        te -= SUSPENSE_MS;
        Bitmap scene = img(fell ? "end_bad" : "end_good");
        if (scene != null && te < END_PICTURE_MS) {                  // the theme's ending picture first, then the roles
            picture(scene, 0, 0, W, H);
            fill.setShader(new LinearGradient(0, 0, 0, Y(260), 0xB0000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, Y(260), fill);
            fill.setShader(null);
            fit(fell ? P("end.informant") : P("end.family"), 960, 130, 88, 1760, GOLD, serif, Paint.Align.CENTER);
            postInvalidateDelayed(200);
            return;
        }
        if (scene != null) { picture(scene, 0, 0, W, H); dim(0.6f); }
        else { board(g); dim(0.7f); }
        panel(260, 90, 1660, 990, fell ? P("end.informant") : P("end.family"));
        String why;
        switch (o) {
            case FAMILY_CARDS: why = P("end.family.cards"); break;
            case CHIEF_EXECUTED: why = P("end.chief.executed"); break;
            case INFORMANT_CARDS: why = P("end.informant.cards"); break;
            default: why = P("end.chief.elected");
        }
        if (!icon(fell ? "win_bad" : "win_good", 960, 222, 130, 1f)) {
            if (!fell) crown(960, 230, GOLD);
            else if (mafiaArt()) handcuffs(960, 230);
            else crown(960, 230, STAMP);
        }
        fit(why, 960, 330, 44, 1240, INK, serif, Paint.Align.CENTER);
        int n = g.players();
        float w = 220, gap = 16;
        int perRow = n > 5 ? (n + 1) / 2 : n;
        for (int i = 0; i < n; i++) {
            int row = i / perRow, idx = i % perRow, inRow = row == 0 ? perRow : n - perRow;
            float x0 = 960 - (inRow * w + (inRow - 1) * gap) / 2 + idx * (w + gap), y0 = 390 + row * 240;
            Rules.Role r = g.role(i);
            boolean fam = r == Rules.Role.FAMILY;
            rrect(x0, y0, x0 + w, y0 + 210, 8, fam ? CREAM : KRAFT);
            frame(x0 + 6, y0 + 6, x0 + w - 6, y0 + 204, 4, 2, fam ? BORDEAUX : 0xFF4A2E14);
            fit(room.name(i), x0 + w / 2, y0 + 66, 36, w - 24, INK, serif, Paint.Align.CENTER);
            String role = r == Rules.Role.CHIEF ? P("role.chief") : r == Rules.Role.INFORMANT ? P("role.informant") : P("role.family");
            fit(role, x0 + w / 2, y0 + 130, 28, w - 24, fam ? BORDEAUX : STAMP, r == Rules.Role.FAMILY ? serif : type, Paint.Align.CENTER);
            if (!g.alive(i)) fit(P("exile.gone"), x0 + w / 2, y0 + 176, 22, w - 24, 0xFF6A5040, sans, Paint.Align.CENTER);
        }
        txt(T.t("OK pour quitter"), 960, 950, 26, 0xFF6A5040, sans, Paint.Align.CENTER);
    }

    // ------------------------------------------------------------------ overlays

    private void drawQrOverlay() {
        dim(0.75f);
        riservato(960 - 330, 90, 660, room.stage() == Room.Stage.LOBBY ? T.t("Scannez pour prendre place") : T.t("Reprendre sa place"));
        fit(T.t("RETOUR pour revenir au plateau"), 960, 1052, 24, 1700, MUTED, sans, Paint.Align.CENTER);
    }

    private void drawClaim() {
        dim(0.7f);
        panel(420, 300, 1500, 780, T.t("Reconnexion"));
        fit(String.format(T.t("Un téléphone veut reprendre la place de %s"), name(room.pendingClaim())), 960, 470, 46, 980, INK, serif, Paint.Align.CENTER);
        wrap(T.t("C'est bien la bonne personne ? Sinon, refusez : personne ne doit voler le rôle d'un autre."), 520, 520, 880, 30, INK, sans, Layout.Alignment.ALIGN_CENTER);
        txt(T.t("OK : accepter    ·    RETOUR : refuser"), 960, 720, 32, BORDEAUX, sansMedium, Paint.Align.CENTER);
    }

    private void drawQuit() {
        dim(0.7f);
        panel(520, 340, 1400, 740, null);
        txt(T.t("Quitter la partie ?"), 960, 460, 56, INK, serif, Paint.Align.CENTER);
        boolean over = room.stage() == Room.Stage.LOBBY;
        wrap(over ? T.t("Les joueurs assis devront reprendre place.") : T.t("La partie est sauvegardée : vous pourrez la reprendre depuis le menu Party games."),
                600, 500, 720, 28, INK, sans, Layout.Alignment.ALIGN_CENTER);
        txt(T.t("OK : quitter    ·    RETOUR : rester"), 960, 680, 30, BORDEAUX, sansMedium, Paint.Align.CENTER);
    }

    // ------------------------------------------------------------------ resources

    private byte[] raw(int id) {
        try { return readAll(getResources().openRawResource(id)); } catch (Exception e) { return new byte[0]; }
    }

    private String text(int id) {
        try { return new String(raw(id), "UTF-8"); } catch (Exception e) { return ""; }
    }

    private Typeface font(String file, byte[] bytes, Typeface fallback) {
        try {
            File f = new File(getContext().getCacheDir(), file);
            if (!f.isFile() || f.length() != bytes.length) {
                FileOutputStream o = new FileOutputStream(f);
                o.write(bytes);
                o.close();
            }
            return Typeface.createFromFile(f);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        } finally {
            in.close();
        }
    }
}
