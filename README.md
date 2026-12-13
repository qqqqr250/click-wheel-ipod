<p align="center">
  <img src="docs/screenshot-home.png" width="320" alt="iPod home menu" />
  &nbsp;&nbsp;
  <img src="docs/screenshot-now-playing.png" width="320" alt="Now Playing" />
</p>

# iPod for Android

[![Latest release](https://img.shields.io/github/v/release/qqqqr250/click-wheel-ipod?display_name=tag&sort=semver)](https://github.com/qqqqr250/click-wheel-ipod/releases/latest)
[![License: MIT](https://img.shields.io/github/license/qqqqr250/click-wheel-ipod)](LICENSE)

A classic click-wheel iPod music player for Android — built with Kotlin and Jetpack Compose.

## Install

Download the signed APK from the [latest release](https://github.com/qqqqr250/click-wheel-ipod/releases/latest)
and open it on your phone (allow installing from this source when prompted). Android 8.0+ required.

## Features

- **Working click wheel** — drag around the ring to scroll, tap MENU / ◀◀ / ▶▶ / ▶❙❙, center button to select
- **Classic menus** — Music → Songs · Artists · Albums, Shuffle Songs, Now Playing, Settings
- **YouTube Music in the iPod** — search YouTube Music and stream tracks in-app (no account needed), or import public playlists with the official YouTube Data API
- **Plays your music** — reads songs from the device through MediaStore; no third-party libraries
- **Now Playing screen** — album art, progress bar, elapsed / total time, shuffle indicator
- **Volume by wheel** — turn the wheel on the Now Playing screen to change volume
- **Background playback** — notification with previous / play-pause / next, pauses when headphones unplug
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

### Importing a playlist (optional)

Playlists are imported with the official
[YouTube Data API v3](https://developers.google.com/youtube/v3) so the iPod can
show your own playlist order. Playing an imported track uses the same in-app
streaming path; **Open in YouTube Music** remains available as a fallback.

One-time setup:

1. Open the [Google Cloud Console](https://console.cloud.google.com/apis/credentials)
   and create (or select) a project.
2. Go to **APIs & Services → Library**, search for **YouTube Data API v3**, and enable it.
3. Go to **APIs & Services → Credentials → Create credentials → API key** and copy the key.
4. In the iPod: **YouTube Music → API Key**, paste the key, and tap **Save**.

The key is stored only on your device in the app's private preferences. It is sent
only to `googleapis.com` when importing a playlist. The app does not use OAuth.

To import:

1. In YouTube Music, open a playlist → **Share → Copy link**.
2. In the iPod: **YouTube Music → Import Playlist**, paste the link, and tap **Import**.
3. The playlist appears under **My Playlists**. Select **Play All** or any track
   to stream it in the iPod.

Only **public or unlisted** playlists can be imported. Private playlists require
Google sign-in (OAuth), which this app intentionally does not implement. Imported
playlists are cached on the device, so the list stays available offline; **Refresh**
updates it from YouTube.

**API key restriction (optional):** for extra safety, restrict the key to
**Android apps** and add package `com.ipod.player` plus the SHA-1 fingerprint of
the build you install (`keytool -list -v -keystore …`). Add both debug and release
fingerprints if you use both builds. API restriction to **YouTube Data API v3** is
also recommended.

### Playback diagnostics

If a track won't play, open **Settings → Playback Diagnostics**. The screen shows
the device, Android and System WebView versions plus a short log of the last
playback attempts. **Share** hands that report to any messaging or email app, so
a bug report needs no computer or `adb` cable. The log stays in memory only and
is never uploaded by the app.

A crash during launch is saved on the device. If the app starts again, the
Settings row says **Last launch crashed** and the same Share button includes the
stack trace.

## Build

The toolchain is installed locally in `~/toolchains` (JDK 17 + Android SDK, no root required).

```bash
source ./env.sh
./gradlew assembleDebug          # or: $GRADLE --no-daemon :app:assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`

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

APK output: `app/build/outputs/apk/release/app-release.apk`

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
