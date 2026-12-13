package app.pochette.tv.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.LinkedHashMap;
import java.util.Map;

import app.pochette.tv.core.QrCode;

/**
 * Pochette's QR style: round dots and rounded "eyes" in a colour, on the white square the caller draws.
 * Dots keep 84 % of a module and the quiet zone stays 2 modules wide, so phones still read it from the couch.
 * Each code is drawn once into a small bitmap (a few kept), then only copied on screen.
 */
public final class QrDraw {
    public static final int ACCENT = 0xFFE8664A;
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint BLIT = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final RectF R = new RectF();
    private static final Map<String, Bitmap> CACHE = new LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) { return size() > 6; }
    };

    private QrDraw() {}

    /** Draws the code for {@code text} in the square (x, y, size), quiet zone included. */
    public static void draw(Canvas c, String text, float x, float y, float size, int dark, int eye, int alpha) {
        if (text == null || text.length() == 0 || size <= 0) return;
        Bitmap b = bitmap(text, dark, eye);
        if (b == null) return;
        BLIT.setAlpha(alpha);
        R.set(x, y, x + size, y + size);
        c.drawBitmap(b, null, R, BLIT);
    }

    public static void draw(Canvas c, String text, float x, float y, float size, int dark, int eye) {
        draw(c, text, x, y, size, dark, eye, 255);
    }

    public static void draw(Canvas c, String text, float x, float y, float size) {
        draw(c, text, x, y, size, 0xFF1A1424, ACCENT, 255);
    }

    private static synchronized Bitmap bitmap(String text, int dark, int eye) {
        String key = dark + "|" + eye + "|" + text;
        Bitmap b = CACHE.get(key);
        if (b != null) return b;
        boolean[][] m = QrCode.encode(text);
        if (m == null) return null;
        int n = m.length, px = 16, side = (n + 4) * px;
        b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        P.setStyle(Paint.Style.FILL);
        P.setColor(dark);
        float r = px * 0.42f;
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) {
            if (!m[i][k] || eyeAt(i, k, n)) continue;
            c.drawCircle((k + 2.5f) * px, (i + 2.5f) * px, r, P);
        }
        int[][] at = {{0, 0}, {0, n - 7}, {n - 7, 0}};
        for (int[] a : at) {
            float x = (a[1] + 2) * px, y = (a[0] + 2) * px;
            P.setColor(eye);
            R.set(x, y, x + 7 * px, y + 7 * px);
            c.drawRoundRect(R, 2.2f * px, 2.2f * px, P);
            P.setColor(0xFFFFFFFF);
            R.set(x + px, y + px, x + 6 * px, y + 6 * px);
            c.drawRoundRect(R, 1.5f * px, 1.5f * px, P);
            P.setColor(eye);
            R.set(x + 2 * px, y + 2 * px, x + 5 * px, y + 5 * px);
            c.drawRoundRect(R, 1.0f * px, 1.0f * px, P);
        }
        CACHE.put(key, b);
        return b;
    }

    private static boolean eyeAt(int r, int c, int n) {
        return (r < 7 && c < 7) || (r < 7 && c >= n - 7) || (r >= n - 7 && c < 7);
    }
}
