package app.pochette.tv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

import app.pochette.tv.core.T;

/** The guest Wi-Fi QR code full size, over everything; OK or Back hides it. */
public final class WifiBigView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private String payload = "", ssid = "", queue = "", note = "";

    public WifiBigView(Context c) {
        super(c);
        setFocusable(false);
        setVisibility(GONE);
    }

    public boolean active() { return getVisibility() == VISIBLE; }

    public void open(String payload, String ssid) {
        if (payload == null || payload.length() == 0) return;
        queue = "";
        this.payload = payload; this.ssid = ssid == null ? "" : ssid;
        setVisibility(VISIBLE);
        invalidate();
    }

    /** The shared queue's code big (« File » of the bottom bar), with the guest Wi-Fi beside it when there is one. */
    public void openQueue(String url, String wifiPayload, String wifiSsid) {
        if (url == null || url.length() == 0) return;
        queue = url;
        payload = wifiPayload == null ? "" : wifiPayload; ssid = wifiSsid == null ? "" : wifiSsid;
        setVisibility(VISIBLE);
        invalidate();
    }

    /** What is missing for the guests' songs to be added right now; empty when nothing is. */
    public void note(String n) { if (!n.equals(note)) { note = n; invalidate(); } }

    public void close() { setVisibility(GONE); }

    private void drawQueue(Canvas c, int W, int H, float s) {
        boolean wifi = payload.length() > 0;
        float cw = 370f * s, qs = 270f * s, ch = 380f * s, gap = 36f * s;
        float wq = 150f * s, ww = wq + 20f * s, wh = WifiCard.height(wq, s);
        float total = cw + (wifi ? gap + ww : 0);
        float x = (W - total) / 2f, y = (H - ch) / 2f - 14f * s;
        android.graphics.RectF r = new android.graphics.RectF(x, y, x + cw, y + ch);
        fill.setColor(0xFFFFFFFF);
        c.drawRoundRect(r, 22f * s, 22f * s, fill);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(bold); tp.setTextSize(15f * s); tp.setColor(QrDraw.ACCENT); tp.setLetterSpacing(0.16f);
        c.drawText(T.t("Jam Party").toUpperCase(T.locale()), x + cw / 2f, y + 34f * s, tp);
        tp.setLetterSpacing(0f);
        QrDraw.draw(c, queue, x + (cw - qs) / 2f, y + 46f * s, qs);
        tp.setTypeface(bold); tp.setTextSize(17f * s); tp.setColor(0xFF26215C);
        c.drawText(T.t("Scanne pour ajouter une chanson"), x + cw / 2f, y + ch - 26f * s, tp);
        if (note.length() > 0) {
            tp.setTypeface(bold); tp.setTextSize(19f * s); tp.setColor(0xFFF2C66B);
            c.drawText(note, x + cw / 2f, y - 34f * s, tp);
        }
        if (wifi) {
            float wx = x + cw + gap, wy = y + (ch - wh) / 2f + 12f * s;
            tp.setTypeface(bold); tp.setTextSize(13f * s); tp.setColor(0xFF5FD6D0); tp.setLetterSpacing(0.16f);
            c.drawText(T.t("D'abord, le Wi-Fi").toUpperCase(T.locale()), wx + ww / 2f, wy - 12f * s, tp);
            tp.setLetterSpacing(0f);
            WifiCard.draw(c, wx, wy, wq, payload, ssid, bold, regular, s, 255);
        }
        tp.setTypeface(regular); tp.setTextSize(15f * s); tp.setColor(0xB3FFFFFF); tp.setTextAlign(Paint.Align.CENTER);
        c.drawText(T.t("Même Wi-Fi que la télé.") + " · " + T.t("OK pour fermer"), x + cw / 2f, y + ch + 34f * s, tp);     // under the big code, not between the two
    }

    @Override protected void onDraw(Canvas c) {
        int W = getWidth(), H = getHeight();
        float s = H / 720f;
        fill.setColor(0xE00A0507);
        c.drawRect(0, 0, W, H, fill);
        if (queue.length() > 0) { drawQueue(c, W, H, s); return; }
        float qs = 400f * s, w = qs + 20f * s, h = WifiCard.height(qs, s);
        WifiCard.draw(c, (W - w) / 2f, (H - h) / 2f - 14f * s, qs, payload, ssid, bold, regular, s, 255);
        tp.setTypeface(regular); tp.setTextSize(15f * s); tp.setColor(0xB3FFFFFF); tp.setTextAlign(Paint.Align.CENTER);
        c.drawText(T.t("Scanne avec l'appareil photo du téléphone pour rejoindre le Wi-Fi · OK pour fermer"), W / 2f, (H + h) / 2f + 22f * s, tp);
    }
}
