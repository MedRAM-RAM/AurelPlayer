# Aurel Player

**Latest release:** 2.1.4 beta — a full-width timeline on phones with a camera cutout, plus remote navigation and widescreen layouts on Android TV.
[Download the beta](https://github.com/MedRAM-RAM/AurelPlayer/releases/tag/build-34-2.1.4) · [Stable release](https://github.com/MedRAM-RAM/AurelPlayer/releases/latest)

مشغّل أندرويد لمكتبة Aurel: تسجيل الدخول برابط Aurel أو بالعنوان وكلمة المرور أو Quick Connect، تصفّح المكتبة،
ومشغّل ExoPlayer مع FFmpeg وإيماءات وترجمات وتخطّي المقدمة.

An Android player for the Aurel (Jellyfin) library: sign in with an Aurel link, address and password, or Quick Connect,
browse your libraries, and play with ExoPlayer + FFmpeg, gestures, subtitles and segment skipping.

Companion app: [Aurel Server](https://github.com/MedRAM-RAM/Aurel).

## Android TV and Google TV

![Aurel Player on the TV launcher](docs/tv-banner.png)

Open Aurel Player from the TV home screen. Use the arrow keys to move the violet focus outline, then press OK to select a title or control.

- During playback, press OK to reveal the controls. Press OK on the play or pause button to toggle playback.
- Press left or right to seek when the controls are hidden or the timeline is focused.
- Press Back to close a panel, hide the controls, or leave playback.

## Build
JDK 17 and the Android SDK (platform 37.1, build-tools 37.0.0):

    ./gradlew testDebugUnitTest :app:assembleDebug

APKs: `app/build/outputs/apk/debug/AurelPlayer-<version>-<abi>.apk` (arm64-v8a, armeabi-v7a).

CI (`.github/workflows/build.yml`) tests and builds every push. On `main` it publishes the stable release
`v<version>`; on `claude/**` and `feature/**` branches a beta pre-release `build-<run>-<version>`. Both carry the APKs,
their `.sha256` and `versionCode: <n>` in the release text, which the app compares to decide on an update (Settings >
Updates > Beta builds follows the pre-releases). Bump `versionCode` / `versionName` in `app/build.gradle.kts` for every
release and replace `app/src/main/assets/release_notes.txt` (shown after the update and used as the release text).

Docs: `docs/DECISIONS.md`, `docs/DEVICE_TESTS.md`.

## Licence
GPL-3.0. Fonts: Inter and IBM Plex Sans Arabic (SIL OFL 1.1, `licenses/`).
