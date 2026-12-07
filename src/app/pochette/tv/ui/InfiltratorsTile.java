package app.pochette.tv.ui;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import app.pochette.tv.core.T;

/** The wide, mysterious « The Infiltrators » tile of the Games grid: four masked suspects under a lamp. */
final class InfiltratorsTile {
    private InfiltratorsTile() {}

    private static final float H0 = 242f;           // the drawing is made for a tile this tall, then scaled
    private static final int EDGE = 0x47FFE6C0, BODY = 0xFF05030A;
    private static final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    static {
        edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(2f); edge.setColor(EDGE); edge.setStrokeJoin(Paint.Join.ROUND);
    }

    static void draw(Canvas c, RectF r, float rad, Typeface serif, Typeface regular, Typeface medium) {
        float k = r.height() / H0, w = r.width() / k, h = H0;
        c.save();
        c.translate(r.left, r.top);
        c.scale(k, k);
        RectF box = new RectF(0, 0, w, h);
        float rr = rad / k;
        fill.setColor(0xFFFFFFFF); fill.setShader(new LinearGradient(0, 0, w, h, new int[]{0xFF1A0D24, 0xFF0B0710, 0xFF1F0A10}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, rr, rr, fill);
        c.save();
        Path round = new Path();
        round.addRoundRect(box, rr, rr, Path.Direction.CW);
        c.clipPath(round);
        boolean compact = w < 1100;                       // two columns wide (next to the shared queue): smaller suspects on the right
        float sx = compact ? w - 210 : w * 0.73f, f = compact ? 0.66f : 1f;
        fill.setColor(0xFFFFFFFF); fill.setShader(new RadialGradient(sx, h * 0.55f, 430f * f, 0x4DFFD9A0, 0x00FFE6A8, Shader.TileMode.CLAMP));   // lamp light on the suspects
        c.drawRect(sx - 440, 0, sx + 440, h, fill);
        fill.setShader(null);
        float base = h - 168 + (compact ? 50 : 0);
        mafia(c, sx - 250 * f, base + 6, f);
        elf(c, sx - 78 * f, base + 10, f);
        lep(c, sx + 92 * f, base + 6, f);
        unknown(c, sx + 255 * f, base + 10, 0.95f * f, regular);
        if (compact) {                                    // keeps the title readable over the figures
            fill.setColor(0xFFFFFFFF); fill.setShader(new LinearGradient(0, 0, w * 0.75f, 0, 0xE60B0710, 0x000B0710, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, fill);
            fill.setShader(null);
        }
        fill.setColor(0xFFFFFFFF); fill.setShader(new LinearGradient(0, h - 90, 0, h, 0x009A8AB0, 0x479A8AB0, Shader.TileMode.CLAMP));        // fog
        c.drawRect(0, h - 90, w, h, fill);
        fill.setShader(null);
        for (int i = 0; i < 40; i++) {                                                                                     // dust in the light
            fill.setColor((int) (255 * (0.15f + 0.05f * (i % 4))) << 24 | 0xFFFFFF);
            c.drawCircle(40 + (i * 137) % (int) (w - 80), 20 + (i * 53) % (int) (h - 60), 1.6f, fill);
        }
        c.restore();
        Paint border = new Paint(edge); border.setColor(0x33FFE6C0); border.setStrokeWidth(1.5f / k + 0.5f);
        c.drawRoundRect(box, rr, rr, border);
        // words
        tp.setShader(null);
        tp.setTypeface(medium); tp.setTextSize(19f); tp.setColor(0xE6E3C27A);
        spaced(c, T.t("QUI MENT À CETTE TABLE ?"), 40, 42, 6f);
        tp.setTypeface(serif); tp.setTextSize(compact ? 70f : 86f); tp.setColor(0xFFFFFFFF);
        c.drawText("The Infiltrators", 36, compact ? 138 : 150, tp);
        tp.setTypeface(regular); tp.setTextSize(24f); tp.setColor(0xC7FFFFFF);
        c.drawText(compact ? T.t("Rôles cachés · 5 à 10 joueurs") : T.t("Les Infiltrés · bluff et rôles cachés · 5 à 10 joueurs"), 40, compact ? 190 : 204, tp);
        c.restore();
    }

    static final int ART_MAFIA = 1, ART_LUTINS = 2, ART_CREATE = 3, ART_USER = 4;
    private static final float TH = 330f;          // theme tiles are drawn for this height

    /** A theme tile of the folder, in the theme's own style: its suspects in the bottom right, its name on top. */
    static void drawTheme(Canvas c, RectF r, float rad, int art, String name, String sub, Typeface title, Typeface regular, int c0, int c1) {
        float k = r.height() / TH, w = r.width() / k, h = TH;
        c.save();
        c.translate(r.left, r.top);
        c.scale(k, k);
        RectF box = new RectF(0, 0, w, h);
        float rr = rad / k;
        if (art == ART_CREATE) {
            Paint d = new Paint(edge); d.setColor(0x59FFFFFF); d.setStrokeWidth(2.5f);
            d.setPathEffect(new android.graphics.DashPathEffect(new float[]{10, 8}, 0));
            fill.setShader(null); fill.setColor(0x0FFFFFFF);
            c.drawRoundRect(box, rr, rr, fill);
            c.drawRoundRect(box, rr, rr, d);
        } else {
            int[] cols = art == ART_MAFIA ? new int[]{0xFF3A1014, 0xFF1A0C0A, 0xFF0C0706} : art == ART_USER ? new int[]{c0, c1, 0xFF0A0A0E}
                    : new int[]{0xFF14304A, 0xFF0E1A2C, 0xFF0A1220};
            fill.setColor(0xFFFFFFFF); fill.setShader(new LinearGradient(0, 0, w * 0.4f, h, cols, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, rr, rr, fill);
        }
        c.save();
        Path round = new Path();
        round.addRoundRect(box, rr, rr, Path.Direction.CW);
        c.clipPath(round);
        if (art == ART_MAFIA) {
            fill.setColor(0xFFFFFFFF); fill.setShader(new RadialGradient(w - 110, 150, 230f, 0x55FFC98A, 0x00FFC98A, Shader.TileMode.CLAMP));   // the lamp over the table
            c.drawRect(0, 0, w, h, fill);
            fill.setShader(null);
            mafia(c, w - 108, 168, 1.22f);
        } else if (art == ART_LUTINS) {
            fill.setColor(0xFFFFFFFF); fill.setShader(new LinearGradient(0, h - 70, 0, h, 0x00EAF2FF, 0x40EAF2FF, Shader.TileMode.CLAMP));       // snow on the ground
            c.drawRect(0, h - 70, w, h, fill);
            fill.setShader(null);
            java.util.Random rnd = new java.util.Random(7);                                                                    // falling snow
            for (int i = 0; i < 40; i++) {
                fill.setColor(((i % 3 == 0) ? 0x99 : 0x59) << 24 | 0xFFFFFF);
                c.drawCircle(12 + rnd.nextFloat() * (w - 24), 110 + rnd.nextFloat() * (h - 120), 1.4f + rnd.nextInt(3), fill);
            }
            elf(c, w - 196, 176, 1.08f);
            lep(c, w - 74, 182, 1.08f);
        } else {
            unknown(c, w - 100, 150, 1.25f, regular);     // create a theme, or one of the owner's: the masked unknown
        }
        c.restore();
        if (art != ART_CREATE) {
            Paint border = new Paint(edge); border.setColor(0x26FFE6C0); border.setStrokeWidth(1.5f / k + 0.5f);
            c.drawRoundRect(box, rr, rr, border);
        }
        // the words, on top
        tp.setShader(null);
        tp.setTypeface(title);
        float size = art == ART_MAFIA ? 46f : art == ART_LUTINS ? 46f : 34f;
        tp.setTextSize(size);
        while (tp.measureText(name) > w - 56 && size > 20) { size -= 2; tp.setTextSize(size); }
        tp.setColor(art == ART_LUTINS ? 0xFFF2C84B : 0xFFFFFFFF);
        c.drawText(name, 28, 66, tp);
        if (art == ART_CREATE || art == ART_USER) {                 // the built-in themes need no subtitle: their picture says it
            tp.setTypeface(regular); tp.setTextSize(19f); tp.setColor(0xC7FFFFFF);
            c.drawText(sub, 30, 98, tp);
        }
        c.restore();
    }

    private static void spaced(Canvas c, String s, float x, float y, float gap) {
        for (int i = 0; i < s.length(); i++) {
            String ch = s.substring(i, i + 1);
            c.drawText(ch, x, y, tp);
            x += tp.measureText(ch) + gap;
        }
    }

    // ------------------------------------------------------------------ the suspects, each in its theme's style, all masked
    private static void shape(Canvas c, String d, int col) {
        fill.setShader(null); fill.setColor(col);
        Path p = path(d);
        c.drawPath(p, fill);
    }
    private static void shapeEdge(Canvas c, String d, int col) {
        Path p = path(d);
        fill.setShader(null); fill.setColor(col);
        c.drawPath(p, fill);
        c.drawPath(p, edge);
    }
    private static void oval(Canvas c, float cx, float cy, float rx, float ry, int col) {
        fill.setShader(null); fill.setColor(col);
        c.drawOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), fill);
    }
    private static void rect(Canvas c, float l, float t, float r, float b, float rad, int col) {
        fill.setShader(null); fill.setColor(col);
        c.drawRoundRect(new RectF(l, t, r, b), rad, rad, fill);
    }
    /** The black domino mask over the eyes; the eyes glow in the suspect's colour. */
    private static void mask(Canvas c, float y, int glow) {
        c.save(); c.translate(0, y);
        shape(c, "M-25 0 Q-13 -10 0 -3 Q13 -10 25 0 Q21 14 9 10 Q0 6 -9 10 Q-21 14 -25 0 Z", 0xFF0B0A10);
        oval(c, -11, 1, 5.5f, 3.2f, glow);
        oval(c, 11, 1, 5.5f, 3.2f, glow);
        c.restore();
    }
    private static void open(Canvas c, float x, float y, float s) { c.save(); c.translate(x, y); c.scale(s, s); }

    /** Les Consiglieri: film-noir mobster, pinstripe suit, red tie, fedora, cigar. */
    private static void mafia(Canvas c, float x, float y, float s) {
        open(c, x, y, s);
        shapeEdge(c, "M-52 170 Q-56 66 0 56 Q56 66 52 170 Z", 0xFF26252E);
        Paint stripe = new Paint(edge); stripe.setColor(0x26FFFFFF); stripe.setStrokeWidth(1.2f);
        for (int i = -40; i <= 40; i += 10) if (Math.abs(i) > 12) c.drawLine(i, 70 + Math.abs(i) * 0.15f, i * 1.06f, 170, stripe);
        shape(c, "M-13 57 L0 98 L13 57 Z", 0xFFEDE6D6);                        // shirt
        shape(c, "M-4 60 L4 60 L7 88 L0 97 L-7 88 Z", 0xFFA3202A);               // tie
        shape(c, "M-15 56 L0 100 L-30 74 L-24 60 Z", 0xFF17161D);                // lapels
        shape(c, "M15 56 L0 100 L30 74 L24 60 Z", 0xFF17161D);
        oval(c, 0, 24, 22, 27, 0xFFD6A27A);                                      // face
        shape(c, "M-22 26 Q-20 50 0 51 Q20 50 22 26 Q14 40 0 40 Q-14 40 -22 26 Z", 0x33000000);   // jaw shadow
        mask(c, 18, 0xFFE3C27A);
        shapeEdge(c, "M-48 2 Q0 14 48 2 Q40 -7 24 -5 L20 -30 Q0 -38 -20 -30 L-24 -5 Q-40 -7 -48 2 Z", 0xFF111116);   // fedora
        rect(c, -23, -13, 23, -6, 1, 0xFF7A1C22);
        rect(c, 18, 38, 44, 43, 2, 0xFF6A4A30);                                  // cigar
        oval(c, 45, 40.5f, 3, 3, 0xFFFF8A3A);
        Paint smoke = new Paint(edge); smoke.setColor(0x59CCCCCC); smoke.setStrokeWidth(3f);
        c.drawPath(path("M48 34 Q58 14 50 -6 Q44 -22 54 -40"), smoke);
        c.restore();
    }

    /** Lutins: round, cheerful elf of the workshop: red coat, blue scarf, pointy green hat. */
    private static void elf(Canvas c, float x, float y, float s) {
        open(c, x, y, s);
        shapeEdge(c, "M-40 170 Q-44 72 0 62 Q44 72 40 170 Z", 0xFFC8323B);
        rect(c, -40, 118, 40, 128, 3, 0xFF7A1C22);                               // belt
        rect(c, -7, 117, 7, 129, 2, 0xFFF2C84B);
        shape(c, "M-28 30 L-42 20 L-26 44 Z", 0xFFF4C9A0);                       // ears
        shape(c, "M28 30 L42 20 L26 44 Z", 0xFFF4C9A0);
        oval(c, 0, 32, 23, 24, 0xFFF4C9A0);                                      // face
        oval(c, -14, 42, 5, 4, 0x80F08A8A);
        oval(c, 14, 42, 5, 4, 0x80F08A8A);
        Paint smile = new Paint(edge); smile.setColor(0xFF2A1A10); smile.setStrokeWidth(2f);
        c.drawPath(path("M-7 47 Q0 53 7 47"), smile);
        mask(c, 28, 0xFFE0414A);
        shape(c, "M-26 56 Q0 68 26 56 L26 66 Q0 78 -26 66 Z", 0xFF3A7BD5);         // scarf
        rect(c, 12, 62, 22, 94, 3, 0xFF3A7BD5);
        shapeEdge(c, "M-24 12 Q-4 -76 48 -34 L24 8 Z", 0xFF3FA060);              // hat
        rect(c, -27, 4, 27, 14, 5, 0xFFF2C84B);
        oval(c, 50, -34, 9, 9, 0xFFF2C84B);
        c.restore();
    }

    /** Leprechauns: green coat, ginger beard, buckled top hat with a clover. */
    private static void lep(Canvas c, float x, float y, float s) {
        open(c, x, y, s);
        shapeEdge(c, "M-44 170 Q-48 70 0 60 Q48 70 44 170 Z", 0xFF2E8B57);
        shape(c, "M-7 62 L0 104 L7 62 Z", 0xFFF2E6C8);
        rect(c, -44, 120, 44, 130, 3, 0xFF1C1C1C);
        rect(c, -8, 118, 8, 132, 2, 0xFFF2C84B);
        oval(c, 0, 26, 25, 26, 0xFFF4C9A0);                                      // face
        shape(c, "M-27 30 Q-31 66 0 70 Q31 66 27 30 Q21 48 0 48 Q-21 48 -27 30 Z", 0xFFD9682A);   // beard
        mask(c, 20, 0xFF6FE08F);
        rect(c, -38, -2, 38, 7, 4, 0xFF1F6B3A);                                  // top hat
        shapeEdge(c, "M-23 0 L-19 -50 L19 -50 L23 0 Z", 0xFF2E8B57);
        rect(c, -21, -15, 21, -6, 0, 0xFF1C1C1C);
        Paint buckle = new Paint(edge); buckle.setColor(0xFFF2C84B); buckle.setStrokeWidth(3f);
        c.drawRoundRect(new RectF(-7, -17, 7, -4), 2, 2, buckle);
        oval(c, 26, -32, 6, 6, 0xFF3FA060);                                      // clover
        oval(c, 33, -38, 6, 6, 0xFF3FA060);
        oval(c, 20, -39, 6, 6, 0xFF3FA060);
        c.restore();
    }

    private static void unknown(Canvas c, float x, float y, float s, Typeface regular) {
        open(c, x, y, s);
        Paint d = new Paint(edge); d.setColor(0x47FFFFFF); d.setStrokeWidth(2.5f);
        d.setPathEffect(new android.graphics.DashPathEffect(new float[]{7, 6}, 0));
        c.drawPath(path("M-38 160 Q-42 80 0 72 Q42 80 38 160 Z"), d);
        c.drawOval(new RectF(-22, 15, 22, 65), d);
        tp.setTypeface(Typeface.create(regular, Typeface.BOLD)); tp.setTextSize(34f); tp.setColor(0x8CFFFFFF);
        tp.setTextAlign(Paint.Align.CENTER);
        c.drawText("?", 0, 52, tp);
        tp.setTextAlign(Paint.Align.LEFT);
        c.restore();
    }

    /** Absolute M, L, Q and Z commands only, which is all the drawings above use. */
    static Path path(String d) {
        Path p = new Path();
        String[] t = d.trim().split("\\s+");
        int i = 0;
        char cmd = 'M';
        while (i < t.length) {
            String a = t[i];
            if (Character.isLetter(a.charAt(0))) { cmd = a.charAt(0); a = a.substring(1); if (a.length() == 0) { i++; if (cmd == 'Z') p.close(); continue; } t[i] = a; }
            if (cmd == 'Z') { p.close(); i++; continue; }
            float x = Float.parseFloat(t[i]), y = Float.parseFloat(t[i + 1]);
            if (cmd == 'M') { p.moveTo(x, y); cmd = 'L'; i += 2; }
            else if (cmd == 'L') { p.lineTo(x, y); i += 2; }
            else { p.quadTo(x, y, Float.parseFloat(t[i + 2]), Float.parseFloat(t[i + 3])); i += 4; }
        }
        return p;
    }
}
