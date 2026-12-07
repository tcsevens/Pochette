package app.pochette.tv.roles;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * A theme of The Infiltrators: everything the players see, never the rules.
 * One file {@code name.infiltrators} (a ZIP): {@code theme.json} (identity, colours, fonts, texts) and {@code images/SLOT.png|jpg|webp},
 * with optional language versions {@code images/SLOT.en.jpg} (or .fr, .es) for pictures that carry words.
 * The built-in themes are files of this format too (res/raw/theme_*.infiltrators, zipped from themes/ by build.sh).
 */
public final class Theme {

    /** Colour roles; every theme gives them all (spec: format-theme-infiltrators.md §2.3). */
    public static final String[] COLORS = {
            "bg", "bg2", "runner", "band", "text", "paper", "kraft", "stamp", "metal", "accent", "muted", "good", "bad", "ink", "alert"};

    /** Fonts the app ships, with checked licences; a theme picks among them. */
    public static final String[] TITLE_FONTS = {"consiglieri_serif", "lutins_title", "fraktur_title", "sans"};
    public static final String[] TYPE_FONTS = {"consiglieri_type", "sans", "mono"};

    /** The 28 image slots (boards: board_bad for 5–6 players, board_bad7 for 7–8, board_bad9 for 9–10): name, ratio, min width, min height, cut-out (transparent icon). */
    public static final Object[][] SLOTS = {
            {"table", "16:9", 1920, 1080, false}, {"board_good", "5:1", 1680, 336, false}, {"board_bad", "5:1", 1680, 336, false},
            {"board_bad7", "5:1", 1680, 336, false}, {"board_bad9", "5:1", 1680, 336, false},
            {"exile", "16:9", 1920, 1080, false}, {"exile_again", "16:9", 1920, 1080, false}, {"end_good", "16:9", 1920, 1080, false}, {"end_bad", "16:9", 1920, 1080, false},
            {"tile", "16:9", 1920, 1080, false},
            {"phone", "9:16", 1080, 1920, false},
            {"card_good", "2:3", 800, 1200, false}, {"card_bad", "2:3", 800, 1200, false}, {"card_back", "2:3", 800, 1200, false},
            {"role_good", "2:3", 800, 1200, false}, {"role_bad", "2:3", 800, 1200, false}, {"role_chief", "2:3", 800, 1200, false},
            {"power_peek", "1:1", 512, 512, true}, {"power_three", "1:1", 512, 512, true}, {"power_pick", "1:1", 512, 512, true},
            {"power_exile", "1:1", 512, 512, true}, {"veto", "1:1", 512, 512, true}, {"win_good", "1:1", 512, 512, true},
            {"win_bad", "1:1", 512, 512, true}, {"refusal", "1:1", 512, 512, true}, {"token_leader", "1:1", 512, 512, true},
            {"token_second", "1:1", 512, 512, true}, {"light", "1:1", 512, 512, true}, {"emblem", "1:1", 512, 512, true},
    };

    public static final int MAX_IMAGE = 2 * 1024 * 1024, MAX_FILE = 25 * 1024 * 1024;

    public final String id, name, author, audience;
    public final int version;
    public final Pack pack;
    public final String titleFont, typeFont;
    /** "mafia": the app's own Mafia drawings stand in for missing images; otherwise the neutral drawings. */
    public final String art;
    private final Map<String, Integer> colors;
    private final Map<String, byte[]> images;
    private final String json;

    private Theme(String id, String name, String author, String audience, int version, Pack pack, String titleFont, String typeFont,
                  Map<String, Integer> colors, Map<String, byte[]> images, String json, String art) {
        this.art = art;
        this.id = id; this.name = name; this.author = author; this.audience = audience; this.version = version;
        this.pack = pack; this.titleFont = titleFont; this.typeFont = typeFont;
        this.colors = colors; this.images = images; this.json = json;
    }

    /** Colour of a role (0xAARRGGBB). */
    public int color(String role) {
        Integer c = colors.get(role);
        return c != null ? c : 0xFFFF00FF;
    }

    /** Bytes of an image slot, or null: the screen then draws its neutral version. */
    public byte[] image(String slot) {
        if (pack != null) {                                     // a picture with words may have a version per language: card_back.en.jpg
            byte[] b = images.get(slot + "." + pack.lang());
            if (b != null) return b;
        }
        return images.get(slot);
    }

    /** The slots that have a picture (language versions not listed apart). */
    public List<String> imageSlots() {
        List<String> o = new ArrayList<>();
        for (String k : images.keySet()) if (k.indexOf('.') < 0) o.add(k);
        return Collections.unmodifiableList(o);
    }

    public String json() { return json; }

    /** Colours for the phone page, as {"bg":"#24120A", …}. */
    public String colorsJson() {
        StringBuilder b = new StringBuilder("{");
        for (String k : COLORS) {
            if (b.length() > 1) b.append(',');
            b.append('"').append(k).append("\":\"").append(String.format("#%06X", color(k) & 0xFFFFFF)).append('"');
        }
        return b.append('}').toString();
    }

    // ------------------------------------------------------------------ reading

    /** Reads a .infiltrators file; throws IllegalArgumentException listing every problem. */
    public static Theme read(byte[] zip) {
        if (zip.length > MAX_FILE) throw new IllegalArgumentException("theme: file larger than 25 MB");
        String json = null;
        Map<String, byte[]> images = new LinkedHashMap<>();
        List<String> err = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                String n = e.getName();
                if (e.isDirectory()) continue;
                if (n.contains("..") || n.startsWith("/")) { err.add(n + ": bad path"); continue; }
                byte[] b = readAll(in, MAX_IMAGE + 1);
                if (n.equals("theme.json")) json = new String(b, "UTF-8");
                else if (n.startsWith("images/")) {
                    String f = n.substring(7), slot = f.contains(".") ? f.substring(0, f.lastIndexOf('.')) : f;
                    String ext = f.substring(f.lastIndexOf('.') + 1).toLowerCase();
                    String base = slot.indexOf('.') > 0 ? slot.substring(0, slot.indexOf('.')) : slot, lg = slot.substring(base.length());
                    if (slot(base) == null) err.add(n + ": unknown image slot");
                    else if (lg.length() > 0 && !lg.equals(".fr") && !lg.equals(".en") && !lg.equals(".es")) err.add(n + ": language must be fr, en or es (" + base + ".en.jpg)");
                    else if (!ext.equals("png") && !ext.equals("jpg") && !ext.equals("jpeg") && !ext.equals("webp")) err.add(n + ": PNG, JPG or WebP");
                    else if (b.length > MAX_IMAGE) err.add(n + ": larger than 2 MB");
                    else images.put(slot, b);
                }
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("theme: not a readable .infiltrators file");
        }
        if (json == null) throw new IllegalArgumentException(images.isEmpty() && err.isEmpty() ? "not a .infiltrators file" : "theme: theme.json missing");
        Theme t = parse(json, images, err);
        return t;
    }

    /** A theme from its theme.json alone (no images). */
    public static Theme parse(String json) { return parse(json, new LinkedHashMap<String, byte[]>(), new ArrayList<String>()); }

    @SuppressWarnings("unchecked")
    private static Theme parse(String json, Map<String, byte[]> images, List<String> err) {
        Object root = new Pack.Reader(json).value();
        if (!(root instanceof Map)) throw new IllegalArgumentException("theme.json: not a JSON object");
        Map<String, Object> m = (Map<String, Object>) root;
        Pack pack = null;
        try { pack = Pack.parse(json); } catch (IllegalArgumentException e) { err.add(e.getMessage()); }
        if (!(m.get("format") instanceof Double) || (Double) m.get("format") != 1) err.add("format: 1");
        Map<String, Integer> colors = new LinkedHashMap<>();
        Map<String, Object> cm = m.get("colors") instanceof Map ? (Map<String, Object>) m.get("colors") : null;
        if (cm == null) err.add("colors: missing");
        else for (String k : COLORS) {
            Object v = cm.get(k);
            if (v instanceof String && ((String) v).matches("#[0-9A-Fa-f]{6}")) colors.put(k, 0xFF000000 | Integer.parseInt(((String) v).substring(1), 16));
            else err.add("colors." + k + ": #RRGGBB");
        }
        Map<String, Object> fm = m.get("fonts") instanceof Map ? (Map<String, Object>) m.get("fonts") : Collections.<String, Object>emptyMap();
        String title = str(fm.get("title"), "sans"), type = str(fm.get("type"), "sans");
        if (!in(TITLE_FONTS, title)) err.add("fonts.title: one of the fonts of the app");
        if (!in(TYPE_FONTS, type)) err.add("fonts.type: one of the fonts of the app");
        String name = str(m.get("name"), "");
        if (name.length() < 1 || name.length() > 30) err.add("name: 1 to 30 characters");
        String audience = str(m.get("audience"), "family");
        if (!audience.equals("adult") && !audience.equals("family") && !audience.equals("teen")) err.add("audience: adult, family or teen");
        if (!err.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (String e : err) b.append(b.length() > 0 ? "; " : "").append(e);
            throw new IllegalArgumentException(b.toString());
        }
        String art = str(m.get("art"), "neutral");
        if (!art.equals("mafia") && !art.equals("neutral")) err.add("art: mafia or neutral");
        if (!err.isEmpty()) throw new IllegalArgumentException(err.get(err.size() - 1));
        return new Theme(pack.id, name, str(m.get("author"), ""), audience, pack.version, pack, title, type, colors, images, json, art);
    }

    // ------------------------------------------------------------------ writing (export)

    /** The .infiltrators file of this theme. */
    public byte[] write() {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            ZipOutputStream z = new ZipOutputStream(o);
            z.putNextEntry(new ZipEntry("theme.json"));
            z.write(json.getBytes("UTF-8"));
            z.closeEntry();
            for (Map.Entry<String, byte[]> e : images.entrySet()) {
                z.putNextEntry(new ZipEntry("images/" + e.getKey() + ext(e.getValue())));
                z.write(e.getValue());
                z.closeEntry();
            }
            z.close();
            return o.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The same theme under another id (and name), e.g. when an imported theme would replace an existing one. */
    public Theme withId(String newId, String newName) {
        String j = json.replaceFirst("\"id\"\\s*:\\s*\"[^\"]*\"", java.util.regex.Matcher.quoteReplacement("\"id\": \"" + newId + "\""))
                .replaceFirst("\"name\"\\s*:\\s*\"(\\\\.|[^\"\\\\])*\"", java.util.regex.Matcher.quoteReplacement("\"name\": \"" + newName.replace("\\", "").replace("\"", "'") + "\""));
        return parse(j, images, new ArrayList<String>());
    }

    /** For the editor: every text key with its maximum length and allowed placeholders, and the image slots. */
    public static String specJson() {
        StringBuilder b = new StringBuilder("{\"keys\":[");
        for (int i = 0; i < Pack.KEYS.length; i++) {
            Object[] k = Pack.KEYS[i];
            b.append(i > 0 ? "," : "").append("{\"k\":\"").append(k[0]).append("\",\"max\":").append(k[1]).append(",\"ph\":\"").append(k[2]).append("\"}");
        }
        b.append("],\"slots\":[");
        for (int i = 0; i < SLOTS.length; i++) {
            Object[] s = SLOTS[i];
            b.append(i > 0 ? "," : "").append("{\"slot\":\"").append(s[0]).append("\",\"ratio\":\"").append(s[1]).append("\",\"w\":").append(s[2])
                    .append(",\"h\":").append(s[3]).append(",\"cut\":").append(s[4]).append("}");
        }
        b.append("],\"colors\":[");
        for (int i = 0; i < COLORS.length; i++) b.append(i > 0 ? "," : "").append('"').append(COLORS[i]).append('"');
        b.append("],\"titleFonts\":[");
        for (int i = 0; i < TITLE_FONTS.length; i++) b.append(i > 0 ? "," : "").append('"').append(TITLE_FONTS[i]).append('"');
        b.append("],\"typeFonts\":[");
        for (int i = 0; i < TYPE_FONTS.length; i++) b.append(i > 0 ? "," : "").append('"').append(TYPE_FONTS[i]).append('"');
        return b.append("]}").toString();
    }

    /** File extension from the first bytes of an image. */
    static String ext(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0x89 && b[1] == 'P') return ".png";
        if (b.length > 12 && b[0] == 'R' && b[8] == 'W') return ".webp";
        return ".jpg";
    }

    public static Object[] slot(String name) {
        for (Object[] s : SLOTS) if (s[0].equals(name)) return s;
        return null;
    }

    private static boolean in(String[] a, String v) { for (String x : a) if (x.equals(v)) return true; return false; }

    private static String str(Object o, String d) { return o instanceof String ? (String) o : d; }

    private static byte[] readAll(ZipInputStream in, int max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) {
            o.write(buf, 0, n);
            if (o.size() > max) break;
        }
        return o.toByteArray();
    }
}
