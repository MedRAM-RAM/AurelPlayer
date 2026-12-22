# Decisions

- **Written from scratch.** The old Findroid-based code was removed. Kotlin, Jetpack Compose (Material 3),
  Media3 ExoPlayer and the Jellyfin Kotlin SDK. Modules: `core` (server, settings, rules), `player`, `app` (screens).
- **Content comes only from the Aurel / Jellyfin library.** No Stremio addons and no torrents.
- **Engines.** ExoPlayer + FFmpeg stays the default, including HLS and Android 7. MPV is opt-in
  on Android 8+ for direct files. An MPV failure returns to ExoPlayer without attempting MPV again
  during the same fallback. Media3 handles the session for either engine.
- **Engine choice** (`core/StreamDecision`): direct play when the server says the file can play, else transcode (HLS).
  A playback error switches to transcoding once; in "Direct only" mode the error is shown with a retry button.
- **No token in a URL or a log.** Requests carry the `Authorization` header (OkHttp interceptor, only for the signed-in
  server). `api_key` is stripped from every URL the server returns (`Urls.stripCredentials`). The SDK's logger is
  `slf4j-nop`. The Aurel link itself is shown masked (`…/k/•••`).
- **Aurel link** `http://<ip>:8097/k/<key>`: signs in with the placeholder token `aurel-link`; the gateway adds the real
  token. The external player option is offered only with an Aurel link (other players cannot send a header).
- **Staying connected** (2.1.0, `core/ServerLocator`, `core/LocalNetworks`): a session keeps Jellyfin's server id and the
  addresses that worked. A request that cannot reach the server looks for it (127.0.0.1, saved addresses, then Aurel's
  `_aurel._tcp` NSD announcement and a /24 scan, all at once with short timeouts), moves the session and runs again;
  the same check runs after every network change, and a server found on 127.0.0.1 is always preferred. A Wi-Fi that
  reaches the server but is not Android's default network (no internet, mobile data on) gets the process bound to it.
- **Same-phone sign-in**: with Aurel Server installed, the login screen starts its `LINK_PLAYER` activity for a result
  and gets the main user's link key (Aurel checks our package and certificate), then signs in at `127.0.0.1:8097`.
- **Device id** is a random id kept in app storage, not ANDROID_ID.
- **Signing:** a public debug key committed in `app/aurel-debug.keystore`, so every build installs over the last one.
  Moving to a private release key later means one uninstall.
- **Colours** follow the Aurel site (`Aurel-Dashboard/src/styles.css`): background `#07081a`, accent `#9d88ff`.
  Fonts bundled: Inter and IBM Plex Sans Arabic for text; Zain, Lalezar and Alexandria for the titles of the Wall, Index
  and Tonight designs (OFL, see `licenses/`). Player controls stay left-to-right.
- **Designs** (2.3.0, `ui/looks`, `core/Look`): one setting, `LocalLook`, decides how home, title pages and the player are laid
  out; the data (`Home`, `TitlePage`, `Actions`) is the same for all, so a feature is written once. The other pages (library,
  search, settings) are shared. `CLASSIC` is the interface before 2.3 and keeps its own code path.
- **Wall** (`Wall.kt`, `WallTouch.kt`): the focused poster opens into a wide card. The posters after it are pushed aside with a
  transform and the card is cut out of a surface that always has its full width, so opening one never lays anything out again.
  The title page grows out of the card (`Scene.openFrom`, `LocalGrown`).
- **Index** (`Index.kt`): names in a snapping list, the page takes the colour of the title. `core/Ground` works it out from the
  picture's BlurHash, which every item already carries, so no picture is analysed on the device and the colour is there
  before the picture. Dimmed names are mixed with the ground instead of made transparent, because the joined letters of
  Lalezar and Zain overlap and transparency shows it.
- **Tonight** (`Evening.kt`, `Tonight.kt`, `TonightPhone.kt`): titles against the clock. Everything counts in whole minutes, so the
  time now, a length and an end always add up on screen. `core/Bedtime` holds the rules: a time moved in the evening becomes the
  usual bedtime, one set for the afternoon counts once, and after it has passed there is none until five in the morning. `Plans` keeps
  how many episodes are meant for tonight; the player gets the number and stops there. Wide screens draw time along the reading
  direction, phones downwards. A phone's narrow banner shows the slice of the wide picture that stands out most (`Ground.slice`).
- **Library features** (2.4.0): `core/Browse` asks (lists, choices, recommendations), `core/Lists` writes (playlists, collections, delete).
  `ui/Nav` sends every kind of title to its page (`Item.route()`), so a new kind is added there and in `ItemKind`. The title menu
  (`TitleMenu`) is one plate for all designs and shows only what the server lets the user do (`Rights`; an Aurel link never deletes,
  its gateway refuses to). Playback of several titles is a list handed over once (`PlayQueue`); a playlist, a collection and "shuffle"
  are the same thing to the player.
- **Devices** (2.5.0): `core/Devices` is the whole vocabulary: `Order` is what one device asks of another, sent as a Jellyfin session command
  and heard on its web socket, so every Jellyfin app fits in at either end. `Receiver` listens while the app is on screen (or its player
  runs) and does what is asked; `Elsewhere` holds the one device that is steered. It shows an order's outcome at once and ignores the
  server's old answer for a moment, sends orders one after the other, and works out a running position from the server's clock. Another
  device's state is polled: Jellyfin's session feed is for administrators only. On an Aurel link the server has to be 5.3.01 or newer:
  before that its gateway signed every app on a link in as one device (`/aurel/hello` says `Devices` when it does not).
- **Downloads** (2.6.0): `core/Downloads` keeps the list (one folder per title with its record, the server's own item as JSON, the
  original file, pictures, subtitles, seek tiles), `core/Transfer` brings the files one after the other, `core/Offline` answers from them.
  Only original files are kept, through `/Items/{id}/Download`: converting on a phone that is the server would take hours. A file goes on
  with `Range` + `If-Range`, so one that changed on the server starts afresh, and it gets its final name only when it is whole on the
  storage. The transfer makes way while the player streams (`client.busy`). Every call that has an answer on this device asks the
  server first and the store second (`orKept`), so the pages know nothing of it; when the server is gone they are made of kept titles.
  What was watched meanwhile is a note (`Note`) that outlives the file; `settle` tells the server when it is back, and the later of two
  places counts. `downloads/Keeper` decides when to work: a foreground service while the app is open, a persisted job when the system
  ends that service or the network has to come first. Titles belong to the account that kept them.
- **Home rows**: `Settings.rows` holds the viewer's order with `-` before a hidden row; a row it does not know follows its usual
  neighbour (`arrange`). Recommendations are asked for after the home page stands, one after the other, and kept for six hours:
  the server is often a phone.
- **Sheets** (`Plate`) are full-screen dialog windows with a centred plate. A window that follows its content is laid out without end
  once the content animates its size or holds a text field.
- **Built for weak TV boxes**: one full-screen picture at a time (`Backdrop` decodes the next one first, then fades), only
  transforms and opacity are animated, a row composes the few frames in sight (`Strip`), and no blur or glow anywhere.
  Home and title pages share one backdrop (`Scene`), so opening a title moves only its own parts.
- **Remote keys** go to the strip as a whole (`Modifier.remote`), not to each poster, so a held key never loses its place. OK acts on
  release and holding it opens the title menu.
- **Player controls** (`LookControls.kt`): `Controls` works out what to show once, the design only arranges it. Remote seeking
  collects steps and seeks when the key rests.
- **Player screen.** Play, pause and the seek-step buttons sit in the centre. At the top: back, the film or series
  logo from Jellyfin (nothing if it has none) and a few icons. At the bottom: the action icons, the title and the marked
  timeline; narrow screens stack the title above the icons. The default balanced layout includes audio, subtitles, options, lock and next. All popups share `GlassPanel` (`PlayerPanels.kt`). Details and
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

- **TV mode.** Support Leanback and D-pad navigation with a manual override for TV boxes.
  The timeline keeps symmetric margins. Lock, rotation and picture in picture are touch-only actions.
- **Background playback.** Off by default. MediaSessionService attaches to the activity session when
  the user enables background audio or minimizes to the library. Sign-out closes playback.

- **Aurel Server's own side** (2.7.0, `core/AurelServer.kt`): `/aurel/hello` says who runs the library, `/aurel/api/` answers for it. A link
  asks through its own address; an account asks the gateway beside its server and shows its token only after that gateway has
  named the same server id. `Host` is the one place that says what this account may do (`asks`, `rules`); pages that need
  more than that are not offered. The server only lists and fetches titles: what is watched still comes from the library alone.
- **Asked titles** (`wishes/Asks.kt`) are kept on this device. A change in the library makes it look, an hourly job does while the app is
  closed and something is awaited, and each title is told once. After 60 days nobody waits any more.
- **Opening a title from outside**: action `com.medram.aurelplayer.action.WATCH` with `item` and `server`. Any app may send it, so it only
  ever opens a page, and only when `server` is the one signed in to.
- **Lazy lists on a television**: never put two items in a row that take no focus; the remote does not look past them.

- **Watching together** (2.8.0) is Jellyfin's own SyncPlay, so other Jellyfin apps can join. `core/Together.kt` is the group as the server
  tells it, `core/Follower.kt` keeps one player with it (starts on the server's clock, nudges the speed, reports when it has to load), and
  `player/Company.kt` makes the player's buttons the group's. While in a group every title that is started is started for the group
  (`Gathering.kt`). Closing the player steps aside, so the others never wait for this device.
- **The line to the server** (`core/Line.kt`) replaces the SDK's web socket: that one keeps only the newest of several messages that come
  together, and does not connect again after the server closes it. Keep `LineTest` green.
- **Trailers** from YouTube play in YouTube's own embedded player (`TrailerActivity`, `assets/trailer.html`), the only way its terms allow:
  nothing may lie over it, and the page must name the app through its base address (`https://<package>`), or YouTube answers with error 153.
  Any other address, and a device without a web view, opens outside.
- **Cinema intros** run only before a film that starts at its beginning, never in a group. The server gets 2.5 s to name them; whatever goes
  wrong with one leads straight to the film.

- **Several accounts** (2.9.0, `Accounts.kt`): one is in use, the others wait in `SettingsStore.accounts` with what they searched for and asked for.
  Leaving an account always comes before the next one enters, because signing in talks over the same line. `moveSession` and not
  `saveSession` takes a new address, or an account that was just left would come back. Downloads belong to their user already.
- **No "Watch next" on the television's own home page**: Google TV shows that row only for apps it has let in, not for one installed from
  a file, and the interface for it is on its way out.

- **Music** (2.10.0): `player/Jukebox.kt` plays it, apart from the video player, and `MusicService` keeps it going out of sight. The songs in its
  queue have addresses of their own (`aurel://song/<id>`) that become the server's only when a song is opened, so a server that moves does not
  break the queue and other apps never read an address of the server. A file this device cannot read is asked for again converted; a song that
  is gone is skipped, and after three of them the music stops and says so. The server is told one thing after another, never two at once.
  Home and Favourites stay with films and series.

- **Films, series and music only** (the owner's word, 2026-12-22): no live TV, no guide, no recordings, no photo pages. `libraries()` leaves the server's
  Live TV out. Do not bring them back unasked.

## Not done yet
- Songs kept on the device, and Android Auto.
- Passthrough "always".

- Card preview, blur of unwatched episodes.
- Report a problem, anime upscaling shaders, frame-rate matching.
