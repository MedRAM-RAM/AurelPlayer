# Aurel Player

**Latest release:** 1.7.0 — in-app updates are back, and the player has new icons, grouped subtitles with live timing and search, and details and cast under the timeline.
[Download](https://github.com/MedRAM-RAM/AurelPlayer/releases/latest)

مشغّل أندرويد لمكتبة Aurel: تسجيل الدخول برابط Aurel أو بالعنوان وكلمة المرور أو Quick Connect، تصفّح المكتبة،
ومشغّل ExoPlayer مع FFmpeg وإيماءات وترجمات وتخطّي المقدمة.

An Android player for the Aurel (Jellyfin) library: sign in with an Aurel link, address and password, or Quick Connect,
browse your libraries, and play with ExoPlayer + FFmpeg, gestures, subtitles and segment skipping.

Companion app: [Aurel Server](https://github.com/MedRAM-RAM/Aurel).

## Build
JDK 17 and the Android SDK (platform 37.1, build-tools 37.0.0):

    ./gradlew testDebugUnitTest :app:assembleDebug

APKs: `app/build/outputs/apk/debug/AurelPlayer-<version>-<abi>.apk` (arm64-v8a, armeabi-v7a).

CI (`.github/workflows/build.yml`) tests and builds every push; on `main` it publishes the release `v<version>` with
the APKs and their `.sha256`. Bump `versionCode` / `versionName` in `app/build.gradle.kts` for a new release and
replace `docs/release_notes.txt`.

Docs: `docs/DECISIONS.md`, `docs/DEVICE_TESTS.md`.

## Licence
GPL-3.0. Fonts: Inter and IBM Plex Sans Arabic (SIL OFL 1.1, `licenses/`).
