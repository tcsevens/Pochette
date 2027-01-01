package app.pochette.tv.sonos;

import app.pochette.tv.core.Journal;
import app.pochette.tv.core.Prefs;
import app.pochette.tv.core.T;

import org.json.JSONArray;
import org.json.JSONObject;

import android.os.SystemClock;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The music services of the shared queue: which ones the owner has on Sonos, the search in all of them at once, and the
 * song written into the Sonos queue. Deezer and Apple Music have a public search; the others are searched the way the
 * Sonos app does it (SMAPI), once the owner has authorised them. YouTube Music cannot be searched: Google refuses it.
 */
public final class MusicServices {
    /** Prefix of everything kept in the settings; left out of the backups (keys of the owner's accounts). */
    public static final String PREF = "svc_";

    public static final class Service {
        public final String slug;
        public volatile String name;
        final int defSid;
        /** The search is public: no authorisation. */
        public final boolean open;
        /** Asking too early burns the code: asked only when the owner says it is done. */
        public final boolean byHand;
        volatile int sid;
        volatile String sn = "";              // account number on this Sonos system, "" = never seen
        volatile String descriptor = "";
        volatile Smapi api;
        /** The owner's own server: connected with an address and a login, unknown to Sonos. */
        public boolean local() { return "navidrome".equals(slug); }
        /** The library shared in the Sonos app: nothing to authorise, it is there or not. */
        public boolean shared() { return "library".equals(slug); }
        /** Its own playlists can be shown, once authorised. */
        boolean lists() { return !local() && !shared() && !"apple".equals(slug); }
        String lastNo = "";                   // the last song Sonos refused, "" once one was accepted
        volatile boolean waiting, refused;    // authorisation page opened; the last answer was a no
        Service(String slug, String name, int sid, boolean open, boolean byHand) { this.slug = slug; this.name = name; this.sid = defSid = sid; this.open = open; this.byHand = byHand; }
        int type() { return sid * 256 + 7; }
    }

    public static final class Song {
        public Service service;
        public String id = "", title = "", artist = "", mime = "";
        Subsonic.Track own;                   // from the owner's server
    }

    /** The songs found, and the services that did not answer. */
    public static final class Result {
        public final List<Song> songs = new ArrayList<Song>();
        public final List<String> failed = new ArrayList<String>();
    }

    public final Service[] all = {
        new Service("spotify", "Spotify", 9, false, false), new Service("deezer", "Deezer", 2, true, true),
        new Service("apple", "Apple Music", 204, true, false), new Service("amazon", "Amazon Music", 201, false, false),
        new Service("tidal", "TIDAL", 174, false, true), new Service("qobuz", "Qobuz", 31, false, true),
        new Service("navidrome", "Navidrome", -2, false, false), new Service("library", "", -3, true, false) };
    public final Service navidrome = all[all.length - 2], library = all[all.length - 1];
    /** Those the owner ticks and connects. */
    public final Service[] toSetUp = java.util.Arrays.copyOf(all, all.length - 1);
    private volatile Subsonic server;

    /** Sonos Radio, as the speaker describes it; "" = not offered here, or not known yet. */
    private volatile String radioDescriptor = "";
    private volatile int radioSid;
    private volatile SonosRadio radio;
    private static final long SCAN_MS = 30 * 60000L, RETRY_MS = 60000L;
    private final Prefs prefs;
    private volatile String ip, household = "", device = "";
    /** One speaker of each group. */
    volatile List<String> rooms = new ArrayList<String>();
    private volatile String playing = "";                 // address of the song that plays: its service comes first
    private boolean heard;                                // that song was really playing
    private volatile long nextScan;
    private volatile boolean scanning, youtube;
    private volatile List<Service> ready = new ArrayList<Service>();
    private final ExecutorService pool = Executors.newCachedThreadPool(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, "pochette-services"); t.setDaemon(true); return t; }
    });

    public MusicServices(Prefs p) {
        prefs = p;
        for (Service v : all) {
            String[] a = get(v, "acc").split(",");
            if (a.length == 2 && !v.local()) { v.sid = num(a[0], v.defSid); v.sn = a[1]; }
        }
        server = Subsonic.saved(get(navidrome, "key"));
        refresh();
    }

    private String get(Service s, String k) { return prefs.raw().getString(PREF + s.slug + "_" + k, ""); }
    private void put(Service s, String k, String v) { prefs.raw().edit().putString(PREF + s.slug + "_" + k, v).apply(); }
    private static int num(String s, int d) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return d; } }

    // ------------------------------------------------------------------ state

    /** The keys kept: household, token, key; null when there are none, or for another Sonos system. */
    private String[] keys(Service s) {
        String[] k = get(s, "key").split("\n", -1);
        return k.length == 3 && k[1].length() > 0 && (household.length() == 0 || k[0].equals(household)) ? k : null;
    }

    /** The owner authorised it for this Sonos system, and it still works. */
    public boolean authorised(Service s) { return has(s) && get(s, "bad").length() == 0; }
    private boolean has(Service s) { return s.local() ? server != null : keys(s) != null; }
    /** It worked, and the service refuses it now. */
    public boolean expired(Service s) { return (!s.open || s.lists()) && has(s) && get(s, "bad").length() > 0; }
    /** Worth an authorisation: to be searched, or only to show the owner's playlists (Deezer). */
    public boolean toConnect(Service s) { return !usable(s) || s.open && s.lists() && !authorised(s); }
    /** Seen in the favourites, the queue or the music of this Sonos system. */
    public boolean seen(Service s) { return s.sn.length() > 0; }
    /** Apple Music is in the Sonos app. */
    public boolean hasApple() { return seen(all[2]); }
    /** It can be searched (whether the owner keeps it for the guests or not). */
    public boolean usable(Service s) { return s.shared() ? seen(s) : s.open || authorised(s); }
    /** A music library is shared in the Sonos app. */
    public boolean hasShared() { return seen(library); }

    /** Open to the guests: what the owner chose, else automatic (a public search needs the service seen on Sonos). */
    public boolean on(Service s) {
        String c = get(s, "on");
        return usable(s) && !gone(s) && (c.length() == 0 ? !s.open || seen(s) || authorised(s) : "1".equals(c));
    }
    /** Sonos refused its songs: the owner took it out of Sonos. Over when it plays again, is added again, or is switched on by hand. */
    private boolean gone(Service s) { return get(s, "gone").length() > 0; }
    public void toggle(Service s) { boolean on = on(s); if (!on) put(s, "gone", ""); put(s, "on", on ? "0" : "1"); refresh(); }

    private void refresh() {
        library.name = T.t("Bibliothèque musicale");
        List<Service> l = new ArrayList<Service>();
        for (Service s : all) if (on(s)) l.add(s);
        ready = l;
    }

    public List<Service> ready() { return ready; }
    /** Proposed already ticked: it works, or this Sonos system seems to have it. */
    public boolean likely(Service s) { return on(s) || !gone(s) && (seen(s) || has(s)) && !"0".equals(get(s, "on")); }
    /** Has its switch in the settings. */
    public boolean listed(Service s) { return usable(s) && !gone(s) && (on(s) || seen(s) || authorised(s) || get(s, "on").length() > 0); }
    /** What the owner chose. */
    public void set(Service s, boolean on) { if (on(s) != on) toggle(s); else if (!on && seen(s)) put(s, "on", "0"); }
    /** Its authorisation page is given up. */
    public void cancel(Service s) { s.waiting = false; s.refused = false; }
    public boolean anyReady() { return !ready().isEmpty(); }
    /** YouTube Music was seen on this Sonos system: the settings explain why it is not in the list. */
    public boolean youtubeSeen() { return youtube; }
    public boolean anyAuthorised() { for (Service s : all) if (get(s, "key").length() > 0) return true; return false; }

    public void forgetAll() {
        server = null;
        for (Service s : all) { put(s, "key", ""); put(s, "bad", ""); put(s, "lists", ""); asked.remove(s.slug); s.api = null; s.waiting = false; s.refused = false; }
        refresh();
    }

    // ------------------------------------------------------------------ what this Sonos system has

    /** Called at every reading of the speaker: cheap, looks again from time to time on its own thread. */
    void seenPlaying(String ip, String uri, boolean sounding) {
        this.ip = ip;
        if (uri != null && !uri.equals(playing)) { playing = uri; heard = false; learn(uri, false); }
        if (sounding && uri != null && !heard) { heard = true; learn(uri, true); }
        if (scanning || SystemClock.elapsedRealtime() < nextScan) return;
        scanLater();
    }

    /** Looks again now (the settings page was opened). */
    public void scanLater() {
        if (ip == null || scanning) return;
        scanning = true;
        pool.execute(new Runnable() { @Override public void run() { try { scan(); } finally { scanning = false; } } });
    }

    private synchronized void scan() {
        String at = ip;
        nextScan = SystemClock.elapsedRealtime() + RETRY_MS;
        try {
            String hh = SonosClient.tag(SonosClient.soap(at, "/DeviceProperties/Control", "urn:schemas-upnp-org:service:DeviceProperties:1", "GetHouseholdID", "", 5000), "CurrentHouseholdID").trim();
            if (hh.length() == 0) throw new Exception("no household");
            if (!hh.equals(household)) {
                String dev = SonosClient.tag(SonosClient.soap(at, "/SystemProperties/Control", "urn:schemas-upnp-org:service:SystemProperties:1", "GetString", "<VariableName>R_TrialZPSerial</VariableName>", 5000), "StringValue").trim();
                household = hh; device = dev;
                for (Service s : all) s.api = null;
                radio = null;
            }
            StringBuilder b = new StringBuilder();
            for (String o : new String[] { "FV:2", "Q:0" }) {
                try {
                    b.append(SonosClient.soap(at, "/MediaServer/ContentDirectory/Control", SonosClient.CD, "Browse", "<ObjectID>" + o + "</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter>"
                            + "<StartingIndex>0</StartingIndex><RequestedCount>100</RequestedCount><SortCriteria></SortCriteria>", 15000)).append('\n');
                } catch (Exception e) { Journal.w("Services", o + ": " + e.getMessage()); }
            }
            for (String r : rooms) if (!r.equals(at)) {          // what the other rooms have in their queue
                try { b.append(SonosClient.soap(r, "/MediaServer/ContentDirectory/Control", SonosClient.CD, "Browse", "<ObjectID>Q:0</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter>"
                            + "<StartingIndex>0</StartingIndex><RequestedCount>100</RequestedCount><SortCriteria></SortCriteria>", 5000)).append('\n'); }
                catch (Exception e) { Journal.w("Services", "another room: " + e.getMessage()); }
            }
            String x = b.toString();
            for (int i = 0; i < 4; i++) x = SonosClient.unescape(x);
            describe(SonosClient.unescape(SonosClient.tag(SonosClient.soap(at, "/MusicServices/Control", "urn:schemas-upnp-org:service:MusicServices:1", "ListAvailableServices", "", 10000), "AvailableServiceDescriptorList")), x);
            learn(x, false);
            accounts(at);
            try { share(SonosLibrary.there(at)); } catch (Exception e) { Journal.w("Services", "library: " + e.getMessage()); }
            nextScan = SystemClock.elapsedRealtime() + SCAN_MS;
        } catch (Exception e) { Journal.w("Services", "scan: " + e.getMessage()); }
        refresh();
        StringBuilder l = new StringBuilder();
        for (Service s : all) l.append(s.name).append(' ').append(seen(s) ? "seen" : "not seen").append(authorised(s) ? ", authorised" : expired(s) ? ", expired" : "").append(on(s) ? ", on; " : "; ");
        Journal.i("Services", l.toString());
    }

    private void share(boolean there) {
        if (there == hasShared()) return;
        library.sn = there ? "1" : "";
        put(library, "acc", there ? library.sid + ",1" : "");
    }

    /** The speaker's own list of accounts, where it still gives one in clear: only the numbers are read, nothing else of it is kept or logged. */
    private void accounts(String at) {
        int n = 0;
        try {
            Matcher m = Pattern.compile("<Account\\b([^>]*)>").matcher(Smapi.http("http://" + at + ":1400/status/accounts", null, null));
            while (m.find()) {
                int type = num(String.valueOf(SonosClient.attr(m.group(1), "Type")), -1), sn = num(String.valueOf(SonosClient.attr(m.group(1), "SerialNum")), -1);
                if (type < 0 || sn < 0 || "1".equals(SonosClient.attr(m.group(1), "Deleted"))) continue;
                n++;
                for (Service s : all) if (s.type() == type && !seen(s) && !gone(s)) { s.sn = String.valueOf(sn); put(s, "acc", s.sid + "," + s.sn); }
            }
            Journal.i("Services", "accounts listed by the speaker: " + n);
        } catch (Exception e) { Journal.i("Services", "no list of accounts from the speaker"); }
    }

    /** Finds each service in the list of the speaker. Some are there twice under one name (Spotify: 9 and 12): the one in use wins. */
    private void describe(String list, String used) {
        Matcher m = Pattern.compile("<Service\\b([^>]*)>.*?</Service>", Pattern.DOTALL).matcher(list);
        Map<Service, Boolean> found = new HashMap<Service, Boolean>();
        while (m.find()) {
            int id = num(String.valueOf(SonosClient.attr(m.group(1), "Id")), -1);
            String name = SonosClient.attr(m.group(1), "Name");
            if (id < 0 || name == null) continue;
            boolean here = used.contains("sid=" + id + "&") || Pattern.compile("[?&]sid=" + id + "\\b").matcher(used).find();
            if ("YouTube Music".equalsIgnoreCase(SonosClient.unescape(name)) && here) youtube = true;
            if ("Sonos Radio".equalsIgnoreCase(SonosClient.unescape(name)) && !m.group().equals(radioDescriptor)) { radioSid = id; radioDescriptor = m.group(); radio = null; }
            for (Service s : all) {
                if (!s.name.equalsIgnoreCase(SonosClient.unescape(name))) continue;
                boolean best = here || !found.containsKey(s) || !found.get(s) && (seen(s) && id == s.sid || id == s.defSid);
                if (!best) continue;
                if (id != s.sid) { s.sid = id; s.sn = ""; }
                if (!m.group().equals(s.descriptor)) { s.descriptor = m.group(); s.api = null; }
                found.put(s, here);
            }
        }
    }

    /** Reads the account numbers Sonos wrote in the addresses of its songs. */
    private void learn(String text, boolean sounding) {
        Matcher m = Pattern.compile("[a-z][a-z0-9-]*:[^<>\"\\s]*?[?&]sid=(\\d+)[^<>\"\\s]*").matcher(text);
        boolean any = false;
        Set<Integer> done = new HashSet<Integer>();
        while (m.find()) {
            Matcher n = Pattern.compile("[?&]sn=(\\d+)").matcher(m.group());
            int sid = num(m.group(1), -1);
            if (!n.find() || !done.add(sid)) continue;
            if (sid == 9 || sid == 12) spotify.put(sid, n.group(1));
            for (Service s : all) {
                if (sid != s.sid && !("spotify".equals(s.slug) && s.sn.length() == 0 && m.group().startsWith("x-sonos-spotify:"))) continue;
                String gone = get(s, "gone"), acc = sid + "," + n.group(1);
                if (gone.equals(acc) && !sounding) continue;            // left over in the queue or the favourites
                if (gone.length() > 0) { put(s, "gone", ""); s.lastNo = ""; any = true; }
                if (sid == s.sid && n.group(1).equals(s.sn)) continue;
                s.sid = sid; s.sn = n.group(1);
                put(s, "acc", s.sid + "," + s.sn);
                any = true;
            }
        }
        if (any) refresh();
    }

    /** This Sonos system offers Sonos Radio. */
    public boolean hasRadio() { return radioDescriptor.length() > 0; }
    /** Its stations; null when it is not offered. Another call after a while may work. */
    public SonosRadio radio() {
        if (!hasRadio()) return null;
        SonosRadio r = radio;
        if (r == null) radio = r = new SonosRadio(radioSid, new Smapi(radioDescriptor, household, device, "", "", null));
        return r;
    }

    // ------------------------------------------------------------------ authorisation

    private Smapi api(final Service s) throws Exception {
        if (household.length() == 0 || s.descriptor.length() == 0) scan();
        synchronized (s) {
            if (s.descriptor.length() == 0) throw new Exception("not offered by this Sonos system");
            if (s.api == null) {
                String[] k = keys(s);
                final String hh = household;
                s.api = new Smapi(s.descriptor, hh, device, k == null ? "" : k[1], k == null ? "" : k[2], new Smapi.Keys() {
                    @Override public void changed(String token, String key) { put(s, "key", hh + "\n" + token + "\n" + key); put(s, "bad", ""); }
                });
            }
            return s.api;
        }
    }

    /** A new authorisation page of the service, to open on the owner's phone. */
    public String link(Service s) throws Exception {
        s.waiting = false;
        s.refused = false;
        String u = api(s).askLink();
        s.waiting = true;
        return u;
    }
    public boolean waiting(Service s) { return s.waiting; }
    public boolean refused(Service s) { return s.refused; }
    public String code(Service s) { Smapi a = s.api; return a == null ? "" : a.code(); }

    /** Asks the service whether the owner said yes. {@code last}: the owner says it is done, a no ends the wait. */
    public boolean check(Service s, boolean last) {
        if (!s.waiting) return false;
        try {
            if (api(s).poll()) {
                s.waiting = false; s.refused = false;
                put(s, "bad", ""); put(s, "on", ""); put(s, "lists", ""); asked.remove(s.slug);
                refresh();
                Journal.i("Services", s.name + ": authorised");
                return true;
            }
            if (last) { s.waiting = false; s.refused = true; Journal.i("Services", s.name + ": not authorised yet"); }
        } catch (java.io.IOException e) { Journal.w("Services", s.name + ": " + e.getMessage());        // network: asked again
        } catch (Exception e) { s.waiting = false; s.refused = true; Journal.w("Services", s.name + ": " + e.getMessage()); }
        return false;
    }

    // ------------------------------------------------------------------ the owner's own server

    /** Null when it worked, else what to tell the owner. */
    public String connect(String address, String user, String password) {
        try {
            Subsonic s = Subsonic.connect(address, user, password);
            put(navidrome, "key", s.save()); put(navidrome, "bad", ""); put(navidrome, "on", "");
            server = s;
            refresh();
            Journal.i("Services", "Navidrome: connected");
            return null;
        } catch (Exception e) {
            Journal.w("Services", "Navidrome: " + e.getMessage());
            return e instanceof Subsonic.No && ((Subsonic.No) e).login ? T.t("Le nom ou le mot de passe n'est pas le bon.")
                    : T.t("La télé ne trouve pas ton serveur à cette adresse. Vérifie qu'il est allumé et sur le même réseau.");
        }
    }
    /** What was typed last time, to change it: address and name. */
    public String[] typed() { Subsonic s = server; return s == null ? new String[] { "", "" } : new String[] { s.base, s.user }; }
    /** The owner's server; null when there is none. */
    Subsonic server() { return authorised(navidrome) ? server : null; }
    /** Its library belongs in the favourites. */
    public boolean hasLibrary() { return server() != null; }
    /** This song is read from the owner's server. */
    boolean fromServer(String uri) { Subsonic s = server; return s != null && uri != null && uri.startsWith(s.base + "/rest/"); }

    // ------------------------------------------------------------------ the owner's own playlists and albums

    private ServiceLists lists(Service s) { return !s.lists() || !authorised(s) ? null : ServiceLists.saved(get(s, "lists")); }
    /** The services that showed their playlists or their albums. */
    public List<Service> withLists() {
        List<Service> l = new ArrayList<Service>();
        for (Service s : all) if (lists(s) != null) l.add(s);
        return l;
    }
    public boolean hasOwn(Service s, boolean albums) { ServiceLists l = lists(s); return l != null && !(albums ? l.albums : l.playlists).isEmpty(); }

    /** Looks for the menus of the services that were never asked; true when one more was found. */
    boolean findLists() {
        boolean any = false;
        synchronized (listsLock) {
            for (Service s : all) {
                if (!s.lists() || !authorised(s) || lists(s) != null) continue;
                Long t = asked.get(s.slug);
                if (t != null && SystemClock.elapsedRealtime() - t < 10 * 60000L) continue;
                asked.put(s.slug, SystemClock.elapsedRealtime());
                try {
                    ServiceLists l = ServiceLists.find(s.slug, api(s));
                    Journal.i("Lists", s.name + ": " + l.playlists.size() + " menu(s) of playlists, " + l.albums.size() + " of albums");
                    if (!l.none() && authorised(s)) { put(s, "lists", l.save()); any = true; }
                } catch (Exception e) { refusedKey(s, e); Journal.w("Lists", s.name + ": " + (e instanceof Smapi.Fault ? ((Smapi.Fault) e).code : e.getClass().getSimpleName())); }
            }
        }
        return any;
    }
    private final Object listsLock = new Object();
    private final Map<String, Long> asked = new java.util.concurrent.ConcurrentHashMap<String, Long>();
    private void refusedKey(Service s, Exception e) { if (e instanceof Smapi.Fault && ((Smapi.Fault) e).auth()) { put(s, "bad", "1"); refresh(); } }

    List<Subsonic.Entry> own(Service s, boolean albums) throws Exception {
        ServiceLists l = lists(s);
        if (l == null) throw new Exception("no list");
        try { return l.list(api(s), albums); }
        catch (Exception e) {
            refusedKey(s, e);
            if (e instanceof Smapi.Fault && !((Smapi.Fault) e).auth()) { put(s, "lists", ""); asked.remove(s.slug); }     // its menus moved: looked for again
            throw e;
        }
    }

    /** What the speaker needs to play one of them. */
    SonosClient.Item item(final Service s, final Subsonic.Entry e) throws Exception {
        SonosClient.Item it = new SonosClient.Item();
        it.title = e.title;
        it.ways = new ArrayList<String[]>();
        List<String[]> acc = new ArrayList<String[]>();                  // service number, account number
        acc.add(new String[] { String.valueOf(s.sid), s.sn });
        if ("spotify".equals(s.slug)) for (int sid : SPOTIFY) {          // two services under one name: all the accounts seen
            String sn = spotify.get(sid);
            if (sn == null && sid == s.sid) continue;
            acc.add(new String[] { String.valueOf(sid), sn == null ? "" : sn });
        }
        Set<String> done = new HashSet<String>();
        int best = 0;
        for (int bare = 0; bare < 2; bare++) for (String[] a : acc) {
            if (bare == 0 && a[1].length() == 0 || !done.add(a[0] + "," + (bare == 0 ? a[1] : ""))) continue;
            String[] w = ServiceLists.way(num(a[0], s.sid), bare == 0 ? a[1] : "", e);
            if (a[0].equals(get(s, "box"))) it.ways.add(best++, w); else it.ways.add(w);       // the one that worked last time first
        }
        it.uri = it.ways.get(0)[0];
        it.meta = it.ways.get(0)[1];
        it.more = new SonosClient.Songs() {
            @Override public List<String[]> start(String ip, boolean shuffle) throws Exception { return songs(ip, s, e, shuffle); }
            @Override public void took(String[] way) { for (int sid : SPOTIFY) if ("spotify".equals(s.slug) && way[1].contains("#Svc" + (sid * 256 + 7) + "-")) put(s, "box", String.valueOf(sid)); }
        };
        return it;
    }
    private static final int[] SPOTIFY = { 12, 9 };
    /** The account numbers seen for each of the two. */
    private final Map<Integer, String> spotify = new java.util.concurrent.ConcurrentHashMap<Integer, String>();

    /** Sonos refuses the playlist as a whole: its songs, the way the guests' ones are added. */
    private List<String[]> songs(String ip, Service s, Subsonic.Entry e, boolean shuffle) throws Exception {
        List<Song> l = new ArrayList<Song>();
        for (Smapi.Found f : api(s).browse(e.id, ServiceLists.MAX, true)) if (!f.folder) add(l, s, "deezer".equals(s.slug) ? f.id.replaceAll(".*?(\\d+)\\D*$", "$1") : f.id, f.title, f.artist, f.mime);
        Journal.i("Lists", s.name + ": refused as a whole, " + l.size() + " songs one by one");
        if (l.isEmpty()) throw new Exception(T.t("aucune chanson ici"));
        if (shuffle) l.add(0, l.remove(new java.util.Random().nextInt(l.size())));
        boolean unknown = s.sn.length() == 0;
        int form = -1;
        for (int i = 0; i < Math.min(3, l.size()) && form < 0; i++) {       // one song may be missing from the catalogue
            try { form = write(ip, l.get(i), 1); for (; i > 0; i--) l.remove(0); }
            catch (Poller.QueueRefused no) { if (i == 2 || i == l.size() - 1) throw new Exception(T.t("Sonos refuse cette musique. Vérifie que ce service est bien dans ton app Sonos : ") + s.name); }
        }
        if (unknown && s.sn.length() > 0) {                                 // the account number is known now: the whole playlist at once
            String[] w = ServiceLists.way(s.sid, s.sn, e);
            boolean whole = true;
            try { SonosClient.append(ip, w[0], w[1]); } catch (SonosClient.HttpError no) { whole = false; }
            if (whole) {
                try { SonosClient.removeFirst(ip); } catch (SonosClient.HttpError no) { Journal.w("Lists", no); }     // heard twice, nothing worse
                return null;
            }
            form = 0;
        }
        List<String[]> out = new ArrayList<String[]>();
        for (Song g : l) {
            List<String[]> f = forms(g);
            String[] w = f.get(Math.min(form, f.size() - 1));
            out.add(new String[] { w[0], meta(w[1], g.title, num(w[2], s.type())) });
        }
        return out;
    }

    // ------------------------------------------------------------------ search

    /** Searches in every service open to the guests, or in {@code only} (its slug). A song found twice is kept once. */
    public Result search(final String q, String only, int max) {
        Result out = new Result();
        List<Service> in = new ArrayList<Service>();
        for (Service s : ready()) if (only.length() == 0 || only.equals(s.slug)) {
            if (s.shared() ? playing.startsWith("x-file-cifs:") || playing.startsWith("x-smb:") || playing.startsWith("x-sonos-smb:") : s.local() ? fromServer(playing) : playing.contains("sid=" + s.sid + "&")) in.add(0, s); else in.add(s);       // the service that plays comes first
        }
        List<Future<List<Song>>> f = new ArrayList<Future<List<Song>>>();
        for (final Service s : in) f.add(pool.submit(new Callable<List<Song>>() { @Override public List<Song> call() throws Exception { return searchIn(s, q, 8); } }));
        long end = System.nanoTime() + 8000000000L;
        List<List<Song>> found = new ArrayList<List<Song>>();
        for (int i = 0; i < in.size(); i++) {
            try { found.add(f.get(i).get(Math.max(1, end - System.nanoTime()), TimeUnit.NANOSECONDS)); }
            catch (Exception e) {
                f.get(i).cancel(true);
                out.failed.add(in.get(i).name);
                Throwable c = e.getCause() == null ? e : e.getCause();
                Journal.w("Services", in.get(i).name + " search: " + (c.getMessage() == null ? c.getClass().getSimpleName() : c.getMessage()));
                if (c instanceof Smapi.Fault && ((Smapi.Fault) c).auth() || c instanceof Subsonic.No && ((Subsonic.No) c).login) { put(in.get(i), "bad", "1"); refresh(); }
            }
        }
        Set<String> keys = new HashSet<String>();
        for (int r = 0; r < 8; r++) for (List<Song> l : found) {
            if (r >= l.size() || out.songs.size() >= max) continue;
            Song g = l.get(r);
            if (keys.add(plain(g.title) + "|" + plain(firstArtist(g.artist)))) out.songs.add(g);
        }
        return out;
    }

    /** The song of the history again: same title and artist, else null. */
    public Song find(String title, String artist) {
        List<Song> l = search((title + " " + firstArtist(artist)).trim(), "", 20).songs;
        String t = plain(title), a = plain(firstArtist(artist));
        for (Song g : l) if (plain(g.title).equals(t) && plain(g.artist).contains(a)) return g;
        for (Song g : l) if (a.length() > 0 && plain(g.artist).contains(a) && (plain(g.title).startsWith(t) || t.startsWith(plain(g.title)))) return g;
        return null;
    }

    static String firstArtist(String a) { return a.split(",|;| feat\\.? | & | ft\\.? ")[0]; }
    static String plain(String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        return n.length() == 0 ? s.trim() : n;
    }

    private List<Song> searchIn(Service s, String q, int max) throws Exception {
        List<Song> out = new ArrayList<Song>();
        if (s.local()) {
            Subsonic v = server;
            if (v == null) return out;
            for (Subsonic.Track t : v.search(q, max)) { add(out, s, t.id, t.title, t.artist, t.type); out.get(out.size() - 1).own = t; }
        } else if (s.shared()) {
            for (Subsonic.Track t : SonosLibrary.search(ip, q, max)) { add(out, s, t.id, t.title, t.artist, ""); out.get(out.size() - 1).own = t; }
        } else if ("deezer".equals(s.slug)) {
            JSONArray a = new JSONObject(Smapi.http(DEEZER + "?limit=" + max + "&q=" + Smapi.enc(q), null, null)).optJSONArray("data");
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i), w = o.optJSONObject("artist");
                if (o.optBoolean("readable", true)) add(out, s, o.optString("id"), o.optString("title"), w == null ? "" : w.optString("name"), "");
            }
        } else if ("apple".equals(s.slug)) {
            String cc = Locale.getDefault().getCountry();
            JSONArray a = new JSONObject(Smapi.http(ITUNES + "?media=music&entity=song&limit=" + max + "&country=" + (cc.length() == 2 ? cc : "US") + "&term=" + Smapi.enc(q), null, null)).optJSONArray("results");
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (o.optBoolean("isStreamable", true)) add(out, s, o.optString("trackId"), o.optString("trackName"), o.optString("artistName"), "");
            }
        } else {
            for (Smapi.Found g : api(s).search(q, max)) add(out, s, g.id, g.title, g.artist, g.mime);
        }
        return out;
    }
    static String DEEZER = "https://api.deezer.com/search", ITUNES = "https://itunes.apple.com/search";

    private static void add(List<Song> l, Service s, String id, String title, String artist, String mime) {
        if (id.length() == 0 || title.length() == 0) return;
        Song g = new Song();
        g.service = s; g.id = id; g.title = title; g.artist = artist; g.mime = mime;
        l.add(g);
    }

    // ------------------------------------------------------------------ into the Sonos queue

    /** Writes the song at a place of the queue of the speaker; when its service is refused, the same song from another one. */
    void enqueue(String ip, Song g, int pos) throws Exception {
        try { write(ip, g, pos); g.service.lastNo = ""; return; }
        catch (Poller.QueueRefused no) {
            Service s = g.service;
            if (s.lastNo.length() > 0 && !s.lastNo.equals(g.id) && !s.local() && !s.shared()) {        // two songs in a row: not the song, the account
                put(s, "gone", s.sid + "," + s.sn);
                put(s, "acc", "");
                s.sn = ""; s.lastNo = "";
                refresh();
                Journal.i("Services", s.name + ": two songs refused, taken as removed from Sonos");
            } else s.lastNo = g.id;
            String t = plain(g.title), a = plain(firstArtist(g.artist));
            for (Service o : ready()) if (o != s) try {
                for (Song b : searchIn(o, g.title + " " + firstArtist(g.artist), 5)) {
                    if (!plain(b.title).equals(t) || !plain(b.artist).contains(a)) continue;
                    write(ip, b, pos);
                    Journal.i("Services", s.name + ": song refused, taken from " + o.name);
                    return;
                }
            } catch (Exception e) { Journal.w("Services", o.name + " instead: " + e.getMessage()); }
            throw no;
        }
    }

    /** Returns which of the {@link #forms} was accepted. */
    private int write(String ip, Song g, int pos) throws Exception {
        Service s = g.service;
        if (s.local()) {
            Subsonic v = server;
            try { if (v != null && g.own != null) { SonosClient.addToQueueAt(ip, v.uri(g.own), v.meta(g.own), pos); return 0; } }
            catch (SonosClient.HttpError e) { Journal.w("Services", "Navidrome: song refused, " + e.getMessage()); }
            throw new Poller.QueueRefused(T.t("Sonos ne peut pas lire ce morceau depuis ton serveur."));
        }
        if (s.shared()) {
            try { SonosClient.addToQueueAt(ip, g.own.uri, g.own.meta, pos); return 0; }
            catch (SonosClient.HttpError e) { Journal.w("Services", "library: song refused, " + e.getMessage()); }
            throw new Poller.QueueRefused(T.t("Sonos ne peut pas lire ce morceau de la bibliothèque."));
        }
        List<String[]> forms = forms(g);
        SonosClient.HttpError no = null;
        for (int i = 0; i < forms.size(); i++) {
            String[] f = forms.get(i);
            try {
                SonosClient.addToQueueAt(ip, f[0], meta(f[1], g.title, num(f[2], s.type())), pos);
                if (s.sn.length() == 0) try {                     // Sonos wrote the account number itself: kept for next time
                    List<SonosClient.Item> l = SonosClient.browse(ip, "Q:0", pos - 1, 1);
                    if (!l.isEmpty()) learn(l.get(0).uri, false);
                } catch (Exception ignored) { Journal.w("Services", ignored); }
                return i;
            } catch (SonosClient.HttpError e) {
                if (!e.getMessage().contains("800")) throw e;     // 800: this song or this account is refused
                no = e;
            }
        }
        Journal.w("Services", s.name + ": song refused, " + (no == null ? "" : no.getMessage()));
        throw new Poller.QueueRefused(T.t("Sonos refuse ce morceau. Essaie un autre résultat, ou demande à l'hôte de vérifier que ce service est bien dans son app Sonos : ") + s.name);
    }

    /** The ways to write a song, the likeliest first: address, item id, type of the service. */
    private static List<String[]> forms(Song g) throws Exception {
        Service s = g.service;
        String type = String.valueOf(s.type());
        List<String[]> forms = new ArrayList<String[]>();
        if ("spotify".equals(s.slug)) {
            String e = Smapi.enc(g.id);
            forms.add(new String[] { e, "00032020" + e, type });
            for (int sid : SPOTIFY) if (sid != s.sid) forms.add(new String[] { e, "00032020" + e, String.valueOf(sid * 256 + 7) });
        }
        else if ("deezer".equals(s.slug)) forms.add(new String[] { "track-" + g.id, "00032020track-" + g.id, type });
        else if ("apple".equals(s.slug)) forms.add(new String[] { "song%3a" + g.id, "10032020song%3a" + g.id, type });
        else {
            // The others are written with the account number. Never seen: Sonos is left to find it, then it is tried out.
            String e = Smapi.enc(g.id);
            if (s.sn.length() > 0) {
                if (kind(g).length > 0) forms.add(new String[] { full(g, e, s.sn), "00032020" + e, type });
                forms.add(new String[] { "soco://0fffffff" + e + "?sid=" + s.sid + "&sn=" + s.sn, "0fffffff" + e, type });
            }
            forms.add(new String[] { e, "00032020" + e, type });
            if (s.sn.length() == 0) for (int n = 1; n <= 20; n++) forms.add(kind(g).length > 0 ? new String[] { full(g, e, String.valueOf(n)), "00032020" + e, type }
                    : new String[] { "soco://0fffffff" + e + "?sid=" + s.sid + "&sn=" + n, "0fffffff" + e, type });
        }
        return forms;
    }

    /** How Sonos writes the address, by type of sound: prefix, ending; empty when the type is unknown. */
    private static String[] kind(Song g) {
        String m = g.mime.toLowerCase(Locale.ROOT);
        if (m.contains("mpegurl")) return new String[] { "x-sonosapi-hls-static:", "" };
        if (m.contains("flac")) return new String[] { "x-sonos-http:", ".flac" };
        if (m.contains("mp4") || m.contains("aac") || m.contains("m4a")) return new String[] { "x-sonos-http:", ".mp4" };
        if (m.contains("mpeg") || m.contains("mp3")) return new String[] { "x-sonos-http:", ".mp3" };
        return new String[0];
    }
    private static String full(Song g, String e, String sn) { return kind(g)[0] + e + kind(g)[1] + "?sid=" + g.service.sid + "&flags=8232&sn=" + sn; }

    private static String meta(String item, String title, int type) {
        return "<DIDL-Lite xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\" "
                + "xmlns:r=\"urn:schemas-rinconnetworks-com:metadata-1-0/\" xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\">"
                + "<item id=\"" + item + "\" parentID=\"-1\" restricted=\"true\"><dc:title>" + SonosClient.escape(title)
                + "</dc:title><upnp:class>object.item.audioItem.musicTrack</upnp:class><desc id=\"cdudn\" nameSpace=\"urn:schemas-rinconnetworks-com:metadata-1-0/\">SA_RINCON"
                + type + "_X_#Svc" + type + "-0-Token</desc></item></DIDL-Lite>";
    }
}
