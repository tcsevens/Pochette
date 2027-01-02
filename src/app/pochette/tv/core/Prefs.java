package app.pochette.tv.core;

import app.pochette.tv.ui.NowPlayingView;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private final SharedPreferences p;

    public Prefs(Context c) {
        p = c.getSharedPreferences("pochette", Context.MODE_PRIVATE);
        if (p.contains("sp_id") || p.contains("sp_refresh")) {          // the Spotify link of older versions (up to 1.3.9): its keys do not stay on the TV
            SharedPreferences.Editor e = p.edit();
            for (String k : OLD_SPOTIFY) e.remove(k);
            e.apply();
        }
    }
    static final String[] OLD_SPOTIFY = {"sp_id", "sp_access", "sp_exp", "sp_refresh", "sp_scope", "sp_state", "sp_ver", "sp_last", "sp_on"};

    /** Default rooms (UUIDs, comma separated; an old single "followed speaker" reads as one). Empty = automatic. */
    public java.util.List<String> defaultRooms() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        for (String u : p.getString("room", "").split(",")) if (u.trim().length() > 0) out.add(u.trim());
        return out;
    }
    public boolean isDefaultRoom(String uuid) { return defaultRooms().contains(uuid); }
    /** Stars or unstars a room. */
    public void toggleDefaultRoom(String uuid) {
        java.util.List<String> l = defaultRooms();
        if (!l.remove(uuid)) l.add(uuid);
        StringBuilder sb = new StringBuilder();
        for (String u : l) { if (sb.length() > 0) sb.append(','); sb.append(u); }
        p.edit().putString("room", sb.toString()).apply();
    }

    /** Guest Wi-Fi shown to guests as a QR code (stored on this TV only). */
    public String wifiSsid() { return p.getString("wifi_ssid", ""); }
    public String wifiPass() { return p.getString("wifi_pass", ""); }
    public void wifi(String ssid, String pass) { p.edit().putString("wifi_ssid", ssid).putString("wifi_pass", pass).apply(); }
    /** Where the guest Wi-Fi QR code stays on screen: 0 nowhere, 1 in the menu, 2 bottom-left corner, 3 bottom-right corner. */
    public int wifiShow() { int v = p.getInt("wifi_show", 1); return v > 1 ? 1 : v; }   // 0 hidden, 1 menu button (default once set up; also the corners of older versions)
    public void wifiShow(int v) { p.edit().putInt("wifi_show", v).apply(); }
    /** QR payload of the guest Wi-Fi when it is set up, else "". */
    public String wifiPayload() { return wifiSsid().length() > 0 ? WifiQr.payload(wifiSsid(), wifiPass()) : ""; }

    public boolean wifiOffer() { return p.getBoolean("wifi_offer", true); }
    public void wifiOffer(boolean v) { p.edit().putBoolean("wifi_offer", v).apply(); }
    /** The QR payload to join the guest network, or "" when none is set up or offering is off. */
    public String wifiQr() { return wifiOffer() && wifiSsid().length() > 0 ? WifiQr.payload(wifiSsid(), wifiPass()) : ""; }
    /** Secret of the shared-queue link: stable, so a guest can keep the link; renewing it cuts old links. */
    public String queueToken() {
        String t = p.getString("queue_token", "");
        if (t.length() == 0) { t = newToken(); p.edit().putString("queue_token", t).apply(); }
        return t;
    }
    public void renewQueueToken() { p.edit().putString("queue_token", newToken()).apply(); }
    private static String newToken() { return Long.toString(Math.abs(new java.util.Random().nextLong()), 36).substring(0, 8); }
    /** Keep the shared-queue page up whenever Pochette is open, so saved links work. */
    public boolean queueKeep() { return p.getBoolean("queue_keep", true); }
    /** « File » in the bottom bar, as soon as a music service is ready. */
    public boolean queueButton() { return p.getBoolean("queue_btn", true); }
    public void queueButton(boolean v) { p.edit().putBoolean("queue_btn", v).apply(); }
    /** The shared queue's code always on the music screen: 0 hidden, 1 top right (under the clock), 2 bottom right. */
    public int queuePos() { return p.getInt("queue_pos", 0); }
    public void queuePos(int v) { p.edit().putInt("queue_pos", v).apply(); if (v > 0) p.edit().putInt("queue_pos_last", v).apply(); }
    /** Where it goes when turned on with OK held on « File » (top right the first time). */
    public int queuePosLast() { return p.getInt("queue_pos_last", 1); }
    public long getLong(String k, long d) { return p.getLong(k, d); }
    public void putLong(String k, long v) { p.edit().putLong(k, v).apply(); }
    public boolean queueShow() { return queuePos() > 0; }
    public void queueKeep(boolean v) { p.edit().putBoolean("queue_keep", v).apply(); }
    public String manualIp() { return p.getString("manual_ip", ""); }
    public void manualIp(String v) { p.edit().putString("manual_ip", v).apply(); }

    public String lastIp() { return p.getString("last_ip", ""); }
    public void lastIp(String v) { p.edit().putString("last_ip", v).apply(); }

    /** Display style: 0 Classic, 1 Illustrated, 2 Lyrics (the old "Immersif" was removed; old saved values are mapped). */
    public int mode() {
        if (p.getInt("mode_v", 0) >= 2) return Math.max(0, Math.min(4, p.getInt("mode2", 0)));
        int old = p.getInt("mode", 0);
        return old == 2 ? 1 : old == 3 ? 2 : 0;
    }
    public void mode(int v) { p.edit().putInt("mode2", v).putInt("mode_v", 2).apply(); }


    /** 0 = word-by-word karaoke, 1 = line by line, 2 = off. */
    public int lyricsMode() { return p.getInt("lyrics_mode", p.getBoolean("lyrics", true) ? 0 : 2); }
    public void lyricsMode(int v) { p.edit().putInt("lyrics_mode", v).apply(); }

    /** Colour of the sung part in the karaoke lyrics (index into NowPlayingView.KARAOKE_COLORS, 0 = green). */
    public int karaokeColor() { int v = p.getInt("karaoke_color", 0); return v >= 0 && v < NowPlayingView.KARAOKE_COLORS.length ? v : 0; }
    public void karaokeColor(int v) { p.edit().putInt("karaoke_color", v).apply(); }

    /** 0 = black, 1 = album colour, 2 = marbled, 3 = picture disc. */
    public int vinylStyle() { int v = p.getInt("vinyl_style", 1); return v >= 0 && v <= 2 ? v : 1; }
    public void vinylStyle(int v) { p.edit().putInt("vinyl_style", v).apply(); }

    /** Lyrics view without lyrics: 0 = grande pochette, 1 = pochette + vinyle. */
    public int noLyricsStyle() { return p.getInt("no_lyrics", 1); }
    public void noLyricsStyle(int v) { p.edit().putInt("no_lyrics", v).apply(); }

    /** Last music played (to resume it with Play, even after the soundbar switched to TV). */
    public String lastUri() { return p.getString("last_uri", ""); }
    public String lastMeta() { return p.getString("last_meta", ""); }
    public int lastTrack() { return p.getInt("last_track", 0); }
    public int lastPos() { return p.getInt("last_pos", 0); }
    public String lastCoord() { return p.getString("last_coord", ""); }
    public void saveLast(String uri, String meta, int track, int pos, String coord) {
        p.edit().putString("last_uri", uri).putString("last_meta", meta).putInt("last_track", track)
                .putInt("last_pos", pos).putString("last_coord", coord).apply();
    }

    /** Without UPnP: name of what played last (a favourite or Sonos playlist, matched by name when resuming). */
    public String lastWsName() { return p.getString("last_ws_name", ""); }
    public void saveLastWs(String name, String coord) {
        p.edit().putString("last_ws_name", name).putString("last_coord", coord).apply();
    }

    public boolean resumeOnOpen() { return p.getBoolean("resume_open", false); }
    public void resumeOnOpen(boolean v) { p.edit().putBoolean("resume_open", v).apply(); }

    /** Menu opacity: 0 = very transparent, 1 = medium, 2 = almost opaque. */
    /** Burn-in protection for OLED screens (on by default). */
    public boolean burnIn() { return p.getBoolean("burn_in", true); }
    public void burnIn(boolean v) { p.edit().putBoolean("burn_in", v).apply(); }

    /** How much the screen is darkened, 0 (normal) to 10 (darkest): a black veil over the background and the music screen. */
    public int dim() { return p.getInt("dim", 0); }
    public void dim(int v) { p.edit().putInt("dim", v).apply(); }
    /** Controller bar transparency, 0 (most solid) to 10 (see-through); 2 = 20 % by default. */
    public int stripTransparency() { return Math.max(0, Math.min(10, p.getInt("strip_transp", 2))); }
    public void stripTransparency(int v) { p.edit().putInt("strip_transp", v).apply(); }
    /** Times the "UPnP is switched off" warning was shown (at most 2, back to 0 when UPnP answers). */
    public int upnpWarnCount() { return p.getInt("upnp_warn", 0); }
    public void upnpWarnCount(int v) { p.edit().putInt("upnp_warn", v).apply(); }

    /** "Up next" titles shown in the player bar: 0 (none) to 3. */
    public int upNextMax() { return p.getInt("upnext_max", 3); }
    public void upNextMax(int v) { p.edit().putInt("upnext_max", Math.max(0, Math.min(3, v))).apply(); }

    public int stripSec() { return p.getInt("strip_sec", 10); }
    public void stripSec(int v) { p.edit().putInt("strip_sec", v).apply(); }
    /** Menu transparency, 0 (almost opaque) to 10. Older builds stored three levels under another key. */
    public int menuTransparency() {
        if (p.contains("menu_transp")) return p.getInt("menu_transp", 3);
        int[] fromOld = {7, 3, 0};
        return fromOld[Math.max(0, Math.min(2, p.getInt("menu_opacity", 1)))];
    }
    public void menuTransparency(int v) { p.edit().putInt("menu_transp", v).apply(); }

    /** Lyrics offset in ms (positive = lyrics later). */
    public int lyricsOffset() { return p.getInt("lyrics_offset", 0); }
    public void lyricsOffset(int v) { p.edit().putInt("lyrics_offset", v).apply(); }

    public java.util.List<Ambiance> ambiances() {
        if (!p.getBoolean("amb_reset_v3", false)) {   // one-time clean start: the ready-made models are gone
            p.edit().remove("ambiances").putBoolean("amb_reset_v3", true).putBoolean("amb_vol_v2", true).apply();
        }
        java.util.List<Ambiance> l = Ambiance.decode(p.getString("ambiances", ""));
        if (!p.getBoolean("amb_vol_v2", false)) {
            // Default volume is now "unchanged": reset the old built-in numbers (30/20/35 %) that were never chosen by hand.
            boolean any = false;
            for (Ambiance a : l) {
                if (a.preset && (a.volume == 30 || a.volume == 20 || a.volume == 35)) { a.volume = -1; any = true; }
            }
            if (any) p.edit().putString("ambiances", Ambiance.encode(l)).putBoolean("amb_vol_v2", true).apply();
            else p.edit().putBoolean("amb_vol_v2", true).apply();
        }
        return l;
    }
    public void ambiances(java.util.List<Ambiance> l) { p.edit().putString("ambiances", Ambiance.encode(l)).apply(); }

    /** Screen theme (Ambiance.T_*) and the name shown with it. */
    public int theme() { return p.getInt("theme", 0); }
    public String themeName() { return p.getString("theme_name", ""); }
    public long themeAt() { return p.getLong("theme_at", 0); }
    public void theme(int t, String name) {
        p.edit().putInt("theme", t).putString("theme_name", name).putLong("theme_at", System.currentTimeMillis()).apply();
    }


    /** The New Year's Eve countdown (December 31, from 23:00). */
    /** Fictitious players in The Infiltrators lobby (▲): off unless turned on in Settings › Advanced, for testing. */
    public boolean bots() { return p.getBoolean("bots", false); }
    public void bots(boolean v) { p.edit().putBoolean("bots", v).apply(); }
    /** Remote mode: turned on by itself 30 s after music is launched from Pochette (off by default). */
    public boolean remoteAuto() { return p.getBoolean("remote_auto", false); }
    public void remoteAuto(boolean v) { p.edit().putBoolean("remote_auto", v).apply(); }
    /** Remote mode: the small mark on screen while it is on. */
    public boolean remoteBadge() { return p.getBoolean("remote_badge", true); }
    public void remoteBadge(boolean v) { p.edit().putBoolean("remote_badge", v).apply(); }
    public boolean newYear() { return p.getBoolean("newyear", true); }
    public void newYear(boolean v) { p.edit().putBoolean("newyear", v).apply(); }

    public boolean showClock() { return p.getBoolean("clock", true); }
    public void showClock(boolean v) { p.edit().putBoolean("clock", v).apply(); }

    /** The quick guide has been shown once (it stays reachable from Settings). */
    /** Number of the last page of news shown. */
    public int newsSeen() { return p.getInt("news_seen", 0); }
    public void newsSeen(int v) { p.edit().putInt("news_seen", v).apply(); }
    public boolean guideSeen() { return p.getBoolean("guide_seen", false); }
    public void guideSeen(boolean v) { p.edit().putBoolean("guide_seen", v).apply(); }

    // Weather mode (Open-Meteo; place typed in Settings, else found from the IP address)
    public String weatherCity() { return p.getString("wx_city", ""); }
    public String weatherLat() { return p.getString("wx_lat", ""); }
    public String weatherLon() { return p.getString("wx_lon", ""); }
    /** Fixes the place; empty strings go back to the automatic (IP) place. */
    public void weatherPlace(String city, String lat, String lon) { p.edit().putString("wx_city", city).putString("wx_lat", lat).putString("wx_lon", lon).apply(); }
    public String weatherAutoLat() { return p.getString("wx_alat", ""); }
    public String weatherAutoLon() { return p.getString("wx_alon", ""); }
    public String weatherAutoCity() { return p.getString("wx_acity", ""); }
    public long weatherAutoAt() { return p.getLong("wx_aat", 0); }
    public void weatherAuto(String lat, String lon, String city) { p.edit().putString("wx_alat", lat).putString("wx_alon", lon).putString("wx_acity", city).putLong("wx_aat", System.currentTimeMillis()).apply(); }
    /** 0 = by country, 1 = Celsius, 2 = Fahrenheit. */
    public int weatherUnits() { return Math.max(0, Math.min(2, p.getInt("wx_units", 0))); }
    public void weatherUnits(int v) { p.edit().putInt("wx_units", v).apply(); }
    /** Index into Weather.REFRESH_MIN. */
    public int weatherRefresh() { return Math.max(0, Math.min(Weather.REFRESH_MIN.length - 1, p.getInt("wx_refresh", 2))); }
    public void weatherRefresh(int v) { p.edit().putInt("wx_refresh", v).apply(); }
    public boolean weatherCard() { return p.getBoolean("wx_card", false); }
    public void weatherCard(boolean v) { p.edit().putBoolean("wx_card", v).apply(); }

    /** Index into KitchenTimer.MINUTES of the last duration used. */
    public int timerIdx() { return Math.max(0, Math.min(app.pochette.tv.core.KitchenTimer.MINUTES.length - 1, p.getInt("kt_idx", 2))); }
    public int timerMin() { return Math.max(1, Math.min(240, p.getInt("kt_min", 10))); }
    public void timerMin(int v) { p.edit().putInt("kt_min", Math.max(1, Math.min(240, v))).apply(); }
    public void timerIdx(int v) { p.edit().putInt("kt_idx", v).apply(); }

    public SharedPreferences raw() { return p; }

    public boolean hintShown() { return p.getBoolean("hint", false); }
    public void hintShown(boolean v) { p.edit().putBoolean("hint", v).apply(); }

    // game settings
    public int gameInt(String k, int d) { return p.getInt("g_" + k, d); }
    public void setGameInt(String k, int v) { p.edit().putInt("g_" + k, v).apply(); }
    /** A saved game in progress ("" = none), per game ("m0".."m2" music games, "p4".."p6" party games). */
    public String savedGame(String k) { return p.getString("save_" + k, ""); }
    public void savedGame(String k, String v) { p.edit().putString("save_" + k, v == null ? "" : v).apply(); }
    public String gameFav() { return p.getString("g_fav", ""); }
    public void gameFav(String v) { p.edit().putString("g_fav", v).apply(); }
    /** Ambiance favourite of « Les Consiglieri » ("" = no music). One per pack, Mafia only for now. */
    public String consiglieriFav() { return p.getString("g_cfav", ""); }
    public void consiglieriFav(String v) { p.edit().putString("g_cfav", v).apply(); }

    /** Playlist of one game ("m0".."m2" music games, "t_ID" a theme of The Infiltrators); "" = none chosen. */
    public String fav(String game) {
        if (p.contains("g_fav_" + game)) return p.getString("g_fav_" + game, "");
        return game.equals("t_mafia") ? consiglieriFav() : "";      // the Mafia had its own before; the others start empty
    }
    /** Order of the theme tiles of The Infiltrators: theme ids, comma separated. */
    /** Owner's order of the Sonos favourites (keys, one per line); new favourites come last. */
    /** Playlists: the service it opens on ("" = all of them), the order of the services (one per line), its page of presentation. */
    public String plFirst() { return p.getString("pl_first", ""); }
    public void plFirst(String v) { p.edit().putString("pl_first", v).apply(); }
    public String plOrder() { return p.getString("pl_order", ""); }
    public void plOrder(String v) { p.edit().putString("pl_order", v).apply(); }
    public boolean plSeen() { return p.getBoolean("pl_seen", false); }
    public void plSeen(boolean v) { p.edit().putBoolean("pl_seen", v).apply(); }
    /** Installed since the section is called Playlists: it never was « Favoris » here. */
    /** The page that tells what the circle of Apple Music holds was shown. */
    public boolean appleSeen() { return p.getBoolean("pl_apple_seen", false); }
    public void appleSeen(boolean v) { p.edit().putBoolean("pl_apple_seen", v).apply(); }
    public boolean plOnly() { return p.getBoolean("pl_only", false); }
    public void plOnly(boolean v) { p.edit().putBoolean("pl_only", v).apply(); }
    /** Sonos Radio among the services of Playlists. */
    public String favOrder() { return p.getString("fav_order", ""); }
    public void favOrder(String v) { p.edit().putString("fav_order", v).apply(); }
    public String themeOrder() { return p.getString("g_torder", ""); }
    public void themeOrder(String v) { p.edit().putString("g_torder", v).apply(); }

    public void fav(String game, String v) { p.edit().putString("g_fav_" + game, v).apply(); }

    /** Rooms where the games play (music and beeps), room UUIDs; empty = the rooms already playing. Shared by every game. */
    public java.util.List<String> gameRooms() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        for (String u : p.getString("g_rooms", "").split(",")) if (u.length() > 0) out.add(u);
        return out;
    }
    public void gameRooms(java.util.List<String> v) {
        StringBuilder b = new StringBuilder();
        for (String u : v) { if (b.length() > 0) b.append(','); b.append(u); }
        p.edit().putString("g_rooms", b.toString()).apply();
    }

    /** 0 = follow the system, 1 = French, 2 = English, 3 = Spanish. */
    public int lang() { return p.getInt("lang", 0); }
    public void lang(int v) { p.edit().putInt("lang", v).apply(); }
}
