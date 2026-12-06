[Version française](README.fr.md)

# Pochette — a "now playing" screen for Sonos on Android TV

Pochette fills your TV with what your Sonos is playing: cover art, title, artist, progress bar and optional synced lyrics.
It talks straight to your speakers on the local network. No account, no cloud. Plain Java, no Gradle, no AndroidX, Android 7+ (targets Android 16).
Tested on a Google TV Chromecast; interface in English, French and Spanish.

## Features
- **Guest Wi-Fi QR**: optional first step of the invitation screen (set the network once from your phone in Settings › Advanced › Guests). Display › Guest Wi-Fi QR can also keep it in a corner of the screen, or as a small button in the menu that shows it full size.
- **Five display styles**: classic, illustrated (record, radio), lyrics, clean (the cover alone) and wallpaper only. Up/Down switches style.
- **Synced lyrics** from [LRCLIB](https://lrclib.net) (optional, can be turned off).
- **Ambiances**: one OK starts a Sonos favourite (playlist), the rooms, the volume and a wallpaper (looping video or drawn scene), with an optional wake-up volume ramp and sleep timer. Back during playback opens the ambiance home.
- **Weather mode**: a wallpaper that follows the weather and the time of day where you live (clear, clouds, rain, fog, storm, snow, sunset). Your city is typed once in Settings, or found from your approximate location (IP address). °C or °F, an optional weather card, and a demo that shows every background.
- **Kitchen timer**: alarm-clock icon at the far right of the bottom bar. Pick any duration from 1 to 240 minutes; the countdown shows above the bar in the last minute, and the chime plays on your Sonos speakers.
- **Volume**: arrows adjust it, one press mutes, a long press opens a per-room volume panel.
- **Back up and restore**: Settings › Backup and restore shows a QR code; from your phone, download a file with your ambiances and settings, or restore one. It holds no password and no Spotify connection.
- **Reorder ambiances**: pick one up with OK, move it with the arrows.
- **Guide**: a short in-app tour of the remote control and the menu (Settings › Guide).
- **Favourites**: play a Sonos favourite or playlist in the rooms already playing, without touching volume, rooms or wallpaper.
- **Games with the TV as game master**: blind test (with a blinking winner podium), musical chairs, finish-the-lyrics, quiz with tick-box categories (general culture, France, Québec, geek, pop; French, English and Spanish), guess-the-word, draw-and-guess, and **The Infiltrators**, a hidden-role game with themes (see below). Phones join by QR code on the same Wi-Fi.
- **Your own wallpapers**: send up to three videos (MP4/MOV or MKV, H.264 or HEVC, 720p to 4K) from your phone and name them.
- **Report a bug**: Settings › Advanced › "Log and report a bug…" shows a QR code. On your phone you get a report with the last journal lines (home identifiers such as IP addresses and Sonos IDs are masked), with a Copy button and a "Send by e-mail" button to pochette.support@gmail.com. Nothing is sent unless you send it yourself.
- **Works with UPnP off**: if UPnP is turned off in the Sonos app, Pochette finds the speakers by mDNS and uses the local websocket API instead (cover, controls, favourites, ambiances, rooms, games). Only the "What's playing now" menu needs UPnP.
- **New Year's Eve**: on 31 December, banners one hour and ten minutes before midnight, a countdown in the last minute, then "Happy New Year" with fireworks (can be turned off in Settings › Interface).
- **Birthday ambiance**: type a name and an age from your phone; the ambiance starts with a "Happy birthday" screen with balloons, until you press Back.
- **History**: the info page (tabs Music, Artist(s), History) lists the last sessions' songs; with Spotify, OK puts one next in the queue, otherwise a QR code finds it on Spotify.
- **Rearrange favourites**: Favourites › Rearrange, OK to pick one up, arrows to move it.
- **Dim the screen**: Display › a slider to darken the picture at night.
- **Shared queue** (optional, needs Spotify): guests add a song from their phone.
- **Up next**, rooms picker, screensaver mode, clock when idle, and a menu drawn by the app (it warns you if the TV's system click sounds are on, and how to turn them off).

## The Infiltrators (hidden-role game)
A social deduction game for 5 to 10 players, in the spirit of Secret Hitler and Werewolf. The TV is the board and the game master; each player uses their phone (QR code, same Wi-Fi) to see their secret role and to vote.

**Sides.** Most players are loyal. The traitors are fewer, know each other, and hide a leader. Roles are dealt in secret on the phones, then an eyes-closed ritual lets the traitors recognise each other (with 7 or more players, the traitors' leader keeps their eyes shut).

**A round.**
1. The leader of the round proposes a second for this round.
2. The table talks, then everyone votes Yes or No on their phone. The votes are shown together on the TV.
3. If the vote fails, the leadership moves on. After 3 failed votes in a row, the top card of the deck is played.
4. If it passes, the leader draws 3 cards, discards one in secret and passes two to the second, who plays one. Nobody may show their cards: you can tell the truth… or lie.

**Powers.** Some traitor spaces give the leader a power: look at a player's side, see the next 3 cards, choose the next leader, or eliminate a player. Once 5 traitor cards are down, the pair can agree on a joint refusal (veto) to destroy both cards.

**Winning.**
- The loyal side wins with 5 loyal cards played, or by eliminating the traitors' leader.
- The traitors win with 6 traitor cards played, or if their leader is elected second once 3 traitor cards are down.

**Themes.** Two themes come with the app: *The Consiglieri* (1950s mafia) and *Elves & Leprechauns* (family, Christmas). A theme changes the names, texts, colours, fonts and pictures, never the rules. Games › The Infiltrators › Themes shows a QR code: on a phone or a computer you can import or export `.infiltrators` files, and create your own theme by hand or with the help of an AI (ChatGPT, Claude, Gemini) that writes the texts and the image prompts. Themes stay on the TV.

The Infiltrators uses the mechanics of [Secret Hitler](https://www.secrethitler.com) by Mike Boxleiter, Tommy Maranges, Max Temkin and Mac Schubert (Goat, Wolf & Cabbage), shared by its authors under CC BY-NC-SA 4.0. The rules were rewritten from scratch and the themes, texts and pictures are original. Not affiliated with or endorsed by the authors of Secret Hitler.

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
The most reliable way to play music is to add your playlists (Spotify, Apple Music, radios) to **My Sonos favourites** in the Sonos app, then start them from Pochette's Favourites or an ambiance. Sonos then queues the music itself, so "Up next" and skipping to a title work the same everywhere.

## Spotify (optional)
Favourites and the next track work without any Spotify account: Pochette also talks to your speaker's local websocket API (the idea came from a Reddit comment), which opens Spotify favourites when UPnP refuses them (some setups answer error 804) and shows the next track while Spotify Connect plays. If Sonos gives no cover for that next track, Pochette looks it up by artist and title on Deezer, then iTunes Search (see `PRIVACY.md`).

For a longer "up next" list and the shared queue (guests search and add songs), create an app on the [Spotify developer dashboard](https://developer.spotify.com/dashboard), then Settings › More › Spotify and follow the phone page. Pochette uses your own Client ID; the Spotify Web API needs a Premium account.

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
- `sonos/` `SonosClient` (local UPnP/SOAP), `SonosWs` and `WsWatch` (local websocket API), `Discovery` and `SonosMdns` (finding speakers), `Poller` (state loop) with `Covers`, `UpNext` and `WsMode` (cover art, next tracks, websocket-only mode)
- `spotify/` Web API client and the phone-based setup flow
- `media/` lyrics (LRCLIB) and artist bio
- `ui/` `NowPlayingView` (rendering), `MenuOverlay`, drawing helpers (`IdleScreen`, `DiscArt`, `RadioScene`, `Icons`, `Draw`), info/share views, video background
- `theme/` wallpapers: `Themes`, `Scenes*`, `ThemePreview`
- `party/` games, phone pages and the shared queue server
- `menu/` menu controllers (ambiances, games, rooms, settings, favorites)
- `MainActivity` wires everything and routes remote-control keys

## Not affiliated
Independent project, not affiliated with Sonos, Inc. or Spotify AB. Sonos and Spotify are trademarks of their owners, named here only to say what Pochette works with. Sonos relies on an unofficial local API that may change. See `NOTICE.md`. Code under the GNU GPL v3 (`LICENSE`), except the videos and the quiz questions (see `NOTICE.md`): if you distribute a modified version, you must share its source code under the same license. Copyright (C) 2026 Pochette contributors. Versions published before 24 November 2026 (up to 1.0.32) were released under the MIT license and stay under it. Developed with the Claude AI.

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
