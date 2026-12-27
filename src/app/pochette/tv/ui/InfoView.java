package app.pochette.tv.ui;

import app.pochette.tv.core.T;
import app.pochette.tv.media.Bio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Info page opened from the "i" button of the player bar: a short Wikipedia text about the song, or about the
 * artist when the song has no page, and "Already played": the songs of this evening and of the session before
 * (◀ ▶ to go from one page to the other: tabs at the top, arrows on the sides and dots below show the pages).
 * With the shared queue available, OK on an "already played" song puts it next in the queue. Flat shapes and text only.
 */
public final class InfoView extends View {
    private static final int BG = 0xFF16102E, PANEL = 0xFF2A2150, LABEL = 0xFFB8A8F0, GOLD = 0xFFFFE9A8, BODY = 0xFFE6DEFF;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);

    private String title = "", artist = "", album = "", rooms = "";
    private boolean loading;
    private Bio.Result result;
    private int which;            // 0 song, 1 artist, 2 already played
    private List<List<app.pochette.tv.core.History.Entry>> sessions = new ArrayList<List<app.pochette.tv.core.History.Entry>>();
    private int sel;              // selected song in "already played" (0 = the latest)
    private int histTop;          // first visible line of the list
    private int scroll;           // first visible line
    private int maxScroll;
    private int gen;
    private String msg = "";      // short feedback under the list ("added", "not found")
    private long msgUntil;

    /** Puts a song from the history next in the queue (searched again in the music services); null when it cannot. */
    public interface Queuer { boolean ready(); void queue(String title, String artist, Done done); }
    public interface Done { void result(boolean ok); }
    private Queuer queuer;
    public void setQueuer(Queuer q) { queuer = q; }

    public InfoView(Context c) {
        super(c);
        setFocusable(false);
        setSoundEffectsEnabled(false);
        setVisibility(GONE);
    }

    public boolean active() { return getVisibility() == VISIBLE; }

    public void open(String title, String artist, String album, String rooms) {
        this.title = title == null ? "" : title;
        this.artist = artist == null ? "" : artist;
        this.album = album == null ? "" : album;
        this.rooms = rooms == null ? "" : rooms;
        result = null;
        loading = true;
        which = 0;
        scroll = 0;
        sessions = app.pochette.tv.core.History.sessions(2);
        sel = 0;
        histTop = 0;
        final int g = ++gen;
        final int lang = T.lang();
        final String t = this.title, a = this.artist;
        setVisibility(VISIBLE);
        invalidate();
        new Thread(new Runnable() {
            @Override public void run() {
                final Bio.Result r = Bio.fetch(t, a, lang);
                post(new Runnable() {
                    @Override public void run() {
                        if (g != gen) return;
                        result = r;
                        loading = false;
                        if (which != 2) which = r.song != null ? 0 : 1;
                        scroll = 0;
                        invalidate();
                    }
                });
            }
        }, "bio").start();
    }

    public void close() {
        gen++;
        setVisibility(GONE);
    }

    public boolean handleKey(int code) {
        if (code == KeyEvent.KEYCODE_BACK) { close(); return true; }
        if (which == 2) {
            int n = count();
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) { sel = Math.min(Math.max(0, n - 1), sel + 1); invalidate(); }
            else if (code == KeyEvent.KEYCODE_DPAD_UP) { sel = Math.max(0, sel - 1); invalidate(); }
            else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) queueChosen();
        } else if (code == KeyEvent.KEYCODE_DPAD_DOWN) { scroll = Math.min(maxScroll, scroll + 2); invalidate(); }
        else if (code == KeyEvent.KEYCODE_DPAD_UP) { scroll = Math.max(0, scroll - 2); invalidate(); }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            int[] pages = pages();
            int i = 0;
            for (int k = 0; k < pages.length; k++) if (pages[k] == which) i = k;
            i = (i + (code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : pages.length - 1)) % pages.length;
            which = pages[i];
            scroll = 0;
            invalidate();
        }
        return true;
    }

    /** The pages that can be shown, in order: the song, the band (when Wikipedia has them), then "already played". */
    private int[] pages() {
        if (result == null) return new int[]{0, 2};                                  // still loading: that page, or the history
        List<Integer> l = new ArrayList<Integer>();
        if (result.song != null) l.add(0);
        if (result.artist != null) l.add(1);
        if (l.isEmpty()) l.add(0);                                                    // "no information" page
        l.add(2);
        int[] o = new int[l.size()];
        for (int i = 0; i < o.length; i++) o[i] = l.get(i);
        return o;
    }

    private app.pochette.tv.core.History.Entry chosenEntry() {
        int k = 0;
        for (List<app.pochette.tv.core.History.Entry> ses : sessions) for (app.pochette.tv.core.History.Entry e : ses) { if (k == sel) return e; k++; }
        return null;
    }

    private void queueChosen() {
        final app.pochette.tv.core.History.Entry e = chosenEntry();
        if (e == null || queuer == null || !queuer.ready()) return;
        final int g = gen;
        say(T.t("Recherche…"), 15000);
        queuer.queue(e.title, e.artist, new Done() {
            @Override public void result(final boolean ok) {
                post(new Runnable() { @Override public void run() {
                    if (g != gen) return;
                    say(ok ? T.t("À suivre : ") + e.title : T.t("Impossible d'ajouter ce morceau."), 4000);
                } });
            }
        });
    }

    private void say(String m, long ms) {
        msg = m;
        msgUntil = System.currentTimeMillis() + ms;
        invalidate();
        postDelayed(new Runnable() { @Override public void run() { invalidate(); } }, ms + 50);
    }

    private int count() { int n = 0; for (List<app.pochette.tv.core.History.Entry> s : sessions) n += s.size(); return n; }

    // ------------------------------------------------------------------ drawing

    private void rect(Canvas c, float l, float t, float r, float b, int color) {
        fill.setColor(color);
        c.drawRect(l, t, r, b, fill);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, Typeface tf, Paint.Align al) {
        tp.setTypeface(tf);
        tp.setTextSize(size);
        tp.setColor(color);
        tp.setTextAlign(al);
        c.drawText(s, x, y, tp);
    }

    private float measure(String s, float size, Typeface tf) {
        tp.setTypeface(tf);
        tp.setTextSize(size);
        return tp.measureText(s);
    }

    private List<String> wrap(String s, float size, Typeface tf, float maxW) {
        List<String> out = new ArrayList<String>();
        for (String para : s.split("\n")) {
            String line = "";
            for (String w : para.split(" ")) {
                String t = line.length() == 0 ? w : line + " " + w;
                if (line.length() > 0 && measure(t, size, tf) > maxW) { out.add(line); line = w; }
                else line = t;
            }
            out.add(line);
        }
        return out;
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), s = H / 1080f;
        // A veil over the music screen (still visible, dimmed), and a glassy rounded panel.
        c.drawColor(0xD90C0818);
        float pl = W * 0.07f, pr = W * 0.93f, pt = H * 0.09f, pb = H * 0.91f;
        panelRf.set(pl, pt, pr, pb);
        fill.setColor(0xB3231A42);
        c.drawRoundRect(panelRf, 34f * s, 34f * s, fill);
        fill.setStyle(Paint.Style.STROKE); fill.setStrokeWidth(1.5f * s); fill.setColor(0x33FFFFFF);
        c.drawRoundRect(panelRf, 34f * s, 34f * s, fill);
        fill.setStyle(Paint.Style.FILL);
        float pad = 44f * s, x = pl + pad, w = pr - pl - 2 * pad;

        drawPager(c, W, H, s, pl, pr, pt, pb, x);
        if (which == 2) { drawHistory(c, W, H, s, pl, pr, pt, pb, pad, x); return; }
        Bio.Page page = result == null ? null : (which == 0 ? result.song : result.artist);
        if (page != null) {
            text(c, ("Wikipédia · " + page.lang + " · CC BY-SA 4.0").toUpperCase(T.locale()), pr - pad, pt + 56f * s, 18f * s, LABEL, regular, Paint.Align.RIGHT);
        }

        String head = page != null ? page.title : (title.length() > 0 ? title : artist);
        text(c, head, x, pt + 150f * s, 46f * s, 0xFFFFFFFF, bold, Paint.Align.LEFT);
        String sub = artist;
        if (which == 0 && album.length() > 0) sub = artist.length() > 0 ? artist + "  ·  " + album : album;
        if (sub.length() > 0 && !(page != null && which == 1)) text(c, sub, x, pt + 190f * s, 24f * s, LABEL, regular, Paint.Align.LEFT);

        float bodyTop = pt + 226f * s, bodyBot = pb - 84f * s;
        if (loading) {
            text(c, T.t("Chargement…"), pl + (pr - pl) / 2f, (bodyTop + bodyBot) / 2f, 28f * s, LABEL, regular, Paint.Align.CENTER);
        } else if (page == null) {
            float cx = pl + (pr - pl) / 2f, cy = (bodyTop + bodyBot) / 2f;
            infoIcon(c, cx, cy - 34f * s, 26f * s, LABEL, s);
            text(c, T.t("Pas d'information disponible"), cx, cy + 40f * s, 30f * s, 0xFFFFFFFF, regular, Paint.Align.CENTER);
        } else {
            float size = 26f * s, lh = size * 1.42f;
            List<String> lines = wrap(page.text, size, regular, w - 24f * s);
            int visible = Math.max(1, (int) ((bodyBot - bodyTop) / lh));
            maxScroll = Math.max(0, lines.size() - visible);
            if (scroll > maxScroll) scroll = maxScroll;
            float y = bodyTop + size;
            for (int i = scroll; i < lines.size() && i < scroll + visible; i++) {
                text(c, lines.get(i), x, y, size, BODY, regular, Paint.Align.LEFT);
                y += lh;
            }
            if (maxScroll > 0) {
                float trackH = bodyBot - bodyTop, th = Math.max(30f * s, trackH * visible / lines.size());
                float ty = bodyTop + (trackH - th) * scroll / maxScroll;
                rect(c, pr - pad + 14f * s, bodyTop, pr - pad + 18f * s, bodyBot, 0x33FFFFFF);
                rect(c, pr - pad + 12f * s, ty, pr - pad + 20f * s, ty + th, LABEL);
            }
            if (page.fallback) {
                text(c, T.t("Pas de version dans ta langue : texte en anglais"), x, bodyBot + 30f * s, 18f * s, LABEL, regular, Paint.Align.LEFT);
            }
        }

        // footer: rooms on the left, key hints on the right
        float fy = pb - 28f * s;
        if (rooms.length() > 0) {
            text(c, (T.t("Enceintes") + " · " + rooms).toUpperCase(T.locale()), x, fy, 16f * s, LABEL, regular, Paint.Align.LEFT);
        }
        String hints = (maxScroll > 0 ? T.t("▲▼ défiler") + "     " : "") + T.t("RETOUR fermer");
        text(c, hints, pr - pad, fy, 18f * s, LABEL, regular, Paint.Align.RIGHT);
    }

    /** "Already played": this session and the one before, the latest first; the QR finds the chosen song on Spotify. */
    private void drawHistory(Canvas c, float W, float H, float s, float pl, float pr, float pt, float pb, float pad, float x) {
        float fy = pb - 28f * s;
        boolean canQueue = queuer != null && queuer.ready() && !sessions.isEmpty();
        text(c, T.t("▲▼ choisir") + "     " + (canQueue ? T.t("OK mettre à suivre") + "     " : "") + T.t("RETOUR fermer"), pr - pad, fy, 18f * s, LABEL, regular, Paint.Align.RIGHT);
        if (System.currentTimeMillis() < msgUntil) text(c, msg, x, fy, 20f * s, GOLD, medium, Paint.Align.LEFT);
        if (sessions.isEmpty()) {
            text(c, T.t("Rien pour l'instant : les morceaux écoutés apparaîtront ici."), pl + (pr - pl) / 2f, (pt + pb) / 2f, 28f * s, 0xFFFFFFFF, regular, Paint.Align.CENTER);
            return;
        }
        // the list: one header per session, then its songs
        float qrSize = 300f * s, listR = pr - pad - qrSize - 60f * s;
        float top = pt + 116f * s, bottom = pb - 70f * s, lh = 46f * s;
        int rows = Math.max(1, (int) ((bottom - top) / lh));
        List<Object> lines = new ArrayList<Object>();               // String = header, Entry = song
        int selLine = 0, k = 0;
        for (int i = 0; i < sessions.size(); i++) {
            List<app.pochette.tv.core.History.Entry> ses = sessions.get(i);
            boolean current = i == 0 && System.currentTimeMillis() - ses.get(0).at < 2 * 3600 * 1000L;
            lines.add(current ? T.t("Cette session") : (i == 0 ? T.t("Dernière session") : T.t("Session précédente")) + " · " + day(ses.get(0).at));
            for (app.pochette.tv.core.History.Entry e : ses) { if (k == sel) selLine = lines.size(); lines.add(e); k++; }
        }
        if (selLine < histTop + 1) histTop = Math.max(0, selLine - 1);
        if (selLine >= histTop + rows) histTop = selLine - rows + 1;
        java.text.DateFormat tf = android.text.format.DateFormat.getTimeFormat(getContext());
        app.pochette.tv.core.History.Entry chosen = null;
        float y = top;
        for (int i = histTop; i < lines.size() && i < histTop + rows; i++) {
            Object o = lines.get(i);
            if (o instanceof String) {
                text(c, ((String) o).toUpperCase(T.locale()), x, y + lh * 0.7f, 18f * s, LABEL, medium, Paint.Align.LEFT);
            } else {
                app.pochette.tv.core.History.Entry e = (app.pochette.tv.core.History.Entry) o;
                boolean on = i == selLine;
                if (on) { chosen = e; rect(c, x - 14f * s, y + 4f * s, listR, y + lh - 2f * s, 0x33FFFFFF); }
                text(c, tf.format(new java.util.Date(e.at)), x, y + lh * 0.68f, 22f * s, on ? GOLD : LABEL, regular, Paint.Align.LEFT);
                String t = e.title + (e.artist.length() > 0 ? "  ·  " + e.artist : "");
                text(c, ellipsize(t, 24f * s, on ? bold : regular, listR - x - 130f * s), x + 110f * s, y + lh * 0.68f, 24f * s, 0xFFFFFFFF, on ? bold : regular, Paint.Align.LEFT);
            }
            y += lh;
        }
        if (chosen != null) {
            float qx = pr - pad - qrSize, qy = top + 20f * s;
            String q = (chosen.title + " " + chosen.artist).trim();
            try { qr(c, "https://open.spotify.com/search/" + java.net.URLEncoder.encode(q, "UTF-8").replace("+", "%20"), qx, qy, qrSize); }
            catch (Exception e) { /* UTF-8 is always there */ }
            text(c, T.t("Retrouver ce titre"), qx + qrSize / 2f, qy + qrSize + 40f * s, 22f * s, 0xFFFFFFFF, medium, Paint.Align.CENTER);
            text(c, T.t("sur Spotify, avec ton téléphone"), qx + qrSize / 2f, qy + qrSize + 70f * s, 18f * s, LABEL, regular, Paint.Align.CENTER);
        }
    }

    /** Tabs (with their small icons), side arrows and dots: shows that ◀ ▶ leads to the other pages. */
    private void drawPager(Canvas c, float W, float H, float s, float pl, float pr, float pt, float pb, float x) {
        int[] pages = pages();
        // Tabs as pills, centred at the top of the panel: the current one white, the others on a faint track.
        float size = 22f * s, ph = 52f * s, ic = 22f * s, padX = 26f * s, gapIn = 10f * s, track = 6f * s;
        float[] wsz = new float[pages.length];
        float total = 0;
        for (int k = 0; k < pages.length; k++) {
            String name = tabName(pages[k]);
            wsz[k] = padX * 2 + ic + gapIn + measure(name, size, bold);
            total += wsz[k];
        }
        float tx = (pl + pr) / 2f - total / 2f, top = pt + 26f * s;
        if (pages.length > 1) {
            panelRf.set(tx - track, top - track, tx + total + track, top + ph + track);
            fill.setColor(0x1FFFFFFF);
            c.drawRoundRect(panelRf, (ph + 2 * track) / 2f, (ph + 2 * track) / 2f, fill);
        }
        for (int k = 0; k < pages.length; k++) {
            int pg = pages[k];
            boolean on = pg == which;
            if (on) {
                panelRf.set(tx, top, tx + wsz[k], top + ph);
                fill.setColor(0xFFFFFFFF);
                c.drawRoundRect(panelRf, ph / 2f, ph / 2f, fill);
            }
            int col = on ? 0xFF26215C : LABEL;
            float mid = top + ph / 2f;
            if (pg == 2) historyIcon(c, tx + padX + ic / 2f, mid, ic / 2f, col, s); else infoIcon(c, tx + padX + ic / 2f, mid, ic / 2f, col, s);
            text(c, tabName(pg), tx + padX + ic + gapIn, mid + size * 0.36f, size, col, on ? bold : medium, Paint.Align.LEFT);
            tx += wsz[k];
        }
        if (pages.length < 2) return;
        float cy = (pt + pb) / 2f, ch = 34f * s;                          // side chevrons
        chevron(c, pl / 2f, cy, ch, false, s);
        chevron(c, W - pl / 2f, cy, ch, true, s);
        float dy = pb + (H - pb) / 2f, dw = 10f * s, on = 30f * s, dg = 12f * s; total = 0;   // dots
        for (int pg : pages) total += (pg == which ? on : dw) + dg;
        float dx = W / 2f - (total - dg) / 2f;
        for (int pg : pages) {
            float w = pg == which ? on : dw;
            fill.setColor(pg == which ? GOLD : 0x55FFFFFF);
            c.drawRoundRect(new android.graphics.RectF(dx, dy - dw / 2f, dx + w, dy + dw / 2f), dw / 2f, dw / 2f, fill);
            dx += w + dg;
        }
    }

    private final android.graphics.RectF panelRf = new android.graphics.RectF();

    private String tabName(int pg) { return pg == 0 ? T.t("Musique") : pg == 1 ? T.t("Artiste(s)") : T.t("Historique"); }

    private void chevron(Canvas c, float cx, float cy, float h, boolean right, float s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5f * s); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(0xCCFFE9A8);
        float d = h / 2f * (right ? 1 : -1);
        android.graphics.Path path = new android.graphics.Path();
        path.moveTo(cx - d / 2f, cy - h / 2f); path.lineTo(cx + d / 2f, cy); path.lineTo(cx - d / 2f, cy + h / 2f);
        c.drawPath(path, p);
    }

    /** A circled serif "i", centred on (cx, cy). */
    private void infoIcon(Canvas c, float cx, float cy, float r, int col, float s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * s); p.setColor(col);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC));
        p.setTextSize(r * 1.45f); p.setTextAlign(Paint.Align.CENTER);
        android.graphics.Rect b = new android.graphics.Rect();
        p.getTextBounds("i", 0, 1, b);
        c.drawText("i", cx, cy - (b.top + b.bottom) / 2f, p);
    }

    /** A clock whose rim turns back: the history. */
    private void historyIcon(Canvas c, float cx, float cy, float r, int col, float s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * s); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(col);
        c.drawArc(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), 200f, 290f, false, p);
        double a = Math.toRadians(200);                                  // arrow head at the open end of the rim
        float ax = cx + (float) Math.cos(a) * r, ay = cy + (float) Math.sin(a) * r, k = r * 0.45f;
        c.drawLine(ax, ay, ax - k * 0.2f, ay - k, p);
        c.drawLine(ax, ay, ax + k * 0.9f, ay - k * 0.25f, p);
        c.drawLine(cx, cy, cx, cy - r * 0.55f, p);                       // hands
        c.drawLine(cx, cy, cx + r * 0.4f, cy + r * 0.25f, p);
    }

    private String day(long at) {
        return android.text.format.DateFormat.getMediumDateFormat(getContext()).format(new java.util.Date(at));
    }

    private String ellipsize(String t, float size, Typeface tf, float maxW) {
        if (measure(t, size, tf) <= maxW) return t;
        String e = t;
        while (e.length() > 1 && measure(e + "…", size, tf) > maxW) e = e.substring(0, e.length() - 1);
        return e.trim() + "…";
    }

    private void qr(Canvas c, String text, float x0, float y0, float size) {
        fill.setShader(null);
        fill.setColor(0xFFFFFFFF); c.drawRoundRect(new android.graphics.RectF(x0, y0, x0 + size, y0 + size), size * 0.04f, size * 0.04f, fill);
        QrDraw.draw(c, text, x0, y0, size);
    }
}
