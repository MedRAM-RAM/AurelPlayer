# Decisions

- **Written from scratch.** The old Findroid-based code was removed. Kotlin, Jetpack Compose (Material 3),
  Media3 ExoPlayer and the Jellyfin Kotlin SDK. Modules: `core` (server, settings, rules), `player`, `app` (screens).
- **Content comes only from the Aurel / Jellyfin library.** No Stremio addons and no torrents.
- **Two engines behind `PlaybackEngine`:** ExoPlayer + FFmpeg audio decoder (`org.jellyfin.media3:media3-ffmpeg-decoder`)
  and libmpv (`dev.jdtech.mpv:libmpv`, GPL-3.0-or-later, prebuilt). The screens never touch an engine type: capabilities
  (`Cap`) decide which buttons exist. libmpv needs Android 8 (the manifest overrides its minSdk; `mpvAvailable` checks the
  SDK at run time). The APK is about 33 MB per ABI in release.
- **Engine rules** (`player/EngineRules`): Automatic = ExoPlayer, mpv for ASS/PGS/DVD subtitles, mpv gets one try after an
  ExoPlayer error, then the server transcode fallback below. A server transcode always plays in ExoPlayer in Automatic.
- **mpv security:** the `Authorization` header goes in `http-header-fields` (quoted with `%N%`), never in the URL; TLS
  verification stays on, using a PEM file written from the Android trust store.
- **Scaling presets** (Anime-tuned, Sharper) are mpv's own scalers (`ewa_lanczossharp`, deband); Anime4K shader files are
  not bundled.
- **Background playback:** a `MediaSessionService` shows the notification while the screen is away; the player (and the
  engine) stays in the screen's view model, so closing the screen ends playback. Video is switched off in the engine while in
  the background. Setting: Settings > Playback > background.
- **Engine choice** (`core/StreamDecision`): direct play when the server says the file can play, else transcode (HLS).
  A playback error switches to transcoding once; in "Direct only" mode the error is shown with a retry button.
- **No token in a URL or a log.** Requests carry the `Authorization` header (OkHttp interceptor, only for the signed-in
  server). `api_key` is stripped from every URL the server returns (`Urls.stripCredentials`). The SDK's logger is
  `slf4j-nop`. The Aurel link itself is shown masked (`…/k/•••`).
- **Aurel link** `http://<ip>:8097/k/<key>`: signs in with the placeholder token `aurel-link`; the gateway adds the real
  token. The external player option is offered only with an Aurel link (other players cannot send a header).
- **Device id** is a random id kept in app storage, not ANDROID_ID.
- **Signing:** a public debug key committed in `app/aurel-debug.keystore`, so every build installs over the last one.
  Moving to a private release key later means one uninstall.
- **Colours** follow the Aurel site (`Aurel-Dashboard/src/styles.css`): background `#07081a`, accent `#9d88ff`.
  Fonts bundled: Inter and IBM Plex Sans Arabic (OFL, see `licenses/`). Player controls stay left-to-right.

## Not done yet
- Passthrough "always"; mpv HDR / Dolby Vision tuning (default mpv settings today); Anime4K shader files.
- Mini player inside the app (the notification exists while the screen is in the background).
- Playlists, collections page, trailers, card preview, blur of unwatched episodes.
- Aurel pages for requests and downloads (`/aurel/api/discover`, `/aurel/api/request`, `/aurel/api/downloads`).
- Android TV, report a problem, remote control, frame-rate matching.
- Player buttons not built: OpenSubtitles search, equalizer, crop black bars.
