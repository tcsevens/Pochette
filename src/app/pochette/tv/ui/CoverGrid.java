package app.pochette.tv.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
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

/** The Favourites as big covers, their name underneath; buttons (shuffle, rearrange) at the top right. */
final class CoverGrid {
    static final int COLS = 5;
    private static final int FOCUS = 0xFFF2C66B, GRAB = 0xFFFFC857, GREEN = 0xFF34D27B;
    /** Colours of the favourites without a picture. */
    private static final int[] PLAIN = { 0xFF4B3A78, 0xFF7A3B4E, 0xFF2F5D62, 0xFF7A5230, 0xFF35568A, 0xFF4C6B3C };

    private final MenuOverlay view;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mx = new Matrix();
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD), medium = Typeface.create("sans-serif-medium", Typeface.NORMAL),
            regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private int topRow, lastTile;

    CoverGrid(MenuOverlay v) { view = v; stroke.setStyle(Paint.Style.STROKE); }

    void reset() { topRow = 0; lastTile = 0; }

    // ---- keys

    /** The row an arrow leads to (the same one at an edge), or -1 to go back to the menu on the left. */
    int move(List<MenuOverlay.Row> rows, int idx, boolean up, boolean down, boolean left) {
        List<Integer> tiles = new ArrayList<Integer>(), pills = new ArrayList<Integer>();
        split(rows, tiles, pills);
        int k = pills.indexOf(idx), n = tiles.size();
        if (k >= 0) {
            if (left) return k > 0 ? pills.get(k - 1) : -1;
            if (up) return idx;
            if (down) return n == 0 ? idx : tiles.get(Math.min(n - 1, lastTile));
            return k + 1 < pills.size() ? pills.get(k + 1) : idx;
        }
        int t = tiles.indexOf(idx);
        if (t < 0) return left ? -1 : idx;
        if (left) return t % COLS > 0 ? tiles.get(t - 1) : -1;
        if (up) {
            if (t >= COLS) return tiles.get(t - COLS);
            lastTile = t;
            return pills.isEmpty() ? idx : pills.get(t == COLS - 1 ? pills.size() - 1 : 0);
        }
        if (down) return t + COLS < n ? tiles.get(t + COLS) : t / COLS < (n - 1) / COLS ? tiles.get(n - 1) : idx;
        return t % COLS < COLS - 1 && t + 1 < n ? tiles.get(t + 1) : idx;
    }

    private static void split(List<MenuOverlay.Row> rows, List<Integer> tiles, List<Integer> pills) {
        for (int i = 0; i < rows.size(); i++) {
            MenuOverlay.Row r = rows.get(i);
            if (r.cover) tiles.add(i); else if (r.focusable()) pills.add(i);
        }
    }

    // ---- drawing

    void draw(Canvas c, List<MenuOverlay.Row> rows, int focus, float px, int W, int H, float s) {
        List<Integer> tiles = new ArrayList<Integer>(), pills = new ArrayList<Integer>();
        split(rows, tiles, pills);
        float pad = 37f * s, gap = 19f * s, x0 = px + pad, w = W - px - 2 * pad;
        boolean sorting = false, grabbed = false;
        text(30f * s, bold, 0xFFFFFFFF);
        String title = T.t("Favoris");
        for (MenuOverlay.Row r : rows) if (r.kind == MenuOverlay.ROW_TEXT && r.dot == -1) title = r.label;          // a library opened from the favourites
        c.drawText(title, x0, 60f * s, tp);

        float right = W - pad;
        for (int k = pills.size() - 1; k >= 0; k--) {
            MenuOverlay.Row r = rows.get(pills.get(k));
            if ("fdone".equals(r.id)) sorting = true;
            right = pill(c, r, right, 50f * s, s, pills.get(k) == focus) - 12f * s;
        }
        float top = 114f * s;
        for (MenuOverlay.Row r : rows) if (r.kind == MenuOverlay.ROW_TEXT && r.dot != -1) {
            StaticLayout l = lay(r.label, w, 16f * s, regular, 0xB3FFFFFF, 3);
            c.save(); c.translate(x0, top - 10f * s); l.draw(c); c.restore();
            top += l.getHeight() + 14f * s;
        }

        float cell = (w - (COLS - 1) * gap) / COLS, pitch = cell + 92f * s, bottom = H - 54f * s;
        int n = tiles.size(), rowsN = (n + COLS - 1) / COLS, vis = Math.max(1, (int) ((bottom - top) / pitch));
        int at = tiles.indexOf(focus);
        if (focus >= 0) {
            if (at < 0) topRow = 0;
            else if (at / COLS < topRow) topRow = at / COLS;
            else if (at / COLS >= topRow + vis) topRow = at / COLS - vis + 1;
        }
        topRow = Math.max(0, Math.min(topRow, Math.max(0, rowsN - vis)));
        c.save();
        c.clipRect(px, top - 10f * s, W, bottom);
        for (int i = topRow * COLS; i < Math.min(n, (topRow + vis + 1) * COLS); i++) {
            MenuOverlay.Row r = rows.get(tiles.get(i));
            grabbed |= r.grabbed;
            tile(c, r, x0 + (i % COLS) * (cell + gap), top + (i / COLS - topRow) * pitch, cell, s, i == at);
        }
        c.restore();
        if (rowsN > vis) {                                                  // scroll bar
            float vh = bottom - top, bh = vh * vis / rowsN, by = top + (vh - bh) * topRow / (rowsN - vis);
            fill.setShader(null);
            fill.setColor(0x22FFFFFF); c.drawRect(W - 16f * s, top, W - 12f * s, bottom, fill);
            fill.setColor(0x99FFFFFF); c.drawRect(W - 16f * s, by, W - 12f * s, by + bh, fill);
        }

        text(17f * s, regular, 0xB3FFFFFF);
        c.drawText(focus < 0 ? "▶" + T.t(" ou OK pour entrer")
                : grabbed ? T.t("▲▼ ◀ ▶ déplacer   OK poser   Retour")
                : sorting ? T.t("▲▼ ◀ ▶ choisir   OK saisir   Retour : terminer")
                : T.t("▲▼ ◀ ▶ se déplacer   OK choisir   Retour"), x0, H - 26f * s, tp);
    }

    private void tile(Canvas c, MenuOverlay.Row r, float x, float y, float cell, float s, boolean focused) {
        float rad = 10f * s;
        if (r.radio) view.radioTile(c, x, y, cell, rad);
        else {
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
            } else if (!none && wanted(key, r.arts)) {                       // on its way
                fill.setColor(0xFF2A2125);
                c.drawRoundRect(rf, rad, rad, fill);
            } else {                                                        // no picture: a colour of its own, with its name
                fill.setColor(PLAIN[(r.label.hashCode() & 0x7FFFFFFF) % PLAIN.length]);
                c.drawRoundRect(rf, rad, rad, fill);
                StaticLayout l = lay(r.label, cell - 28f * s, 23f * s, bold, 0xFFFFFFFF, 4);
                c.save(); c.translate(x + 14f * s, y + cell - 14f * s - l.getHeight()); l.draw(c); c.restore();
            }
        }
        if (focused) {
            float o = (r.grabbed ? 6f : 4.5f) * s;
            stroke.setStrokeWidth((r.grabbed ? 6f : 3.4f) * s);
            stroke.setColor(r.grabbed ? GRAB : FOCUS);
            rf.set(x - o, y - o, x + cell + o, y + cell + o);
            c.drawRoundRect(rf, rad + o, rad + o, stroke);
        }
        StaticLayout name = lay(r.label, cell, 17.5f * s, focused ? bold : medium, 0xFFFFFFFF, 2);
        float ty = y + cell + 11f * s;
        c.save(); c.translate(x, ty); name.draw(c); c.restore();
        if (r.sub == null || r.sub.length() == 0) return;
        StaticLayout sub = lay(r.sub, cell, 14f * s, regular, 0x99FFFFFF, name.getLineCount() > 1 ? 1 : 2);
        c.save(); c.translate(x, ty + name.getHeight() + 2f * s); sub.draw(c); c.restore();
    }

    /** A small button whose right side is at x; returns its left side. */
    private float pill(Canvas c, MenuOverlay.Row r, float x, float cy, float s, boolean focused) {
        boolean toggle = r.kind == MenuOverlay.ROW_TOGGLE;
        text(17f * s, medium, focused ? 0xFF170D12 : 0xFFFFFFFF);
        float h = 38f * s, w = tp.measureText(r.label) + 32f * s + (toggle ? 48f * s : 0);
        rf.set(x - w, cy - h / 2f, x, cy + h / 2f);
        fill.setShader(null);
        fill.setColor(focused ? 0xFFFFFFFF : 0x1FFFFFFF);
        c.drawRoundRect(rf, h / 2f, h / 2f, fill);
        c.drawText(r.label, x - w + 16f * s, cy + 6f * s, tp);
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
