package app.pochette.tv.sonos;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One music service seen through SMAPI, the interface every service of Sonos has: asks for the page where the owner
 * authorises it, then searches in the service itself. The keys stay on this TV and are never written to the log.
 */
final class Smapi {
    static final String NS = "http://www.sonos.com/Services/1.1";

    /** An error told by the service. */
    static final class Fault extends Exception {
        final String code, body;
        Fault(String c, String text, String b) { super(c + (text.length() > 0 ? " : " + text : "")); code = c; body = b; }
        /** The authorisation is no longer accepted: the owner has to give it again. */
        boolean auth() { return Pattern.compile("AuthToken|TokenInvalid|LoginInvalid|LoginUnauthorized|LoginDisabled|NotAuthorized|SessionIdInvalid").matcher(code).find(); }
    }

    /** Told when the service gave new keys, to be kept. */
    interface Keys { void changed(String token, String key); }

    static final class Found { String id = "", title = "", artist = "", mime = "", type = "", art = ""; boolean folder; }

    private final String auth, uri, household, device, descriptor;
    private final Keys keys;
    private String token, key;
    private String linkCode = "", linkDevice = "", category = "";

    /** {@code descriptor}: the service's own entry in the list of the speaker. */
    Smapi(String descriptor, String household, String device, String token, String key, Keys keys) {
        this.descriptor = descriptor; this.household = household; this.device = device;
        this.token = token; this.key = key; this.keys = keys;
        String u = SonosClient.attr(descriptor.substring(0, descriptor.indexOf('>')), "SecureUri");
        uri = u == null ? "" : SonosClient.unescape(u);
        Matcher a = Pattern.compile("<Policy\\b([^>]*)>").matcher(descriptor);
        String t = a.find() ? SonosClient.attr(a.group(1), "Auth") : null;
        auth = t == null ? "" : t;
    }

    synchronized boolean linked() { return token.length() > 0; }
    /** The code to type on the service's page, when it asks for one ("" = none, or too long to be typed). */
    synchronized String code() { return linkCode.length() < 12 ? linkCode : ""; }

    /** Asks the service for a new authorisation page. */
    synchronized String askLink() throws Exception {
        String r;
        if ("DeviceLink".equals(auth)) r = call("getDeviceLinkCode", arg("householdId", household), false);
        else if ("AppLink".equals(auth)) r = SonosClient.tag(call("getAppLink", arg("householdId", household) + arg("hardware", "TV") + arg("osVersion", "Android")
                + arg("sonosAppName", "Pochette") + arg("callbackPath", ""), false), "authorizeAccount");
        else throw new Exception("authorisation of type " + auth);
        String u = text(r, "regUrl");
        linkCode = text(r, "linkCode");
        linkDevice = text(r, "linkDeviceId");
        if (!u.startsWith("https://") || linkCode.length() == 0) throw new Exception("no authorisation page in the answer");
        return u;
    }

    /** Asks whether the owner has said yes: true, or false for "not yet". */
    synchronized boolean poll() throws Exception {
        // linkDeviceId is optional: sent as received, else left out, else the speaker's own number
        String[] ids = linkDevice.length() > 0 ? new String[] { linkDevice } : new String[] { "", device };
        Fault last = null;
        for (String d : ids) {
            try {
                String r = call("getDeviceAuthToken", arg("householdId", household) + arg("linkCode", linkCode) + (d.length() > 0 ? arg("linkDeviceId", d) : ""), false);
                String t = text(r, "authToken");
                if (t.length() > 0) { token = t; key = text(r, "privateKey"); keys.changed(token, key); return true; }
            } catch (Fault f) { last = f; }
        }
        if (last == null || (last.code + " " + last.getMessage() + " " + text(last.body, "SonosError")).contains("NOT_LINKED") || "5".equals(text(last.body, "SonosError"))) return false;
        throw last;
    }

    List<Found> search(String term, int max) throws Exception {
        String r = call("search", arg("id", category("tracks")) + arg("term", term) + arg("index", "0") + arg("count", String.valueOf(max)), true);
        Matcher m = Pattern.compile("<(?:[\\w-]+:)?mediaMetadata\\b[^>]*>(.*?)</(?:[\\w-]+:)?mediaMetadata>", Pattern.DOTALL).matcher(r);
        List<Found> out = new ArrayList<Found>();
        while (m.find() && out.size() < max) {
            Found s = new Found();
            s.id = text(m.group(1), "id");
            s.title = text(m.group(1), "title");
            s.artist = text(m.group(1), "artist");
            s.mime = text(m.group(1), "mimeType");
            if (s.id.length() > 0 && s.title.length() > 0) out.add(s);
        }
        return out;
    }

    /** The service is one the owner can link an account to (its items are then signed another way). */
    boolean linkable() { return auth.endsWith("Link"); }

    /** What a folder of the service holds, folders and items, in its order; no account. */
    List<Found> browse(String id, int max) throws Exception { return browse(id, max, false); }
    /** {@code own}: with the account of the owner. */
    List<Found> browse(String id, int max, boolean own) throws Exception {
        List<Found> out = new ArrayList<Found>();
        while (out.size() < max) {
            String r = call("getMetadata", arg("id", id) + arg("index", String.valueOf(out.size())) + arg("count", "100"), own);
            List<Found> l = entries(r);
            out.addAll(l);
            int total = 0;
            try { total = Integer.parseInt(text(r, "total")); } catch (Exception ignored) { /* not told: one page */ }
            if (l.isEmpty() || out.size() >= total) break;
        }
        return out;
    }

    /** The radio stations found for some words; no account. */
    List<Found> stations(String term, int max) throws Exception {
        return entries(call("search", arg("id", category("stations", "radios", "radio", "programs", "all", "")) + arg("term", term) + arg("index", "0") + arg("count", String.valueOf(max)), false));
    }

    private static List<Found> entries(String r) {
        Matcher m = Pattern.compile("<(?:[\\w-]+:)?(mediaCollection|mediaMetadata)\\b[^>]*>(.*?)</(?:[\\w-]+:)?\\1>", Pattern.DOTALL).matcher(r);
        List<Found> out = new ArrayList<Found>();
        while (m.find()) {
            Found s = new Found();
            s.folder = m.group(1).equals("mediaCollection");
            s.id = text(m.group(2), "id");
            s.title = text(m.group(2), "title");
            s.type = text(m.group(2), "itemType");
            s.artist = text(m.group(2), "artist");
            s.art = text(m.group(2), "albumArtURI");
            s.mime = text(m.group(2), "mimeType");
            if (s.id.length() > 0 && s.title.length() > 0) out.add(s);
        }
        return out;
    }

    /** The service's own name for a search category, from its presentation map: the first one wanted that it has ("" = any). */
    private String category(String... wanted) throws Exception {
        synchronized (this) { if (category.length() > 0) return category; }
        Matcher p = Pattern.compile("<PresentationMap\\b([^>]*)>").matcher(descriptor);
        String u = p.find() ? SonosClient.attr(p.group(1), "Uri") : null;
        if (u == null) {
            Matcher m = Pattern.compile("<Manifest\\b([^>]*)>").matcher(descriptor);
            String mu = m.find() ? SonosClient.attr(m.group(1), "Uri") : null;
            if (mu != null) {
                org.json.JSONObject o = new org.json.JSONObject(http(SonosClient.unescape(mu), null, null)).optJSONObject("presentationMap");
                if (o != null) u = o.optString("uri");
            }
        }
        if (u == null || u.length() == 0) throw new Exception("no search declared");
        Matcher c = Pattern.compile("<(?:[\\w-]+:)?Category\\b([^>]*)>").matcher(http(SonosClient.unescape(u), null, null));
        int best = wanted.length;
        String v = "", all = "";
        while (c.find()) {
            String id = SonosClient.attr(c.group(1), "id"), mapped = SonosClient.attr(c.group(1), "mappedId");
            if (id == null) continue;
            all += " " + id;
            for (int i = 0; i < best; i++) if (wanted[i].equals(id) || wanted[i].length() == 0) {
                best = i;
                v = SonosClient.unescape(mapped == null || mapped.length() == 0 ? id : mapped);
            }
        }
        if (v.length() == 0) throw new Exception("no search in the " + wanted[0] + ", only:" + all);
        synchronized (this) { category = v; }
        return v;
    }

    // ------------------------------------------------------------------ SOAP

    private String call(String method, String args, boolean signed) throws Exception {
        String used;
        synchronized (this) { used = token; }
        try { return once(method, args, signed); }
        catch (Fault f) {
            if (!signed || !f.code.contains("TokenRefreshRequired")) throw f;
            String t = text(f.body, "authToken"), k = text(f.body, "privateKey");
            synchronized (this) {
                if (token.equals(used)) {               // else another search has just renewed them
                    if (t.length() == 0) throw f;
                    token = t;
                    if (k.length() > 0) key = k;
                    keys.changed(token, key);
                }
            }
            return once(method, args, signed);
        }
    }

    private String once(String method, String args, boolean signed) throws Exception {
        StringBuilder h = new StringBuilder("<credentials xmlns=\"" + NS + "\">" + arg("deviceId", device) + arg("deviceProvider", "Sonos"));
        synchronized (this) {
            if (signed && token.length() > 0) h.append("<loginToken>").append(arg("token", token)).append(key.length() > 0 ? arg("key", key) : "").append(arg("householdId", household)).append("</loginToken>");
        }
        h.append("</credentials>");
        return http(uri, "\"" + NS + "#" + method + "\"", "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Header>" + h
                + "</s:Header><s:Body><" + method + " xmlns=\"" + NS + "\">" + args + "</" + method + "></s:Body></s:Envelope>");
    }

    private static String arg(String n, String v) { return "<" + n + ">" + SonosClient.escape(v) + "</" + n + ">"; }

    private static String text(String xml, String name) {
        String s = SonosClient.tag(xml, name).trim();
        if (s.startsWith("<![CDATA[") && s.endsWith("]]>")) return s.substring(9, s.length() - 3).trim();
        return SonosClient.unescape(s);
    }

    /** GET, or a SOAP POST when {@code action} is given. Error messages never hold what was sent. */
    static String http(String u, String action, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(7000);
        c.setRequestProperty("User-Agent", "Pochette/1.0 (Android TV)");
        try {
            if (action != null) {
                byte[] b = body.getBytes("UTF-8");
                c.setDoOutput(true);
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
                c.setRequestProperty("SOAPACTION", action);
                c.setFixedLengthStreamingMode(b.length);
                c.getOutputStream().write(b);
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while (in != null && (n = in.read(buf)) > 0 && o.size() < 3000000) o.write(buf, 0, n);
            String r = o.toString("UTF-8");
            String fc = action == null ? "" : text(r, "faultcode");
            if (fc.length() > 0) throw new Fault(fc, text(r, "faultstring"), r);
            if (code >= 400) throw new Exception("HTTP " + code);
            return r;
        } finally { c.disconnect(); }
    }

    static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%3A", "%3a").replace("%2F", "%2f");
    }
}
