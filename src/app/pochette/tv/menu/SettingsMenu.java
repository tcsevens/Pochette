package app.pochette.tv.menu;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.CustomBg;
import app.pochette.tv.core.Prefs;
import app.pochette.tv.core.Weather;
import app.pochette.tv.core.T;
import app.pochette.tv.sonos.SonosClient;
import app.pochette.tv.party.BgSetupServer;
import app.pochette.tv.party.WifiSetupServer;
import app.pochette.tv.ui.MenuOverlay;
import app.pochette.tv.ui.ShareView;
import app.pochette.tv.ui.GuideView;
import app.pochette.tv.ui.NowPlayingView;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.provider.Settings;
import android.text.InputType;
import android.widget.EditText;

import java.util.ArrayList;
import java.util.List;

/** The Display, Settings and About sections of the menu. */
public final class SettingsMenu {
    private static final int DIALOG_THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;
    private static final String[] LYR_OFF_NAMES = {"Plus tôt", "Un peu plus tôt", "Normal", "Un peu plus tard", "Plus tard"};
    private static final int[] LYR_OFF_MS = {-800, -400, 0, 400, 800};

    private final MenuEnv env;
    private final Activity activity;
    private final Prefs prefs;
    private final NowPlayingView view;
    private final MenuOverlay menu;
    /** Settings page shown: 0 main, 2 advanced, 3 music services of the shared queue. */
    private int setSub;
    private final ShareView shareView;
    private final GuideView guideView;
    private WifiSetupServer wifiServer;
    private BgSetupServer bgServer;

    public SettingsMenu(MenuEnv env, ShareView shareView, GuideView guideView) {
        this.guideView = guideView;
        this.shareView = shareView;
        this.env = env;
        activity = env.activity();
        prefs = env.prefs();
        view = env.view();
        menu = env.menu();
    }

    /** The Settings section opens on its main page. */
    public void open() { setSub = 0; }

    /** Back inside Settings: sub-page to main page. False when already on the main page. */
    public boolean back() {
        if (setSub == 0) return false;
        setSub = 0;
        return true;
    }

    /** Stops the page servers; used when the app stops. */
    public void shutdown() {
        if (wifiServer != null) wifiServer.stop();
    }

    /** Style names in picker order (raw French keys, translated when drawn). */
    private String[] styleNames() {
        int[] ids = view.visibleModes();
        String[] n = new String[ids.length];
        for (int i = 0; i < ids.length; i++) n[i] = NowPlayingView.MODE_NAMES[ids[i]];
        return n;
    }

    public List<MenuOverlay.Row> rows(int section) {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        switch (section) {
            case MenuOverlay.SEC_DISPLAY:
                out.add(MenuOverlay.Row.head(T.t("Musique")));
                out.add(MenuOverlay.Row.cards("style", T.t("Style"), styleNames(), view.modePosition()));
                out.add(MenuOverlay.Row.chips("vinyl", T.t("Couleur du vinyle"), NowPlayingView.VINYL_NAMES, prefs.vinylStyle()));
                out.add(MenuOverlay.Row.head(T.t("Paroles")));
                out.add(MenuOverlay.Row.chips("lyrics", T.t("Paroles"), NowPlayingView.LYRICS_NAMES, prefs.lyricsMode()));
                if (prefs.lyricsMode() == 0) out.add(MenuOverlay.Row.chips("kcolor", T.t("Couleur du karaoké"), NowPlayingView.KARAOKE_COLOR_NAMES, prefs.karaokeColor()));
                out.add(MenuOverlay.Row.chips("nolyrics", T.t("Quand il n'y a pas de paroles"), NowPlayingView.NO_LYRICS_NAMES, prefs.noLyricsStyle()));
                out.add(MenuOverlay.Row.chips("lyroff", T.t("Décalage des paroles"), LYR_OFF_NAMES, lyrOffIndex()));
                out.add(MenuOverlay.Row.head(T.t("Écran")));
                out.add(MenuOverlay.Row.chips("theme", T.t("Fond d'écran"), Ambiance.shownNames(), Ambiance.toIndex(view.getTheme())));
                out.add(MenuOverlay.Row.toggle("clock", T.t("Horloge dans le coin"), prefs.showClock()));
                out.add(MenuOverlay.Row.toggle("wxcard", T.t("Afficher la météo"), prefs.weatherCard()));
                if (prefs.wifiSsid().length() > 0)
                    out.add(MenuOverlay.Row.chips("wifishow", T.t("QR du Wi-Fi invité"), new String[]{T.t("Masqué"), T.t("Dans le menu")}, prefs.wifiShow()));
                else out.add(MenuOverlay.Row.text(T.t("QR du Wi-Fi invité : configure d'abord le Wi-Fi des invités (Réglages)."))); 
                if (env.queueReady()) {                                     // the shared queue needs a music service
                    out.add(MenuOverlay.Row.toggle("qbtn", T.t("Jam Party dans la barre du bas"), prefs.queueButton()));
                    out.add(MenuOverlay.Row.chips("qpos", T.t("QR de la Jam Party à l'écran"), new String[]{T.t("Masqué"), T.t("En haut à droite"), T.t("En bas à droite")}, prefs.queuePos()));
                }
                out.add(MenuOverlay.Row.chips("upnext", T.t("Titres à suivre"), new String[]{T.t("Masqués"), T.t("1 titre"), T.t("2 titres"), T.t("3 titres")}, prefs.upNextMax()));
                out.add(MenuOverlay.Row.text(T.t("*Pochette* n'a pas toujours accès à toute la liste de lecture : il suivra ton choix autant que possible.")));
                out.add(MenuOverlay.Row.chips("strip", T.t("Menu du contrôleur"), new String[]{T.t("Toujours visible"), T.t("S'efface après 10 s")}, prefs.stripSec() == 0 ? 0 : 1));
                out.add(MenuOverlay.Row.slider("stripT", T.t("Transparence du menu du contrôleur"), prefs.stripTransparency(), 10));
                out.add(MenuOverlay.Row.slider("opacity", T.t("Transparence du menu"), prefs.menuTransparency(), 10));
                out.add(MenuOverlay.Row.slider("dim", T.t("Assombrir l'écran"), prefs.dim(), 10));
                out.add(MenuOverlay.Row.toggle("burnin", T.t("Protection anti-rémanence (écrans OLED)"), prefs.burnIn()));
                break;
            case MenuOverlay.SEC_SETTINGS: {
                if (setSub == 3) {
                    serviceRows(out);
                    break;
                }
                if (setSub == 2) {
                    out.add(MenuOverlay.Row.head(T.t("Avancé")));
                    out.add(MenuOverlay.Row.action("sounds", soundsName() + (systemSoundsOn() ? "  ⚠" : "  ✓")));
                    String ip2 = prefs.manualIp().length() > 0 ? prefs.manualIp() : "auto";
                    out.add(MenuOverlay.Row.action("ip", T.t("Adresse IP de l'enceinte : ") + ip2));
                    out.add(MenuOverlay.Row.head(T.t("Invités")));
                    out.add(MenuOverlay.Row.toggle("qkeep", T.t("Jam Party toujours active (lien permanent)"), prefs.queueKeep()));
                    out.add(MenuOverlay.Row.action("qrenew", T.t("Renouveler le lien d'invitation")));
                    out.add(MenuOverlay.Row.head(T.t("Mes fonds d'écran")));
                    out.add(MenuOverlay.Row.action("bgadd", T.t("Ajouter une vidéo depuis le téléphone…")));
                    for (int i = 0; i < CustomBg.SLOTS; i++)
                        if (CustomBg.has(i)) out.add(MenuOverlay.Row.action("bgdel:" + i, T.t("Supprimer") + " « " + T.t(Ambiance.name(CustomBg.themeOf(i))) + " »"));
                    out.add(MenuOverlay.Row.head(T.t("Dépannage")));
                    out.add(MenuOverlay.Row.toggle("bots", T.t("Joueurs fictifs dans The Infiltrators (pour tester)"), prefs.bots()));
                    out.add(MenuOverlay.Row.action("logview", T.t("Journal et signaler un bug…")));
                    out.add(MenuOverlay.Row.action("logclear", T.t("Effacer le journal")));
                    break;
                }
                out.add(MenuOverlay.Row.head(T.t("Enceintes")));
                out.add(MenuOverlay.Row.action("rescan", T.t("Relancer la recherche des enceintes")));
                out.add(MenuOverlay.Row.action("upnpcheck", T.t("Vérifier l'accès aux enceintes")));
                if (upnpChecked == 1) out.add(MenuOverlay.Row.status(T.t("✓ Accès complet : toutes les fonctions sont disponibles"), 1));
                else if (upnpChecked == 3) out.add(MenuOverlay.Row.status(T.t("Les enceintes ne répondent pas : réessaie dans un instant."), 2));
                out.add(MenuOverlay.Row.head(T.t("Lancement")));
                out.add(MenuOverlay.Row.toggle("resume", T.t("Relancer la dernière musique à l'ouverture"), prefs.resumeOnOpen()));
                out.add(MenuOverlay.Row.head(T.t("Interface")));
                out.add(MenuOverlay.Row.chips("lang", T.t("Langue"), new String[]{T.t("Automatique"), "Français", "English", "Español"}, prefs.lang()));
                out.add(MenuOverlay.Row.toggle("newyear", T.t("Décompte du Nouvel An (31 décembre)"), prefs.newYear()));
                out.add(MenuOverlay.Row.action("histclear", T.t("Effacer l'historique")));
                out.add(MenuOverlay.Row.head(T.t("Mode télécommande")));
                out.add(MenuOverlay.Row.text(T.t("Maintiens OK 3 secondes sur l'écran de la musique pour l'activer ou le désactiver : ◀ ▶ changent de titre, ▲ ▼ règlent le volume des pièces qui diffusent la musique.")));
                out.add(MenuOverlay.Row.toggle("remauto", T.t("L'activer 30 s après le lancement d'une musique"), prefs.remoteAuto()));
                out.add(MenuOverlay.Row.toggle("rembadge", T.t("Afficher l'icône du mode à l'écran"), prefs.remoteBadge()));
                out.add(MenuOverlay.Row.head(T.t("Musique")));
                out.add(MenuOverlay.Row.action("sub3", T.t("Tes services de contenus…")));
                out.add(MenuOverlay.Row.head(T.t("Invités")));
                out.add(MenuOverlay.Row.action("wifi", T.t("Wi-Fi des invités : ") + (prefs.wifiSsid().length() > 0 ? prefs.wifiSsid() : T.t("non configuré"))));
                if (prefs.wifiSsid().length() > 0) {
                    out.add(MenuOverlay.Row.toggle("wifioffer", T.t("Proposer le QR Wi-Fi aux invités"), prefs.wifiOffer()));
                    out.add(MenuOverlay.Row.action("wififorget", T.t("Oublier le Wi-Fi des invités")));
                }
                out.add(MenuOverlay.Row.head(T.t("Plus")));
                out.add(MenuOverlay.Row.action("guide", T.t("Guide…")));
                out.add(MenuOverlay.Row.action("backup", T.t("Sauvegarde et restauration…")));
                out.add(MenuOverlay.Row.action("sub2", T.t("Avancé…")));
                break;
            }
            case MenuOverlay.SEC_HELP:
                if (setSub == 11) {                                         // Vie privée
                    out.add(MenuOverlay.Row.head(T.t("Vie privée")));
                    out.add(MenuOverlay.Row.text(T.t("Vie privée : Pochette parle à tes enceintes sur ton réseau local, sans compte ni cloud. Seules les paroles (lrclib.net) et les résumés (Wikipédia, CC BY-SA) sont cherchés en ligne, et tes services de contenus. Le mode météo, si tu l'actives, interroge Open-Meteo.")));
                    out.add(MenuOverlay.Row.text(T.t("Politique de confidentialité : https://github.com/tcsevens/Pochette/blob/main/PRIVACY.md")));
                    break;
                }
                if (setSub == 12) {                                         // Crédits et licences
                    out.add(MenuOverlay.Row.head(T.t("Projet indépendant, sans affiliation")));
                    out.add(MenuOverlay.Row.text(T.t("Pochette est un projet indépendant. Ni Sonos, ni Spotify, ni Apple, ni Deezer, ni Amazon, ni TIDAL, ni Qobuz, ni Navidrome, ni Google ne l'ont créée, approuvée, parrainée ou recommandée, et elle n'est affiliée à aucun d'eux.")));
                    out.add(MenuOverlay.Row.text(T.t("Sonos, Sonos Radio, Spotify, Apple Music, Deezer, Amazon Music, Fire TV, TIDAL, Qobuz, Navidrome, YouTube Music et Android TV, ainsi que leurs logos, sont des marques de leurs propriétaires. Ils servent seulement à dire avec quoi Pochette fonctionne ou non.")));
                    out.add(MenuOverlay.Row.head(T.t("Crédits et licences")));
                    out.add(MenuOverlay.Row.text(T.t("Vidéos d'ambiance sur Pixabay, merci à leurs auteurs : Monk_Vadim, JusticeTran, LofiPlace, Joe_hackney, victorsteep, BackgroundsCHAIR, doktorkleinmusic, Girl_From_Nowhere, tramp963, Mohamed_hassan, dlabiebrzy et Pauline_17.")));
                    out.add(MenuOverlay.Row.text("Weather data by Open-Meteo.com (CC BY 4.0) : https://open-meteo.com/"));
                    out.add(MenuOverlay.Row.text(T.t("Questions du quiz « Pop & geek » : Open Trivia DB (opentdb.com), licence CC BY-SA 4.0, sélectionnées et traduites.")));
                    out.add(MenuOverlay.Row.text(T.t("Jeu The Infiltrators : mécanique de Secret Hitler (Mike Boxleiter, Tommy Maranges, Max Temkin, Mac Schubert), licence CC BY-NC-SA 4.0, règles réécrites et thèmes originaux. Polices Playfair Display (OFL), Special Elite et Mountains of Christmas (Apache 2.0).")));
                    break;
                }
                out.add(MenuOverlay.Row.text("Pochette " + versionName() + " · " + T.t("Ton Sonos sur grand écran. Gratuite, libre, sans pub.")));
                out.add(MenuOverlay.Row.qr("https://github.com/tcsevens/Pochette", T.t("Envie d'aider Pochette ?"),
                        T.t("Une étoile sur GitHub, une idée ou un bug à signaler : tout aide. Scanne le code avec ton téléphone."), "github.com/tcsevens/Pochette"));
                out.add(MenuOverlay.Row.action("about11", T.t("Vie privée")));
                out.add(MenuOverlay.Row.action("about12", T.t("Crédits et licences")));
                out.add(MenuOverlay.Row.text(T.t("Non affiliée à Sonos ni aux services de musique · Développé avec l'assistance de Claude (Anthropic).")));
                break;
        }
        return out;
    }

    /** Option of a row changed. */
    public void choice(int section, MenuOverlay.Row row, int index) {
        String id = row.id;
        if ("style".equals(id)) { int[] ids = view.visibleModes(); int m = ids[Math.max(0, Math.min(ids.length - 1, index))]; view.setMode(m); prefs.mode(m); }
        else if ("ktdur".equals(id)) { prefs.timerIdx(index); }
        else if ("stripT".equals(id)) { prefs.stripTransparency(index); menu.setStripTransparency(index); }
        else if ("vinyl".equals(id)) { prefs.vinylStyle(index); view.setVinylStyle(index); }
        else if ("dim".equals(id)) { prefs.dim(index); env.setDim(index); }
        else if ("lyrics".equals(id)) { prefs.lyricsMode(index); view.setLyricsMode(index); menu.refresh(); }
        else if ("kcolor".equals(id)) { prefs.karaokeColor(index); view.setKaraokeColor(index); }
        else if ("nolyrics".equals(id)) { prefs.noLyricsStyle(index); view.setNoLyricsStyle(index); }
        else if ("theme".equals(id)) {
            index = Ambiance.fromIndex(index);
            String name = index == 0 ? "" : (index == prefs.theme() ? prefs.themeName() : "");
            prefs.theme(index, name);
            view.setTheme(index, name);
        }
        else if ("lang".equals(id)) { prefs.lang(index); T.set(index); activity.recreate(); }
        else if ("upnext".equals(id)) { prefs.upNextMax(index); }
        else if ("qpos".equals(id)) { prefs.queuePos(index); env.queueQrChanged(); }
        else if ("wifishow".equals(id)) { prefs.wifiShow(index); }
        else if ("strip".equals(id)) { int v = index == 0 ? 0 : 10; prefs.stripSec(v); menu.setAutoHide(v); }
        else if ("opacity".equals(id)) { prefs.menuTransparency(index); menu.setTransparency(index); }
        else if ("lyroff".equals(id)) { prefs.lyricsOffset(LYR_OFF_MS[index]); view.setLyricsOffset(LYR_OFF_MS[index]); }
    }

    /** A row was activated. */
    public void activate(MenuOverlay.Row row) {
        String id = row.id;
        if (id == null) return;
        if ("resume".equals(id)) {
            prefs.resumeOnOpen(!prefs.resumeOnOpen());
        } else if ("guide".equals(id)) {
            if (env.poller() != null) env.poller().services.scanLater();        // the guide shows the services of this Sonos system
            guideView.open(true);
        } else if ("sounds".equals(id)) {
            toggleSystemSounds();
        } else if ("about11".equals(id) || "about12".equals(id)) {
            setSub = "about11".equals(id) ? 11 : 12;
            menu.refresh();
        } else if ("sub2".equals(id) || "sub3".equals(id)) {
            setSub = id.charAt(3) - '0';
            if (setSub == 3 && env.poller() != null) env.poller().services.scanLater();
            menu.refresh();
        } else if (id.startsWith("svc:")) {
            if (env.poller() == null) return;
            app.pochette.tv.sonos.MusicServices ms = env.poller().services;
            for (app.pochette.tv.sonos.MusicServices.Service v : ms.all) if (id.equals("svc:" + v.slug)) ms.toggle(v);
            env.queueQrChanged();
            menu.refresh();
        } else if ("svcauth".equals(id)) {
            startServicesSetup();
        } else if ("svcnavi".equals(id)) {
            startServicesSetup(true);
        } else if ("svcforget".equals(id)) {
            if (env.poller() == null) return;
            env.poller().services.forgetAll();
            env.queueQrChanged();
            menu.say("", T.t("Autorisations oubliées sur cette télé."), 3000);
            menu.refresh();
        } else if ("qbtn".equals(id)) {
            prefs.queueButton(!prefs.queueButton());
            menu.refresh();
        } else if ("burnin".equals(id)) {
            boolean on = !prefs.burnIn();
            prefs.burnIn(on);
            view.setBurnIn(on);
            if (!on) menu.showToast(T.t("Attention : sans cette protection, une image fixe peut marquer un écran OLED."), 6000);
            menu.refresh();
        } else if ("clock".equals(id)) {
            prefs.showClock(!prefs.showClock());
            view.setClockEnabled(prefs.showClock());
        } else if ("histclear".equals(id)) {
            app.pochette.tv.core.History.clear();
            menu.say("", T.t("Historique effacé"), 2500);
        } else if ("bots".equals(id)) {
            prefs.bots(!prefs.bots());
            menu.refresh();
        } else if ("remauto".equals(id)) {
            prefs.remoteAuto(!prefs.remoteAuto());
            menu.refresh();
        } else if ("rembadge".equals(id)) {
            prefs.remoteBadge(!prefs.remoteBadge());
            env.remoteChanged();
            menu.refresh();
        } else if ("newyear".equals(id)) {
            prefs.newYear(!prefs.newYear());
            menu.refresh();
        } else if ("wxcard".equals(id)) {
            prefs.weatherCard(!prefs.weatherCard());
            env.weatherRefresh(true);
            menu.refresh();
        } else if ("ip".equals(id)) {
            askIp();
        } else if ("qkeep".equals(id)) {
            prefs.queueKeep(!prefs.queueKeep());
            env.games().keepQueue();
        } else if ("qrenew".equals(id)) {
            env.games().renewQueueLink();
            menu.say("", T.t("Nouveau lien : les anciens ne marchent plus."), 3000);
        } else if ("wifi".equals(id)) {
            startWifiSetup();
        } else if ("bgadd".equals(id)) {
            if (bgServer == null) bgServer = new BgSetupServer();
            if (!bgServer.start()) { menu.say("", T.t("Impossible de démarrer la page pour téléphone"), 3000); return; }
            menu.hide();
            shareView.openBg(bgServer, false);
        } else if ("ktstart".equals(id)) {
            env.timerStart(app.pochette.tv.core.KitchenTimer.MINUTES[prefs.timerIdx()] * 60000L);
            menu.hide();
            view.showToast(T.t("Minuteur lancé"), 2000);
        } else if ("ktstop".equals(id)) {
            env.timerCancel();
            menu.refresh();
        } else if ("backup".equals(id)) {
            if (bgServer == null) bgServer = new BgSetupServer();
            bgServer.prefs(prefs);
            if (!bgServer.start()) { menu.say("", T.t("Impossible de démarrer la page pour téléphone"), 3000); return; }
            menu.hide();
            shareView.openBackup(bgServer);
        } else if ("logview".equals(id)) {
            if (bgServer == null) bgServer = new BgSetupServer();
            if (!bgServer.start()) { menu.say("", T.t("Impossible de démarrer la page pour téléphone"), 3000); return; }
            menu.hide();
            shareView.openBg(bgServer, true);
        } else if ("logclear".equals(id)) {
            app.pochette.tv.core.Journal.clear();
            menu.say("", T.t("Journal effacé."), 2500);
        } else if (id.startsWith("bgdel:")) {
            int slot = Integer.parseInt(id.substring(6));
            if (view.getTheme() == CustomBg.themeOf(slot)) { prefs.theme(0, ""); view.setTheme(0, ""); }
            CustomBg.delete(slot);
            app.pochette.tv.theme.ThemePreview.forget(CustomBg.themeOf(slot));
            menu.refresh();
        } else if ("wifioffer".equals(id)) {
            prefs.wifiOffer(!prefs.wifiOffer());
        } else if ("wififorget".equals(id)) {
            prefs.wifi("", "");
            menu.refresh();
        } else if ("upnpcheck".equals(id)) {
            if (env.poller() == null) return;
            menu.say("", T.t("Vérification…"), 2000);
            env.poller().checkUpnp(new app.pochette.tv.sonos.Poller.UpnpDone() {
                @Override public void result(final Boolean on) {
                    env.activity().runOnUiThread(new Runnable() {
                        @Override public void run() {
                            upnpChecked = on == null ? 3 : on ? 1 : 2;
                            if (on != null && !on) { menu.hide(); env.showUpnpWarning(); }   // the warning shows on the music screen
                            menu.refresh();
                        }
                    });
                }
            });
        } else if ("rescan".equals(id)) {
            prefs.lastIp("");
            if (env.poller() != null) env.poller().reset();
            menu.say("", T.t("Recherche des enceintes…"), 2500);
        }
    }

    public boolean systemSoundsOn() {
        try {
            return Settings.System.getInt(activity.getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, 1) != 0;
        } catch (Exception e) {
            return false;
        }
    }
    /** Pochette cannot (and no longer asks to) change system settings: it only explains how to turn the sounds off. */
    private void toggleSystemSounds() {
        if (!systemSoundsOn()) { menu.say("", soundsName() + T.t(" : désactivé"), 2500); return; }
        menu.say(soundsName() + T.t(" : activé"), soundsHelp(), 15000);
    }
    public static boolean fireTv() { return "Amazon".equalsIgnoreCase(android.os.Build.MANUFACTURER); }
    /** Name of the setting on this device: « Son de navigation » on Fire TV, « Sons système » elsewhere. */
    public static String soundsName() { return T.t("Sons système de la télé"); }
    /** Kept general on purpose: the menus differ from one TV model to another. */
    public String soundsHelp() {
        return T.t("Utile seulement avec un home cinéma Sonos (barre de son branchée sur la télé) : chaque son de la télé coupe alors la musique de la pièce. ")
                + T.t("Désactive les sons système dans les paramètres de ta télé pour éviter ce conflit.");
    }
    private int lyrOffIndex() {
        int v = prefs.lyricsOffset();
        for (int i = 0; i < LYR_OFF_MS.length; i++) if (LYR_OFF_MS[i] == v) return i;
        return 2;
    }
    private String versionName() {
        try { return activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName; } catch (Exception e) { return "?"; }
    }
    /** Last "check the speakers" answer: 0 none, 1 UPnP on, 2 off (the warning shows), 3 no answer. */
    private int upnpChecked;

    /** The music services of the shared queue: one switch for each that can be searched, the others to authorise. */
    private void serviceRows(List<MenuOverlay.Row> out) {
        out.add(MenuOverlay.Row.head(T.t("Tes services de contenus")));
        if (env.poller() == null) return;
        app.pochette.tv.sonos.MusicServices ms = env.poller().services;
        out.add(MenuOverlay.Row.text(T.t("Leurs playlists t'attendent dans Playlists. Ceux qui sont activés ici servent aussi aux recherches de tes invités pendant la Jam Party.")));
        if (env.poller().upnpOff()) out.add(MenuOverlay.Row.status(T.t("L'UPnP est désactivé sur tes enceintes : la Jam Party ne marchera pas. Pour l'utiliser, active l'UPnP dans l'app Sonos : ton profil › Confidentialité et sécurité › UPnP."), 2));
        for (app.pochette.tv.sonos.MusicServices.Service v : ms.all) {
            if (ms.listed(v)) out.add(MenuOverlay.Row.toggle("svc:" + v.slug, v.name, ms.on(v)));
            else if (ms.expired(v)) out.add(MenuOverlay.Row.status(v.name + " : " + T.t("à autoriser de nouveau"), 2));
        }
        out.add(MenuOverlay.Row.text(T.t("Tu utilises un autre service ? Clique ci-dessous pour le configurer, retrouver tes playlists et profiter de la Jam Party.")));
        out.add(MenuOverlay.Row.action("svcauth", T.t("Configurer mes services…")));
        if (ms.hasLibrary() || ms.expired(ms.navidrome)) out.add(MenuOverlay.Row.action("svcnavi", T.t("Modifier le serveur Navidrome…")));
        if (ms.anyAuthorised()) out.add(MenuOverlay.Row.action("svcforget", T.t("Oublier les autorisations")));
        if (ms.youtubeSeen()) out.add(MenuOverlay.Row.text(T.t("YouTube Music n'est pas pris en charge : Google n'ouvre pas sa recherche aux autres applis.")));
    }

    /** The page where the music services of the shared queue are authorised, from a phone. */
    public void startServicesSetup() { startServicesSetup(false); }
    private void startServicesSetup(boolean navidrome) {
        if (env.poller() == null) return;
        app.pochette.tv.party.ServiceSetupServer a = new app.pochette.tv.party.ServiceSetupServer(env.poller().services, navidrome);
        if (!a.start()) { menu.say("", T.t("Impossible de démarrer la page pour téléphone"), 3000); return; }
        menu.hide();
        shareView.openServices(a);
    }
    public void startWifiSetup() {
        if (wifiServer == null) wifiServer = new WifiSetupServer(prefs);
        if (!wifiServer.start()) { menu.say("", T.t("Impossible de démarrer la page pour téléphone"), 3000); return; }
        menu.hide();
        shareView.openSetup(wifiServer);
    }
    private void askIp() {
        final EditText et = new EditText(activity);
        et.setInputType(InputType.TYPE_CLASS_PHONE);
        et.setHint("ex. 192.168.1.42 (vide = automatique)");
        et.setText(prefs.manualIp());
        new AlertDialog.Builder(activity, DIALOG_THEME)
                .setTitle(T.t("Adresse IP d'une enceinte Sonos"))
                .setMessage(T.t("Laisse vide pour la détection automatique. L'IP se trouve dans l'appli Sonos : Réglages › Système › À propos."))
                .setView(et)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        prefs.manualIp(et.getText().toString().trim());
                        if (env.poller() != null) env.poller().reset();
                        menu.refresh();
                    }
                })
                .setNegativeButton(T.t("Annuler"), null)
                .show();
    }
}
