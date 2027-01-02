# Privacy Policy

**Pochette** is a free, open-source Android TV app that shows what your Sonos speakers are playing.
Last updated: December 27, 2026.

**Short version:** Pochette has no account, no analytics, no advertising and no server of its own.
The developer does not collect, receive or store any data about you.

## What the app does with your data

### On your local network (never leaves your home)
- Pochette talks directly to your Sonos speakers on your local network to read what is playing and to control playback.
- When you use the party games, Jam Party or the setup pages, the app runs small web servers on your TV so that
  phones on the same Wi-Fi network can connect (by QR code). This traffic stays on your local network.
- Settings, your favourites, your game scores and the videos you add are stored only on your TV, in the app's private storage.
- A small error log (at most 256 KB) is kept in the app's private storage to help diagnose crashes. It is never sent anywhere on its own. Settings › Advanced › "Log and report a bug…" can show a redacted copy of it on your phone (IP addresses, Sonos household and speaker IDs and serial numbers are masked); it leaves your devices only if you copy it or press "Send by e-mail" yourself, which opens your e-mail app addressed to pochette.support@gmail.com.

### Requests sent to the Internet
Only these, and only when the related feature is used:

| Service | Why | What is sent |
|---|---|---|
| [LRCLIB](https://lrclib.net) | Synced lyrics (can be turned off in the menu) | The title, artist, album and duration of the current track |
| [Wikipedia](https://www.wikipedia.org) | Artist biography on the info page | The artist name, as a search query |
| [Deezer](https://developers.deezer.com) and [iTunes Search](https://performance-partners.apple.com/search-api) | Cover of the next track, only when your speaker plays through Spotify Connect and gives no picture | The artist name and track title, as a search query (iTunes only if Deezer finds nothing) |
| [Open-Meteo](https://open-meteo.com) | Weather mode and weather card | The latitude and longitude of your city (or of your approximate location), no name or account |
| [ipwho.is](https://ipwho.is), then [ipapi.co](https://ipapi.co) if the first fails | Finding your approximate location for the weather, only when you have not typed a city | Your IP address, as any website receives it; only the approximate position it returns is kept, on your TV |
| [Deezer](https://developers.deezer.com) and [iTunes Search](https://performance-partners.apple.com/search-api) | Jam Party: searching Deezer and Apple Music, only for the ones you switched on | The words a guest types in the search |
| Spotify, Amazon Music, TIDAL, Qobuz, and Deezer if you connect it | Jam Party: searching the services you authorised. Playlists: showing your own playlists and albums | The words a guest types in the search, the authorisation the service gave you, the identifier of your Sonos system and the serial number of one of your speakers; see below |
| Your own Navidrome server | Its albums, playlists and covers in Playlists, and searching it in Jam Party | The user name you entered, an access key made from your password, and the words a guest types in the search; see below |
| Sonos Radio | Its stations in Playlists | A request for the list of stations, with the serial number of one of your speakers and, where the service asks for it, the identifier of your Sonos system |

These services have their own privacy policies and receive your IP address like any website would.
The developer of Pochette does not operate them and does not receive this data.

### Your content services (optional)
They are used by Playlists and by Jam Party. Jam Party lets your guests search for a song and add it to your Sonos queue. Apple Music and Deezer are searched through their
public search pages, without any account. For Spotify, Amazon Music, TIDAL and Qobuz, you authorise Pochette once: a QR code opens
the service's own page on your phone, and you sign in there. Pochette never sees your password. Deezer can be connected
the same way, only to show your own playlists and albums.
The authorisation the service returns is stored only on your TV and is left out of the backup file. It is used only to search for
songs, and to show your own playlists and albums on your TV. Their names are not stored, except the ones you choose as the music of an ambiance or a game. You can remove it at any time in the settings ("Forget the authorisations"), and from your account page at the service.
Your guests give no name and no account: only the words they search for are sent.

Up to version 1.3.9, Pochette could be linked to a Spotify developer app of your own. This link no longer exists, and the update
erases its Client ID and tokens from your TV.

### Your own music server (optional)
If you choose Navidrome in the settings, your TV looks for it by asking the devices of your home network on port 4533. You enter
the address, a user name and a password on a page served by your TV. The password is not kept: the TV stores the address, the user
name and an access key made from the password. To play a song, your speakers receive its address on your server, which holds this
user name and key; it stays in the Sonos queue until the queue is replaced. An account just for Pochette, without administrator
rights, is therefore the safest. The key is left out of the backup file and of the log. "Forget the authorisations" removes it from
the TV; changing the password of that account in Navidrome makes the key useless everywhere.

The music library you share in the Sonos app is read and searched through your speakers, inside your home network: nothing is sent elsewhere.

## What the app does not do
- It does not use analytics, crash-reporting services, advertising or trackers.
- It does not access your contacts, camera, microphone, GPS or files. For the weather, if you do not type a city, it uses an approximate location worked out from your IP address (see above), never your GPS.
- It does not sell or share your data. There is no data to sell: the developer receives none.

## Permissions
- **Internet and network state**: to reach your speakers, LRCLIB, Wikipedia, Deezer, iTunes Search, the weather services and the music services you connect.
- The app does not change any system setting. If the TV's system click sounds are on, it only shows a tip explaining how to turn them off.

## Children
Pochette is not directed at children and does not knowingly collect any personal information.

## Changes
If this policy changes, the new version will be published in this repository with an updated date.

## Contact
Open an issue at <https://github.com/tcsevens/Pochette/issues> or write to pochette.support@gmail.com.

*Sonos, Sonos Radio, Spotify, Apple Music, Deezer, Amazon Music, Fire TV, TIDAL, Qobuz, Navidrome, YouTube Music and Android TV, and their logos, are trademarks of their respective owners. Pochette is an independent project. It was not made, approved, sponsored or endorsed by Sonos, Spotify, Apple, Deezer, Amazon, TIDAL, Qobuz, Navidrome or Google, and it is not affiliated with any of them.*
