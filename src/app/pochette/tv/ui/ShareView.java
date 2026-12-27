package app.pochette.tv.ui;

import app.pochette.tv.core.QrCode;
import app.pochette.tv.core.T;
import app.pochette.tv.party.QueueServer;
import app.pochette.tv.party.BgSetupServer;
import app.pochette.tv.party.WifiSetupServer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;

import java.util.List;

/**
 * Full-screen invitation: step 1 a QR code that joins the guest Wi-Fi (skippable, only when one is set up),
 * step 2 the QR code of the shared queue with the last songs added. Also hosts the Wi-Fi setup screen.
 */
public final class ShareView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface bold = Typeface.create("sans-serif-black", Typeface.NORMAL);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private QueueServer server;
    private WifiSetupServer setup;
    private BgSetupServer bgSrv;
    private boolean logMode, backupMode;
    private String wifiQr = "", wifiName = "";
    private int stage;

    public ShareView(Context c) {
        super(c);
        setFocusable(false);
        setSoundEffectsEnabled(false);
        setVisibility(GONE);
    }

    public boolean active() { return getVisibility() == VISIBLE; }
    /** wifiQr = QR payload to join the guest network, "" to skip step 1. */
    private boolean cardMode;            // the queue as a card over the music (from the bottom bar)
    public void openCard(QueueServer s, String wifiQr, String wifiName) {
        open(s, wifiQr, wifiName);
        cardMode = true;
    }
    public void open(QueueServer s, String wifiQr, String wifiName) {
        cardMode = false;
        server = s; setup = null;
        this.wifiQr = wifiQr; this.wifiName = wifiName;
        stage = 1;                               // one screen: the Wi-Fi panel sits beside the queue code
        setVisibility(VISIBLE); invalidate();
    }
    /** The screen with the address where the phone enters the Wi-Fi name and password. */
    public void openSetup(WifiSetupServer w) { setup = w; server = null; setVisibility(VISIBLE); invalidate(); }
    /** The screen with the address where the phone sends custom background videos. */
    public void openBg(BgSetupServer b, boolean log) { logMode = log; backupMode = false; bgSrv = b; setup = null; server = null; setVisibility(VISIBLE); invalidate(); }
    /** The screen with the address of the page where a backup is downloaded or restored from a phone. */
    private app.pochette.tv.party.ThemeServer themeSrv;
    /** The screen with the address of the page where themes of The Infiltrators are imported and exported. */
    public void openThemes(app.pochette.tv.party.ThemeServer t) { themeSrv = t; logMode = false; backupMode = false; bgSrv = null; setup = null; server = null; setVisibility(VISIBLE); invalidate(); }
    private app.pochette.tv.party.BirthdayFormServer bday;

    /** The screen with the address of the page where the birthday of an ambiance is typed. */
    public void openBirthday(app.pochette.tv.party.BirthdayFormServer b) { bday = b; themeSrv = null; logMode = false; backupMode = false; bgSrv = null; setup = null; server = null; setVisibility(VISIBLE); invalidate(); }
    private ServicesWizard svc;

    /** The music services of the Jam Party, one after the other. */
    public void openServices(app.pochette.tv.party.ServiceSetupServer v) { svc = new ServicesWizard(v, this); bday = null; themeSrv = null; logMode = false; backupMode = false; bgSrv = null; setup = null; server = null; setVisibility(VISIBLE); invalidate(); }
    public void openBackup(BgSetupServer b) { logMode = false; backupMode = true; bgSrv = b; setup = null; server = null; setVisibility(VISIBLE); invalidate(); }
    private Runnable closed;
    /** Called once, when this screen closes (the guide goes on). */
    public void whenClosed(Runnable r) { closed = r; }
    public void close() {
        cardMode = false;
        boolean reload = backupMode && bgSrv != null && bgSrv.restored() > 0;
        backupMode = false;
        if (setup != null) { setup.stop(); setup = null; }
        if (bgSrv != null) { bgSrv.stop(); bgSrv = null; }
        if (themeSrv != null) { themeSrv.stop(); themeSrv = null; }
        if (bday != null) { bday.stop(); bday = null; }
        if (svc != null) { svc.stop(); svc = null; }
        setVisibility(GONE);
        Runnable r = closed;
        closed = null;
        if (r != null) r.run();
        if (reload && getContext() instanceof android.app.Activity) ((android.app.Activity) getContext()).recreate();
    }
    public void handleKey(int code) {
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
        if (svc != null) { if (!svc.key(code)) close(); }
        else if (code == KeyEvent.KEYCODE_BACK) close();
        else if (setup != null || bgSrv != null || themeSrv != null || bday != null) { if (ok) close(); }
        else if (stage == 0 && (ok || code == KeyEvent.KEYCODE_DPAD_RIGHT)) { stage = 1; invalidate(); }
        else if (ok) close();
    }

    void txt(Canvas c, String t, float x, float y, float size, int color, Typeface tf, Paint.Align a, float s) {
        tp.setTypeface(tf); tp.setTextSize(size * s); tp.setColor(color); tp.setTextAlign(a);
        c.drawText(t, x, y, tp);
    }

    /** Wrapped paragraph in the left column; returns the next free y. */
    float wrap(Canvas c, String t, float x, float y, float size, int color, Typeface tf, float maxW, float s) {
        tp.setTypeface(tf); tp.setTextSize(size * s); tp.setColor(color); tp.setTextAlign(Paint.Align.LEFT);
        String rest = t;
        while (rest.length() > 0) {
            int n = tp.breakText(rest, true, maxW, null);
            if (n < rest.length()) { int sp = rest.lastIndexOf(' ', n); if (sp > 0) n = sp; }
            c.drawText(rest.substring(0, n).trim(), x, y, tp);
            rest = rest.substring(n).trim();
            y += size * 1.45f * s;
        }
        return y;
    }

    void qr(Canvas c, String text, float x0, float y0, float size) {
        fill.setShader(null);
        fill.setColor(0xFFFFFFFF); c.drawRoundRect(new android.graphics.RectF(x0, y0, x0 + size, y0 + size), size * 0.04f, size * 0.04f, fill);
        QrDraw.draw(c, text, x0, y0, size);
    }

    /** Why the guest Wi-Fi is worth setting up (left column, under the setup instructions). */
    private float txtBelow(Canvas c, float s, float x0) {
        float maxW = x0 - 90 * s - 70 * s;
        float y = 470 * s;
        txt(c, T.t("À quoi ça sert ?"), 90 * s, y, 34, 0xFFF2C66B, bold, Paint.Align.LEFT, s);
        y += 52 * s;
        y = wrap(c, T.t("Quand tes invités rejoignent un jeu (blind test, quiz…) ou ajoutent une chanson à la file, leur téléphone doit être sur le même Wi-Fi que la télé."), 90 * s, y, 28, 0xB0FFFFFF, regular, maxW, s) + 14 * s;
        y = wrap(c, T.t("Avec ce QR code, ils s'y connectent d'un seul scan, sans que tu leur donnes le mot de passe."), 90 * s, y, 28, 0xB0FFFFFF, regular, maxW, s);
        return y;
    }

    /** The shared queue over the music: a white card on the right with its code, the Wi-Fi panel under it. */
    private void drawCard(Canvas c, int W, int H, float s) {
        float cw = 520 * s, x = W - 80 * s - cw, y = 90 * s, qs = 400 * s, ch = 600 * s;
        android.graphics.RectF r = new android.graphics.RectF(x, y, x + cw, y + ch);
        fill.setColor(0x66000000);
        c.drawRoundRect(new android.graphics.RectF(x + 6 * s, y + 10 * s, x + cw + 6 * s, y + ch + 10 * s), 30 * s, 30 * s, fill);
        fill.setColor(0xFFFFFFFF);
        c.drawRoundRect(r, 30 * s, 30 * s, fill);
        tp.setLetterSpacing(0.16f);
        txt(c, T.t("Jam Party").toUpperCase(T.locale()), x + cw / 2f, y + 58 * s, 24, QrDraw.ACCENT, bold, Paint.Align.CENTER, s);
        tp.setLetterSpacing(0f);
        QrDraw.draw(c, server.url(), x + (cw - qs) / 2f, y + 80 * s, qs);
        txt(c, T.t("Scanne pour ajouter une chanson"), x + cw / 2f, y + 528 * s, 28, 0xFF26215C, bold, Paint.Align.CENTER, s);
        int n = server.recent().size();
        String sub = n == 0 ? T.t("Même Wi-Fi que la télé.") : n + (n == 1 ? T.t(" chanson ajoutée ce soir") : T.t(" chansons ajoutées ce soir"));
        txt(c, sub, x + cw / 2f, y + 570 * s, 22, 0xFF534AB7, regular, Paint.Align.CENTER, s);
        if (wifiQr.length() > 0) WifiCard.joinPanel(c, x - 60 * s, y + ch + 24 * s, cw + 60 * s, wifiQr, wifiName, bold, regular, s);
        txt(c, T.t("OK ou Retour : fermer (la Jam Party reste ouverte)"), x + cw, H - 30 * s, 22, 0xB0FFFFFF, regular, Paint.Align.RIGHT, s);
        postInvalidateDelayed(1000);
    }

    @Override protected void onDraw(Canvas c) {
        int W = getWidth(), H = getHeight();
        float s = H / 1080f;
        if (cardMode && server != null) { drawCard(c, W, H, s); return; }
        fill.setColor(0xFF16102E);
        c.drawRect(0, 0, W, H, fill);
        float size = 620 * s, x0 = W - 90 * s - size, y0 = 300 * s;
        if (themeSrv != null) {
            txt(c, T.t("Mes thèmes"), 90 * s, 150 * s, 72, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
            txt(c, T.t("Scanne ce QR code avec ton téléphone"), 90 * s, 240 * s, 36, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
            txt(c, T.t("Crée, modifie, importe ou exporte tes thèmes."), 90 * s, 292 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            txt(c, T.t("Les thèmes restent sur cette télé."), 90 * s, 336 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            if (themeSrv.last().length() > 0)
                wrap(c, T.t("Reçu : « ") + themeSrv.last() + T.t(" » est dans le dossier The Infiltrators."), 90 * s, 440 * s, 34, 0xFF34D27B, bold, x0 - 160 * s, s);
            else if (themeSrv.error().length() > 0) txt(c, themeSrv.error(), 90 * s, 440 * s, 30, 0xFFFF7A5C, regular, Paint.Align.LEFT, s);
            qr(c, themeSrv.url(), x0, y0, size);
            txt(c, T.t("Sur un ordinateur, tape cette adresse :"), 90 * s, 700 * s, 30, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            txt(c, themeSrv.url().replace("http://", ""), 90 * s, 790 * s, 72, 0xFFF2C66B, bold, Paint.Align.LEFT, s);
            txt(c, T.t("(même Wi-Fi que la télé)"), 90 * s, 845 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
            txt(c, T.t("OK ou Retour : fermer"), 90 * s, 1030 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
            postInvalidateDelayed(1000);
            return;
        }
        if (bgSrv != null) {
            if (logMode) {
                txt(c, T.t("Journal"), 90 * s, 150 * s, 72, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
                txt(c, T.t("Scanne le QR code pour lire tout le journal sur ton téléphone."), 90 * s, 225 * s, 30, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
                java.util.List<String> lg = app.pochette.tv.core.Journal.tail(16);
                if (lg.isEmpty()) txt(c, T.t("Rien à signaler."), 90 * s, 310 * s, 30, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
                for (int i = 0; i < lg.size(); i++) {
                    tp.setTypeface(regular); tp.setTextSize(21 * s); tp.setColor(0xCCFFFFFF); tp.setTextAlign(Paint.Align.LEFT);
                    c.drawText(android.text.TextUtils.ellipsize(lg.get(i), new android.text.TextPaint(tp), W - 90 * s - size - 160 * s, android.text.TextUtils.TruncateAt.END).toString(), 90 * s, (290 + i * 40) * s, tp);
                }
                String u = bgSrv.url() + "/report";
                qr(c, u, x0, y0, size);
                txt(c, u.replace("http://", ""), x0 + size / 2f, y0 + size + 50 * s, 24, 0x90FFFFFF, regular, Paint.Align.CENTER, s);
                txt(c, T.t("OK ou Retour : fermer"), 90 * s, 1030 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
                postInvalidateDelayed(1000);
                return;
            }
            if (backupMode) {
                txt(c, T.t("Sauvegarde et restauration"), 90 * s, 150 * s, 72, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
                txt(c, T.t("Scanne ce QR code avec ton téléphone ou ton ordinateur"), 90 * s, 240 * s, 36, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
                txt(c, T.t("Télécharge tes ambiances et réglages, ou restaure un fichier."), 90 * s, 292 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
                txt(c, T.t("Ni mots de passe, ni services de musique, ni tes vidéos."), 90 * s, 336 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
                if (app.pochette.tv.party.ThemeStore.hasOwn()) {              // own Infiltrators themes are files of their own
                    txt(c, T.t("Tes thèmes The Infiltrators ne sont pas inclus :"), 90 * s, 380 * s, 28, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
                    txt(c, T.t("exporte-les depuis The Infiltrators › Créer un thème."), 90 * s, 416 * s, 28, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
                }
                if (bgSrv.restored() > 0) txt(c, T.t("Restauré : appuie sur OK pour recharger l'écran."), 90 * s, 490 * s, 34, 0xFF34D27B, bold, Paint.Align.LEFT, s);
                String u = bgSrv.url() + "/backup";
                qr(c, u, x0, y0, size);
                txt(c, u.replace("http://", ""), x0 + size / 2f, y0 + size + 50 * s, 24, 0x90FFFFFF, regular, Paint.Align.CENTER, s);
                txt(c, T.t("OK ou Retour : fermer"), 90 * s, 1030 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
                postInvalidateDelayed(1000);
                return;
            }
            txt(c, T.t("Mes fonds d'écran"), 90 * s, 150 * s, 72, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
            txt(c, T.t("Scanne ce QR code avec ton téléphone"), 90 * s, 240 * s, 36, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
            txt(c, T.t("Choisis une vidéo MP4 sur la page qui s'ouvre."), 90 * s, 292 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            txt(c, T.t("Elle reste sur cette télé."), 90 * s, 336 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            if (bgSrv.received() > 0) txt(c, T.t("Reçu : le fond est dans la liste des écrans."), 90 * s, 440 * s, 34, 0xFF34D27B, bold, Paint.Align.LEFT, s);
            if (bgSrv.error().length() > 0) txt(c, bgSrv.error(), 90 * s, 500 * s, 30, 0xFFFF7A5C, regular, Paint.Align.LEFT, s);
            qr(c, bgSrv.url(), x0, y0, size);
            txt(c, bgSrv.url().replace("http://", ""), x0 + size / 2f, y0 + size + 50 * s, 24, 0x90FFFFFF, regular, Paint.Align.CENTER, s);
            txt(c, T.t("OK ou Retour : fermer"), 90 * s, 1030 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
            postInvalidateDelayed(1000);
            return;
        }
        if (bday != null) {
            txt(c, T.t("Anniversaire"), 90 * s, 150 * s, 72, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
            if (bday.saved()) {
                txt(c, T.t("Enregistré"), 90 * s, 240 * s, 40, 0xFF34D27B, bold, Paint.Align.LEFT, s);
                txt(c, bday.savedText(), 90 * s, 300 * s, 30, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            } else {
                txt(c, T.t("Scanne ce QR code avec ton téléphone"), 90 * s, 240 * s, 36, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
                txt(c, T.t("Tape le prénom, et l'âge si tu veux, sur la page qui s'ouvre."), 90 * s, 292 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
                txt(c, T.t("Quand l'ambiance sera lancée, la télé fêtera cette personne."), 90 * s, 336 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            }
            qr(c, bday.url(), x0, y0, size);
            txt(c, bday.url().replace("http://", ""), x0 + size / 2f, y0 + size + 50 * s, 24, 0x90FFFFFF, regular, Paint.Align.CENTER, s);
            txt(c, T.t("OK ou Retour : fermer"), 90 * s, 1030 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
            postInvalidateDelayed(1000);
            return;
        }
        if (svc != null) { svc.draw(c, W, H, s, bold, regular); return; }
        if (setup != null) {
            txt(c, T.t("Wi-Fi des invités"), 90 * s, 150 * s, 72, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
            if (setup.saved()) {
                txt(c, T.t("Enregistré"), 90 * s, 240 * s, 40, 0xFF34D27B, bold, Paint.Align.LEFT, s);
                txt(c, T.t("Le QR code Wi-Fi sera proposé à tes invités."), 90 * s, 300 * s, 30, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            } else {
                txt(c, T.t("Scanne ce QR code avec ton téléphone"), 90 * s, 240 * s, 36, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
                txt(c, T.t("Tape le nom et le mot de passe du réseau invités sur la page qui s'ouvre."), 90 * s, 292 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
                txt(c, T.t("Ils restent sur cette télé."), 90 * s, 336 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            }
            txtBelow(c, s, x0);
            qr(c, setup.url(), x0, y0, size);
            txt(c, setup.url().replace("http://", ""), x0 + size / 2f, y0 + size + 50 * s, 24, 0x90FFFFFF, regular, Paint.Align.CENTER, s);
            txt(c, T.t("OK ou Retour : fermer"), 90 * s, 1030 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
            postInvalidateDelayed(1000);
            return;
        }
        if (server == null) return;
        boolean two = wifiQr.length() > 0;
        if (stage == 0) {
            txt(c, T.t("Étape 1 sur 2"), 90 * s, 110 * s, 30, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
            txt(c, T.t("Rejoindre le Wi-Fi"), 90 * s, 190 * s, 72, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
            txt(c, T.t("Scanne ce QR code avec l'appareil photo du téléphone."), 90 * s, 255 * s, 36, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
            txt(c, T.t("Réseau : ") + wifiName, 90 * s, 320 * s, 34, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
            qr(c, wifiQr, x0, y0, size);
            txt(c, T.t("Déjà connecté ? OK pour passer à l'étape 2"), 90 * s, 1030 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
            return;
        }
        txt(c, T.t("Jam Party"), 90 * s, 190 * s, 72, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
        txt(c, T.t("Scanne le QR code pour ajouter une chanson"), 90 * s, 255 * s, 36, 0xFFF2C66B, regular, Paint.Align.LEFT, s);
        txt(c, T.t("Aucune appli, aucun compte : juste ton navigateur (même Wi-Fi)."), 90 * s, 302 * s, 28, 0xB0FFFFFF, regular, Paint.Align.LEFT, s);
        float ly = 440;
        if (two) {
            WifiCard.joinPanel(c, 90 * s, 360 * s, x0 - 90 * s - 110 * s, wifiQr, wifiName, bold, regular, s);
            ly = 690;
        }
        txt(c, T.t("Ajoutées récemment"), 90 * s, ly * s, 32, 0xFFFFFFFF, bold, Paint.Align.LEFT, s);
        List<String> rec = server.recent();
        if (rec.isEmpty()) txt(c, T.t("Rien pour l'instant"), 90 * s, (ly + 60) * s, 30, 0x80FFFFFF, regular, Paint.Align.LEFT, s);
        for (int i = 0; i < rec.size() && i < (two ? 4 : 7); i++) {
            fill.setColor(0xFFFF7A5C); c.drawRect(90 * s, (ly + 30 + i * 62) * s, 98 * s, (ly + 80 + i * 62) * s, fill);
            tp.setTypeface(regular); tp.setTextSize(32 * s); tp.setColor(0xFFFFFFFF); tp.setTextAlign(Paint.Align.LEFT);
            String l = android.text.TextUtils.ellipsize(rec.get(i), new android.text.TextPaint(tp), 900 * s, android.text.TextUtils.TruncateAt.END).toString();
            c.drawText(l, 120 * s, (ly + 68 + i * 62) * s, tp);
        }
        qr(c, server.url(), x0, y0, size);
        txt(c, server.url().replace("http://", "").replaceAll("/\\?t=.*", ""), x0 + size / 2f, y0 + size + 50 * s, 24, 0x90FFFFFF, regular, Paint.Align.CENTER, s);
        txt(c, T.t("OK ou Retour : fermer (la Jam Party reste ouverte)"), 90 * s, 1030 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s);
        postInvalidateDelayed(1000);
    }
}
