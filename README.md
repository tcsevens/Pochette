[Version française](README.fr.md)

# Pochette — a "now playing" screen for Sonos on Android TV

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/tcsevens)

Pochette fills your TV with what your Sonos is playing: cover art, title, artist, progress bar and optional synced lyrics.
It talks straight to your speakers on the local network. No account, no cloud. Plain Java, no Gradle, no AndroidX, Android 7+ (targets Android 16).
Tested on a Google TV Chromecast; interface in English, French and Spanish.

## Features
- **Guest Wi-Fi QR**: optional first step of the invitation screen (set the network once from your phone in Settings › Guests). Display › Guest Wi-Fi QR can also keep it as a small button in the menu that shows it full size.
- **Five display styles**: classic, illustrated (record, radio), lyrics, clean (the cover alone) and wallpaper only. Up/Down switches style.
- **Synced lyrics** from [LRCLIB](https://lrclib.net) (optional, can be turned off).
- **Ambiances**: one OK starts a playlist of your services or a Sonos favourite, the rooms, the volume and a wallpaper (looping video or drawn scene), with an optional wake-up volume ramp and sleep timer. Back during playback opens the ambiance home.
- **Weather mode**: a wallpaper that follows the weather and the time of day where you live (clear, clouds, rain, fog, storm, snow, sunset). Your city is typed once in Settings, or found from your approximate location (IP address). °C or °F, an optional weather card, and a demo that shows every background.
- **Kitchen timer**: alarm-clock icon at the far right of the bottom bar. Pick any duration from 1 to 240 minutes; the countdown shows above the bar in the last minute, and the chime plays on your Sonos speakers.
- **Volume**: arrows adjust it, one press mutes, a long press opens a per-room volume panel.
- **Back up and restore**: Settings › Backup and restore shows a QR code; from your phone, download a file with your ambiances and settings, or restore one. It holds no password and no music service authorisation.
- **Reorder ambiances**: Ambiances › Rearrange, OK to pick one up, arrows to move it. Hold OK on an ambiance to edit or delete it.
- **Guide**: a short in-app tour of the remote control, the menu, your services and Jam Party, with what is new on its last page (Settings › Guide).
- **Playlists**: your music services as circles (Spotify, Deezer, Amazon Music, Apple Music, TIDAL, Qobuz, Navidrome, your music library, Sonos Radio), each with your own playlists and albums, and your Sonos favourites underneath as a grid of covers. OK plays one in the rooms already playing, without touching volume, rooms or wallpaper. Set a service as default and Playlists opens straight on it.
- **Sonos Radio**: its stations in Playlists.
- **Jam Party**: guests scan a QR code and add songs to the Sonos queue from their phone, with Spotify, Apple Music, Deezer, Amazon Music, TIDAL, Qobuz or your own Navidrome server (see below).
- **Party games** with the TV as game master: music games, quiz, guess-the-word, draw-and-guess and **The Infiltrators**, a hidden-role game (see below).
- **Your own wallpapers**: send up to three videos (MP4/MOV or MKV, H.264 or HEVC, 720p to 4K) from your phone and name them.
- **Report a bug**: Settings › Advanced › "Log and report a bug…" shows a QR code. On your phone you get a report with the last journal lines (home identifiers such as IP addresses and Sonos IDs are masked), with a Copy button and a "Send by e-mail" button to pochette.support@gmail.com. Nothing is sent unless you send it yourself.
- **Works with UPnP off**: if UPnP is turned off in the Sonos app, Pochette finds the speakers by mDNS and uses the local websocket API instead (cover, controls, favourites, ambiances, rooms, games). Jam Party, the playlists of your services and the "What's playing now" menu need UPnP.
- **New Year's Eve**: on 31 December, banners one hour and ten minutes before midnight, a countdown in the last minute, then "Happy New Year" with fireworks (can be turned off in Settings › Interface).
- **Birthday ambiance**: type a name and an age from your phone; the ambiance starts with a "Happy birthday" screen with balloons, until you press Back.
- **History**: the info page (tabs Music, Artist(s), History) lists the last sessions' songs; when Jam Party can add songs, OK puts one next in the queue; a QR code also finds it on Spotify.
- **Remote mode**: hold OK for 3 seconds on the music screen; then ◀ ▶ change track and ▲ ▼ set the volume. Can turn itself on 30 s after music starts (Settings › Remote mode).
- **Rearrange services and favourites**: Playlists › Rearrange, OK to pick one up, arrows to move it.
- **Dim the screen**: Display › a slider to darken the picture at night.
- **Up next**, rooms picker, screensaver mode, clock when idle, and a menu drawn by the app (it warns you if the TV's system click sounds are on, and how to turn them off).

## Party games
The TV is the game master; players join with their phone by scanning a QR code (same Wi-Fi), no app to install.
- **Music games**: blind test (with a blinking winner podium), musical chairs, finish-the-lyrics, with a playlist or an album from any of your services.
- **Quiz** with categories you tick (general culture, France, Québec, geek, pop), in English, French and Spanish.
- **Guess-the-word** and **draw-and-guess**.
- **The Infiltrators**: a hidden-role game for 5 to 10 players. Roles are dealt in secret on the phones, the table debates and votes, and the traitors try to pass their cards without being caught. Two themes are included (*The Consiglieri*, 1950s mafia; *Elves & Leprechauns*, family and Christmas), and you can create your own from a phone or a computer, by hand or with the help of an AI.

The Infiltrators uses the mechanics of [Secret Hitler](https://www.secrethitler.com) by Mike Boxleiter, Tommy Maranges, Max Temkin and Mac Schubert (Goat, Wolf & Cabbage), shared under CC BY-NC-SA 4.0. The rules were rewritten and the themes, texts and pictures are original. Not affiliated with or endorsed by the authors of Secret Hitler.

## Install
Download `Pochette.apk` from the Releases page and install it on the TV.
- With a computer: enable Developer options and USB / wireless debugging on the TV, then `adb connect TV_IP` and `adb install Pochette.apk`.
- Without a computer: put the APK on the TV with an app such as *Send Files to TV* and open it (allow installs from that app).

The TV and the Sonos must be on the same network. If no speaker is found, enter a speaker's IP in Settings › More › Advanced.

## Remote control
| Key | Action |
|---|---|
| Up / Down (menu closed) | Change display style |
| Hold Left / Right | Seek in the track |
| OK, Left or Right | Show controls and menu |
| Back (during playback) | Ambiance home; Back again quits |

## Tip: use Sonos favourites
For Apple Music and radios, add your playlists to **My Sonos favourites** in the Sonos app, then start them from Pochette's Playlists or an ambiance. Sonos then queues the music itself, so "Up next" and skipping to a title work the same everywhere.

## Jam Party
Guests on the same Wi-Fi scan the QR code on the TV, search for a song and add it: it goes into the Sonos queue, right after the current track. The QR code can stay on screen all evening, at the top or bottom right (Display).

- **Connect your services once** (Spotify, Deezer, Amazon Music, TIDAL, Qobuz), by scanning a QR code with your phone (Settings › Your services): they serve both Playlists and Jam Party. No developer account is needed.
- **Your own playlists and albums** of these services appear in Playlists, without adding them to the Sonos favourites first.
- **Apple Music** works in Jam Party, but Apple doesn't let Pochette read your playlists: the Apple Music circle holds the ones you added to your Sonos favourites.
- **Navidrome**, for those who have their own music server at home: Pochette finds it on your network, and you enter a user name and password once on your phone. Its albums and playlists then appear in Playlists, and your guests can search your library. An account just for Pochette, without administrator rights, is the safest; make your playlists public in Navidrome so that this account can see them. Nothing to add in the Sonos app.
- **Music library**: if you share a folder of a computer or a NAS in the Sonos app, it appears by itself in Playlists (albums, artists, playlists), and your guests can search it.
- Apart from Navidrome, the service must already be added to your Sonos system. Pochette finds the ones you have.
- The music must play from the Sonos queue, for example a playlist started from Playlists. Songs can't be added while the music comes from the Spotify app (Spotify Connect), a radio or the TV, or when UPnP is off.
- YouTube Music is not supported.

## Next track and covers
Pochette also talks to your speaker's local websocket API (the idea came from a Reddit comment), which opens Spotify favourites when UPnP refuses them (some setups answer error 804) and shows the next track while Spotify Connect plays. If Sonos gives no cover for that track, Pochette looks it up by artist and title on Deezer, then iTunes Search (see `PRIVACY.md`).

## Build
```
sudo apt install openjdk-17-jdk aapt zipalign apksigner dalvik-exchange android-sdk-platform-23
./build.sh
```
`build.sh` creates a signing key (`pochette.keystore`) on first run. Keep it: updates only install over an older build signed with the same key.
The ambiance videos in `res/raw/` are not under the GPL license: they come from Pixabay and keep their own license (see `NOTICE.md`). Without them the app still builds and the ambiances show a gradient.

## Layout of the code
Sources live in `src/app/pochette/tv/`:
- `core/` preferences, translations (`T`), track state, ambiance list, helpers
- `sonos/` `SonosClient` (local UPnP/SOAP), `SonosWs` and `WsWatch` (local websocket API), `Discovery` and `SonosMdns` (finding speakers), `Poller` (state loop) with `Covers`, `UpNext` and `WsMode` (cover art, next tracks, websocket-only mode), `MusicServices` and `Smapi` (searching and queueing songs from the music services), `Subsonic` (Navidrome server), `SonosLibrary` (music library shared in the Sonos app), `ServiceLists` (own playlists of the authorised services), `SonosRadio`
- `media/` lyrics (LRCLIB) and artist bio
- `ui/` `NowPlayingView` (rendering), `MenuOverlay`, drawing helpers (`IdleScreen`, `DiscArt`, `RadioScene`, `Icons`, `Draw`), info/share views, video background
- `theme/` wallpapers: `Themes`, `Scenes*`, `ThemePreview`
- `party/` games, phone pages, the Jam Party server and the page that authorises the music services
- `menu/` menu controllers (ambiances, games, rooms, settings, favorites)
- `MainActivity` wires everything and routes remote-control keys

## Not affiliated
Pochette is an independent project. It was not made, approved, sponsored or endorsed by Sonos, Inc., Spotify, Apple, Deezer, Amazon, TIDAL, Qobuz, Navidrome or Google, and it is not affiliated with any of them. Sonos, Sonos Radio, Spotify, Apple Music, Deezer, Amazon Music, Fire TV, TIDAL, Qobuz, Navidrome, YouTube Music and Android TV, and their logos, are trademarks of their respective owners, used only to say what Pochette does or doesn't work with. Sonos relies on an unofficial local API that may change. See `NOTICE.md`. Code under the GNU GPL v3 (`LICENSE`), except the videos and the quiz questions (see `NOTICE.md`): if you distribute a modified version, you must share its source code under the same license. Copyright (C) 2026 Pochette contributors. Versions published before 24 November 2026 (up to 1.0.32) were released under the MIT license and stay under it. Developed with the Claude AI.

## Credits
Ambiance videos from [Pixabay](https://pixabay.com), under the Pixabay Content License. Thanks to their authors: Monk_Vadim, JusticeTran, LofiPlace, Joe_hackney, BackgroundsCHAIR, victorsteep, doktorkleinmusic, Girl_From_Nowhere, tramp963, Mohamed_hassan, dlabiebrzy and Pauline_17 (links in `NOTICE.md`). Weather forecasts come from [Open-Meteo](https://open-meteo.com).

Quiz questions come from [Open Trivia DB](https://opentdb.com) (CC BY-SA 4.0), selected and translated into French and Spanish, plus original geek questions. The quiz files stay under CC BY-SA 4.0, except the original questions (see `NOTICE.md`).

## Screenshots

<img src="docs/screenshots/Home_page.png" width="49%"> <img src="docs/screenshots/Soul_illustrated.png" width="49%">
<img src="docs/screenshots/Soul_with_controller.png" width="49%"> <img src="docs/screenshots/Cabin_screenshot.png" width="49%">
<img src="docs/screenshots/Ambience.png" width="49%"> <img src="docs/screenshots/Games.png" width="49%">
<img src="docs/screenshots/Karaoke.png" width="49%"> <img src="docs/screenshots/Quiz.png" width="49%">
<img src="docs/screenshots/Settings.png" width="49%">

## Privacy
Pochette collects no data. The weather feature asks a public weather service for your city's weather; see [PRIVACY.md](PRIVACY.md).
