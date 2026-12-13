package app.pochette.tv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import app.pochette.tv.core.T;

/**
 * Remote mode marks, over the music screen: the ring that fills while OK is held, the small badge that says
 * the mode is on (word first, then the icon alone), and the volume of all the rooms that play.
 * Flat shapes and text only; the badge drifts a few pixels against burn-in.
 */
public class RemoteView extends View {

    private static final int GOLD = 0xFFE8C468, INK = 0xFFF4EDE0, DIM = 0x99F4EDE0;
    private static final long WORD_MS = 5000, VOL_MS = 2200;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private float ring = -1;          // 0..1 while OK is held, -1 otherwise
    private boolean on, badge = true;
    private long onAt, volUntil;
    private int vol = -1;
    private String volNames = "";

    public RemoteView(Context c) {
        super(c);
        setWillNotDraw(false);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    /** True while the menu or its bottom bar is up: the badge steps aside (it sits where the bar's « i » is). */
    public interface Cover { boolean covered(); }
    private Cover cover;
    public void setCover(Cover c) { cover = c; }

    /** Progress of the held OK (0..1), or -1 to hide the ring. */
    public void ring(float p) { ring = p; ringLabel = null; invalidate(); }
    /** Same ring with its own words (the shared queue's code uses it). */
    public void ring(float p, String label) { ring = p; ringLabel = label; invalidate(); }
    private String ringLabel;

    /** Mode on or off; showBadge = the small mark of the settings. */
    public void setOn(boolean v, boolean showBadge) {
        on = v;
        badge = showBadge;
        onAt = SystemClock.uptimeMillis();
        if (!v) volUntil = 0;
        invalidate();
    }

    /** Volume of the rooms that play the music, with their names; v < 0 = unknown. */
    public void showVolume(int v, String names) {
        vol = v;
        volNames = names == null ? "" : names;
        volUntil = SystemClock.uptimeMillis() + VOL_MS;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), s = Math.min(W / 1920f, H / 1080f);
        long now = SystemClock.uptimeMillis();
        boolean again = false;
        if (ring >= 0) drawRing(c, W / 2f, H / 2f, s);
        if (on && badge) {
            if (cover != null && cover.covered()) again = true;          // checked again until the bar goes away
            else again |= drawBadge(c, H, s, now);
        }
        if (on && now < volUntil) { drawVolume(c, W, H, s); again = true; }
        if (again) postInvalidateDelayed(200);
    }

    private void drawRing(Canvas c, float cx, float cy, float s) {
        float r = 92 * s;
        fill.setColor(0x99000000);
        c.drawCircle(cx, cy, r + 14 * s, fill);
        line.setStrokeWidth(10 * s);
        line.setColor(0x33FFFFFF);
        c.drawCircle(cx, cy, r, line);
        line.setColor(GOLD);
        rf.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(rf, -90, 360 * Math.min(1, ring), false, line);
        icon(c, cx, cy, 58 * s, GOLD, s);
        text(c, ringLabel != null ? ringLabel : on ? T.t("Désactiver le mode télécommande") : T.t("Mode télécommande"), cx, cy + r + 62 * s, 30 * s, INK, medium, Paint.Align.CENTER);
    }

    /** Bottom left; the word goes after a few seconds. Returns true while it still changes. */
    private boolean drawBadge(Canvas c, float H, float s, long now) {
        long since = now - onAt;
        boolean word = since < WORD_MS;
        double t = System.currentTimeMillis() / 1000.0;
        float dx = (float) (Math.sin(t / 37.0) * 8 * s), dy = (float) (Math.cos(t / 53.0) * 6 * s);   // burn-in drift
        float x = 44 * s + dx, h = 46 * s, y = H - 44 * s - h + dy;       // bottom left (hidden while the menu bar covers this corner)
        tp.setTypeface(medium); tp.setTextSize(22 * s);
        String label = T.t("Télécommande");
        float w = h + (word ? tp.measureText(label) + 16 * s : 0);
        rf.set(x, y, x + w, y + h);
        fill.setColor(0x73000000);
        c.drawRoundRect(rf, h / 2f, h / 2f, fill);
        line.setStrokeWidth(1.5f * s);
        line.setColor(0x80E8C468);
        c.drawRoundRect(rf, h / 2f, h / 2f, line);
        icon(c, x + h / 2f, y + h / 2f, 24 * s, GOLD, s);
        if (word) text(c, label, x + h + 2 * s, y + h / 2f + 8 * s, 22 * s, GOLD, medium, Paint.Align.LEFT);
        return true;
    }

    private void drawVolume(Canvas c, float W, float H, float s) {
        float w = 560 * s, h = (volNames.length() > 0 ? 118 : 92) * s, x = (W - w) / 2f, y = H - 70 * s - h;
        rf.set(x, y, x + w, y + h);
        fill.setColor(0xB3000000);
        c.drawRoundRect(rf, 18 * s, 18 * s, fill);
        float px = x + 28 * s, ty = y + 42 * s;
        text(c, T.t("Volume"), px, ty, 26 * s, INK, medium, Paint.Align.LEFT);
        text(c, vol < 0 ? T.t("…") : String.valueOf(vol), x + w - 28 * s, ty, 26 * s, vol < 0 ? DIM : GOLD, medium, Paint.Align.RIGHT);
        float by = y + 62 * s, bw = w - 56 * s;
        rf.set(px, by, px + bw, by + 10 * s);
        fill.setColor(0x33FFFFFF);
        c.drawRoundRect(rf, 5 * s, 5 * s, fill);
        if (vol > 0) {
            rf.set(px, by, px + bw * Math.min(100, vol) / 100f, by + 10 * s);
            fill.setColor(GOLD);
            c.drawRoundRect(rf, 5 * s, 5 * s, fill);
        }
        if (volNames.length() > 0) text(c, ellipsize(volNames, bw, 20 * s), px, y + h - 20 * s, 20 * s, DIM, regular, Paint.Align.LEFT);
    }

    /** The volume of a game, top centre while ▲ ▼ change it (s = scale of the caller's 1080p or 720p layout). */
    private static final Paint GP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF GR = new RectF();
    private static final Typeface GT = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    public static void drawGameVolume(Canvas c, float W, float s, int vol) {
        Paint p = GP;
        p.setTextAlign(Paint.Align.LEFT);
        float w = 420 * s, h = 64 * s, x = (W - w) / 2f, y = 28 * s;
        p.setColor(0xB3000000);
        GR.set(x, y, x + w, y + h);
        c.drawRoundRect(GR, h / 2f, h / 2f, p);
        p.setColor(INK);
        p.setTextSize(22 * s);
        p.setTypeface(GT);
        c.drawText(T.t("Volume"), x + 26 * s, y + h / 2f + 8 * s, p);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setColor(GOLD);
        c.drawText(vol < 0 ? "…" : String.valueOf(vol), x + w - 26 * s, y + h / 2f + 8 * s, p);
        float bx = x + 130 * s, bw = w - 210 * s, by = y + h / 2f - 4 * s;
        p.setColor(0x33FFFFFF);
        GR.set(bx, by, bx + bw, by + 8 * s);
        c.drawRoundRect(GR, 4 * s, 4 * s, p);
        if (vol > 0) { p.setColor(GOLD); GR.set(bx, by, bx + bw * Math.min(100, vol) / 100f, by + 8 * s); c.drawRoundRect(GR, 4 * s, 4 * s, p); }
    }

    /** A small remote: rounded body, the round OK pad, two buttons. */
    private void icon(Canvas c, float cx, float cy, float size, int color, float s) {
        float bw = size * 0.52f, bh = size;
        line.setColor(color);
        line.setStrokeWidth(Math.max(1.5f, size * 0.09f));
        rf.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f);
        c.drawRoundRect(rf, bw * 0.35f, bw * 0.35f, line);
        c.drawCircle(cx, cy - bh * 0.18f, bw * 0.22f, line);
        fill.setColor(color);
        c.drawCircle(cx, cy + bh * 0.16f, size * 0.05f, fill);
        c.drawCircle(cx, cy + bh * 0.32f, size * 0.05f, fill);
    }

    private void text(Canvas c, String t, float x, float y, float size, int color, Typeface tf, Paint.Align a) {
        tp.setTypeface(tf); tp.setTextSize(size); tp.setColor(color); tp.setTextAlign(a);
        c.drawText(t, x, y, tp);
    }

    private String ellipsize(String t, float maxW, float size) {
        tp.setTextSize(size);
        if (tp.measureText(t) <= maxW) return t;
        while (t.length() > 1 && tp.measureText(t + "…") > maxW) t = t.substring(0, t.length() - 1);
        return t + "…";
    }
}
