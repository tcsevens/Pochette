package app.pochette.tv.ui;

import app.pochette.tv.core.T;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;

/**
 * The quick guide: full-screen pages, one idea and one colour each. Shown once at the first launch; from Settings › Guide
 * with a few more pages. The same look serves The Infiltrators, Apple Music and what is new (see NewsPage).
 */
public final class GuideView extends View {
    public interface Host {
        void guideClosed();
        boolean wifiMissing();
        /** Open the set-up screen; true when it is open (the guide waits for it to close). */
        boolean setupWifi();
        boolean setupServices();
        boolean youtube();
        /** A service whose playlists are shown is connected already. */
        boolean servicesReady();
        /** News: to the set-up of the services, then to Playlists. */
        void connectServices();
        void showPlaylists();
    }

    private static final int WELCOME = 0, MENU = 1, SERVICES = 2, GUESTS = 3, REMOTE = 4, BAR = 5, START = 6, NEWS = 7, RULES = 8, CREDITS = 9, APPLE = 10;
    private static final int[] FIRST = {WELCOME, MENU, SERVICES, GUESTS, START}, FULL = {WELCOME, MENU, SERVICES, GUESTS, REMOTE, BAR, START, NEWS};
    private static final int[][] COLOURS = {{0xFF0B1F6B, 0xFF3A0CA3, 0xFFA01FC4}, {0xFF05445E, 0xFF0A7D8C, 0xFF14B8A6}, {0xFF3A0CA3, 0xFF7B1FE0, 0xFFE0287D}, {0xFF7A0F3C, 0xFFE0287D, 0xFFFF8A3D},
            {0xFF16213E, 0xFF33418F, 0xFF5B7CFF}, {0xFF16213E, 0xFF33418F, 0xFF5B7CFF}, {0xFF8A2A06, 0xFFF0641E, 0xFFFFB02E}, null,
            {0xFF2B0A12, 0xFF7A1C22, 0xFFC0392B}, {0xFF2B0A12, 0xFF7A1C22, 0xFFC0392B}, {0xFF4A0618, 0xFFC2183B, 0xFFFA5A6E}};
    private static final int WHITE = 0xFFFFFFFF, SOFT = 0xDDFFFFFF, YELLOW = 0xFFFFE14D, DARK = 0xFF2A0845, NIGHT = 0xFF120A1F;

    public static final int NEWS_NUMBER = NewsPage.NUMBER;
    private int[] order = FIRST;
    private int page, sel;                                          // sel: on a page with two buttons, the one chosen

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), picture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path path = new Path();
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD), medium = Typeface.create("sans-serif-medium", Typeface.NORMAL),
            regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Icons icons = new Icons();
    private final ServiceLogos logos;
    private final NewsPage news;
    private Host host;

    public GuideView(Context c) {
        super(c);
        news = new NewsPage(c);
        logos = new ServiceLogos(c);
        setFocusable(false);
        setSoundEffectsEnabled(false);
        setVisibility(GONE);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setHost(Host h) { host = h; }
    public boolean active() { return getVisibility() == VISIBLE; }

    private void show(int... pages) { order = pages; setVisibility(VISIBLE); turn(0); }
    /** The guide of the first launch. */
    public void open() { show(FIRST); }
    /** The same from the settings, with what is good to know later and what is new. */
    public void openFull() { show(FULL); }
    /** The Infiltrators: its rules, then where the game comes from (credits). */
    public void openInfiltrators() { show(RULES, CREDITS); }
    /** Why the circle of Apple Music only holds favourites: shown at its first opening, then from its button. */
    public void openApple() { show(APPLE); }
    /** What is new, once after the update to a big version. */
    public void openNews() { show(NEWS); }

    private int kind() { return order[page]; }
    private boolean last() { return page == order.length - 1; }
    private boolean wifi() { return host != null && host.wifiMissing(); }
    private boolean ready() { return host != null && host.servicesReady(); }
    private boolean choice() { return kind() == SERVICES || kind() == NEWS || kind() == GUESTS && wifi(); }
    private void turn(int p) { page = p; sel = kind() == SERVICES && ready() ? 1 : 0; invalidate(); }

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
            boolean ready = ready();
            close();
            if (host != null) { if (ready) host.showPlaylists(); else host.connectServices(); }
        } else if (choice() && ok && sel == 0) {
            int k = kind();
            turn(page + 1);                                  // the guide comes back there once the set-up screen is closed
            if (host != null && (k == GUESTS ? host.setupWifi() : host.setupServices())) setVisibility(GONE);
        } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_DOWN || ok) {
            if (!last()) turn(page + 1); else if (ok) close();
        } else if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_UP) {
            if (page > 0) turn(page - 1);
        }
    }

    /** Back from a set-up screen opened by one of its pages. */
    public void resume() { setVisibility(VISIBLE); invalidate(); }

    // ---------------------------------------------------------------- drawing, in 1080-high design units

    @Override protected void onDraw(Canvas c) {
        int W = getWidth(), H = getHeight();
        if (kind() == NEWS) {
            news.draw(c, W, H, sel, ready(), order.length > 1 ? (page + 1) + " / " + order.length : null);
            postInvalidateDelayed(33);
            return;
        }
        float s = H / 1080f, w = W / s;
        c.save();
        c.scale(s, s);
        fill.setColor(WHITE);
        fill.setShader(new LinearGradient(0, 0, w, 620, COLOURS[kind()], new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, 1080, fill);
        fill.setShader(null);
        switch (kind()) {
            case WELCOME: welcome(c, w); break;
            case MENU: menu(c, w); break;
            case SERVICES: services(c, w); break;
            case GUESTS: guests(c, w); break;
            case REMOTE: remoteMode(c, w); break;
            case BAR: bar(c, w); break;
            case START: start(c, w); break;
            case RULES: rules(c, w); break;
            case CREDITS: credits(c, w); break;
            default: apple(c, w);
        }
        float x = kind() == MENU ? 470 : 110;
        if (order.length > 1) for (int i = 0; i < order.length; i++) {
            float dw = i == page ? 46 : 14;
            box(c, x, 992, dw, 14, 7, i == page ? YELLOW : 0x66FFFFFF);
            x += dw + 14;
        }
        if (order.length > 1) x += 20;
        text(c, T.t("Retour : fermer"), x, 1008, 26, regular, 0xB3FFFFFF);
        buttons(c, w);
        c.restore();
    }

    private void buttons(Canvas c, float w) {
        String a, b = null;
        if (kind() == SERVICES) { a = ready() ? T.t("Ajouter un service") : T.t("Connecter mes services"); b = ready() ? T.t("Suivant") : T.t("Plus tard"); }
        else if (kind() == GUESTS && wifi()) { a = T.t("Enregistrer mon Wi-Fi"); b = T.t("Plus tard"); }
        else a = kind() == APPLE ? T.t("Compris") : !last() ? T.t("Suivant") : kind() == START ? T.t("Commencer") : T.t("Fermer");
        float right = w - 100;
        if (b != null) right = button(c, right, b, sel == 1) - 26;
        button(c, right, a, b == null || sel == 0);
    }

    /** Ends at {@code right}; returns where it starts. */
    private float button(Canvas c, float right, String t, boolean on) {
        float bw = width(t, 32, bold) + 88, x = right - bw, y = 944;
        if (on) box(c, x - 7, y - 7, bw + 14, 94, 47, YELLOW);
        box(c, x, y, bw, 80, 40, on ? WHITE : 0x33FFFFFF);
        text(c, t, x + 44, y + 51, 32, bold, on ? DARK : WHITE);
        return x;
    }

    private void box(Canvas c, float x, float y, float bw, float bh, float r, int col) {
        fill.setColor(col);
        rf.set(x, y, x + bw, y + bh);
        c.drawRoundRect(rf, r, r, fill);
    }
    private void frame(Canvas c, float x, float y, float bw, float bh, float r, int col, float pen) {
        stroke.setColor(col); stroke.setStrokeWidth(pen);
        rf.set(x, y, x + bw, y + bh);
        c.drawRoundRect(rf, r, r, stroke);
    }
    private void disc(Canvas c, float x, float y, float r, int col) { fill.setColor(col); c.drawCircle(x, y, r, fill); }
    private void line(Canvas c, int col, float pen, float... xy) {
        path.reset();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        stroke.setColor(col); stroke.setStrokeWidth(pen);
        c.drawPath(path, stroke);
    }
    private void shape(Canvas c, int col, float... xy) {
        path.reset();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close();
        fill.setColor(col);
        c.drawPath(path, fill);
    }
    private void cover(Canvas c, int i, float x, float y, float side) {
        rf.set(x, y, x + side, y + side);
        c.drawBitmap(news.covers()[i % news.covers().length], null, rf, picture);
    }

    private void pen(float size, Typeface tf, int col) { tp.setTextSize(size); tp.setTypeface(tf); tp.setColor(col); }
    private float width(String t, float size, Typeface tf) { pen(size, tf, 0); return tp.measureText(t); }
    private void text(Canvas c, String t, float x, float y, float size, Typeface tf, int col) { pen(size, tf, col); c.drawText(t, x, y, tp); }
    private void end(Canvas c, String t, float right, float y, float size, Typeface tf, int col) { text(c, t, right - width(t, size, tf), y, size, tf, col); }
    private float block(Canvas c, String t, float x, float y, float bw, float size, Typeface tf, int col) { return block(c, t, x, y, bw, size, tf, col, Layout.Alignment.ALIGN_NORMAL); }
    /** Wrapped text from its top; returns where it ends. */
    private float block(Canvas c, String t, float x, float y, float bw, float size, Typeface tf, int col, Layout.Alignment al) {
        pen(size, tf, col);
        StaticLayout l = new StaticLayout(t, tp, Math.round(bw), al, tf == bold ? 1f : 1.12f, 0f, false);
        c.save();
        c.translate(x, y);
        l.draw(c);
        c.restore();
        return y + l.getHeight();
    }
    /** Small yellow line, then the title; returns where the text goes. */
    private float head(Canvas c, String tag, String title, float x, float y, float bw, float size) {
        tp.setLetterSpacing(0.1f);
        text(c, tag, x, y + 28, 27, bold, kind() == START ? WHITE : YELLOW);
        tp.setLetterSpacing(0f);
        return block(c, title, x - 3, y + 44, bw, size, bold, WHITE) + 18;
    }
    private float note(Canvas c, String t, float x, float y, float bw) { return block(c, t, x, y, bw, 27, regular, 0xD0FFFFFF) + 20; }
    /** A yellow number, a name and what it means. */
    private float row(Canvas c, String n, String name, String t, float x, float y, float bw) {
        disc(c, x + 28, y + 30, 28, YELLOW);
        text(c, n, x + 28 - width(n, 30, bold) / 2, y + 41, 30, bold, DARK);
        text(c, name, x + 80, y + 34, 34, bold, WHITE);
        return block(c, t, x + 80, y + 46, bw - 80, 28, regular, SOFT) + 24;
    }

    // ---------------------------------------------------------------- pages

    private void welcome(Canvas c, float w) {
        float y = head(c, T.t("TA TÉLÉCOMMANDE"), T.t("Bienvenue sur Pochette"), 110, 290, 660, 84);
        block(c, T.t("Quatre gestes, et c'est tout : voici ce que fait ta télécommande."), 110, y, 620, 34, regular, SOFT);
        remote(c, w - 700, T.t("Le menu"), T.t("La barre de lecture"), T.t("OK ou ▶"), T.t("Le style d'affichage"), T.t("Revenir"));
    }

    /** The remote in the middle of {@code cx}, and what its keys do; back: null when it has nothing special. */
    private void remote(Canvas c, float cx, String left, String right, String rightKey, String up, String back) {
        float top = 110, cy = top + 250;
        fill.setColor(WHITE);
        fill.setShader(new LinearGradient(0, top, 0, top + 760, 0xFF3B3350, 0xFF15101F, Shader.TileMode.CLAMP));
        rf.set(cx - 170, top, cx + 170, top + 760);
        c.drawRoundRect(rf, 90, 90, fill);
        fill.setShader(null);
        frame(c, cx - 170, top, 340, 760, 90, 0x33FFFFFF, 3);
        int lead = 0x88FFFFFF;
        line(c, lead, 3, cx, cy - 124, cx, cy - 190, cx + 208, cy - 190);
        line(c, lead, 3, cx + 132, cy, cx + 208, cy);
        line(c, lead, 3, cx - 132, cy, cx - 208, cy);
        disc(c, cx, cy, 132, 0xFF0C0814);
        disc(c, cx, cy, 56, YELLOW);
        text(c, "OK", cx - width("OK", 38, bold) / 2, cy + 13, 38, bold, DARK);
        shape(c, WHITE, cx, cy - 112, cx + 16, cy - 88, cx - 16, cy - 88);
        shape(c, WHITE, cx, cy + 112, cx + 16, cy + 88, cx - 16, cy + 88);
        shape(c, WHITE, cx - 112, cy, cx - 88, cy - 16, cx - 88, cy + 16);
        shape(c, WHITE, cx + 112, cy, cx + 88, cy - 16, cx + 88, cy + 16);
        if (back != null) line(c, lead, 3, cx - 108, cy + 240, cx - 208, cy + 240);
        disc(c, cx - 70, cy + 240, 38, 0xFF0C0814);
        disc(c, cx + 70, cy + 240, 38, 0xFF0C0814);
        line(c, WHITE, 6, cx - 60, cy + 227, cx - 78, cy + 240, cx - 60, cy + 253);
        end(c, left, cx - 226, cy - 4, 33, bold, WHITE); end(c, "◀", cx - 226, cy + 36, 27, regular, SOFT);
        text(c, right, cx + 226, cy - 4, 33, bold, WHITE); text(c, rightKey, cx + 226, cy + 36, 27, regular, SOFT);
        text(c, up, cx + 226, cy - 186, 33, bold, WHITE); text(c, "▲ ▼", cx + 226, cy - 146, 27, regular, SOFT);
        if (back != null) { end(c, back, cx - 226, cy + 236, 33, bold, WHITE); end(c, T.t("Retour"), cx - 226, cy + 276, 27, regular, SOFT); }
    }

    /** The menu as it is on screen, and next to each line what it holds. */
    private void menu(Canvas c, float w) {
        fill.setColor(0xE6080507);
        c.drawRect(0, 0, 375, 1080, fill);
        String[] names = MenuOverlay.SEC_NAMES, what = {T.t("Pause, volume, titres à suivre et minuteur"), T.t("Musique, pièces, volume et fond d'écran en un clic"),
                T.t("Tes playlists et tes albums, service par service"), T.t("Là où le son est diffusé"), T.t("Blind test, quiz et autres jeux avec tes invités"),
                T.t("Style, paroles, fond d'écran et horloge"), T.t("Services, langue, Wi-Fi des invités et ce guide"), T.t("Version, crédits et vie privée")};
        float x = 470, y = head(c, T.t("LE MENU"), T.t("◀ l'ouvre à tout moment"), x, 46, w - 110 - x, 64), step = 91, top = y + 12;
        tp.setLetterSpacing(0.15f);
        text(c, "POCHETTE", 48, top - 20, 20, medium, 0x80FFFFFF);
        tp.setLetterSpacing(0f);
        for (int i = 0; i < names.length; i++) {
            float cy = top + i * step + 40;
            boolean on = i == 0;
            if (on) box(c, 27, cy - 40, 321, 80, 21, WHITE);
            int fg = on ? 0xFF170D12 : 0xE6FFFFFF;
            icons.icon(c, MenuOverlay.SEC_ICONS[i], 67, cy, 33, fg);
            text(c, T.t(names[i]), 108, cy + 10, 27, on ? bold : regular, fg);
            line(c, 0x77FFFFFF, 3, 372, cy, 440, cy);
            disc(c, 440, cy, 8, YELLOW);
            text(c, what[i], x, cy + 11, 32, medium, WHITE);
        }
    }

    private void services(Canvas c, float w) {
        float bw = 880, y = head(c, T.t("TES SERVICES"), T.t("Toute ta musique au même endroit"), 110, 120, bw, 84);
        y = block(c, T.t("Connecte tes services une seule fois : tes playlists et tes albums arrivent dans Playlists, les ambiances, les party games et la Jam Party."), 110, y, bw, 34, regular, SOFT) + 28;
        y = note(c, T.t("Apple Music : ajoute tes playlists à tes favoris Sonos, elles apparaissent ici. Apple ne laisse pas Pochette les lire directement."), 110, y, bw);
        y = note(c, T.t("Bon à savoir : l'UPnP doit être activé dans l'app Sonos."), 110, y, bw);
        if (host != null && host.youtube()) note(c, T.t("YouTube Music n'est pas pris en charge."), 110, y, bw);
        String[] all = {"spotify", "tidal", "qobuz", "deezer", "amazon", "navidrome", "library", "apple"};
        int[][] at = {{1235, 245, 105}, {1475, 200, 85}, {1710, 330, 100}, {1150, 500, 90}, {1410, 480, 120}, {1670, 570, 90}, {1265, 740, 85}, {1505, 755, 95}};
        for (int i = 0; i < all.length; i++) logos.draw(c, all[i], w - 1920 + at[i][0], at[i][1], at[i][2]);
    }

    private void guests(Canvas c, float w) {
        float bw = 800, y = head(c, "JAM PARTY", T.t("Tes invités choisissent aussi"), 110, 120, bw, 84);
        y = block(c, T.t("Ils scannent le QR code de la télé et ajoutent leurs chansons, sans appli ni compte."), 110, y, bw - 60, 34, regular, SOFT) + 30;
        y = block(c, T.t("Le Wi-Fi des invités"), 110, y, bw, 32, bold, WHITE) + 6;
        note(c, T.t("Leur téléphone doit être sur le même Wi-Fi que la télé. Enregistre ton réseau une fois, et Pochette affiche un QR code pour s'y connecter, sans donner le mot de passe."), 110, y, bw - 60);
        c.save();
        c.rotate(-5, w - 800, 470);
        box(c, w - 965, 305, 330, 330, 30, WHITE);
        QrDraw.draw(c, "Pochette, Jam Party", w - 945, 325, 290, DARK, 0xFFE0287D);
        c.restore();
        c.save();
        c.rotate(5, w - 385, 480);
        phone(c, w - 560, 130, 360, 700);
        box(c, w - 528, 178, 296, 56, 28, 0x33FFFFFF);
        text(c, T.t("Chercher une chanson"), w - 504, 215, 23, regular, SOFT);
        for (int i = 0; i < 6; i++) {
            float y0 = 262 + i * 88;
            cover(c, i * 5 + 2, w - 528, y0, 64);
            box(c, w - 446, y0 + 14, 140 - i % 3 * 24, 12, 6, WHITE);
            box(c, w - 446, y0 + 38, 92 - i % 2 * 20, 10, 5, 0x77FFFFFF);
            disc(c, w - 256, y0 + 32, 22, YELLOW);
            line(c, DARK, 4, w - 265, y0 + 32, w - 247, y0 + 32); line(c, DARK, 4, w - 256, y0 + 23, w - 256, y0 + 41);
        }
        c.restore();
    }

    private void phone(Canvas c, float x, float y, float pw, float ph) { box(c, x, y, pw, ph, 50, NIGHT); frame(c, x, y, pw, ph, 50, 0x55FFFFFF, 8); }

    private void start(Canvas c, float w) {
        float y = head(c, T.t("C'EST PARTI"), T.t("À toi de jouer !"), 110, 290, 740, 92);
        y = block(c, T.t("Lance une playlist depuis le menu Playlists, ou depuis l'app Sonos de ton téléphone. Pochette s'occupe du reste."), 110, y, 720, 34, regular, WHITE) + 28;
        note(c, T.t("Retrouve ce guide à tout moment dans Réglages › Guide."), 110, y, 720);
        float x = w - 970;
        box(c, x - 10, 180, 880, 520, 26, 0xFF0A0610);
        fill.setColor(WHITE);
        fill.setShader(new LinearGradient(x, 190, x + 860, 690, 0xFF2B1055, 0xFFC0392B, Shader.TileMode.CLAMP));
        rf.set(x, 190, x + 860, 690);
        c.drawRoundRect(rf, 16, 16, fill);
        fill.setShader(null);
        cover(c, 0, x + 60, 290, 300);
        tp.setLetterSpacing(0.15f);
        text(c, T.t("SALON"), x + 410, 372, 22, medium, 0xB3FFFFFF);
        tp.setLetterSpacing(0f);
        text(c, T.t("Ta chanson"), x + 410, 438, 54, bold, WHITE);
        text(c, T.t("Ton artiste"), x + 410, 486, 32, regular, SOFT);
        box(c, x + 410, 540, 380, 8, 4, 0x55FFFFFF); box(c, x + 410, 540, 170, 8, 4, YELLOW);
        box(c, x + 130, 740, 600, 78, 39, NIGHT);
        frame(c, x + 130, 740, 600, 78, 39, 0x33FFFFFF, 3);
    }

    private void remoteMode(Canvas c, float w) {
        float bw = 600, y = head(c, T.t("MODE TÉLÉCOMMANDE"), T.t("La musique au bout des doigts"), 110, 150, bw, 70);
        y = block(c, T.t("Garde OK appuyé 3 secondes sur l'écran de la musique : les flèches changent de titre et règlent le volume."), 110, y, bw, 33, regular, SOFT) + 28;
        y = note(c, T.t("OK ouvre toujours le menu. Refais le même geste pour arrêter le mode."), 110, y, bw);
        note(c, T.t("Le mode télécommande peut s'activer automatiquement : pour cela, va dans Réglages et active l'option."), 110, y, bw);
        remote(c, w - 620, T.t("Titre précédent"), T.t("Titre suivant"), "▶", T.t("Le volume"), null);
    }

    private void bar(Canvas c, float w) {
        float y = head(c, T.t("LA BARRE DE LECTURE"), T.t("Tout pour piloter la musique"), 110, 80, w - 220, 84);
        block(c, T.t("OK ou ▶ sur l'écran de la musique l'affiche en bas."), 110, y, w - 220, 34, regular, SOFT);
        float x = 110, bw = w - 220, top = 400, cy = top + 65;
        box(c, x, top, bw, 130, 30, 0xCC0D0A1A);
        float[] at = {x + bw * 0.13f, x + bw * 0.37f, x + bw * 0.59f, x + bw * 0.775f, x + bw * 0.925f};
        line(c, WHITE, 5, at[0] - 106, cy - 14, at[0] - 122, cy, at[0] - 106, cy + 14); line(c, WHITE, 5, at[0] - 86, cy - 14, at[0] - 102, cy, at[0] - 86, cy + 14);
        disc(c, at[0], cy, 42, YELLOW);
        box(c, at[0] - 13, cy - 16, 9, 32, 3, DARK); box(c, at[0] + 4, cy - 16, 9, 32, 3, DARK);
        line(c, WHITE, 5, at[0] + 86, cy - 14, at[0] + 102, cy, at[0] + 86, cy + 14); line(c, WHITE, 5, at[0] + 106, cy - 14, at[0] + 122, cy, at[0] + 106, cy + 14);
        for (int i = 0; i < 5; i++) box(c, at[1] - 91 + i * 38, cy - 17, 30, 34, 7, i < 3 ? YELLOW : 0x55FFFFFF);
        text(c, T.t("À SUIVRE"), at[2] - 90, cy - 14, 20, medium, 0xB3FFFFFF);
        text(c, T.t("Titre suivant"), at[2] - 90, cy + 24, 30, regular, WHITE);
        stroke.setColor(WHITE); stroke.setStrokeWidth(5);
        c.drawCircle(at[3], cy + 4, 20, stroke);
        line(c, WHITE, 5, at[3], cy - 8, at[3], cy + 4, at[3] + 9, cy + 9); line(c, WHITE, 5, at[3] - 21, cy - 18, at[3] - 11, cy - 25); line(c, WHITE, 5, at[3] + 21, cy - 18, at[3] + 11, cy - 25);
        disc(c, at[4] - 16, cy + 14, 7, WHITE); disc(c, at[4] + 5, cy + 10, 7, WHITE);
        line(c, WHITE, 4, at[4] - 11, cy + 14, at[4] - 11, cy - 15, at[4] + 10, cy - 19, at[4] + 10, cy + 10);
        line(c, WHITE, 4, at[4] + 22, cy - 10, at[4] + 38, cy - 10); line(c, WHITE, 4, at[4] + 30, cy - 18, at[4] + 30, cy - 2);
        String[] n = {T.t("Lecture"), T.t("Volume"), T.t("À suivre"), T.t("Minuteur"), "Jam Party"},
                d = {T.t("Pause, précédent, suivant"), T.t("▲ ▼ pour régler, OK pour couper, OK maintenu pour toutes les pièces"), T.t("Les prochains titres"), T.t("Coupe la musique"), T.t("Le QR code des invités")};
        float[] wide = {360, 400, 300, 240, 230};
        for (int i = 0; i < n.length; i++) {
            line(c, YELLOW, 4, at[i], top + 146, at[i], top + 172);
            text(c, n[i], at[i] - width(n[i], 32, bold) / 2, top + 218, 32, bold, WHITE);
            block(c, d[i], at[i] - wide[i] / 2, top + 232, wide[i], 27, regular, SOFT, Layout.Alignment.ALIGN_CENTER);
        }
        block(c, T.t("◀ ▶ maintenu sur l'écran de la musique : recule ou avance dans la chanson."), 110, 826, w - 220, 29, regular, SOFT);
    }

    private void rules(Canvas c, float w) {
        float bw = 860, y = head(c, "THE INFILTRATORS", T.t("Démasque les traîtres"), 110, 50, bw, 74) + 6;
        y = row(c, "1", T.t("Deux camps"), T.t("Les loyaux sont les plus nombreux. Les traîtres se connaissent et cachent un chef. Ton téléphone te donne ton rôle en secret."), 110, y, bw);
        y = row(c, "2", T.t("À chaque tour"), T.t("Le meneur propose un second et la table vote. Si c'est oui, le duo choisit en secret la carte posée."), 110, y, bw);
        y = row(c, "3", T.t("Pour gagner"), T.t("Loyaux : 5 cartes loyales, ou éliminer le chef. Traîtres : 6 cartes traîtresses, ou faire élire leur chef second après 3 cartes traîtresses."), 110, y, bw);
        note(c, T.t("De 5 à 10 joueurs. Un thème change les noms et les images, jamais les règles."), 110, y, bw);
        cards(c, w - 850, 260, T.t("Loyaux"), 5, 2, 0xFFFFD27A);
        cards(c, w - 850, 530, T.t("Traîtres"), 6, 3, 0xFFFF6B57);
    }
    private void cards(Canvas c, float x, float y, String name, int n, int done, int col) {
        text(c, name, x, y, 30, bold, WHITE);
        for (int i = 0; i < n; i++) { box(c, x + i * 126, y + 22, 110, 154, 14, i < done ? col : 0x33000000); frame(c, x + i * 126, y + 22, 110, 154, 14, col, 3); }
    }

    private void credits(Canvas c, float w) {
        float bw = w - 220, y = head(c, "THE INFILTRATORS", T.t("D'où vient ce jeu"), 110, 80, bw, 84) + 10;
        y = row(c, "1", "Secret Hitler", T.t("The Infiltrators reprend la mécanique de Secret Hitler, créé par Mike Boxleiter, Tommy Maranges, Max Temkin et Mac Schubert (Goat, Wolf & Cabbage), et distribué par ses auteurs sous licence Creative Commons BY-NC-SA 4.0. Il s'inscrit aussi dans la famille des jeux à rôles cachés comme Mafia (Dimitri Davidoff, 1986) et Les Loups-garous."), 110, y, bw);
        y = row(c, "2", T.t("Réécrit et original"), T.t("Les règles ont été réécrites, et les thèmes, textes et illustrations sont originaux. Ce jeu n'est ni affilié ni approuvé par les auteurs de Secret Hitler. Merci à eux d'avoir rendu leur jeu libre."), 110, y, bw);
        y = row(c, "3", T.t("Ressources libres"), T.t("Ressources libres utilisées : polices Playfair Display et UnifrakturMaguntia (licence OFL), Special Elite et Mountains of Christmas (licence Apache 2.0) ; noms des rennes : poème A Visit from St. Nicholas (1823), domaine public."), 110, y, bw);
        note(c, T.t("Retrouve ces pages avec le « i » du dossier The Infiltrators."), 110, y + 6, bw);
    }

    private void apple(Canvas c, float w) {
        float bw = 760, y = head(c, "APPLE MUSIC", T.t("Un petit détour par tes favoris"), 110, 90, bw, 80);
        y = block(c, T.t("Apple ne laisse pas Pochette lire tes playlists. Cette limite vient d'eux, mais il y a une solution :"), 110, y, bw, 33, regular, SOFT) + 28;
        y = row(c, "1", T.t("Dans l'app Sonos"), T.t("Ouvre ta playlist, puis ⋯ › « Ajouter à Mes favoris Sonos »."), 110, y, bw);
        y = row(c, "2", T.t("Dans Pochette"), T.t("Elle apparaît dans le rond Apple Music."), 110, y, bw);
        note(c, T.t("La Jam Party marche normalement : tes invités cherchent dans tout le catalogue."), 110, y, bw);
        float x = w - 960;
        phone(c, x, 170, 330, 620);
        cover(c, 4, x + 65, 226, 200);
        box(c, x + 50, 456, 230, 14, 7, WHITE); box(c, x + 95, 484, 140, 10, 5, 0x77FFFFFF);
        box(c, x + 32, 560, 266, 58, 29, YELLOW);
        float tw = width(T.t("Favoris Sonos"), 23, bold);
        text(c, T.t("Favoris Sonos"), x + 165 - tw / 2 + 14, 597, 23, bold, DARK);
        star(c, x + 165 - tw / 2 - 8, 588, 13);
        line(c, YELLOW, 9, x + 352, 480, x + 404, 480); line(c, YELLOW, 9, x + 384, 460, x + 404, 480, x + 384, 500);
        box(c, x + 430, 270, 450, 420, 26, 0xFF0A0610); box(c, x + 440, 280, 430, 400, 16, NIGHT);
        logos.draw(c, "apple", x + 510, 350, 40);
        for (int i = 0; i < 6; i++) cover(c, new int[]{4, 9, 1, 6, 3, 10}[i], x + 470 + i % 3 * 128, 416 + i / 3 * 126, 112);
    }
    private void star(Canvas c, float cx, float cy, float r) {
        float[] xy = new float[20];
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float k = i % 2 == 0 ? r : r * 0.45f;
            xy[i * 2] = cx + (float) Math.cos(a) * k; xy[i * 2 + 1] = cy + (float) Math.sin(a) * k;
        }
        shape(c, DARK, xy);
    }
}
