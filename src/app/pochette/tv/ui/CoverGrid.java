package app.pochette.tv.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.LruCache;

import app.pochette.tv.core.ImageUtil;
import app.pochette.tv.core.Journal;
import app.pochette.tv.core.T;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/** Playlists: the services as circles, then big covers with their name underneath; buttons (shuffle, rearrange) at the top right. */
final class CoverGrid {
    static final int COLS = 5;
    private static final int FOCUS = 0xFFF2C66B, GRAB = 0xFFFFC857, GREEN = 0xFF34D27B;
    /** Colours of the favourites without a picture. */
    private static final int[] PLAIN = { 0xFF4B3A78, 0xFF7A3B4E, 0xFF2F5D62, 0xFF7A5230, 0xFF35568A, 0xFF4C6B3C };

    private final MenuOverlay view;
    private final ServiceLogos logos;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mx = new Matrix();
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD), medium = Typeface.create("sans-serif-medium", Typeface.NORMAL),
            regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private int topRow, lastTile;
    private boolean deep;                 // the circles are scrolled away
    private boolean two;                  // the lists of a service are on a second line: its name and the buttons fill the first
    /** In units of 720 lines: the circles (diameter, distance) and the height they take above the favourites. */
    private static final float DISC = 83f, STEP = 106.7f, ABOVE = 173f;

    CoverGrid(MenuOverlay v) { view = v; logos = new ServiceLogos(v.getContext()); stroke.setStyle(Paint.Style.STROKE); }

    void reset() { topRow = 0; lastTile = 0; deep = false; }

    // ---- keys

    /** The row an arrow leads to (the same one at an edge), or -1 to go back to the menu on the left. */
    int move(List<MenuOverlay.Row> rows, int idx, boolean up, boolean down, boolean left) {
        List<Integer> tiles = new ArrayList<Integer>(), pills = new ArrayList<Integer>(), discs = new ArrayList<Integer>();
        split(rows, tiles, pills, discs);
        int k = pills.indexOf(idx), n = tiles.size(), nd = discs.size();
        if (k >= 0) {
            int cut = two ? tabs(rows, pills) : pills.size();               // the buttons, then the lists on their own line
            if (left) return k == 0 || k == cut ? -1 : pills.get(k - 1);
            if (up) return k >= cut ? pills.get(0) : idx;
            if (down) return k < cut && cut < pills.size() ? pills.get(cut) : nd > 0 ? discs.get(Math.min(nd - 1, lastTile)) : n == 0 ? idx : tiles.get(Math.min(n - 1, lastTile));
            return k + 1 < pills.size() && k + 1 != cut ? pills.get(k + 1) : idx;
        }
        int d = discs.indexOf(idx);
        if (d >= 0) {
            if (left) return d > 0 ? discs.get(d - 1) : -1;
            if (up) { lastTile = d; return pills.isEmpty() ? idx : pills.get(0); }
            if (down) return n == 0 ? idx : tiles.get(Math.min(n - 1, Math.min(COLS - 1, d * COLS / 9)));      // about nine circles over the five covers
            return d + 1 < nd ? discs.get(d + 1) : idx;
        }
        int t = tiles.indexOf(idx);
        if (t < 0) return left ? -1 : idx;
        if (left) return t % COLS > 0 ? tiles.get(t - 1) : -1;
        if (up) {
            if (t >= COLS) return tiles.get(t - COLS);
            if (nd > 0) return discs.get(Math.min(nd - 1, (t * 9 + 4) / COLS));
            lastTile = t;
            return pills.isEmpty() ? idx : pills.get(two ? tabs(rows, pills) : t == COLS - 1 ? pills.size() - 1 : 0);
        }
        if (down) return t + COLS < n ? tiles.get(t + COLS) : t / COLS < (n - 1) / COLS ? tiles.get(n - 1) : idx;
        return t % COLS < COLS - 1 && t + 1 < n ? tiles.get(t + 1) : idx;
    }

    private static void split(List<MenuOverlay.Row> rows, List<Integer> tiles, List<Integer> pills, List<Integer> discs) {
        for (int i = 0; i < rows.size(); i++) {
            MenuOverlay.Row r = rows.get(i);
            if (r.round) discs.add(i); else if (r.cover) tiles.add(i); else if (r.focusable()) pills.add(i);
        }
    }

    /** Where the lists of a service begin among the buttons (they come last). */
    private static int tabs(List<MenuOverlay.Row> rows, List<Integer> pills) {
        int k = 0;
        while (k < pills.size() && !rows.get(pills.get(k)).id.startsWith("nl:")) k++;
        return k;
    }

    // ---- drawing

    void draw(Canvas c, List<MenuOverlay.Row> rows, int focus, float px, int W, int H, float s) {
        List<Integer> tiles = new ArrayList<Integer>(), pills = new ArrayList<Integer>(), discs = new ArrayList<Integer>();
        split(rows, tiles, pills, discs);
        float pad = 37f * s, gap = 19f * s, x0 = px + pad, w = W - px - 2 * pad;
        String title = T.t("Playlists"), logo = null, part = null;
        boolean sorting = false, grabbed = false, inside = false;
        for (MenuOverlay.Row r : rows) {
            if (r.kind == MenuOverlay.ROW_TEXT && r.dot == -1) { title = r.label; logo = r.logo; }                 // a service, or a list opened inside it
            if (r.kind == MenuOverlay.ROW_TEXT && r.dot == -2) part = r.label;
            sorting |= "fdone".equals(r.id);
            inside |= "fdef".equals(r.id) || r.logo != null && r.kind == MenuOverlay.ROW_TEXT;
        }

        // ---- the title, the buttons on its right
        float wide = 0;
        for (int i : pills) wide += pillW(rows.get(i), s) + 12f * s;
        text(30f * s, bold, 0xFFFFFFFF);
        float tx = x0 + (logo == null ? 0 : 48f * s);
        title = TextUtils.ellipsize(title, tp, Math.max(W * 0.25f, W - pad - tx - (logo == null ? wide : 0)), TextUtils.TruncateAt.END).toString();
        float titleW = tp.measureText(title);
        int cut = tabs(rows, pills);
        two = cut < pills.size() && tx + titleW + 24f * s > W - pad - wide;
        float line = (two ? 38f : 50f) * s;
        if (logo != null) logos.draw(c, logo, x0 + 18f * s, line, 18f * s);
        text(30f * s, bold, 0xFFFFFFFF);
        c.drawText(title, tx, line + 10f * s, tp);
        float right = W - pad;
        for (int k = (two ? cut : pills.size()) - 1; k >= 0; k--) right = pill(c, rows.get(pills.get(k)), right, line, s, pills.get(k) == focus) - 12f * s;
        if (two) {
            float x = x0;
            for (int k = cut; k < pills.size(); k++) { x += pillW(rows.get(pills.get(k)), s); pill(c, rows.get(pills.get(k)), x, 86f * s, s, pills.get(k) == focus); x += 12f * s; }
        }

        // ---- what scrolls: the circles, the texts, the covers
        float top = (two ? 122f : 114f) * s, bottom = H - 54f * s, view = bottom - top;
        float base = discs.isEmpty() ? 0 : ABOVE * s;
        List<StaticLayout> texts = new ArrayList<StaticLayout>();
        for (MenuOverlay.Row r : rows) if (r.kind == MenuOverlay.ROW_TEXT && r.dot >= 0) {
            StaticLayout l = lay(r.label, w, 16f * s, regular, 0xB3FFFFFF, 3);
            texts.add(l);
            base += l.getHeight() + 14f * s;
        }
        float cell = (w - (COLS - 1) * gap) / COLS, pitch = cell + 92f * s;
        int n = tiles.size(), rowsN = (n + COLS - 1) / COLS, vis = Math.max(1, (int) (view / pitch));
        int at = tiles.indexOf(focus), row = at / COLS;
        boolean home = !discs.isEmpty();
        if (focus >= 0) {
            if (at < 0 || home && row == 0) { topRow = 0; deep = false; }
            else if (home && !deep) { deep = true; topRow = Math.max(0, row - vis + 1); }
            else if (row < topRow) topRow = row;
            else if (row >= topRow + vis) topRow = row - vis + 1;
        }
        int last = Math.max(0, rowsN - vis);
        topRow = Math.max(0, Math.min(topRow, last));
        float off = (home && deep ? base : 0) + topRow * pitch;
        c.save();
        c.clipRect(px, top - 32f * s, W, bottom);
        if (off == 0) {
            for (int i = 0; i < discs.size(); i++) {
                MenuOverlay.Row r = rows.get(discs.get(i));
                grabbed |= r.grabbed;
                disc(c, r, x0 + (DISC / 2f + i * STEP) * s, top + (DISC / 2f - 8f) * s, s, discs.get(i) == focus);
            }
            if (part != null && home) { text(20f * s, bold, 0xFFFFFFFF); c.drawText(part, x0, top + (ABOVE - 17f) * s, tp); }
            float y = top + (home ? ABOVE * s : -10f * s);
            for (StaticLayout l : texts) { c.save(); c.translate(x0, y); l.draw(c); c.restore(); y += l.getHeight() + 14f * s; }
        }
        c.restore();
        c.save();
        c.clipRect(px, top - 10f * s, W, bottom);
        for (int i = topRow * COLS; i < Math.min(n, (topRow + vis + 1) * COLS); i++) {
            MenuOverlay.Row r = rows.get(tiles.get(i));
            grabbed |= r.grabbed;
            tile(c, r, x0 + (i % COLS) * (cell + gap), top + base + (i / COLS) * pitch - off, cell, s, i == at);
        }
        c.restore();
        float max = home ? rowsN > 1 ? base + last * pitch : 0 : last * pitch;
        if (max > 0) {                                                      // scroll bar
            float bh = view * view / (view + max), by = top + (view - bh) * Math.min(1f, off / max);
            fill.setShader(null);
            fill.setColor(0x22FFFFFF); c.drawRect(W - 16f * s, top, W - 12f * s, bottom, fill);
            fill.setColor(0x99FFFFFF); c.drawRect(W - 16f * s, by, W - 12f * s, by + bh, fill);
        }

        boolean onDisc = discs.contains(focus);
        text(17f * s, regular, 0xB3FFFFFF);
        c.drawText(focus < 0 ? "▶" + T.t(" ou OK pour entrer")
                : grabbed && onDisc ? T.t("◀ ▶ déplacer   OK poser   Retour")
                : grabbed ? T.t("▲▼ ◀ ▶ déplacer   OK poser   Retour")
                : sorting ? T.t("▲▼ ◀ ▶ choisir   OK saisir   Retour : terminer")
                : inside ? T.t("▲▼ ◀ ▶ se déplacer   OK choisir   Retour : tous mes services")
                : T.t("▲▼ ◀ ▶ se déplacer   OK choisir   Retour"), x0, H - 26f * s, tp);
    }

    /** A service: its logo in a circle, its name; a star on the one Playlists opens on. */
    private void disc(Canvas c, MenuOverlay.Row r, float cx, float cy, float s, boolean focused) {
        float rad = DISC / 2f * s * (r.grabbed ? 1.1f : 1f);
        logos.draw(c, r.logo, cx, cy, rad);
        if (focused) {
            float o = (r.grabbed ? 6f : 4.5f) * s;
            stroke.setStrokeWidth((r.grabbed ? 6f : 3.4f) * s);
            stroke.setColor(r.grabbed ? GRAB : FOCUS);
            c.drawCircle(cx, cy, rad + o, stroke);
        }
        if (r.lit) {
            float bx = cx + 31f * s, by = cy - 31f * s;
            fill.setShader(null);
            fill.setColor(0xFF160E12); c.drawCircle(bx, by, 16f * s, fill);
            fill.setColor(FOCUS); c.drawCircle(bx, by, 13f * s, fill);
            star(c, bx, by, 8f * s, 0xFF16102E, true, s);
        }
        if (r.on) check(c, cx + 31f * s, cy - 31f * s, s);
        text(13.5f * s, focused ? bold : medium, focused ? 0xFFFFFFFF : 0xDDFFFFFF);
        String t = TextUtils.ellipsize(r.label, tp, (STEP - 4f) * s, TextUtils.TruncateAt.END).toString();
        c.drawText(t, cx - tp.measureText(t) / 2f, cy + (DISC / 2f + 23f) * s, tp);
    }

    /** On what is chosen now, when picking the music of an ambiance. */
    private void check(Canvas c, float x, float y, float s) {
        fill.setShader(null);
        fill.setColor(0xFF160E12); c.drawCircle(x, y, 16f * s, fill);
        fill.setColor(GREEN); c.drawCircle(x, y, 13f * s, fill);
        stroke.setColor(0xFF10241A); stroke.setStrokeWidth(3f * s);
        c.drawLine(x - 6f * s, y, x - 1.5f * s, y + 4.5f * s, stroke);
        c.drawLine(x - 1.5f * s, y + 4.5f * s, x + 6f * s, y - 4f * s, stroke);
    }

    private final Path path = new Path();
    private void star(Canvas c, float cx, float cy, float r, int color, boolean full, float s) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float k = i % 2 == 0 ? r : r * 0.45f, x = cx + (float) Math.cos(a) * k, y = cy + (float) Math.sin(a) * k;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        if (full) { fill.setShader(null); fill.setColor(color); c.drawPath(path, fill); }
        else { stroke.setColor(color); stroke.setStrokeWidth(1.6f * s); c.drawPath(path, stroke); }
    }

    private void tile(Canvas c, MenuOverlay.Row r, float x, float y, float cell, float s, boolean focused) {
        float rad = 10f * s;
        boolean none = r.arts == null || r.arts.isEmpty();
        String key = none ? null : key(r.arts);
        BitmapShader b = none ? null : CACHE.get(key);
        fill.setShader(null);
        rf.set(x, y, x + cell, y + cell);
        if (b != null) {
            mx.setScale(cell / SIZE, cell / SIZE);
            mx.postTranslate(x, y);
            b.setLocalMatrix(mx);
            fill.setColor(0xFFFFFFFF);
            fill.setShader(b);
            c.drawRoundRect(rf, rad, rad, fill);
            fill.setShader(null);
        } else if (!none && wanted(key, r.arts)) {                           // on its way
            fill.setColor(0xFF2A2125);
            c.drawRoundRect(rf, rad, rad, fill);
        } else {                                                            // no picture: a colour of its own, with its name
            fill.setColor(PLAIN[(r.label.hashCode() & 0x7FFFFFFF) % PLAIN.length]);
            c.drawRoundRect(rf, rad, rad, fill);
            StaticLayout l = lay(r.label, cell - 28f * s, 23f * s, bold, 0xFFFFFFFF, 4);
            c.save(); c.translate(x + 14f * s, y + cell - 14f * s - l.getHeight()); l.draw(c); c.restore();
        }
        if (focused) {
            float o = (r.grabbed ? 6f : 4.5f) * s;
            stroke.setStrokeWidth((r.grabbed ? 6f : 3.4f) * s);
            stroke.setColor(r.grabbed ? GRAB : FOCUS);
            rf.set(x - o, y - o, x + cell + o, y + cell + o);
            c.drawRoundRect(rf, rad + o, rad + o, stroke);
        }
        if (r.lit) {                                                        // the one chosen
            check(c, x + cell - 21f * s, y + 21f * s, s);
        }
        StaticLayout name = lay(r.label, cell, 17.5f * s, focused ? bold : medium, 0xFFFFFFFF, 2);
        float ty = y + cell + 11f * s;
        c.save(); c.translate(x, ty); name.draw(c); c.restore();
        if (r.sub == null || r.sub.length() == 0) return;
        StaticLayout sub = lay(r.sub, cell, 14f * s, regular, 0x99FFFFFF, name.getLineCount() > 1 ? 1 : 2);
        c.save(); c.translate(x, ty + name.getHeight() + 2f * s); sub.draw(c); c.restore();
    }

    private float pillW(MenuOverlay.Row r, float s) {
        text(17f * s, medium, 0xFFFFFFFF);
        return tp.measureText(r.label) + 32f * s + (r.kind == MenuOverlay.ROW_TOGGLE ? 48f * s : 0) + (r.star > 0 ? 24f * s : 0);
    }

    /** A small button whose right side is at x; returns its left side. */
    private float pill(Canvas c, MenuOverlay.Row r, float x, float cy, float s, boolean focused) {
        boolean toggle = r.kind == MenuOverlay.ROW_TOGGLE;
        float h = 38f * s, w = pillW(r, s), in = r.star > 0 ? 24f * s : 0;
        text(17f * s, medium, focused ? 0xFF170D12 : 0xFFFFFFFF);
        rf.set(x - w, cy - h / 2f, x, cy + h / 2f);
        fill.setShader(null);
        fill.setColor(focused ? 0xFFFFFFFF : 0x1FFFFFFF);
        c.drawRoundRect(rf, h / 2f, h / 2f, fill);
        c.drawText(r.label, x - w + 16f * s + in, cy + 6f * s, tp);
        if (in > 0) star(c, x - w + 24f * s, cy, 8.5f * s, focused ? 0xFF170D12 : r.star == 2 ? FOCUS : 0xFFFFFFFF, r.star == 2, s);
        if (r.lit) {                                                        // the list on screen
            stroke.setColor(FOCUS); stroke.setStrokeWidth(2.4f * s);
            c.drawRoundRect(rf, h / 2f, h / 2f, stroke);
        }
        if (toggle) {
            float r0 = 10f * s, l = x - 16f * s - 36f * s;
            rf.set(l, cy - r0, l + 36f * s, cy + r0);
            fill.setColor(r.on ? GREEN : focused ? 0xFF8D8588 : 0xFF5B5457);
            c.drawRoundRect(rf, r0, r0, fill);
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(r.on ? l + 36f * s - r0 : l + r0, cy, 8f * s, fill);
        }
        return x - w;
    }

    private void text(float size, Typeface f, int color) { tp.setTextSize(size); tp.setTypeface(f); tp.setColor(color); }

    private final Map<String, StaticLayout> layouts = new HashMap<String, StaticLayout>();
    private StaticLayout lay(String t, float w, float size, Typeface f, int color, int lines) {
        String k = (int) w + "|" + size + "|" + System.identityHashCode(f) + "|" + color + "|" + lines + "|" + t;
        StaticLayout l = layouts.get(k);
        if (l != null) return l;
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size); p.setTypeface(f); p.setColor(color);
        l = StaticLayout.Builder.obtain(t, 0, t.length(), p, (int) w).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build();
        if (layouts.size() > 400) layouts.clear();
        layouts.put(k, l);
        return l;
    }

    // ---- the pictures: read in the background, kept in memory at the size of a tile

    private static final int SIZE = 264;
    private static final LruCache<String, BitmapShader> CACHE = new LruCache<String, BitmapShader>(80);
    /** Main thread only: being read, and when the ones without an answer were last tried. */
    private static final Set<String> PENDING = new HashSet<String>();
    private static final Map<String, Long> FAILED = new HashMap<String, Long>();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3, new ThreadFactory() {
        @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, "covers"); t.setDaemon(true); return t; }
    });

    private static String key(List<String> arts) { return arts.size() == 1 ? arts.get(0) : arts.toString(); }

    /** Asks for a picture; false when it just failed. */
    private boolean wanted(final String key, final List<String> arts) {
        if (PENDING.contains(key)) return true;
        Long f = FAILED.get(key);
        if (f != null && SystemClock.uptimeMillis() - f < 60000) return false;
        PENDING.add(key);
        final List<String> urls = new ArrayList<String>(arts);
        POOL.execute(new Runnable() {
            @Override public void run() {
                Bitmap b = null;
                try { b = compose(urls); } catch (Throwable e) { Journal.w("Covers", e); }
                final Bitmap got = b;
                if (got == null) Journal.i("Covers", "no picture from " + host(urls.get(0)));
                view.post(new Runnable() {
                    @Override public void run() {
                        PENDING.remove(key);
                        if (got == null) FAILED.put(key, SystemClock.uptimeMillis());
                        else { FAILED.remove(key); CACHE.put(key, new BitmapShader(got, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)); }
                        view.invalidate();
                    }
                });
            }
        });
        return true;
    }

    private static String host(String url) { try { return new java.net.URL(url).getHost(); } catch (Exception e) { return "?"; } }

    /** One picture, cut square; four of them make a mosaic, fewer: the first one alone. */
    private static Bitmap compose(List<String> urls) {
        List<Bitmap> l = new ArrayList<Bitmap>();
        boolean four = urls.size() >= 4;
        for (String u : urls) {
            Bitmap b = ImageUtil.download(u, SIZE);
            if (b != null) l.add(b);
            if (l.size() == (four ? 4 : 1)) break;
        }
        if (l.isEmpty()) return null;
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(0xFF2A2125);                                            // under pictures with see-through parts
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        int n = l.size() == 4 ? 2 : 1, side = SIZE / n;
        for (int i = 0; i < n * n; i++) {
            Bitmap b = l.get(i);
            int m = Math.min(b.getWidth(), b.getHeight()), x = (b.getWidth() - m) / 2, y = (b.getHeight() - m) / 2;
            c.drawBitmap(b, new Rect(x, y, x + m, y + m), new Rect(i % n * side, i / n * side, (i % n + 1) * side, (i / n + 1) * side), p);
        }
        return out;
    }
}
