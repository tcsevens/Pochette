package app.pochette.tv.ui;

import app.pochette.tv.core.Prefs;
import app.pochette.tv.core.T;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

/**
 * New Year's Eve, every December 31, on top of every screen (unless turned off in Settings):
 * 23:00 a reminder, then a small countdown; 23:50 a second reminder; 23:59 a full-screen countdown, big numbers for
 * the last ten seconds; midnight "Happy New Year" with fireworks for two minutes. Silent: the music goes on.
 * Draws nothing the rest of the year, and never takes the remote's keys.
 */
public final class NewYearView extends View {

    private static final long HOUR = 3600000L, MIN = 60000L, PARTY = 2 * MIN;

    private final Prefs prefs;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final RectF rf = new RectF();
    private final Random rnd = new Random();
    private final List<float[]> sparks = new ArrayList<float[]>();   // x, y, vx, vy, born, life, colour index (a float cannot hold a colour)
    private long lastBurst, lastFrame;

    public NewYearView(Context c, Prefs prefs) {
        super(c);
        this.prefs = prefs;
        setFocusable(false);
        setClickable(false);
        setWillNotDraw(false);
    }

    private static long now() { return System.currentTimeMillis(); }

    /** Milliseconds to the coming (positive) or past (negative) New Year's midnight, or Long.MIN_VALUE outside Dec 31 / Jan 1. */
    private static long toMidnight(long now, int[] year) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int m = c.get(Calendar.MONTH), d = c.get(Calendar.DAY_OF_MONTH), y = c.get(Calendar.YEAR);
        Calendar t = Calendar.getInstance();
        t.clear();
        if (m == Calendar.DECEMBER && d == 31) t.set(y + 1, Calendar.JANUARY, 1, 0, 0, 0);
        else if (m == Calendar.JANUARY && d == 1) t.set(y, Calendar.JANUARY, 1, 0, 0, 0);
        else return Long.MIN_VALUE;
        year[0] = t.get(Calendar.YEAR);
        return t.getTimeInMillis() - now;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() { invalidate(); }
    };

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); invalidate(); }
    @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        removeCallbacks(tick);
        int[] yr = new int[1];
        long left = prefs.newYear() ? toMidnight(now(), yr) : Long.MIN_VALUE;
        if (left == Long.MIN_VALUE || left > HOUR || left < -PARTY) {
            sparks.clear();
            // nothing to show: look again later, but wake exactly at 23:00 (the reminder only lasts 10 s)
            long wait = left != Long.MIN_VALUE && left > HOUR ? Math.min(15000, left - HOUR + 20) : 15000;
            postDelayed(tick, Math.max(20, wait));
            return;
        }
        int year = yr[0];
        float W = getWidth(), H = getHeight(), s = H / 720f;
        if (left > MIN) {
            long sinceHour = HOUR - left, since50 = 10 * MIN - left;
            boolean banner = (sinceHour >= 0 && sinceHour < 10000) || (since50 >= 0 && since50 < 10000);
            // the banner speaks for itself: the small countdown takes over when it is gone (at 59:50 and 9:50)
            if (!banner) drawChip(c, W, s, left, year);
            if (sinceHour >= 0 && sinceHour < 10000) drawBanner(c, W, s, sinceHour, T.t("1 heure avant minuit !"));
            if (since50 >= 0 && since50 < 10000) drawBanner(c, W, s, since50, T.t("10 minutes avant minuit !"));
            if (banner) postInvalidateOnAnimation();
            else postDelayed(tick, 1000 - (left % 1000) + 5);       // the chip changes once a second
            return;
        }
        if (left > 0) {
            drawFinalMinute(c, W, H, s, left, year);
            postInvalidateOnAnimation();
            return;
        }
        drawParty(c, W, H, s, -left, year);
        postInvalidateOnAnimation();
    }

    /** The small "New Year in 42:13" pill at the top, larger and golden in the last ten minutes. */
    private void drawChip(Canvas c, float W, float s, long left, int year) {
        boolean last10 = left <= 10 * MIN;
        long secs = (left + 999) / 1000;
        String t = T.t("Nouvel An dans") + "  " + String.format(java.util.Locale.ROOT, "%d:%02d", secs / 60, secs % 60);
        tp.setTypeface(bold);
        tp.setTextSize((last10 ? 22f : 16f) * s);
        tp.setTextAlign(Paint.Align.CENTER);
        float tw = tp.measureText(t), ph = (last10 ? 46f : 36f) * s, top = 22f * s;
        rf.set(W / 2f - tw / 2f - 34f * s, top, W / 2f + tw / 2f + 34f * s, top + ph);
        fill.setShader(null);
        fill.setColor(last10 ? 0xE6302008 : 0xB3000000);
        c.drawRoundRect(rf, ph / 2f, ph / 2f, fill);
        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);           // a thin golden edge, and a sparkle on each side
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(1.5f * s);
        border.setColor(last10 ? 0xFFFFC65C : 0x80FFD36B);
        c.drawRoundRect(rf, ph / 2f, ph / 2f, border);
        float tw1 = 0.7f + 0.3f * (float) Math.sin(android.os.SystemClock.uptimeMillis() / 400.0);
        star(c, rf.left + 13f * s, rf.centerY(), (last10 ? 8f : 6f) * s * tw1, 1f, 0xFFFFE29A);
        star(c, rf.right - 13f * s, rf.centerY(), (last10 ? 8f : 6f) * s * (1.7f - tw1), 1f, 0xFFFFE29A);
        tp.setColor(last10 ? 0xFFFFD36B : 0xE6FFFFFF);
        c.drawText(t, W / 2f, rf.centerY() + tp.getTextSize() * 0.36f, tp);
    }

    private final List<float[]> confetti = new ArrayList<float[]>();  // x, y, vx, vy, angle, spin, colour index, w, h
    private long confettiFor = -1, lastConfetti;

    /**
     * A party reminder for ten seconds: a night-purple banner with a golden glowing border, a light sweeping across it,
     * twinkling stars on each side, and a burst of confetti when it pops in (with a little bounce).
     */
    private void drawBanner(Canvas c, float W, float s, long since, String text) {
        float a = Math.min(1f, Math.min(since / 400f, (10000 - since) / 700f));
        float pop = since < 500 ? overshoot(since / 500f) : 1f;
        tp.setTypeface(bold);
        tp.setTextSize(32f * s);
        tp.setTextAlign(Paint.Align.CENTER);
        float tw = tp.measureText(text), ph = 92f * s, bw = tw + 150f * s, cx = W / 2f, cy = 140f * s;
        long t = android.os.SystemClock.uptimeMillis();

        // confetti: one burst per banner, then they fall over it
        long key = t - since;
        if (Math.abs(key - confettiFor) > 2000) { confettiFor = key; confetti.clear(); burstConfetti(cx, cy, bw, s, t); }
        float dt = lastConfetti == 0 ? 0.016f : Math.min(0.05f, (t - lastConfetti) / 1000f);
        lastConfetti = t;

        c.save();
        c.scale(pop, pop, cx, cy);
        rf.set(cx - bw / 2f, cy - ph / 2f, cx + bw / 2f, cy + ph / 2f);
        // glow, then the banner itself
        fill.setShader(null);
        fill.setColor(((int) (a * 0x55) << 24) | 0xFFB347);
        fill.setShadowLayer(34f * s, 0, 0, ((int) (a * 0xCC) << 24) | 0xFF9D2E);
        c.drawRoundRect(rf, ph / 2f, ph / 2f, fill);
        fill.clearShadowLayer();
        fill.setShader(new android.graphics.LinearGradient(rf.left, rf.top, rf.right, rf.bottom,
                new int[]{0xFF2A0F4A, 0xFF6A1B6E, 0xFF1A0B2E}, null, android.graphics.Shader.TileMode.CLAMP));
        fill.setAlpha((int) (a * 245));
        c.drawRoundRect(rf, ph / 2f, ph / 2f, fill);
        // a light sweeping across, every 2.5 s
        float sweep = ((t % 2500) / 2500f) * (bw + 300f * s) - 150f * s + rf.left;
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(rf, ph / 2f, ph / 2f, android.graphics.Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        fill.setShader(new android.graphics.LinearGradient(sweep - 90f * s, 0, sweep + 90f * s, 0,
                new int[]{0x00FFFFFF, 0x40FFF3C4, 0x00FFFFFF}, null, android.graphics.Shader.TileMode.CLAMP));
        fill.setAlpha((int) (a * 255));
        c.drawRect(rf, fill);
        c.restore();
        // golden border
        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(3.5f * s);
        border.setShader(new android.graphics.LinearGradient(rf.left, 0, rf.right, 0,
                new int[]{0xFFFFE29A, 0xFFFFB347, 0xFFFFF0C2, 0xFFFFB347}, null, android.graphics.Shader.TileMode.CLAMP));
        border.setAlpha((int) (a * 255));
        c.drawRoundRect(rf, ph / 2f, ph / 2f, border);
        // twinkling stars on each side
        for (int k = 0; k < 2; k++) {
            float sx = k == 0 ? rf.left + 46f * s : rf.right - 46f * s;
            float tw1 = 0.6f + 0.4f * (float) Math.sin(t / 180.0 + k * 2), tw2 = 0.6f + 0.4f * (float) Math.sin(t / 230.0 + k * 3 + 1);
            star(c, sx, cy - 6f * s, 15f * s * tw1, a, 0xFFFFE29A);
            star(c, sx + (k == 0 ? 20f : -20f) * s, cy + 16f * s, 8f * s * tw2, a, 0xFFFFFFFF);
        }
        // the text, golden with a warm glow
        fill.setShader(null);
        tp.setShader(new android.graphics.LinearGradient(0, cy - 20f * s, 0, cy + 14f * s,
                new int[]{0xFFFFF4CF, 0xFFFFC65C}, null, android.graphics.Shader.TileMode.CLAMP));
        tp.setAlpha((int) (a * 255));
        tp.setShadowLayer(14f * s, 0, 0, ((int) (a * 0x99) << 24) | 0xFF8A00);
        c.drawText(text, cx, cy + tp.getTextSize() * 0.36f, tp);
        tp.clearShadowLayer();
        tp.setShader(null);
        c.restore();

        // confetti on top
        for (int i = confetti.size() - 1; i >= 0; i--) {
            float[] p = confetti.get(i);
            p[3] += 260f * s * dt;                 // gravity
            p[2] *= (1 - 0.8f * dt);
            p[0] += p[2] * dt + (float) Math.sin(t / 300.0 + i) * 12f * s * dt;
            p[1] += p[3] * dt;
            p[4] += p[5] * dt;
            if (p[1] > getHeight() + 20f * s) { confetti.remove(i); continue; }
            c.save();
            c.rotate(p[4], p[0], p[1]);
            fill.setColor(((int) (a * 255) << 24) | (CONFETTI[(int) p[6]] & 0xFFFFFF));
            float squash = Math.abs((float) Math.cos(Math.toRadians(p[4] * 2)));   // pieces turning on themselves
            c.drawRect(p[0] - p[7] / 2f, p[1] - p[8] * squash / 2f, p[0] + p[7] / 2f, p[1] + p[8] * squash / 2f, fill);
            c.restore();
        }
    }

    private static final int[] CONFETTI = {0xFFFFD36B, 0xFFFF5E8A, 0xFF5EC8FF, 0xFFB98BFF, 0xFF7BFFA0, 0xFFFFFFFF};

    private void burstConfetti(float cx, float cy, float bw, float s, long t) {
        for (int i = 0; i < 90; i++) {
            float x = cx + (rnd.nextFloat() - 0.5f) * bw;
            double ang = -Math.PI / 2 + (rnd.nextDouble() - 0.5) * 2.2;
            float v = (220f + 260f * rnd.nextFloat()) * s;
            confetti.add(new float[]{x, cy, (float) Math.cos(ang) * v, (float) Math.sin(ang) * v,
                    rnd.nextFloat() * 360f, (rnd.nextFloat() - 0.5f) * 720f, rnd.nextInt(CONFETTI.length),
                    (6f + 5f * rnd.nextFloat()) * s, (10f + 8f * rnd.nextFloat()) * s});
        }
    }

    /** 0..1 with a little bounce past 1 at the end. */
    private static float overshoot(float x) {
        x = Math.max(0f, Math.min(1f, x)) - 1f;
        return x * x * (2.7f * x + 1.7f) + 1f;
    }

    /** A four-pointed sparkle. */
    private void star(Canvas c, float x, float y, float r, float a, int col) {
        android.graphics.Path p = new android.graphics.Path();
        float k = r * 0.28f;
        p.moveTo(x, y - r); p.quadTo(x + k * 0.3f, y - k * 0.3f, x + r, y);
        p.quadTo(x + k * 0.3f, y + k * 0.3f, x, y + r); p.quadTo(x - k * 0.3f, y + k * 0.3f, x - r, y);
        p.quadTo(x - k * 0.3f, y - k * 0.3f, x, y - r); p.close();
        fill.setShader(null);
        fill.setColor(((int) (a * 255) << 24) | (col & 0xFFFFFF));
        c.drawPath(p, fill);
    }

    /** The last minute's numbers and their colours: violet at one minute, warming up to the festive gold of the last ten. */
    private static final int[] MILESTONES = {60, 50, 40, 30, 20, 15};
    private static final int[] MILESTONE_COLORS = {0xFF9B7BFF, 0xFFD46BFF, 0xFFFF5EA8, 0xFFFF6B5E, 0xFFFF9D2E, 0xFFFFC23D};
    private static final int GOLD = 0xFFFFD84D;

    private Typeface festive() { return Fonts.festive(getContext()); }

    /**
     * 23:59: the numbers 1:00, 50, 40, 30, 20 and 15 pop in over the screen as it is, each in its colour;
     * at 10 the screen darkens and every second from 10 to 1 comes big and golden.
     */
    private void drawFinalMinute(Canvas c, float W, float H, float s, long left, int year) {
        int secs = (int) ((left + 999) / 1000);
        String num = null;
        int col = GOLD;
        float size, a, k;
        if (secs <= 10) {
            float veil = Math.min(1f, (10000 - left) / 600f);         // darkens within 0.6 s when 10 comes
            fill.setShader(null);
            fill.setColor(((int) (veil * 0xC8) << 24) | 0x07040C);
            c.drawRect(0, 0, W, H, fill);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(light);
            tp.setTextSize(30f * s);
            tp.setColor(((int) (veil * 0xCC) << 24) | 0xFFFFFF);
            c.drawText(T.t("Nouvel An dans"), W / 2f, H * 0.2f, tp);
            tp.setTypeface(festive());
            tp.setColor(((int) (veil * 0x99) << 24) | 0xFFD36B);
            c.drawText(String.valueOf(year), W / 2f, H * 0.92f, tp);
            float inSec = 1f - (left % 1000) / 1000f;                 // 0 -> 1 during each second
            num = String.valueOf(secs);
            k = overshoot(Math.min(1f, inSec / 0.35f));                // each number lands with a bounce
            a = Math.min(1f, (1f - inSec) / 0.15f + 0.25f);          // and fades just before the next
            size = 320f * s;
        } else {
            k = 1f; a = 0f; size = 230f * s;
            for (int m = 0; m < MILESTONES.length; m++) {
                long shown = MILESTONES[m] * 1000L - left;             // ms since this number was reached
                if (shown >= 0 && shown < 4000) {
                    num = MILESTONES[m] == 60 ? "1:00" : String.valueOf(MILESTONES[m]);
                    col = MILESTONE_COLORS[m];
                    k = overshoot(Math.min(1f, shown / 450f));
                    a = Math.min(1f, Math.min(shown / 200f, (4000 - shown) / 600f));
                    break;
                }
            }
        }
        if (num == null || a <= 0f) return;
        a = Math.max(0f, Math.min(1f, a));
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(festive());
        tp.setTextSize(size * k);
        float y = H * 0.53f + tp.getTextSize() * 0.34f;
        if (secs > 10) {
            // no veil: a dark halo keeps the number readable over the cover and the lyrics
            tp.setColor(((int) (a * 0x99) << 24));
            tp.setShadowLayer(30f * s, 0, 0, ((int) (a * 0xCC) << 24));
            c.drawText(num, W / 2f, y, tp);
        }
        tp.setColor(((int) (a * 255) << 24) | (col & 0xFFFFFF));
        tp.setShadowLayer(46f * s, 0, 0, ((int) (a * 0xBB) << 24) | (col & 0xFFFFFF));
        c.drawText(num, W / 2f, y, tp);
        tp.clearShadowLayer();
    }

    /** Midnight: "Happy New Year" and fireworks for two minutes, fading out at the end. */
    private void drawParty(Canvas c, float W, float H, float s, long since, int year) {
        float out = Math.min(1f, (PARTY - since) / 8000f);       // the last 8 s fade out
        fill.setShader(null);
        fill.setColor(((int) (out * 0xB4) << 24) | 0x07040C);
        c.drawRect(0, 0, W, H, fill);
        long t = android.os.SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (t - lastFrame) / 1000f);
        lastFrame = t;
        if (since < PARTY - 6000 && t - lastBurst > 350 + rnd.nextInt(500)) { burst(W, H, s, t); lastBurst = t; }
        for (int i = sparks.size() - 1; i >= 0; i--) {
            float[] p = sparks.get(i);
            float age = (t - p[4]) / 1000f;
            if (age > p[5]) { sparks.remove(i); continue; }
            p[2] *= (1 - 0.9f * dt);                                  // air slows the sparks
            p[3] = p[3] * (1 - 0.9f * dt) + 140f * s * dt;            // and gravity pulls them down
            p[0] += p[2] * dt;
            p[1] += p[3] * dt;
            float life = 1f - age / p[5];
            fill.setColor(((int) (life * out * 255) << 24) | (COLORS[(int) p[6]] & 0xFFFFFF));
            c.drawCircle(p[0], p[1], (1.5f + 2f * life) * s, fill);
        }
        float pop = Math.min(1f, since / 600f);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(festive());
        tp.setTextSize(104f * s * (0.7f + 0.3f * pop));
        tp.setColor(((int) (out * pop * 255) << 24) | 0xFFD36B);
        tp.setShadowLayer(36f * s, 0, 0, ((int) (out * 0xAA) << 24) | 0xFF9D2E);
        c.drawText(T.t("Bonne année {Y} !").replace("{Y}", String.valueOf(year)), W / 2f, H * 0.55f, tp);
        tp.clearShadowLayer();
    }

    private static final int[] COLORS = {0xFFFFD36B, 0xFFFF6B6B, 0xFF6BD5FF, 0xFFB98BFF, 0xFF7BFFA0, 0xFFFFFFFF, 0xFFFF9D2E};

    private void burst(float W, float H, float s, long t) {
        float x = W * (0.12f + 0.76f * rnd.nextFloat()), y = H * (0.12f + 0.38f * rnd.nextFloat());
        int col = rnd.nextInt(COLORS.length), col2 = rnd.nextInt(COLORS.length);
        int n = 60 + rnd.nextInt(40);
        for (int i = 0; i < n && sparks.size() < 1500; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            float v = (140f + 160f * rnd.nextFloat()) * s;
            sparks.add(new float[]{x, y, (float) Math.cos(a) * v, (float) Math.sin(a) * v, t, 1.3f + 0.9f * rnd.nextFloat(), i % 3 == 0 ? col2 : col});
        }
    }
}
