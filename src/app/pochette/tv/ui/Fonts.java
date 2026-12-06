package app.pochette.tv.ui;

import android.content.Context;
import android.graphics.Typeface;

/** Faces shared by several screens. */
public final class Fonts {
    private Fonts() {}

    private static Typeface festive;

    /**
     * An elegant festive face (Playfair Display bold italic, already in the app for The Infiltrators), for the
     * New Year's countdown and birthdays. A bold sans when it cannot be read.
     */
    public static synchronized Typeface festive(Context ctx) {
        if (festive != null) return festive;
        Typeface f = null;
        try {
            int id = app.pochette.tv.core.Res.raw(ctx, "consiglieri_serif");
            java.io.File out = new java.io.File(ctx.getCacheDir(), "festive_font.ttf");
            if (id != 0 && !out.isFile()) {
                java.io.InputStream in = ctx.getResources().openRawResource(id);
                java.io.FileOutputStream o = new java.io.FileOutputStream(out);
                byte[] buf = new byte[16384];
                int r;
                while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
                o.close();
                in.close();
            }
            if (out.isFile()) f = Typeface.createFromFile(out);
        } catch (Exception e) {
            app.pochette.tv.core.Journal.w("Police", "festive: " + e.getMessage());
        }
        festive = f != null ? f : Typeface.create("sans-serif", Typeface.BOLD);
        return festive;
    }
}
