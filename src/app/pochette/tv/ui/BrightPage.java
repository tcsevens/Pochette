package app.pochette.tv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import app.pochette.tv.core.T;

/** The look of the guide for the screens where a phone helps: one bright colour, big words, a QR code on the right. In 1080-high units. */
final class BrightPage {
    static final int[] VIOLET = {0xFF3A0CA3, 0xFF7B1FE0, 0xFFE0287D}, PINK = {0xFF7A0F3C, 0xFFE0287D, 0xFFFF8A3D}, TEAL = {0xFF05445E, 0xFF0A7D8C, 0xFF14B8A6},
            BLUE = {0xFF16213E, 0xFF33418F, 0xFF5B7CFF}, ORANGE = {0xFF8A2A06, 0xFFF0641E, 0xFFFFB02E}, RED = {0xFF2B0A12, 0xFF7A1C22, 0xFFC0392B};
    static final int WHITE = 0xFFFFFFFF, SOFT = 0xDDFFFFFF, YELLOW = 0xFFFFE14D, DARK = 0xFF2A0845, GREEN = 0xFF0E9F5B, BAD = 0xFFC0182B;
    static final float LEFT = 110, QR = 600;

    final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD), medium = Typeface.create("sans-serif-medium", Typeface.NORMAL), regular = Typeface.create("sans-serif", Typeface.NORMAL);
    final ServiceLogos logos;
    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    float w;                                                        // width of the screen in the same units
    private int tagColour;

    BrightPage(Context c) {
        logos = new ServiceLogos(c);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Scales the canvas (the caller restores it) and paints the colour. */
    void begin(Canvas c, int W, int H, int[] colours) {
        float s = H / 1080f;
        w = W / s;
        tagColour = colours == ORANGE ? WHITE : YELLOW;              // yellow is lost on orange
        c.scale(s, s);
        fill.setColor(WHITE);
        fill.setShader(new LinearGradient(0, 0, w, 620, colours, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, 1080, fill);
        fill.setShader(null);
    }

    void box(Canvas c, float x, float y, float bw, float bh, float r, int col) {
        fill.setColor(col);
        rf.set(x, y, x + bw, y + bh);
        c.drawRoundRect(rf, r, r, fill);
    }
    void frame(Canvas c, float x, float y, float bw, float bh, float r, int col, float pen) {
        stroke.setColor(col); stroke.setStrokeWidth(pen);
        rf.set(x, y, x + bw, y + bh);
        c.drawRoundRect(rf, r, r, stroke);
    }
    void disc(Canvas c, float x, float y, float r, int col) { fill.setColor(col); c.drawCircle(x, y, r, fill); }
    void check(Canvas c, float x, float y, float r, int col) {
        stroke.setColor(col); stroke.setStrokeWidth(r * 0.28f);
        c.drawLine(x - r * 0.45f, y + r * 0.03f, x - r * 0.12f, y + r * 0.36f, stroke);
        c.drawLine(x - r * 0.12f, y + r * 0.36f, x + r * 0.48f, y - r * 0.32f, stroke);
    }

    private void pen(float size, Typeface tf, int col) { tp.setTextSize(size); tp.setTypeface(tf); tp.setColor(col); }
    float width(String t, float size, Typeface tf) { pen(size, tf, 0); return tp.measureText(t); }
    void text(Canvas c, String t, float x, float y, float size, Typeface tf, int col) { pen(size, tf, col); c.drawText(t, x, y, tp); }
    void end(Canvas c, String t, float right, float y, float size, Typeface tf, int col) { text(c, t, right - width(t, size, tf), y, size, tf, col); }
    String cut(String t, float size, Typeface tf, float bw) {
        if (width(t, size, tf) <= bw) return t;
        return t.substring(0, tp.breakText(t, true, bw - tp.measureText("…"), null)).trim() + "…";
    }
    /** Wrapped text from its top; returns where it ends. */
    float block(Canvas c, String t, float x, float y, float bw, float size, Typeface tf, int col) {
        pen(size, tf, col);
        StaticLayout l = new StaticLayout(t, tp, Math.round(bw), Layout.Alignment.ALIGN_NORMAL, tf == bold ? 1f : 1.12f, 0f, false);
        c.save();
        c.translate(x, y);
        l.draw(c);
        c.restore();
        return y + l.getHeight();
    }
    float note(Canvas c, String t, float y, float bw) { return block(c, t, LEFT, y, bw, 27, regular, 0xD0FFFFFF) + 18; }

    /** Small yellow line, then the title; returns where the text goes. */
    float head(Canvas c, String tag, String title, float bw) {
        tp.setLetterSpacing(0.1f);
        text(c, tag.toUpperCase(T.locale()), LEFT, 128, 27, bold, tagColour);
        tp.setLetterSpacing(0f);
        return block(c, title, LEFT - 3, 144, bw, 76, bold, WHITE) + 22;
    }

    /** A yellow number and what to do. */
    float step(Canvas c, int n, String t, float y, float bw) {
        disc(c, LEFT + 28, y + 28, 28, YELLOW);
        text(c, String.valueOf(n), LEFT + 28 - width(String.valueOf(n), 30, bold) / 2, y + 39, 30, bold, DARK);
        return Math.max(block(c, t, LEFT + 80, y + 5, bw - 80, 34, medium, WHITE), y + 56) + 26;
    }

    /** What is going on, in a pill: 0 waiting, 1 done, 2 something is wrong. */
    float status(Canvas c, String t, int kind, float y, float bw) {
        if (t.length() == 0) return y;
        pen(29, bold, 0);
        int tw = (int) Math.ceil(Math.min(bw - 116, tp.measureText(t) + 2));
        StaticLayout l = new StaticLayout(t, tp, tw, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
        float bh = l.getHeight() + 32;
        box(c, LEFT, y, tw + 112, bh, Math.min(bh / 2, 36), kind == 0 ? 0x40000000 : WHITE);
        float cx = LEFT + 42;
        if (kind == 0) disc(c, cx, y + bh / 2, 11, YELLOW);
        else {
            disc(c, cx, y + bh / 2, 19, kind == 1 ? GREEN : BAD);
            if (kind == 1) check(c, cx, y + bh / 2, 19, WHITE);
            else text(c, "!", cx - width("!", 28, bold) / 2, y + bh / 2 + 10, 28, bold, WHITE);
        }
        tp.setTextSize(29); tp.setTypeface(bold); tp.setColor(kind == 0 ? WHITE : kind == 1 ? DARK : BAD);
        c.save();
        c.translate(LEFT + 78, y + 16);
        l.draw(c);
        c.restore();
        return y + bh + 26;
    }

    /** Where the words stop when there is a QR code. */
    float beside() { return w - 100 - QR - 90 - LEFT; }

    /** The QR code on its white card, its address under it. */
    void qr(Canvas c, String url) {
        float x = w - 100 - QR, y = 150;
        box(c, x + 8, y + 14, QR, QR, 40, 0x33000000);
        box(c, x, y, QR, QR, 40, WHITE);
        QrDraw.draw(c, url, x + 22, y + 22, QR - 44, DARK, 0xFFE0287D);
        String a = url.replace("http://", "");
        text(c, a, x + QR / 2 - width(a, 25, regular) / 2, y + QR + 52, 25, regular, SOFT);
    }

    /** Ends at {@code right}; returns where it starts. */
    float button(Canvas c, float right, String t, boolean on) {
        float bw = width(t, 32, bold) + 88, x = right - bw, y = 944;
        if (on) box(c, x - 7, y - 7, bw + 14, 94, 47, YELLOW);
        box(c, x, y, bw, 80, 40, on ? WHITE : 0x33FFFFFF);
        text(c, t, x + 44, y + 51, 32, bold, on ? DARK : WHITE);
        return x;
    }
    void hint(Canvas c, String t) { text(c, t, LEFT, 1008, 26, regular, 0xB3FFFFFF); }
}
