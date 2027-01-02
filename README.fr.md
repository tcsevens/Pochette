[English version](README.md)

# Pochette — écran « en cours de lecture » pour Sonos sur Android TV

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/tcsevens)

Pochette remplit ta télé avec ce que joue ta Sonos : pochette, titre, artiste, barre de progression et paroles synchronisées en option.
Elle parle directement à tes enceintes sur le réseau local. Pas de compte, pas de cloud. Java pur, sans Gradle ni AndroidX, Android 7+ (cible Android 16).
Testée sur un Chromecast Google TV ; interface en français, anglais et espagnol.

## Fonctionnalités
- **QR code du Wi-Fi des invités** : première étape facultative de l'écran d'invitation (le réseau se règle une fois depuis ton téléphone, dans Réglages › Invités). Affichage › QR du Wi-Fi des invités peut aussi le garder en petit bouton dans le menu, qui l'affiche en grand.
- **Cinq styles d'affichage** : classique, illustré (disque, radio), paroles, épuré (la pochette seule) et fond d'écran seul. ▲ ▼ change de style.
- **Paroles synchronisées** depuis [LRCLIB](https://lrclib.net) (facultatif, désactivable).
- **Ambiances** : un OK lance une playlist de tes services ou un favori Sonos, les pièces, le volume et un fond d'écran (vidéo en boucle ou scène dessinée), avec une montée de volume au réveil et une minuterie de sommeil en option. Retour pendant la lecture ouvre l'accueil des ambiances.
- **Mode Météo** : un fond d'écran qui suit la météo et l'heure de chez toi (dégagé, nuageux, pluie, brouillard, orage, neige, coucher de soleil). Tu tapes ta ville une fois dans les Réglages, ou elle est trouvée à partir de ta position approximative (adresse IP). °C ou °F, carte météo facultative, et une démo qui montre tous les fonds.
- **Minuteur de cuisine** : icône de réveil tout à droite de la barre du bas. Choisis une durée de 1 à 240 minutes ; le compte à rebours s'affiche au-dessus de la barre pendant la dernière minute, et la sonnerie joue sur tes enceintes Sonos.
- **Volume** : les flèches règlent, un appui coupe le son, un appui long ouvre le volume pièce par pièce.
- **Sauvegarde et restauration** : Réglages › Sauvegarde et restauration affiche un QR code ; depuis ton téléphone, tu télécharges un fichier avec tes ambiances et réglages, ou tu en restaures un. Il ne contient ni mot de passe ni autorisation de service de musique.
- **Réorganiser les ambiances** : Ambiances › Réorganiser, OK pour en saisir une, les flèches pour la déplacer. Maintiens OK sur une ambiance pour la modifier ou la supprimer.
- **Guide** : une courte visite de la télécommande, du menu, de tes services et de la Jam Party, avec les nouveautés en dernière page (Réglages › Guide).
- **Playlists** : tes services de musique en ronds (Spotify, Deezer, Amazon Music, Apple Music, TIDAL, Qobuz, Navidrome, ta bibliothèque musicale, Sonos Radio), chacun avec tes propres playlists et albums, et tes favoris Sonos en dessous en grille de pochettes. OK en lance un dans les pièces qui jouent déjà, sans toucher au volume, aux pièces ni au fond d'écran. Mets un service par défaut et Playlists s'ouvre directement dessus.
- **Sonos Radio** : ses stations dans Playlists.
- **Jam Party** : tes invités scannent un QR code et ajoutent des chansons à la file Sonos depuis leur téléphone, avec Spotify, Apple Music, Deezer, Amazon Music, TIDAL, Qobuz ou ton propre serveur Navidrome (voir plus bas).
- **Party games** avec la télé comme maître du jeu : jeux musicaux, quiz, Devine-moi, Dessine-moi et **The Infiltrators**, un jeu à rôles cachés (voir plus bas).
- **Tes propres fonds d'écran** : envoie jusqu'à trois vidéos (MP4/MOV ou MKV, H.264 ou HEVC, 720p à 4K) depuis ton téléphone et donne-leur un nom.
- **Signaler un bogue** : Réglages › Avancé › « Journal et signaler un bogue… » affiche un QR code. Sur ton téléphone, tu obtiens un rapport avec les dernières lignes du journal (les identifiants de ta maison, comme les adresses IP et les identifiants Sonos, sont masqués), avec un bouton Copier et un bouton « Envoyer par courriel » vers pochette.support@gmail.com. Rien n'est envoyé si tu ne l'envoies pas toi-même.
- **Fonctionne sans UPnP** : si l'UPnP est désactivé dans l'appli Sonos, Pochette trouve les enceintes par mDNS et passe par l'API websocket locale (pochette, commandes, favoris, ambiances, pièces, jeux). La Jam Party, les playlists de tes services et le menu « Ce qui joue en ce moment » ont besoin de l'UPnP.
- **Nouvel An** : le 31 décembre, des bandeaux une heure et dix minutes avant minuit, un décompte dans la dernière minute, puis « Bonne année » avec un feu d'artifice (désactivable dans Réglages › Interface).
- **Ambiance Anniversaire** : tape un prénom et un âge depuis ton téléphone ; l'ambiance démarre avec un écran « Joyeux anniversaire » et des ballons, jusqu'à ce que tu appuies sur Retour.
- **Historique** : la page d'infos (onglets Musique, Artiste(s), Historique) liste les titres des dernières sessions ; quand la Jam Party peut ajouter des chansons, OK met un titre à suivre ; un QR code le retrouve aussi sur Spotify.
- **Mode télécommande** : maintiens OK 3 secondes sur l'écran de la musique ; ◀ ▶ changent de titre et ▲ ▼ règlent le volume. Il peut s'activer seul 30 s après le lancement d'une musique (Réglages › Mode télécommande).
- **Réorganiser les services et les favoris** : Playlists › Réorganiser, OK pour saisir, les flèches pour déplacer.
- **Assombrir l'écran** : Affichage › un curseur pour baisser l'image le soir.
- **À suivre**, choix des pièces, mode économiseur d'écran, horloge quand rien ne joue, et un menu dessiné par l'app (elle te prévient si les sons système de la télé sont actifs, et comment les couper).

## Party games
La télé est le maître du jeu ; les joueurs rejoignent la partie en scannant un QR code avec leur téléphone (même Wi-Fi), sans appli à installer.
- **Jeux musicaux** : blind test (avec un podium clignotant), chaises musicales, n'oubliez pas les paroles, avec une playlist ou un album de n'importe lequel de tes services.
- **Quiz** avec catégories à cocher (culture générale, France, Québec, geek, pop), en français, anglais et espagnol.
- **Devine-moi** et **Dessine-moi**.
- **The Infiltrators** : un jeu à rôles cachés de 5 à 10 joueurs. Les rôles sont distribués en secret sur les téléphones, la table débat et vote, et les traîtres essaient de faire passer leurs cartes sans se faire démasquer. Deux thèmes sont fournis (*Les Consiglieri*, mafia des années 50 ; *Lutins & Leprechauns*, famille et Noël), et tu peux créer les tiens depuis un téléphone ou un ordinateur, à la main ou avec l'aide d'une IA.

The Infiltrators reprend la mécanique de [Secret Hitler](https://www.secrethitler.com), de Mike Boxleiter, Tommy Maranges, Max Temkin et Mac Schubert (Goat, Wolf & Cabbage), partagé sous licence CC BY-NC-SA 4.0. Les règles ont été réécrites, et les thèmes, textes et images sont originaux. Ni affilié ni approuvé par les auteurs de Secret Hitler.

## Installation
Télécharge `Pochette.apk` depuis la page Releases et installe-le sur la télé.
- Avec un ordinateur : active les options pour développeurs et le débogage USB / sans fil sur la télé, puis `adb connect IP_DE_LA_TELE` et `adb install Pochette.apk`.
- Sans ordinateur : envoie l'APK sur la télé avec une appli comme *Send Files to TV* et ouvre-le (autorise les installations depuis cette appli).

La télé et la Sonos doivent être sur le même réseau. Si aucune enceinte n'est trouvée, entre l'IP d'une enceinte dans Réglages › Plus › Avancé.

## Télécommande
| Touche | Action |
|---|---|
| ▲ / ▼ (menu fermé) | Changer de style d'affichage |
| Maintenir ◀ / ▶ | Reculer / avancer dans le morceau |
| OK, ◀ ou ▶ | Afficher les commandes et le menu |
| Retour (pendant la lecture) | Accueil des ambiances ; Retour encore quitte |

## Astuce : utilise les favoris Sonos
Pour Apple Music et les radios, ajoute tes playlists à **Mes favoris Sonos** dans l'appli Sonos, puis lance-les depuis Playlists ou une ambiance. Sonos met alors lui-même la musique en file d'attente : « À suivre » et le saut vers un titre fonctionnent partout de la même façon.

## Jam Party
Les invités connectés au même Wi-Fi scannent le QR code de la télé, cherchent une chanson et l'ajoutent : elle va dans la file Sonos, juste après le titre en cours. Le QR code peut rester à l'écran toute la soirée, en haut ou en bas à droite (Affichage).

- **Connecte tes services une seule fois** (Spotify, Deezer, Amazon Music, TIDAL, Qobuz), en scannant un QR code avec ton téléphone (Réglages › Tes services) : ils servent à Playlists et à la Jam Party. Aucun compte développeur n'est nécessaire.
- **Tes propres playlists et albums** de ces services apparaissent dans Playlists, sans devoir les ajouter aux favoris Sonos.
- **Apple Music** marche dans la Jam Party, mais Apple ne laisse pas Pochette lire tes playlists : le rond Apple Music regroupe ce que tu as ajouté à tes favoris Sonos.
- **Navidrome**, pour ceux qui ont leur propre serveur de musique à la maison : Pochette le trouve sur ton réseau, et tu entres une fois un nom et un mot de passe sur ton téléphone. Ses albums et playlists apparaissent alors dans Playlists, et tes invités peuvent chercher dans ta bibliothèque. Un compte réservé à Pochette, sans droits d'administrateur, est le plus sûr ; rends tes playlists publiques dans Navidrome pour que ce compte les voie. Rien à ajouter dans l'app Sonos.
- **Bibliothèque musicale** : si tu partages un dossier d'un ordinateur ou d'un NAS dans l'app Sonos, il apparaît tout seul dans Playlists (albums, artistes, playlists), et tes invités peuvent y chercher.
- À part Navidrome, le service doit déjà être ajouté à ton système Sonos. Pochette trouve ceux que tu as.
- La musique doit venir de la file Sonos, par exemple une playlist lancée depuis Playlists. L'ajout n'est pas possible quand la musique vient de l'app Spotify (Spotify Connect), d'une radio ou de la télé, ni quand l'UPnP est désactivé.
- YouTube Music n'est pas pris en charge.

## Titre suivant et pochettes
Pochette parle aussi à l'API websocket locale de ton enceinte (l'idée vient d'un commentaire Reddit), qui ouvre les favoris Spotify quand UPnP les refuse (certaines installations répondent l'erreur 804) et montre le titre suivant pendant Spotify Connect. Si Sonos ne donne pas de pochette pour ce titre, Pochette la cherche par artiste et titre sur Deezer, puis iTunes Search (voir `PRIVACY.md`).

## Compiler
```
sudo apt install openjdk-17-jdk aapt zipalign apksigner dalvik-exchange android-sdk-platform-23
./build.sh
```
`build.sh` crée une clé de signature (`pochette.keystore`) au premier lancement. Garde-la : une mise à jour ne s'installe par-dessus une ancienne version que si elle est signée avec la même clé.
Les vidéos d'ambiance de `res/raw/` ne sont pas sous licence GPL : elles viennent de Pixabay et gardent leur propre licence (voir `NOTICE.md`). Sans elles, l'app compile quand même et les ambiances affichent un dégradé.

## Organisation du code
Les sources sont dans `src/app/pochette/tv/` :
- `core/` préférences, traductions (`T`), état de la lecture, liste des ambiances, utilitaires
- `sonos/` `SonosClient` (UPnP/SOAP local), `SonosWs` et `WsWatch` (API websocket locale), `Discovery` et `SonosMdns` (recherche des enceintes), `Poller` (boucle d'état) avec `Covers`, `UpNext` et `WsMode` (pochettes, titres suivants, mode websocket seul), `MusicServices` et `Smapi` (recherche et ajout des chansons des services de musique), `Subsonic` (serveur Navidrome), `SonosLibrary` (bibliothèque musicale partagée dans l'app Sonos), `ServiceLists` (playlists personnelles des services autorisés), `SonosRadio`
- `media/` paroles (LRCLIB) et biographie de l'artiste
- `ui/` `NowPlayingView` (rendu), `MenuOverlay`, outils de dessin (`IdleScreen`, `DiscArt`, `RadioScene`, `Icons`, `Draw`), vues d'info et de partage, fond vidéo
- `theme/` fonds d'écran : `Themes`, `Scenes*`, `ThemePreview`
- `party/` jeux, pages pour téléphone, serveur de la Jam Party et page qui autorise les services de musique
- `menu/` contrôleurs de menu (ambiances, jeux, pièces, réglages, favoris)
- `MainActivity` relie le tout et aiguille les touches de la télécommande

## Sans affiliation
Pochette est un projet indépendant. Ni Sonos, ni Spotify, ni Apple, ni Deezer, ni Amazon, ni TIDAL, ni Qobuz, ni Navidrome, ni Google ne l'ont créée, approuvée, parrainée ou recommandée, et elle n'est affiliée à aucun d'eux. Sonos, Sonos Radio, Spotify, Apple Music, Deezer, Amazon Music, Fire TV, TIDAL, Qobuz, Navidrome, YouTube Music et Android TV, ainsi que leurs logos, sont des marques de leurs propriétaires. Ils servent seulement à dire avec quoi Pochette fonctionne ou non. Sonos s'appuie sur une API locale non officielle qui peut changer. Voir `NOTICE.md`. Code sous GNU GPL v3 (`LICENSE`), sauf les vidéos et les questions du quiz (voir `NOTICE.md`) : si tu distribues une version modifiée, tu dois en partager le code source sous la même licence. Copyright (C) 2026 Pochette contributors. Les versions publiées avant le 24 novembre 2026 (jusqu'à la 1.0.32) l'ont été sous licence MIT et le restent. Développé avec l'IA Claude.

## Crédits
Vidéos d'ambiance de [Pixabay](https://pixabay.com), sous la Pixabay Content License. Merci à leurs auteurs : Monk_Vadim, JusticeTran, LofiPlace, Joe_hackney, BackgroundsCHAIR, victorsteep, doktorkleinmusic, Girl_From_Nowhere, tramp963, Mohamed_hassan, dlabiebrzy et Pauline_17 (liens dans `NOTICE.md`). Les prévisions viennent d'[Open-Meteo](https://open-meteo.com).

Les questions du quiz viennent d'[Open Trivia DB](https://opentdb.com) (CC BY-SA 4.0), choisies et traduites en français et en espagnol, plus des questions geek originales. Les fichiers du quiz restent sous CC BY-SA 4.0, sauf les questions originales (voir `NOTICE.md`).

## Captures d'écran

<img src="docs/screenshots/Home_page.png" width="49%"> <img src="docs/screenshots/Soul_illustrated.png" width="49%">
<img src="docs/screenshots/Soul_with_controller.png" width="49%"> <img src="docs/screenshots/Cabin_screenshot.png" width="49%">
<img src="docs/screenshots/Ambience.png" width="49%"> <img src="docs/screenshots/Games.png" width="49%">
<img src="docs/screenshots/Karaoke.png" width="49%"> <img src="docs/screenshots/Quiz.png" width="49%">
<img src="docs/screenshots/Settings.png" width="49%">

## Vie privée
Pochette ne collecte aucune donnée. La météo demande à un service météo public le temps de ta ville ; voir [PRIVACY.md](PRIVACY.md).
