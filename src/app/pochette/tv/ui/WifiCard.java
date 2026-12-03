package app.pochette.tv.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import app.pochette.tv.core.QrCode;
import app.pochette.tv.core.T;

/** The guest Wi-Fi card: a white QR code that joins the network in one scan, with its name. */
final class WifiCard {
    private static final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static String forPayload = "";
    private static boolean[][] qr;

    private WifiCard() {}

    /** Draws the card with its top-left at (x, y), the QR {@code size} wide; returns the card width. */
    static float draw(Canvas c, float x, float y, float size, String payload, String ssid, Typeface bold, Typeface regular, float s, int alpha) {
        if (payload == null || payload.length() == 0) return 0;
        if (!payload.equals(forPayload)) { qr = QrCode.encode(payload); forPayload = payload; }
        if (qr == null) return 0;
        tp.setTypeface(bold); tp.setTextSize(15f * s);
        String t1 = T.t("Wi-Fi invité");
        tp.setTypeface(regular); tp.setTextSize(14f * s);
        float pad = 10f * s, w = size + pad * 2, h = size + pad * 2 + 42f * s;
        fill.setShader(null);
        fill.setColor((alpha << 24) | 0xFFFFFF);
        RectF r = new RectF(x, y, x + w, y + h);
        c.drawRoundRect(r, 12f * s, 12f * s, fill);
        int n = qr.length;
        float q = size / (n + 4);                                     // a quiet zone of 2 modules, plus the white margin
        fill.setColor((alpha << 24) | 0x000000);
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++)
            if (qr[i][k]) c.drawRect(x + pad + (k + 2) * q, y + pad + (i + 2) * q, x + pad + (k + 3) * q, y + pad + (i + 3) * q, fill);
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
        int n = qr.length;
        float q = size / (n + 4);
        fill.setColor((alpha << 24) | 0x000000);
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++)
            if (qr[i][k]) c.drawRect(x + (k + 2) * q, y + (i + 2) * q, x + (k + 3) * q, y + (i + 3) * q, fill);
    }

    static float height(float size, float s) { return size + 20f * s + 42f * s; }
}
