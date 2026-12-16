package app.pochette.tv.menu;

import app.pochette.tv.core.Ambiance;
import app.pochette.tv.core.Prefs;
import app.pochette.tv.core.T;
import app.pochette.tv.party.ConsiglieriView;
import app.pochette.tv.party.Game;
import app.pochette.tv.party.GameView;
import app.pochette.tv.party.PartyView;
import app.pochette.tv.party.QueueServer;
import app.pochette.tv.sonos.Poller;
import app.pochette.tv.sonos.SonosClient;
import app.pochette.tv.spotify.SpotifyClient;
import app.pochette.tv.ui.MenuOverlay;
import app.pochette.tv.ui.NowPlayingView;
import app.pochette.tv.ui.ShareView;

import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** The Games section: the grid of games, their options, and the shared-queue card. */
public final class GamesMenu {
    private static final int[] ROUND_VALUES = {10, 20, 30, 0};
    private static final String[] ROUND_NAMES = {"10", "20", "30", "Infini"};
    private static final int[] Q_ROUNDS = {5, 10, 15, 20}, TURN_VALUES = {1, 2, 3, 5}, DUR_VALUES = {45, 60, 90, 120};
    /** Card index of the shared queue (after the seven games). */
    private static final int SHARE_CARD = 7;
    /** « The Infiltrators »: one card in the games grid that opens a folder of its themes. */
    public static final int CONSIGLIERI = 8, LUTINS = 9, INFILTRATORS = 10, CREATE_THEME = 11, CREDITS = 12;
    /** The owner's themes of The Infiltrators: USER_THEME + their index in ThemeStore.mine(). */
    public static final int USER_THEME = 100;
    /** « Réorganiser » of the folder: order, add, delete the themes. */
    public static final int ARRANGE = 13;
    private String arrangeSel;
    private app.pochette.tv.party.ThemeServer themeServer;
    /** Times the credits open by themselves when the folder opens (the first launches only). */
    private static final int CREDITS_SHOWN = 3;
    private app.pochette.tv.ui.GuideView guide;

    /** The sketched guide, which also explains The Infiltrators. */
    public void setGuide(app.pochette.tv.ui.GuideView g) { guide = g; }
    private boolean infiltrators;

    private final MenuEnv env;
    private final Prefs prefs;
    private final NowPlayingView view;
    private final MenuOverlay menu;
    private final Favorites favorites;
    private final GameView gameView;
    private final PartyView partyView;
    private final ShareView shareView;
    private ConsiglieriView consiglieri;
    private Game game;
    private QueueServer queueServer;
    /** Selected card: -1 = the grid, 0-3 music games, 4-6 party games. */
    private int gameSel = -1;
    /** True while the section shows the playlist picker of the music games. */
    private boolean gamePick;
    /** The picker chooses the ambiance of « Les Consiglieri » (with a "no music" row) instead of the music games' playlist. */
    private boolean pickForConsiglieri;
    /** Playlist slot being chosen (see Prefs.fav). */
    private String pickKey = "m0";

    public GamesMenu(MenuEnv env, GameView gameView, PartyView partyView, ShareView shareView) {
        this.env = env;
        prefs = env.prefs();
        view = env.view();
        menu = env.menu();
        favorites = new Favorites(env);
        this.gameView = gameView;
        this.partyView = partyView;
        this.shareView = shareView;
    }

    public void setConsiglieri(ConsiglieriView v) { consiglieri = v; }

    /** True while the grid is shown. */
    public boolean grid() { return gameSel < 0; }

    /** Header of the grid while the « The Infiltrators » folder is open, null otherwise. */
    public String gridTitle() { return infiltrators && gameSel < 0 ? "The Infiltrators" : null; }
    public String gridSub() {
        return T.t("Les Infiltrés · bluff et rôles cachés : la majorité doit démasquer les traîtres avant qu'ils ne prennent le pouvoir.");
    }

    /** Name of the chosen game for the panel title, null on the grid. */
    public String title() {
        if (gameSel < 0) return null;
        if (gameSel == CONSIGLIERI) return T.t("Les Consiglieri");
        if (gameSel == LUTINS) return T.t("Lutins & Leprechauns");
        if (gameSel >= USER_THEME) return app.pochette.tv.party.ThemeStore.name(themeOf(gameSel));
        if (gameSel == CREATE_THEME) return T.t("Créer un thème");
        if (gameSel == ARRANGE) return T.t("Réorganiser les thèmes");
        if (gameSel == CREDITS) return T.t("D'où vient ce jeu");
        String[] n = {"Blind test", T.t("Chaise musicale"), T.t("N'oubliez pas les paroles"), "", "Quiz", T.t("Devine-moi !"), T.t("Dessine-moi !")};
        return gameSel < n.length && n[gameSel].length() > 0 ? n[gameSel] : null;
    }

    public void pick(int index) {
        List<MenuOverlay.Card> cs = cards();                // grid position -> game number (the hidden slot is skipped)
        if (index < 0 || index >= cs.size()) return;
        index = cs.get(index).icon;
        if (index == SHARE_CARD) { openShare(); return; }
        if (index == CREDITS && guide != null) { guide.openInfiltrators(); return; }   // the « i »: how to play, where the game comes from
        if (index == INFILTRATORS) {
            infiltrators = true;
            int seen = prefs.gameInt("icred", 0);
            if (seen < CREDITS_SHOWN && guide != null) {    // the first launches explain the game and where it comes from
                prefs.setGameInt("icred", seen + 1);
                guide.openInfiltrators();
            }
            menu.gridTo(0);
            menu.ambChanged();
            return;
        }

        gameSel = index;
        if (index == ARRANGE) arrangeSel = null;
        if (index < 4) prefs.setGameInt("mode", index);
        if (index < 4 || index == CONSIGLIERI || index == LUTINS || index >= USER_THEME) favorites.load();   // to check that its playlist still exists
        menu.ambChanged();
    }
    /** After a game of The Infiltrators: the menu opens again on its folder, on the theme just played. */
    public void reopenInfiltrators(String themeId) {
        infiltrators = true;
        gameSel = -1;
        int at = 0;
        List<MenuOverlay.Card> cs = cards();
        for (int i = 0; i < cs.size(); i++) {
            int ic = cs.get(i).icon;
            if ((ic == CONSIGLIERI && "mafia".equals(themeId)) || (ic == LUTINS && "lutins".equals(themeId))) { at = i; break; }
            if (ic >= USER_THEME) {
                List<String[]> mine = app.pochette.tv.party.ThemeStore.mine();
                int k = ic - USER_THEME;
                if (k < mine.size() && mine.get(k)[0].equals(themeId)) { at = i; break; }
            }
        }
        menu.showGames(at);
    }

    public List<MenuOverlay.Card> cards() {
        List<MenuOverlay.Card> out = new ArrayList<MenuOverlay.Card>();
        if (infiltrators) {                                   // the folder: its themes, then the credits
            List<String[]> mine = app.pochette.tv.party.ThemeStore.mine();
            for (String id : themeOrder()) {
                if (id.equals("mafia")) out.add(new MenuOverlay.Card(T.t("Les Consiglieri"), T.t("Adulte · la famille et ses indics"), 0xFF7A1C22, 0xFF24120A, CONSIGLIERI).art(1));
                else if (id.equals("lutins")) out.add(new MenuOverlay.Card(T.t("Lutins & Leprechauns"), T.t("Famille · lutins et farceurs"), 0xFF1E5B3A, 0xFF7A1A22, LUTINS).art(2));
                else for (int i = 0; i < mine.size(); i++) if (mine.get(i)[0].equals(id))
                    out.add(new MenuOverlay.Card(mine.get(i)[1], T.t("Ton thème"), Integer.parseInt(mine.get(i)[3]), Integer.parseInt(mine.get(i)[2]), USER_THEME + i).art(4));
            }
            out.add(new MenuOverlay.Card(T.t("Créer un thème"), T.t("Invente le tien"), 0xFF3A3340, 0xFF1A1620, CREATE_THEME).art(3));
            out.add(new MenuOverlay.Card(T.t("Réorganiser"), "", 0, 0, ARRANGE).pill());
            out.add(new MenuOverlay.Card(T.t("Règles et crédits"), T.t("D'où vient ce jeu"), 0, 0, CREDITS).mini());
            return out;
        }
        String[] names = {"Blind test", T.t("Chaise musicale"), T.t("N'oubliez pas les paroles"), "", "Quiz", T.t("Devine-moi !"), T.t("Dessine-moi !")};
        String[] subs = {T.t("Devinez le morceau"), T.t("Dansez, stop !"), T.t("Finissez la phrase"), "", T.t("Culture générale"), T.t("Faites deviner sans le dire"), T.t("Dessinez, les autres devinent")};
        int[][] cols = {{0xFF8A3FD8, 0xFF2A0F4A}, {0xFFE8674A, 0xFF6A1E12}, {0xFF2B9FD0, 0xFF0F3050}, {0xFF3FC88A, 0xFF0C4028},
                {0xFFF0BE3A, 0xFF7A4A08}, {0xFFE8524F, 0xFF5A0E1E}, {0xFF4A9AF0, 0xFF0F3070}};
        String[] imgs = {"game_blindtest", "game_chaise", "game_paroles", null, "game_quiz", "game_devine", "game_dessine"};
        for (int i = 0; i < names.length; i++) if (i != Game.PIXEL_SLOT) out.add(new MenuOverlay.Card(T.t(names[i]), T.t(subs[i]), cols[i][0], cols[i][1], i).img(imgs[i]));
        SpotifyClient sp = env.poller() != null ? env.poller().spotify : null;
        if (sp != null && sp.connected() && prefs.spotifyOn())
            out.add(new MenuOverlay.Card(T.t("File d'attente partagée"), T.t("Chacun ajoute un morceau"), 0xFF1DB954, 0xFF0B4A22, SHARE_CARD).img("game_file"));
        if (consiglieri != null) out.add(new MenuOverlay.Card("The Infiltrators", T.t("Les Infiltrés · rôles cachés, 5 à 10 joueurs"), 0xFF3A2A4A, 0xFF0E0A14, INFILTRATORS).wide());
        return out;
    }
    public List<MenuOverlay.Row> rows() {
        List<MenuOverlay.Row> out = new ArrayList<MenuOverlay.Row>();
        if (gamePick) {
            out.add(MenuOverlay.Row.text(pickKey.startsWith("p") ? T.t("Choisis la musique de fond de la partie (elle démarre au lancement).")
                    : pickForConsiglieri ? T.t("Choisis l'ambiance musicale de la partie (elle démarre à la distribution des rôles).")
                    : T.t("Choisis la playlist du jeu parmi tes favoris et playlists Sonos.")));
            if (pickForConsiglieri) out.add(MenuOverlay.Row.check("gfav:-1", T.t("Pas de musique (le son actuel continue)"), fav(pickKey).length() == 0));
            if (favorites.list() == null) out.add(MenuOverlay.Row.text(T.t("Chargement des favoris…")));
            else if (favorites.error() != null) out.add(MenuOverlay.Row.text(T.t("Impossible de lire les favoris : ") + favorites.error()));
            else if (favorites.list().isEmpty()) out.add(MenuOverlay.Row.text(T.t("Aucun favori pour l'instant. Dans l'appli Sonos : ⋯ sur une playlist › « Ajouter à Mes favoris Sonos ».")));
            else for (int i = 0; i < favorites.list().size(); i++) {
                SonosClient.Item f = favorites.list().get(i);
                out.add(MenuOverlay.Row.check("gfav:" + i, favorites.text(f), Ambiance.keyOf(f).equals(fav(pickKey))));
            }
            return out;
        }
        if (gameSel == CREDITS) {
            out.add(MenuOverlay.Row.text(T.t("The Infiltrators reprend la mécanique de Secret Hitler, créé par Mike Boxleiter, Tommy Maranges, Max Temkin et Mac Schubert (Goat, Wolf & Cabbage), et distribué par ses auteurs sous licence Creative Commons BY-NC-SA 4.0. Il s'inscrit aussi dans la famille des jeux à rôles cachés comme Mafia (Dimitri Davidoff, 1986) et Les Loups-garous.")));
            out.add(MenuOverlay.Row.text(T.t("Les règles ont été réécrites, et les thèmes, textes et illustrations sont originaux. Ce jeu n'est ni affilié ni approuvé par les auteurs de Secret Hitler. Merci à eux d'avoir rendu leur jeu libre.")));
            out.add(MenuOverlay.Row.text(T.t("Ressources libres utilisées : polices Playfair Display et UnifrakturMaguntia (licence OFL), Special Elite et Mountains of Christmas (licence Apache 2.0) ; noms des rennes : poème A Visit from St. Nicholas (1823), domaine public.")));
            out.add(MenuOverlay.Row.button("credok", T.t("OK, compris")));
            return out;
        }
        if (gameSel == ARRANGE) {
            out.add(MenuOverlay.Row.button("tsrv", T.t("＋  AJOUTER UN THÈME (IMPORTER)")));
            out.add(MenuOverlay.Row.text(T.t("OK pour saisir un thème, ▲▼ pour le déplacer, OK pour le poser. ▶ mène à la corbeille de tes thèmes.")));
            List<String> order = themeOrder();
            for (int k = 0; k < order.size(); k++) {
                String id = order.get(k);
                MenuOverlay.Row r = MenuOverlay.Row.sortItem("tsel:" + id, app.pochette.tv.party.ThemeStore.name(id), k + 1, id.equals(arrangeSel));
                out.add(app.pochette.tv.party.ThemeStore.builtIn(id) ? r : r.deletable());   // own themes have a bin
            }
            out.add(MenuOverlay.Row.text(T.t("Les Consiglieri et Lutins & Leprechauns sont fournis avec l'appli : on peut les déplacer, pas les supprimer.")));
            out.add(MenuOverlay.Row.button("tdone", T.t("✓  Terminer")));
            return out;
        }
        if (gameSel == CREATE_THEME) {
            out.add(MenuOverlay.Row.button("tsrv", T.t("▶  OUVRIR L'ÉDITEUR DE THÈMES")));
            out.add(MenuOverlay.Row.text(T.t("Depuis un téléphone ou un ordinateur sur le même Wi-Fi : crée un thème (textes, couleurs, images), modifie-le, importe ou exporte un fichier .infiltrators. Les thèmes restent sur la télé.")));
            return out;
        }
        if (gameSel == CONSIGLIERI || gameSel == LUTINS || gameSel >= USER_THEME) {
            String theme = themeOf(gameSel);
            boolean saved = theme.equals(ConsiglieriView.savedTheme(env.activity()));
            if (saved) out.add(MenuOverlay.Row.button("cresume", T.t("▶  REPRENDRE LA PARTIE EN COURS")));
            out.add(MenuOverlay.Row.button("cstart", saved ? T.t("Nouvelle partie") : T.t("▶  LANCER LA PARTIE")));
            String cf = fav("t_" + theme);
            if (env.poller() != null)
                out.add(MenuOverlay.Row.action("cpick", T.t("Ambiance : ") + (cf.length() > 0 ? Ambiance.label(cf) : T.t("pas de musique, le son actuel continue"))));
            roomRows(out, T.t("Pièces de la musique et des bips (aucune cochée = celles qui jouent déjà)"));
            if (consiglieri != null) {
                consiglieri.setTheme(theme);
                out.add(MenuOverlay.Row.text(consiglieri.story()));
            }
            out.add(MenuOverlay.Row.text(T.t("Chaque joueur reçoit son rôle en secret sur son téléphone (QR code) ; la télé est le plateau et le maître du jeu.")));
            out.add(MenuOverlay.Row.text(T.t("Les téléphones doivent être sur le même Wi-Fi que la télé. RETOUR pendant la partie demande confirmation ; la partie est sauvegardée en continu.")));
            return out;
        }
        if (gameSel >= 4) {
            boolean psaved = prefs.savedGame("p" + gameSel).length() > 0;
            if (psaved) out.add(MenuOverlay.Row.button("presume", T.t("▶  REPRENDRE LA PARTIE EN COURS")));
            out.add(MenuOverlay.Row.button("pstart", psaved ? T.t("Nouvelle partie") : T.t("▶  LANCER LA PARTIE")));
            out.add(MenuOverlay.Row.chips("pteams", T.t("Équipes"), new String[]{"2", "3", "4", "5", "6"}, Math.max(0, Math.min(4, prefs.gameInt("pteams", 3) - 2))));
            if (env.poller() != null) {                                 // background music and its rooms: optional, nothing chosen = nothing changes
                String pf = fav("p" + gameSel);
                out.add(MenuOverlay.Row.action("ppick", T.t("Musique : ") + (pf.length() > 0 ? Ambiance.label(pf) : T.t("pas de musique, le son actuel continue"))));
                roomRows(out, T.t("Pièces de la musique (aucune cochée = celles qui jouent déjà)"));
            }
            if (gameSel == 4) {
                out.add(MenuOverlay.Row.text(T.t("Catégories (rien de coché = toutes)")));
                String[] cn = {T.t("Culture générale"), T.t("France"), T.t("Québec"), T.t("Geek"), T.t("Pop")};
                int m = prefs.gameInt("pm", 0);
                for (int i = 0; i < 5; i++) out.add(MenuOverlay.Row.check("pcat:" + i, cn[i], (m & (1 << i)) != 0));
            }
            if (gameSel == 4) out.add(MenuOverlay.Row.chips("prounds", T.t("Questions"), new String[]{"5", "10", "15", "20"}, Math.max(0, Math.min(3, prefs.gameInt("pq", 1)))));
            else {
                out.add(MenuOverlay.Row.chips("prounds", T.t("Tours par équipe"), new String[]{"1", "2", "3", "5"}, Math.max(0, Math.min(3, prefs.gameInt("pt", 1)))));
                out.add(MenuOverlay.Row.chips("pdur", T.t("Durée d'un tour"), new String[]{"45 s", "60 s", "90 s", "120 s"}, Math.max(0, Math.min(3, prefs.gameInt("pd", 1)))));
            }
            String h;
            if (gameSel == 4) h = T.t("La télé pose les questions. Les équipes discutent, puis OK montre la réponse et ◀ ▶ + OK donnent le point à l'équipe qui a trouvé.");
            else if (gameSel == 5) h = T.t("Un joueur décrit un mot sans dire les mots interdits. Il le voit sur son téléphone (QR code), avec les boutons « Trouvé ! » et « Passer ». La télé gère le temps et les points.");
            else h = T.t("Un joueur dessine avec son doigt sur son téléphone (QR code), le dessin apparaît en grand sur la télé. Les autres devinent à voix haute.");
            out.add(MenuOverlay.Row.text(h));
            if (gameSel != 4) out.add(MenuOverlay.Row.text(T.t("Les téléphones doivent être sur le même Wi-Fi que la télé. Aucune enceinte Sonos n'est nécessaire.")));
            return out;
        }
        int mode = gameSel >= 0 && gameSel < 4 ? gameSel : prefs.gameInt("mode", 0);
        boolean gsaved = prefs.savedGame("m" + mode).length() > 0;
        if (gsaved) out.add(MenuOverlay.Row.button("gresume", T.t("▶  REPRENDRE LA PARTIE EN COURS")));
        out.add(MenuOverlay.Row.button("glaunch", gsaved ? T.t("Nouvelle partie") : T.t("▶  LANCER LA PARTIE")));
        String fav = fav("m" + mode);
        out.add(MenuOverlay.Row.action("gpick", T.t("Playlist : ") + (fav.length() > 0 ? Ambiance.label(fav) : T.t("à choisir"))));
        if (mode != Game.CHAIRS) out.add(MenuOverlay.Row.chips("gteams", T.t("Équipes"), new String[]{"2", "3", "4", "5", "6"}, Math.max(0, Math.min(4, prefs.gameInt("teams", 3) - 2))));
        out.add(MenuOverlay.Row.chips("grounds", T.t("Manches"), ROUND_NAMES, Choices.indexOf(ROUND_VALUES, prefs.gameInt("rounds", 20))));
        out.add(MenuOverlay.Row.toggle("gshuffle", T.t("Lecture aléatoire"), prefs.gameInt("gshuffle", 1) == 1));
        roomRows(out, T.t("Pièces (aucune cochée = celles qui jouent déjà)"));
        if (mode == Game.CHAIRS) out.add(MenuOverlay.Row.chips("gstart", T.t("Départ du morceau"), new String[]{T.t("Début"), T.t("Milieu"), T.t("Au hasard")}, prefs.gameInt("start", 1)));
        if (mode == Game.LYRICS) out.add(MenuOverlay.Row.chips("gdiff", T.t("Difficulté"), new String[]{T.t("Facile"), T.t("Difficile")}, prefs.gameInt("diff", 0)));
        String help;
        if (mode == Game.BLIND) help = T.t("12 s pour deviner, 15 s de réponse : l'artiste, puis le titre. ◀ ▶ + OK donnent le point à une équipe. ▶ pendant le compte à rebours passe au morceau suivant.");
        else if (mode == Game.CHAIRS) help = T.t("La musique se coupe au hasard, entre 8 et 35 s après son départ. OK lance la musique suivante. ▶ pendant la musique la passe.");
        else help = T.t("Le karaoké s'arrête sur une phrase importante après environ 30 s de chant : à vous de la finir. Il faut des paroles synchronisées. ▶ passe au morceau suivant.");
        out.add(MenuOverlay.Row.text(help));
        out.add(MenuOverlay.Row.text(T.t("Les jeux demandent une playlist ou un album Sonos (pas Spotify Connect ni une radio).")));
        return out;
    }
    public void activate(String id) {
        if ("credok".equals(id)) {
            gameSel = -1;
            menu.ambChanged();
        } else if ("tdone".equals(id)) {
            gameSel = -1;
            arrangeSel = null;
            menu.ambChanged();
        } else if (id.startsWith("tsel:")) {
            String t = id.substring(5);
            arrangeSel = t.equals(arrangeSel) ? null : t;
            menu.refresh();
        } else if ("tsrv".equals(id)) {
            if (themeServer == null) themeServer = new app.pochette.tv.party.ThemeServer();
            if (!themeServer.start()) { view.showToast(T.t("Impossible de démarrer la page pour téléphone"), 3000); return; }
            menu.hide();
            gameSel = -1;
            shareView.openThemes(themeServer);
        } else if ("cpick".equals(id)) {
            pickForConsiglieri = true;
            pickKey = "t_" + themeOf(gameSel);
            gamePick = true;
            favorites.load();
            menu.refresh();
        } else if ("cstart".equals(id) || "cresume".equals(id)) {
            if (consiglieri == null) return;
            menu.hide();
            String theme = themeOf(gameSel);
            gameSel = -1;
            if ("cresume".equals(id)) {
                if (!consiglieri.resume(prefs.gameInt("cport", 0))) {
                    view.showToast(T.t("Impossible de reprendre la partie"), 3000);
                    return;
                }
            } else {
                consiglieri.setTheme(theme);
                consiglieri.start();
            }
            prefs.setGameInt("cport", consiglieri.port());
        } else if ("gfav:-1".equals(id)) {
            prefs.fav(pickKey, "");
            gamePick = false;
            pickForConsiglieri = false;
            menu.refresh();
        } else if ("gpick".equals(id)) {
            pickForConsiglieri = false;
            pickKey = "m" + (gameSel >= 0 && gameSel < 4 ? gameSel : prefs.gameInt("mode", 0));
            gamePick = true;
            favorites.load();
            menu.refresh();
        } else if (id.startsWith("gfav:") && favorites.list() != null) {
            int i = Integer.parseInt(id.substring(5));
            if (i < favorites.list().size()) {
                prefs.fav(pickKey, Ambiance.keyOf(favorites.list().get(i)));
                gamePick = false;
                pickForConsiglieri = false;
                menu.refresh();
            }
        } else if ("ppick".equals(id)) {
            pickForConsiglieri = true;                                  // offers « no music »
            pickKey = "p" + gameSel;
            gamePick = true;
            favorites.load();
            menu.refresh();
        } else if ("pstart".equals(id) || "presume".equals(id)) {
            menu.hide();
            final int gs = gameSel;
            gameSel = -1;
            partyMusic(gs);
            partyView.setWifi(prefs.wifiQr(), prefs.wifiSsid());
            partyView.setSaver(new app.pochette.tv.party.PartyView.Saver() {
                @Override public void save(String st) { prefs.savedGame("p" + gs, st); }
                @Override public void clear() { prefs.savedGame("p" + gs, ""); }
            });
            String sv = prefs.savedGame("p" + gs);
            if ("presume".equals(id) && sv.length() > 0) {
                // game;teams;turns;duration;cat;turn;scores
                String[] f = sv.split(";", -1);
                try {
                    partyView.resumeAt(Integer.parseInt(f[5]), ints(f[6]));
                    partyView.start(gs - 4, Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]));
                    return;
                } catch (Exception e) { prefs.savedGame("p" + gs, ""); }
            }
            prefs.savedGame("p" + gs, "");
            partyView.start(gs - 4, prefs.gameInt("pteams", 3), gs == 4 ? Q_ROUNDS[Math.max(0, Math.min(3, prefs.gameInt("pq", 1)))] : TURN_VALUES[Math.max(0, Math.min(3, prefs.gameInt("pt", 1)))],
                    DUR_VALUES[Math.max(0, Math.min(3, prefs.gameInt("pd", 1)))], prefs.gameInt("pm", 0));
        } else if (id.startsWith("pcat:")) {
            prefs.setGameInt("pm", prefs.gameInt("pm", 0) ^ (1 << Integer.parseInt(id.substring(5))));
            menu.refresh();
        } else if ("gshuffle".equals(id)) {
            prefs.setGameInt("gshuffle", prefs.gameInt("gshuffle", 1) == 1 ? 0 : 1);
            menu.refresh();
        } else if ("glaunch".equals(id)) {
            launchGame(false);
        } else if ("gresume".equals(id)) {
            launchGame(true);
        } else if (id.startsWith("groom:")) {
            java.util.List<String> rs = prefs.gameRooms();
            String u = id.substring(6);
            if (!rs.remove(u)) rs.add(u);
            prefs.gameRooms(rs);
            menu.refresh();
        }
    }
    private static int[] ints(String csv) {
        if (csv == null || csv.length() == 0) return new int[0];
        String[] p = csv.split(",");
        int[] out = new int[p.length];
        for (int i = 0; i < p.length; i++) out[i] = Integer.parseInt(p[i].trim());
        return out;
    }

    private void launchGame(boolean resume) {
        if (env.poller() == null) return;
        final int mode = prefs.gameInt("mode", 0);
        if (fav("m" + mode).length() == 0) {
            view.showToast(T.t("Choisis d'abord la playlist du jeu"), 3000);
            pickForConsiglieri = false;
            pickKey = "m" + mode;
            gamePick = true;
            favorites.load();
            menu.refresh();
            return;
        }
        Ambiance a = new Ambiance();
        a.name = T.t("Jeu");
        a.fav = fav("m" + mode);
        a.shuffle = prefs.gameInt("gshuffle", 1) == 1;
        a.randomStart = a.shuffle;
        a.volume = -1;
        a.rooms.addAll(prefs.gameRooms());
        game = new Game(env.poller(), new Game.Host() {
            @Override public void gameFinished() {
                gameView.setVisibility(View.GONE);
                view.showToast(T.t("Partie terminée"), 2500);
            }
        });
        game.lyricOffset = prefs.lyricsOffset();
        game.configure(prefs.gameInt("mode", 0), prefs.gameInt("teams", 3), prefs.gameInt("rounds", 20),
                prefs.gameInt("diff", 0), prefs.gameInt("start", 1));
        game.saver = new Game.Saver() {
            @Override public void save(String st) { prefs.savedGame("m" + mode, st); }
            @Override public void clear() { prefs.savedGame("m" + mode, ""); }
        };
        String sv = prefs.savedGame("m" + mode);
        if (resume && sv.length() > 0) {
            // mode;teams;rounds;round;difficulty;startMode;scores
            try {
                String[] f = sv.split(";", -1);
                game.configure(mode, Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[4]), Integer.parseInt(f[5]));
                game.resumeRound = Integer.parseInt(f[3]);
                game.resumeScores = ints(f[6]);
            } catch (Exception e) { prefs.savedGame("m" + mode, ""); }
        } else {
            prefs.savedGame("m" + mode, "");
        }
        gameView.bind(game);
        gameView.setVisibility(View.VISIBLE);
        menu.hide();
        gameSel = -1;
        game.start(a);
        gameView.invalidate();
    }
    /** Starts the shared-queue page if needed; false when the port could not be opened. */
    private boolean startQueue() {
        if (queueServer != null && queueServer.isRunning()) return true;
        queueServer = new QueueServer(env.poller().spotify, prefs.queueToken(), new QueueServer.Listener() {
            @Override public boolean enqueue(String uri, String title) throws Exception { return env.poller().enqueueSonos(uri, title); }
            @Override public void added(final String title, final String artist) {
                env.activity().runOnUiThread(new Runnable() { @Override public void run() { view.showToast(T.t("Ajouté : ") + title, 4000); } });
            }
        });
        return queueServer.start();
    }

    /** Keeps the shared-queue page up while Pochette is open, so a link saved by a guest keeps working. */
    public void keepQueue() {
        if (env.poller() != null && prefs.queueKeep()) startQueue();
    }

    /** New secret: links saved by guests stop working. */
    public void renewQueueLink() {
        prefs.renewQueueToken();
        if (queueServer != null) queueServer.stop();
        queueServer = null;
        keepQueue();
    }

    /** Address of the queue page for the big code of « File » ("" when it cannot run; a message says so). */
    public String queueCardUrl() {
        if (env.poller() == null) return "";
        if (!startQueue()) { view.showToast(T.t("Impossible de démarrer la page pour téléphone"), 3000); return ""; }
        return queueServer.url();
    }

    /** Address of the queue page for the permanent code on screen ("" when it cannot run). */
    public String queueUrl() {
        if (env.poller() == null || !startQueue()) return "";
        return queueServer.url();
    }

    private void openShare() {
        if (env.poller() == null) return;
        if (!startQueue()) { view.showToast(T.t("Impossible de démarrer la page pour téléphone"), 3000); return; }
        menu.hide();
        shareView.open(queueServer, prefs.wifiQr(), prefs.wifiSsid());
    }

    // ---- running game

    /** True while a music game is on screen. */
    public boolean gameActive() { return game != null && game.active; }

    public void gameKey(int code) { gameView.handleKey(code); }

    public void onSnapshot(Poller.Snapshot s) { if (gameActive()) game.onSnapshot(s); }

    /**
     * The playlist remembered for a game; a favourite that no longer exists is forgotten
     * (the game then has none, as at the first launch).
     */
    private String fav(String game) {
        String v = prefs.fav(game);
        List<SonosClient.Item> l = favorites.list();
        if (v.length() == 0 || l == null || favorites.error() != null || l.isEmpty()) return v;
        for (SonosClient.Item f : l) if (Ambiance.keyOf(f).equals(v)) return v;
        prefs.fav(game, "");
        return "";
    }

    /** Every theme id in the owner's order; new themes come last. */
    private List<String> themeOrder() {
        List<String> all = new ArrayList<String>();
        all.add("mafia");
        all.add("lutins");
        for (String[] t : app.pochette.tv.party.ThemeStore.mine()) all.add(t[0]);
        List<String> out = new ArrayList<String>();
        for (String id : prefs.themeOrder().split(",")) if (all.contains(id) && !out.contains(id)) out.add(id);
        for (String id : all) if (!out.contains(id)) out.add(id);
        return out;
    }

    /** Built-in theme of a theme tile of The Infiltrators. */
    private static String themeOf(int sel) {
        if (sel >= USER_THEME) {
            List<String[]> mine = app.pochette.tv.party.ThemeStore.mine();
            return sel - USER_THEME < mine.size() ? mine.get(sel - USER_THEME)[0] : "mafia";
        }
        return sel == LUTINS ? "lutins" : "mafia";
    }

    /** The rooms of the games, one tick box each; the same choice for every game. */
    private void roomRows(java.util.List<MenuOverlay.Row> out, String title) {
        if (env.poller() == null || env.rooms().isEmpty()) return;
        java.util.List<String> on = prefs.gameRooms();
        out.add(MenuOverlay.Row.text(title));
        for (SonosClient.Room r : env.rooms()) out.add(MenuOverlay.Row.check("groom:" + r.uuid, r.name, on.contains(r.uuid)));
    }

    /** Quiz, Devine-moi, Dessine-moi: their background music, if one is chosen; else the current sound goes on. */
    private void partyMusic(int game) {
        String f = fav("p" + game);
        if (f.length() == 0 || env.poller() == null) return;
        Ambiance a = new Ambiance();
        a.name = "Party games";
        a.fav = f;
        a.shuffle = true;
        a.randomStart = true;
        a.volume = -1;
        a.rooms.addAll(prefs.gameRooms());
        env.poller().launchAmbiance(a, new Poller.Done() {
            @Override public void done(final String error) {
                if (error != null) app.pochette.tv.core.Journal.w("Party", "music: " + error);
            }
        });
    }

    /** Roles dealt in « Les Consiglieri »: starts the chosen ambiance (volume unchanged). */
    public void consiglieriMusic() {
        String f = consiglieri != null ? fav("t_" + consiglieri.themeId()) : "";
        if (f.length() == 0 || env.poller() == null) return;
        Ambiance a = new Ambiance();
        a.name = "The Infiltrators";
        a.fav = f;
        a.shuffle = true;
        a.randomStart = true;
        a.volume = -1;
        a.rooms.addAll(prefs.gameRooms());
        env.poller().launchAmbiance(a, new Poller.Done() {
            @Override public void done(final String error) {          // a playlist that fails: the current sound simply goes on
                if (error != null) app.pochette.tv.core.Journal.w("Consiglieri", "music: " + error);
            }
        });
    }

    /** Stops what runs in the background (game, shared-queue page); used when the app stops. */
    public void shutdown() { shutdown(false); }

    /** keepQueue: the shared-queue page stays up (Pochette left for a while, see MainActivity.onStop). */
    public void shutdown(boolean keepQueue) {
        if (gameActive()) { game.abort(); gameView.setVisibility(View.GONE); }
        if (!keepQueue && queueServer != null) queueServer.stop();
    }

    public boolean queueRunning() { return queueServer != null && queueServer.isRunning(); }
    public void stopQueue() { if (queueServer != null) queueServer.stop(); }

    // ---- menu events

    /** Option of a row changed. */
    public void choice(String id, int index) {
        if ("pteams".equals(id)) prefs.setGameInt("pteams", index + 2);
        else if ("prounds".equals(id)) prefs.setGameInt(gameSel == 4 ? "pq" : "pt", index);
        else if ("pdur".equals(id)) prefs.setGameInt("pd", index);
        else if ("gmode".equals(id)) { prefs.setGameInt("mode", index); menu.refresh(); }
        else if ("gteams".equals(id)) prefs.setGameInt("teams", index + 2);
        else if ("grounds".equals(id)) prefs.setGameInt("rounds", ROUND_VALUES[index]);
        else if ("gstart".equals(id)) prefs.setGameInt("start", index);
        else if ("gdiff".equals(id)) prefs.setGameInt("diff", index);
    }

    /** Back inside the section: picker or options to the grid. False when already on the grid. */
    /** ▲▼ on the picked-up theme: moves it, returns the id of its row afterwards. */
    public String sortMove(String id, int dir) {
        if (!id.startsWith("tsel:")) return null;
        String t = id.substring(5);
        List<String> order = themeOrder();
        int k = order.indexOf(t), to = k + dir;
        if (k < 0 || to < 0 || to >= order.size()) return id;
        order.add(to, order.remove(k));
        StringBuilder b = new StringBuilder();
        for (String o : order) b.append(b.length() > 0 ? "," : "").append(o);
        prefs.themeOrder(b.toString());
        return id;
    }

    /** The bin of an own theme (confirmed twice in the menu): deletes it from the TV. */
    public String sortDelete(String id) {
        if (!id.startsWith("tsel:")) return null;
        String t = id.substring(5);
        if (app.pochette.tv.party.ThemeStore.builtIn(t)) return null;
        List<String> order = themeOrder();
        int k = order.indexOf(t);
        app.pochette.tv.party.ThemeStore.delete(t);
        view.showToast(T.t("Thème supprimé"), 2500);
        if (t.equals(arrangeSel)) arrangeSel = null;
        order = themeOrder();
        return order.isEmpty() ? null : "tsel:" + order.get(Math.max(0, Math.min(k, order.size() - 1)));
    }

    public boolean back() {
        if (gameSel == ARRANGE && arrangeSel != null) { arrangeSel = null; return true; }   // puts the theme down first
        if (gamePick) { gamePick = false; pickForConsiglieri = false; return true; }
        if (gameSel >= 0) { gameSel = -1; return true; }
        if (infiltrators) { infiltrators = false; return true; }
        return false;
    }
}
