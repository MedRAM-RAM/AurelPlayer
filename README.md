# Aurel Player

**Latest beta** [2.12.0](https://github.com/MedRAM-RAM/AurelPlayer/releases): anonymous usage statistics with a switch in Settings.
**Latest stable release** [2.11.0](https://github.com/MedRAM-RAM/AurelPlayer/releases/tag/v2.11.0): new designs, downloads, discover and requests, watching together, and several accounts. Signed with a new key: uninstall an older version first.

مشغّل أندرويد لمكتبة Aurel: تسجيل الدخول برابط Aurel أو بالعنوان وكلمة المرور أو Quick Connect، تصفّح المكتبة،
ومشغّل ExoPlayer مع FFmpeg وإيماءات وترجمات وتخطّي المقدمة.

An Android player for the Aurel (Jellyfin) library: sign in with an Aurel link, address and password, or Quick Connect,
browse your libraries, and play with ExoPlayer + FFmpeg, gestures, subtitles and segment skipping.

Companion app: [Aurel Server](https://github.com/MedRAM-RAM/Aurel).

## Android TV and Google TV

![Aurel Player on the TV launcher](docs/tv-banner.png)

Open Aurel Player from the TV home screen. Use the arrow keys to move and press OK to select. Hold OK on a title for its quick menu.

- During playback, OK pauses and shows the controls. In the classic design it shows them first.
- Press left or right to seek when the controls are hidden or the timeline is focused. The video loads when you stop pressing.
- While the controls are hidden, OK skips an intro or starts the next episode when that is offered.
- Press Back to close a panel, hide the controls, or leave playback.

- Press Menu for playback tools, Captions for subtitles or Audio Track for languages. Channel up/down jump to the next/previous chapter.
- On a box that displays the phone layout, choose Settings → TV and remote mode → TV or TV Box. Automatic detection remains the default.

## Playback tools

Go to Player options → Playback tools to select chapters or episodes, set a sleep timer, repeat a segment, adjust sound, crop the picture or customize shortcuts. The advanced layout scrolls horizontally. A server with Trickplay images enables thumbnail previews and automatic cropping.

The default engine is ExoPlayer with FFmpeg audio. Direct files can also use MPV on Android 8 or newer. Automatic mode tries MPV for styled or bitmap subtitle tracks and can retry an ExoPlayer error. The MPV picture panel includes color, scaling and screenshot controls. Choosing background audio overrides automatic picture in picture. The mini player can be opened separately while browsing the library.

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
GPL-3.0. Fonts: Inter, IBM Plex Sans Arabic, Zain, Lalezar and Alexandria (SIL OFL 1.1, `licenses/`). The fonts to choose from are put
together by `tools/fonts/build_faces.py` from Noto Naskh Arabic, Noto Kufi Arabic, Noto Sans, Roboto, IBM Plex Sans, Cairo, Exo 2,
Tajawal, Nunito Sans, Almarai, Montserrat, Readex Pro, Vazirmatn, Amiri and EB Garamond (all SIL OFL 1.1). Subtitles are timed with the
voice detector of Silero VAD (MIT), packed by `tools/voice/pack.py`.
