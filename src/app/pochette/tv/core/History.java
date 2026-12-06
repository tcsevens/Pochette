package app.pochette.tv.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The songs played, kept on the TV only (200 at most): shown in the "i" screen as "Already played", grouped in
 * listening sessions. A new session starts after two hours without music. Nothing leaves the TV.
 */
public final class History {
    private History() {}

    public static final class Entry {
        public final long at;
        public final String title, artist, room;
        Entry(long at, String title, String artist, String room) { this.at = at; this.title = title; this.artist = artist; this.room = room; }
    }

    private static final int MAX = 200;
    private static final long SESSION_GAP = 2 * 3600 * 1000L;
    private static final String SEP = "\t";
    private static File file;
    private static List<Entry> list;

    public static synchronized void init(File dir) {
        if (file != null) return;
        file = new File(dir, "history.txt");
        list = new ArrayList<Entry>();
        try {
            if (!file.isFile()) return;
            FileInputStream in = new FileInputStream(file);
            byte[] b = new byte[(int) Math.min(file.length(), 200000)];
            int got = 0, r;
            while (got < b.length && (r = in.read(b, got, b.length - got)) > 0) got += r;
            in.close();
            for (String line : new String(b, 0, got, "UTF-8").split("\n")) {
                String[] f = line.split(SEP, -1);
                if (f.length < 4) continue;
                try { list.add(new Entry(Long.parseLong(f[0]), f[1], f[2], f[3])); } catch (NumberFormatException ignored) { /* a damaged line */ }
            }
        } catch (Exception e) {
            Journal.w("Historique", "read: " + e.getMessage());
        }
    }

    private static String clean(String s) { return s == null ? "" : s.replace(SEP, " ").replace("\n", " ").trim(); }

    /** A song that has really been listened to (the caller waits a little, so skipped songs are not kept). */
    public static synchronized void add(String title, String artist, String room) {
        if (list == null || title == null || title.trim().length() == 0) return;
        Entry last = list.isEmpty() ? null : list.get(list.size() - 1);
        if (last != null && last.title.equals(clean(title)) && last.artist.equals(clean(artist))) return;   // same song again
        list.add(new Entry(System.currentTimeMillis(), clean(title), clean(artist), clean(room)));
        while (list.size() > MAX) list.remove(0);
        save();
    }

    public static synchronized void clear() {
        if (list == null) return;
        list.clear();
        save();
    }

    /** The sessions, the latest first, each with its songs the latest first: at most {@code max} sessions. */
    public static synchronized List<List<Entry>> sessions(int max) {
        List<List<Entry>> out = new ArrayList<List<Entry>>();
        if (list == null) return out;
        List<Entry> cur = null;
        long next = Long.MAX_VALUE;
        for (int i = list.size() - 1; i >= 0; i--) {
            Entry e = list.get(i);
            if (cur == null || next - e.at > SESSION_GAP) {
                if (out.size() == max) break;
                cur = new ArrayList<Entry>();
                out.add(cur);
            }
            cur.add(e);
            next = e.at;
        }
        return out;
    }

    private static void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Entry e : list) sb.append(e.at).append(SEP).append(e.title).append(SEP).append(e.artist).append(SEP).append(e.room).append('\n');
            File tmp = new File(file.getPath() + ".tmp");
            FileOutputStream o = new FileOutputStream(tmp);
            o.write(sb.toString().getBytes("UTF-8"));
            o.close();
            if (!tmp.renameTo(file)) Journal.w("Historique", "save: rename failed");
        } catch (Exception e) {
            Journal.w("Historique", "save: " + e.getMessage());
        }
    }
}
