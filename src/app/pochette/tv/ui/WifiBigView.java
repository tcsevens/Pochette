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
    private String payload = "", ssid = "";

    public WifiBigView(Context c) {
        super(c);
        setFocusable(false);
        setVisibility(GONE);
    }

    public boolean active() { return getVisibility() == VISIBLE; }

    public void open(String payload, String ssid) {
        if (payload == null || payload.length() == 0) return;
        this.payload = payload; this.ssid = ssid == null ? "" : ssid;
        setVisibility(VISIBLE);
        invalidate();
    }

    public void close() { setVisibility(GONE); }

    @Override protected void onDraw(Canvas c) {
        int W = getWidth(), H = getHeight();
        float s = H / 720f;
        fill.setColor(0xE00A0507);
        c.drawRect(0, 0, W, H, fill);
        float qs = 400f * s, w = qs + 20f * s, h = WifiCard.height(qs, s);
        WifiCard.draw(c, (W - w) / 2f, (H - h) / 2f - 14f * s, qs, payload, ssid, bold, regular, s, 255);
        tp.setTypeface(regular); tp.setTextSize(15f * s); tp.setColor(0xB3FFFFFF); tp.setTextAlign(Paint.Align.CENTER);
        c.drawText(T.t("Scanne avec l'appareil photo du téléphone pour rejoindre le Wi-Fi · OK pour fermer"), W / 2f, (H + h) / 2f + 22f * s, tp);
    }
}
