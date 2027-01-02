package app.pochette.tv.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import app.pochette.tv.core.QrCode;
import app.pochette.tv.core.T;

/** The guest Wi-Fi card: a white QR code that joins the network in one scan, with its name. */
public final class WifiCard {
    private static final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static String forPayload = "";
    private static boolean[][] qr;

    private WifiCard() {}

    /** Draws the card with its top-left at (x, y), the QR {@code size} wide; returns the card width. */
    static float draw(Canvas c, float x, float y, float size, String payload, String ssid, Typeface bold, Typeface regular, float s, int alpha) {
        return drawLabeled(c, x, y, size, payload, T.t("Wi-Fi des invités"), ssid, bold, regular, s, alpha);
    }

    /** Same card with any two lines under the code (the shared queue uses it). */
    static float drawLabeled(Canvas c, float x, float y, float size, String payload, String t1, String ssid, Typeface bold, Typeface regular, float s, int alpha) {
        if (payload == null || payload.length() == 0) return 0;
        if (!payload.equals(forPayload)) { qr = QrCode.encode(payload); forPayload = payload; }
        if (qr == null) return 0;
        tp.setTypeface(bold); tp.setTextSize(15f * s);
        float pad = 10f * s, w = size + pad * 2, h = size + pad * 2 + 42f * s;
        fill.setShader(null);
        fill.setColor((alpha << 24) | 0xFFFFFF);
        RectF r = new RectF(x, y, x + w, y + h);
        c.drawRoundRect(r, 12f * s, 12f * s, fill);
        QrDraw.draw(c, payload, x + pad, y + pad, size, 0xFF1A1424, QrDraw.ACCENT, alpha);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(bold); tp.setTextSize(15f * s); tp.setColor((alpha << 24) | 0x170D12);
        c.drawText(t1, x + w / 2, y + size + pad + 20f * s, tp);
        tp.setTypeface(regular); tp.setTextSize(13f * s); tp.setColor((alpha * 7 / 10 << 24) | 0x170D12);
        String nm = ssid;
        while (nm.length() > 3 && tp.measureText(nm) > w - 12f * s) nm = nm.substring(0, nm.length() - 2);
        if (!nm.equals(ssid)) nm = nm + "…";
        c.drawText(nm, x + w / 2, y + size + pad + 37f * s, tp);
        tp.setTextAlign(Paint.Align.LEFT);
        return w;
    }

    /** Just the QR code on a small white square (the clickable Wi-Fi button of the menu). */
    static void square(Canvas c, float x, float y, float size, String payload, float s, int alpha) {
        if (payload == null || payload.length() == 0) return;
        if (!payload.equals(forPayload)) { qr = QrCode.encode(payload); forPayload = payload; }
        if (qr == null) return;
        fill.setShader(null);
        fill.setColor((alpha << 24) | 0xFFFFFF);
        c.drawRoundRect(new RectF(x, y, x + size, y + size), 6f * s, 6f * s, fill);
        QrDraw.draw(c, payload, x, y, size, 0xFF1A1424, QrDraw.ACCENT, alpha);
    }

    static float height(float size, float s) { return size + 20f * s + 42f * s; }

    /** « D'abord, le Wi-Fi » panel shown beside a join QR code: a small Wi-Fi QR and two lines; returns its height.
     *  Same layout as Infiltrators and Friends, so guests do both scans from one screen. */
    public static float joinPanel(Canvas c, float x, float y, float w, String payload, String ssid, Typeface bold, Typeface regular, float s) {
        if (payload == null || payload.length() == 0) return 0;
        float h = 250f * s, qs = 210f * s, pad = 20f * s;
        RectF r = new RectF(x, y, x + w, y + h);
        fill.setShader(null);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x1AFFFFFF);
        c.drawRoundRect(r, 24f * s, 24f * s, fill);
        fill.setStyle(Paint.Style.STROKE); fill.setStrokeWidth(2f * s); fill.setColor(0x664FC3C0);
        c.drawRoundRect(r, 24f * s, 24f * s, fill);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFFFFFFFF);
        c.drawRoundRect(new RectF(x + pad, y + pad, x + pad + qs, y + pad + qs), 16f * s, 16f * s, fill);
        QrDraw.draw(c, payload, x + pad + 6f * s, y + pad + 6f * s, qs - 12f * s);
        float tx = x + pad + qs + 32f * s, tw = x + w - pad - tx;
        tp.setTextAlign(Paint.Align.LEFT);
        tp.setTypeface(bold); tp.setTextSize(22f * s); tp.setColor(0xFF5FD6D0); tp.setLetterSpacing(0.18f);
        c.drawText(T.t("D'abord, le Wi-Fi").toUpperCase(T.locale()), tx, y + 82f * s, tp);
        tp.setLetterSpacing(0f);
        tp.setTypeface(bold); tp.setColor(0xFFFFFFFF);
        String l1 = T.t("Pas sur le réseau « ") + ssid + T.t(" » ?");
        float ts = 30f;
        tp.setTextSize(ts * s);
        while (ts > 20f && tp.measureText(l1) > tw) { ts -= 1f; tp.setTextSize(ts * s); }   // narrow panel: smaller text first
        String name = ssid;
        while (name.length() > 1 && tp.measureText(l1) > tw) {                             // then a shorter network name
            name = name.substring(0, name.length() - 1);
            l1 = T.t("Pas sur le réseau « ") + name + "…" + T.t(" » ?");
        }
        c.drawText(l1, tx, y + 132f * s, tp);
        tp.setTypeface(regular); tp.setTextSize(24f * s); tp.setColor(0xB3FFFFFF);
        String l2 = T.t("Scanne ce petit code, puis le grand.");
        android.text.StaticLayout sl = new android.text.StaticLayout(l2, new android.text.TextPaint(tp), (int) tw,
                android.text.Layout.Alignment.ALIGN_NORMAL, 1.15f, 0f, false);
        c.save(); c.translate(tx, y + 152f * s); sl.draw(c); c.restore();
        return h;
    }
}
