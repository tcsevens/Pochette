package app.pochette.tv.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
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
    private static final int GOLD = 0xFFF2C66B, GREEN = 0xFF34D27B, RED = 0xFFFF7A5C, DIM = 0xB0FFFFFF, WHITE = 0xFFFFFFFF;
    private final ServiceSetupServer server;
    private final MusicServices ms;
    private final ShareView v;
    private final boolean[] tick;
    private final List<MusicServices.Service> todo = new ArrayList<MusicServices.Service>();
    private int step;                    // 0 tick, 1 one service after the other, 2 done
    private int cur, at, sel;            // row under the cursor; service being connected; its button
    private long okAt;                   // when it was accepted
    private String note = "";
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);

    ServicesWizard(ServiceSetupServer server, ShareView v) {
        this.server = server; this.v = v;
        ms = server.services();
        tick = new boolean[ms.toSetUp.length];
        for (int i = 0; i < tick.length; i++) tick[i] = ms.likely(ms.toSetUp[i]);
        line.setStyle(Paint.Style.STROKE);
        if (server.edit()) { todo.add(ms.navidrome); at = -1; step = 1; next(); }
        line.setStrokeCap(Paint.Cap.ROUND);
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
            else if (code == KeyEvent.KEYCODE_DPAD_UP) cur = Math.max(0, cur - 1);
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

    void draw(Canvas c, int w, int h, float s, Typeface bold, Typeface regular) {
        if (step == 1) {
            long t = System.nanoTime() / 1000000;
            if (okAt == 0 && server.connected(now())) okAt = t;
            else if (okAt > 0 && t - okAt > 2500) next();             // seen long enough: the next one
        }
        float x = 90 * s;
        if (step == 0) {
            v.txt(c, T.t("Tes services de contenus"), x, 150 * s, 72, WHITE, bold, Paint.Align.LEFT, s);
            v.txt(c, T.t("Coche ceux que tu utilises dans ton app Sonos"), x, 225 * s, 36, GOLD, regular, Paint.Align.LEFT, s);
            for (int i = 0; i < ms.toSetUp.length; i++) {
                MusicServices.Service a = ms.toSetUp[i];
                float y = (280 + i * 75) * s;
                RectF r = new RectF(x, y, x + 800 * s, y + 65 * s);
                fill.setColor(cur == i ? 0x33FFFFFF : 0x14FFFFFF);
                c.drawRoundRect(r, 14 * s, 14 * s, fill);
                if (cur == i) { line.setColor(GOLD); line.setStrokeWidth(3 * s); c.drawRoundRect(r, 14 * s, 14 * s, line); }
                RectF b = new RectF(x + 22 * s, y + 14 * s, x + 58 * s, y + 50 * s);
                if (tick[i]) {
                    fill.setColor(GREEN); c.drawRoundRect(b, 8 * s, 8 * s, fill);
                    line.setColor(0xFF16102E); line.setStrokeWidth(5 * s);
                    c.drawLine(b.left + 8 * s, b.top + 19 * s, b.left + 15 * s, b.top + 26 * s, line);
                    c.drawLine(b.left + 15 * s, b.top + 26 * s, b.left + 28 * s, b.top + 11 * s, line);
                } else { line.setColor(DIM); line.setStrokeWidth(3 * s); c.drawRoundRect(b, 8 * s, 8 * s, line); }
                v.txt(c, a.name, x + 86 * s, y + 44 * s, 34, WHITE, bold, Paint.Align.LEFT, s);
                if (tick[i]) v.txt(c, ms.toConnect(a) ? T.t("À connecter") : T.t("Prêt"), x + 776 * s, y + 43 * s, 28, ms.toConnect(a) ? DIM : GREEN, regular, Paint.Align.RIGHT, s);
            }
            button(c, T.t("Continuer"), x, 835 * s, cur == ms.toSetUp.length, s, bold);
            float rx = 1010 * s, rw = w - 90 * s - rx;
            float y = v.wrap(c, T.t("Connecte tes services une seule fois. La télé te guide : un QR code à scanner pour chacun."), rx, 310 * s, 32, WHITE, regular, rw, s) + 24 * s;
            y = v.wrap(c, T.t("Tes playlists arrivent dans Playlists, et tes invités cherchent leurs chansons dans ces services pendant la Jam Party."), rx, y, 32, WHITE, regular, rw, s) + 24 * s;
            y = v.wrap(c, T.t("Apple ne laisse pas Pochette lire tes playlists : ajoute-les à tes favoris Sonos pour les retrouver dans Playlists. La Jam Party marche normalement."), rx, y, 32, WHITE, regular, rw, s) + 24 * s;
            y = v.wrap(c, T.t("Navidrome est pour ceux qui ont leur propre serveur de musique à la maison."), rx, y, 32, WHITE, regular, rw, s) + 24 * s;
            if (ms.youtubeSeen()) v.wrap(c, T.t("YouTube Music n'est pas pris en charge."), rx, y, 28, DIM, regular, rw, s);
            hint(c, T.t("▲ ▼ : choisir  ·  OK : cocher  ·  Retour : fermer"), s, regular);
        } else if (step == 1) one(c, w, s, bold, regular);
        else {
            StringBuilder on = new StringBuilder();
            for (MusicServices.Service a : ms.all) if (ms.on(a)) on.append(on.length() == 0 ? "" : ", ").append(a.name);
            boolean any = on.length() > 0;
            v.txt(c, any ? T.t("C'est prêt !") : T.t("Aucun service pour le moment"), x, 200 * s, 72, WHITE, bold, Paint.Align.LEFT, s);
            float y = 320 * s, mw = w - 180 * s;
            if (any) {
                y = v.wrap(c, T.t("Tes invités peuvent chercher dans : ") + on, x, y, 40, GREEN, regular, mw, s) + 30 * s;
                y = v.wrap(c, T.t("Tes playlists t'attendent dans Playlists. Lances-en une, puis ouvre « Jam Party » dans la barre du bas pour tes invités."), x, y, 36, WHITE, regular, mw, s) + 30 * s;
            }
            y = v.wrap(c, T.t("Tu peux changer tes services dans Réglages › Tes services de contenus."), x, y, 30, DIM, regular, mw, s) + 30 * s;
            button(c, T.t("Terminer"), x, y, true, s, bold);
        }
        v.postInvalidateDelayed(500);
    }

    /** One service: its QR code, what to do on the phone, and how to go on. */
    private void one(Canvas c, int w, float s, Typeface bold, Typeface regular) {
        final MusicServices.Service a = now();
        float x = 90 * s, size = 620 * s, x0 = w - 90 * s - size, y0 = 230 * s, mw = x0 - x - 70 * s;
                v.txt(c, a.name, x, 150 * s, 72, WHITE, bold, Paint.Align.LEFT, s);
        if (todo.size() > 1) v.txt(c, (at + 1) + " / " + todo.size(), w - 90 * s, 150 * s, 40, DIM, regular, Paint.Align.RIGHT, s);
        if (okAt > 0) {
            v.txt(c, "✓  " + T.t("C'est connecté"), x, 330 * s, 56, GREEN, bold, Paint.Align.LEFT, s);
            v.wrap(c, at + 1 < todo.size() ? T.t("On passe au suivant : ") + todo.get(at + 1).name : T.t("Tu peux ranger ton téléphone."), x, 410 * s, 36, WHITE, regular, w - 180 * s, s);
            return;
        }
        float y = 270 * s;
        y = item(c, 1, T.t("Scanne ce QR code avec ton téléphone."), x, y, mw, s, bold, regular);
        y = item(c, 2, a.local() ? T.t("Vérifie l'adresse de ton serveur, puis entre ton nom d'utilisateur et ton mot de passe.") : "tidal".equals(a.slug) ? T.t("Connecte-toi à ton compte. Un code peut t'arriver par e-mail. Puis accepte la connexion à Sonos.")
                : T.t("Connecte-toi à ton compte, puis accepte la connexion à Sonos."), x, y, mw, s, bold, regular);
        y = item(c, 3, a.byHand ? T.t("Quand c'est accepté, ne touche plus au téléphone : appuie sur OK ici, avec la télécommande.")
                : T.t("C'est tout : la télé le voit et continue toute seule."), x, y, mw, s, bold, regular);
        String code = ms.waiting(a) ? ms.code(a) : "";
        if (code.length() > 0 && code.length() < 13) { v.txt(c, T.t("Code, s'il est demandé : ") + code, x + 70 * s, y, 28, DIM, regular, Paint.Align.LEFT, s); y += 48 * s; }
        boolean bad = ms.refused(a) || server.failed().length() > 0;
        String st = server.checking() ? T.t("Vérification…") : note.length() > 0 ? note
                : server.failed().length() > 0 ? T.t("Le service n'a pas répondu. Scanne de nouveau le QR code.")
                : ms.refused(a) ? T.t("Pas encore accepté. Scanne de nouveau le QR code et recommence.")
                : a.local() ? server.foundAt() == null ? T.t("Recherche de ton serveur…") : server.foundAt().length() > 0 ? T.t("Serveur trouvé : ") + server.foundAt() : ""
                : ms.waiting(a) ? T.t("En attente de ton accord…") : "";
        v.wrap(c, st, x, y + 14 * s, 30, bad || note.length() > 0 ? RED : GOLD, regular, mw, s);
        float bx = x;
        if (a.byHand) bx = button(c, T.t("C'est accepté"), bx, 770 * s, sel == 0, s, bold) + 30 * s;
        if (!server.edit()) button(c, T.t("Passer"), bx, 770 * s, !a.byHand || sel == 1, s, bold);
        v.qr(c, server.url(a), x0, y0, size);
        v.txt(c, server.url(a).replace("http://", ""), x0 + size / 2f, y0 + size + 46 * s, 22, 0x90FFFFFF, regular, Paint.Align.CENTER, s);
        v.wrap(c, a.local() ? T.t("La télé garde l'adresse et une clé d'accès, jamais ton mot de passe. Les enceintes reçoivent cette clé pour lire la musique : un compte réservé à Pochette est le plus sûr.")
                : T.t("Pochette passe par l'accès que le service prévoit pour Sonos : il reçoit l'identifiant de ton système Sonos et le numéro de série d'une enceinte, et peut fermer cet accès un jour. L'autorisation reste sur cette télé."),
                x, 910 * s, 21, 0x90FFFFFF, regular, mw, s);
        hint(c, a.byHand ? T.t("◀ ▶ : choisir  ·  OK : valider  ·  Retour : ma liste") : server.edit() ? T.t("Retour : fermer") : T.t("OK : passer  ·  Retour : ma liste"), s, regular);
    }

    private float item(Canvas c, int n, String t, float x, float y, float mw, float s, Typeface bold, Typeface regular) {
        fill.setColor(GOLD);
        c.drawCircle(x + 24 * s, y - 12 * s, 24 * s, fill);
        v.txt(c, String.valueOf(n), x + 24 * s, y - 1 * s, 30, 0xFF16102E, bold, Paint.Align.CENTER, s);
        return v.wrap(c, t, x + 70 * s, y, 34, WHITE, regular, mw - 70 * s, s) + 22 * s;
    }

    /** Returns the right edge. */
    private float button(Canvas c, String t, float x, float y, boolean on, float s, Typeface bold) {
        Paint m = new Paint(Paint.ANTI_ALIAS_FLAG);
        m.setTypeface(bold); m.setTextSize(32 * s);
        float bw = m.measureText(t) + 80 * s;
        fill.setColor(on ? GOLD : 0x22FFFFFF);
        c.drawRoundRect(new RectF(x, y, x + bw, y + 76 * s), 38 * s, 38 * s, fill);
        v.txt(c, t, x + bw / 2f, y + 50 * s, 32, on ? 0xFF16102E : WHITE, bold, Paint.Align.CENTER, s);
        return x + bw;
    }

    private void hint(Canvas c, String t, float s, Typeface regular) { v.txt(c, t, 90 * s, 1045 * s, 26, 0x90FFFFFF, regular, Paint.Align.LEFT, s); }
}
