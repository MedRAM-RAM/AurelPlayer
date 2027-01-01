# Aurel Player

**Latest release** [3.0.3](https://github.com/MedRAM-RAM/AurelPlayer/releases/latest) brings the new title pages, the Stage look and a connection to YtsTor. The beta 3.0.34 shows skip buttons, chapters and seek pictures for videos from Aurelio.

Stable Downloader addresses starting with 2.14.3

- [Android TV (armeabi-v7a)](https://github.com/MedRAM-RAM/AurelPlayer/releases/latest/download/AurelPlayer-tv.apk)
- [Phone (arm64)](https://github.com/MedRAM-RAM/AurelPlayer/releases/latest/download/AurelPlayer-phone.apk)
- [Universal fallback for other TVs](https://github.com/MedRAM-RAM/AurelPlayer/releases/latest) — choose the file ending in `-universal.apk`.

The same addresses follow each stable release. Beta builds leave them unchanged. New and returning users see the experimental player notice once on first launch of 2.14.3.

An Android player for the Aurel (Jellyfin) library: sign in with an Aurel link, address and password, or Quick Connect,
browse your libraries, and play with ExoPlayer + FFmpeg, gestures, subtitles and segment skipping.

Companion app: [Aurel Server](https://github.com/MedRAM-RAM/Aurel).

## Language and feedback

The globe on the sign-in page and Settings → Appearance → App language offer the same choices as Aurel Server.
Choose the device language, English, العربية, Deutsch, Español, Français, हिन्दी, বাংলা, Bahasa Indonesia, 日本語, Português, Русский or 简体中文.
On both phones and televisions, the app follows the device language by default and falls back to English when that language is not supported. The new translations use the Server vocabulary and machine-assisted translations of Player-specific text.

Use **Share feedback** on the sign-in page or at the top of Settings to suggest a change or report a problem.
The draft stays on this device until sent. The form shows the device and app information included with the message.
Do not paste credentials, private links or API keys. Feedback is independent of usage statistics.

## Android TV and Google TV

![Aurel Player on the TV launcher](docs/tv-banner.png)

Open Aurel Player from the TV home screen. Use the arrow keys to move and press OK to select. Hold OK on a title for its quick menu.

- During playback, OK pauses and shows the controls. With the pause and seek buttons in the middle (Settings → Appearance → Player) it shows them first.
- Press left or right to seek when the controls are hidden or the timeline is focused. The video loads when you stop pressing.
- While the controls are hidden, OK skips an intro or starts the next episode when that is offered.
- Press Back to close a panel, hide the controls, or leave playback.

- Press Menu for playback tools, Captions for subtitles or Audio Track for languages. Channel up/down jump to the next/previous chapter.
- The app follows the TV's language by default (or English if unsupported). The sign-in page and Settings → Appearance have the other languages.
- On a box that displays the phone layout, choose Settings → Appearance → TV and remote mode → TV or TV Box. Automatic detection remains the default.
- On a television, Back leads from anywhere on a page to the menu with Home, Search, Favorites and Settings, and from there out of the app.

## The look of the app

**Settings → Appearance → Interface** shows the app in small and changes it by picture: the look (Classic or Stage), how libraries list their titles, the size of the cards,
the navigation bar and the background. The first background takes its color from the artwork. The looks share every page and differ only in the home page, the playback page, the font and the colors.
Stage puts the picture of a title across the screen with the posters below it. On a television the navigation stands at the top, on the right or on the left.

**Settings → Appearance → Movie and series pages** has two layouts. Cover looks like a magazine: the title's logo lies across the edge of the picture, over a solid colour taken from it, with the ratings as large numbers. Poster looks like a cinema poster: the year, the logo, the ratings, Play, and the names of the cast and crew, each of which opens that person's page. Both show the ratings of TMDB and Rotten Tomatoes from your server, and IMDb's too on Aurel Server.

On an episode page, scroll down to browse other episodes. Select a season above the list or use **More → Seasons** on Stage television and wide screens.
The play button at the top continues to play the episode you opened.

## The player's look

Settings → Appearance → Player shows the player itself in small and changes it: first one of two designs (plain buttons, or logos)
and whether the settings while playing open as a panel or as reels, then piece by piece: whether the title shows its logo, its name or both, and where, how large and in which font; the
thickness, ends and color of the timeline and the shape and size of its head; which times are shown, how large and where; the buttons and the darkening behind them.

## Playback tools

Go to Player options → Playback tools to select chapters or episodes, set a sleep timer, repeat a segment, adjust sound, crop the picture or customize shortcuts. The advanced layout scrolls horizontally. A server with Trickplay images enables thumbnail previews and automatic cropping.

The default engine is ExoPlayer with FFmpeg audio. Direct files can also use MPV on Android 8 or newer. Automatic mode tries MPV for styled or bitmap subtitle tracks and can retry an ExoPlayer error. The MPV picture panel includes color, scaling and screenshot controls. Choosing background audio overrides automatic picture in picture. The mini player can be opened separately while browsing the library.

## Subtitles and intros

An added subtitle is compared with the sound of the film and moved to the right time at once; the timing panel shows what was done and
moves it by hand. Nothing changes when the right time is not certain. Intros and credits that the server has not marked are found by comparing the sound
of neighbouring episodes. The server only sends the sound for this, and everything is worked out on the device. Both have a switch in Settings, and
`docs/DECISIONS.md` tells how they work and how they were tried.

## People

With Aurel Server 5.4.01 on the same phone, the sign-in page shows who has an account there; one tap signs in. Whoever comes in through somebody's link
is asked who will watch, and can go on with an account and a watch history of their own. Settings → Account and watch history has the rest: saving nothing
on this device, switching between people, and going on with an account of one's own later.

## Usage statistics

While it is on screen the app reports anonymous numbers every 5 minutes, under a random id made for this alone: app and Android
version, device make and model, processor type, memory, storage, screen, language, chosen design, the kind of server (Aurel Server
or Jellyfin), number of saved accounts, engine and playback mode, and per day the minutes watched, titles started, failures and
starts the server converted. The country is taken from the connection; the IP address is not stored. Titles, files, the server's
address or name, accounts and tokens are never sent. Settings > Updates and about > Usage statistics turns it off and forgets what was counted.
Code: `app/src/main/java/com/medram/aurelplayer/stats/`.

## Build
JDK 17 and the Android SDK (platform 37.1, build-tools 37.0.0):

    ./gradlew testDebugUnitTest :app:assembleRelease

APKs: `app/build/outputs/apk/release/AurelPlayer-<version>-<abi>.apk` (arm64-v8a, armeabi-v7a, x86_64, universal).

CI (`.github/workflows/build.yml`) tests and builds every push. On `main` it publishes the stable release
`v<version>`; on `claude/**` and `feature/**` branches a beta pre-release `build-<run>-<version>`. Both carry the APKs,
their `.sha256` and `versionCode: <n>` in the release text, which the app compares to decide on an update (Settings >
Updates > Beta builds follows the pre-releases). Bump `versionCode` / `versionName` in `app/build.gradle.kts` for every
release and replace `app/src/main/assets/release_notes.txt` (shown after the update and used as the release text).

Release APKs need the signing key: `docs/SIGNING.md`.

Docs: `docs/DECISIONS.md`, `docs/DEVICE_TESTS.md`.

## Licence
GPL-3.0. Fonts: Inter, IBM Plex Sans Arabic, Lalezar and Alexandria (SIL OFL 1.1, `licenses/`). The fonts to choose from are put
together by `tools/fonts/build_faces.py` from Noto Naskh Arabic, Noto Kufi Arabic, Noto Sans, Roboto, IBM Plex Sans, Cairo, Exo 2,
Tajawal, Nunito Sans, Almarai, Montserrat, Readex Pro, Vazirmatn, Amiri and EB Garamond (all SIL OFL 1.1). Subtitles are timed with the
voice detector of Silero VAD (MIT), packed by `tools/voice/pack.py`.
