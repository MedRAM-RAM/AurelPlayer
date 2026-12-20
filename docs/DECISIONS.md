# Decisions

- **Written from scratch.** The old Findroid-based code was removed. Kotlin, Jetpack Compose (Material 3),
  Media3 ExoPlayer and the Jellyfin Kotlin SDK. Modules: `core` (server, settings, rules), `player`, `app` (screens).
- **Content comes only from the Aurel / Jellyfin library.** No Stremio addons and no torrents.
- **One engine: ExoPlayer + FFmpeg audio decoder** (`org.jellyfin.media3:media3-ffmpeg-decoder`). No mpv. The
  APK is about 24 MB per ABI instead of ~60 MB.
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
- **Player screen.** Play, pause and the seek-step buttons sit in the centre. At the top: back, the film or series
  logo from Jellyfin (nothing if it has none) and a few icons. At the bottom: the action icons, the title and the marked
  timeline; narrow screens stack the title above the icons. One layout (the old "balanced"; the layout choice was removed
  in 1.7.0): audio, subtitles, options, lock and next. All popups share `GlassPanel` (`PlayerPanels.kt`). Details and
  Cast tabs sit under the timeline at the interface language's start edge and expand below it. Brightness and
  volume follow the whole drag: 70 % of the screen height is the full range, the volume changes only when a whole step
  is reached, and a 12 dp slop comes before the axis is chosen.
- **Versions only go up.** After every merge to `main`, bump `versionCode` and `versionName` in `app/build.gradle.kts` above
  the newest release or beta tag (beta tags such as `build-9-1.4.0` count too), then `main` builds the stable release.

- **Text subtitles are drawn by the app** (1.7.0): the server delivers every text subtitle (embedded ones extracted),
  Media3's parsers read it, and a second `SubtitleView` shows the lines at position − offset, so the timing can move
  while playing. ExoPlayer's text output stays off except for picture subtitles (PGS, VobSub). Logic in
  `SubtitleTools.kt` (keep `SubtitleToolsTest` green).
- **Timeline marks**: only chapters with real names (`SeekMarks`); the server's evenly spaced "Chapter N" ones are hidden.
- **In-app updates** (`update/Updater.kt`): GitHub's latest stable release, the APK for the phone's ABI, SHA-256 checked,
  installed through a FileProvider; checked every 6 h and from Settings > Updates.

## Not done yet
- Passthrough "always".
- Background playback, mini player and media notification service (a MediaSession exists while the player is open).
- Playlists, collections page, trailers, card preview, blur of unwatched episodes.
- Aurel pages for requests and downloads (`/aurel/api/discover`, `/aurel/api/request`, `/aurel/api/downloads`).
- Android TV, report a problem, remote control, anime upscaling shaders, frame-rate matching.
