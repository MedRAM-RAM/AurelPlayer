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
- **Same-phone sign-in** (`ServerHere`, 2.13.0): the sign-in page asks Aurel Server's `PlayerLinkProvider` who has an account there and
  gets that person's link on `127.0.0.1:8097`. The way before, its `LINK_PLAYER` activity, needs a phone that lets one app open a window
  of the other, and gave up when the library was not running. The provider starts the library and is asked again until it answers.
  Aurel checks our package and certificate. An Aurel Server older than 5.4.01 still gets the activity. The provider is asked through an
  unstable client (2.13.1): Android ends an app together with a provider it holds on to, and the server may be updated or fall over meanwhile.
- **Device id** is a random id kept in app storage, not ANDROID_ID.
- **Signing:** the owner's release key from GitHub secrets (`docs/SIGNING.md`), 2.11.0 on. Builds before it used a public
  debug key, so moving to it needs one uninstall.
- **Colours** follow the Aurel site (`Aurel-Dashboard/src/styles.css`): background `#07081a`, accent `#9d88ff`.
  Fonts bundled: Inter and IBM Plex Sans Arabic for text; Lalezar for the titles of the Stage design (Alexandria is bundled
  too; OFL, see `licenses/`). Player controls stay left-to-right.
- **Fonts to choose from** (2.13.0, `Face`, `Faces.kt`): nine and the device's own. Each is one file for Arabic and for every language in Latin
  letters, made by `tools/fonts/build_faces.py`. The two halves of a file are brought to the same size and all files share one line height, so a font can be
  changed without anything moving. Subtitles start with Noto Naskh on every device: a television's own Arabic font is often
  a poor one. "Plex" is a reserved name, so the files made from it are called Aurel.
- **Language** (2.13.0, updated 2.14.21, `core/Language`): both phones and televisions follow the device language by default,
  falling back to English when the device language is not supported. The sign-in page and Settings > Appearance change it. Every activity extends `AurelActivity`.
- **Interface and player** each have a design (`UiSettings.look`, `playerLook`; null goes along with the interface).
- **Settings** (2.13.0, `SettingsParts.kt`): six subjects, a page each on a phone, list and page side by side on a television. The lines are in
  `SettingsLines.kt`. A subject is drawn by one function on `Desk`; a new setting goes into the subject it belongs to.
- **Designs** (2.3.0, `ui/looks`, `core/Look`): one setting, `LocalLook`, decides how home, title pages and the player are laid
  out; the data (`Home`, `TitlePage`, `Actions`) is the same for all, so a feature is written once. The other pages (library,
  search, settings) are shared. `CLASSIC` is the interface before 2.3 and keeps its own code path.
- **Stage** (3.0.23, `Stage.kt`, `Wall.kt`, `WallTouch.kt`; the owner's word: Wall and Index are one, and there are two looks,
  Classic and Stage). Television: the focused title's picture, logo and story fill the screen (`Scene.behind`), and `WallRows`
  runs along the foot, the current row at its upper edge. Posters only lift and get a white frame: the picture is behind them.
  Upright: a pager of large pictures on top, then the posters. The page takes the colour of the title: `core/Ground` works it
  out from the picture's BlurHash, so no picture is analysed on the device and the colour is there before the picture.
  Saved "WALL" and "INDEX" become Stage.
- **Two player forms** (3.0.23, the owner's word): plain and logos. Posters, film strip and chapter names are gone; saved
  ones become logos. Do not bring them back.
- **Navigation** (3.0.23, the owner's word): television places stand at the top, on the right or on the left (screen edges,
  not reading direction), without a plate, over a shade of the page's colour; the remote entering them lands on the open one.
  The bars at the foot of the television and the phone bar with the watched picture are gone. The cast button is at the top
  of the home page, never in a bar.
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
- **Player controls** (`LookControls.kt`): `Controls` works out what to show once, `PlayerParts` says how it is drawn. Remote seeking
  collects steps and seeks when the key rests.
- **The player is chosen piece by piece** (2.14.01, `core/PlayerParts`), not as one of several ready designs (the owner's word, 2026-12-23: do not
  bring a gallery of players back). Until a piece is chosen the player goes along with the app's design (`PlayerParts.of`). There is one
  layout; the classic one of its own is gone. The settings page draws the real `Controls` (`PlayerSample`: the density is made smaller, so
  everything is laid out as on the whole screen), so a new piece shows there by itself. On a phone held sideways a title or tools above the
  timeline still make way while subtitles are on.
- **The app is chosen piece by piece too** (2.14.03, `core/AppParts`, pages in `looks/AppDesign.kt`): interface, bottom bar and libraries. The old
  gallery of designs is gone; a design is now only the arrangement of the home page, one choice among the others. The samples are the real pages
  (`Screen`: smaller density, `LocalSample`), so a new piece shows there by itself. A piece that is null follows the arrangement. Colours of the
  ground come from `Aurel.bg/card/card2` and `Look.ground`, corners from `artworkShape`: never write these as numbers in a page.
- **An update is part of the top of the page** (2.14.03, the owner's word: not a bar of its own, easy to reach with the remote). `UpdateTop` above an
  upright page, `UpdateEntry` in the top bar beside Search and on top of the rail. Do not put a bar back at the bottom. Keep `UpdateTopTest` green.
- **The remote** (2.14.02, the owner's word: no violet boxes). `tvFocus` lights a button from behind, `frame` puts a white frame around what
  would hide the light. Back leads to the menu first (`ClassicShell`, `rememberTopMenu`), the rail beside a page is entered sideways only, and
  `RemotePage` puts the focus back on what was opened; the looks' own pages keep their place themselves. Keep `RemoteWaysTest` green.
- **Player screen.** All popups share `PlayerPanel` (`PlayerPanels.kt`). The default buttons are audio, subtitles, options, lock and next. Brightness and
  volume follow the whole drag: 70 % of the screen height is the full range, the volume changes only when a whole step
  is reached, and a 12 dp slop comes before the axis is chosen.
- **Versions only go up.** After every merge to `main`, bump `versionCode` and `versionName` in `app/build.gradle.kts` above
  the newest release or beta tag (beta tags such as `build-9-1.4.0` count too), then `main` builds the stable release.

- **Where subtitles stand** (2.13.0, `SubtitlePlace`): upright in the middle of the black area below the picture; sideways near the lower edge, and
  while the controls are up between the button in the middle and the first row at the foot, smaller if two lines have no room there.
  What the controls leave free is measured (`FreeBand`), not assumed. The places a file asks for at the lower edge are left out.
- **Panels** lie on one flat, nearly opaque ground with a hairline, lighter for what is chosen. No blur, no gradient.
- **The subtitles of a title** (2.13.0, `core/Subtitled`): what was chosen last comes back, with its timing, also "none" and files of this device; a
  series passes its choice on to the next episode. The server is told too, so it holds on other devices. Without a choice the language set in
  the app decides, else the account's on the server (`Habits`; Aurel Server sets it for everyone), else the language the app speaks.
- **Subtitles come in time by themselves** (2.13.0). An added subtitle is compared with the sound of the film and moved at once.
  `core/Ear` has the server send the sound alone, 8 kHz and one channel. `core/Voice` says 31 times a second how likely somebody
  speaks: the detector of Silero VAD, worked out in plain Kotlin from `voice.bin` (443 kB, 16-bit numbers; with 8 bits it
  heard differently). `core/Speech` looks for the timing under which lines appear when somebody speaks, for all seven speeds films are
  shown at and up to two minutes either way. It hears two minutes at a time, first near the ends, for they tell the speed, then up to
  eight parts, and stops when it is certain.
  - Certain means `sure >= 5.4`, `clear >= 1.6` and `ahead >= 1.1`. Trials on whole films, with subtitles shifted, stretched, and of other
    films: Tears of Steel 12 of 12, House on Haunted Hill 8 of 8, Suddenly 8 of 8, Carnival of Souls 6 of 8, His Girl Friday 7 of 12, two old
    sitcoms 7 of 8 and 3 of 8. All others were "not certain", none was wrong, and no subtitle of another film was ever taken.
    Lower limits only after such trials: a wrong move is worse than none.
  - Not certain: nothing changes and the panel says so. Fits already (under 0.25 s): left as it is. Moved by the viewer: never touched again.
  - A text subtitle inside the file is taken for the sound when there is one, which needs no listening. Such subtitles are not moved themselves.
  - Only near the server or off a metered network. Settings > Subtitles and sound switches it off; the player's timing panel starts it by hand.
- **Intros and credits the server does not mark** (2.13.0, `Recognizer`, `core/Sound`): what the sound of an episode has in common with its
  neighbours', as a print of 32 bits every eighth of a second. Up to the first ten and the last seven minutes are heard once, only near the
  server; the prints stay in the cache, and what is found counts for the neighbours too. On six real episodes every edge was right to the picture. A series
  that changes its intro, and films, have none. What the server marks always comes first.

- **Text subtitles are drawn by the app** (1.7.0): the server delivers every text subtitle (embedded ones extracted),
  Media3's parsers read it, and a second `SubtitleView` shows the lines at position − offset, so the timing can move
  while playing. ExoPlayer's text output stays off except for picture subtitles (PGS, VobSub). Logic in
  `SubtitleTools.kt` (keep `SubtitleToolsTest` green).
- **Timeline marks**: only chapters with real names (`SeekMarks`); the server's evenly spaced "Chapter N" ones are hidden.
- **In-app updates** (`update/Updater.kt`): GitHub's latest stable release, the APK for the phone's ABI, SHA-256 checked,
  installed through a FileProvider; checked every 6 h and from Settings > Updates.

- **The opening** (2.13.0, `ui/Opening.kt`): 1.2 s from the launcher only, drawn by the app from the logo's own shapes. A tap or a key ends it, a
  title opened from outside and a rotation skip it, and Android's setting for no animations switches it off, as does Settings > Appearance.
  The system's splash shows its first picture, so nothing jumps between the two.
- **The logo** is Aurel Server's house, folded out of three planes around the play button (`docs/logo.svg`). The server's icon is the same house.

- **TV mode.** Support Leanback and D-pad navigation with a manual override for TV boxes. No Discover on a television (the owner's word,
  2.13.0), neither in the library nor in the search nor in the settings.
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

- **A history for everyone** (2.13.0, `People`): Jellyfin keeps what was watched per account, so whoever comes in through the owner's link shares the
  owner's. On the first way in through a link the app asks who will watch here; a guest gets an account of their own from Aurel Server 5.4.01 (`/aurel/api/person`)
  with the same library. Settings > Account can do that later, keep nothing at all, or switch between people.
- **Seen on one device, there on the others** (2.13.0, `Elsewhere`): a device of the same account that plays shows above the phone's bar, to pause it, open
  its remote or go on here from the same second. Home's rows are asked for again when a player closes anywhere.

- **Films and series only** (the owner's word, 2026-12-22): no music, no live TV, no guide, no recordings, no photo pages. `libraries()`
  leaves the server's music and Live TV out. Do not bring them back unasked.
- **Usage statistics** (2.12.0, `stats/`): the owner asked for the same numbers Aurel Server sends. The fields are a closed list
  (`UsageTest` fails when one is added), and nothing that names a title, a server or a person may join it. Counts are kept per UTC
  day on the device and sent again with every report; the worker takes the highest, so a lost report loses nothing. Debug builds
  never report. The worker is `stats-worker/` in MedRAM-RAM/Aurel-Dashboard.

- **Seek pictures** (2.14.04, `Filmstrip`): the pictures are Jellyfin's trickplay. Lifting the finger only freezes the picture; the jump needs a tap, so a
  slip of the finger loses nothing. Aurel Server 5.6.11 switches trickplay on (`SeekPictures` there).
- **Managing Jellyfin** (2.14.04, `Office`, `Pictures`): only what the account's rights allow is offered. An Aurel link refuses server administration, so
  deleting pictures and titles, the password and a restart need an account of the server itself. Managing users is left to Jellyfin's own page.
- **The bar lies over the page** (2.14.04, `Footed`, `LocalFoot`): a floating or compact bar takes no room, so everything that scrolls adds `LocalFoot.current`
  below. The remote finds the bar by `BackStack.toPage` and `RemotePlace`, not by geometry, because the two overlap.
- **Requests** (2.14.04): on phones only (the owner's word); a television can still ask for a title it searched for. Films before series; within them the soonest first. A film without a day for homes says since when it is in cinemas.
- **Picking a release by hand** (2.14.04, `Releases`, `ReleasesScreen`): Aurel Server's level 4, administrators only. Filters and orders work on this device on
  what was found, as a search takes a minute or more; a series is searched only when a season or an episode was chosen. A title nobody asked for
  yet is put on the server's list first, without a search of its own.

- **Chromecast and DLNA** (2.14.05, `core/cast`, `CastService`): both are spoken directly, without Google's library, so they work on devices without Google
  services too. The app follows playback (`Casting`), reports progress and sends the next episode. `CastService` keeps it alive.
  An external library serves the screen directly. For Jellyfin accounts the receiver needs the session token as `ApiKey`
  in the address, since it cannot send the player's header. A remote Aurel link needs no extra token.
  When Aurel Server is on this phone, `LocalMedia` binds to the address used to reach the screen and serves only that
  receiver for one title. It sends the player's authorization to the loopback gateway and rewrites HLS references to temporary
  paths so that neither the watch key nor a loopback URL goes to the screen. Stopping or replacing the title closes the listener.
  A screen that refuses the format gets a second attempt in H.264, 1080p, stereo. DLNA offers subtitles beside the film or
  draws them into the picture on request. A renderer that refuses the metadata gets the video URL alone.
  Chromecast uses a self-signed certificate which the app accepts. Tests use simulated receivers and HTTP media requests.
  Playback on physical screens still needs verification.

- **Hidden spoilers** (2.14.1, `UiSettings.veil`, `JellyfinClient.map`): done where the server's answer becomes an `Item`, so every design has it. The
  still of an episode nobody has begun is asked for 14 points wide, which drawn large is a blur on every Android. Its story is left out of
  lists and shown on its own page. A title kept on the device keeps its real picture.
- **Frame rate** (2.14.1, `FrameRates`, `PlayerActivity.match`): on a television, when switched on. Only the display mode changes, never its size,
  and the film rests for two seconds meanwhile, unless others watch along. Off at first, because many televisions go dark for a moment.
- **The end of a film** closes the player when nothing follows. Repeating, a sleep timer and a group keep it open.

- **Feedback** (`UserFeedback`, `FeedbackDialog`): explicit submissions only, with `app: "player"` to the same dashboard as Server.
  The client uses a separate HTTP client without session headers. Repeated sends of an unchanged draft use the same UUID.
  Deploy the dashboard worker with app-aware feedback before releasing this Player build. Older workers ignore the app field.
- **Interface languages** (`Language.supported`): Android resources in both app and player. Indonesian uses tag `id` and Android's `values-in` resource directory.

## Not done yet
- Passthrough "always".

- Card preview.
- Anime upscaling shaders.

## Casting on Android 24–37 (2.14.23)

Sizes below are downloaded artifacts before shrinking, excluding dependencies. Application references are behavioural examples, with no Android library size or minimum SDK attributed to them.

| Candidate | Coverage | Licence | Maintenance | Size | minSdk | Fit |
|---|---|---|---|---|---|---|
| [Cling](https://github.com/4thline/cling) | SSDP registry, SOAP, GENA | LGPL 2.1 option or CDDL | EOL | unresolved | 15 documented | LGPL option viable. Central and Google Maven returned 404 for 2.1.2, upstream POM uses an HTTP repository and Seamless 1.1.2. Cannot establish a reproducible build with the current repositories and AGP. |
| [jUPnP](https://github.com/jupnp/jupnp) | Maintained Cling fork including subscriptions | CDDL 1.0 | active | 4.0.0 core 748 KiB | Java 11, no Android guarantee | [GPL incompatible](https://www.gnu.org/licenses/license-list.html#CDDL). Do not link. |
| [YAACC](https://github.com/theopenbit/yaacc-code) and [DroidUPnP](https://github.com/trishika/DroidUPnP) | Android control points using Cling and separate media serving | GPL apps | historical snapshots | app | — | Reuse the separation of discovery, control and serving. |
| [VLC](https://github.com/videolan/vlc/tree/master/modules/stream_out/chromecast) and [Kodi](https://github.com/xbmc/xbmc/tree/master/xbmc/network/upnp) | VLC implements Cast messaging and media output, Kodi uses Platinum for UPnP | GPL projects with component licences | active | native stacks | — | Useful references for receiver state and queues. Importing their engines would duplicate playback and networking. |
| [BubbleUPnP](https://www.bubblesoftapps.com/bubbleupnp/) | Renderer selection, proxying and transcoding | proprietary | commercial | app | — | Behaviour reference only, no assumptions about internal code. |
| [Media3 CastPlayer](https://developer.android.com/media/media3/cast) and [Google Cast](https://developers.google.com/cast/docs/android_sender/integrate) | MediaRouter, discovery, session and playback | AndroidX Apache 2.0, proprietary Google SDK | active | Media3 1.9.0 96 KiB + framework 22.1.0 760 KiB | 23 / 21 | Optional runtime checks still distribute a proprietary dependency. No GPLv3 linking exception identified. Keep the independent sender on all devices. |

Keep the existing SOAP/DIDL, Samsung subtitle metadata, empty-fault fallback, profiles and local relay. Add leased discovery and AVTransport events with polling fallback. [Android LAN permissions](https://developer.android.com/privacy-and-security/local-network-permission) require ACCESS_LOCAL_NETWORK for this target on Android 17. Raw multicast and NSD do not scan Wi-Fi networks or require location. Retain the explicit LAN permission flow.

Loopback tests cannot establish physical device compatibility. Check discovery across Wi-Fi/Ethernet and VPN changes, standby and byebye, callback renewal and blocked callbacks, Samsung subtitles, Chromecast reconnection, server reachability, foreground playback after task removal and OEM battery restrictions on real hardware.

## TV handoff and subtitles (3.0.0)

- The sender serializes destination changes. Stop and close the active transport before probing another screen. Drop commands queued for an old destination. A TV can still accept more than one controller.
- Compatible Aurel TV sessions exchange field identifiers and playback commands through Jellyfin SendString arguments. Expire subscriptions without a heartbeat. Only opt in non-secret fields. Never send existing field contents to the phone. A new focus gets a fresh ID.
- Direct and HLS playback seek on the renderer. Progressive streams use a single server origin. For a local Aurel relay, convert complete SRT/VTT tracks to that timeline and clip overlapping cues. DLNA renderers without live text track selection still require a new URI. Keep the existing UPnP stack and add the Samsung SubtitleUri convention described by [UPnPCast](https://github.com/yinnho/UPnPCast), alongside CaptionInfo.sec.
- Verify resume at 48:35, switching devices, keyboard focus and subtitle changes on physical receivers in addition to simulated tests.

## One design, two looks (3.0.2, two since 3.0.23)

- **The looks differ in the home page, the font and the colours, and in nothing else.** Title pages (`DesignedTitle`), navigation (`BottomBar`, `NavigationBar`), libraries and
  settings are one implementation. Do not give a look a page of its own again: that is how the facts, the back button and the cast button came to stand in different places.
- **A title page stands on the colour of its picture** (`groundOf`), unless the viewer chose a background. The page tells the floating bar with `StandsOn`, so the bar and the fade behind it match.
- **Selected is white with black ink** everywhere: bars, chips, tiles, toggles. No second accent colour, no glass on the bar, no frames around frames.
- **Choices are drawings** (`Glyphs.kt`). Their names stay as content descriptions, and tests look for those.
- On a title page Play is its triangle alone, a little larger than the choices around it: no word, no frame, no bar (`PlayMark`, the owner's word, 3.0.25).
  Its words are still read out. The player and the dialogs keep their own buttons (`TextAction`). The home page has no play buttons.
- **`AppParts` holds only what is really chosen**: ground, card size, title form, bar, television bar, motion, title layout. `Settings.renewDesign` clears the choices of older versions once
  (key `design`); raise `DESIGN` only when the owner wants everyone to start over.
- Glass was drawn as a third title layout and dropped: a panel over the picture hid the picture and repeated the other two.

## No glass, and a wall without a side column (3.0.21)
- **No glass anywhere.** The owner finds that it does not suit Aurel. The Haze library, the blurred bar and the glass panels of the player are gone; do not
  bring them back. The player's controls stand on the picture as plain icons, without discs behind them.
- **The colour behind the pages** goes over to the next page's in 220 ms, from what was last drawn (`Footed`). A page on its way out no longer decides it:
  every shell gives its pages `LocalPageScope`, or `pageShown()` stays true until the leaving page is gone.

## The Stage, two players, new television places (3.0.23)
- **All of this is the owner's word.** It replaces the Index of logos, its two other forms, the posters, film strip and chapter
  players, and the bars with pictures of 3.0.22. Do not bring them back.
- **Phone bar:** `WORDS` (the open place is its word in a white pill) or `LIGHT`. **Television:** `TOP` (the usual one), `RIGHT`
  or `LEFT`. **Playing menu:** `PANEL` or `REELS`.
- **One menu while playing** (`PlayerMenu.kt`, `PlayerPanels.kt`): subtitles, sound, quality and speed are tabs of one panel in the
  colour of the picture, flush with the edges. Quality and speed are not repeated in the options.

## Two title pages: Cover and One-sheet (3.0.24, arranged anew in 3.0.25)
- **The owner chose these two from drawings.** Cinema and Panorama are gone; a saved Panorama becomes the One-sheet.
- **The owner's word for both (3.0.25):** the title is its logo (the name only where there is none); right under it stand the ratings of more than one
  site, each under or beside its site's mark, and nothing else; Play is its triangle alone; the file's quality, sound, size and subtitles are lower down.
- **Ratings** (`Ratings.kt`): the server's community rating is shown as TMDB's and its critics' rating as Rotten Tomatoes', which is what a Jellyfin
  server holds unless its metadata providers were changed. IMDb's comes from Aurel Server's `title` call, for those who may ask for titles. The marks
  are drawn in code.
- **Cover** (`CoverTitle.kt`): the picture with a hard edge and the year in its corner, the logo across that edge, the ratings as large numbers, Play
  first in the row of choices, then kind and length, the story, the file, the faces. It stands on `Ground.strong`, a solid colour out of the picture;
  what follows below stands on the darker `groundOf`, where grey text can be read.
- **One-sheet** (`SheetTitle.kt`): the picture fading into its own dark, one centred axis: the tagline when the server has one, the year, the logo, the
  ratings, Play in the middle of the choices, the billing block whose names open their pages, and the fine print. The story comes after the poster.
- **The remote** coming to the row of choices from above or below comes to Play (`entersAtPlay`).
- **Where there are episodes** the head is shorter and the faces come after them, so the episodes show from the first screen.
- **The picture reaches the top of a television** (the owner's word): the places at the top lie over it (`Placed`, `LocalHead`). Once the page has moved
  up, its ground stands behind them again, and `ClearOfPlaces` keeps what the remote reaches from under them. Other pages keep clear of the places.

## Loading ahead (3.0.32)
- **After a stop, more is waited for** (`Cushion`, both engines): 5, 15, then 30 seconds, and 5 again after five calm minutes. Media3 goes on with two seconds
  and mpv with one, which over a network slightly slower than the film is a stop every few seconds.
- **ExoPlayer keeps 90 seconds ahead** (`PatientLoad`), at most two fifths of the heap; `largeHeap` gives televisions room for it.
- **Aurelio slows its downloads** while another device reads a video from it. A cast from this phone reaches it from 127.0.0.1, so `LocalMedia` says so with
  `X-Aurel-Screen`.

## Nothing asks for Aurelio's whole library while a film plays (3.0.33)
- **Where the film stands** goes straight to `v1/state` (`YtsBridge`), every ten seconds. It used to fetch `v1/library` first, which the phone reads from
  the storage the film comes from: the film stopped, and other questions ran into their time limit.
- **The list is kept ten seconds from its arrival**, and one is fetched at a time. Counted from the question, a list slower than that was never kept.

## Player controls by device and source (3.0.41)

Both forms default to one bottom row, icons only, with times at the other end on wide screens. Portrait and custom positions keep separate rows. Transport and times stay left-to-right. Focus starts on the timeline. Selected controls are white.

`PlayerFeatures` applies the following rules. Aurel Server follows Jellyfin. Check Aurelio links first. A restriction in either of the last two columns wins.

| Control | Phone | TV | Aurelio | Local |
|---|---|---|---|---|
| Quality and Watch together | Yes | Yes | No | No |
| Cast | Header | Options | Same | As before |
| Lock, minimize, rotate, screenshot | Yes | No | Same | Same |
| Picture in picture | Options if supported | No | Same | Same |
| Subtitle file, background switch, panel close, gestures and hold speed | Yes | No | Same | Same |

Aurelio hides Jellyfin administration, playback mode, bitrate, cinema intros and server seek pictures. Playback and casting use Auto with no user bitrate limit. Hidden preferences and shortcuts stay saved.

## One player (3.0.5)

The second player design (logos) and the reels menu are gone, by the owner's word. A look saved with them gives way to the usual one and keeps its colour, font and shade.

- **Times** stand where the user reads first: the length and the time left above the timeline (a press swaps the time left for the time passed), the episode across from them, the end time below at the far side. Right to left mirrors all of it, the buttons too; the timeline itself stays left to right.
- **A panel that rises from the bottom** (upright) covers the foot of the picture, so subtitles stand above it.
- **A found subtitle** shows the release it was made for and what the server knows about it. Aurelio and Aurel Server both send it; the player leaves out what is missing.
- **Phone only**: background playback joins lock, minimize, rotate and screenshot; a television never offers or starts it.

Replaces "Player controls by device and source" where they differ: there is one design, and its buttons follow the page's direction.
