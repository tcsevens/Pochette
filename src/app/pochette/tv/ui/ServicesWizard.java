package app.pochette.tv.ui;

import android.graphics.Canvas;
import android.view.KeyEvent;

import app.pochette.tv.core.T;
import app.pochette.tv.party.ServiceSetupServer;
import app.pochette.tv.sonos.MusicServices;

import java.util.ArrayList;
import java.util.List;

/**
 * The music services, for Playlists and the Jam Party, set up by hand in hand: the owner ticks the ones they use, then each one that needs it
 * gets its own QR code, straight to its page. The phone never has to come back: the TV sees it, or the owner presses OK here.
 */
final class ServicesWizard {
    private final ServiceSetupServer server;
    private final MusicServices ms;
    private final ShareView v;
    private final boolean[] tick;
    private final List<MusicServices.Service> todo = new ArrayList<MusicServices.Service>();
    private int step;                    // 0 tick, 1 one service after the other, 2 done
    private int cur, at, sel;            // row under the cursor; service being connected; its button
    private long okAt;                   // when it was accepted
    private String note = "";

    ServicesWizard(ServiceSetupServer server, ShareView v) {
        this.server = server; this.v = v;
        ms = server.services();
        tick = new boolean[ms.toSetUp.length];
        for (int i = 0; i < tick.length; i++) tick[i] = ms.likely(ms.toSetUp[i]);
        if (server.edit()) { todo.add(ms.navidrome); at = -1; step = 1; next(); }
    }

    void stop() { server.stop(); }
    private MusicServices.Service now() { return todo.get(at); }

    /** False: the screen closes. */
    boolean key(int code) {
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        int n = ms.toSetUp.length;
        if (step == 0) {
            if (code == KeyEvent.KEYCODE_BACK) return false;
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) cur = Math.min(n, cur + 1);
            else if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_LEFT && cur == n) cur = Math.max(0, cur - 1);
            else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) cur = n;                 // the button is on the right
            else if (ok && cur < n) tick[cur] = !tick[cur];
            else if (ok) begin();
        } else if (step == 1) {
            if (code == KeyEvent.KEYCODE_BACK) { leave(); if (server.edit()) return false; step = 0; }
            else if (okAt > 0) { if (ok) next(); }
            else if (code == KeyEvent.KEYCODE_DPAD_RIGHT && now().byHand) sel = 1;
            else if (code == KeyEvent.KEYCODE_DPAD_LEFT) sel = 0;
            else if (ok && now().byHand && sel == 0) done();
            else if (ok) next();
        } else if (ok || code == KeyEvent.KEYCODE_BACK) return false;
        v.invalidate();
        return true;
    }

    private void begin() {
        todo.clear();
        for (int i = 0; i < tick.length; i++) {
            MusicServices.Service s = ms.toSetUp[i];
            if (!tick[i]) ms.set(s, false);
            else {
                if (ms.usable(s)) ms.set(s, true);
                if (ms.toConnect(s)) todo.add(s);
            }
        }
        at = -1;
        step = 1;
        next();
    }

    private void leave() { if (at >= 0 && at < todo.size()) ms.cancel(now()); server.current(null); }

    private void next() {
        leave();
        at++; sel = 0; okAt = 0; note = "";
        if (at >= todo.size()) { step = 2; return; }
        server.current(now());
    }

    /** « C'est fait »: these services are asked once only, too early would spoil the code. */
    private void done() {
        if (server.checking()) return;
        if (!ms.waiting(now())) { note = T.t("Scanne d'abord le QR code."); return; }
        note = "";
        server.check(now());
    }

    void draw(Canvas c, int W, int H, BrightPage p) {
        if (step == 1) {
            long t = System.nanoTime() / 1000000;
            if (okAt == 0 && server.connected(now())) okAt = t;
            else if (okAt > 0 && t - okAt > 2500) next();             // seen long enough: the next one
        }
        p.begin(c, W, H, BrightPage.VIOLET);
        if (step == 0) list(c, p);
        else if (step == 1) one(c, p);
        else end(c, p);
        v.postInvalidateDelayed(500);
    }

    private void list(Canvas c, BrightPage p) {
        float x = BrightPage.LEFT, rw = 800;
        p.head(c, T.t("TES SERVICES"), T.t("Coche ceux que tu utilises"), p.w - 210);
        for (int i = 0; i < ms.toSetUp.length; i++) {
            MusicServices.Service a = ms.toSetUp[i];
            float y = 272 + i * 92;
            boolean on = cur == i;
            if (on) p.box(c, x - 6, y - 6, rw + 12, 92, 30, BrightPage.YELLOW);
            p.box(c, x, y, rw, 80, 24, on ? BrightPage.WHITE : 0x26FFFFFF);
            p.logos.draw(c, a.slug, x + 48, y + 40, 29);
            p.text(c, a.name, x + 98, y + 52, 35, p.bold, on ? BrightPage.DARK : BrightPage.WHITE);
            if (tick[i]) {
                p.end(c, ms.toConnect(a) ? T.t("À connecter") : T.t("Prêt"), x + rw - 92, y + 50, 28, p.regular, on ? 0xB32A0845 : BrightPage.SOFT);
                p.disc(c, x + rw - 46, y + 40, 23, BrightPage.YELLOW);
                p.check(c, x + rw - 46, y + 40, 23, BrightPage.DARK);
            } else p.frame(c, x + rw - 68, y + 18, 44, 44, 22, on ? 0x882A0845 : 0x99FFFFFF, 3);
        }
        float rx = 1010, bw = p.w - 110 - rx;
        float y = p.block(c, T.t("Connecte tes services une seule fois. La télé te guide : un QR code à scanner pour chacun."), rx, 272, bw, 36, p.medium, BrightPage.WHITE) + 30;
        y = p.block(c, T.t("Tes playlists arrivent dans Playlists, et tes invités cherchent leurs chansons dans ces services pendant la Jam Party."), rx, y, bw, 30, p.regular, BrightPage.SOFT) + 24;
        y = p.block(c, T.t("Apple ne laisse pas Pochette lire tes playlists : ajoute-les à tes favoris Sonos pour les retrouver dans Playlists. La Jam Party marche normalement."), rx, y, bw, 30, p.regular, BrightPage.SOFT) + 24;
        y = p.block(c, T.t("Navidrome est pour ceux qui ont leur propre serveur de musique à la maison."), rx, y, bw, 30, p.regular, BrightPage.SOFT) + 24;
        if (ms.youtubeSeen()) p.block(c, T.t("YouTube Music n'est pas pris en charge."), rx, y, bw, 27, p.regular, 0xD0FFFFFF);
        p.button(c, p.w - 100, T.t("Continuer"), cur == ms.toSetUp.length);
        p.hint(c, T.t("▲ ▼ : choisir  ·  OK : cocher  ·  Retour : fermer"));
    }

    private void end(Canvas c, BrightPage p) {
        List<MusicServices.Service> on = new ArrayList<MusicServices.Service>();
        for (MusicServices.Service a : ms.all) if (ms.on(a)) on.add(a);
        float bw = p.w - 220, y = p.head(c, T.t("TES SERVICES"), on.isEmpty() ? T.t("Aucun service pour le moment") : T.t("C'est prêt !"), bw) + 20;
        if (!on.isEmpty()) {
            float gap = Math.min(210, bw / on.size());
            for (int i = 0; i < on.size(); i++) {
                float cx = BrightPage.LEFT + 80 + i * gap;
                p.logos.draw(c, on.get(i).slug, cx, y + 80, 76);
                p.disc(c, cx + 56, y + 134, 25, BrightPage.YELLOW);
                p.check(c, cx + 56, y + 134, 25, BrightPage.DARK);
                String n = p.cut(on.get(i).name, 27, p.medium, gap - 14);
                p.text(c, n, cx - p.width(n, 27, p.medium) / 2, y + 204, 27, p.medium, BrightPage.WHITE);
            }
            y += 256;
            y = p.block(c, T.t("Tes playlists t'attendent dans Playlists. Lances-en une, puis ouvre « Jam Party » dans la barre du bas pour tes invités."), BrightPage.LEFT, y, 1300, 38, p.medium, BrightPage.WHITE) + 30;
        }
        p.note(c, T.t("Tu peux changer tes services dans Réglages › Tes services."), y, bw);
        p.button(c, p.w - 100, T.t("Terminer"), true);
    }

    /** One service: its QR code, what to do on the phone, and how to go on. */
    private void one(Canvas c, BrightPage p) {
        final MusicServices.Service a = now();
        float bw = p.beside();
        p.logos.draw(c, a.slug, BrightPage.LEFT + 54, 186, 54);
        p.text(c, a.name, BrightPage.LEFT + 136, 214, 76, p.bold, BrightPage.WHITE);
        if (todo.size() > 1) for (int i = 0; i < todo.size(); i++) {             // where we are, as in the guide
            p.box(c, BrightPage.LEFT + i * 28 + (i > at ? 32 : 0), 92, i == at ? 46 : 14, 14, 7, i == at ? BrightPage.YELLOW : 0x66FFFFFF);
        }
        if (okAt > 0) {
            float y = p.block(c, T.t("C'est connecté"), BrightPage.LEFT - 3, 330, 900, 76, p.bold, BrightPage.WHITE);
            p.disc(c, p.w - 480, 500, 220, 0x33FFFFFF);
            p.disc(c, p.w - 480, 500, 170, BrightPage.YELLOW);
            p.check(c, p.w - 480, 500, 150, BrightPage.DARK);
            p.block(c, at + 1 < todo.size() ? T.t("On passe au suivant : ") + todo.get(at + 1).name : T.t("Tu peux ranger ton téléphone."), BrightPage.LEFT, y + 14, 900, 40, p.medium, BrightPage.WHITE);
            return;
        }
        float y = 300;
        y = p.step(c, 1, T.t("Scanne ce QR code avec ton téléphone."), y, bw);
        y = p.step(c, 2, a.local() ? T.t("Vérifie l'adresse de ton serveur, puis entre ton nom d'utilisateur et ton mot de passe.") : "tidal".equals(a.slug) ? T.t("Connecte-toi à ton compte. Un code peut t'arriver par e-mail. Puis accepte la connexion à Sonos.")
                : T.t("Connecte-toi à ton compte, puis accepte la connexion à Sonos."), y, bw);
        y = p.step(c, 3, a.byHand ? T.t("Quand c'est accepté, ne touche plus au téléphone : appuie sur OK ici, avec la télécommande.")
                : T.t("C'est tout : la télé le voit et continue toute seule."), y, bw) + 6;
        String code = ms.waiting(a) ? ms.code(a) : "";
        if (code.length() > 0 && code.length() < 13) y = p.block(c, T.t("Code, s'il est demandé : ") + code, BrightPage.LEFT + 80, y - 14, bw - 80, 29, p.regular, BrightPage.SOFT) + 22;
        boolean bad = ms.refused(a) || server.failed().length() > 0;
        String st = server.checking() ? T.t("Vérification…") : note.length() > 0 ? note
                : server.failed().length() > 0 ? T.t("Le service n'a pas répondu. Scanne de nouveau le QR code.")
                : ms.refused(a) ? T.t("Pas encore accepté. Scanne de nouveau le QR code et recommence.")
                : a.local() ? server.foundAt() == null ? T.t("Recherche de ton serveur…") : server.foundAt().length() > 0 ? T.t("Serveur trouvé : ") + server.foundAt() : ""
                : ms.waiting(a) ? T.t("En attente de ton accord…") : "";
        p.status(c, st, !server.checking() && (bad || note.length() > 0) ? 2 : 0, y, bw);
        p.qr(c, server.url(a));
        p.block(c, a.local() ? T.t("La télé garde l'adresse et une clé d'accès, jamais ton mot de passe. Les enceintes reçoivent cette clé pour lire la musique : un compte réservé à Pochette est le plus sûr.")
                : T.t("Pochette passe par l'accès que le service prévoit pour Sonos : il reçoit l'identifiant de ton système Sonos et le numéro de série d'une enceinte, et peut fermer cet accès un jour. L'autorisation reste sur cette télé."),
                BrightPage.LEFT, 826, bw, 22, p.regular, 0xC0FFFFFF);
        float right = p.w - 100;
        if (!server.edit()) right = p.button(c, right, T.t("Passer"), !a.byHand || sel == 1) - 26;
        if (a.byHand) p.button(c, right, T.t("C'est accepté"), sel == 0);
        p.hint(c, a.byHand ? T.t("◀ ▶ : choisir  ·  OK : valider  ·  Retour : ma liste") : server.edit() ? T.t("Retour : fermer") : T.t("OK : passer  ·  Retour : ma liste"));
    }
}
