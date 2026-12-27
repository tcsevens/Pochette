package app.pochette.tv.ui;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.KitchenTimer;
import app.pochette.tv.core.T;
import app.pochette.tv.sonos.SonosClient;
import app.pochette.tv.theme.ThemePreview;
import app.pochette.tv.theme.Themes;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Side navigation bar + transport controls, drawn by hand so that it never plays a system "click"
 * (a click makes some soundbars switch to the TV input and cut the music).
 */
public class MenuOverlay extends View {
    public static final int SEC_PLAY = 0, SEC_AMB = 1, SEC_FAV = 2, SEC_ROOMS = 3, SEC_GAMES = 4, SEC_DISPLAY = 5, SEC_SETTINGS = 6, SEC_HELP = 7;
    public static final String[] SEC_NAMES = {"Lecture", "Ambiances", "Favoris", "Pièces", "Party games", "Affichage", "Réglages", "À propos"};
    private static final int[] SEC_ICONS = {0, 5, 8, 1, 6, 2, 3, 4};

    /** One ambiance card of the grid. theme = Ambiance.T_*, or -1 for the "new" card. */
    public static final class Card {
        public String name, sub;
        public int theme;
        public int c0, c1, icon = -1;     // game cards: own colours and pictogram
        /** A card as wide as the whole row (The Infiltrators), or a small round « i » in the bottom right corner. */
        public boolean wide, mini;
        /** Illustrated theme tile of The Infiltrators (InfiltratorsTile.ART_*), 0 for a plain card. */
        public int art;
        public Card wide() { wide = true; return this; }
        public Card mini() { mini = true; return this; }
        /** A small text button in the bottom right row (left of the « i »). */
        public boolean pill;
        public Card pill() { mini = true; pill = true; return this; }
        public Card art(int a) { art = a; return this; }
        /** Illustrated game card: a res/raw picture (810 × 300), its drawing on the right, the text on the left. */
        public String img;
        public Card img(String name) { img = name; return this; }
        public Card(String name, String sub, int theme) { this.name = name; this.sub = sub; this.theme = theme; }
        public Card(String name, String sub, int c0, int c1, int icon) { this.name = name; this.sub = sub; this.theme = -2; this.c0 = c0; this.c1 = c1; this.icon = icon; }
    }
    public static final int ROW_CHIPS = 0, ROW_TOGGLE = 1, ROW_ACTION = 2, ROW_CHECK = 3, ROW_TEXT = 4, ROW_BUTTON = 5, ROW_SLIDER = 6, ROW_QR = 7;

    public static final class Row {
        public String id, label;
        public int kind;
        public String[] options;
        public int selected;
        /** Slider rows: selected goes from 0 to max. */
        public int max;
        public boolean on;
        /** Chips row drawn as a strip of preview cards instead of pills. */
        public boolean cards;
        public int dot;     // text rows: 0 none, 1 green, 2 orange, 3 grey (a small flat square before the text)
        /** Rows of a list to rearrange: position shown before the label (0 = not such a row), and picked up. */
        public int num;
        public boolean grabbed;
        /** Items of a list to rearrange that can be deleted: a bin at the end of the row (▶, then OK twice). */
        public boolean trash;
        public Row deletable() { trash = true; return this; }
        /** Check rows with a star at the end (▶ toggles it): 0 none, 1 off, 2 on. */
        public int star;
        public Row starred(boolean on) { star = on ? 2 : 1; return this; }

        static Row make(String id, int kind, String label) {
            Row r = new Row();
            r.id = id; r.kind = kind; r.label = label;
            return r;
        }
        public static Row chips(String id, String label, String[] opts, int sel) {
            Row r = make(id, ROW_CHIPS, label); r.options = T.arr(opts); r.selected = sel; return r;
        }
        public static Row cards(String id, String label, String[] opts, int sel) { Row r = chips(id, label, opts, sel); r.cards = true; return r; }
        public static Row toggle(String id, String label, boolean on) { Row r = make(id, ROW_TOGGLE, label); r.on = on; return r; }
        public static Row slider(String id, String label, int value, int max) { Row r = make(id, ROW_SLIDER, label); r.selected = value; r.max = max; return r; }
        public static Row action(String id, String label) { return make(id, ROW_ACTION, label); }
        /** An item of a list to rearrange: OK picks it up, ▲▼ move it, OK puts it down. */
        public static Row sortItem(String id, String label, int num, boolean grabbed) { Row r = make(id, ROW_ACTION, label); r.num = num; r.grabbed = grabbed; return r; }
        /** Sonos Radio among the favourites: a taller row with its own colour. */
        public boolean radio;
        public static Row radio(String id) { Row r = make(id, ROW_ACTION, "Sonos Radio"); r.radio = true; return r; }
        /** Favourites drawn as covers: the line under the title, and the address of the cover (four of them: a mosaic). */
        public boolean cover;
        public String sub = "";
        public List<String> arts;
        public static Row cover(String id, String title, String sub, List<String> arts) {
            Row r = make(id, ROW_ACTION, title); r.cover = true; r.sub = sub; r.arts = arts; return r;
        }
        /** A room: its loudspeaker on a tile (brick red when it belongs to the group on screen), a star, a tick. */
        public boolean room, lit;
        public static Row room(String id, String name, boolean on, boolean lit) { Row r = check(id, name, on); r.room = true; r.lit = lit; return r; }
        /** The button of a list, in the top right corner next to the title (always the last row). */
        public boolean corner;
        public static Row corner(String id, String label) { Row r = action(id, label); r.corner = true; return r; }
        public static Row check(String id, String label, boolean on) { Row r = make(id, ROW_CHECK, label); r.on = on; return r; }
        public static Row button(String id, String label) { return make(id, ROW_BUTTON, label); }
        public static Row text(String label) { return make(null, ROW_TEXT, label); }
        /** A card with a QR code on the left and a title, a text and an address on the right (not focusable). */
        public static Row qr(String url, String title, String text, String shown) {
            Row r = make(null, ROW_QR, title); r.options = new String[]{url, text, shown}; return r;
        }
        public static Row head(String label) { Row r = make(null, ROW_TEXT, label); r.dot = -1; return r; }
        public static Row status(String label, int dot) { Row r = make(null, ROW_TEXT, label); r.dot = dot; return r; }
        boolean focusable() { return kind != ROW_TEXT && kind != ROW_QR; }
    }

    public interface Host {
        void onOpen(int section);
        List<Row> rows(int section);
        void onChoice(int section, Row row, int index);
        void onActivate(int section, Row row);
        void transport(int which); // 0 previous, 1 play/pause, 2 next
        boolean isPlaying();
        /** Current (or previewed) position and duration in ms; duration 0 = live stream. */
        long positionMs();
        long durationMs();
        void seekStep(int dir, int repeat);
        void seekCommit();
        /** True when a music screen is showing, so the player strip is shown at the bottom. */
        boolean stripOn();
        /** Rooms playing, shown small in the menu bars ("" = hidden). */
        String roomsLabel();
        /** Group volume 0..100 (-1 unknown), mute state, and a volume step (dir +1 / -1, repeat count of the key). */
        int volume();
        boolean muted();
        void volumeStep(int dir, int repeat);
        /** The rooms of the playing group, their own volumes (-1 while unknown), setting one, and reading them again. */
        String[] roomNames();
        int[] roomVolumes();
        void roomVolumeSet(int idx, int vol);
        void roomVolumesLoad();
        /** Kitchen timer: the duration last chosen (minutes), remembering it, starting and cancelling. */
        int timerMin();
        void timerMin(int minutes);
        void timerStart(long ms);
        void timerCancel();
        /** Room taken by the overlay on the left, right and bottom (px), so the music can move aside. */
        void insets(float left, float right, float bottom);
        /** Ambiances: the cards, launching one (OK) and editing one (long OK). */
        List<Card> cards();
        List<Card> gameCards();
        boolean gameGrid();
        /** The Favourites show their covers (not a list of stations). */
        boolean coverGrid();
        /** Name of the game being set up, or null. */
        String gameTitle();
        /** Title and line under it for the games grid when a folder of games is open (null: the normal « Party games »). */
        String gameGridTitle();
        String gameGridSub();
        /** Guest Wi-Fi button at the bottom of the menu: {QR payload, network name}, or null. */
        String[] wifiInMenu();
        /** Shows the guest Wi-Fi QR code full size (OK hides it). */
        void showWifi();
        /** Title fonts of The Infiltrators tiles: 0 Les Consiglieri, 1 Lutins &amp; Leprechauns; null if missing. */
        Typeface gameFont(int which);
        void gamePick(int index);
        void cardLaunch(int index);
        void cardEdit(int index);
        /** True while the Ambiances section shows rows (editor, playlist picker) instead of the cards. */
        boolean ambRows();
        /** Reorder mode of the Ambiances cards: on, a card picked up, pick up / put down, move a card, Back. */
        boolean ambReorder();
        boolean ambGrabbed();
        void ambGrab();
        int ambMove(int from, int to);
        void ambReorderBack();
        /** Back inside a section; true when the host went one page back itself. */
        boolean onBack(int section);
        /** Moves the picked-up item of a list to rearrange one step (dir -1 up, +1 down); the id of its row afterwards, or null. */
        String sortMove(int section, Row row, int dir);
        /** Deletes that item of a list to rearrange; the id of the row to put the cursor on afterwards, or null. */
        String sortDelete(int section, Row row);
        /** The shared queue's card over the music (« File » button of the bottom bar). */
        void openQueueCard();
        /** « File » stays in the bar as long as a music service is ready (and the owner did not hide it). */
        boolean queueButton();
        /** OK held 3 s on « File »: the queue's code on screen, on or off; returns the new state. */
        boolean queueQrToggle();
        /** Ring of a held OK on « File » (0..1), -1 hides it. */
        void queueHold(float p);
        void toast(String t);
        /** ▶ on a check row with a star: toggles the star. */
        void starToggle(int section, Row row);
        /** Next tracks of the queue and jumping to one of them. */
        List<SonosClient.Item> upNext();
        void queueJump(int index);
    }

    private static final int[] T_ORDER = {4, 0, 1, 2, 3};
    private static final int Z_TRANSPORT = 0, Z_RAIL = 1, Z_PANEL = 2, Z_SEEK = 3, Z_GRID = 4, Z_QUEUE = 5;
    private static final long HIDE_TRANSPORT_MS = 6000, HIDE_MENU_MS = 30000;
    private static final int ACCENT = 0xFFE8664A;
    /** One focus ring and one "selected" colour for every kind of control. */
    private static final int FOCUS = 0xFFF2C66B, OK_GREEN = 0xFF34D27B;

    private final Host host;
    private boolean visible;
    private int zone = Z_TRANSPORT, tIdx = 1, railIdx = SEC_AMB, rowIdx;
    private boolean wifiFocus;       // on the rail: the small Wi-Fi button under the sections
    private int previewSection = -1;
    private int gridIdx, qIdx, gridRow0;
    private boolean okDown, okLong;
    private boolean rv;                  // the per-room volume panel is open
    private int rvIdx;                   // 0 = whole group, then one row per room
    private boolean tm;                  // the timer panel is open
    private int tmRow, tmMin = 10;       // row 0 = duration + start, row 1 = stop (when running)
    /** Chip under the cursor in the focused row (-1 = on the current choice). Moving does not apply; OK does. */
    private int chipCursor = -1;
    private List<Row> rows = new ArrayList<Row>();
    private long lastActive;
    private float scroll;
    private float lastL = -1, lastR = -1, lastB = -1;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Icons icons = new Icons();
    private final RectF irf = new RectF();
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            // the left rail and its pages stay until BACK; only the bottom bar closes by itself
            if (rv || tm) {                         // these panels close by themselves after 10 s without a key
                if (SystemClock.uptimeMillis() - lastActive > 10000) { hide(); return; }
                postDelayed(this, 500);
                return;
            }
            long limit = zone == Z_TRANSPORT ? HIDE_TRANSPORT_MS : (zone == Z_QUEUE || zone == Z_SEEK) ? HIDE_MENU_MS : Long.MAX_VALUE;
            if (limit != Long.MAX_VALUE && SystemClock.uptimeMillis() - lastActive > limit) hide();
            else postDelayed(this, 500);
        }
    };

    public MenuOverlay(Context c, Host host) {
        super(c);
        this.host = host;
        setSoundEffectsEnabled(false);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }


    // ---- the player strip is part of the screen: always there, optionally fading out when idle
    private int stripSec = 10;
    private long stripUntil;
    private float stripA = 1f;
    public void setAutoHide(int sec) { stripSec = sec; wake(); }
    /** The bottom bar is showing on its auto-hide timer (not the full menu). */
    public boolean stripUp() {
        return !visible && stripSec > 0 && host.stripOn() && host.isPlaying() && stripUntil - SystemClock.uptimeMillis() > 0;
    }
    /** The bottom bar is there for good: always on (Settings), or the music is paused. */
    public boolean stripStays() { return !visible && host.stripOn() && (stripSec <= 0 || !host.isPlaying()); }
    public void dismissStrip() { stripUntil = 0; invalidate(); }
    public void wake() { stripUntil = SystemClock.uptimeMillis() + Math.max(1, stripSec) * 1000L; invalidate(); }
    private int al(int col) { return (((int) ((col >>> 24) * stripA)) << 24) | (col & 0xFFFFFF); }
    private float stripAlpha(long now) {
        if (visible || stripSec <= 0) return 1f;
        if (!host.isPlaying()) {                 // paused: the bar stays, and the timer restarts when the music resumes
            stripUntil = now + Math.max(1, stripSec) * 1000L;
            return 1f;
        }
        return Math.max(0f, Math.min(1f, (stripUntil - now) / 700f));
    }
    private float stripHeight(float s) { return (host.durationMs() > 0 ? 106f : 72f) * s; }

    private int railAlpha = 0xD9, panelAlpha = 0xCC, stripBgAlpha = 0xD0 - 2 * (0xD0 - 0x30) / 10;

    /** Bottom player strip background, from 0 (as before) to 10 (almost see-through). */
    public void setStripTransparency(int t) {
        int v = Math.max(0, Math.min(10, t));
        stripBgAlpha = 0xD0 - v * (0xD0 - 0x30) / 10;
        invalidate();
    }

    /** Transparency from 0 (almost opaque) to 10 (very transparent). */
    public void setTransparency(int t) {
        int v = Math.max(0, Math.min(10, t));
        railAlpha = 0xFA - v * (0xFA - 0x59) / 10;
        panelAlpha = 0xF8 - v * (0xF8 - 0x50) / 10;
        invalidate();
    }

    public boolean isOpen() { return visible; }
    /** That section is on screen. */
    public boolean shows(int section) { return visible && railIdx == section && (zone == Z_RAIL || zone == Z_PANEL || zone == Z_GRID); }

    private boolean gridNow() { return (railIdx == SEC_AMB && !host.ambRows()) || (railIdx == SEC_GAMES && host.gameGrid()); }
    private final CoverGrid covers = new CoverGrid(this);
    private boolean coversNow() { return railIdx == SEC_FAV && host.coverGrid(); }
    private List<Card> gridCards() { return railIdx == SEC_GAMES ? host.gameCards() : host.cards(); }

    // grid layout: row, first column and width (in columns) of each card; a mini card sits apart, bottom right
    private int[] lr = new int[0], lc = new int[0], ls = new int[0];
    private int lRows, lMini = -1;
    private final List<Integer> minis = new ArrayList<>();
    private void layout(List<Card> cs) {
        int n = cs.size(), r = 0, c = 0;
        lr = new int[n]; lc = new int[n]; ls = new int[n]; lMini = -1; minis.clear();
        for (int i = 0; i < n; i++) {
            Card cd = cs.get(i);
            if (cd.mini) { if (lMini < 0) lMini = i; minis.add(i); lr[i] = -1; continue; }
            if (cd.wide) {                                     // the rest of the row when two columns are free, else a whole row
                if (c > 1) { r++; c = 0; }
                lr[i] = r; lc[i] = c; ls[i] = 3 - c; r++; c = 0; continue;
            }
            lr[i] = r; lc[i] = c; ls[i] = 1;
            if (++c == 3) { r++; c = 0; }
        }
        lRows = c > 0 ? r + 1 : r;
    }
    /** The card of that row under that column, or the row's last card when the row is shorter. */
    private int cardAt(int row, int col) {
        int last = -1;
        for (int i = 0; i < lr.length; i++) {
            if (lr[i] != row) continue;
            if (col >= lc[i] && col < lc[i] + ls[i]) return i;
            if (lc[i] < col) last = i;
        }
        return last;
    }
    private int lastInGrid() { for (int i = lr.length - 1; i >= 0; i--) if (lr[i] >= 0) return i; return 0; }
    /** Moves the grid focus; false when the move leaves the grid to the left. */
    private boolean gridMove(boolean left, boolean right, boolean up, boolean down) {
        layout(gridCards());
        int i = gridIdx;
        if (minis.contains(i)) {                                   // the small buttons of the bottom row
            int k = minis.indexOf(i);
            if (right && k + 1 < minis.size()) gridIdx = minis.get(k + 1);
            else if (left && k > 0) gridIdx = minis.get(k - 1);
            else if (left || up) gridIdx = lastInGrid();
            return true;
        }
        if (right) {
            if (i + 1 < lr.length && lr[i + 1] == lr[i]) gridIdx = i + 1;
            else if (lMini >= 0 && lr[i] == lRows - 1) gridIdx = lMini;
        } else if (left) {
            if (lc[i] == 0) return false;
            gridIdx = i - 1;
        } else if (down) {
            int to = lr[i] + 1 < lRows ? cardAt(lr[i] + 1, lc[i]) : -1;
            if (to >= 0) gridIdx = to;
            else if (lMini >= 0) gridIdx = lMini;
        } else if (up && lr[i] > 0) {
            int to = cardAt(lr[i] - 1, lc[i]);
            if (to >= 0) gridIdx = to;
        }
        return true;
    }

    public void show(boolean menu) {
        visible = true;
        if (menu) { zone = Z_RAIL; enterRailItem(); }
        else { zone = Z_TRANSPORT; tIdx = 1; }
        bump();
    }

    /** Opens the menu on the games section, on the card at that grid position (after a game of The Infiltrators). */
    public void showGames(int card) {
        railIdx = SEC_GAMES;
        visible = true;
        previewSection = -1;
        enterRailItem();
        zone = host.gameGrid() ? Z_GRID : Z_PANEL;
        if (zone == Z_PANEL) rowIdx = Math.max(0, firstFocusable());
        gridTo(card);
        bump();
    }

    /** Shortcut from the main screen: open the left menu on its first section (Lecture). */
    public void showRail() { railIdx = SEC_PLAY; show(true); }

    public void hide() {
        visible = false;
        rv = false;
        tm = false;
        wake();
        zone = Z_TRANSPORT;
        previewSection = -1;
        removeCallbacks(tick);
        invalidate();
    }

    /** Rebuild the rows of the open section (after a setting changed elsewhere). */
    /** The row whose bin has the cursor (null: none), and whether it asks for the second OK. */
    private Row trashRow;
    private boolean trashAsk;

    public void refresh() {
        trashRow = null; trashAsk = false;
        if (visible && (zone == Z_RAIL || zone == Z_PANEL || zone == Z_GRID) && railIdx != SEC_PLAY) {
            rows = host.rows(railIdx);
            if (rowIdx >= rows.size()) rowIdx = Math.max(0, rows.size() - 1);
            if (zone == Z_PANEL && (rowIdx < 0 || rowIdx >= rows.size() || !rows.get(rowIdx).focusable())) rowIdx = Math.max(0, firstFocusable());
        }
        invalidate();
    }

    /** Puts the cursor on the first of these rows that exists (after a move, the cursor stays on the same button). */
    public void focusOn(String... ids) {
        for (String id : ids) for (int i = 0; i < rows.size(); i++) {
            if (id.equals(rows.get(i).id) && rows.get(i).focusable()) { rowIdx = i; invalidate(); return; }
        }
    }

    private void bump() {
        lastActive = SystemClock.uptimeMillis();
        removeCallbacks(tick);
        postDelayed(tick, 500);
        invalidate();
    }

    private void enterRailItem() {
        if (railIdx != SEC_PLAY && previewSection != railIdx) {
            host.onOpen(railIdx);
            previewSection = railIdx;
        }
        rows = railIdx == SEC_PLAY ? new ArrayList<Row>() : host.rows(railIdx);
        scroll = 0;
        covers.reset();
    }

    private int firstFocusable() {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).cover) return i;       // the covers come before the buttons above them
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).focusable()) return i;
        return -1;
    }

    // ================================================================ keys

    /** Returns true when the key was used by the overlay. */
    public boolean onKey(int code, KeyEvent e) {
        boolean first = e.getRepeatCount() == 0;
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean toContent = code == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean toEdge = code == KeyEvent.KEYCODE_DPAD_LEFT;
        boolean up = code == KeyEvent.KEYCODE_DPAD_UP, down = code == KeyEvent.KEYCODE_DPAD_DOWN;
        boolean back = code == KeyEvent.KEYCODE_BACK;
        boolean menuKey = code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS
                || code == KeyEvent.KEYCODE_GUIDE || code == KeyEvent.KEYCODE_INFO;

        if (!visible) {
            if (back) return false;
            if (ok || up || down || toContent || toEdge || menuKey) {
                if (first) show(menuKey);
                return true;
            }
            return false;
        }
        bump();
        if (rv) {                                                          // per-room volume panel
            int rows = 1 + host.roomNames().length;
            if (back || (ok && first)) { rv = false; }
            else if (up && first) rvIdx = Math.max(0, rvIdx - 1);
            else if (down && first) rvIdx = Math.min(rows - 1, rvIdx + 1);
            else if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                int dir = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1, step = e.getRepeatCount() < 12 ? 2 : 4;
                if (rvIdx == 0) host.volumeStep(dir, e.getRepeatCount());
                else {
                    int[] v = host.roomVolumes();
                    int cur = rvIdx - 1 < v.length ? v[rvIdx - 1] : -1;
                    if (cur >= 0) host.roomVolumeSet(rvIdx - 1, cur + dir * step);
                }
            }
            bump();
            invalidate();
            return true;
        }
        if (tm) {                                                          // kitchen timer panel
            boolean run = KitchenTimer.running();
            int rowsN = run ? 2 : 1;
            if (back) tm = false;
            else if (up && first) tmRow = Math.max(0, tmRow - 1);
            else if (down && first) tmRow = Math.min(rowsN - 1, tmRow + 1);
            else if ((code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) && tmRow == 0) {
                int dir = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1, step = e.getRepeatCount() < 10 ? 1 : 5;
                tmMin = Math.max(1, Math.min(240, tmMin + dir * step));
                host.timerMin(tmMin);
            } else if (ok && first) {
                if (tmRow == 0) host.timerStart(tmMin * 60000L); else host.timerCancel();
                tm = false;
            }
            bump();
            invalidate();
            return true;
        }
        bump();
        if (back) {
            if (!first) return true;
            if (zone == Z_GRID && railIdx == SEC_AMB && host.ambReorder()) { host.ambReorderBack(); gridIdx = Math.min(gridIdx, Math.max(0, gridCards().size() - 1)); invalidate(); return true; }
            if (zone == Z_GRID && railIdx == SEC_GAMES && host.onBack(railIdx)) {   // out of a folder of games: back on its tile
                List<Card> cs = gridCards();
                gridIdx = 0; gridRow0 = 0;
                for (int i = 0; i < cs.size(); i++) if (cs.get(i).wide) gridIdx = i;
                invalidate();
                return true;
            }
            if (zone == Z_PANEL && trashRow != null) { trashRow = null; trashAsk = false; invalidate(); return true; }
            if (zone == Z_PANEL && host.onBack(railIdx)) {
                rows = host.rows(railIdx);
                chipCursor = -1;
                if (gridNow()) zone = Z_GRID;
                else rowIdx = Math.max(0, firstFocusable());
            } else if (zone == Z_PANEL || zone == Z_GRID) zone = Z_RAIL;
            else hide();
            invalidate();
            return true;
        }
        if (menuKey) { if (first) { zone = Z_RAIL; enterRailItem(); invalidate(); } return true; }

        if (zone == Z_TRANSPORT) {
            boolean hasQ = !host.upNext().isEmpty();
            boolean goRight = code == KeyEvent.KEYCODE_DPAD_RIGHT, goLeft = code == KeyEvent.KEYCODE_DPAD_LEFT;
            if (tIdx == 5 && (goRight || goLeft) && first) {                // the timer, left of « File »
                if (goLeft) {
                    if (hasQ) { zone = Z_QUEUE; qIdx = Math.max(0, Math.min(qShown, Math.min(3, host.upNext().size())) - 1); }
                    else tIdx = 3;
                } else if (host.queueButton()) tIdx = 6;
                else if (toEdge) { zone = Z_RAIL; enterRailItem(); }
            } else if (tIdx == 6 && (goRight || goLeft) && first) {         // « File » (shared queue), far right
                if (goLeft) tIdx = 5;
                else if (toEdge) { zone = Z_RAIL; enterRailItem(); }
            } else if ((goRight || goLeft) && first) {
                // left to right: info (4), previous (0), play (1), next (2), volume (3), alarm (5)
                int pos = tIdx == 4 ? 0 : tIdx + 1;
                if (goRight && pos < 4) tIdx = T_ORDER[pos + 1];
                else if (goLeft && pos > 0) tIdx = T_ORDER[pos - 1];
                else if (goRight && hasQ) { zone = Z_QUEUE; qIdx = 0; }
                else if (goRight && !toEdge) tIdx = 5;
                else if (toEdge) { zone = Z_RAIL; enterRailItem(); }
            } else if (tIdx == 3 && (up || down)) {
                host.volumeStep(up ? 1 : -1, e.getRepeatCount());
            } else if (up && first) {
                if (host.durationMs() > 0) zone = Z_SEEK; else { zone = Z_RAIL; enterRailItem(); }
            } else if (ok && tIdx == 3) {                                   // volume: OK mutes, a long OK opens the rooms
                if (first) { okDown = true; okLong = false; }
                else if (okDown && !okLong && e.getRepeatCount() >= 6) {
                    okLong = true;
                    rv = true; rvIdx = 0;
                    host.roomVolumesLoad();
                }
            } else if (ok && first && tIdx == 5) {
                tm = true; tmRow = 0; tmMin = host.timerMin();
            } else if (ok && tIdx == 6) {                                    // « File »: OK = its card, OK held 3 s = its code on screen on / off
                long now = android.os.SystemClock.uptimeMillis();
                if (first) { okDown = true; okLong = false; qDownAt = now; }
                else if (okDown && !okLong) {
                    long held = now - qDownAt;
                    if (held >= 3000) {
                        okLong = true;
                        host.queueHold(-1f);
                        boolean on = host.queueQrToggle();
                        host.toast(on ? T.t("QR de la Jam Party affiché à l'écran") : T.t("QR de la Jam Party masqué"));
                    } else if (held >= 350) host.queueHold(held / 3000f);    // the same filling ring as the remote mode
                }
            } else if (ok && first) {
                host.transport(tIdx);
            }
            invalidate();
            return true;
        }

        if (zone == Z_QUEUE) {
            int n = Math.min(qShown, Math.min(3, host.upNext().size()));
            if (n == 0) { zone = Z_TRANSPORT; invalidate(); return true; }
            if (qIdx >= n) qIdx = n - 1;
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT && first) {
                if (qIdx < n - 1) qIdx++;
                else { zone = Z_TRANSPORT; tIdx = 5; }
            } else if (code == KeyEvent.KEYCODE_DPAD_LEFT && first) {
                if (qIdx > 0) qIdx--;
                else { zone = Z_TRANSPORT; tIdx = 3; }
            }
            else if (up && first) { if (host.durationMs() > 0) zone = Z_SEEK; else { zone = Z_RAIL; enterRailItem(); } }
            else if (ok && first) { host.queueJump(qIdx); zone = Z_TRANSPORT; tIdx = 1; }
            invalidate();
            return true;
        }

        if (zone == Z_SEEK) {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                host.seekStep(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1, e.getRepeatCount());
            } else if (down && first) {
                zone = Z_TRANSPORT; tIdx = 1;
            } else if (up && first) {
                zone = Z_RAIL; enterRailItem();
            } else if (ok && first) {
                host.transport(1);
            }
            invalidate();
            return true;
        }

        if (zone == Z_GRID) {
            int n = gridCards().size();
            if (n == 0) { zone = Z_RAIL; invalidate(); return true; }
            if (gridIdx >= n) gridIdx = n - 1;
            int col = gridIdx % 3;
            if (railIdx == SEC_AMB && host.ambReorder()) {          // reorder mode: OK picks a card up or puts it down, arrows move it
                if (ok) { if (first) host.ambGrab(); }
                else if (host.ambGrabbed()) {
                    int to = gridIdx;
                    if (code == KeyEvent.KEYCODE_DPAD_RIGHT) to = gridIdx + 1;
                    else if (code == KeyEvent.KEYCODE_DPAD_LEFT) to = gridIdx - 1;
                    else if (down) to = gridIdx + 3;
                    else if (up) to = gridIdx - 3;
                    if (to >= 0 && to < n) gridIdx = host.ambMove(gridIdx, to);
                } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { if (col < 2 && gridIdx + 1 < n) gridIdx++; }
                else if (code == KeyEvent.KEYCODE_DPAD_LEFT) { if (col > 0) gridIdx--; }
                else if (down) { if (gridIdx + 3 < n) gridIdx += 3; else if (gridIdx / 3 < (n - 1) / 3) gridIdx = n - 1; }
                else if (up) { if (gridIdx >= 3) gridIdx -= 3; }
                invalidate();
                return true;
            }
            if (ok) {
                if (first) { okDown = true; okLong = false; }
                else if (okDown && !okLong && railIdx == SEC_AMB) {            // held: edit instead of launching
                    okLong = true;
                    host.cardEdit(gridIdx);
                    if (host.ambRows()) openAmbRows();
                }
            } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_LEFT || up || down) {
                boolean left = code == KeyEvent.KEYCODE_DPAD_LEFT;
                if (!gridMove(left, code == KeyEvent.KEYCODE_DPAD_RIGHT, up, down) && first) zone = Z_RAIL;
            }
            invalidate();
            return true;
        }

        if (zone != Z_RAIL) wifiFocus = false;
        if (zone == Z_RAIL && wifiFocus) {                                  // the Wi-Fi button: OK shows the QR code big
            if (host.wifiInMenu() == null) wifiFocus = false;
            else if (up && first) wifiFocus = false;
            else if (ok && first) host.showWifi();
            invalidate();
            return true;
        }
        if (zone == Z_RAIL) {
            if (up && railIdx > 0) { railIdx--; enterRailItem(); }
            else if (down && railIdx < SEC_NAMES.length - 1) { railIdx++; enterRailItem(); }
            else if (down && first && host.wifiInMenu() != null) wifiFocus = true;
            else if ((toContent || ok) && first) {
                if (railIdx == SEC_PLAY) { zone = Z_TRANSPORT; tIdx = 1; }
                else if (gridNow()) {
                    host.onOpen(railIdx);
                    zone = Z_GRID;
                    okDown = false;     // this OK press opened the grid; it must not launch a card on release
                }
                else {
                    host.onOpen(railIdx);
                    rows = host.rows(railIdx);
                    rowIdx = firstFocusable();
                    chipCursor = -1;
                    zone = Z_PANEL;
                    if (rowIdx < 0) rowIdx = 0;
                }
            }
            invalidate();
            return true;
        }

        // Z_PANEL
        if (rows.isEmpty()) { if (toEdge) zone = Z_RAIL; invalidate(); return true; }
        Row r = rows.get(Math.min(rowIdx, rows.size() - 1));
        if (coversNow() && (up || down || toContent || toEdge)) {
            if (r.grabbed) {
                String nid = host.sortMove(railIdx, r, up ? -CoverGrid.COLS : down ? CoverGrid.COLS : toEdge ? -1 : 1);
                if (nid != null) { rows = host.rows(railIdx); focusOn(nid); }
            } else {
                int to = covers.move(rows, rowIdx, up, down, toEdge);
                if (to >= 0) rowIdx = to;
                else if (first) zone = Z_RAIL;
            }
            invalidate();
            return true;
        }
        if (trashRow != null && trashRow == r) {                          // the bin has the cursor: OK asks, OK again deletes
            if (ok) {
                if (!first) return true;
                if (!trashAsk) { trashAsk = true; invalidate(); return true; }
                String nid = host.sortDelete(railIdx, r);
                trashRow = null; trashAsk = false;
                rows = host.rows(railIdx);
                if (rowIdx >= rows.size()) rowIdx = Math.max(0, rows.size() - 1);
                if (nid != null) focusOn(nid);
                invalidate();
                return true;
            }
            trashRow = null; trashAsk = false;
            if (!(up || down)) { invalidate(); return true; }               // ◀ (or anything else) only leaves the bin
        } else trashRow = null;
        if (toContent && r.star > 0) {
            if (first) {
                String sid = r.id;
                host.starToggle(railIdx, r);
                rows = host.rows(railIdx);
                focusOn(sid);
            }
            invalidate();
            return true;
        }
        if (toContent && r.num > 0 && r.trash && !r.grabbed) { if (first) { trashRow = r; trashAsk = false; } invalidate(); return true; }
        if ((up || down) && r.grabbed) {                                   // a picked-up item follows the arrows
            String nid = host.sortMove(railIdx, r, up ? -1 : 1);
            if (nid != null) { rows = host.rows(railIdx); focusOn(nid); }
            invalidate();
            return true;
        }
        if (rows.get(rows.size() - 1).corner && ((up && rowIdx == firstFocusable()) || (down && r.corner))) {      // the button at the top: above the first row, after the last one
            rowIdx = up ? rows.size() - 1 : Math.max(0, firstFocusable());
            invalidate();
            return true;
        }
        if (up || down) {
            chipCursor = -1;
            int i = rowIdx;
            do { i += up ? -1 : 1; } while (i >= 0 && i < rows.size() && !rows.get(i).focusable());
            if (i >= 0 && i < rows.size()) rowIdx = i;
            else if (firstFocusable() < 0) scroll += (up ? -1 : 1) * getHeight() * 0.08f;
        } else if (r.kind == ROW_CHIPS && (toContent || toEdge)) {
            int dir = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
            int curChip = chipCursor < 0 ? r.selected : chipCursor;
            int n = curChip + dir;
            if (n >= 0 && n < r.options.length) {
                chipCursor = n;
            } else if (toEdge && first) {
                chipCursor = -1;
                zone = Z_RAIL;
            }
        } else if (r.kind == ROW_SLIDER && (toContent || toEdge)) {
            int nv = Math.max(0, Math.min(r.max, r.selected + (code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1)));
            if (nv != r.selected) { r.selected = nv; host.onChoice(railIdx, r, nv); }
            else if (toEdge && first) zone = Z_RAIL;
        } else if (toEdge && first) {
            zone = Z_RAIL;
        } else if (ok && first) {
            if (r.kind == ROW_CHIPS) {
                int pick = chipCursor < 0 ? r.selected : chipCursor;
                if (pick != r.selected) host.onChoice(railIdx, r, pick);
                chipCursor = -1;
            } else if (r.focusable() && r.kind != ROW_SLIDER) {
                host.onActivate(railIdx, r);
            }
            rows = host.rows(railIdx);
            if (rowIdx >= rows.size()) rowIdx = Math.max(0, rows.size() - 1);
        }
        invalidate();
        return true;
    }

    /** Key release: commits a fast-forward / rewind made on the seek bar. */
    private void openAmbRows() {
        rows = host.rows(SEC_AMB);
        rowIdx = Math.max(0, firstFocusable());
        chipCursor = -1;
        scroll = 0;
        zone = Z_PANEL;
    }

    /** Called by the host when the Ambiances section switched between cards and rows. */
    /** Puts the focus on a card of the grid (a folder of games just opened). */
    public void gridTo(int i) { gridIdx = Math.max(0, i); gridRow0 = 0; invalidate(); }

    public void ambChanged() {
        if (!visible) return;
        if (railIdx == SEC_GAMES) {
            if (!host.gameGrid()) { rows = host.rows(SEC_GAMES); rowIdx = Math.max(0, firstFocusable()); chipCursor = -1; scroll = 0; zone = Z_PANEL; }
            else if (zone == Z_PANEL) zone = Z_GRID;
            invalidate();
            return;
        }
        if (railIdx != SEC_AMB) return;
        if (host.ambRows()) openAmbRows();
        else if (zone == Z_PANEL) zone = Z_GRID;
        invalidate();
    }

    public boolean onKeyUp(int code) {
        boolean okKey = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (okKey && visible && zone == Z_GRID && okDown) {
            okDown = false;
            if (!okLong) {
                if (railIdx == SEC_GAMES) host.gamePick(gridIdx);
                else { host.cardLaunch(gridIdx); if (railIdx == SEC_AMB && host.ambReorder()) gridIdx = 0; }
            }
            bump();
            return true;
        }
        if (okKey && visible && zone == Z_TRANSPORT && okDown) {
            okDown = false;
            if (!okLong && tIdx == 3) host.transport(3);
            if (tIdx == 6) host.queueHold(-1f);
            if (!okLong && tIdx == 6) host.openQueueCard();
            bump();
            return true;
        }
        if (okKey) okDown = false;
        if (visible && zone == Z_SEEK && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            host.seekCommit();
            bump();
            return true;
        }
        return false;
    }

    // ================================================================ drawing

    private void reportInsets(int H) {
        float s = H / 720f;
        float bottom = host.stripOn() ? stripHeight(s) + 12f * s : 0;
        if (bottom != lastB) {
            lastL = 0; lastR = 0; lastB = bottom;
            host.insets(0, 0, bottom);
        }
    }

    // ---- warning banner drawn above everything this view paints (the music view sits underneath the open menu)
    private String toast;
    private long toastUntil;
    public void showToast(String t, long ms) { toast = t; toastUntil = SystemClock.uptimeMillis() + ms; invalidate(); }

    private void drawToast(Canvas c) {
        long now = SystemClock.uptimeMillis();
        if (toast == null || now >= toastUntil) return;
        int W = getWidth(), H = getHeight();
        float s = H / 720f;
        float a = Math.min(1f, (toastUntil - now) / 300f);
        resetTp();
        tp.setAntiAlias(true);
        tp.setTypeface(medium);
        tp.setTextSize(24f * s);
        tp.setTextAlign(Paint.Align.CENTER);
        String t = ellipsize(toast, W * 0.86f);
        float tw = tp.measureText(t);
        float top = 36f * s, h = 56f * s;
        rf.set(W / 2f - tw / 2f - 28f * s, top, W / 2f + tw / 2f + 28f * s, top + h);
        fill.setShader(null);
        fill.setColor(((int) (245 * a) << 24) | 0xF2B134);
        c.drawRoundRect(rf, h / 2f, h / 2f, fill);
        tp.setColor(((int) (255 * a) << 24) | 0x1A1208);
        c.drawText(t, W / 2f, top + h / 2f + 8.5f * s, tp);
        tp.setTextAlign(Paint.Align.LEFT);
        postInvalidateDelayed(40);
    }

    @Override protected void onDraw(Canvas c) {
        drawMain(c);
        if (visible && rv) drawRoomVol(c, getWidth(), getHeight(), getHeight() / 720f);
        if (visible && tm) drawTimerPanel(c, getWidth(), getHeight(), getHeight() / 720f);
        drawToast(c);
    }

    private void drawTimerPanel(Canvas c, int W, int H, float s) {
        boolean run = KitchenTimer.running();
        fill.setShader(null);
        fill.setColor(0xB0000000);
        c.drawRect(0, 0, W, H, fill);
        float pw = Math.min(W - 80f * s, 560f * s), rh = 70f * s;
        float ph = 190f * s + (run ? 2 : 1) * rh;
        float px = (W - pw) / 2f, py = (H - ph) / 2f;
        fill.setColor(0xFF1C1626);
        rf.set(px, py, px + pw, py + ph);
        c.drawRoundRect(rf, 22f * s, 22f * s, fill);
        resetTp();
        tp.setTypeface(bold); tp.setTextSize(24f * s); tp.setColor(0xFFFFFFFF);
        c.drawText(T.t("Minuteur"), px + 28f * s, py + 44f * s, tp);
        if (run) {
            tp.setTypeface(regular); tp.setTextSize(15f * s); tp.setColor(0xFF5DCAA5);
            tp.setTextAlign(Paint.Align.RIGHT);
            c.drawText(T.t("En cours : ") + KitchenTimer.format(KitchenTimer.remaining()), px + pw - 28f * s, py + 44f * s, tp);
            tp.setTextAlign(Paint.Align.LEFT);
        }
        String d = tmMin >= 60 ? (tmMin / 60) + " h" + (tmMin % 60 > 0 ? " " + (tmMin % 60 < 10 ? "0" : "") + tmMin % 60 : "") : tmMin + " min";
        tp.setTypeface(bold); tp.setTextSize(54f * s); tp.setColor(0xFFFFFFFF);
        tp.setTextAlign(Paint.Align.CENTER);
        c.drawText(d, px + pw / 2f, py + 112f * s, tp);
        tp.setTextAlign(Paint.Align.LEFT);
        float bx = px + 40f * s, bw = pw - 80f * s, by = py + 128f * s;
        fill.setColor(0x33FFFFFF);
        rf.set(bx, by, bx + bw, by + 6f * s);
        c.drawRoundRect(rf, 3f * s, 3f * s, fill);
        fill.setColor(0xFF5DCAA5);
        rf.set(bx, by, bx + bw * tmMin / 240f, by + 6f * s);
        c.drawRoundRect(rf, 3f * s, 3f * s, fill);
        tp.setTypeface(regular); tp.setTextSize(14f * s); tp.setColor(0x99FFFFFF);
        c.drawText(T.t("◀ ▶ minute par minute (maintenu : plus vite)   Retour : fermer"), px + 28f * s, py + 168f * s, tp);
        String[] lab = {run ? T.t("Relancer avec cette durée") : T.t("Lancer le minuteur"), T.t("Arrêter le minuteur")};
        for (int i = 0; i < (run ? 2 : 1); i++) {
            float y = py + 190f * s + i * rh;
            if (i == tmRow) {
                fill.setColor(0x33FFFFFF);
                rf.set(px + 14f * s, y, px + pw - 14f * s, y + rh - 10f * s);
                c.drawRoundRect(rf, 14f * s, 14f * s, fill);
            }
            resetTp();
            tp.setTypeface(i == tmRow ? bold : regular); tp.setTextSize(20f * s); tp.setColor(i == 1 ? 0xFFFFB199 : 0xFFFFFFFF);
            c.drawText(lab[i], px + 34f * s, y + 36f * s, tp);
        }
    }

    /** The alarm clock of the bottom bar: a ring, two bells and the hands. */
    private void drawAlarm(Canvas c, float cx, float cy, float s, int col) {
        stroke.setColor(col);
        stroke.setStrokeWidth(2.2f * s);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        c.drawCircle(cx, cy + 1f * s, 9f * s, stroke);
        c.drawLine(cx, cy + 1f * s, cx, cy - 4f * s, stroke);
        c.drawLine(cx, cy + 1f * s, cx + 3.5f * s, cy + 3.5f * s, stroke);
        c.drawLine(cx - 8f * s, cy - 9f * s, cx - 12f * s, cy - 5f * s, stroke);
        c.drawLine(cx + 8f * s, cy - 9f * s, cx + 12f * s, cy - 5f * s, stroke);
        c.drawLine(cx - 6f * s, cy + 11f * s, cx - 9f * s, cy + 14f * s, stroke);
        c.drawLine(cx + 6f * s, cy + 11f * s, cx + 9f * s, cy + 14f * s, stroke);
    }

    /** The volume of each room of the playing group, on its own page over the screen. */
    private void drawRoomVol(Canvas c, int W, int H, float s) {
        String[] names = host.roomNames();
        int[] vols = host.roomVolumes();
        int rows = 1 + names.length;
        fill.setShader(null);
        fill.setColor(0xB0000000);
        c.drawRect(0, 0, W, H, fill);
        float pw = Math.min(W - 80f * s, 620f * s), rh = 64f * s;
        float ph = 96f * s + rows * rh + 20f * s;
        float px = (W - pw) / 2f, py = Math.max(30f * s, (H - ph) / 2f);
        fill.setColor(0xFF1C1626);
        rf.set(px, py, px + pw, py + ph);
        c.drawRoundRect(rf, 22f * s, 22f * s, fill);
        resetTp();
        tp.setTypeface(bold); tp.setTextSize(24f * s); tp.setColor(0xFFFFFFFF);
        c.drawText(T.t("Volume par pièce"), px + 28f * s, py + 44f * s, tp);
        tp.setTypeface(regular); tp.setTextSize(14f * s); tp.setColor(0x99FFFFFF);
        c.drawText(T.t("▲▼ pièce   ◀ ▶ régler   OK ou Retour : fermer"), px + 28f * s, py + 70f * s, tp);
        for (int i = 0; i < rows; i++) {
            float y = py + 96f * s + i * rh;
            boolean f = i == rvIdx;
            if (f) {
                fill.setColor(0x33FFFFFF);
                rf.set(px + 14f * s, y, px + pw - 14f * s, y + rh - 6f * s);
                c.drawRoundRect(rf, 14f * s, 14f * s, fill);
            }
            String name = i == 0 ? T.t("Tout le groupe") : names[i - 1];
            int v = i == 0 ? host.volume() : (i - 1 < vols.length ? vols[i - 1] : -1);
            resetTp();
            tp.setTypeface(f ? bold : regular); tp.setTextSize(18f * s); tp.setColor(0xFFFFFFFF);
            c.drawText(ellipsize(name, pw * 0.4f), px + 30f * s, y + 28f * s, tp);
            tp.setTextAlign(Paint.Align.RIGHT);
            c.drawText(v < 0 ? "–" : String.valueOf(v), px + pw - 30f * s, y + 28f * s, tp);
            float bx = px + 30f * s, bw = pw - 60f * s, by = y + 40f * s;
            fill.setColor(0x33FFFFFF);
            rf.set(bx, by, bx + bw, by + 6f * s);
            c.drawRoundRect(rf, 3f * s, 3f * s, fill);
            if (v >= 0) {
                fill.setColor(i == 0 ? 0xFFFFC857 : 0xFF5DCAA5);
                rf.set(bx, by, bx + bw * v / 100f, by + 6f * s);
                c.drawRoundRect(rf, 3f * s, 3f * s, fill);
            }
        }
    }

    private void drawMain(Canvas c) {
        reportInsets(getHeight());
        int W = getWidth(), H = getHeight();
        float s = H / 720f;
        if (!visible) {
            long now = SystemClock.uptimeMillis();
            stripA = stripAlpha(now);
            if (host.stripOn() && stripA > 0.01f) drawTransport(c, W, H, s);
            if (stripSec > 0 && !host.isPlaying()) postInvalidateDelayed(1000);      // paused: re-check once a second (the dark screen hides the bar)
            if (stripSec > 0 && now < stripUntil && host.isPlaying()) postInvalidateDelayed(stripUntil - now > 800 ? 250 : 40);
            return;
        }
        stripA = 1f;
        boolean expanded = zone == Z_RAIL || zone == Z_PANEL || zone == Z_GRID;
        boolean panel = expanded && railIdx != SEC_PLAY;

        float rw = (expanded ? 250f : 96f) * s;
        float rx = 0;

        // ---------------------------------------------------------- rail
        if (expanded) {
            fill.setShader(null);
            fill.setColor((railAlpha << 24) | 0x080507);
            c.drawRect(rx, 0, rx + rw, H, fill);
        }
        float itemH = (expanded ? 54f : 56f) * s, gap = (expanded ? 8f : 14f) * s;
        float total = SEC_NAMES.length * itemH + (SEC_NAMES.length - 1) * gap;
        float y0 = (H - total) / 2f;
        // bottom of the rail, from the bottom up: the rooms, then the Wi-Fi button, with some air
        float roomsY = H - 22f * s;
        float wifiH = 56f * s, wifiTop = roomsY - 30f * s - wifiH;
        if (expanded && host.wifiInMenu() != null) y0 = Math.min(y0, wifiTop - 28f * s - total);
        if (expanded) {
            resetTp();
            tp.setTypeface(medium); tp.setTextSize(13f * s); tp.setLetterSpacing(0.15f); tp.setColor(0x80FFFFFF);
            c.drawText("POCHETTE", rx + 32f * s, y0 - 22f * s, tp);
            tp.setLetterSpacing(0f);
        }
        for (int i = 0; i < (expanded ? SEC_NAMES.length : 0); i++) {   // the rail only shows once you step onto it
            float iy = y0 + i * (itemH + gap);
            boolean focused = zone == Z_RAIL && i == railIdx && !wifiFocus;
            boolean current = (zone == Z_PANEL || zone == Z_GRID) && i == railIdx;
            int fg = 0xBFFFFFFF;
            if (expanded) {
                rf.set(rx + 18f * s, iy, rx + rw - 18f * s, iy + itemH);
                if (focused) { fill.setColor(0xFFFFFFFF); c.drawRoundRect(rf, 14f * s, 14f * s, fill); fg = 0xFF170D12; }
                else if (current) { fill.setColor(0x24FFFFFF); c.drawRoundRect(rf, 14f * s, 14f * s, fill); fg = 0xFFFFFFFF; }
                icons.icon(c, SEC_ICONS[i], rf.left + 16f * s + 11f * s, iy + itemH / 2f, 22f * s, fg);
                resetTp();
                tp.setTypeface(focused || current ? bold : regular); tp.setTextSize(18f * s); tp.setColor(fg);
                c.drawText(T.t(SEC_NAMES[i]), rf.left + 54f * s, iy + itemH / 2f + 6.5f * s, tp);
            } else {
                float cx = rx + rw / 2f;
                rf.set(cx - 28f * s, iy, cx + 28f * s, iy + itemH);
                icons.icon(c, SEC_ICONS[i], cx, iy + itemH / 2f, 26f * s, fg);
            }
        }

        if (expanded) {
            String[] wf = host.wifiInMenu();
            if (wf != null) {                                          // a small Wi-Fi button: OK shows the QR code big
                boolean f = zone == Z_RAIL && wifiFocus;
                float qs = 40f * s, by = wifiTop;
                rf.set(rx + 18f * s, by, rx + rw - 18f * s, by + qs + 16f * s);
                if (f) { fill.setColor(0xFFFFFFFF); c.drawRoundRect(rf, 14f * s, 14f * s, fill); }
                WifiCard.square(c, rf.left + 12f * s, by + 8f * s, qs, wf[0], s, 255);
                if (f) { fill.setStyle(Paint.Style.STROKE); fill.setStrokeWidth(1.5f * s); fill.setColor(0xFF170D12); c.drawRoundRect(new RectF(rf.left + 12f * s, by + 8f * s, rf.left + 12f * s + qs, by + 8f * s + qs), 6f * s, 6f * s, fill); fill.setStyle(Paint.Style.FILL); }
                resetTp();
                tp.setTypeface(f ? bold : regular); tp.setTextSize(16f * s); tp.setColor(f ? 0xFF170D12 : 0xBFFFFFFF);
                c.drawText(T.t("Wi-Fi invité"), rf.left + 64f * s, by + 8f * s + qs / 2f + 6f * s, tp);
            }
            roomsMark(c, rx + 32f * s, roomsY, s, false, 255);
        }

        // ---------------------------------------------------------- panel
        if (panel && gridNow()) drawGrid(c, W, H, s, rx, rw);
        else if (panel && coversNow()) {
            fill.setShader(null);
            fill.setColor((Math.max(panelAlpha, 0xF4) << 24) | 0x160E12);           // names straight on it: nothing may show through
            c.drawRect(rx + rw, 0, W, H, fill);
            covers.draw(c, rows, zone == Z_PANEL ? rowIdx : -1, rx + rw, W, H, s);
        }
        else if (panel) drawPanel(c, W, H, s, rx, rw);

        // ---------------------------------------------------------- transport
        if (!expanded) drawTransport(c, W, H, s);
        if (expanded) drawSay(c, W, H, s);
    }

    private String sayTitle, sayText;
    private long sayUntil;

    /** Message shown above the menu itself (the screen's own toasts would sit behind it). */
    public void say(String title, String text, long ms) {
        sayTitle = title; sayText = text;
        sayUntil = SystemClock.uptimeMillis() + ms;
        invalidate();
        postInvalidateDelayed(ms + 50);
    }

    private void drawSay(Canvas c, int W, int H, float s) {
        if (sayText == null || SystemClock.uptimeMillis() > sayUntil) return;
        float bw = Math.min(W * 0.62f, 820f * s), pad = 22f * s;
        StaticLayout l = textLayout(sayText, bw - 2 * pad, s);
        float th = sayTitle != null && sayTitle.length() > 0 ? 30f * s : 0f;
        float bh = l.getHeight() + th + 2 * pad;
        float bx = (W - bw) / 2f, by = H - 64f * s - bh;
        rf.set(bx, by, bx + bw, by + bh);
        fill.setColor(0xF2201722);
        c.drawRoundRect(rf, 18f * s, 18f * s, fill);
        stroke.setColor(FOCUS); stroke.setStrokeWidth(2f * s);
        c.drawRoundRect(rf, 18f * s, 18f * s, stroke);
        if (th > 0) {
            resetTp();
            tp.setTypeface(bold); tp.setTextSize(19f * s); tp.setColor(0xFFFFFFFF);
            c.drawText(sayTitle, bx + pad, by + pad + 18f * s, tp);
        }
        c.save(); c.translate(bx + pad, by + pad + th); l.draw(c); c.restore();
    }

    /** Ambiance cards: three per row, across the whole free width. */
    private void drawGrid(Canvas c, int W, int H, float s, float rx, float rw) {
        float px = rx + rw, pw = W - rw;
        fill.setShader(null);
        fill.setColor((panelAlpha << 24) | 0x160E12);
        c.drawRect(px, 0, px + pw, H, fill);
        float pad = 56f * s, gap = 22f * s;
        boolean games = railIdx == SEC_GAMES;
        List<Card> cards = gridCards();
        resetTp();
        tp.setTypeface(bold); tp.setTextSize(32f * s); tp.setColor(0xFFFFFFFF);
        String folder = games ? host.gameGridTitle() : null;
        c.drawText(folder != null ? folder : T.t(games ? "Party games" : T.t("Ambiances")), px + pad, 80f * s, tp);
        tp.setTypeface(regular); tp.setTextSize(16f * s); tp.setColor(0xA6FFFFFF);
        boolean reo = !games && host.ambReorder(), grab = reo && host.ambGrabbed();
        c.drawText(reo ? T.t("Réorganiser : choisis une ambiance, OK pour la saisir, les flèches pour la déplacer, OK pour la poser.")
                : folder != null ? host.gameGridSub()
                : T.t(games ? T.t("Choisis un jeu : la télé est le maître du jeu.") : T.t("Un OK : la playlist, les pièces, le volume et l'écran qui va avec.")), px + pad, 108f * s, tp);

        float cw = (pw - 2 * pad - 2 * gap) / 3f;
        layout(cards);
        int rowsN = Math.max(1, lRows);
        int vis = Math.max(1, Math.min(rowsN, games ? 3 : 4));           // more rows than this scroll, so cards never get tiny
        int focusRow = gridIdx >= 0 && gridIdx < lr.length && lr[gridIdx] >= 0 ? lr[gridIdx] : rowsN - 1;
        int row = Math.max(0, Math.min(rowsN - 1, focusRow));
        if (row < gridRow0) gridRow0 = row;
        if (row >= gridRow0 + vis) gridRow0 = row - vis + 1;
        gridRow0 = Math.max(0, Math.min(Math.max(0, rowsN - vis), gridRow0));
        float top = 136f * s, availH = H - top - 56f * s;
        float ch = Math.min(folder != null ? 330f * s : games ? 230f * s : 196f * s, (availH - (vis - 1) * gap) / vis);
        if (rowsN > vis) {                                                 // scroll bar
            float bh = availH * vis / rowsN, by = top + (availH - bh) * gridRow0 / Math.max(1, rowsN - vis);
            fill.setColor(0x22FFFFFF); c.drawRect(px + pw - 22f * s, top, px + pw - 16f * s, top + availH, fill);
            fill.setColor(0x99FFFFFF); c.drawRect(px + pw - 22f * s, by, px + pw - 16f * s, by + bh, fill);
        }
        if (!minis.isEmpty()) drawMinis(c, cards, px + pw - pad, H - 36f * s, s);
        for (int i = 0; i < cards.size(); i++) {
            Card cd = cards.get(i);
            boolean f = zone == Z_GRID && i == gridIdx;
            if (cd.mini) continue;
            if (lr[i] < gridRow0 || lr[i] >= gridRow0 + vis) continue;
            float x = px + pad + lc[i] * (cw + gap), y = top + (lr[i] - gridRow0) * (ch + gap);
            float cardW = ls[i] * cw + (ls[i] - 1) * gap;
            rf.set(x, y, x + cardW, y + ch);
            float rad = 30f * s;
            // A gradient is drawn with the paint's own opacity: start every card from an opaque paint, or the cards drawn
            // before the focused one would take the opacity left by the previous drawing (and look see-through).
            fill.setShader(null);
            fill.setColor(0xFFFFFFFF);
            if (f) {
                fill.setColor(grab ? 0xFFFFC857 : FOCUS);
                rf.inset(grab ? -11f * s : -7f * s, grab ? -11f * s : -7f * s);
                c.drawRoundRect(rf, rad + 7f * s, rad + 7f * s, fill);
                fill.setColor(0xFF120A0E);
                rf.inset(3f * s, 3f * s);
                c.drawRoundRect(rf, rad + 4f * s, rad + 4f * s, fill);
                rf.inset(4f * s, 4f * s);
            }
            if (cd.wide) {
                InfiltratorsTile.draw(c, rf, rad, titleFont(0), regular, medium);
                continue;
            }
            if (cd.art > 0) {
                InfiltratorsTile.drawTheme(c, rf, rad, cd.art, cd.name, cd.sub, cd.art == InfiltratorsTile.ART_LUTINS ? titleFont(1) : cd.art == InfiltratorsTile.ART_MAFIA ? titleFont(0) : bold, regular, cd.c0, cd.c1);
                continue;
            }
            int fg = 0xFFFFFFFF;
            android.graphics.Bitmap gi = null;
            if (cd.img != null) {                                      // a drawing with words has one picture per language
                int lg = T.lang();
                if (lg == 1) gi = gameImage(cd.img + "_en"); else if (lg == 2) gi = gameImage(cd.img + "_es");
                if (gi == null) gi = gameImage(cd.img);
            }
            if (gi != null) {
                // Its own blurred colours fill the card; the drawing, bigger, sits centred above the band of the name
                // (a margin under it: the text never touches the drawing).
                android.graphics.Bitmap gb = gameImage(cd.img + "_bg");
                if (gb != null) {
                    android.graphics.BitmapShader bs = GAME_SH.get(cd.img);
                    if (bs == null) { bs = new android.graphics.BitmapShader(gb, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP); GAME_SH.put(cd.img, bs); }
                    float kb = Math.max(cardW / gb.getWidth(), ch / gb.getHeight());
                    imgM.reset(); imgM.postScale(kb, kb); imgM.postTranslate(x + (cardW - gb.getWidth() * kb) / 2f, y + (ch - gb.getHeight() * kb) / 2f);
                    bs.setLocalMatrix(imgM);
                    fill.setShader(bs);
                } else fill.setShader(Shaders.lin(x, y, x + cw, y + ch, cd.c0, cd.c1));
                c.drawRoundRect(rf, rad, rad, fill);
                fill.setShader(null);
                float iTop = y + 10f * s, iBot = y + ch - 80f * s, iL = x + 24f * s, iR = x + cardW - 24f * s;
                float k = Math.min((iR - iL) / gi.getWidth(), (iBot - iTop) / gi.getHeight());
                float dw = gi.getWidth() * k, dh = gi.getHeight() * k, dx = (iL + iR) / 2f - dw / 2f + cardW * 0.08f;
                dx = Math.min(dx, iR - dw);
                imgRf.set(dx, iTop + (iBot - iTop - dh) / 2f, dx + dw, iTop + (iBot - iTop + dh) / 2f);
                c.drawBitmap(gi, null, imgRf, imgP);
            } else if (cd.icon >= 0) {
                fill.setShader(Shaders.lin(x, y, x + cw, y + ch, cd.c0, cd.c1));
                c.drawRoundRect(rf, rad, rad, fill);
                fill.setShader(null);
                icons.gameIcon(c, cd.icon, x + cw - 20f * s - 44f * s, y + 20f * s + 44f * s, 88f * s);
            } else if (cd.theme < 0) {
                stroke.setColor(0x59FFFFFF); stroke.setStrokeWidth(2f * s);
                c.drawRoundRect(rf, rad, rad, stroke);
                fg = 0xD9FFFFFF;
            } else {
                int[] cols = Themes.cardColors(cd.theme);
                android.graphics.Bitmap pv = ThemePreview.get(cd.theme);
                if (pv != null) {                                       // the card shows the wallpaper itself
                    fill.setShader(ThemePreview.shader(pv, rf.left, rf.top, rf.width(), rf.height()));
                    c.drawRoundRect(rf, rad, rad, fill);
                    fill.setShader(Shaders.lin(0, rf.top + rf.height() * 0.35f, 0, rf.bottom, 0x00000000, 0xCC000000));
                    c.drawRoundRect(rf, rad, rad, fill);
                    fill.setShader(null);
                } else {
                    fill.setShader(Shaders.lin(x, y, x + cw, y + ch, cols[0], cols[1]));
                    c.drawRoundRect(rf, rad, rad, fill);
                    fill.setShader(null);
                    if (Themes.darkText(cd.theme) || cd.theme == Ambiance.T_SUMMER) fg = 0xFF2A1810;
                }
            }
            if (cd.icon < 0) icons.cardIcon(c, cd.theme, x + 22f * s + 17f * s, y + 22f * s + 17f * s, 34f * s, fg);
            resetTp();
            tp.setTypeface(bold); tp.setTextSize(Math.min(24f * s, ch * 0.13f)); tp.setColor(fg);
            float ty = y + ch - 22f * s - 22f * s;
            c.drawText(ellipsize(cd.name, cw - 44f * s), x + 22f * s, ty, tp);
            tp.setTypeface(regular); tp.setTextSize(14f * s); tp.setColor((fg & 0x00FFFFFF) | 0xC0000000);
            c.drawText(ellipsize(cd.sub, cw - 44f * s), x + 22f * s, ty + 22f * s, tp);
            if (f && !games && !reo && cd.theme >= 0) {                   // small reminder that a long press edits this card
                tp.setTypeface(bold); tp.setTextSize(13f * s);
                String hint = T.t("maintenir OK : modifier");
                float hw = tp.measureText(hint) + 22f * s, hh = 26f * s;
                rf.set(x + cw - 14f * s - hw, y + 14f * s, x + cw - 14f * s, y + 14f * s + hh);
                fill.setShader(null); fill.setColor(0xB3000000);
                c.drawRoundRect(rf, hh / 2f, hh / 2f, fill);
                tp.setColor(0xFFFFFFFF);
                c.drawText(hint, rf.left + 11f * s, rf.top + hh * 0.69f, tp);
            }
        }
        resetTp();
        tp.setTypeface(regular); tp.setTextSize(17f * s); tp.setColor(0xB3FFFFFF);
        if (zone == Z_GRID && !games && !reo) {                          // the way to edit a card must be easy to find
            tp.setTextSize(19f * s); tp.setColor(0xE6FFFFFF);
            c.drawText(T.t("OK : lancer   ·   maintenir OK : modifier"), px + pad, H - 26f * s, tp);
        } else {
            c.drawText(reo ? (grab ? T.t("▲▼ ◀ ▶ déplacer   OK poser   Retour") : T.t("▲▼ ◀ ▶ choisir   OK saisir   Retour : terminer"))
                    : zone != Z_GRID ? "▶" + T.t(" ou OK pour entrer")
                    : folder != null ? T.t("◀ ▶ choisir un thème")
                    : games ? T.t("▲▼ ◀ ▶ se déplacer   OK ouvrir   Retour")
                    : T.t("▲▼ ◀ ▶ se déplacer   OK lancer   maintenir OK : modifier   Retour"),
                    px + pad, H - 26f * s, tp);
        }
    }

    private Typeface titleFont(int which) {
        Typeface t = host.gameFont(which);
        return t != null ? t : Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC);
    }

    /** The bottom-right row of small buttons: pills, then the « i » on the far right. */
    private void drawMinis(Canvas c, List<Card> cards, float right, float cy, float s) {
        float x = right;
        for (int k = minis.size() - 1; k >= 0; k--) {
            int i = minis.get(k);
            Card cd = cards.get(i);
            boolean f = zone == Z_GRID && i == gridIdx;
            if (!cd.pill) { drawMini(c, x - 30f * s, cy, 26f * s, s, f); x -= 76f * s; continue; }
            resetTp();
            tp.setTypeface(medium); tp.setTextSize(24f * s);
            float w = tp.measureText(cd.name) + 48f * s, h = 52f * s;
            rf.set(x - w, cy - h / 2, x, cy + h / 2);
            fill.setShader(null);
            if (f) { fill.setColor(FOCUS); irf.set(rf); irf.inset(-6f * s, -6f * s); c.drawRoundRect(irf, h, h, fill); }
            fill.setColor(f ? 0xE6FFFFFF : 0x1FFFFFFF);
            c.drawRoundRect(rf, h / 2, h / 2, fill);
            tp.setColor(f ? 0xFF170D12 : 0xFFFFFFFF);
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(cd.name, rf.centerX(), cy + 8f * s, tp);
            tp.setTextAlign(Paint.Align.LEFT);
            x -= w + 20f * s;
        }
    }

    /** The small round « i » of a folder (credits), bottom right. */
    private void drawMini(Canvas c, float cx, float cy, float r, float s, boolean f) {
        fill.setShader(null);
        if (f) {
            fill.setColor(FOCUS); c.drawCircle(cx, cy, r + 7f * s, fill);
            fill.setColor(0xFF120A0E); c.drawCircle(cx, cy, r + 3f * s, fill);
        }
        fill.setColor(f ? 0xE6FFFFFF : 0x1FFFFFFF);
        c.drawCircle(cx, cy, r, fill);
        resetTp();
        tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC));
        tp.setTextSize(30f * s); tp.setColor(f ? 0xFF170D12 : 0xFFFFFFFF);
        tp.setTextAlign(Paint.Align.CENTER);
        c.drawText("i", cx, cy + 10f * s, tp);
        tp.setTextAlign(Paint.Align.LEFT);
    }

    private void drawPanel(Canvas c, int W, int H, float s, float rx, float rw) {
        float pw = 480f * s;
        float px = rx + rw;
        fill.setColor((panelAlpha << 24) | 0x160E12);
        c.drawRect(px, 0, px + pw, H, fill);
        fill.setColor(0x14FFFFFF);
        c.drawRect(px, 0, px + 1, H, fill);
        float pad = 32f * s;
        float cw = pw - 2 * pad, rowGap = (railIdx == SEC_ROOMS ? 12f : 22f) * s;

        // measure rows to scroll the focused one into view
        float[] heights = new float[rows.size()];
        float contentH = 0;
        for (int i = 0; i < rows.size(); i++) {
            heights[i] = rowHeight(rows.get(i), cw, s);
            if (rows.get(i).corner) continue;
            contentH += heights[i] + (i > 0 ? rowGap : 0);
        }
        float top = 56f * s + 28f * s + 32f * s, bottom = H - 60f * s;
        boolean focusing = zone == Z_PANEL && firstFocusable() >= 0;
        if (focusing && !rows.get(rowIdx).corner) {
            float fy = 0;
            for (int i = 0; i < rowIdx; i++) fy += heights[i] + rowGap;
            if (fy - scroll < 0) scroll = fy;
            if (fy + heights[rowIdx] - scroll > bottom - top) scroll = fy + heights[rowIdx] - (bottom - top);
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - (bottom - top))));

        resetTp();
        tp.setTypeface(bold); tp.setTextSize(28f * s); tp.setColor(0xFFFFFFFF);
        String gt = railIdx == SEC_GAMES ? host.gameTitle() : null;
        c.drawText(gt != null ? gt : T.t(SEC_NAMES[railIdx]), px + pad, 56f * s + 26f * s, tp);

        c.save();
        c.clipRect(px, top - 8f * s, px + pw, bottom + 8f * s);
        float y = top - scroll;
        for (int i = 0; i < rows.size(); i++) {
            boolean f = zone == Z_PANEL && i == rowIdx;
            if (rows.get(i).corner) continue;
            drawRow(c, rows.get(i), px + pad, y, cw, heights[i], s, f);
            y += heights[i] + rowGap;
        }
        c.restore();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).corner) drawCorner(c, rows.get(i), px + pw - 18f * s, 72f * s, s, zone == Z_PANEL && i == rowIdx);

        resetTp();
        tp.setTypeface(regular); tp.setTextSize(17f * s); tp.setColor(0xB3FFFFFF);
        Row cur = zone == Z_PANEL && rowIdx >= 0 && rowIdx < rows.size() ? rows.get(rowIdx) : null;
        String hint = cur != null && cur.grabbed ? T.t("▲▼ déplacer   OK poser")
                : cur != null && cur == trashRow ? (trashAsk ? T.t("OK supprimer   ◀ annuler") : T.t("OK supprimer   ◀ retour"))
                : cur != null && cur.num > 0 && cur.trash ? T.t("▲▼ choisir   OK saisir   ▶ corbeille   Retour terminer")
                : cur != null && cur.num > 0 ? T.t("▲▼ choisir   OK saisir   Retour terminer")
                : cur != null && cur.star > 0 ? T.t("OK jouer ici   ▶ par défaut   ◀ retour")
                : zone == Z_PANEL ? T.t("▲▼ ◀ ▶ se déplacer   OK choisir   Retour") : "▶" + T.t(" ou OK pour entrer");
        c.drawText(hint, px + pad, H - 26f * s, tp);
    }

    /** The green button next to the title. */
    private void drawCorner(Canvas c, Row r, float right, float cy, float s, boolean focused) {
        resetTp();
        tp.setTypeface(bold); tp.setTextSize(17f * s);
        float h = 38f * s, w = tp.measureText(r.label) + 32f * s, o = 4.5f * s;
        fill.setShader(null);
        rf.set(right - w, cy - h / 2f, right, cy + h / 2f);
        fill.setColor(OK_GREEN);
        c.drawRoundRect(rf, h / 2f, h / 2f, fill);
        tp.setColor(0xFF0D1A12);
        c.drawText(r.label, right - w + 16f * s, cy + 6f * s, tp);
        if (!focused) return;
        rf.inset(-o, -o);
        stroke.setColor(FOCUS); stroke.setStrokeWidth(3.4f * s);
        c.drawRoundRect(rf, h / 2f + o, h / 2f + o, stroke);
    }

    private void drawRoom(Canvas c, Row r, float x, float y, float cw, float h, float s, boolean focused) {
        float l = x - 14f * s, side = h - 16f * s;
        fill.setShader(null); fill.setColor(0xFF2A2125);
        rf.set(l, y, x + cw + 14f * s, y + h);
        c.drawRoundRect(rf, 12f * s, 12f * s, fill);
        if (focused) {
            float o = 4.5f * s;
            rf.inset(-o, -o);
            stroke.setColor(FOCUS); stroke.setStrokeWidth(3.4f * s);
            c.drawRoundRect(rf, 12f * s + o, 12f * s + o, stroke);
        }
        rf.set(l + 8f * s, y + 8f * s, l + 8f * s + side, y + 8f * s + side);
        fill.setColor(r.lit ? RADIO : 0xFF3A2F34);
        c.drawRoundRect(rf, 10f * s, 10f * s, fill);
        icons.icon(c, 1, rf.centerX(), rf.centerY(), side * 0.72f, r.lit ? 0xFFFFFFFF : 0xBFFFFFFF);

        float tx = l + 8f * s + side + 16f * s, right = x + cw - 74f * s;
        String sub = r.lit ? T.t(host.isPlaying() ? "Joue en ce moment" : "En pause") : "";
        if (r.star == 2) sub += (sub.length() > 0 ? "  ·  " : "") + T.t("Par défaut");
        resetTp();
        tp.setTypeface(focused ? bold : medium); tp.setTextSize(19f * s); tp.setColor(0xFFFFFFFF);
        c.drawText(ellipsize(r.label, right - tx), tx, y + h / 2f + (sub.length() > 0 ? -2f : 7f) * s, tp);
        if (sub.length() > 0) {
            tp.setTypeface(regular); tp.setTextSize(14f * s); tp.setColor(0x99FFFFFF);
            c.drawText(ellipsize(sub, right - tx), tx, y + h / 2f + 20f * s, tp);
        }
        star(c, r.star == 2, x + cw - 48f * s, y + h / 2f, s, focused);
        tick(c, r.on, x + cw - 7f * s, y + h / 2f, 11f * s, s);
    }

    private float rowHeight(Row r, float cw, float s) {
        if (r.room) return 76f * s;
        switch (r.kind) {
            case ROW_CHIPS: if (r.cards) return 130f * s; return 14f * s + 12f * s + chipLines(r, cw, s) * (40f * s) + (chipLines(r, cw, s) - 1) * 8f * s;
            case ROW_TOGGLE: return 46f * s;
            case ROW_SLIDER: return 70f * s;
            case ROW_BUTTON: return 84f * s;
            case ROW_QR: return qrRowHeight(r, cw, s);
            case ROW_ACTION: case ROW_CHECK: return (r.radio && r.num == 0 ? 76f : 50f) * s;
            default: return r.dot == -1 ? 44f * s : textLayout(r.label, cw, s).getHeight();
        }
    }

    private int chipLines(Row r, float cw, float s) {
        chipFont(s, false);
        int lines = 1;
        float x = 0;
        for (String o : r.options) {
            float w = tp.measureText(o) + 32f * s;
            if (x > 0 && x + w > cw) { lines++; x = 0; }
            x += w + 8f * s;
        }
        return lines;
    }

    private void chipFont(float s, boolean sel) {
        resetTp();
        tp.setTypeface(sel ? bold : regular); tp.setTextSize(15f * s);
    }

    /** Text rows laid out once, then reused at every frame (same text, width and size). */
    private final java.util.LinkedHashMap<String, StaticLayout> layouts = new java.util.LinkedHashMap<String, StaticLayout>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, StaticLayout> e) { return size() > 48; }
    };

    private static final float QR_SIDE = 150f;
    private StaticLayout qrTitle(String t, float w, float s) {
        String key = "T|" + (int) w + "|" + Math.round(s * 100) + "|" + t;
        StaticLayout l = layouts.get(key);
        if (l == null) {
            TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            p.setTypeface(bold); p.setTextSize(22f * s); p.setColor(0xFFFFFFFF);
            l = StaticLayout.Builder.obtain(t, 0, t.length(), p, (int) w).setLineSpacing(0f, 1.05f).setIncludePad(false).build();
            layouts.put(key, l);
        }
        return l;
    }
    /** Height of a QR card: the code, or the three blocks of text if they are taller. */
    private float qrRowHeight(Row r, float cw, float s) {
        float pad = 20f * s, tw = cw - pad - (QR_SIDE * s + 24f * s) - pad;
        float text = qrTitle(r.label, tw, s).getHeight() + 8f * s + textLayout(r.options[1], tw, s).getHeight() + 10f * s + 20f * s;
        return Math.max(QR_SIDE * s, text) + 2 * pad;
    }

    private StaticLayout textLayout(String t, float cw, float s) {
        String key = (int) cw + "|" + Math.round(s * 100) + "|" + t;
        StaticLayout l = layouts.get(key);
        if (l == null) { l = makeTextLayout(t, cw, s); layouts.put(key, l); }
        return l;
    }

    private StaticLayout makeTextLayout(String t, float cw, float s) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(regular); p.setTextSize(17f * s); p.setColor(0xCCFFFFFF);
        // "*word*" in a text row is shown in italics (the stars are removed).
        CharSequence cs = t;
        if (t.indexOf('*') >= 0) {
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
            int i = 0;
            while (i < t.length()) {
                int a = t.indexOf('*', i), z = a < 0 ? -1 : t.indexOf('*', a + 1);
                if (a < 0 || z < 0) { b.append(t.substring(i)); break; }
                b.append(t.substring(i, a));
                int st = b.length();
                b.append(t.substring(a + 1, z));
                b.setSpan(new android.text.style.StyleSpan(Typeface.ITALIC), st, b.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                i = z + 1;
            }
            cs = b;
        }
        return StaticLayout.Builder.obtain(cs, 0, cs.length(), p, (int) cw).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.15f).setIncludePad(false).setEllipsize(TextUtils.TruncateAt.END).setMaxLines(12).build();
    }

    /** Rounded plate behind a control; the focused one gets the gold ring. */
    /** An item of a list to rearrange: its position, its name, a grip; gold and slightly bigger while picked up. */
    private void drawSortRow(Canvas c, Row r, float x, float y, float cw, float h, float s, boolean focused) {
        int ink;
        if (r.grabbed) {
            float g = 4f * s;
            rf.set(x - 14f * s - g, y - 6f * s - g, x + cw + 14f * s + g, y + h + 6f * s + g);
            fill.setColor(0xFFE8C468);
            c.drawRoundRect(rf, 14f * s, 14f * s, fill);
            ink = 0xFF2A1D05;
        } else {
            plate(c, x, y, cw, h, s, focused);
            ink = 0xFFFFFFFF;
        }
        resetTp();
        float ty = y + h / 2f + 6f * s;
        tp.setTypeface(medium); tp.setTextSize(16f * s); tp.setTextAlign(Paint.Align.RIGHT);
        tp.setColor(r.grabbed ? 0xB32A1D05 : 0x80FFFFFF);
        c.drawText(String.valueOf(r.num), x + 24f * s, ty, tp);
        tp.setTextAlign(Paint.Align.LEFT);
        tp.setTypeface(focused ? medium : regular); tp.setTextSize(17f * s); tp.setColor(ink);
        float in = r.radio ? 40f * s : 0f;
        if (in > 0) { radioTile(c, x + 38f * s, y + h / 2f - 16f * s, 32f * s); resetTp(); tp.setTypeface(focused ? medium : regular); tp.setTextSize(17f * s); tp.setColor(ink); }
        c.drawText(ellipsize(r.label, cw - (r.trash ? 200f : 90f) * s - in), x + 40f * s + in, ty, tp);
        if (r.trash && !r.grabbed) { drawBin(c, r, x + cw, y + h / 2f, s, focused); return; }
        if (!focused) return;
        stroke.setColor(r.grabbed ? ink : 0x99FFFFFF); stroke.setStrokeWidth(2.5f * s);   // grip: three lines, or up/down arrows while held
        float gx = x + cw - 16f * s, gy = y + h / 2f;
        if (r.grabbed) {
            c.drawLine(gx, gy - 11f * s, gx, gy + 11f * s, stroke);
            c.drawLine(gx - 6f * s, gy - 5f * s, gx, gy - 11f * s, stroke); c.drawLine(gx + 6f * s, gy - 5f * s, gx, gy - 11f * s, stroke);
            c.drawLine(gx - 6f * s, gy + 5f * s, gx, gy + 11f * s, stroke); c.drawLine(gx + 6f * s, gy + 5f * s, gx, gy + 11f * s, stroke);
        } else for (int k = -1; k <= 1; k++) c.drawLine(gx - 9f * s, gy + k * 6f * s, gx + 9f * s, gy + k * 6f * s, stroke);
    }

    private static final int RADIO = 0xFFBB4725;

    /** A small brick-red square with « Radio » at its bottom and an antenna's waves above it. */
    private void radioTile(Canvas c, float x, float y, float side) { radioTile(c, x, y, side, side * 0.12f); }

    void radioTile(Canvas c, float x, float y, float side, float rad) {
        rf.set(x, y, x + side, y + side);
        fill.setShader(null); fill.setColor(RADIO);
        c.drawRoundRect(rf, rad, rad, fill);
        resetTp();
        tp.setTypeface(bold); tp.setColor(0xFFFFFFFF); tp.setTextSize(side * 0.32f);
        float cx = x + side / 2f, cy = y + side * 0.34f;
        tp.setTextAlign(Paint.Align.CENTER);
        c.drawText("Radio", cx, y + side * 0.88f, tp);
        tp.setTextAlign(Paint.Align.LEFT);
        stroke.setColor(0xFFFFFFFF); stroke.setStrokeWidth(side * 0.052f);
        fill.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, side * 0.055f, fill);
        for (int k = 0; k < 2; k++) {
            float r = side * (0.145f + 0.11f * k);
            rf.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(rf, -45f, 90f, false, stroke);
            c.drawArc(rf, 135f, 90f, false, stroke);
        }
    }

    private void drawRadio(Canvas c, float x, float y, float cw, float h, float s, boolean focused) {
        plate(c, x, y, cw, h, s, focused);
        radioTile(c, x - 4f * s, y + 2f * s, h - 4f * s);
        float tx = x + h + 10f * s;
        resetTp();
        tp.setTypeface(bold); tp.setTextSize(20f * s); tp.setColor(0xFFFFFFFF);
        c.drawText("Sonos Radio", tx, y + h / 2f - 2f * s, tp);
        tp.setTypeface(regular); tp.setTextSize(15f * s); tp.setColor(0xB3FFFFFF);
        c.drawText(ellipsize(T.t("Des stations prêtes à écouter"), x + cw - 24f * s - tx), tx, y + h / 2f + 22f * s, tp);
        stroke.setColor(0x99FFFFFF); stroke.setStrokeWidth(2f * s);
        float ax = x + cw - 6f * s, ay = y + h / 2f;
        c.drawLine(ax - 6f * s, ay - 7f * s, ax, ay, stroke); c.drawLine(ax, ay, ax - 6f * s, ay + 7f * s, stroke);
    }

    /** The bin at the end of a deletable row: faint, outlined when the row has the cursor, an orange then red button on it. */
    private void drawBin(Canvas c, Row r, float right, float cy, float s, boolean focused) {
        boolean on = focused && r == trashRow, ask = on && trashAsk;
        resetTp();
        tp.setTypeface(bold); tp.setTextSize(16f * s);
        String word = ask ? T.t("Supprimer ?") : "";
        float bw = 40f * s + (ask ? tp.measureText(word) + 12f * s : 0), bh = 34f * s;
        rf.set(right + 6f * s - bw, cy - bh / 2f, right + 6f * s, cy + bh / 2f);
        if (on) { fill.setColor(ask ? 0xFFC0392B : 0xFF8E4435); c.drawRoundRect(rf, 8f * s, 8f * s, fill); }
        else if (focused) { stroke.setColor(0x59FFFFFF); stroke.setStrokeWidth(1.5f * s); c.drawRoundRect(rf, 8f * s, 8f * s, stroke); }
        int ink = on ? 0xFFFFFFFF : focused ? 0xCCFFFFFF : 0x59FFFFFF;
        float ix = rf.left + 20f * s;                                        // bin: lid, handle, body with two lines
        stroke.setColor(ink); stroke.setStrokeWidth(2f * s); stroke.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(ix - 8f * s, cy - 6f * s, ix + 8f * s, cy - 6f * s, stroke);
        c.drawLine(ix - 3f * s, cy - 9f * s, ix + 3f * s, cy - 9f * s, stroke);
        android.graphics.Path b = new android.graphics.Path();
        b.moveTo(ix - 6f * s, cy - 6f * s); b.lineTo(ix - 5f * s, cy + 9f * s); b.lineTo(ix + 5f * s, cy + 9f * s); b.lineTo(ix + 6f * s, cy - 6f * s);
        c.drawPath(b, stroke);
        c.drawLine(ix - 1.8f * s, cy - 2f * s, ix - 1.5f * s, cy + 5.5f * s, stroke);
        c.drawLine(ix + 1.8f * s, cy - 2f * s, ix + 1.5f * s, cy + 5.5f * s, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        if (ask) { tp.setColor(0xFFFFFFFF); c.drawText(word, ix + 16f * s, cy + 6f * s, tp); }
    }

    private void plate(Canvas c, float x, float y, float cw, float h, float s, boolean focused) {
        rf.set(x - 14f * s, y - 6f * s, x + cw + 14f * s, y + h + 6f * s);
        fill.setColor(0x14FFFFFF);
        c.drawRoundRect(rf, 14f * s, 14f * s, fill);
        if (focused) {
            stroke.setColor(FOCUS); stroke.setStrokeWidth(3f * s);
            c.drawRoundRect(rf, 14f * s, 14f * s, stroke);
        }
    }

    /** Green round tick, or an empty circle, centred on (cx, cy). */
    private void tick(Canvas c, boolean on, float cx, float cy, float r, float s) {
        if (on) {
            fill.setColor(OK_GREEN);
            c.drawCircle(cx, cy, r, fill);
            stroke.setColor(0xFF0B2A17); stroke.setStrokeWidth(2.4f * s);
            Path p = new Path();
            p.moveTo(cx - r * 0.45f, cy + r * 0.02f); p.lineTo(cx - r * 0.1f, cy + r * 0.38f); p.lineTo(cx + r * 0.5f, cy - r * 0.34f);
            c.drawPath(p, stroke);
        } else {
            stroke.setColor(0x73FFFFFF); stroke.setStrokeWidth(2f * s);
            c.drawCircle(cx, cy, r, stroke);
        }
    }

    /** Strip of equal preview cards for a chips row (the display style picker). */
    private void drawCardStrip(Canvas c, Row r, float x, float y, float cw, float s, boolean focused) {
        resetTp();
        tp.setTypeface(medium); tp.setTextSize(14f * s); tp.setLetterSpacing(0.1f);
        tp.setColor(focused ? 0xFFFFFFFF : 0x99FFFFFF);
        c.drawText(r.label.toUpperCase(T.locale()), x, y + 12f * s, tp);
        tp.setLetterSpacing(0f);
        int n = r.options.length;
        float gap = 10f * s, w = (cw - (n - 1) * gap) / n, top = y + 26f * s, h = 92f * s;
        int cursor = chipCursor < 0 ? r.selected : chipCursor;
        for (int i = 0; i < n; i++) {
            float cx = x + i * (w + gap);
            boolean sel = i == r.selected;
            rf.set(cx, top, cx + w, top + h);
            fill.setColor(sel ? 0x2EFFFFFF : 0x1AFFFFFF);
            c.drawRoundRect(rf, 12f * s, 12f * s, fill);
            if (focused && i == cursor) {
                stroke.setColor(FOCUS); stroke.setStrokeWidth(3f * s);
                c.drawRoundRect(rf, 12f * s, 12f * s, stroke);
            }
            modePreview(c, modeIdOf(r.options[i], i), cx + w * 0.18f, top + 10f * s, w * 0.64f, 44f * s, s);
            resetTp();
            tp.setTypeface(sel ? bold : regular); tp.setTextSize(13f * s); tp.setColor(0xFFFFFFFF);
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(ellipsize(r.options[i], w - 8f * s), cx + w / 2f, top + h - 12f * s, tp);
            tp.setTextAlign(Paint.Align.LEFT);
            if (sel) tick(c, true, cx + w - 12f * s, top + 12f * s, 8f * s, s);
        }
    }

    /** Style id behind a picker card, found by its name (the picker order differs from the ids). */
    private static int modeIdOf(String name, int fallback) {
        for (int k = 0; k < NowPlayingView.MODE_NAMES.length; k++) if (T.t(NowPlayingView.MODE_NAMES[k]).equals(name)) return k;
        return fallback;
    }

    /** Tiny flat sketch of each display style (0 classic, 1 illustrated, 2 lyrics, 3 wallpaper only, 4 clean). */
    private void modePreview(Canvas c, int mode, float x, float y, float w, float h, float s) {
        fill.setColor(0x26FFFFFF);
        switch (mode) {
            case 0:
                rf.set(x, y + h * 0.1f, x + h * 0.8f, y + h * 0.9f); c.drawRoundRect(rf, 3f * s, 3f * s, fill);
                fill.setColor(0x80FFFFFF);
                c.drawRect(x + h * 0.95f, y + h * 0.3f, x + w, y + h * 0.4f, fill);
                c.drawRect(x + h * 0.95f, y + h * 0.55f, x + w * 0.85f, y + h * 0.63f, fill);
                break;
            case 1:
                fill.setColor(0x80FFFFFF);
                c.drawCircle(x + w / 2f, y + h / 2f, h * 0.45f, fill);
                fill.setColor(0x26000000);
                c.drawCircle(x + w / 2f, y + h / 2f, h * 0.12f, fill);
                break;
            case 2:
                fill.setColor(0x59FFFFFF);
                c.drawRect(x, y + h * 0.1f, x + w, y + h * 0.2f, fill);
                c.drawRect(x, y + h * 0.7f, x + w * 0.8f, y + h * 0.8f, fill);
                fill.setColor(OK_GREEN);
                c.drawRect(x, y + h * 0.4f, x + w * 0.9f, y + h * 0.52f, fill);
                break;
            case 4:
                rf.set(x + w / 2f - h * 0.4f, y + h * 0.1f, x + w / 2f + h * 0.4f, y + h * 0.9f); c.drawRoundRect(rf, 3f * s, 3f * s, fill);
                break;
            default:
                fill.setShader(Shaders.lin(x, y, x + w, y + h, 0x66F2C66B, 0x666B7BD1));
                rf.set(x, y, x + w, y + h); c.drawRoundRect(rf, 5f * s, 5f * s, fill);
                fill.setShader(null);
        }
    }

    private void drawRow(Canvas c, Row r, float x, float y, float cw, float h, float s, boolean focused) {
        if (r.num > 0) { drawSortRow(c, r, x, y, cw, h, s, focused); return; }
        if (r.room) { drawRoom(c, r, x, y, cw, h, s, focused); return; }
        if (r.radio) { drawRadio(c, x, y, cw, h, s, focused); return; }
        if (r.kind != ROW_TEXT && r.kind != ROW_QR && r.kind != ROW_BUTTON && !(r.kind == ROW_CHIPS && r.cards)) plate(c, x, y, cw, h, s, focused);
        if (r.kind == ROW_CHIPS && r.cards) { drawCardStrip(c, r, x, y, cw, s, focused); return; }
        if (r.kind == ROW_SLIDER) {
            resetTp();
            tp.setTypeface(medium); tp.setTextSize(14f * s); tp.setLetterSpacing(0.1f);
            tp.setColor(focused ? 0xFFFFFFFF : 0x99FFFFFF);
            c.drawText(r.label.toUpperCase(T.locale()), x, y + 12f * s, tp);
            tp.setLetterSpacing(0f);
            float tx0 = x, tx1 = x + cw - 80f * s, ty = y + 44f * s, th = 6f * s;
            float frac = r.max > 0 ? r.selected / (float) r.max : 0f;
            rf.set(tx0, ty - th / 2f, tx1, ty + th / 2f);
            fill.setColor(0x33FFFFFF); c.drawRoundRect(rf, th / 2f, th / 2f, fill);
            rf.set(tx0, ty - th / 2f, tx0 + (tx1 - tx0) * frac, ty + th / 2f);
            fill.setColor(0xFFFFFFFF); c.drawRoundRect(rf, th / 2f, th / 2f, fill);
            float kx = tx0 + (tx1 - tx0) * frac;
            fill.setColor(0xFFFFFFFF); c.drawCircle(kx, ty, 11f * s, fill);
            if (focused) { stroke.setColor(FOCUS); stroke.setStrokeWidth(3f * s); c.drawCircle(kx, ty, 15f * s, stroke); }
            tp.setTypeface(medium); tp.setTextSize(16f * s); tp.setColor(0xFFFFFFFF); tp.setTextAlign(Paint.Align.RIGHT);
            c.drawText((r.max > 0 ? r.selected * 100 / r.max : 0) + " %", x + cw, ty + 6f * s, tp);
            tp.setTextAlign(Paint.Align.LEFT);
            return;
        }
        if (r.kind == ROW_CHIPS) {
            resetTp();
            tp.setTypeface(medium); tp.setTextSize(14f * s); tp.setLetterSpacing(0.1f);
            tp.setColor(focused ? 0xFFFFFFFF : 0x99FFFFFF);
            c.drawText(r.label.toUpperCase(T.locale()), x, y + 12f * s, tp);
            tp.setLetterSpacing(0f);
            float cx = x, cy = y + 26f * s;
            int cursor = chipCursor < 0 ? r.selected : chipCursor;
            for (int i = 0; i < r.options.length; i++) {
                boolean sel = i == r.selected;
                boolean ring = focused && i == cursor;
                chipFont(s, sel);
                float w = tp.measureText(r.options[i]) + 32f * s;
                if (cx > x && cx + w > x + cw) { cx = x; cy += 48f * s; }
                rf.set(cx, cy, cx + w, cy + 40f * s);
                fill.setColor(sel ? 0xFFFFFFFF : 0x1AFFFFFF);
                c.drawRoundRect(rf, rf.height() / 2, rf.height() / 2, fill);
                if (ring) {
                    stroke.setColor(FOCUS); stroke.setStrokeWidth(3f * s);
                    rf.inset(-3f * s, -3f * s);
                    c.drawRoundRect(rf, rf.height() / 2, rf.height() / 2, stroke);
                    rf.inset(3f * s, 3f * s);
                }
                tp.setColor(sel ? 0xFF170D12 : 0xFFFFFFFF);
                c.drawText(r.options[i], cx + 16f * s, cy + 25.5f * s, tp);
                cx += w + 8f * s;
            }
            return;
        }
        if (r.kind == ROW_BUTTON) {
            float t = 6f * s;
            rf.set(x - 14f * s, y + t, x + cw + 14f * s, y + h - t);
            fill.setColor(0xFF8E4435);
            c.drawRoundRect(rf, 14f * s, 14f * s, fill);
            if (focused) {
                stroke.setColor(FOCUS); stroke.setStrokeWidth(3f * s);
                c.drawRoundRect(rf, 14f * s, 14f * s, stroke);
            }
            resetTp();
            tp.setTypeface(bold); tp.setTextSize(24f * s); tp.setColor(0xFFFFFFFF);
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(r.label, (rf.left + rf.right) / 2f, y + h / 2f + 8.5f * s, tp);
            tp.setTextAlign(Paint.Align.LEFT);
            return;
        }
        if (r.kind == ROW_TEXT && r.dot == -1) {                       // group title
            resetTp();
            tp.setTypeface(medium); tp.setTextSize(13f * s); tp.setColor(0xFF8B93A8); tp.setLetterSpacing(0.08f);
            c.drawText(r.label.toUpperCase(), x, y + 30f * s, tp);
            tp.setLetterSpacing(0f);
            fill.setColor(0x1FFFFFFF);
            c.drawRect(x, y + 38f * s, x + cw, y + 39f * s, fill);
            return;
        }
        if (r.kind == ROW_QR) {
            // A darker card: the code on the left, then the title (wraps), the text and the address, one under the other.
            float q = QR_SIDE * s, pad = 20f * s;
            rf.set(x, y, x + cw, y + h);
            fill.setShader(null);
            fill.setColor(0x8C000000); c.drawRoundRect(rf, 22f * s, 22f * s, fill);
            stroke.setColor(0x99F2C46A); stroke.setStrokeWidth(2f * s); c.drawRoundRect(rf, 22f * s, 22f * s, stroke);
            float qx = x + pad, qy = y + (h - q) / 2f;
            rf.set(qx, qy, qx + q, qy + q);
            fill.setColor(0xFFFFFFFF); c.drawRoundRect(rf, 12f * s, 12f * s, fill);
            QrDraw.draw(c, r.options[0], qx + 5f * s, qy + 5f * s, q - 10f * s);
            float tx = qx + q + 24f * s, tw = x + cw - pad - tx;
            StaticLayout lt = qrTitle(r.label, tw, s), lb = textLayout(r.options[1], tw, s);
            float ty = y + pad;
            c.save(); c.translate(tx, ty); lt.draw(c); c.restore();
            ty += lt.getHeight() + 8f * s;
            c.save(); c.translate(tx, ty); lb.draw(c); c.restore();
            ty += lb.getHeight() + 10f * s;
            resetTp();
            tp.setTypeface(regular); tp.setTextSize(15f * s); tp.setColor(0x99FFFFFF);
            c.drawText(ellipsize(r.options[2], tw), tx, ty + 15f * s, tp);
            return;
        }
        if (r.kind == ROW_TEXT) {
            float ind = r.dot != 0 ? 30f * s : 0f;
            StaticLayout l = textLayout(r.label, cw - ind, s);
            if (r.dot != 0) {
                fill.setColor(r.dot == 1 ? 0xFF3FD17A : r.dot == 2 ? 0xFFFFB020 : 0xFF6B6490);
                float sq = 16f * s, sy = y + 6f * s;
                c.drawRect(x, sy, x + sq, sy + sq, fill);
            }
            c.save(); c.translate(x + ind, y); l.draw(c); c.restore();
            return;
        }
        resetTp();
        tp.setTypeface(focused ? medium : regular); tp.setTextSize(17f * s); tp.setColor(0xFFFFFFFF);
        float ty = y + h / 2f + 6f * s;
        if (r.kind == ROW_CHECK) {
            c.drawText(ellipsize(r.label, cw - (r.star > 0 ? 160f : 50f) * s), x, ty, tp);
            tick(c, r.on, x + cw - 11f * s, y + h / 2f, 11f * s, s);
            if (r.star > 0) drawStarChip(c, r.star == 2, x + cw - 40f * s, y + h / 2f, s);
            return;
        }
        c.drawText(ellipsize(r.label, cw - (r.kind == ROW_TOGGLE ? 70f * s : 24f * s)), x, ty, tp);
        if (r.kind == ROW_TOGGLE) {
            float sw = 50f * s, sh = 28f * s, sx = x + cw - sw, sy = y + (h - sh) / 2f;
            rf.set(sx, sy, sx + sw, sy + sh);
            fill.setColor(r.on ? ACCENT : 0x40FFFFFF);
            c.drawRoundRect(rf, sh / 2, sh / 2, fill);
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(r.on ? sx + sw - sh / 2f : sx + sh / 2f, sy + sh / 2f, 11f * s, fill);
        } else {
            stroke.setColor(0x99FFFFFF); stroke.setStrokeWidth(2f * s);
            float ax = x + cw - 6f * s, ay = y + h / 2f;
            Path p = new Path();
            p.moveTo(ax - 6f * s, ay - 7f * s); p.lineTo(ax, ay); p.lineTo(ax - 6f * s, ay + 7f * s);
            c.drawPath(p, stroke);
        }
    }

    private final Path starPath = new Path();

    /** The default-room star alone, centred on (cx, cy). */
    private void star(Canvas c, boolean on, float cx, float cy, float s, boolean focused) {
        float r = 12f * s;
        starPath.reset();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI * i / 5 - Math.PI / 2;
            float d = i % 2 == 0 ? r : r * 0.45f, px = cx + (float) Math.cos(a) * d, py = cy + (float) Math.sin(a) * d;
            if (i == 0) starPath.moveTo(px, py); else starPath.lineTo(px, py);
        }
        starPath.close();
        if (on) { fill.setColor(FOCUS); c.drawPath(starPath, fill); return; }
        stroke.setColor(focused ? 0xB3FFFFFF : 0x66FFFFFF); stroke.setStrokeWidth(1.6f * s);
        c.drawPath(starPath, stroke);
    }

    /** The default-room star, right-aligned at {@code right}: gold with « Par défaut » when on, a faint outline when off. */
    private void drawStarChip(Canvas c, boolean on, float right, float cy, float s) {
        float r = 10f * s, cx = right - r;
        String lbl = on ? T.t("Par défaut") : "";
        if (on) {
            resetTp();
            tp.setTypeface(medium); tp.setTextSize(14f * s); tp.setColor(0xFFFAC775);
            float tw = tp.measureText(lbl), pw = tw + 2 * r + 30f * s, ph = 30f * s;
            rf.set(right - pw, cy - ph / 2f, right, cy + ph / 2f);
            fill.setColor(0x33FAC775);
            c.drawRoundRect(rf, ph / 2f, ph / 2f, fill);
            cx = right - pw + 12f * s + r;
            c.drawText(lbl, cx + r + 6f * s, cy + 5f * s, tp);
        }
        starPath.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? r : r * 0.45f;
            float px = cx + (float) Math.cos(a) * rr, py = cy + (float) Math.sin(a) * rr;
            if (i == 0) starPath.moveTo(px, py); else starPath.lineTo(px, py);
        }
        starPath.close();
        if (on) { fill.setColor(0xFFFAC775); c.drawPath(starPath, fill); }
        else { stroke.setColor(0x66FFFFFF); stroke.setStrokeWidth(1.6f * s); c.drawPath(starPath, stroke); }
    }

    private final android.graphics.Matrix imgM = new android.graphics.Matrix();
    private final RectF imgRf = new RectF();
    private final Paint imgP = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private static final java.util.Map<String, android.graphics.Bitmap> GAME_IMG = new java.util.HashMap<String, android.graphics.Bitmap>();
    private static final java.util.Map<String, android.graphics.BitmapShader> GAME_SH = new java.util.HashMap<String, android.graphics.BitmapShader>();
    private android.graphics.Bitmap gameImage(String name) {
        if (GAME_IMG.containsKey(name)) return GAME_IMG.get(name);
        android.graphics.Bitmap b = null;
        try {
            int id = app.pochette.tv.core.Res.raw(getContext(), name);
            if (id != 0) b = android.graphics.BitmapFactory.decodeResource(getResources(), id);
        } catch (Throwable ignored) {}
        GAME_IMG.put(name, b);
        return b;
    }

    private String ellipsize(String t, float w) {
        return TextUtils.ellipsize(t, tp, w, TextUtils.TruncateAt.END).toString();
    }

    /** Flat full-width player band: thin progress line on top, icons (no circles), next tracks as plain text. */
    /** Rooms that play, small and grey. */
    /** Returns the number of lines drawn (the bottom bar stacks a long group name, the menu keeps one line). */
    private int roomsMark(Canvas c, float x, float y, float s, boolean alignRight, int alpha) {
        String r = host.roomsLabel();
        if (r == null || r.length() == 0 || alpha <= 0) return 0;
        List<String> lines = alignRight ? roomLines(s) : java.util.Collections.singletonList(r.toUpperCase(T.locale()));
        resetTp();
        tp.setTypeface(medium); tp.setTextSize(11f * s); tp.setLetterSpacing(0.12f);
        tp.setColor((alpha << 24) | 0xB8A8F0);
        // One line from the left (above the "i"): a long group name is cut with "…" so it never runs into the right side.
        if (!alignRight) lines = java.util.Collections.singletonList(ellipsize(lines.get(0), getWidth() * 0.3f));
        float sq = 8f * s, gap = 8f * s;
        float tw = 0f;
        for (String l : lines) tw = Math.max(tw, tp.measureText(l));
        float left = alignRight ? x - tw - gap - sq : x;
        fill.setShader(null);
        fill.setColor((alpha << 24) | 0xB8A8F0);
        c.drawRect(left, y - sq, left + sq, y, fill);
        tp.setTextAlign(Paint.Align.LEFT);
        for (int i = 0; i < lines.size(); i++) c.drawText(lines.get(i), left + sq + gap, y + i * MARK_LINE * s, tp);
        tp.setLetterSpacing(0f);
        return lines.size();
    }

    private static final float MARK_LINE = 16f;          // line height of the marks, right of the bottom bar
    private static final float MARK_MAX_W = 150f;        // a longer group name goes on several lines

    /**
     * The group name for the bottom bar: one line when short, else one room per line ("SALON" / "+ CUISINE"),
     * so a long name takes height instead of the width of the "up next" titles.
     */
    private List<String> roomLines(float s) {
        String r = host.roomsLabel();
        List<String> out = new ArrayList<String>();
        if (r == null || r.length() == 0) return out;
        String label = r.toUpperCase(T.locale());
        resetTp();
        tp.setTypeface(medium); tp.setTextSize(11f * s); tp.setLetterSpacing(0.12f);
        float max = MARK_MAX_W * s;
        if (tp.measureText(label) <= max) { out.add(label); tp.setLetterSpacing(0f); return out; }
        String[] parts = label.split(" \\+ ");
        int maxLines = host.durationMs() > 0 ? 3 : 2;
        for (int i = 0; i < parts.length && out.size() < maxLines; i++) {
            String l = i == 0 ? parts[i] : "+ " + parts[i];
            if (out.size() == maxLines - 1 && i < parts.length - 1) l = "+ " + (parts.length - i);   // no room left: "+ 2"
            out.add(fitWidth(l, max));
        }
        tp.setLetterSpacing(0f);
        return out;
    }

    /** Shortens a line with "…" until it fits (tp already set). */
    private String fitWidth(String t, float max) {
        if (tp.measureText(t) <= max) return t;
        String e = t;
        while (e.length() > 1 && tp.measureText(e + "…") > max) e = e.substring(0, e.length() - 1);
        return e.trim() + "…";
    }

    /** Width of the room mark in the bottom bar (square included). */
    private float roomsMarkWidth(float s) {
        List<String> lines = roomLines(s);
        if (lines.isEmpty()) return 0f;
        resetTp();
        tp.setTypeface(medium); tp.setTextSize(11f * s); tp.setLetterSpacing(0.12f);
        float w = 0f;
        for (String l : lines) w = Math.max(w, tp.measureText(l));
        tp.setLetterSpacing(0f);
        return w + 16f * s;
    }

    private int qShown = 3;
    private boolean marksTop;   // the room marks sit on the time line (a track with a length is playing)   // queue items that fit left of the room marks

    private float markWidth(String label, float s) {
        resetTp();
        tp.setTypeface(medium); tp.setTextSize(11f * s); tp.setLetterSpacing(0.12f);
        float w = tp.measureText(label) + 16f * s;
        tp.setLetterSpacing(0f);
        return w;
    }

    /**
     * Far right of the bottom bar: the room marks and the alarm clock. Everything sits on the line of the
     * underline of the "up next" titles (ulY), so the bar reads as one row.
     */
    private void rightColumn(Canvas c, float rEdge, float marksR, float top, float ph, float s, float ulY) {
        int a = (int) (255 * stripA);
        if (!marksTop) {
            float mt = top + 24f * s;                                                  // first mark on the baseline of the elapsed / remaining times
            roomsMark(c, marksR, mt, s, true, a);
        }
        // Right end of the row, on the controls' middle line (barCy): the timer, then « File » far right (when the
        // shared queue exists). Same size; the focused one shows its name above it. A running timer turns green
        // with its remaining time small under it.
        boolean f = visible && zone == Z_TRANSPORT && tIdx == 5, run = KitchenTimer.running();
        boolean hasFile = host.queueButton();
        final float cy = barCy, uy = barCy + 20f * s;      // middle line and focus underline, as the transport icons
        float fileX = rEdge - 12f * s;
        float ax = hasFile ? fileX - 58f * s : fileX;
        if (marksTop) {   // a thin divider before the timer, centred like the one before "up next"
            float dx = ax - 36f * s;
            fill.setShader(null);
            fill.setColor(al(0x26FFFFFF));
            c.drawRect(dx, cy - 20f * s, dx + 1f * s, cy + 20f * s, fill);
        }
        float acy = cy - (run ? 7f : 1.5f) * s;
        c.save();
        c.scale(0.8f, 0.8f, ax, acy);                       // the alarm clock at the size of the « File » notes
        drawAlarm(c, ax, acy, s, al(run ? 0xFF5DCAA5 : f ? 0xFFFFFFFF : 0x99FFFFFF));
        c.restore();
        if (run) {
            resetTp();
            tp.setTypeface(medium); tp.setTextSize(11f * s); tp.setColor(al(0xFF5DCAA5)); tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(KitchenTimer.format(KitchenTimer.remaining()), ax, cy + 15f * s, tp);
            tp.setTextAlign(Paint.Align.LEFT);
            postInvalidateDelayed(500);
        }
        if (f) {
            fill.setColor(al(ACCENT)); c.drawRect(ax - 16f * s, uy, ax + 16f * s, uy + 3f * s, fill);
            resetTp();
            tp.setTypeface(medium); tp.setTextSize(11f * s); tp.setColor(al(0xFFB8A8F0)); tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(T.t("Minuteur"), ax, cy - (run ? 24f : 18f) * s, tp);
            tp.setTextAlign(Paint.Align.LEFT);
        }
        if (hasFile) {   // « File »: two notes and a plus (guests add songs)
            boolean fq = visible && zone == Z_TRANSPORT && tIdx == 6;
            float qx = fileX, qy = cy + 1f * s, h = 11f * s;     // the notes' middle on the middle line
            int col = al(fq ? 0xFFFFFFFF : 0x99FFFFFF);
            fill.setShader(null);
            fill.setStyle(Paint.Style.FILL); fill.setColor(col);
            float nx = qx - 9f * s, ny = qy + 6f * s;                        // beamed notes
            c.drawOval(new RectF(nx - 4f * s, ny - 3f * s, nx + 3f * s, ny + 3f * s), fill);
            c.drawOval(new RectF(nx + 6f * s, ny - 5f * s, nx + 13f * s, ny + 1f * s), fill);
            c.drawRect(nx + 1.6f * s, ny - 14f * s, nx + 3f * s, ny, fill);
            c.drawRect(nx + 11.6f * s, ny - 16f * s, nx + 13f * s, ny - 2f * s, fill);
            Path beam = new Path();
            beam.moveTo(nx + 1.6f * s, ny - 14f * s); beam.lineTo(nx + 13f * s, ny - 16f * s);
            beam.lineTo(nx + 13f * s, ny - 12.5f * s); beam.lineTo(nx + 1.6f * s, ny - 10.5f * s); beam.close();
            c.drawPath(beam, fill);
            float px = qx + 10f * s, py = qy - 6f * s;                       // plus
            c.drawRect(px - 5f * s, py - 1.2f * s, px + 5f * s, py + 1.2f * s, fill);
            c.drawRect(px - 1.2f * s, py - 5f * s, px + 1.2f * s, py + 5f * s, fill);
            if (fq) {
                fill.setColor(al(ACCENT));
                c.drawRect(qx - 16f * s, uy, qx + 16f * s, uy + 3f * s, fill);
                resetTp();
                tp.setTypeface(medium); tp.setTextSize(11f * s); tp.setColor(al(0xFFB8A8F0)); tp.setTextAlign(Paint.Align.CENTER);
                c.drawText(T.t("Jam Party"), qx, qy - h - 8f * s, tp);
                tp.setTextAlign(Paint.Align.LEFT);
            }
        }
    }
    private final RectF qrRf = new RectF();
    private long qDownAt;
    /** Middle line of the player bar's row (controls, "up next", timer, « File »), set by drawTransport. */
    private float barCy;

    private void drawTransport(Canvas c, int W, int H, float s) {
        List<SonosClient.Item> q = host.upNext();
        int n = Math.min(3, q.size());
        long dur = host.durationMs();
        float ph = stripHeight(s), top = H - ph;
        float x0 = 120f * s;
        fill.setShader(null);
        fill.setColor(al((stripBgAlpha << 24) | 0x0A0507));
        c.drawRect(0, top, W, H, fill);
        float rowCy = top + 36f * s;
        if (dur > 0) {
            boolean f = visible && zone == Z_SEEK;
            float frac = Math.max(0f, Math.min(1f, host.positionMs() / (float) dur));
            float th = (f ? 6f : 3f) * s;
            fill.setColor(al(0x40FFFFFF));
            c.drawRect(0, top, W, top + th, fill);
            fill.setColor(al(ACCENT));
            c.drawRect(0, top, W * frac, top + th, fill);
            if (f) { fill.setColor(al(0xFFFFFFFF)); c.drawRect(W * frac - 2f * s, top - 5f * s, W * frac + 2f * s, top + 11f * s, fill); }
            resetTp();
            tp.setTypeface(regular); tp.setTextSize(13f * s); tp.setColor(al(f ? 0xFFFFFFFF : 0xB3FFFFFF));
            long p = host.positionMs() / 1000, d = dur / 1000, rem = Math.max(0, d - p);
            tp.setTextAlign(Paint.Align.RIGHT);                // only the remaining time (no elapsed time on the left)
            String remT = "-" + rem / 60 + ":" + (rem % 60 < 10 ? "0" : "") + rem % 60;
            c.drawText(remT, W - x0 + 60f * s, top + 24f * s, tp);
            float remW = tp.measureText(remT);
            tp.setTextAlign(Paint.Align.LEFT);
            rowCy = top + 58f * s;                             // the controls sit in the middle of the strip, not low
            // The room marks go on this line, left of the remaining time: the row below keeps its whole
            // width for the "up next" titles (3 fit even with a long group name).
            marksTop = true;
            int a = (int) (255 * stripA);
            // Far left, above the "i" (the left is free since only the remaining time shows): the rooms that play. The right of the line keeps only the remaining time.
            roomsMark(c, 24f * s, top + 24f * s, s, false, a);
        } else {
            marksTop = false;
        }
        // The fewer titles are queued, the more room the controls get (and when none, they sit in the middle).
        final float k = n >= 3 ? 1f : n == 2 ? 1.15f : n == 1 ? 1.35f : 1.5f;
        final float rEdge = W - x0 + 60f * s;                 // right edge shared by the end time, the alarm clock and its time
        final float marksR = rEdge - 104f * s;                // room for the « File » button and the alarm clock
        // The controls group, measured from its origin ox: three transport icons, then the volume.
        // A bigger volume gets longer, not thicker: its squares keep the same height.
        float vxOff = 188f * k * s;
        final float sqW = 5f * k * s, sqGap = 2f * k * s, sqH = 14f * s;
        final boolean muted = host.muted();
        resetTp();
        tp.setTypeface(medium); tp.setTextSize(13f * k * s);
        final float numW = tp.measureText(muted ? T.t("MUET") : "100");
        final float volW = 32f * k * s + 10f * (sqW + sqGap) + 10f * k * s + numW;
        float ox = x0;
        if (n == 0) {
            // Nothing queued: the controls take the middle of the room between the info bubble (always small, far left)
            // and the « File » / alarm clock buttons, so a little left of the screen's middle.
            float zoneL = 36f * s + 52f * s, zoneR = marksR - 40f * s;
            ox = Math.max(x0, zoneL + (zoneR - zoneL - (vxOff + volW)) / 2f);
        }
        // Up next: as many titles as fit left of the room marks, sharing the free width (3 when there is room).
        float qx = ox + vxOff + volW + 52f * s, iw = 272f * s, ta = 44f * s;
        int shown = 0;
        float markLeft = marksR;
        if (n > 0) {
            float mwMax = 0;
            if (!marksTop) {
                mwMax = Math.max(mwMax, roomsMarkWidth(s));
            }
            markLeft = marksR - mwMax;
            float avail = markLeft - 24f * s - qx;
            for (int cnt = n; cnt >= 1; cnt--) {
                float w = Math.min((cnt == 1 ? 440f : 300f) * s, avail / cnt);
                if (w - ta - 36f * s >= 110f * s) { shown = cnt; iw = w; break; }
            }
            if (shown == 1 || shown == 2) {
                // Fewer titles: each takes the width its text needs (not the whole free room), they move to the right,
                // and the controls take the middle of the room left of them.
                float bg = shown == 1 ? 1.35f : 1.12f, need = 0f;
                for (int i = 0; i < shown; i++) {
                    SonosClient.Item it = q.get(i);
                    resetTp();
                    tp.setTypeface(bold); tp.setTextSize(15f * bg * s);
                    float w = tp.measureText(it.title == null ? "" : it.title);
                    tp.setTypeface(regular); tp.setTextSize(12f * bg * s);
                    w = Math.max(w, tp.measureText(it.artist == null ? "" : it.artist));
                    need = Math.max(need, ta * bg + 12f * s + w + 36f * s);
                }
                iw = Math.min(iw, Math.max(need, 240f * s));
                float qx2 = markLeft - 24f * s - shown * iw;
                if (qx2 > qx) qx = qx2;
                float zoneL = 36f * s + 52f * s;                  // right of the info bubble
                float zoneR = qx - 52f * s;                       // left of the divider
                // part of the free room goes between the transport icons and the volume, so they do not stick together
                float free = zoneR - zoneL - (vxOff + volW);
                if (free > 0) vxOff += Math.min(free * 0.45f, 110f * s);
                float centered = zoneL + (zoneR - zoneL - (vxOff + volW)) / 2f;
                if (centered > ox) ox = centered;
            }
        }
        barCy = rowCy;
        // transport icons
        float[] cxs = {ox + 16f * k * s, ox + 80f * k * s, ox + 144f * k * s};
        for (int i = 0; i < 3; i++) {
            boolean f = visible && zone == Z_TRANSPORT && i == tIdx;
            int kind = i == 0 ? 10 : i == 2 ? 12 : (host.isPlaying() ? 11 : 0);
            icons.icon(c, kind, cxs[i], rowCy, (i == 1 ? 30f : 26f) * k * s, al(f ? 0xFFFFFFFF : 0xCCFFFFFF));
            if (f) { fill.setColor(al(ACCENT)); c.drawRect(cxs[i] - 16f * k * s, rowCy + 20f * k * s, cxs[i] + 16f * k * s, rowCy + 23f * k * s, fill); }
        }
        final float rowCyBar = rowCy;
        {   // info: small square speech bubble with an "i", bottom left (always its small size)
            boolean f = visible && zone == Z_TRANSPORT && tIdx == 4;
            float ix = 36f * s, h = 12f * s;          // far left, in line with the room marks
            // With the room marks above it, the "i" sits lower (same place for 0, 1, 2 or 3 titles),
            // leaving room under them.
            final float iy = marksTop ? top + 74f * s : rowCyBar;
            int col = al(f ? 0xFFFFFFFF : 0x99FFFFFF);
            fill.setShader(null);
            fill.setColor(col);
            c.drawRect(ix - h, iy - h, ix + h, iy + h, fill);
            Path tail = new Path();
            tail.moveTo(ix - h + 2f * s, iy + h - 1f);
            tail.lineTo(ix - h - 3f * s, iy + h + 8f * s);
            tail.lineTo(ix - h + 11f * s, iy + h - 1f);
            tail.close();
            c.drawPath(tail, fill);
            fill.setColor(al(0xFF0A0507));
            c.drawRect(ix - h + 2f * s, iy - h + 2f * s, ix + h - 2f * s, iy + h - 2f * s, fill);
            fill.setColor(col);
            c.drawRect(ix - 2f * s, iy - 8f * s, ix + 2f * s, iy - 4.5f * s, fill);       // dot
            c.drawRect(ix - 2f * s, iy - 2f * s, ix + 2f * s, iy + 6f * s, fill);         // stem
            c.drawRect(ix - 5f * s, iy - 2f * s, ix - 2f * s, iy, fill);                 // top serif
            c.drawRect(ix - 5f * s, iy + 5f * s, ix + 5f * s, iy + 7f * s, fill);         // foot
            if (f) { fill.setColor(al(ACCENT)); c.drawRect(ix - 16f * s, iy + 20f * s, ix + 16f * s, iy + 23f * s, fill); }
        }
        {   // volume: speaker, 10 flat squares, number
            boolean f = visible && zone == Z_TRANSPORT && tIdx == 3;
            int v = host.volume();
            float vx = ox + vxOff;
            int col = muted ? al(ACCENT) : al(f ? 0xFFFFFFFF : 0xCCFFFFFF);
            icons.icon(c, 1, vx + 11f * k * s, rowCy, 22f * k * s, col);
            float bx = vx + 32f * k * s;
            int lit = v < 0 || muted ? 0 : Math.round(v / 10f);
            fill.setShader(null);
            for (int i = 0; i < 10; i++) {
                fill.setColor(i < lit ? al(f ? 0xFFFFFFFF : 0xCCFFFFFF) : al(0x44FFFFFF));
                c.drawRect(bx + i * (sqW + sqGap), rowCy - sqH / 2f, bx + i * (sqW + sqGap) + sqW, rowCy + sqH / 2f, fill);
            }
            resetTp();
            tp.setTypeface(medium); tp.setTextSize(13f * k * s); tp.setColor(col);
            String num = muted ? T.t("MUET") : v < 0 ? "–" : String.valueOf(v);
            c.drawText(num, bx + 10f * (sqW + sqGap) + 10f * k * s, rowCy + 5f * k * s, tp);
            float volEnd = vx + volW;
            if (f) {
                tp.setTextSize(11f * k * s); tp.setColor(al(0xFFB8A8F0));
                c.drawText("▲▼", vx + 6f * k * s, rowCy - 22f * k * s, tp);
                fill.setColor(al(ACCENT));
                c.drawRect(vx, rowCy + 20f * k * s, volEnd, rowCy + 23f * k * s, fill);
            }
        }
        if (n == 0) { qShown = 0; rightColumn(c, rEdge, marksR, top, ph, s, rowCy + 20f * k * s); return; }
        n = shown;
        qShown = n;
        if (n == 0) { rightColumn(c, rEdge, marksR, top, ph, s, rowCy + 27f * s); return; }
        float dx = qx - 28f * s;
        fill.setColor(al(0x26FFFFFF));
        c.drawRect(dx, rowCy - 20f * s, dx + 1f * s, rowCy + 20f * s, fill);
        final float big = n == 1 ? 1.35f : n == 2 ? 1.12f : 1f;      // a lone title gets a bigger cover and bigger text
        rightColumn(c, rEdge, marksR, top, ph, s, rowCy + 27f * big * s);
        ta *= big;
        resetTp();
        tp.setTypeface(medium); tp.setTextSize(11f * s); tp.setLetterSpacing(0.12f); tp.setColor(al(0x8CFFFFFF));
        c.drawText(n == 1 ? T.t("ENSUITE") : T.t("À SUIVRE"), qx, rowCy - 30f * s - (big - 1f) * 20f * s, tp);
        for (int i = 0; i < n; i++) {
            SonosClient.Item it = q.get(i);
            float ix = qx + i * iw;
            float tx = ix + ta + 12f * s, mw = iw - ta - 36f * s;
            boolean f = visible && zone == Z_QUEUE && i == qIdx;
            irf.set(ix, rowCy - ta / 2f, ix + ta, rowCy + ta / 2f);
            if (it.thumb != null) {
                int tw = it.thumb.getWidth(), th = it.thumb.getHeight(), m = Math.min(tw, th);
                bmpPaint.setAlpha((int) (255 * stripA));
                c.drawBitmap(it.thumb, new android.graphics.Rect((tw - m) / 2, (th - m) / 2, (tw - m) / 2 + m, (th - m) / 2 + m), irf, bmpPaint);
            } else {
                fill.setColor(al(0x33FFFFFF));
                c.drawRect(irf, fill);
            }
            resetTp();
            tp.setTypeface(f ? bold : medium); tp.setTextSize(15f * big * s); tp.setColor(al(0xFFFFFFFF));
            c.drawText(ellipsize(it.title, mw), tx, rowCy - 3f * big * s, tp);
            tp.setTypeface(regular); tp.setTextSize(12f * big * s); tp.setColor(al(0x99FFFFFF));
            c.drawText(ellipsize(it.artist, mw), tx, rowCy + 15f * big * s, tp);
            if (f) { fill.setColor(al(ACCENT)); c.drawRect(ix, rowCy + 27f * big * s, ix + iw - 24f * s, rowCy + 30f * big * s, fill); }
        }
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
