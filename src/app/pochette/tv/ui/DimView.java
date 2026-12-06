package app.pochette.tv.ui;

import android.content.Context;
import android.view.View;

/**
 * Low-brightness mode: a black veil over the background and the music screen (the menus, games and the
 * New Year's countdown stay bright above it). Works on every TV, unlike the window brightness, which most TVs ignore.
 */
public final class DimView extends View {

    public DimView(Context c) {
        super(c);
        setFocusable(false);
        setClickable(false);
    }

    /** 0 (no veil) to 10 (the darkest: 80 % black, the screen stays readable). */
    public void setLevel(int level) {
        int a = Math.round(Math.max(0, Math.min(10, level)) * 0.08f * 255);
        setBackgroundColor(a << 24);
        setVisibility(a == 0 ? GONE : VISIBLE);
    }
}
