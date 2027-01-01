package app.pochette.tv.sonos;

import app.pochette.tv.core.Ambiance;

/** Music of a service chosen for an ambiance (a playlist, an album, an artist, a station), written in one line to be found again at the launch. */
public final class Source {
    private static final String SEP = "\u0002";
    final String place, kind, id, uri, title;

    private Source(String[] f) { place = f[0]; kind = f[1]; id = f[2]; uri = f[3]; title = f[4]; }

    /** {@code place}: where it was found in Playlists ("own:spotify", "navi", "share", "radio"). */
    public static String key(String place, Subsonic.Entry e, String title) { return key(place, e.kind, e.id, e.uri, title); }
    public static String key(String place, SonosRadio.Entry e) { return key(place, e.type, e.id, "", e.title); }
    private static String key(String place, String kind, String id, String uri, String title) {
        return Ambiance.SRC + clean(place) + SEP + clean(kind) + SEP + clean(id) + SEP + clean(uri) + SEP + clean(title);
    }
    /** The ambiances are saved with control characters between their parts: none may come from a title. */
    private static String clean(String s) { return s == null ? "" : s.replaceAll("[\\u0000-\\u001f]", " "); }

    /** Null when it is not one of these. */
    static Source of(String key) {
        if (key == null || !key.startsWith(Ambiance.SRC)) return null;
        String[] f = key.substring(Ambiance.SRC.length()).split(SEP, -1);
        return f.length == 5 ? new Source(f) : null;
    }

    Subsonic.Entry entry() { Subsonic.Entry e = new Subsonic.Entry(kind, id, title, ""); e.uri = uri; return e; }
    SonosRadio.Entry station() { return new SonosRadio.Entry(id, title, kind); }
}
