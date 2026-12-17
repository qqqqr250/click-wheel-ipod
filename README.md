<p align="center">
  <img src="docs/screenshot-home.png" width="320" alt="iPod home menu" />
  &nbsp;&nbsp;
  <img src="docs/screenshot-now-playing.png" width="320" alt="Now Playing" />
</p>

# iPod for Android and iOS

[![Latest release](https://img.shields.io/github/v/release/qqqqr250/click-wheel-ipod?display_name=tag&sort=semver)](https://github.com/qqqqr250/click-wheel-ipod/releases/latest)
[![License: MIT](https://img.shields.io/github/license/qqqqr250/click-wheel-ipod)](LICENSE)

A classic click-wheel iPod music player — the Android app is built with Kotlin and Jetpack Compose, and there is a SwiftUI port for iPhone and iPad in [`ios/`](ios).

## Install

Download the signed APK from the [latest release](https://github.com/qqqqr250/click-wheel-ipod/releases/latest)
and open it on your phone (allow installing from this source when prompted). Android 8.0+ required.
After that, new versions can be installed from **Settings → Software Update**.

## Features

- **Working click wheel** — drag around the ring to scroll, tap MENU / ◀◀ / ▶▶ / ▶❙❙, center button to select
- **Classic menus** — Music → Cover Flow · Songs · Artists · Albums, Shuffle Songs, Now Playing, Settings
- **Cover Flow** — flip through album covers with reflections; choose the Original or Big layout
- **Split-screen previews** — artwork, track details or a short explanation of the highlighted setting beside the menu
- **Click-wheel sounds & vibration** — the mechanical tick as you scroll and press, with optional haptics
- **Device colors & themes** — Silver, Black, Blue, Pink or Green body with a Light or Dark screen, remembered across launches
- **Wheel that fits you** — Small / Medium / Large wheel and Low / Medium / High sensitivity
- **Screen Size** — Small / Medium / Large display so menus, text and artwork fit how you like
- **Playback modes** — Shuffle, Repeat Off / All / One and a Sleep Timer (15–60 minutes or end of track)
- **YouTube Music in the iPod** — search and stream tracks in-app with no account
- **Your playlists** — optionally sign in with Google to play the playlists already in your YouTube Music library
- **Plays your music** — reads songs from the device through MediaStore; no third-party libraries
- **Now Playing screen** — album art, progress bar, elapsed / total time, queue position, shuffle / repeat indicators
- **Volume by wheel** — turn the wheel on the Now Playing screen to change volume
- **Background playback** — notification with previous / play-pause / next, pauses when headphones unplug
- **Full-screen layout** — the iPod body stretches to the edges of the display by default (turn **Full Screen** off in Settings for the classic proportions)
- **Immersive mode** — hide Android's bars so the iPod fills the screen
- **Built-in tutorial** — a short guide to the wheel and menus, available again from Settings
- **In-app updates** — check GitHub, download the signed APK and install it in place without losing settings, playlists or Google sign-in
- **Real battery indicator** in the status bar
- **Exits like a device** — MENU and the Android back button walk back through menus

## Controls

| Wheel part | Action |
| --- | --- |
| Center button | Select / play-pause on Now Playing |
| MENU (top) | Go back one menu |
| ◀◀ / ▶▶ (left / right) | Previous / next track |
| ▶❙❙ (bottom) | Play / pause |
| Drag the ring | Scroll lists; adjust volume on Now Playing |

## Settings

**Settings → Shuffle** applies to every queue you start; **Shuffle Songs** on
the main menu always shuffles.

**Repeat** can be Off, All or One. **Sleep Timer** stops playback after 15, 30,
45 or 60 minutes, or at the end of the current song, even while the screen is
off.

**Cover Flow** switches between the Original angled row and a Big layout.
**Split Screen** shows artwork, track details or help for the highlighted
setting in a panel beside the menu.

**Screen Size** makes the iPod's display window, and the menus, text and
artwork inside it, smaller or larger. **Click Wheel Size** and **Wheel
Sensitivity** adjust the wheel, and **Vibrate**
adds haptics alongside the click sounds. **Full Screen** stretches the iPod
body to the edges of the display; turn it off to keep the classic proportions
with a backdrop around the body. **Immersive Mode** hides Android's status and
navigation bars.

**Show Tutorial** replays the four-step guide. **About** shows the version,
source code and license, and **Reset Settings** returns the appearance and
playback options to their defaults without touching your music or YouTube
Music sign-in.

**Software Update** checks GitHub for a newer signed release, shows its notes,
downloads it and opens Android's installer. It installs over the existing app,
so settings, imported playlists and the Google session are kept.

<p align="center">
  <img src="docs/screenshot-settings.png" width="320" alt="Settings with split-screen help" />
</p>

## YouTube Music

YouTube Music has no public playback API, so the iPod uses the same public
InnerTube endpoints the web player uses. Search and playback work **without an
account**: the app requests a direct audio stream and plays it in the normal
Now Playing screen. Nothing is downloaded or kept on the device, and each track
resolves a fresh URL when it starts.

Playback is best-effort. Some tracks are restricted (age-gated, region-locked,
private, or bot-checked), and YouTube can change the endpoints at any time. When
a track can't be played, the iPod offers **Open in YouTube Music** so the official
app can try instead.

Search, playlist links, API keys, loading progress and messages all stay inside
the iPod's screen instead of opening modal pop-up dialogs. Text is typed on an
in-app keyboard drawn inside the display (tap keys, with Shift and 123 symbol
layouts, then Done to return to the click wheel actions), so the system
keyboard never covers the iPod.

On current devices the app streams through the same protected player path as the
YouTube Music website, which keeps more tracks playable and survives YouTube's
bot checks. This needs an up-to-date **Android System WebView** (Chrome 100 or
newer, which every supported phone has through Play Store updates). On older
WebViews the app automatically uses the simpler direct-stream path instead.

<p align="center">
  <img src="docs/screenshot-youtube.png" width="320" alt="YouTube Music menu" />
</p>

### Search and play

1. Open **YouTube Music → Search**.
2. Type a song or artist and tap **Search**.
3. Pick a result. It streams in the iPod; previous / next move through the results.

<p align="center">
  <img src="docs/screenshot-youtube-search.png" width="280" alt="YouTube Music search results" />
  <img src="docs/screenshot-youtube-playing.png" width="280" alt="Streaming a YouTube Music track" />
</p>

No API key is needed for search or playback.

### Your playlists (optional sign-in)

**YouTube Music → Your Playlists** can show the playlists from your own library,
including private ones. Tap it and sign in with Google in the page that opens;
the app then reads the same private web endpoints the Music site uses. There is
no Google Cloud project and no API key.

The Google session cookies stay in the app's private storage and are only sent
to `music.youtube.com`; only YouTube-scoped cookies are included, never the
google.com account cookies, and requests use YouTube's current combined
SAPISIDHASH/SAPISID1PHASH/SAPISID3PHASH authorization. **Sign Out** on the
playlists screen deletes them. Search and playback keep working without signing
in at all.

If Google ever rejects the saved session, the iPod re-reads the fresh cookies
from the sign-in session and retries once before showing **Sign in again**. It
keeps the cookies and the playlists already loaded, so a temporary hiccup does
not erase the login or the list; **Refresh** can simply be tried again. The
cookies are only deleted when you tap **Sign Out**.

The app never receives your password: it is entered on Google's own HTTPS page
inside the sign-in window and goes straight to Google. The app has no code that
reads that page or logs credentials, and the saved session is excluded from
Android cloud backups and phone-to-phone transfers.

Imported public playlists from older versions still appear under **Imported
Playlists** and play normally.

### Playback diagnostics

If a track won't play, open **Settings → Playback Diagnostics**. The screen shows
the device, Android and System WebView versions plus a short log of the last
playback attempts. **Share** hands that report to any messaging or email app, so
a bug report needs no computer or `adb` cable. The log stays in memory only and
is never uploaded by the app.

A crash during launch is saved on the device. If the app starts again without
an update in between, the Settings row says **Last launch crashed** and the
same Share button includes the stack trace.

## Updates

Open **Settings → Software Update**, or the Software Update row that appears on
the home menu when a newer release is found. The app checks the latest GitHub
release, shows its notes, downloads `ipod-<version>.apk` and hands it to
Android's installer. Before installing, the APK is checked: it must be the same
app, a newer versionCode, and signed with the same key as the installed build.

Because this is an in-place update — same package, same signing key — Android
keeps all app data: settings, imported playlists and the Google session. The app
also flushes its cookie jar and preferences before opening the installer, and
removes the downloaded APK from the cache after the update or on the next
launch. On startup the saved session and WebView cookies are kept in sync, so
if either copy is missing it is restored from the other and the Google login
stays signed in.

Android may ask you to allow **install unknown apps** for the iPod the first
time; the app offers to open that setting and continues when you come back.

## iOS version

The native iOS port lives in [`ios/`](ios) and uses Swift and SwiftUI (iOS 16+).
It brings over the classic iPod experience:

- **Click wheel & menus** — drag the ring to scroll, press MENU / ◀◀ / ▶▶ / ▶❙❙ and the centre button; classic Music menus, Now Playing and Cover Flow (Original / Big)
- **Themes & device colours** — Silver, Black, Blue, Pink and Green bodies with Light or Dark screens, wheel size/sensitivity, screen size, split-screen previews, Full Screen and Immersive Mode
- **Settings & tutorial** — click-wheel sounds, haptics, shuffle, repeat, sleep timer, first-run tutorial and reset settings
- **Local music** — reads songs from the system Music library (MediaPlayer) and plays them with background audio and lock-screen controls
- **YouTube Music** — public search and streaming in the iPod with no account, with an in-app keyboard and no pop-up dialogs
- **Optional Google sign-in** — sign in through an in-app page to play the playlists in your own YouTube Music library; cookies live in the Keychain (this-device-only) and are only sent to YouTube Music hosts. Imported public playlists keep working without an account
- **Playback diagnostics** — an in-screen log with a system Share button

### Build and run on iOS

The Xcode project is `ios/iPod.xcodeproj` (scheme **iPod**, bundle id `com.ipod.player`). It uses synchronized folders, so new files added under `ios/iPod` are picked up automatically.

1. Open `ios/iPod.xcodeproj` in **Xcode 16 or later** on a Mac.
2. Select the **iPod** target → Signing & Capabilities, choose your Apple Developer team and, if needed, change the bundle identifier to one you own.
3. Connect an iPhone or iPad running **iOS 16 or later** (or pick a simulator), then press **Run**.
4. To make an installable build: **Product → Archive**, then **Distribute App** (Development, Ad Hoc, TestFlight/App Store). An unsigned simulator build needs no team. Building from the command line also works:

```bash
xcodebuild -project ios/iPod.xcodeproj -scheme iPod \
  -configuration Release -destination 'generic/platform=iOS' \
  -archivePath build/iPod.xcarchive archive
```

**Status:** this port was written on Linux, where no Swift compiler or Xcode is available, so it has **not been compiled or tested yet**. Treat the first Xcode build as unverified; small compiler or runtime fixes may be needed on the Mac.

### iOS limitations

- **Updates** — iOS does not allow an app to download and install its own update. **Settings → Software Update** checks GitHub for releases tagged `ios-*` or carrying an `.ipa` asset and opens the release page; install the new build over the old one via Xcode, TestFlight or the App Store, which keeps settings, imported playlists and the Keychain sign-in. The in-place APK updater is Android-only.
- **YouTube playback** — tracks stream from direct audio URLs resolved through YouTube's InnerTube player. The SABR / WebView token fallback used on Android is not ported, so some tracks may refuse to stream and show an in-screen notice with an option to open YouTube Music instead.
- **Google sign-in** — the sign-in page runs in an in-app `WKWebView`. Google may reject embedded browsers for some accounts ("This browser or app may not be secure"). Search, streaming and imported playlists never require sign-in.

## Build

The toolchain is installed locally in `~/toolchains` (JDK 17 + Android SDK, no root required).

```bash
source ./env.sh
./gradlew assembleDebug          # or: $GRADLE --no-daemon :app:assembleDebug
```

APK output: `app/build/outputs/apk/debug/ipod-<version>-debug.apk`

### Release build

Release builds are signed when signing details are present in `local.properties`
(which is git-ignored — the keystore itself is never committed):

```properties
RELEASE_STORE_FILE=/absolute/path/to/keystore.jks
RELEASE_STORE_PASSWORD=…
RELEASE_KEY_ALIAS=…
RELEASE_KEY_PASSWORD=…
```

```bash
source ./env.sh
./gradlew assembleRelease
```

APK output: `app/build/outputs/apk/release/ipod-<version>.apk`

## Run on your phone

1. On the phone: Settings → About phone → tap *Build number* 7× to enable developer options.
2. Settings → Developer options → enable **USB debugging**.
3. Connect the phone by USB, accept the debugging prompt, then:

```bash
source ./env.sh
./run.sh          # builds, installs and launches on the connected device
```

## Run in the emulator

An Android 11 (API 30) AVD named `ipod30` is already set up:

```bash
./tools/start-emulator.sh     # windowed emulator, first boot takes a few minutes
./run.sh                      # install and launch
```

Demo audio (three short tones) can be generated and pushed with:

```bash
python3 tools/make_demo_music.py /tmp/demo-music
adb push /tmp/demo-music/. /sdcard/Music/
adb shell content call --uri content://media --method scan_volume --arg external_primary
```

## Notes

- On first launch the app asks for music access (`READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE`).
- Songs come from the system media library, so music must be on the device
  (copy files into the phone's Music folder). YouTube Music tracks stream over the network instead.
- Minimum Android version: 8.0 (API 26). Target: Android 15 (API 35).
- Everything runs on built-in Android APIs: `MediaStore` for the library,
  `MediaPlayer` for playback, a foreground service for background audio.
- YouTube streaming is unofficial and unauthenticated. It may stop working if
  YouTube changes its endpoints, and some tracks may require the official app.

## License

[MIT](LICENSE)
