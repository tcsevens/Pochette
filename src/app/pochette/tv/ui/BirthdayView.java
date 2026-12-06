package app.pochette.tv.ui;

import app.pochette.tv.core.T;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * "Happy birthday Léa!" when a birthday ambiance is launched: the first name big in the festive face, the age,
 * balloons rising and confetti falling, until Back is pressed. The words float gently, so nothing stays still
 * on an OLED screen. Never takes the remote otherwise.
 */
public final class BirthdayView extends View {
    private static final int[] COLORS = {0xFFFFD36B, 0xFFFF5E8A, 0xFF5EC8FF, 0xFFB98BFF, 0xFF7BFFA0, 0xFFFF9D2E};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random();
    private final List<float[]> confetti = new ArrayList<float[]>();   // x, y, vx, vy, angle, spin, colour index, w, h
    private final List<float[]> balloons = new ArrayList<float[]>();   // x, y, speed, sway phase, colour index, radius
    private Typeface festive;
    private String name = "";
    private int age;
    private long startedAt, lastFrame, lastConfetti, lastBalloon;

    public BirthdayView(Context c) {
        super(c);
        setFocusable(false);
        setClickable(false);
        setVisibility(GONE);
        line.setStyle(Paint.Style.STROKE);
    }

    /** Starts the celebration. */
    public void show(String name, int age, Typeface festive) {
        this.name = name == null ? "" : name;
        this.age = age;
        this.festive = festive;
        confetti.clear();
        balloons.clear();
        startedAt = SystemClock.uptimeMillis();
        lastFrame = 0;
        setVisibility(VISIBLE);
        invalidate();
    }

    public boolean showing() { return getVisibility() == VISIBLE; }

    public void hide() { setVisibility(GONE); confetti.clear(); balloons.clear(); }

    @Override protected void onDraw(Canvas c) {
        long t = SystemClock.uptimeMillis(), since = t - startedAt;
        float W = getWidth(), H = getHeight(), s = H / 720f;
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (t - lastFrame) / 1000f);
        lastFrame = t;
        float a = Math.min(1f, since / 500f);

        fill.setShader(null);
        fill.setColor(((int) (a * 0x8C) << 24) | 0x12061F);
        c.drawRect(0, 0, W, H, fill);

        // balloons rise from the bottom, swaying
        if (t - lastBalloon > 700 + rnd.nextInt(900) && balloons.size() < 14) {
            lastBalloon = t;
            balloons.add(new float[]{W * (0.05f + 0.9f * rnd.nextFloat()), H + 60f * s, (55f + 45f * rnd.nextFloat()) * s,
                    rnd.nextFloat() * 6.28f, rnd.nextInt(COLORS.length), (26f + 14f * rnd.nextFloat()) * s});
        }
        for (int i = balloons.size() - 1; i >= 0; i--) {
            float[] b = balloons.get(i);
            b[1] -= b[2] * dt;
            float x = b[0] + (float) Math.sin(t / 900.0 + b[3]) * 18f * s, y = b[1], r = b[5];
            if (y < -r * 4) { balloons.remove(i); continue; }
            int col = COLORS[(int) b[4]];
            line.setStrokeWidth(1.5f * s);
            line.setColor(((int) (a * 0xB0) << 24) | 0xFFFFFF);
            Path str = new Path();
            str.moveTo(x, y + r * 1.15f);
            str.quadTo(x + 10f * s, y + r * 2f, x - 4f * s, y + r * 3.2f);
            c.drawPath(str, line);
            fill.setColor(((int) (a * 235) << 24) | (col & 0xFFFFFF));
            c.drawOval(x - r * 0.85f, y - r, x + r * 0.85f, y + r * 1.1f, fill);
            Path knot = new Path();
            knot.moveTo(x - 5f * s, y + r * 1.22f); knot.lineTo(x + 5f * s, y + r * 1.22f); knot.lineTo(x, y + r * 1.05f); knot.close();
            c.drawPath(knot, fill);
            fill.setColor(((int) (a * 0x66) << 24) | 0xFFFFFF);                // shine
            c.drawOval(x - r * 0.5f, y - r * 0.7f, x - r * 0.15f, y - r * 0.2f, fill);
        }

        // confetti: a burst at the start, then a light rain
        if (since < 400 && confetti.isEmpty()) for (int i = 0; i < 160; i++) addConfetti(W * rnd.nextFloat(), H * 0.45f, s, true);
        if (t - lastConfetti > 60) { lastConfetti = t; addConfetti(W * rnd.nextFloat(), -20f * s, s, false); }
        for (int i = confetti.size() - 1; i >= 0; i--) {
            float[] p = confetti.get(i);
            p[3] += 260f * s * dt;
            p[3] = Math.min(p[3], 160f * s);                              // paper falls slowly
            p[2] *= (1 - 0.8f * dt);
            p[0] += p[2] * dt + (float) Math.sin(t / 300.0 + i) * 14f * s * dt;
            p[1] += p[3] * dt;
            p[4] += p[5] * dt;
            if (p[1] > H + 20f * s) { confetti.remove(i); continue; }
            c.save();
            c.rotate(p[4], p[0], p[1]);
            fill.setColor(((int) (a * 255) << 24) | (COLORS[(int) p[6]] & 0xFFFFFF));
            float squash = Math.abs((float) Math.cos(Math.toRadians(p[4] * 2)));
            c.drawRect(p[0] - p[7] / 2f, p[1] - p[8] * squash / 2f, p[0] + p[7] / 2f, p[1] + p[8] * squash / 2f, fill);
            c.restore();
        }

        // the words
        float pop = overshoot(Math.min(1f, since / 700f));
        // the words float slowly up and down and side to side (never still for hours on an OLED screen)
        c.save();
        c.translate((float) Math.sin(t / 7000.0) * 14f * s, (float) Math.sin(t / 2600.0) * 8f * s);
        Typeface face = festive != null ? festive : Typeface.create("sans-serif", Typeface.BOLD);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(face);
        tp.setTextSize(54f * s * pop);
        tp.setColor(((int) (a * 255) << 24) | 0xFFF4CF);
        tp.setShadowLayer(18f * s, 0, 0, ((int) (a * 0xAA) << 24) | 0xFF8A00);
        c.drawText(T.t("Joyeux anniversaire"), W / 2f, H * 0.36f, tp);
        String big = name.length() > 0 ? name + " !" : "!";
        tp.setTextSize(fit(big, 150f * s, W * 0.86f) * pop);
        tp.setColor(((int) (a * 255) << 24) | 0xFFD84D);
        tp.setShadowLayer(40f * s, 0, 0, ((int) (a * 0xBB) << 24) | 0xFF9D2E);
        c.drawText(big, W / 2f, H * 0.6f, tp);
        if (age > 0) {
            float ap = overshoot(Math.min(1f, Math.max(0f, (since - 900) / 600f)));
            tp.setTextSize(64f * s * ap);
            tp.setColor(((int) (a * ap * 255) << 24) | 0xFFFFFF);
            tp.setShadowLayer(20f * s, 0, 0, ((int) (a * 0x99) << 24) | 0xFF5E8A);
            c.drawText(age + " " + T.t("ans") + " !", W / 2f, H * 0.78f, tp);
        }
        tp.clearShadowLayer();
        c.restore();
        postInvalidateOnAnimation();
    }

    /** The largest size up to {@code max} at which the text fits {@code width}. */
    private float fit(String text, float max, float width) {
        tp.setTextSize(max);
        float w = tp.measureText(text);
        return w <= width ? max : max * width / w;
    }

    private void addConfetti(float x, float y, float s, boolean burst) {
        double ang = burst ? -Math.PI / 2 + (rnd.nextDouble() - 0.5) * 2.6 : Math.PI / 2;
        float v = (burst ? 260f + 300f * rnd.nextFloat() : 40f + 40f * rnd.nextFloat()) * s;
        confetti.add(new float[]{x, y, (float) Math.cos(ang) * v, (float) Math.sin(ang) * v, rnd.nextFloat() * 360f,
                (rnd.nextFloat() - 0.5f) * 720f, rnd.nextInt(COLORS.length), (6f + 5f * rnd.nextFloat()) * s, (10f + 8f * rnd.nextFloat()) * s});
    }

    private static float overshoot(float x) {
        x = Math.max(0f, Math.min(1f, x)) - 1f;
        return x * x * (2.7f * x + 1.7f) + 1f;
    }
}
