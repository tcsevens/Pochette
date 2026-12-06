package app.pochette.tv.core;

import android.content.Context;

/** Looks up resources by name. */
public final class Res {
    private Res() {}

    /**
     * The resources keep the package they were built with ("app.pochette.tv"), even when the app is installed under
     * another name (the side-by-side test APK is "app.pochette.tv.dev"): look them up there, not under getPackageName().
     */
    private static final String PKG = app.pochette.tv.R.class.getPackage().getName();

    /** Id of res/raw/{name}, or 0 when there is none. */
    public static int raw(Context c, String name) {
        return c == null || name == null ? 0 : c.getResources().getIdentifier(name, "raw", PKG);
    }
}
