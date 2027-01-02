package app.pochette.tv.ui;

import app.pochette.tv.core.T;
import app.pochette.tv.party.BgSetupServer;
import app.pochette.tv.party.WifiSetupServer;

import android.content.Context;
import android.graphics.Canvas;
import android.view.KeyEvent;
import android.view.View;

import java.util.List;

/**
 * The screens where a phone helps the television, each with a QR code: guest Wi-Fi, music services, backgrounds, backup,
 * themes of The Infiltrators, birthday and journal.
 */
public final class ShareView extends View {
    private final BrightPage page;
    private WifiSetupServer setup;
    private BgSetupServer bgSrv;
    private boolean logMode, backupMode;

    public ShareView(Context c) {
        super(c);
        page = new BrightPage(c);
        setFocusable(false);
        setSoundEffectsEnabled(false);
        setVisibility(GONE);
    }

    public boolean active() { return getVisibility() == VISIBLE; }
    /** The screen with the address where the phone enters the Wi-Fi name and password. */
    public void openSetup(WifiSetupServer w) { setup = w; setVisibility(VISIBLE); invalidate(); }
    /** The screen with the address where the phone sends custom background videos. */
    public void openBg(BgSetupServer b, boolean log) { logMode = log; backupMode = false; bgSrv = b; setup = null; setVisibility(VISIBLE); invalidate(); }
    /** The screen with the address of the page where a backup is downloaded or restored from a phone. */
    private app.pochette.tv.party.ThemeServer themeSrv;
    /** The screen with the address of the page where themes of The Infiltrators are imported and exported. */
    public void openThemes(app.pochette.tv.party.ThemeServer t) { themeSrv = t; logMode = false; backupMode = false; bgSrv = null; setup = null; setVisibility(VISIBLE); invalidate(); }
    private app.pochette.tv.party.BirthdayFormServer bday;

    /** The screen with the address of the page where the birthday of an ambiance is typed. */
    public void openBirthday(app.pochette.tv.party.BirthdayFormServer b) { bday = b; themeSrv = null; logMode = false; backupMode = false; bgSrv = null; setup = null; setVisibility(VISIBLE); invalidate(); }
    private ServicesWizard svc;

    /** The music services of the Jam Party, one after the other. */
    public void openServices(app.pochette.tv.party.ServiceSetupServer v) { svc = new ServicesWizard(v, this); bday = null; themeSrv = null; logMode = false; backupMode = false; bgSrv = null; setup = null; setVisibility(VISIBLE); invalidate(); }
    public void openBackup(BgSetupServer b) { logMode = false; backupMode = true; bgSrv = b; setup = null; setVisibility(VISIBLE); invalidate(); }
    private Runnable closed;
    /** Called once, when this screen closes (the guide goes on). */
    public void whenClosed(Runnable r) { closed = r; }
    public void close() {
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
        else if (ok) close();
    }

    @Override protected void onDraw(Canvas c) {
        c.save();
        if (svc != null) svc.draw(c, getWidth(), getHeight(), page);
        else if (themeSrv != null) themes(c);
        else if (bgSrv != null && logMode) journal(c);
        else if (bgSrv != null && backupMode) backup(c);
        else if (bgSrv != null) backgrounds(c);
        else if (bday != null) birthday(c);
        else if (setup != null) wifi(c);
        c.restore();
        if (svc == null) postInvalidateDelayed(1000);
    }

    /** Colour, title and the first step, the same everywhere; returns where the next one goes. */
    private float top(Canvas c, int[] colours, String tag, String title, String url) {
        page.begin(c, getWidth(), getHeight(), colours);
        page.qr(c, url);
        page.button(c, page.w - 100, T.t("Fermer"), true);
        page.hint(c, T.t("Retour : fermer"));
        return page.head(c, tag, title, page.beside()) + 14;
    }

    private void wifi(Canvas c) {
        float bw = page.beside(), y = top(c, BrightPage.PINK, T.t("Jam Party"), T.t("Le Wi-Fi des invités"), setup.url());
        y = page.step(c, 1, T.t("Scanne ce QR code avec ton téléphone."), y, bw);
        y = page.step(c, 2, T.t("Tape le nom et le mot de passe du réseau invités sur la page qui s'ouvre."), y, bw);
        y = page.step(c, 3, T.t("Tes invités scannent ensuite un QR code sur la télé, et ils sont connectés."), y, bw) + 6;
        if (setup.saved()) y = page.status(c, T.t("Enregistré. Le QR code Wi-Fi sera proposé à tes invités."), 1, y, bw);
        y = page.note(c, T.t("Leur téléphone doit être sur le même Wi-Fi que la télé pour jouer ou ajouter une chanson."), y, bw);
        page.note(c, T.t("Le nom et le mot de passe restent sur cette télé."), y, bw);
    }

    private void themes(Canvas c) {
        float bw = page.beside(), y = top(c, BrightPage.RED, "The Infiltrators", T.t("Mes thèmes"), themeSrv.url());
        y = page.step(c, 1, T.t("Scanne ce QR code avec ton téléphone."), y, bw);
        y = page.step(c, 2, T.t("Crée, modifie, importe ou exporte tes thèmes."), y, bw) + 6;
        if (themeSrv.last().length() > 0) y = page.status(c, T.t("Reçu : « ") + themeSrv.last() + T.t(" » est dans le dossier The Infiltrators."), 1, y, bw);
        else if (themeSrv.error().length() > 0) y = page.status(c, themeSrv.error(), 2, y, bw);
        y = page.block(c, T.t("Sur un ordinateur, tape cette adresse :"), BrightPage.LEFT, y, bw, 30, page.regular, BrightPage.SOFT) + 4;
        y = page.block(c, themeSrv.url().replace("http://", ""), BrightPage.LEFT, y, bw, 56, page.bold, BrightPage.YELLOW) + 18;
        page.note(c, T.t("Même Wi-Fi que la télé.") + " " + T.t("Les thèmes restent sur cette télé."), y, bw);
    }

    private void backgrounds(Canvas c) {
        float bw = page.beside(), y = top(c, BrightPage.TEAL, T.t("Affichage"), T.t("Mes fonds d'écran"), bgSrv.url());
        y = page.step(c, 1, T.t("Scanne ce QR code avec ton téléphone."), y, bw);
        y = page.step(c, 2, T.t("Choisis une vidéo MP4 sur la page qui s'ouvre."), y, bw) + 6;
        if (bgSrv.received() > 0) y = page.status(c, T.t("Reçu : le fond est dans la liste des écrans."), 1, y, bw);
        if (bgSrv.error().length() > 0) y = page.status(c, bgSrv.error(), 2, y, bw);
        page.note(c, T.t("La vidéo reste sur cette télé."), y, bw);
    }

    private void birthday(Canvas c) {
        float bw = page.beside(), y = top(c, BrightPage.ORANGE, T.t("Ambiances"), T.t("Anniversaire"), bday.url());
        y = page.step(c, 1, T.t("Scanne ce QR code avec ton téléphone."), y, bw);
        y = page.step(c, 2, T.t("Tape le prénom, et l'âge si tu veux, sur la page qui s'ouvre."), y, bw);
        y = page.step(c, 3, T.t("Quand l'ambiance sera lancée, la télé fêtera cette personne."), y, bw) + 6;
        if (bday.saved()) page.status(c, T.t("Enregistré") + " : " + bday.savedText(), 1, y, bw);
    }

    private void backup(Canvas c) {
        float bw = page.beside(), y = top(c, BrightPage.BLUE, T.t("Réglages"), T.t("Sauvegarde et restauration"), bgSrv.url() + "/backup");
        y = page.step(c, 1, T.t("Scanne ce QR code avec ton téléphone ou ton ordinateur"), y, bw);
        y = page.step(c, 2, T.t("Télécharge tes ambiances et réglages, ou restaure un fichier."), y, bw) + 6;
        if (bgSrv.restored() > 0) y = page.status(c, T.t("Restauré : appuie sur OK pour recharger l'écran."), 1, y, bw);
        y = page.note(c, T.t("Ni mots de passe, ni services de musique, ni tes vidéos."), y, bw);
        if (app.pochette.tv.party.ThemeStore.hasOwn())              // own Infiltrators themes are files of their own
            page.note(c, T.t("Tes thèmes The Infiltrators ne sont pas inclus :") + " " + T.t("exporte-les depuis The Infiltrators › Créer un thème."), y, bw);
    }

    private void journal(Canvas c) {
        float bw = page.beside(), y = top(c, BrightPage.BLUE, T.t("Réglages"), T.t("Journal"), bgSrv.url() + "/report");
        y = page.block(c, T.t("Scanne le QR code pour lire tout le journal sur ton téléphone."), BrightPage.LEFT, y - 10, bw, 32, page.regular, BrightPage.SOFT) + 24;
        List<String> lg = app.pochette.tv.core.Journal.tail(14);
        page.box(c, BrightPage.LEFT, y, bw, 920 - y, 26, 0x59000000);
        if (lg.isEmpty()) page.text(c, T.t("Rien à signaler."), BrightPage.LEFT + 30, y + 54, 28, page.regular, BrightPage.SOFT);
        for (int i = 0; i < lg.size() && y + 48 + i * 38 < 905; i++)
            page.text(c, page.cut(lg.get(i), 21, page.regular, bw - 60), BrightPage.LEFT + 30, y + 48 + i * 38, 21, page.regular, BrightPage.SOFT);
    }
}
