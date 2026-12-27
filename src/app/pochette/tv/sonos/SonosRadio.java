package app.pochette.tv.sonos;

import app.pochette.tv.core.Journal;
import app.pochette.tv.core.T;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The stations of Sonos Radio, listed on the TV. No account is needed. The service may have no list to open at its top:
 * the Sonos Radio shortcuts of the owner's favourites and a search by style then stand for it.
 */
public final class SonosRadio {
    /** A station, a folder of stations, or a style to search. */
    public static final class Entry {
        public final String id, title;
        final String type;                       // stream, program; "" = folder; "style" = search
        Entry(String id, String title, String type) { this.id = id; this.title = title; this.type = type; }
        public boolean station() { return type.equals("stream") || type.equals("program"); }
    }

    private static final String[] STYLES = {"Pop", "Rock", "Jazz", "Chill", "Dance", "Electronic", "Hip-Hop", "R&B", "Soul", "Latin", "Classical", "Country", "Reggae", "Blues", "Metal", "80s", "90s"},
            NAMES = {"Pop", "Rock", "Jazz", "Chill", "Dance", "Électro", "Hip-Hop", "R&B", "Soul", "Latino", "Musique classique", "Country", "Reggae", "Blues", "Metal", "Années 80", "Années 90"};
    private static final int MAX = 200;

    private final int sid;
    private final Smapi api;

    SonosRadio(int sid, Smapi api) { this.sid = sid; this.api = api; }

    /** What is shown first. {@code ip}: a speaker, for its favourites. */
    public List<Entry> home(String ip) {
        try {
            List<Entry> l = open(new Entry("root", "", ""));
            if (!l.isEmpty()) return l;
        } catch (Exception e) { Journal.w("Radio", "no list at the top: " + e.getMessage()); }
        List<Entry> l = new ArrayList<Entry>();
        try {
            for (SonosClient.Item it : SonosClient.browse(ip, "FV:2", 0, 100)) {
                if (it.uri.length() > 0 || !it.meta.contains("SA_RINCON" + type())) continue;
                Matcher m = Pattern.compile("<(?:item|container)\\b[^>]*?\\bid=\"[0-9a-fA-F]{8}([^\"]+)\"").matcher(it.meta);
                if (m.find()) l.add(new Entry(URLDecoder.decode(SonosClient.unescape(m.group(1)), "UTF-8"), it.title, ""));
            }
        } catch (Exception e) { Journal.w("Radio", "favourites: " + e.getMessage()); }
        for (int i = 0; i < STYLES.length; i++) l.add(new Entry(STYLES[i], T.t(NAMES[i]), "style"));
        return l;
    }

    /** What a folder or a style holds. */
    public List<Entry> open(Entry e) throws Exception {
        List<Entry> out = new ArrayList<Entry>();
        StringBuilder other = new StringBuilder();
        for (Smapi.Found f : e.type.equals("style") ? api.stations(e.id, 60) : api.browse(e.id, MAX)) {
            String t = f.type.toLowerCase(java.util.Locale.ROOT);
            if (t.equals("stream") || t.equals("program")) out.add(new Entry(f.id, f.title, t));
            else if (f.folder) out.add(new Entry(f.id, f.title, ""));
            else other.append(' ').append(t);
        }
        Journal.i("Radio", (e.title.length() == 0 ? "top" : e.title) + ": " + out.size() + " shown" + (other.length() > 0 ? ", left out:" + (other.length() > 80 ? other.substring(0, 80) : other) : ""));
        return out;
    }

    /** The station as something to play. */
    public SonosClient.Item item(Entry e) throws Exception {
        boolean live = e.type.equals("stream");
        SonosClient.Item it = new SonosClient.Item();
        String id = Smapi.enc(e.id);
        it.title = e.title;
        it.uri = (live ? "x-sonosapi-stream:" : "x-sonosapi-radio:") + id + "?sid=" + sid + "&flags=" + (live ? 8224 : 8300) + "&sn=0";
        it.meta = "<DIDL-Lite xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\" "
                + "xmlns:r=\"urn:schemas-rinconnetworks-com:metadata-1-0/\" xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\">"
                + "<item id=\"0fffffff" + id + "\" parentID=\"-1\" restricted=\"true\"><dc:title>" + SonosClient.escape(e.title)
                + "</dc:title><upnp:class>object.item.audioItem.audioBroadcast</upnp:class><desc id=\"cdudn\" nameSpace=\"urn:schemas-rinconnetworks-com:metadata-1-0/\">"
                + (api.linkable() ? "SA_RINCON" + type() + "_X_#Svc" + type() + "-0-Token" : "SA_RINCON" + type() + "_") + "</desc></item></DIDL-Lite>";
        return it;
    }
    private int type() { return sid * 256 + 7; }
}
