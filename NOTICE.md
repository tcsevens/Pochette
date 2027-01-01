# Third-party content and trademarks

The GNU GPL v3 (see `LICENSE`) covers the source code and the artwork drawn in code, from 24 November 2026 on. Versions published before that date (up to 1.0.32) were released under the MIT license and stay under it.
**It does not cover the ambiance videos or anything else listed below.**

## Ambiance videos (`res/raw/vid_*.mp4`)

The videos come from [Pixabay](https://pixabay.com). They remain under the
[Pixabay Content License](https://pixabay.com/service/license-summary/),
**not** under this project's license. They are included only as backgrounds of the app. They have been resized to
1080p, muted and re-encoded in H.265 (HEVC) to keep the app small. Do not extract them to redistribute them on their own.
Thanks to their authors for the beautiful footage. The videos come from Pixabay only.

| Ambiance | File | Source | Author and link |
|---|---|---|---|
| Chalet | `vid_chalet.mp4` | Pixabay | [LofiPlace](https://pixabay.com/fr/users/lofiplace-35873928/) |
| Coin du feu | `vid_coin_du_feu.mp4` | Pixabay | [Joe_hackney](https://pixabay.com/fr/users/joe_hackney-15024843/) |
| Bar jazz | `vid_jazz.mp4` | Pixabay | [BackgroundsCHAIR](https://pixabay.com/fr/users/backgroundschair-41858752/) |
| Pluie | `vid_pluie.mp4` | Pixabay | [JusticeTran](https://pixabay.com/fr/users/justicetran-45453295/) |
| Noël | `vid_noel.mp4` | Pixabay | [Monk_Vadim](https://pixabay.com/fr/users/monk_vadim-23253177/) |
| Automne | `vid_automne.mp4` | Pixabay | [Joe_hackney](https://pixabay.com/users/joe_hackney-15024843/) |
| Halloween | `vid_halloween.mp4` | Pixabay | [victorsteep](https://pixabay.com/users/victorsteep-9526460/) |

### Weather wallpapers

The weather ambiance uses seven more Pixabay videos, under the same Pixabay Content License and with the same conditions as above.

| Weather | File | Source | Author and link |
|---|---|---|---|
| Clear | `vid_beau_temps.mp4` | Pixabay | [dlabiebrzy](https://pixabay.com/users/dlabiebrzy-16788253/) |
| Clouds | `vid_nuages.mp4` | Pixabay | [Pauline_17](https://pixabay.com/users/pauline_17-5377239/) |
| Fog | `vid_brouillard.mp4` | Pixabay | [doktorkleinmusic](https://pixabay.com/users/doktorkleinmusic-5871510/) |
| Rain (day) | `vid_pluie_jour.mp4` | Pixabay | Anonymous author, [video page](https://pixabay.com/videos/ai-generated-porch-rain-rainy-day-211089/) |
| Rain (night) | `vid_pluie_nuit.mp4` | Pixabay | [tramp963](https://pixabay.com/users/tramp963-3529620/) |
| Storm | `vid_orage.mp4` | Pixabay | [Girl_From_Nowhere](https://pixabay.com/users/girl_from_nowhere-51917114/) |
| Snow | `vid_neige.mp4` | Pixabay | [Mohamed_hassan](https://pixabay.com/users/mohamed_hassan-5229782/) |

The cloud and fog images (`wx_*.png`) are drawn for this project.

If you fork this project, replace the videos with your own or keep these credits. The app also works without them
(the ambiances then show a plain gradient).

## Quiz questions

The "Pop & geek" quiz category uses questions from [Open Trivia DB](https://opentdb.com), released under the
[Creative Commons Attribution-ShareAlike 4.0 International licence](https://creativecommons.org/licenses/by-sa/4.0/).
They were selected, edited and translated into French and Spanish for this project (`res/raw/quiz_open_fr.txt` and `quiz_open_es.txt`, with the English
originals in `res/raw/quiz_open_en.txt`). These three files stay under CC BY-SA 4.0 (not GPL), except the original questions numbered 9001 and up, which follow the project license (GPL v3): if you reuse or adapt them,
credit Open Trivia DB, mention your changes and share them under the same licence.

## Fonts of « Les Consiglieri »

- `res/raw/lutins_title.ttf` is **Mountains of Christmas** Bold by Tart Workshop, unmodified, licensed under the
  Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0).
- `res/raw/consiglieri_serif.ttf` is a modified version of **Playfair Display** (bold italic instance of the variable font),
  Copyright 2017 The Playfair Display Project Authors (https://github.com/clauseggers/Playfair-Display). Because
  "Playfair Display" is a Reserved Font Name, the modified font is renamed **Consiglieri Display**. It is licensed under
  the [SIL Open Font License 1.1](https://openfontlicense.org) (not GPL); the font may be reused under that licence only.
- `res/raw/fraktur_title.ttf` is **UnifrakturMaguntia** Book by j. 'mach' wust, unmodified, licensed under the
  [SIL Open Font License 1.1](https://openfontlicense.org) (not GPL). Offered as a title font for themes.
- `res/raw/consiglieri_type.ttf` is **Special Elite** by Astigmatic (Brian J. Bonislawsky), licensed under the
  [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).

The TV app embeds both fonts and serves them to the phones on the local network for the game pages.

## Other

- **Weather** forecasts come from [Open-Meteo](https://open-meteo.com) (free for non-commercial use, data under CC BY 4.0). City names are looked up with its geocoding service.
- **Lyrics** are fetched at run time from [LRCLIB](https://lrclib.net) and belong to their rights holders. Nothing is
  stored or redistributed by this project; the feature can be turned off in the menu.
- **Biographies** shown on the info page come from Wikipedia and are available under CC BY-SA 4.0.
- **Music services** of Playlists and Jam Party (optional): songs are searched with the authorisation the owner of the TV gives, or through
  the public search of Deezer and Apple (iTunes Search API). Spotify, Apple Music, Deezer, Amazon Music, TIDAL, Qobuz and Navidrome are
  trademarks of their respective owners. This project is not affiliated with or endorsed by any of them.
  Their logos are shown in Playlists only to identify each service; the shapes of the Spotify, TIDAL, Deezer, Amazon Music and Apple Music ones come from
  [Simple Icons](https://simpleicons.org) (CC0 1.0).
- **Other names**: Sonos Radio, Fire TV, YouTube Music and Android TV are trademarks of their respective owners. This project is not
  affiliated with, sponsored by or endorsed by any of them, nor by Apple, Amazon or Google.
- **Sonos** is a trademark of Sonos, Inc. This project is not affiliated with or endorsed by Sonos. It uses the local
  UPnP interface that Sonos speakers expose on the home network, which is not an official or supported API.
