package app.pochette.tv.ui;

import app.pochette.tv.core.T;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;

import java.util.Random;

/**
 * The quick guide: three full-screen pages drawn like hand sketches (how to move around, then what each menu does).
 * Shown once at the first launch, and again from Settings › Guide.
 */
public final class GuideView extends View {
    public interface Host {
        void guideClosed();
        /** No guest Wi-Fi saved yet: the guide ends with a page that offers to set it up. */
        boolean wifiMissing();
        /** Opens the set-up screen; false when it cannot. */
        boolean setupWifi();
        boolean setupServices();
        boolean youtube();
        /** News: a service whose playlists are shown is connected already. */
        boolean servicesReady();
        /** News: to the set-up of the services, then to Playlists. */
        void connectServices();
        void showPlaylists();
    }

    private static final int BG = 0xFF160E12, INK = 0xFFF4ECE0, DIM = 0xFFB0A6A0, ACC = 0xFFF2C66B, CORAL = 0xFFFF7A5C;
    private int mode;                     // 0 the app's guide, 1 The Infiltrators (how to play, where the game comes from), 2 what Playlists is, 3 Apple Music in it, 4 what is new
    /** The pages in their order: first how to use Pochette, then what to set up (guest Wi-Fi while none is saved, services), then go. */
    private static final int NAVIGATE = 0, MENU1 = 1, MENU2 = 2, REMOTE = 3, WIFI = 4, QUEUE = 5, START = 6, NEWS = 7;
    private static final int[] ALL = {NAVIGATE, MENU1, MENU2, REMOTE, WIFI, QUEUE, START}, NO_WIFI = {NAVIGATE, MENU1, MENU2, REMOTE, QUEUE, START};
    public static final int NEWS_NUMBER = NewsPage.NUMBER;
    private int[] order = ALL;
    private int sel;                      // on a page with buttons: 0 set it up now, 1 go on
    private int pages() { return mode == 1 ? 2 : mode >= 2 ? 1 : order.length; }
    private int kind() { return mode == 4 ? NEWS : mode > 0 ? -1 : order[page]; }
    private boolean choice() { return kind() == WIFI || kind() == QUEUE || kind() == NEWS; }
    private void turn(int p) { page = p; sel = 0; invalidate(); }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Random rnd = new Random();
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private Host host;
    private int page;
    private float s = 1f;

    public GuideView(Context c) {
        super(c);
        news = new NewsPage(c);
        setFocusable(false);
        setSoundEffectsEnabled(false);
        setVisibility(GONE);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setHost(Host h) { host = h; }
    public boolean active() { return getVisibility() == VISIBLE; }

    public void open() { open(false); }

    /** {@code news}: with what is new as its last page (not at the first launch, where everything is). */
    public void open(boolean news) {
        mode = 0; page = 0; sel = 0;
        order = host != null && host.wifiMissing() ? ALL : NO_WIFI;
        if (news) { order = java.util.Arrays.copyOf(order, order.length + 1); order[order.length - 1] = NEWS; }
        setVisibility(VISIBLE); invalidate();
    }

    /** The Infiltrators: its rules, then where the game comes from (credits). */
    public void openInfiltrators() { mode = 1; page = 0; setVisibility(VISIBLE); invalidate(); }

    /** The section Playlists, shown once, the first time it is opened; renamed: it was « Favoris » here before. */
    public void openPlaylists(boolean renamed) { mode = 2; page = 0; this.renamed = renamed; setVisibility(VISIBLE); invalidate(); }
    private boolean renamed;
    /** Why the circle of Apple Music only holds favourites: shown at its first opening, then from its button. */
    public void openApple() { mode = 3; page = 0; setVisibility(VISIBLE); invalidate(); }

    private final NewsPage news;
    /** What is new, once after the update to a big version. */
    public void openNews() { mode = 4; page = 0; sel = 0; setVisibility(VISIBLE); invalidate(); }

    public void close() {
        if (!active()) return;
        news.free();
        setVisibility(GONE);
        if (host != null) host.guideClosed();
    }

    public void handleKey(int code) {
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (code == KeyEvent.KEYCODE_BACK) close();
        else if (choice() && code == KeyEvent.KEYCODE_DPAD_RIGHT && sel == 0) { sel = 1; invalidate(); }
        else if (choice() && code == KeyEvent.KEYCODE_DPAD_LEFT && sel == 1) { sel = 0; invalidate(); }
        else if (kind() == NEWS && ok && sel == 0) {
            boolean ready = host != null && host.servicesReady();
            close();
            if (host != null) { if (ready) host.showPlaylists(); else host.connectServices(); }
        } else if (choice() && ok && sel == 0) {
            int k = kind();
            turn(page + 1);                                  // the guide comes back there once the set-up screen is closed
            if (host != null && (k == WIFI ? host.setupWifi() : host.setupServices())) setVisibility(GONE);
        } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_DOWN || ok) {
            if (page < pages() - 1) turn(page + 1); else if (ok) close();
        } else if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_UP) {
            if (page > 0) turn(page - 1);
        }
    }

    /** Back from a set-up screen opened by one of its pages. */
    public void resume() { setVisibility(VISIBLE); invalidate(); }

    // ---------------------------------------------------------------- sketch helpers (1080-high design units)

    private void line(Canvas c, float x1, float y1, float x2, float y2, int col, float w, float j) {
        for (int pass = 0; pass < 2; pass++) {
            int n = Math.max(2, (int) (Math.hypot(x2 - x1, y2 - y1) / 40f));
            path.reset();
            for (int i = 0; i <= n; i++) {
                float t = i / (float) n;
                float x = x1 + (x2 - x1) * t + (rnd.nextFloat() * 2 - 1) * j;
                float y = y1 + (y2 - y1) * t + (rnd.nextFloat() * 2 - 1) * j;
                if (i == 0) path.moveTo(x * s, y * s); else path.lineTo(x * s, y * s);
            }
            stroke.setColor(col); stroke.setStrokeWidth(w * s);
            c.drawPath(path, stroke);
        }
    }

    private void rect(Canvas c, float x0, float y0, float x1, float y1, int col, float w, float j) {
        line(c, x0, y0, x1, y0, col, w, j); line(c, x1, y0, x1, y1, col, w, j);
        line(c, x1, y1, x0, y1, col, w, j); line(c, x0, y1, x0, y0, col, w, j);
    }

    private void circle(Canvas c, float cx, float cy, float r, int col, float w) {
        for (int pass = 0; pass < 2; pass++) {
            path.reset();
            for (int i = 0; i <= 40; i++) {
                double a = i / 40.0 * 2 * Math.PI + (rnd.nextFloat() - 0.5f) * 0.1;
                float rr = r + (rnd.nextFloat() * 2 - 1) * 2.5f;
                float x = (float) (cx + rr * Math.cos(a)), y = (float) (cy + rr * Math.sin(a));
                if (i == 0) path.moveTo(x * s, y * s); else path.lineTo(x * s, y * s);
            }
            stroke.setColor(col); stroke.setStrokeWidth(w * s);
            c.drawPath(path, stroke);
        }
    }

    /** Open arrow head: u, d, l or r. */
    private void tri(Canvas c, float cx, float cy, char dir, int col, float size) {
        float a = size, b = size * 0.7f, d = size * 0.8f;
        switch (dir) {
            case 'u': line(c, cx - a, cy + b, cx, cy - d, col, 4, 1.5f); line(c, cx, cy - d, cx + a, cy + b, col, 4, 1.5f); break;
            case 'd': line(c, cx - a, cy - b, cx, cy + d, col, 4, 1.5f); line(c, cx, cy + d, cx + a, cy - b, col, 4, 1.5f); break;
            case 'l': line(c, cx + b, cy - a, cx - d, cy, col, 4, 1.5f); line(c, cx - d, cy, cx + b, cy + a, col, 4, 1.5f); break;
            default: line(c, cx - b, cy - a, cx + d, cy, col, 4, 1.5f); line(c, cx + d, cy, cx - b, cy + a, col, 4, 1.5f);
        }
    }

    private void txt(Canvas c, String t, float x, float y, float size, int col, Typeface tf, Paint.Align al) {
        tp.setTypeface(tf); tp.setTextSize(size * s); tp.setColor(col); tp.setTextAlign(al);
        c.drawText(t, x * s, y * s, tp);
    }

    /** Wrapped paragraph; returns the y where the next block can start. */
    private float para(Canvas c, float x, float y, String head, String body, float maxW) {
        txt(c, head, x, y + 34, 40, ACC, bold, Paint.Align.LEFT);
        float yy = y + 56 + 14;
        tp.setTypeface(regular); tp.setTextSize(29 * s);
        String rest = body;
        while (rest.length() > 0) {
            int n = tp.breakText(rest, true, maxW * s, null);
            if (n < rest.length()) {
                int sp = rest.lastIndexOf(' ', n);
                if (sp > 0) n = sp;
            }
            String ln = rest.substring(0, n).trim();
            txt(c, ln, x, yy, 29, INK, regular, Paint.Align.LEFT);
            rest = rest.substring(n).trim();
            yy += 38;
        }
        return yy + 16;
    }

    // ---------------------------------------------------------------- pages

    @Override protected void onDraw(Canvas c) {
        int W = getWidth(), H = getHeight();
        if (kind() == NEWS) {
            news.draw(c, W, H, sel, host != null && host.servicesReady(), pages() > 1 ? (page + 1) + " / " + pages() : null);
            postInvalidateDelayed(33);
            return;
        }
        s = H / 1080f;
        float w = W / s;                       // width in design units
        rnd.setSeed(1234L + page * 77L);       // same strokes at every redraw
        fill.setColor(BG);
        c.drawRect(0, 0, W, H, fill);

        String[] titles = mode == 1 ? new String[]{T.t("The Infiltrators : les règles"), T.t("D'où vient ce jeu")}
                : new String[]{T.t("Bienvenue dans Pochette"), T.t("Le menu (1/2)"), T.t("Le menu (2/2)"), T.t("Le mode télécommande"), T.t("Wi-Fi des invités"), T.t("Tes services de contenus"), T.t("À toi de jouer !")};
        if (mode == 2) titles = new String[]{renamed ? T.t("Favoris fait peau neuve et devient Playlists") : T.t("Tes playlists, directement ici")};
        if (mode == 3) titles = new String[]{T.t("Apple Music, un cas à part")};
        txt(c, titles[mode > 0 ? page : kind()], 110, 140, 64, INK, bold, Paint.Align.LEFT);
        line(c, 110, 170, 560, 170, ACC, 5, 2);
        if (pages() > 1) txt(c, (page + 1) + " / " + pages(), w - 110, 118, 30, DIM, medium, Paint.Align.RIGHT);

        if (mode == 1 && page == 0) pageRules(c, w);
        else if (mode == 1) pageCredits(c, w);
        else if (mode == 2) pagePlaylists(c, w);
        else if (mode == 3) pageApple(c, w);
        else if (kind() == NAVIGATE) pageNavigate(c, w);
        else if (kind() == MENU1) pageMenuReading(c, w);
        else if (kind() == REMOTE) pageRemote(c, w);
        else if (kind() == WIFI) pageWifi(c, w);
        else if (kind() == QUEUE) pageQueue(c, w);
        else if (kind() == START) pageStart(c, w);
        else pageMenu(c, w, new int[]{4, 5, 6, 7}, new String[]{"Party games", "Affichage", "Réglages", "À propos"},
                new String[]{T.t("La section des party games : blind test, quiz et autres, à jouer avec tes invités."),
                        T.t("Tout se configure ici : style, vinyle, paroles, fond d'écran, horloge, transparence. Tu peux tout tester en direct."),
                        T.t("Lancement automatique, langue, services de contenus, Wi-Fi des invités, et ce Guide."),
                        T.t("Version, crédits et vie privée.")},
                "", false);

        String nav = choice() ? T.t("◀ ▶ : choisir   ·   OK : valider   ·   Retour : fermer")
                : page < pages() - 1 ? T.t("▶ ou OK : suivant   ·   Retour : fermer")
                : pages() == 1 ? T.t("OK ou Retour : fermer")
                : T.t("◀ : précédent   ·   OK ou Retour : fermer");
        txt(c, nav, w - 110, 1030, 26, DIM, regular, Paint.Align.RIGHT);
    }

    /** Playlists: the services as circles over the covers of the favourites, and what changes. */
    private void pagePlaylists(Canvas c, float w) {
        rect(c, 120, 290, 820, 740, INK, 5, 3);                             // television
        rect(c, 146, 316, 794, 714, DIM, 3, 2);
        line(c, 420, 780, 520, 780, INK, 5, 2);
        line(c, 470, 740, 470, 780, INK, 5, 2);
        for (int i = 0; i < 5; i++) {
            float cx = 226 + i * 122;
            circle(c, cx, 402, 42, i == 1 ? ACC : CORAL, i == 1 ? 6 : 4);
            note(c, cx - 4, 410, i == 1 ? ACC : INK, 0.8f);
        }
        line(c, 186, 486, 330, 486, INK, 4, 1);
        for (int i = 0; i < 4; i++) {
            float x = 186 + i * 148;
            rect(c, x, 520, x + 122, 642, i % 2 == 0 ? ACC : CORAL, 4, 2);
            line(c, x, 668, x + 90, 668, DIM, 4, 1);
        }
        float x = 920, mw = w - 110 - x, y = 250;
        y = para(c, x, y, T.t("Tes services au même endroit"), T.t("Spotify, Deezer, Amazon Music, TIDAL et Qobuz, mais aussi Navidrome et ta Bibliothèque musicale Sonos. Ouvre un rond : tes playlists et tes albums sont là."), mw);
        y = para(c, x, y, T.t("Directement dans Pochette"), T.t("Plus besoin d'ajouter tes playlists aux favoris Sonos. L'ancienne méthode marche toujours : tes favoris sont juste en dessous, et c'est le chemin pour Apple Music."), mw);
        y = para(c, x, y, T.t("Ajouter un service"), T.t("Ceux que tu as déjà connectés apparaissent tout seuls. Pour les autres, choisis « Ajouter un service », en haut de Playlists."), mw);
        para(c, x, y, T.t("Ton préféré en premier"), T.t("Dans un service, choisis « Mettre par défaut » : Playlists s'ouvrira directement dessus."), mw);
    }

    /** Apple Music: a star in the Sonos app on the phone, and the playlist is on the TV. */
    private void pageApple(Canvas c, float w) {
        rrect(c, 120, 320, 340, 760, 34, INK, 5);                            // the Sonos app: the playlist and its star
        rect(c, 156, 370, 304, 518, CORAL, 4, 2);
        note(c, 224, 462, INK, 1.2f);
        line(c, 156, 556, 290, 556, INK, 4, 1);
        line(c, 156, 584, 250, 584, DIM, 3, 1);
        star(c, 230, 668, 42, ACC);
        waves(c, 380, 540, CORAL, 3);
        rect(c, 500, 400, 820, 690, INK, 5, 3);                             // the TV: its circle and the covers
        line(c, 600, 690, 600, 716, INK, 5, 2); line(c, 720, 690, 720, 716, INK, 5, 2);
        circle(c, 556, 462, 28, ACC, 5);
        note(c, 553, 468, ACC, 0.55f);
        for (int i = 0; i < 3; i++) {
            float x = 530 + i * 90;
            rect(c, x, 530, x + 74, 604, i == 0 ? CORAL : DIM, 4, 2);
            line(c, x, 628, x + 52, 628, DIM, 3, 1);
        }
        float x = 920, mw = w - 110 - x, y = 250;
        y = para(c, x, y, T.t("Une limitation d'Apple"), T.t("Malheureusement, Apple ne laisse pas Pochette lire directement tes playlists, comme le font les autres services. Cette limitation vient d'eux."), mw);
        y = para(c, x, y, T.t("Ce que tu trouves ici"), T.t("Uniquement ce que tu as ajouté d'Apple Music à tes favoris Sonos, dans l'application Sonos."), mw);
        y = para(c, x, y, T.t("Ajouter une playlist"), T.t("Dans l'application Sonos, ouvre ta playlist, puis ⋯ › « Ajouter à Mes favoris Sonos ». Elle apparaît ensuite ici."), mw);
        para(c, x, y, T.t("Et la Jam Party ?"), T.t("Apple Music y marche normalement : tes invités cherchent dans tout le catalogue."), mw);
    }

    private void star(Canvas c, float cx, float cy, float r, int col) {
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5, b = a + Math.PI / 5;
            float k = i % 2 == 0 ? r : r * 0.45f, n = i % 2 == 0 ? r * 0.45f : r;
            line(c, cx + (float) Math.cos(a) * k, cy + (float) Math.sin(a) * k, cx + (float) Math.cos(b) * n, cy + (float) Math.sin(b) * n, col, 4, 1);
        }
    }

    private void pageNavigate(Canvas c, float w) {
        // television
        rect(c, 120, 300, 820, 720, INK, 5, 3);
        rect(c, 150, 330, 790, 690, DIM, 3, 2);
        rect(c, 200, 400, 420, 620, CORAL, 4, 2);
        circle(c, 310, 510, 60, ACC, 3);
        line(c, 480, 440, 710, 440, INK, 5, 1.5f);
        line(c, 480, 500, 650, 500, INK, 5, 1.5f);
        line(c, 480, 555, 680, 555, INK, 5, 1.5f);
        line(c, 420, 760, 520, 760, INK, 5, 2);
        line(c, 470, 720, 470, 760, INK, 5, 2);
        // remote
        float cx = 1030, cy = 560;
        rect(c, cx - 140, cy - 210, cx + 140, cy + 230, INK, 5, 3);
        circle(c, cx, cy - 40, 64, ACC, 4);
        txt(c, "OK", cx, cy - 40 + 11, 32, ACC, bold, Paint.Align.CENTER);
        tri(c, cx, cy - 130, 'u', INK, 20); tri(c, cx, cy + 50, 'd', INK, 20);
        tri(c, cx - 102, cy - 40, 'l', INK, 16); tri(c, cx + 102, cy - 40, 'r', INK, 16);
        rect(c, cx - 50, cy + 110, cx + 50, cy + 160, DIM, 3, 2);
        txt(c, T.t("Retour"), cx, cy + 142, 22, DIM, medium, Paint.Align.CENTER);
        // legend
        float x = 1260, mw = w - 110 - x, y = 270;
        y = para(c, x, y, T.t("OK ou ▶"), T.t("Ouvre les commandes de lecture."), mw);
        y = para(c, x, y, T.t("◀"), T.t("Ouvre le menu de gauche."), mw);
        y = para(c, x, y, T.t("▲ ▼ (menu fermé)"), T.t("Change le style d'affichage."), mw);
        y = para(c, x, y, T.t("◀ ▶ maintenu"), T.t("Recule ou avance dans la chanson."), mw);
        para(c, x, y, T.t("Retour"), T.t("Ferme le menu ou revient en arrière."), mw);
        txt(c, T.t("Tu retrouveras ce guide à tout moment dans Réglages › Guide."), 110, 985, 28, DIM, regular, Paint.Align.LEFT);
    }

    /** Page 2/4: reduced menu rail, Lecture last, and a sketch of the bottom control bar. */
    private void pageMenuReading(Canvas c, float w) {
        c.save();
        c.translate(48 * s, 79 * s);
        c.scale(0.62f, 0.62f);
        float x0 = 130, y0 = 260;
        rect(c, x0 - 30, y0 - 40, x0 + 400, y0 + 8 * 88 - 20, DIM, 3, 2);
        for (int i = 0; i < MenuOverlay.SEC_NAMES.length; i++) {
            float y = y0 + i * 88;
            boolean on = i < 4;
            if (on) rect(c, x0 - 10, y - 8, x0 + 380, y + 62, CORAL, 5, 2);
            circle(c, x0 + 32, y + 27, 16, on ? CORAL : DIM, 3);
            txt(c, T.t(MenuOverlay.SEC_NAMES[i]), x0 + 75, y + 27 + 12, 34, on ? INK : DIM, on ? bold : regular, Paint.Align.LEFT);
        }
        c.restore();
        float x = 460, mw = w - 110 - x, y = 205;
        y = para(c, x, y, T.t("Ambiances"), T.t("Des présélections en un clic : la musique de tes services ou de tes favoris, les pièces, le volume, le fond d'écran et le style d'affichage sont mémorisés ensemble. Le mode Météo en est une : le fond d'écran s'adapte seul selon la météo et l'heure de chez toi."), mw);
        y = para(c, x, y, T.t("Playlists"), T.t("Les playlists et albums de tes services, et tes favoris Sonos. Ton préféré peut s'ouvrir en premier."), mw);
        y = para(c, x, y, T.t("Pièces"), T.t("Choisis où le son est diffusé, et tes pièces par défaut (▶)."), mw);
        y = para(c, x, y, T.t("Lecture"), T.t("La barre du bas commande la musique, comme dessiné ci-dessous."), mw);

        // bottom bar sketch, as the real bar: rooms over the "i" (left), controls, volume, up next,
        // a divider, then the timer and the shared queue (right)
        float by = y - 4;
        rrect(c, x, by, w - 110, by + 84, 14, DIM, 3);
        float cy = by + 42;
        txt(c, "■ SALON", x + 26, by + 24, 15, DIM, medium, Paint.Align.LEFT);
        float iy = cy + 13;                                   // the "i": a small square bubble, low on the left
        rect(c, x + 34, iy - 14, x + 62, iy + 14, INK, 3, 1);
        line(c, x + 37, iy + 14, x + 31, iy + 22, INK, 3, 0.5f);
        txt(c, "i", x + 48, iy + 9, 22, INK, bold, Paint.Align.CENTER);
        tri(c, x + 130, cy, 'l', INK, 14); tri(c, x + 152, cy, 'l', INK, 14);
        circle(c, x + 230, cy, 26, ACC, 4);
        tri(c, x + 234, cy, 'r', ACC, 14);
        tri(c, x + 310, cy, 'r', INK, 14); tri(c, x + 332, cy, 'r', INK, 14);
        for (int i = 0; i < 5; i++) rect(c, x + 410 + i * 30, cy - 14, x + 432 + i * 30, cy + 14, i < 3 ? ACC : DIM, 4, 1.5f);
        txt(c, T.t("À SUIVRE"), x + 630, cy - 8, 22, DIM, medium, Paint.Align.LEFT);
        txt(c, T.t("Titre suivant — Artiste"), x + 630, cy + 24, 26, INK, regular, Paint.Align.LEFT);
        line(c, x + 1150, cy - 26, x + 1150, cy + 26, DIM, 3, 0.5f);      // divider
        float ax = x + 1215, fx = x + 1295;
        circle(c, ax, cy + 3, 16, INK, 4);                                 // timer (alarm clock)
        line(c, ax, cy - 6, ax, cy + 3, INK, 4, 1); line(c, ax, cy + 3, ax + 7, cy + 7, INK, 4, 1);
        line(c, ax - 15, cy - 19, ax - 7, cy - 12, INK, 4, 1); line(c, ax + 15, cy - 19, ax + 7, cy - 12, INK, 4, 1);
        line(c, ax - 22, cy + 34, ax + 22, cy + 34, ACC, 4, 1);
        circle(c, fx - 12, cy + 10, 5, INK, 4); circle(c, fx + 4, cy + 7, 5, INK, 4);   // shared queue: two notes and a plus
        line(c, fx - 7, cy + 10, fx - 7, cy - 10, INK, 3, 0.5f); line(c, fx + 9, cy + 7, fx + 9, cy - 13, INK, 3, 0.5f);
        line(c, fx - 7, cy - 10, fx + 9, cy - 13, INK, 4, 0.5f);
        line(c, fx + 14, cy - 12, fx + 26, cy - 12, INK, 3, 0.5f); line(c, fx + 20, cy - 18, fx + 20, cy - 6, INK, 3, 0.5f);

        float[] tx = {x + 230, x + 480, x + 820, ax};
        for (float t : tx) line(c, t, by + 90, t, by + 118, CORAL, 4, 1);
        line(c, fx + 4, by + 90, fx + 4, by + 152, CORAL, 4, 1);          // longer: its label sits one row lower
        float ly = by + 150;
        txt(c, T.t("Pause, suivant"), tx[0], ly, 26, INK, regular, Paint.Align.CENTER);
        txt(c, T.t("Flèches ▲ ▼ : volume"), tx[1], ly, 26, INK, regular, Paint.Align.CENTER);
        txt(c, T.t("Un appui : muet"), tx[1], ly + 34, 26, INK, regular, Paint.Align.CENTER);
        txt(c, T.t("Appui long : volume de toutes les pièces"), tx[1], ly + 68, 26, INK, regular, Paint.Align.CENTER);
        txt(c, T.t("Titres à suivre"), tx[2], ly, 26, INK, regular, Paint.Align.CENTER);
        tp.setTypeface(regular); tp.setTextSize(26 * s);
        float half = tp.measureText(T.t("Minuteur")) / s / 2f;              // a long word stays clear of the next line
        txt(c, T.t("Minuteur"), Math.min(tx[3], fx - 8 - half), ly, 26, INK, regular, Paint.Align.CENTER);
        txt(c, T.t("Jam Party"), fx + 4, ly + 34, 26, INK, regular, Paint.Align.CENTER);
    }

    private void pageMenu(Canvas c, float w, int[] hl, String[] heads, String[] bodies, String footer, boolean closing) {
        float x0 = 130, y0 = 260;
        rect(c, x0 - 30, y0 - 40, x0 + 400, y0 + 8 * 88 - 20, DIM, 3, 2);
        for (int i = 0; i < MenuOverlay.SEC_NAMES.length; i++) {
            float y = y0 + i * 88;
            boolean on = false;
            for (int h : hl) if (h == i) on = true;
            if (on) rect(c, x0 - 10, y - 8, x0 + 380, y + 62, CORAL, 5, 2);
            circle(c, x0 + 32, y + 27, 16, on ? CORAL : DIM, 3);
            txt(c, T.t(MenuOverlay.SEC_NAMES[i]), x0 + 75, y + 27 + 12, 34, on ? INK : DIM, on ? bold : regular, Paint.Align.LEFT);
        }
        float x = 720, mw = w - 110 - x, y = 240;
        for (int i = 0; i < heads.length; i++) y = para(c, x, y, T.t(heads[i]), bodies[i], mw);
        if (footer.length() > 0) txt(c, footer, 110, 985, 28, DIM, regular, Paint.Align.LEFT);
    }

    /** Rounded sketchy rectangle. */
    private void rrect(Canvas c, float x0, float y0, float x1, float y1, float r, int col, float w) {
        for (int pass = 0; pass < 2; pass++) {
            path.reset();
            boolean first = true;
            float[][] arcs = {{x1 - r, y0 + r, -90, 0}, {x1 - r, y1 - r, 0, 90}, {x0 + r, y1 - r, 90, 180}, {x0 + r, y0 + r, 180, 270}};
            for (float[] a : arcs) {
                for (int i = 0; i <= 8; i++) {
                    double ang = Math.toRadians(a[2] + (a[3] - a[2]) * i / 8.0);
                    float x = (float) (a[0] + r * Math.cos(ang)) + (rnd.nextFloat() * 2 - 1) * 2;
                    float y = (float) (a[1] + r * Math.sin(ang)) + (rnd.nextFloat() * 2 - 1) * 2;
                    if (first) { path.moveTo(x * s, y * s); first = false; } else path.lineTo(x * s, y * s);
                }
            }
            path.close();
            stroke.setColor(col); stroke.setStrokeWidth(w * s);
            c.drawPath(path, stroke);
        }
    }

    private void waves(Canvas c, float cx, float cy, int col, int n) {
        for (int i = 0; i < n; i++) {
            float r = 26 + i * 26;
            path.reset();
            for (int a = -40; a <= 40; a += 8) {
                double ang = Math.toRadians(a);
                float x = (float) (cx + r * Math.cos(ang)) + (rnd.nextFloat() - 0.5f) * 3;
                float y = (float) (cy + r * Math.sin(ang)) + (rnd.nextFloat() - 0.5f) * 3;
                if (a == -40) path.moveTo(x * s, y * s); else path.lineTo(x * s, y * s);
            }
            stroke.setColor(col); stroke.setStrokeWidth(4 * s);
            c.drawPath(path, stroke);
        }
    }

    private void note(Canvas c, float x, float y, int col, float k) {
        float r = 11 * k;
        circle(c, x, y, r * 0.8f, col, 6 * k);
        line(c, x + r - 2, y, x + r - 2, y - 46 * k, col, 5, 1);
        line(c, x + r - 2, y - 46 * k, x + r + 20 * k, y - 28 * k, col, 5, 1);
    }

    private void satellite(Canvas c, float cx, float y0) {
        rrect(c, cx - 34, y0, cx + 34, y0 + 170, 16, INK, 5);
        circle(c, cx, y0 + 46, 14, DIM, 3); circle(c, cx, y0 + 112, 22, DIM, 3);
        line(c, cx - 24, y0 + 170, cx + 24, y0 + 170, INK, 5, 1.5f); line(c, cx, y0 + 170, cx, y0 + 195, INK, 5, 1.5f);
    }

    /** The Infiltrators, page 1/2: the rules of the hidden-role game of the Games menu. */
    private void pageRules(Canvas c, float w) {
        // the two boards: 5 spaces for the loyal side, 6 for the traitors, a few cards already played
        txt(c, T.t("Loyaux"), 130, 300, 30, ACC, bold, Paint.Align.LEFT);
        for (int i = 0; i < 5; i++) {
            rect(c, 130 + i * 100, 320, 210 + i * 100, 430, ACC, 4, 2);
            if (i < 2) rect(c, 146 + i * 100, 338, 194 + i * 100, 412, ACC, 3, 1);
        }
        txt(c, T.t("Traîtres"), 130, 500, 30, CORAL, bold, Paint.Align.LEFT);
        for (int i = 0; i < 6; i++) {
            rect(c, 130 + i * 100, 520, 210 + i * 100, 630, CORAL, 4, 2);
            if (i < 3) rect(c, 146 + i * 100, 538, 194 + i * 100, 612, CORAL, 3, 1);
        }
        // two phones voting yes / no
        for (int k = 0; k < 2; k++) {
            float px = 200 + k * 230, py = 690;
            rrect(c, px, py, px + 130, py + 230, 22, INK, 4);
            circle(c, px + 65, py + 115, 34, k == 0 ? ACC : CORAL, 4);
            if (k == 0) { line(c, px + 48, py + 117, px + 62, py + 132, ACC, 5, 1); line(c, px + 62, py + 132, px + 86, py + 100, ACC, 5, 1); }
            else { line(c, px + 50, py + 100, px + 80, py + 130, CORAL, 5, 1); line(c, px + 80, py + 100, px + 50, py + 130, CORAL, 5, 1); }
        }
        float x = 760, mw = w - 110 - x, y = 230;
        y = para(c, x, y, T.t("Deux camps"), T.t("Les loyaux sont les plus nombreux. Les traîtres se connaissent et cachent un chef. Chacun découvre son rôle en secret sur son téléphone."), mw);
        y = para(c, x, y, T.t("Chaque tour"), T.t("Le meneur propose un second et toute la table vote. Si c'est oui, le duo choisit en secret la carte posée : loyale ou traîtresse."), mw);
        y = para(c, x, y, T.t("Pour gagner"), T.t("Loyaux : 5 cartes loyales, ou éliminer le chef. Traîtres : 6 cartes traîtresses, ou faire élire leur chef second après 3 cartes traîtresses."), mw);
        txt(c, T.t("De 5 à 10 joueurs. Un thème change les noms et les images, jamais les règles."), 110, 985, 28, DIM, regular, Paint.Align.LEFT);
    }

    /** The Infiltrators, page 2/2: where the game comes from, and the free resources it uses. */
    private void pageCredits(Canvas c, float w) {
        // an open rule book, and a heart: thanks to the authors who made their game free
        float bx = 140, by = 330;
        rrect(c, bx, by, bx + 250, by + 330, 14, INK, 5);
        rrect(c, bx + 250, by, bx + 500, by + 330, 14, INK, 5);
        line(c, bx + 250, by + 10, bx + 250, by + 320, DIM, 4, 1);
        for (int i = 0; i < 6; i++) {
            line(c, bx + 34, by + 60 + i * 40, bx + 216 - (i % 3) * 30, by + 60 + i * 40, DIM, 4, 1.5f);
            line(c, bx + 284, by + 60 + i * 40, bx + 466 - ((i + 1) % 3) * 30, by + 60 + i * 40, DIM, 4, 1.5f);
        }
        path.reset();
        float hx = 390, hy = 760, r = 34;
        path.moveTo(hx * s, (hy + r * 1.6f) * s);
        path.cubicTo((hx - r * 2.2f) * s, (hy + r * 0.2f) * s, (hx - r * 1.2f) * s, (hy - r * 1.4f) * s, hx * s, (hy - r * 0.4f) * s);
        path.cubicTo((hx + r * 1.2f) * s, (hy - r * 1.4f) * s, (hx + r * 2.2f) * s, (hy + r * 0.2f) * s, hx * s, (hy + r * 1.6f) * s);
        stroke.setColor(CORAL); stroke.setStrokeWidth(5 * s);
        c.drawPath(path, stroke);
        float x = 760, mw = w - 110 - x, y = 230;
        y = para(c, x, y, "Secret Hitler", T.t("The Infiltrators reprend la mécanique de Secret Hitler, créé par Mike Boxleiter, Tommy Maranges, Max Temkin et Mac Schubert (Goat, Wolf & Cabbage), et distribué par ses auteurs sous licence Creative Commons BY-NC-SA 4.0. Il s'inscrit aussi dans la famille des jeux à rôles cachés comme Mafia (Dimitri Davidoff, 1986) et Les Loups-garous."), mw);
        y = para(c, x, y, T.t("Réécrit et original"), T.t("Les règles ont été réécrites, et les thèmes, textes et illustrations sont originaux. Ce jeu n'est ni affilié ni approuvé par les auteurs de Secret Hitler. Merci à eux d'avoir rendu leur jeu libre."), mw);
        y = para(c, x, y, T.t("Ressources libres"), T.t("Ressources libres utilisées : polices Playfair Display et UnifrakturMaguntia (licence OFL), Special Elite et Mountains of Christmas (licence Apache 2.0) ; noms des rennes : poème A Visit from St. Nicholas (1823), domaine public."), mw);
        txt(c, T.t("Retrouve ces pages avec le « i » du dossier The Infiltrators."), 110, 985, 28, DIM, regular, Paint.Align.LEFT);
    }

    /** The shared queue: a guest's phone sends a song into the queue on the TV; which services, how to start, what it needs. */
    private void pageQueue(Canvas c, float w) {
        float px = 120, py = 330;                                      // phone: a search box and songs with a « + »
        rrect(c, px, py, px + 220, py + 440, 34, INK, 5);
        rrect(c, px + 24, py + 44, px + 196, py + 84, 10, ACC, 4);
        circle(c, px + 46, py + 62, 8, ACC, 3); line(c, px + 52, py + 68, px + 60, py + 76, ACC, 3, 0.5f);
        for (int i = 0; i < 4; i++) {
            float y = py + 128 + i * 68;
            line(c, px + 28, y, px + 126 - (i % 2) * 24, y, INK, 4, 1); line(c, px + 28, y + 20, px + 96, y + 20, DIM, 3, 1);
            rect(c, px + 152, y - 14, px + 192, y + 26, CORAL, 3, 1);
            line(c, px + 162, y + 6, px + 182, y + 6, CORAL, 4, 0.5f); line(c, px + 172, y - 4, px + 172, y + 16, CORAL, 4, 0.5f);
        }
        waves(c, 360, 550, CORAL, 3);                                  // to the queue on the TV
        rect(c, 480, 400, 800, 690, INK, 5, 3);
        line(c, 580, 690, 580, 716, INK, 5, 2); line(c, 700, 690, 700, 716, INK, 5, 2);
        for (int i = 0; i < 4; i++) {                                  // the services of Playlists
            circle(c, 536 + i * 69, 456, 25, i == 0 ? ACC : CORAL, i == 0 ? 5 : 4);
            note(c, 533 + i * 69, 462, i == 0 ? ACC : INK, 0.5f);
        }
        for (int i = 0; i < 3; i++) {                                  // the queue, with the songs of the guests
            float y = 532 + i * 54;
            rect(c, 506, y - 14, 542, y + 22, i == 0 ? ACC : i == 1 ? CORAL : DIM, 3, 1);
            line(c, 562, y + 4, i == 1 ? 760 : 730 - i * 20, y + 4, i > 1 ? DIM : INK, 4, 1);
        }
        note(c, 860, 470, ACC, 1f);
        para(c, 120, 800, T.t("Bon à savoir"), T.t("Active l'UPnP dans l'app Sonos. Pour la Jam Party, lance d'abord une musique depuis Playlists.")
                + (host != null && host.youtube() ? " " + T.t("YouTube Music n'est pas pris en charge.") : ""), 740);
        float x = 960, mw = w - 110 - x, y = 230;
        y = para(c, x, y, T.t("Connecte-les une seule fois"), T.t("Tes playlists et tes albums arrivent dans Playlists. Et pendant la Jam Party, tes invités cherchent leurs chansons dans ces mêmes services : ils scannent le QR code de la télé, sans appli ni compte."), mw);
        y = para(c, x, y, T.t("Choisis les tiens"), T.t("Spotify, Deezer, Amazon Music, TIDAL, Qobuz ou ton serveur Navidrome : la télé te guide, un QR code à la fois."), mw);
        y = para(c, x, y, T.t("Et Apple Music ?"), T.t("Apple ne laisse pas Pochette lire tes playlists. Ajoute-les à tes favoris Sonos : tu les retrouveras dans Playlists. La Jam Party, elle, marche normalement."), mw);
        buttons(c, x, y + 20, T.t("Continuer"), T.t("Tu pourras le faire plus tard dans Réglages › Tes services de contenus."));
    }

    /** « Configurer maintenant » and the way on, with where to find the setting later. */
    private void buttons(Canvas c, float x, float by, String on1, String later) {
        String[] b = {T.t("Configurer maintenant"), on1};
        float bx = x;
        for (int i = 0; i < 2; i++) {
            tp.setTypeface(bold); tp.setTextSize(32 * s);
            float bw = tp.measureText(b[i]) / s + 80;
            boolean on = sel == i;
            fill.setColor(on ? ACC : 0x22FFFFFF);
            c.drawRoundRect(new android.graphics.RectF(bx * s, by * s, (bx + bw) * s, (by + 76) * s), 38 * s, 38 * s, fill);
            txt(c, b[i], bx + bw / 2f, by + 50, 32, on ? BG : INK, bold, Paint.Align.CENTER);
            bx += bw + 30;
        }
        txt(c, later, x, by + 126, 26, DIM, regular, Paint.Align.LEFT);
    }

    /** The remote mode: OK held 3 s on the music screen, then the arrows control the music of the whole house. */
    private void pageRemote(Canvas c, float w) {
        float cx = 560, cy = 590;
        rect(c, cx - 150, cy - 230, cx + 150, cy + 250, INK, 5, 3);
        circle(c, cx, cy - 40, 70, ACC, 4);
        txt(c, "OK", cx, cy - 40 + 12, 34, ACC, bold, Paint.Align.CENTER);
        tri(c, cx, cy - 165, 'u', INK, 20); tri(c, cx, cy + 85, 'd', INK, 20);
        tri(c, cx - 125, cy - 40, 'l', INK, 16); tri(c, cx + 125, cy - 40, 'r', INK, 16);
        float x = 900, mw = w - 110 - x, y = 250;
        y = para(c, x, y, T.t("OK maintenu 3 secondes"), T.t("Sur l'écran de la musique : active ou désactive le mode. Une petite icône de télécommande s'affiche en bas à gauche tant qu'il est actif."), mw);
        y = para(c, x, y, T.t("◀ ▶"), T.t("Titre précédent, titre suivant."), mw);
        y = para(c, x, y, T.t("▲ ▼"), T.t("Volume des pièces qui diffusent la musique, toutes ensemble."), mw);
        para(c, x, y, T.t("Bon à savoir"), T.t("OK ouvre toujours le menu. Le mode ne touche ni aux jeux ni aux menus, et s'arrête quand tu quittes Pochette. Réglages › Mode télécommande peut l'activer seul 30 s après le lancement d'une musique."), mw);
    }

    /** Last page while no guest Wi-Fi is saved: set it up now, or later (Réglages › Wi-Fi des invités). */
    private void pageWifi(Canvas c, float w) {
        // the TV shows a QR code; Wi-Fi waves go from it to a phone, which connects
        rect(c, 110, 360, 540, 650, INK, 5, 3);                       // television
        line(c, 250, 650, 250, 678, INK, 5, 2); line(c, 400, 650, 400, 678, INK, 5, 2);
        float qx = 235, qy = 395, cell = 20;                         // QR code: 9 × 9 cells, three corner eyes
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(INK);
        c.drawRect(qx * s - 8 * s, qy * s - 8 * s, (qx + 9 * cell + 8) * s, (qy + 9 * cell + 8) * s, fill);
        fill.setColor(BG);
        int[][] eyes = {{0, 0}, {0, 6}, {6, 0}};
        long bits = 0x5A3C96E1B4D27L;
        for (int r = 0; r < 9; r++) for (int k = 0; k < 9; k++) {
            boolean eye = (r < 3 && k < 3) || (r < 3 && k > 5) || (r > 5 && k < 3);
            if (eye) continue;
            if (((bits >> ((r * 9 + k) % 50)) & 1) == 0) continue;
            c.drawRect((qx + k * cell + 2) * s, (qy + r * cell + 2) * s, (qx + (k + 1) * cell - 2) * s, (qy + (r + 1) * cell - 2) * s, fill);
        }
        for (int[] e : eyes) {
            float ex = qx + e[1] * cell, ey = qy + e[0] * cell;
            c.drawRect(ex * s, ey * s, (ex + 3 * cell) * s, (ey + 3 * cell) * s, fill);
            fill.setColor(INK);
            c.drawRect((ex + 6) * s, (ey + 6) * s, (ex + 3 * cell - 6) * s, (ey + 3 * cell - 6) * s, fill);
            fill.setColor(BG);
            c.drawRect((ex + 14) * s, (ey + 14) * s, (ex + 3 * cell - 14) * s, (ey + 3 * cell - 14) * s, fill);
        }
        waves(c, 560, 505, CORAL, 3);                                  // they stop before the phone
        float px = 660, py = 360;                                      // smartphone, upright
        rrect(c, px, py, px + 170, py + 340, 30, INK, 5);
        rrect(c, px + 12, py + 14, px + 158, py + 326, 20, DIM, 3);
        rrect(c, px + 58, py + 22, px + 112, py + 36, 7, INK, 3);
        line(c, px + 60, py + 314, px + 110, py + 314, INK, 5, 1);
        float wx = px + 85, wy = py + 200;                             // on its screen: the Wi-Fi sign, joined
        for (int i = 0; i < 3; i++) {
            float r = 22 + i * 20;
            path.reset();
            for (int a = -135; a <= -45; a += 9) {
                double ang = Math.toRadians(a);
                float x = (float) (wx + r * Math.cos(ang)), y = (float) (wy + r * Math.sin(ang));
                if (a == -135) path.moveTo(x * s, y * s); else path.lineTo(x * s, y * s);
            }
            stroke.setColor(ACC); stroke.setStrokeWidth(5 * s);
            c.drawPath(path, stroke);
        }
        fill.setColor(ACC);
        c.drawCircle(wx * s, (wy - 4) * s, 7 * s, fill);
        line(c, px + 62, py + 248, px + 78, py + 264, ACC, 5, 1);     // ✓
        line(c, px + 78, py + 264, px + 110, py + 232, ACC, 5, 1);
        float x = 900, mw = w - 110 - x, y = 250;
        y = para(c, x, y, T.t("Optionnel, mais pratique"), T.t("Pour les jeux et la Jam Party, les téléphones de tes invités doivent être sur le même Wi-Fi que la télé."), mw);
        y = para(c, x, y, T.t("Un seul scan"), T.t("Enregistre le réseau invités une fois : Pochette affichera un petit QR code pour s'y connecter, sans donner le mot de passe."), mw);
        buttons(c, x, y + 40, T.t("Plus tard"), T.t("Tu pourras le faire plus tard dans Réglages › Wi-Fi des invités."));
    }

    private void pageStart(Canvas c, float w) {
        // smartphone -> television with a record, around it a sound system
        float px = 130, py = 350;
        rrect(c, px, py, px + 190, py + 400, 34, INK, 5);
        rrect(c, px + 12, py + 14, px + 178, py + 386, 24, DIM, 3);
        rrect(c, px + 61, py + 22, px + 129, py + 38, 8, INK, 3);
        line(c, px + 65, py + 374, px + 125, py + 374, INK, 5, 1);
        rect(c, px + 36, py + 78, px + 154, py + 196, CORAL, 4, 2);
        circle(c, px + 95, py + 137, 26, ACC, 3);
        line(c, px + 36, py + 226, px + 130, py + 226, INK, 4, 1); line(c, px + 36, py + 252, px + 90, py + 252, DIM, 4, 1);
        circle(c, px + 95, py + 312, 26, ACC, 4);
        line(c, px + 88, py + 302, px + 88, py + 322, ACC, 4, 1); line(c, px + 88, py + 302, px + 106, py + 312, ACC, 4, 1); line(c, px + 106, py + 312, px + 88, py + 322, ACC, 4, 1);
        waves(c, 345, 550, CORAL, 3);
        // television
        rect(c, 560, 330, 1060, 590, INK, 5, 3);
        rect(c, 585, 352, 1035, 568, DIM, 3, 2);
        circle(c, 810, 460, 58, CORAL, 4); circle(c, 810, 460, 34, ACC, 3); circle(c, 810, 460, 8, INK, 3);
        line(c, 700, 590, 700, 615, INK, 5, 2); line(c, 920, 590, 920, 615, INK, 5, 2);
        // sound system: soundbar, satellites, subwoofer
        rrect(c, 580, 640, 1040, 698, 18, INK, 5);
        for (int i = 0; i < 5; i++) circle(c, 640 + i * 85, 669, 10, DIM, 3);
        satellite(c, 505, 420); satellite(c, 1115, 420);
        rrect(c, 1070, 650, 1180, 760, 14, INK, 5);
        circle(c, 1125, 705, 35, DIM, 3); circle(c, 1125, 705, 13, DIM, 3);
        note(c, 1000, 430, ACC, 1.2f);
        note(c, 650, 500, ACC, 1.0f);
        float x = 1290, mw = w - 110 - x, y = 330;
        y = para(c, x, y, T.t("Pour commencer"), T.t("Lance une musique depuis ton smartphone (appli Sonos) ou depuis le menu Playlists de Pochette."), mw);
        txt(c, T.t("Bonne ambiance !"), x, y + 50, 50, CORAL, bold, Paint.Align.LEFT);
        txt(c, T.t("Retrouve ce guide à tout moment dans Réglages › Guide."), 110, 985, 28, DIM, regular, Paint.Align.LEFT);
    }
}
