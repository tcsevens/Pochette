package app.pochette.tv.party;

import app.pochette.tv.R;
import app.pochette.tv.core.T;
import app.pochette.tv.core.WebI18n;
import app.pochette.tv.roles.Theme;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The themes of The Infiltrators on this TV: the built-in ones (res/raw) and the owner's (files/themes/ID.infiltrators).
 * Everything stays on the TV; nothing goes to the Internet.
 */
public final class ThemeStore {
    public static final String[] BUILT_IN = {"mafia", "lutins"};
    private static File dir;
    private static Context ctx;
    private static List<String[]> cache;          // [id, name, bg colour, band colour] of the owner's themes

    private ThemeStore() {}

    public static void init(Context c) {
        ctx = c.getApplicationContext();
        dir = new File(c.getFilesDir(), "themes");
        dir.mkdirs();
    }

    /** True when the owner has themes of their own on this TV (they are not in the settings backup). */
    public static boolean hasOwn() {
        String[] f = dir == null ? null : dir.list();
        if (f != null) for (String n : f) if (n.endsWith(".infiltrators")) return true;
        return false;
    }

    public static boolean builtIn(String id) { for (String b : BUILT_IN) if (b.equals(id)) return true; return false; }

    /** The file of a theme (built-in or the owner's), or null when it does not exist. */
    public static byte[] bytes(String id) {
        try {
            if (builtIn(id)) return readAll(ctx.getResources().openRawResource(id.equals("lutins") ? R.raw.theme_lutins : R.raw.theme_mafia));
            File f = file(id);
            return f.isFile() ? readAll(new FileInputStream(f)) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** The owner's themes: [id, name, bg colour, band colour], in the order they were added. */
    public static synchronized List<String[]> mine() {
        if (cache != null) return cache;
        List<String[]> out = new ArrayList<>();
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs != null) {
            java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
                @Override public int compare(File a, File b) { return Long.compare(a.lastModified(), b.lastModified()); }
            });
            for (File f : fs) {
                if (!f.getName().endsWith(".infiltrators")) continue;
                try {
                    Theme t = Theme.read(readAll(new FileInputStream(f)));
                    out.add(new String[]{t.id, t.name, String.valueOf(t.color("bg")), String.valueOf(t.color("band"))});
                } catch (Exception e) {
                    app.pochette.tv.core.Journal.w("Thèmes", f.getName() + " : " + e.getMessage());
                }
            }
        }
        cache = out;
        return out;
    }

    public static String name(String id) {
        if (id.equals("mafia")) return T.t("Les Consiglieri");
        if (id.equals("lutins")) return T.t("Lutins & Leprechauns");
        for (String[] t : mine()) if (t[0].equals(id)) return t[1];
        return id;
    }

    /**
     * Adds an imported file; checks it first. A theme with the id of a built-in one, or of one already here
     * (unless {@code replace}), is kept as a copy under a new id. Returns the theme as added.
     * @throws IllegalArgumentException with the reason when the file is not a valid theme
     */
    public static synchronized Theme add(byte[] zip, boolean replace) throws Exception {
        Theme t = Theme.read(zip);
        boolean taken = builtIn(t.id) || (file(t.id).isFile() && !replace);
        if (taken) {
            String base = t.id.replaceAll("_\\d+$", "");
            if (base.length() > 20) base = base.substring(0, 20);
            int n = 2;
            while (builtIn(base + "_" + n) || file(base + "_" + n).isFile()) n++;
            String nm = t.name.replaceAll(" \\(\\d+\\)$", "");
            if (nm.length() > 26) nm = nm.substring(0, 26);
            t = t.withId(base + "_" + n, nm + " (" + n + ")");
        }
        write(t.id, t.write());
        return t;
    }

    public static synchronized boolean exists(String id) { return file(id).isFile(); }

    /** Changes each time the owner's theme file is rewritten (0 for a built-in one): the game reloads it. */
    public static long stamp(String id) { return builtIn(id) ? 0 : file(id).lastModified(); }

    // ------------------------------------------------------------------ editing (the editor page)

    /** A copy of any theme, as the owner's, under a new id; « Modifier » on a built-in theme starts here. */
    public static synchronized Theme copy(String id, String newName) throws Exception {
        byte[] b = bytes(id);
        if (b == null) throw new IllegalArgumentException("no theme " + id);
        Theme t = Theme.read(b);
        String base = t.id.replaceAll("_\\d+$", "");
        if (base.length() > 20) base = base.substring(0, 20);
        int n = 2;
        while (builtIn(base + "_" + n) || file(base + "_" + n).isFile()) n++;
        String nm = newName != null ? newName : t.name.replaceAll(" \\(.*\\)$", "");
        if (nm.length() > 30) nm = nm.substring(0, 30);
        t = t.withId(base + "_" + n, nm);
        write(t.id, t.write());
        return t;
    }

    /** A new theme of the owner: neutral texts, colours and font (res/raw/theme_base.json), no pictures, its own name. */
    public static synchronized Theme blank(String name) throws Exception {
        String all = new String(readAll(ctx.getResources().openRawResource(R.raw.theme_base)), "UTF-8");
        int n = 1;
        while (file("mon_theme_" + n).isFile()) n++;
        int ti = all.indexOf("\"texts\"");                                     // the title of the texts, not another "title"
        String json = all.substring(0, ti) + all.substring(ti).replaceFirst("\"title\"\\s*:\\s*\"[^\"]*\"", java.util.regex.Matcher.quoteReplacement("\"title\": \"" + name.replace("\"", "'") + "\""));
        Theme t = Theme.parse(json).withId("mon_theme_" + n, name);
        write(t.id, t.write());
        return t;
    }

    private static java.util.Map<String, byte[]> help;
    /** Screenshots that show where each text or picture appears (res/raw/theme_help.zip). */
    public static synchronized byte[] helpImage(String name) {
        if (help == null) {
            help = new java.util.HashMap<>();
            try {
                java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(ctx.getResources().openRawResource(R.raw.theme_help));
                for (java.util.zip.ZipEntry z; (z = in.getNextEntry()) != null; ) {
                    ByteArrayOutputStream o = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
                    help.put(z.getName(), o.toByteArray());
                }
                in.close();
            } catch (Exception ignored) { }
        }
        int l = T.lang();                                       // tv-salon.jpg is French, tv-salon.en.jpg English, tv-salon.es.jpg Spanish
        if (l != T.FR && name.endsWith(".jpg")) {
            byte[] b = help.get(name.substring(0, name.length() - 4) + (l == T.EN ? ".en.jpg" : ".es.jpg"));
            if (b != null) return b;
        }
        return help.get(name);
    }

    /** The neutral base, also the example given to an AI. */
    public static String baseJson() {
        try { return new String(readAll(ctx.getResources().openRawResource(R.raw.theme_base)), "UTF-8"); } catch (Exception e) { return "{}"; }
    }

    /** A theme written by an AI (theme.json pasted or imported): checked, then saved as a new theme of the owner. */
    public static synchronized Theme fromJson(String json) throws Exception {
        Theme t = Theme.parse(json);
        int n = 1;
        while (file("ia_theme_" + n).isFile()) n++;
        t = t.withId("ia_theme_" + n, t.name);
        write(t.id, t.write());
        return t;
    }

    /** Replaces theme.json of one of the owner's themes; checked first (IllegalArgumentException with the reasons). */
    public static synchronized void saveJson(String id, String json) throws Exception {
        java.util.Map<String, byte[]> e = entries(id);
        e.put("theme.json", json.getBytes("UTF-8"));
        commit(id, e);
    }

    /** Puts (or with null removes) the picture of a slot. */
    public static synchronized void image(String id, String slot, byte[] b) throws Exception {
        if (Theme.slot(slot) == null) throw new IllegalArgumentException("unknown slot " + slot);
        java.util.Map<String, byte[]> e = entries(id);
        java.util.Iterator<String> it = e.keySet().iterator();
        while (it.hasNext()) { String k = it.next(); if (k.startsWith("images/" + slot + ".")) it.remove(); }
        if (b != null) {
            if (b.length > Theme.MAX_IMAGE) throw new IllegalArgumentException("image larger than 2 MB");
            String ext = b.length > 3 && (b[0] & 0xFF) == 0x89 ? ".png" : b.length > 12 && b[8] == 'W' ? ".webp" : ".jpg";
            e.put("images/" + slot + ext, b);
        }
        commit(id, e);
    }

    private static java.util.Map<String, byte[]> entries(String id) throws Exception {
        if (builtIn(id) || !file(id).isFile()) throw new IllegalArgumentException("not one of your themes");
        java.util.Map<String, byte[]> m = new java.util.LinkedHashMap<>();
        java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(new FileInputStream(file(id)));
        try {
            for (java.util.zip.ZipEntry z; (z = in.getNextEntry()) != null; ) {
                if (z.isDirectory()) continue;
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
                m.put(z.getName(), o.toByteArray());
            }
        } finally { in.close(); }
        return m;
    }

    /** Zips, checks with Theme.read (same id kept), then saves. */
    private static void commit(String id, java.util.Map<String, byte[]> e) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(o);
        for (java.util.Map.Entry<String, byte[]> x : e.entrySet()) { z.putNextEntry(new java.util.zip.ZipEntry(x.getKey())); z.write(x.getValue()); z.closeEntry(); }
        z.close();
        Theme t = Theme.read(o.toByteArray());
        if (!t.id.equals(id)) t = t.withId(id, t.name);              // the id never changes from the editor
        write(id, t.write());
    }

    private static void write(String id, byte[] b) throws Exception {
        File tmp = new File(dir, id + ".part");
        FileOutputStream o = new FileOutputStream(tmp);
        o.write(b);
        o.getFD().sync();
        o.close();
        if (!tmp.renameTo(file(id))) throw new IllegalStateException("cannot save");
        cache = null;
    }

    /** The editor page (res/raw/theme_editor.html), in the app language (res/raw/editor_i18n.tsv). */
    public static String editorPage() {
        try {
            return WebI18n.apply(raw(R.raw.theme_editor), raw(R.raw.editor_i18n));
        } catch (Exception e) { return "editor missing"; }
    }

    private static String raw(int id) throws java.io.IOException {
        return new String(readAll(ctx.getResources().openRawResource(id)), "UTF-8");
    }

    public static synchronized void delete(String id) {
        if (builtIn(id)) return;
        file(id).delete();
        cache = null;
    }

    private static File file(String id) { return new File(dir, id.replaceAll("[^a-z0-9_]", "") + ".infiltrators"); }

    static byte[] readAll(InputStream in) throws java.io.IOException {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return b.toByteArray();
        } finally {
            in.close();
        }
    }
}
