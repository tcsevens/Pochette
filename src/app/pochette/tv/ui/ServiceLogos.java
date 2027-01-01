package app.pochette.tv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;

import app.pochette.tv.R;

import java.util.HashMap;
import java.util.Map;

/** The music services as circles, to recognise them at a glance: their colour and their logo. */
final class ServiceLogos {
    private final Context ctx;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private SweepGradient ring, shine;
    private final Map<Integer, Drawable> drawables = new HashMap<Integer, Drawable>();

    ServiceLogos(Context c) {
        ctx = c;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    void draw(Canvas c, String slug, float cx, float cy, float r) {
        if ("spotify".equals(slug)) picture(c, R.drawable.svc_spotify, 0xFF1ED760, cx, cy, r, 0.56f);
        else if ("tidal".equals(slug)) picture(c, R.drawable.svc_tidal, 0xFF000000, cx, cy, r, 0.56f);
        else if ("deezer".equals(slug)) picture(c, R.drawable.svc_deezer, 0xFFA238FF, cx, cy, r, 0.54f);
        else if ("amazon".equals(slug)) picture(c, R.drawable.svc_amazon, 0xFF25D1DA, cx, cy, r, 0.62f);
        else if ("apple".equals(slug)) picture(c, R.drawable.svc_apple, 0xFFFA243C, cx, cy, r, 0.9f);
        else if ("qobuz".equals(slug)) qobuz(c, cx, cy, r);
        else if ("radio".equals(slug)) {
            disc(c, 0xFFBB4725, cx, cy, r);
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(cx, cy, r * 0.1f, fill);
            pen(r * 0.09f);
            for (int k = 0; k < 2; k++) {
                float a = r * (0.28f + 0.22f * k);
                rf.set(cx - a, cy - a, cx + a, cy + a);
                c.drawArc(rf, -45f, 90f, false, stroke);
                c.drawArc(rf, 135f, 90f, false, stroke);
            }
        } else if ("navidrome".equals(slug)) {
            disc(c, 0xFF0084FF, cx, cy, r);
            pen(r * 0.1f);
            c.drawCircle(cx, cy, r * 0.48f, stroke);
            c.drawCircle(cx, cy, r * 0.2f, stroke);
        } else {                                                            // the music library: books on a shelf
            disc(c, 0xFF5B5470, cx, cy, r);
            pen(r * 0.11f);
            c.drawLine(cx - r * 0.36f, cy - r * 0.38f, cx - r * 0.36f, cy + r * 0.38f, stroke);
            c.drawLine(cx - r * 0.06f, cy - r * 0.38f, cx - r * 0.06f, cy + r * 0.38f, stroke);
            c.drawLine(cx + r * 0.18f, cy - r * 0.34f, cx + r * 0.4f, cy + r * 0.36f, stroke);
        }
    }

    /** A record in a Q, the arm as its tail. Drawn in units where the outer ring has a radius of 471. */
    private void qobuz(Canvas c, float cx, float cy, float r) {
        disc(c, 0xFF111111, cx, cy, r);
        if (ring == null) {
            ring = new SweepGradient(0, 0, new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0xFF111111, 0xFF111111, 0xFFFFFFFF, 0xFFFFFFFF},
                    new float[]{0f, 0.125f, 0.126f, 0.143f, 0.25f, 1f});
            shine = new SweepGradient(0, 0, new int[]{0xFF000000, 0xFF000000, 0xFFB4B4B4, 0xFF000000, 0xFF000000},
                    new float[]{0f, 0.625f, 0.75f, 0.875f, 1f});
        }
        c.save();
        c.translate(cx, cy);
        c.scale(r * 0.72f / 471f, r * 0.72f / 471f);
        disc(c, 0xFF000000, 0, 0, 400);
        pen(90); stroke.setShader(ring); c.drawCircle(0, 0, 426, stroke);
        pen(170); stroke.setShader(shine); c.drawCircle(0, 0, 265, stroke);
        stroke.setShader(null);
        disc(c, 0xFFFFFFFF, 0, 0, 147);
        disc(c, 0xFF000000, 0, 0, 35);
        disc(c, 0xFFFFFFFF, 179, 183, 40);
        pen(80); stroke.setStrokeCap(Paint.Cap.BUTT); c.drawLine(179, 183, 436, 441, stroke); stroke.setStrokeCap(Paint.Cap.ROUND);
        c.restore();
    }

    private void disc(Canvas c, int color, float cx, float cy, float r) { fill.setColor(color); c.drawCircle(cx, cy, r, fill); }
    private void pen(float w) { stroke.setColor(0xFFFFFFFF); stroke.setStrokeWidth(w); }

    private void picture(Canvas c, int res, int color, float cx, float cy, float r, float part) {
        disc(c, color, cx, cy, r);
        Drawable d = drawables.get(res);
        if (d == null) { d = ctx.getResources().getDrawable(res, null); drawables.put(res, d); }
        int a = Math.round(r * part);
        d.setBounds(Math.round(cx) - a, Math.round(cy) - a, Math.round(cx) + a, Math.round(cy) + a);
        d.draw(c);
    }
}
