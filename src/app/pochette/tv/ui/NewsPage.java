package app.pochette.tv.ui;

import app.pochette.tv.core.T;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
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

/** What is new in a big version, on one bright page over a wall of covers that slides slowly. Drawn by GuideView, in 1080-high design units. */
final class NewsPage {
    /** Number of the page: higher when a later version has something new to tell. */
    static final int NUMBER = 1;

    private static final int VIOLET = 0xFF3A0CA3, YELLOW = 0xFFFFE14D, SIDE = 232, STEP = 258, KINDS = 12;
    private static final int[][] COLOURS = {{0xFFFF5F6D, 0xFFFFC371, 0xFF2B1055}, {0xFF12C2E9, 0xFFC471ED, 0xFFF64F59}, {0xFFF7971E, 0xFFFFD200, 0xFFC0392B},
            {0xFF00B09B, 0xFF96C93D, 0xFF053B3B}, {0xFFFC466B, 0xFF3F5EFB, 0xFFFFF3B0}, {0xFF1A2980, 0xFF26D0CE, 0xFFFFE66D}, {0xFFEE0979, 0xFFFF6A00, 0xFFFFFFFF},
            {0xFF41295A, 0xFFFF9A9E, 0xFFFFD6E0}, {0xFFF4E8C1, 0xFFE4572E, 0xFF17223B}, {0xFF0B486B, 0xFFF56217, 0xFFFFE9C9}, {0xFF7F00FF, 0xFFE100FF, 0xFF00F5D4},
            {0xFF232526, 0xFFE0E0E0, 0xFFFF4D4D}};
    private static final String[] SERVICES = {"spotify", "tidal", "qobuz", "deezer", "amazon", "navidrome", "library"};

    private final ServiceLogos logos;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), picture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD), medium = Typeface.create("sans-serif-medium", Typeface.NORMAL),
            regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private Bitmap[] covers;
    private LinearGradient back, veil;
    private float gradW;
    private final long start = SystemClock.uptimeMillis();

    NewsPage(Context c) {
        logos = new ServiceLogos(c);
        stroke.setStyle(Paint.Style.STROKE);
    }

    /** The covers are only kept while the page is shown. */
    void free() { covers = null; }

    /** {@code ready}: a service is connected already; {@code where}: page number in the guide, null at the launch that follows the update. */
    void draw(Canvas c, int W, int H, int sel, boolean ready, String where) {
        float s = H / 1080f, w = W / s;
        c.save();
        c.scale(s, s);
        if (back == null || gradW != w) {
            gradW = w;
            back = new LinearGradient(0, 0, w, 860, new int[]{VIOLET, 0xFF7B1FE0, 0xFFE0287D, 0xFFFF8A3D}, new float[]{0f, 0.3f, 0.68f, 1f}, Shader.TileMode.CLAMP);
            veil = new LinearGradient(0, 0, w, 236, new int[]{VIOLET, 0xFF5A14C4, 0xE67B1FE0, 0x40B0249A, 0x00B0249A}, new float[]{0f, 0.5f, 0.57f, 0.72f, 0.88f}, Shader.TileMode.CLAMP);
        }
        fill.setColor(0xFFFFFFFF);                                         // its alpha would thin the gradients
        fill.setShader(back);
        c.drawRect(0, 0, w, 1080, fill);
        wall(c, w);
        fill.setShader(veil);
        c.drawRect(0, 0, w, 1080, fill);
        fill.setShader(null);

        float x = 110;
        tp.setLetterSpacing(0.1f);
        float pw = width(T.t("NOUVEAU"), 28, bold) + 52;
        box(c, x, 60, pw, 52, 26, YELLOW);
        text(c, T.t("NOUVEAU"), x + 26, 96, 28, bold, 0xFF2A0845);
        tp.setLetterSpacing(0f);
        String[] title = T.t("Tes playlists|sur ta télé").split("\\|");
        text(c, title[0], x - 4, 204, 94, bold, 0xFFFFFFFF);
        text(c, title[1], x - 4, 304, 94, bold, 0xFFFFFFFF);

        // before, now
        float y = 346, h = 284, cw = 470;
        box(c, x, y, cw, h, 24, 0x2EFFFFFF);
        tp.setLetterSpacing(0.08f);
        text(c, T.t("AVANT"), x + 30, y + 50, 26, bold, 0xB3FFFFFF);
        tp.setLetterSpacing(0f);
        block(c, T.t("Tu ajoutais chaque playlist à tes favoris Sonos, une par une, et tu pouvais les retrouver dans « Favoris » sur Pochette."), x + 30, y + 70, cw - 70, 29, regular, 0xCCFFFFFF);
        float nx = x + cw + 36;
        box(c, nx, y, cw + 20, h, 24, 0xFFFFFFFF);
        tp.setLetterSpacing(0.08f);
        text(c, T.t("MAINTENANT"), nx + 34, y + 50, 26, bold, 0xFFD3186E);
        tp.setLetterSpacing(0f);
        block(c, T.t("Tu connectes ton service une seule fois, et toutes tes playlists et tes albums sont là."), nx + 34, y + 70, cw - 38, 33, medium, 0xFF2A0845);
        fill.setColor(YELLOW);
        c.drawCircle(x + cw + 18, y + h / 2, 32, fill);
        arrow(c, x + cw + 18, y + h / 2);

        for (int i = 0; i < SERVICES.length; i++) logos.draw(c, SERVICES[i], x + 42 + i * 106, 698, 42);
        float ty = block(c, ready ? T.t("Dans Playlists, les ambiances et les party games.")
                : T.t("Connecte maintenant tes services pour les retrouver dans Playlists, les ambiances et les party games."), x, 762, 900, 30, medium, 0xFFFFFFFF);
        block(c, T.t("Apple Music passe toujours par tes favoris Sonos."), x, ty + 6, 900, 25, regular, 0xCCFFFFFF);

        float bx = button(c, x, ready ? T.t("Voir mes playlists") : T.t("Connecter mes services"), sel == 0);
        button(c, bx + 26, where == null ? T.t("Plus tard") : T.t("Fermer"), sel == 1);
        if (where != null) {
            float nw = width(where, 30, medium) + 44;
            box(c, w - 60 - nw, 50, nw, 52, 26, 0x80000000);
            text(c, where, w - 60 - nw + 22, 87, 30, medium, 0xFFFFFFFF);
        }
        c.restore();
    }

    private float button(Canvas c, float x, String t, boolean on) {
        float bw = width(t, 33, bold) + 92, y = 926;
        if (on) box(c, x - 7, y - 7, bw + 14, 98, 49, YELLOW);
        box(c, x, y, bw, 84, 42, on ? 0xFFFFFFFF : 0x33FFFFFF);
        text(c, t, x + 46, y + 54, 33, bold, on ? 0xFF4A0FB0 : 0xFFFFFFFF);
        return x + bw;
    }

    private void arrow(Canvas c, float x, float y) {
        stroke.setColor(0xFF2A0845); stroke.setStrokeWidth(6); stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setStrokeJoin(Paint.Join.ROUND);
        c.drawLine(x - 13, y, x + 13, y, stroke);
        c.drawLine(x + 3, y - 10, x + 13, y, stroke);
        c.drawLine(x + 3, y + 10, x + 13, y, stroke);
    }

    private void box(Canvas c, float x, float y, float bw, float bh, float r, int col) {
        fill.setColor(col);
        rf.set(x, y, x + bw, y + bh);
        c.drawRoundRect(rf, r, r, fill);
    }
    private void pen(float size, Typeface tf, int col) { tp.setTextSize(size); tp.setTypeface(tf); tp.setColor(col); }
    private float width(String t, float size, Typeface tf) { pen(size, tf, 0); return tp.measureText(t); }
    private void text(Canvas c, String t, float x, float y, float size, Typeface tf, int col) { pen(size, tf, col); c.drawText(t, x, y, tp); }

    /** Wrapped text; returns where it ends. */
    private float block(Canvas c, String t, float x, float y, float bw, float size, Typeface tf, int col) {
        pen(size, tf, col);
        StaticLayout l = new StaticLayout(t, tp, Math.round(bw), Layout.Alignment.ALIGN_NORMAL, 1.05f, 0f, false);
        c.save();
        c.translate(x, y);
        l.draw(c);
        c.restore();
        return y + l.getHeight();
    }

    // ---- the covers: drawings of ours, no real album

    Bitmap[] covers() {
        if (covers == null) {
            covers = new Bitmap[KINDS];
            for (int i = 0; i < KINDS; i++) covers[i] = cover(i);
        }
        return covers;
    }

    private void wall(Canvas c, float w) {
        covers();
        float move = (SystemClock.uptimeMillis() - start) / 1000f * 14f, loop = KINDS * STEP;
        c.save();
        c.rotate(9f, w - 480, 540);
        for (int col = 0; col < 5; col++) {
            float x = w - 1120 + col * STEP, off = ((col % 2 == 0 ? move : loop - move % loop) + col * 97) % STEP;
            int first = (int) (((col % 2 == 0 ? move : loop - move % loop) + col * 97) / STEP);
            for (int row = -1; row < 6; row++) {
                int k = ((row - first + col * 5) % KINDS + KINDS) % KINDS;
                c.drawBitmap(covers[k], x, row * STEP + off - 120, picture);
            }
        }
        c.restore();
    }

    private Bitmap cover(int i) {
        Bitmap b = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(SIDE / 100f, SIDE / 100f);
        int[] p = COLOURS[i];
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setShader(new LinearGradient(0, 0, 100, 100, p[0], p[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 100, 100, f);
        f.setShader(null);
        f.setColor(p[2]);
        Path path = new Path();
        switch (i * 5 % 8) {
            case 0:                                                              // sun over the hills
                c.drawCircle(50, 46, 24, f);
                path.moveTo(0, 72); path.quadTo(25, 58, 50, 72); path.quadTo(75, 86, 100, 72); path.lineTo(100, 100); path.lineTo(0, 100); path.close();
                c.drawPath(path, f);
                break;
            case 1:
                f.setStyle(Paint.Style.STROKE); f.setStrokeWidth(5);
                for (int r = 20; r < 130; r += 16) c.drawCircle(100, 100, r, f);
                break;
            case 2:                                                              // sound
                int[] hs = {20, 44, 30, 66, 52, 74, 34, 18};
                for (int j = 0; j < hs.length; j++) c.drawRoundRect(new RectF(10 + j * 10.5f, 50 - hs[j] / 2f, 17 + j * 10.5f, 50 + hs[j] / 2f), 3.5f, 3.5f, f);
                break;
            case 3:
                path.moveTo(0, 100); path.lineTo(34, 40); path.lineTo(56, 72); path.lineTo(72, 48); path.lineTo(100, 100); path.close();
                c.drawPath(path, f);
                f.setColor(0xFFFFFFFF);
                c.drawCircle(74, 24, 9, f);
                break;
            case 4:                                                              // record
                c.drawCircle(50, 50, 36, f);
                f.setColor(p[0]); c.drawCircle(50, 50, 12, f);
                f.setColor(0xFF111111); c.drawCircle(50, 50, 3, f);
                break;
            case 5:
                path.lineTo(100, 0); path.lineTo(0, 100); path.close();
                c.drawPath(path, f);
                f.setColor(p[0]); c.drawCircle(64, 64, 17, f);
                break;
            case 6:
                f.setStyle(Paint.Style.STROKE); f.setStrokeWidth(4);
                for (int y = 18; y < 100; y += 13) { path.moveTo(-5, y); path.quadTo(22, y - 18, 50, y); path.quadTo(78, y + 18, 105, y); }
                c.drawPath(path, f);
                break;
            default:
                c.drawRect(22, 22, 62, 62, f);
                f.setColor(0xD9FFFFFF); c.drawCircle(62, 62, 22, f);
        }
        Bitmap out = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);      // the same with round corners
        Paint r = new Paint(Paint.ANTI_ALIAS_FLAG);
        r.setShader(new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(out).drawRoundRect(new RectF(0, 0, SIDE, SIDE), 18, 18, r);
        return out;
    }
}
