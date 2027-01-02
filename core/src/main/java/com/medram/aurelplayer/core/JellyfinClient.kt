package com.medram.aurelplayer.core

import android.content.Context
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.HttpMethod
import org.jellyfin.sdk.api.client.extensions.authenticateUserByName
import org.jellyfin.sdk.api.client.extensions.authenticationApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.mediaSegmentApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.api.client.extensions.subtitleApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.api.client.extensions.userViewApi
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import org.jellyfin.sdk.api.sockets.SocketConnectionFactory
import org.jellyfin.sdk.api.sockets.SocketReconnectPolicy
import org.jellyfin.sdk.createJellyfin
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.BaseItemPerson
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.DirectPlayProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.EncodingContext
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.LocationType
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PersonKind
import org.jellyfin.sdk.model.api.PlayMethod as ApiPlayMethod
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.PlaybackOrder
import org.jellyfin.sdk.model.api.PlaybackProgressInfo
import org.jellyfin.sdk.model.api.PlaybackStartInfo
import org.jellyfin.sdk.model.api.PlaybackStopInfo
import org.jellyfin.sdk.model.api.QuickConnectDto
import org.jellyfin.sdk.model.api.RepeatMode
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.jellyfin.sdk.model.api.SubtitleProfile
import org.jellyfin.sdk.model.api.TranscodeSeekInfo
import org.jellyfin.sdk.model.api.TranscodingProfile
import org.jellyfin.sdk.model.api.request.GetEpisodesRequest
import org.jellyfin.sdk.model.api.request.GetLatestMediaRequest
import org.jellyfin.sdk.model.api.request.GetNextUpRequest
import org.jellyfin.sdk.model.api.request.GetResumeItemsRequest
import org.jellyfin.sdk.model.api.request.GetSeasonsRequest
import org.jellyfin.sdk.model.api.request.GetSimilarItemsRequest

/** All server calls. Never logs URLs, tokens or keys. */
class JellyfinClient(context: Context, appName: String, appVersion: String) {
    private val jellyfin = createJellyfin {
        clientInfo = ClientInfo(name = appName, version = appVersion)
        // Our own random install id instead of ANDROID_ID: stable for the server, private across apps.
        deviceInfo = DeviceInfo(id = installId(context), name = deviceName(context))
        this.context = context.applicationContext
        apiClientFactory = OkHttpFactory(okhttp3.OkHttpClient.Builder().addInterceptor(YtsBridge()).build())
        socketConnectionFactory = SocketConnectionFactory { options, _ -> Line(OkHttpFactory().createClient(options)) }
    }

    val api: ApiClient =
        jellyfin.createApi(
            httpClientOptions = HttpClientOptions(
                requestTimeout = 30.seconds, connectTimeout = 5.seconds, socketTimeout = 30.seconds,
                // The line stands only while the app is in use, so a server that is back should not be waited for.
                socketReconnectPolicy = SocketReconnectPolicy.ExponentialDelayReconnect(maxDelay = 20.seconds),
            ),
        )

    private val patient: ApiClient by lazy {
        jellyfin.createApi(httpClientOptions = HttpClientOptions(requestTimeout = 180.seconds, connectTimeout = 5.seconds, socketTimeout = 180.seconds))
    }

    /** For what the server itself has to ask others on the internet for, which takes it longer than any other answer. */
    internal suspend fun <T> patiently(block: suspend (ApiClient) -> T): T = withContext(Dispatchers.IO) {
        patient.update(baseUrl = api.baseUrl, accessToken = api.accessToken)
        block(patient)
    }

    val networks = LocalNetworks(context)
    val locator = ServerLocator(context, networks)

    /** The titles kept on this device for when the server is away. */
    val downloads = Downloads({ Places.roots(context) }, { map(it, clear = true) })

    /** Called when the server moved to another address (new Wi-Fi, server on this phone, ...): save the session. */
    var onSessionChanged: ((Session) -> Unit)? = null

    /** Whether the server is told what is watched here. See [PlayerSettings.history]. */
    @Volatile var history = true

    /** Whether episodes nobody has seen yet keep their picture and their story to themselves. See [UiSettings.veil]. */
    @Volatile var veil = false

    var session: Session? = null
        private set

    internal val userId: UUID get() = session?.userId ?: error("Not signed in")

    fun use(s: Session?) {
        session = s
        api.update(baseUrl = s?.serverUrl, accessToken = s?.token)
        s?.let { networks.bindFor(Addresses.host(it.serverUrl)) }
    }

    // ---- Staying connected ----

    private val relocating = Mutex()
    /** The server that was asked for its time, and how far ahead of this device it is. */
    @Volatile internal var offset: Pair<String, Long>? = null
    @Volatile private var lastSearch = 0L

    /** When the server could last not be found, on the running clock; null while it answers. */
    @Volatile private var lost: Long? = null
        set(value) {
            field = value
            _online.value = value == null
        }

    private val _online = MutableStateFlow(true)

    /** False from when the server could not be found until it answers again. */
    val online: StateFlow<Boolean> = _online.asStateFlow()

    /** Right after the server could not be found nobody should have to wait for it once more. */
    internal val away: Boolean get() = lost?.let { System.nanoTime() - it < 15_000_000_000 } == true

    /**
     * Looks for the server again after a request could not reach it (the phone changed network, the server's address
     * changed, Wi-Fi went away while the server is on this phone). True when the server answers again.
     */
    suspend fun relocate(): Boolean {
        val before = session ?: return false
        return relocating.withLock {
            val s = session ?: return@withLock false
            if (s.serverUrl != before.serverUrl) return@withLock true
            if (System.currentTimeMillis() - lastSearch < 4000) return@withLock false
            lastSearch = System.currentTimeMillis()
            val found = locator.locate(s) ?: return@withLock false
            moveTo(s, found)
            true
        }
    }

    /** Asks only the address it had whether the server is back. Light enough to be done again and again. */
    suspend fun knock() {
        val s = session ?: return
        if ((if (s.serverId.isBlank()) locator.check(s.serverUrl) else locator.candidate(s, s.origin)) != null) lost = null
    }

    /**
     * After a network change: keeps the route through the right network, moves to 127.0.0.1 when the server is on this
     * phone (nothing can break that address), and looks for the server when its address stopped answering.
     */
    suspend fun checkConnection() {
        val s = session ?: return
        networks.bindFor(Addresses.host(s.serverUrl))
        if (s.serverId.isNotEmpty() && !Addresses.isLoopback(Addresses.host(s.serverUrl))) {
            val port = Addresses.port(s.serverUrl, if (s.isAurelLink) AurelLink.GATEWAY_PORT else AurelLink.JELLYFIN_PORT)
            locator.candidate(s, "http://127.0.0.1:$port")?.let { return relocating.withLock { moveTo(s, it) } }
        }
        val here = if (s.serverId.isBlank()) locator.check(s.serverUrl) else locator.candidate(s, s.origin)
        if (here != null) lost = null
        if (here == null) {
            lastSearch = 0
            if (!relocate()) lost = System.nanoTime()
        } else if (s.serverId.isEmpty() && here.serverId.isNotEmpty()) {
            relocating.withLock { moveTo(s, here) }
        }
    }

    private fun moveTo(s: Session, found: ServerLocator.Found) {
        if (session != s) return
        val next = s.at(found.origin).let { if (it.serverId.isEmpty()) it.copy(serverId = found.serverId) else it }
        networks.bindFor(Addresses.host(next.serverUrl))
        lost = null
        if (next == s) return
        session = next
        api.update(baseUrl = next.serverUrl, accessToken = next.token)
        onSessionChanged?.invoke(next)
    }

    internal fun isUnreachable(e: Throwable): Boolean {
        var t: Throwable? = e
        var depth = 0
        while (t != null && depth++ < 8) {
            if (t is java.io.IOException || t.javaClass.simpleName.contains("Timeout")) return true
            t = t.cause
        }
        return false
    }

    /** Header for video and image requests, so no credential is ever put in a URL. */
    fun authHeader(): String =
        AuthHeader.build(api.clientInfo.name, api.clientInfo.version, api.deviceInfo.id, api.deviceInfo.name, api.accessToken)

    // ---- Sign in ----

    /**
     * Adds `http://` when missing and tries the address with and without Jellyfin's port 8096 at once. Returns the
     * server that answered; the API points at it afterwards.
     */
    suspend fun probe(address: String): ServerLocator.Found = io(retry = false) {
        val raw = address.trim().trimEnd('/')
        if (raw.isEmpty()) throw IllegalStateException("No address")
        val withScheme = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "http://$raw"
        val candidates = buildList {
            add(withScheme)
            if (!Regex(":\\d+$").containsMatchIn(withScheme.substringAfter("://").substringBefore('/'))) {
                add(withScheme.replaceFirst(Regex("^(https?://[^/]+)"), "$1:8096"))
            }
            if (!Yts.isRoot(withScheme)) Addresses.origin(withScheme).let { o ->
                if (Regex(":\\d+$").containsMatchIn(o)) add(o + Yts.ROOT) else Yts.PORTS.forEach { add("$o:$it" + Yts.ROOT) }
            }
        }
        val found = ServerLocator.race(candidates) { locator.check(it) } ?: throw java.io.IOException("No server")
        networks.bindFor(Addresses.host(found.base))
        api.update(baseUrl = found.base, accessToken = null)
        found
    }

    suspend fun login(address: String, user: String, password: String, expectedId: String): Session = io(retry = false) {
        val server = probe(address)
        if (!AurelLink.matchesServer(expectedId, server.serverId)) throw java.io.IOException("Server changed")
        if (Yts.isRoot(server.base)) return@io linkLogin(server.base + "/k/" + locator.signIn(server.base, user, password), server.serverId)
        val result = api.authenticationApi.authenticateUserByName(user, password).content
        Session(server.base, server.name.ifEmpty { "Jellyfin" }, result.user!!.id, result.user!!.name ?: user, result.accessToken!!, server.serverId, listOf(server.origin))
    }

    /** Points the API at [server] and asks whether Quick Connect is on. */
    suspend fun quickConnectEnabled(server: ServerLocator.Found): Boolean = io(retry = false) {
        api.update(baseUrl = server.base, accessToken = null)
        api.authenticationApi.getQuickConnectEnabled().content
    }

    /** Returns (code to show, secret to poll). */
    suspend fun quickConnectStart(): Pair<String, String> = io(retry = false) {
        val r = api.authenticationApi.initiateQuickConnect().content
        r.code to r.secret
    }

    suspend fun quickConnectDone(secret: String): Boolean = io(retry = false) {
        api.authenticationApi.getQuickConnectState(secret).content.authenticated
    }

    suspend fun quickConnectLogin(server: ServerLocator.Found, secret: String): Session = io(retry = false) {
        if (Yts.isRoot(server.base)) return@io linkLogin(server.base + "/k/" + locator.allowedKey(server.base, secret), server.serverId)
        api.update(baseUrl = server.base, accessToken = null)
        val r = api.authenticationApi.authenticateWithQuickConnect(QuickConnectDto(secret = secret)).content
        Session(server.base, server.name.ifEmpty { "Jellyfin" }, r.user!!.id, r.user!!.name.orEmpty(), r.accessToken!!, server.serverId, listOf(server.origin))
    }

    /** First use is restricted to the supplied address. Never search a LAN by watch key. */
    suspend fun linkLogin(link: String, expectedId: String = ""): Session = io(retry = false) {
        val base = AurelLink.normalize(link)
        if (expectedId.isNotEmpty()) {
            locator.check(base.substringBeforeLast("/k/"), expectedId, gateway = true)
                ?: throw java.io.IOException("Unexpected gateway")
        }
        val found = locator.check(base, expectedId, reportFailure = true) ?: throw java.io.IOException("No server")
        networks.bindFor(Addresses.host(base))
        api.update(baseUrl = base, accessToken = AurelLink.PLACEHOLDER_TOKEN)
        val info = api.systemApi.getPublicSystemInfo().content
        if (!AurelLink.matchesServer(found.serverId, info.id.orEmpty())) throw java.io.IOException("Unexpected server")
        val me = api.userApi.getCurrentUser().content
        Session(base, info.serverName ?: "Aurel", me.id, me.name.orEmpty(), AurelLink.PLACEHOLDER_TOKEN, info.id.orEmpty(), listOf(found.origin))
    }

    /** What the server says to the account that is signed in. */
    enum class Welcome { WELCOME, REFUSED, AWAY }

    suspend fun welcome(): Welcome = try {
        withTimeoutOrNull(8_000) { io { api.userApi.getCurrentUser() }; Welcome.WELCOME } ?: Welcome.AWAY
    } catch (e: CancellationException) {
        throw e
    } catch (e: InvalidStatusException) {
        // A link that was taken back answers 404.
        if (e.status in listOf(401, 403, 404)) Welcome.REFUSED else Welcome.AWAY
    } catch (_: Exception) {
        Welcome.AWAY
    }

    /** Lets in the device that shows [code]. False when no device shows it, or no longer. */
    suspend fun admit(code: String): Boolean = try {
        io(retry = false) { api.authenticationApi.authorizeQuickConnect(code).content }
    } catch (e: InvalidStatusException) {
        if (e.status == 404 || e.status == 400) false else throw e
    }

    /** Ends the session of an account that is not in use, if its server can be reached. */
    suspend fun end(other: Session) {
        if (other.isAurelLink) return
        withTimeoutOrNull(4_000) { runCatching { jellyfin.createApi(baseUrl = other.serverUrl, accessToken = other.token).sessionApi.reportSessionEnded() } }
    }

    suspend fun logout() {
        runCatching { io { if (session?.isAurelLink == false) api.sessionApi.reportSessionEnded() } }
        use(null)
    }

    // ---- Browsing ----

    internal val fields = listOf(ItemFields.OVERVIEW, ItemFields.GENRES, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO, ItemFields.CHILD_COUNT)

    /** The libraries this account sees. Music and Live TV are no part of this app. */
    suspend fun libraries(): List<Library> = io {
        api.userViewApi.getUserViews(userId = userId).content.items.filter { it.collectionType != CollectionType.LIVETV && it.collectionType != CollectionType.MUSIC }.map {
            Library(it.id, it.name.orEmpty(), it.collectionType?.serialName, image(it.id, ImageType.PRIMARY, it.imageTags?.get(ImageType.PRIMARY), 600))
        }
    }

    suspend fun resume(): List<Item> = io {
        api.libraryApi.getResumeItems(GetResumeItemsRequest(userId = userId, limit = 20, fields = fields, enableUserData = true)).content.items.map(::map)
    }

    suspend fun nextUp(): List<Item> = io {
        api.showApi.getNextUp(GetNextUpRequest(userId = userId, limit = 20, fields = fields, enableUserData = true)).content.items.map(::map)
    }

    /** The episode this user should watch next in one series: the unfinished one, or the first not seen. */
    suspend fun nextIn(seriesId: UUID): Item? = orKept({ kept { episodes(seriesId) }.let { all -> all.firstOrNull { it.positionMs > 0 && !it.played } ?: all.firstOrNull { !it.played } } }) {
        api.showApi.getNextUp(GetNextUpRequest(userId = userId, seriesId = seriesId, limit = 1, fields = fields, enableUserData = true, enableResumable = true))
            .content.items.firstOrNull()?.let(::map)
    }

    suspend fun latest(libraryId: UUID): List<Item> = io {
        api.libraryApi.getLatestMedia(GetLatestMediaRequest(userId = userId, parentId = libraryId, limit = 20, fields = fields, enableUserData = true)).content.map(::map)
    }

    suspend fun items(
        parentId: UUID?,
        sort: SortBy = SortBy.NAME,
        ascending: Boolean = true,
        filter: ItemFilter = ItemFilter.ALL,
        search: String? = null,
        start: Int = 0,
        limit: Int = 60,
        kinds: List<BaseItemKind>? = null,
    ): Page = page(Query(parentId, sort, ascending, filter), start, limit, search, kinds)

    suspend fun item(id: UUID): Item {
        // Whoever opens an episode wants to read of it.
        suspend fun ask() = map(api.libraryApi.getItem(itemId = id, userId = userId).content, story = true)
        val here = kept { item(id) } ?: return io { ask() }
        // The device knows enough of a title it keeps: nobody waits long for the server then.
        val fresh = withTimeoutOrNull(PATIENCE_MS) { orKept({ here }) { ask() } } ?: return here
        val unsaid = kept { record(id) }?.seen != null
        return if (unsaid) fresh.copy(positionMs = here.positionMs, played = here.played) else fresh
    }

    suspend fun seasons(seriesId: UUID): List<Item> = orKept({ kept { seasons(seriesId) }.takeIf { kept { episodes(seriesId) }.isNotEmpty() } }) {
        api.showApi.getSeasons(GetSeasonsRequest(seriesId = seriesId, userId = userId, enableUserData = true)).content.items.map(::map)
    }

    suspend fun episodes(seriesId: UUID, seasonId: UUID?): List<Item> = orKept({ kept { episodes(seriesId, seasonId) }.ifEmpty { null } }) {
        api.showApi.getEpisodes(GetEpisodesRequest(seriesId = seriesId, seasonId = seasonId, userId = userId, fields = fields, enableUserData = true)).content.items.map(::map)
    }

    /** Up to [limit] episodes that follow [episode] in its series. */
    suspend fun following(episode: Item, limit: Int): List<Item> = io {
        val seriesId = episode.seriesId ?: return@io emptyList()
        api.showApi.getEpisodes(GetEpisodesRequest(seriesId = seriesId, userId = userId, startItemId = episode.id, limit = limit + 1, enableUserData = true))
            .content.items.map(::map).filter { it.id != episode.id && !it.missing }.take(limit)
    }

    /** The episode after [episode] in the series, or null. */
    suspend fun nextEpisode(episode: Item): Item? = beside(episode, 1)

    suspend fun previousEpisode(episode: Item): Item? = beside(episode, -1)

    private suspend fun beside(episode: Item, step: Int): Item? = orKept({ kept { beside(episode, step) } }) {
        val seriesId = episode.seriesId ?: return@orKept null
        val list = api.showApi.getEpisodes(GetEpisodesRequest(seriesId = seriesId, userId = userId, adjacentTo = episode.id, enableUserData = true)).content.items
        val i = list.indexOfFirst { it.id == episode.id }
        if (i < 0) null else list.getOrNull(i + step)?.let(::map)?.takeUnless { it.missing }
    }

    suspend fun similar(id: UUID): List<Item> = io {
        api.libraryApi.getSimilarItems(GetSimilarItemsRequest(itemId = id, userId = userId, limit = 12, fields = fields)).content.items.map(::map)
    }

    suspend fun setFavorite(id: UUID, favorite: Boolean) = io {
        if (favorite) api.userDataApi.markFavoriteItem(itemId = id, userId = userId) else api.userDataApi.unmarkFavoriteItem(itemId = id, userId = userId)
        Unit
    }

    suspend fun setPlayed(id: UUID, played: Boolean) = orKept({ kept { record(id) }?.let { downloads.watched(id, 0, played) } }) {
        if (played) api.userDataApi.markPlayedItem(itemId = id, userId = userId) else api.userDataApi.markUnplayedItem(itemId = id, userId = userId)
        downloads.watched(id, 0, played, known = true)
    }

    /**
     * Keeps the language choices on the Jellyfin account too, when the server allows it: the other devices follow them. Back on
     * "automatic" only what was set from here is taken off the account again.
     */
    suspend fun saveLanguages(before: PlayerSettings, now: PlayerSettings) = quiet {
        val me = api.userApi.getCurrentUser().content
        val config = me.configuration ?: return@quiet
        fun next(there: String?, old: String, new: String) = when {
            old == new -> there
            new.isNotBlank() -> new
            else -> there.takeIf { it != old }
        }
        val audio = next(config.audioLanguagePreference, before.audioLanguage, now.audioLanguage)
        val changed = config.copy(
            audioLanguagePreference = audio,
            subtitleLanguagePreference = next(config.subtitleLanguagePreference, before.subtitleLanguage, now.subtitleLanguage),
            playDefaultAudioTrack = if (audio == config.audioLanguagePreference) config.playDefaultAudioTrack else audio == null,
        )
        if (changed != config) api.userApi.updateUserConfiguration(userId = me.id, data = changed)
    }

    @Volatile private var asked: Pair<UUID, Habits>? = null

    /** What the account said last about languages, for when the server is away. */
    val lastHabits: Habits? get() = asked?.takeIf { it.first == session?.userId }?.second

    /** What the account says about languages now. It is not worth a long wait. */
    suspend fun habits(): Habits? {
        val me = withTimeoutOrNull(PATIENCE_MS) { runCatching { withContext(Dispatchers.IO) { api.userApi.getCurrentUser().content } }.getOrNull() } ?: return lastHabits
        return me.configuration?.let(Habits::of)?.also { asked = me.id to it }
    }

    // ---- Playback ----

    /** What to play for a title: its kept file when there is one, unless it has to be converted or another version is asked for. */
    suspend fun stream(itemId: UUID, settings: PlayerSettings, forceTranscode: Boolean, picks: Picks = Picks()): StreamInfo {
        if (!forceTranscode) keptStream(itemId, picks)?.let { return it }
        return serverStream(itemId, settings, forceTranscode, picks)
    }

    /** [far] is for a screen that fetches the title itself: what it can show, and from where on. */
    internal suspend fun serverStream(itemId: UUID, settings: PlayerSettings, forceTranscode: Boolean, picks: Picks, far: Far? = null): StreamInfo = io { coroutineScope {
        val habits = async { habits() }
        val item = api.libraryApi.getItem(itemId = itemId, userId = userId).content
        val origin = session?.source
        val effective = settings.forSource(origin)
        val canTranscode = origin != Source.AURELIO
        val convert = forceTranscode && canTranscode
        val maxBitrate = if (effective.maxBitrateMbps > 0) effective.maxBitrateMbps * 1_000_000 else 200_000_000
        val taste = far?.profile ?: deviceProfile(maxBitrate)
        val info = api.mediaInfoApi.getPostedPlaybackInfo(
            itemId,
            PlaybackInfoDto(
                userId = userId,
                maxStreamingBitrate = taste.maxStreamingBitrate,
                startTimeTicks = far?.startMs?.let(Segments::msToTicks),
                mediaSourceId = picks.version,
                audioStreamIndex = picks.audio,
                subtitleStreamIndex = picks.subtitle,
                deviceProfile = taste,
                enableDirectPlay = !convert && effective.playbackMode != PlaybackMode.TRANSCODE,
                enableDirectStream = !convert && effective.playbackMode != PlaybackMode.TRANSCODE,
                enableTranscoding = canTranscode,
                allowVideoStreamCopy = far?.careful?.not(),
                allowAudioStreamCopy = far?.careful?.not(),
                autoOpenLiveStream = true,
            ),
        ).content
        val source = info.mediaSources.firstOrNull { it.id == picks.version } ?: info.mediaSources.firstOrNull() ?: error("No media source")
        val support = SourceSupport(source.supportsDirectPlay, source.supportsDirectStream, source.transcodingUrl.takeIf { canTranscode })
        val method = StreamDecision.choose(support, effective.playbackMode, convert) ?: error("This file cannot be played")
        val url = when (method) {
            PlayMethod.DIRECT_PLAY -> api.createUrl(
                "/Videos/{itemId}/stream",
                pathParameters = mapOf("itemId" to itemId),
                queryParameters = mapOf("static" to true, "mediaSourceId" to source.id, "playSessionId" to info.playSessionId),
                ignorePathParameters = false,
            )
            else -> api.baseUrl!!.trimEnd('/') + Urls.stripCredentials(source.transcodingUrl ?: error("No transcoding URL"))
        }
        val mapped = map(item)
        // With no language set in this player, the sound begins as the account has it: with the track heard last, or in its language.
        val heard = picks.audio ?: source.defaultAudioStreamIndex.takeIf { settings.audioLanguage.isBlank() }
        describe(
            mapped, Yts.media(url), method, source, picks.copy(audio = heard), support, segments(itemId, mapped), trickplay(item, source.id),
            source.mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }.map { track(it, itemId, source.id) },
        ).copy(playSessionId = info.playSessionId, subtitleDefault = source.defaultSubtitleStreamIndex, habits = habits.await())
    } }

    /** A screen's side of a request. A [careful] one gets nothing that was not made for it. */
    internal class Far(val profile: DeviceProfile, val startMs: Long, val careful: Boolean)

    internal fun describe(
        item: Item, url: String, method: PlayMethod, source: MediaSourceInfo, picks: Picks, support: SourceSupport,
        segments: List<Segment>, trickplay: Trickplay?, subtitles: List<TrackInfo>,
    ): StreamInfo {
        val streams = source.mediaStreams.orEmpty()
        val video = streams.firstOrNull { it.type == MediaStreamType.VIDEO }
        val audio = streams.filter { it.type == MediaStreamType.AUDIO }
        return StreamInfo(
            item = item,
            url = url,
            method = method,
            mediaSourceId = source.id ?: item.id.toString(),
            playSessionId = null,
            container = source.container,
            videoCodec = video?.codec,
            videoRange = video?.videoRangeType?.serialName,
            width = video?.width,
            height = video?.height,
            bitrate = source.bitrate,
            audio = audio.map { track(it) },
            subtitles = subtitles,
            audioPick = picks.audio?.let { pick -> audio.indexOfFirst { it.index == pick }.takeIf { it >= 0 } },
            subtitlePick = picks.subtitle,
            segments = segments,
            support = support,
            trickplay = trickplay,
        )
    }

    internal fun trickplay(item: BaseItemDto, sourceId: String?): Trickplay? {
        val all = item.trickplay.orEmpty()
        val bySource = all[sourceId] ?: all[item.id.toString().replace("-", "")] ?: all.values.firstOrNull() ?: return null
        val (width, t) = bySource.entries.minByOrNull { it.key.toIntOrNull() ?: 0 } ?: return null
        return Trickplay(width.toIntOrNull() ?: t.width, t.height, t.tileWidth, t.tileHeight, t.thumbnailCount, t.interval.toLong()).takeIf { it.valid() }
    }

    /** One tile image of the seek preview. The request carries the Authorization header, never a token in the URL. */
    internal fun trickplayUrl(itemId: UUID, width: Int, tile: Int, sourceId: String): String =
        api.createUrl("/Videos/$itemId/Trickplay/$width/$tile.jpg", queryParameters = mapOf("mediaSourceId" to sourceId)).let(Yts::media)

    /** The same for what is playing, which may have it on this device. */
    suspend fun preview(s: StreamInfo, tile: Int): String? {
        val width = s.trickplay?.width ?: return null
        val here = if (s.local) kept { record(s.item.id) }?.tile(width, tile)?.takeIf { it.isFile } else null
        return here?.let(Downloads::address) ?: trickplayUrl(s.item.id, width, tile, s.mediaSourceId)
    }

    internal fun track(s: org.jellyfin.sdk.model.api.MediaStream, itemId: UUID? = null, sourceId: String? = null) = TrackInfo(
        index = s.index,
        title = s.displayTitle ?: s.title ?: s.language ?: "#${s.index}",
        language = s.language,
        codec = s.codec,
        forced = s.isForced,
        hearingImpaired = s.isHearingImpaired == true,
        default = s.isDefault,
        external = s.isExternal,
        deliveryUrl = s.deliveryUrl?.takeIf { s.deliveryMethod == SubtitleDeliveryMethod.EXTERNAL }
            ?.let { api.baseUrl!!.trimEnd('/') + Urls.stripCredentials(it) }
            ?: if (itemId != null && sourceId != null && s.type == MediaStreamType.SUBTITLE && SubtitleFormats.isText(s.codec)) {
                // Embedded text subtitles too: the server extracts them, so the player can shift their timing.
                subtitleUrl(itemId, sourceId, s.index, s.codec)
            } else {
                null
            },
    )

    private fun subtitleUrl(itemId: UUID, sourceId: String, index: Int, codec: String?): String = api.createUrl(
        "/Videos/{itemId}/{sourceId}/Subtitles/{index}/0/Stream.{format}",
        pathParameters = mapOf("itemId" to itemId, "sourceId" to sourceId, "index" to index, "format" to SubtitleFormats.extension(codec)),
        ignorePathParameters = false,
    )

    /** The item's subtitles as the server has them now (after a download, for example). */
    suspend fun subtitles(itemId: UUID, sourceId: String): List<TrackInfo> = io {
        val item = api.libraryApi.getItem(itemId = itemId, userId = userId).content
        val source = item.mediaSources.orEmpty().firstOrNull { it.id == sourceId }
        (source?.mediaStreams ?: item.mediaStreams).orEmpty()
            .filter { it.type == MediaStreamType.SUBTITLE }
            .map { track(it, itemId, sourceId) }
    }

    /** Subtitles the server's providers (OpenSubtitles and others) offer for the item, best first. */
    suspend fun searchSubtitles(itemId: UUID, language: String): List<RemoteSubtitle> = patiently { api ->
        api.subtitleApi.searchRemoteSubtitles(itemId = itemId, language = language).content.map {
            RemoteSubtitle(
                id = it.id.orEmpty(),
                name = it.name ?: it.comment ?: it.id.orEmpty(),
                provider = it.providerName,
                format = it.format,
                downloads = it.downloadCount,
                rating = it.communityRating,
                hearingImpaired = it.hearingImpaired == true,
                language = it.threeLetterIsoLanguageName ?: language,
                exact = it.isHashMatch == true,
                forced = it.forced == true,
                machine = it.machineTranslated == true || it.aiTranslated == true,
                author = it.author?.takeIf(String::isNotBlank),
                fps = it.frameRate?.takeIf { rate -> rate > 0 },
            )
        }.filter { it.id.isNotEmpty() }.distinctBy { it.id }.sortedWith(compareBy({ !it.exact }, { -(it.downloads ?: 0) }))
    }

    /** Saves a found subtitle beside the video on the server. */
    suspend fun downloadSubtitle(itemId: UUID, subtitleId: String) = patiently { api ->
        api.subtitleApi.downloadRemoteSubtitles(itemId = itemId, subtitleId = subtitleId)
        Unit
    }

    /** The sound of a title from a moment on, one channel and nothing left out: the server reads any format, so the player need not. */
    internal fun soundUrl(itemId: UUID, version: String?, fromMs: Long, session: String): String = api.createUrl(
        "/Audio/{itemId}/stream.wav",
        pathParameters = mapOf("itemId" to itemId),
        queryParameters = mapOf(
            "audioCodec" to "pcm_s16le", "audioChannels" to 1, "audioSampleRate" to Sound.RATE, "startTimeTicks" to Segments.msToTicks(fromMs),
            "mediaSourceId" to version, "deviceId" to api.deviceInfo.id, "playSessionId" to session,
        ),
        ignorePathParameters = false,
    )

    /** Where the server is told that nobody listens any more. */
    internal fun silenceUrl(session: String): String =
        api.createUrl("/Videos/ActiveEncodings", queryParameters = mapOf("deviceId" to api.deviceInfo.id, "playSessionId" to session))

    internal suspend fun segments(itemId: UUID, item: Item): List<Segment> {
        val server = runCatching {
            api.mediaSegmentApi.getItemSegments(itemId).content.items.mapNotNull {
                val type = when (it.type) {
                    MediaSegmentType.INTRO -> SegmentType.INTRO
                    MediaSegmentType.OUTRO -> SegmentType.OUTRO
                    MediaSegmentType.RECAP -> SegmentType.RECAP
                    MediaSegmentType.PREVIEW -> SegmentType.PREVIEW
                    MediaSegmentType.COMMERCIAL -> SegmentType.COMMERCIAL
                    else -> return@mapNotNull null
                }
                Segment(type, Segments.ticksToMs(it.startTicks), Segments.ticksToMs(it.endTicks))
            }
        }.getOrDefault(emptyList())
        return Segments.merge(server, Segments.fromChapters(item.chapters, item.runtimeMs ?: 0))
    }

    /**
     * [audio] and [subtitle] are the stream indexes in use: the server remembers them for the next time. The [volume], in
     * percent, is for other devices that control this one.
     */
    suspend fun reportStart(s: StreamInfo, positionMs: Long, audio: Int? = null, subtitle: Int? = null, volume: Int? = null) = if (!history) Unit else tell(s, positionMs) {
        api.sessionApi.reportPlaybackStart(
            PlaybackStartInfo(
                canSeek = true, itemId = s.item.id, mediaSourceId = s.mediaSourceId, playSessionId = s.playSessionId,
                audioStreamIndex = audio, subtitleStreamIndex = subtitle,
                positionTicks = Segments.msToTicks(positionMs), isPaused = false, isMuted = volume == 0, volumeLevel = volume,
                playMethod = s.method.api(), repeatMode = RepeatMode.REPEAT_NONE, playbackOrder = PlaybackOrder.DEFAULT,
            ),
        )
    }

    suspend fun reportProgress(s: StreamInfo, positionMs: Long, paused: Boolean, audio: Int? = null, subtitle: Int? = null, volume: Int? = null) = if (!history) convert(s) { api.sessionApi.pingPlaybackSession(it) } else tell(s, positionMs) {
        api.sessionApi.reportPlaybackProgress(
            PlaybackProgressInfo(
                canSeek = true, itemId = s.item.id, mediaSourceId = s.mediaSourceId, playSessionId = s.playSessionId,
                audioStreamIndex = audio, subtitleStreamIndex = subtitle,
                positionTicks = Segments.msToTicks(positionMs), isPaused = paused, isMuted = volume == 0, volumeLevel = volume,
                playMethod = s.method.api(), repeatMode = RepeatMode.REPEAT_NONE, playbackOrder = PlaybackOrder.DEFAULT,
            ),
        )
    }

    /** Without a history the server still hears that what it converts is needed, or no longer, and nothing else. */
    private suspend fun convert(s: StreamInfo, call: suspend (playSessionId: String) -> Unit) {
        val id = s.playSessionId
        if (!s.local && s.method == PlayMethod.TRANSCODE && id != null) quiet { call(id) }
    }

    suspend fun reportStop(s: StreamInfo, positionMs: Long) {
        if (!history) return convert(s) {
            api.request(HttpMethod.DELETE, "/Videos/ActiveEncodings", queryParameters = mapOf("deviceId" to api.deviceInfo.id, "playSessionId" to it))
        }
        tell(s, positionMs) { stopped(s, positionMs) }
        if (s.local && downloads.tidy && kept { record(s.item.id) }?.played == true) downloads.remove(listOf(s.item.id))
    }

    private suspend fun stopped(s: StreamInfo, positionMs: Long) {
        api.sessionApi.reportPlaybackStopped(
            PlaybackStopInfo(
                itemId = s.item.id, mediaSourceId = s.mediaSourceId, playSessionId = s.playSessionId,
                positionTicks = Segments.msToTicks(positionMs), failed = false,
            ),
        )
    }

    /** A kept title's position is noted here first: the server may be away, and is told later then. Nobody waits long for it. */
    private suspend fun tell(s: StreamInfo, positionMs: Long, call: suspend () -> Unit) {
        if (!s.local) return quiet(call)
        downloads.watched(s.item.id, positionMs)
        if (away) return
        val heard = withTimeoutOrNull(PATIENCE_MS) { runCatching { withContext(Dispatchers.IO) { call() } } } ?: return
        if (heard.isSuccess) downloads.told(s.item.id) else if (isUnreachable(heard.exceptionOrNull()!!)) lost = System.nanoTime()
    }

    private fun PlayMethod.api() = when (this) {
        PlayMethod.DIRECT_PLAY -> ApiPlayMethod.DIRECT_PLAY
        PlayMethod.DIRECT_STREAM -> ApiPlayMethod.DIRECT_STREAM
        PlayMethod.TRANSCODE -> ApiPlayMethod.TRANSCODE
    }

    /** Containers and codecs ExoPlayer (with the FFmpeg extension) plays; the rest is transcoded. */
    private fun deviceProfile(maxBitrate: Int) = DeviceProfile(
        name = "Aurel Player",
        maxStreamingBitrate = maxBitrate,
        maxStaticBitrate = maxBitrate,
        directPlayProfiles = listOf(
            DirectPlayProfile(
                container = "mp4,m4v,mkv,webm,mov,ts,mpegts,avi",
                videoCodec = "h264,hevc,vp8,vp9,av1,mpeg4,mpeg2video",
                audioCodec = "aac,mp3,mp2,ac3,eac3,flac,alac,opus,vorbis,dts,truehd,pcm_s16le,pcm_s24le",
                type = DlnaProfileType.VIDEO,
            ),
        ),
        transcodingProfiles = listOf(
            TranscodingProfile(
                container = "ts", type = DlnaProfileType.VIDEO, videoCodec = "h264,hevc", audioCodec = "aac,ac3,eac3",
                protocol = MediaStreamProtocol.HLS, estimateContentLength = false, transcodeSeekInfo = TranscodeSeekInfo.AUTO,
                copyTimestamps = false, context = EncodingContext.STREAMING, enableSubtitlesInManifest = false,
                maxAudioChannels = "8", minSegments = 1, segmentLength = 0, breakOnNonKeyFrames = true,
                conditions = emptyList(), enableAudioVbrEncoding = true,
            ),
        ),
        containerProfiles = emptyList(),
        codecProfiles = emptyList(),
        subtitleProfiles = listOf("srt", "subrip", "ass", "ssa", "vtt", "webvtt").flatMap {
            listOf(SubtitleProfile(format = it, method = SubtitleDeliveryMethod.EXTERNAL), SubtitleProfile(format = it, method = SubtitleDeliveryMethod.EMBED))
        } + listOf("pgssub", "dvdsub", "dvbsub").map { SubtitleProfile(format = it, method = SubtitleDeliveryMethod.EMBED) },
    )

    // ---- Mapping ----

    internal fun image(id: UUID, type: ImageType, tag: String?, maxWidth: Int, veiled: Boolean = false): String? = tag?.let {
        api.createUrl(
            "/Items/{itemId}/Images/{imageType}",
            pathParameters = mapOf("itemId" to id, "imageType" to type.serialName),
            // So few points, drawn large, show no more than the colours.
            queryParameters = mapOf((if (veiled) "width" to 14 else "maxWidth" to maxWidth), "tag" to it, "quality" to 90),
            ignorePathParameters = false,
        ).let(Yts::media)
    }

    fun map(d: BaseItemDto): Item = map(d, clear = false)

    /** A [clear] title shows its picture and its [story] whatever is hidden elsewhere. */
    internal fun map(d: BaseItemDto, clear: Boolean = false, story: Boolean = clear): Item {
        val kind = when (d.type) {
            BaseItemKind.MOVIE -> ItemKind.MOVIE
            BaseItemKind.SERIES -> ItemKind.SERIES
            BaseItemKind.SEASON -> ItemKind.SEASON
            BaseItemKind.EPISODE -> ItemKind.EPISODE
            BaseItemKind.BOX_SET -> ItemKind.COLLECTION
            BaseItemKind.PLAYLIST -> ItemKind.PLAYLIST
            BaseItemKind.PERSON -> ItemKind.PERSON
            BaseItemKind.FOLDER, BaseItemKind.COLLECTION_FOLDER -> ItemKind.FOLDER
            BaseItemKind.VIDEO, BaseItemKind.MUSIC_VIDEO, BaseItemKind.TRAILER -> ItemKind.VIDEO
            else -> ItemKind.OTHER
        }
        val tags = d.imageTags.orEmpty()
        val veiled = veil && !clear && kind == ItemKind.EPISODE && d.userData?.let { it.played || it.playbackPositionTicks > 0 } != true
        val poster = when {
            tags[ImageType.PRIMARY] != null && kind != ItemKind.EPISODE -> image(d.id, ImageType.PRIMARY, tags[ImageType.PRIMARY], 480)
            d.seriesId != null && d.seriesPrimaryImageTag != null -> image(d.seriesId!!, ImageType.PRIMARY, d.seriesPrimaryImageTag, 480)
            else -> image(d.id, ImageType.PRIMARY, tags[ImageType.PRIMARY], 480)
        }
        val backdrop = d.backdropImageTags?.firstOrNull()?.let { image(d.id, ImageType.BACKDROP, it, 1280) }
            ?: d.parentBackdropImageTags?.firstOrNull()?.let { image(d.parentBackdropItemId ?: d.id, ImageType.BACKDROP, it, 1280) }
        val thumb = when (kind) {
            ItemKind.EPISODE -> image(d.id, ImageType.PRIMARY, tags[ImageType.PRIMARY], 640, veiled)
            else -> image(d.id, ImageType.THUMB, tags[ImageType.THUMB], 640)
                ?: d.parentThumbImageTag?.let { image(d.parentThumbItemId ?: d.id, ImageType.THUMB, it, 640) }
        } ?: backdrop
        val user = d.userData
        // Use dimensions already supplied with the title, without requesting playback info.
        val video = d.mediaStreams?.firstOrNull { it.type == MediaStreamType.VIDEO }
            ?: d.mediaSources?.firstOrNull()?.mediaStreams?.firstOrNull { it.type == MediaStreamType.VIDEO }
        val width = video?.width ?: 0
        val height = video?.height ?: 0
        val tech = (d.mediaStreams ?: d.mediaSources?.firstOrNull()?.mediaStreams)?.let(::tech)
        return Item(
            id = d.id,
            name = d.name.orEmpty(),
            kind = kind,
            overview = d.overview.takeIf { story || !veiled },
            year = d.productionYear,
            runtimeMs = d.runTimeTicks?.let(Segments::ticksToMs),
            rating = d.communityRating,
            critics = d.criticRating,
            officialRating = d.officialRating,
            genres = d.genres.orEmpty(),
            seriesId = d.seriesId,
            seriesName = d.seriesName,
            seasonId = d.seasonId,
            index = d.indexNumber,
            parentIndex = d.parentIndexNumber,
            played = user?.played == true,
            favorite = user?.isFavorite == true,
            positionMs = user?.playbackPositionTicks?.let(Segments::ticksToMs) ?: 0,
            unplayedCount = user?.unplayedItemCount,
            resolution = if (width > 0 && height > 0) "${width}×$height" else null,
            tech = tech,
            hash = d.imageBlurHashes?.let { all -> (all[ImageType.BACKDROP] ?: all[ImageType.THUMB] ?: all[ImageType.PRIMARY])?.values?.firstOrNull() },
            posterUrl = poster,
            thumbUrl = thumb,
            backdropUrl = backdrop,
            logoUrl = image(d.id, ImageType.LOGO, tags[ImageType.LOGO], 600)
                ?: d.parentLogoImageTag?.let { image(d.parentLogoItemId ?: d.id, ImageType.LOGO, it, 600) },
            people = people(d.people.orEmpty()),
            tagline = d.taglines?.firstOrNull { it.isNotBlank() },
            studios = d.studios.orEmpty().mapNotNull { it.name?.takeIf(String::isNotBlank) },
            versions = d.mediaSources.orEmpty().mapNotNull(::version),
            trailers = d.remoteTrailers.orEmpty().mapNotNull { t -> t.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { Trailer(t.name.orEmpty(), it) } },
            links = d.externalUrls.orEmpty().mapNotNull { l -> l.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { Link(l.name.orEmpty().ifBlank { it }, it) } },
            localTrailers = d.localTrailerCount ?: 0,
            extras = d.specialFeatureCount ?: 0,
            canDelete = d.canDelete == true,
            entryId = d.playlistItemId,
            since = d.premiereDate?.epochDay(),
            until = d.endDate?.epochDay(),
            place = d.productionLocations?.firstOrNull { it.isNotBlank() }.takeIf { kind == ItemKind.PERSON },
            childCount = d.childCount,
            missing = d.locationType == LocationType.VIRTUAL,
            imdb = d.providerIds?.entries?.firstOrNull { it.key.equals("imdb", true) }?.value?.takeIf { it.startsWith("tt") },
            chapters = d.chapters.orEmpty().map { Chapter(it.name.orEmpty(), Segments.ticksToMs(it.startPositionTicks)) },
        )
    }

    private fun tech(all: List<MediaStream>): MediaTech? {
        val video = all.firstOrNull { it.type == MediaStreamType.VIDEO }
        val sound = all.filter { it.type == MediaStreamType.AUDIO }.let { a -> a.firstOrNull { it.isDefault } ?: a.firstOrNull() }
        return MediaTech(
            quality = MediaTech.quality(video?.width ?: 0, video?.height ?: 0),
            range = MediaTech.range(video?.videoRangeType?.serialName),
            sound = MediaTech.sound(sound?.channels, sound?.audioSpatialFormat?.serialName),
            subtitles = all.filter { it.type == MediaStreamType.SUBTITLE }.mapNotNull { it.language }.distinct(),
        ).takeUnless { it.isEmpty }
    }

    private fun version(s: MediaSourceInfo): Version? {
        val streams = s.mediaStreams.orEmpty()
        val video = streams.firstOrNull { it.type == MediaStreamType.VIDEO }
        return Version(
            id = s.id ?: return null,
            name = s.name.orEmpty(),
            tech = tech(streams),
            container = s.container,
            bytes = s.size,
            bitrate = s.bitrate,
            path = s.path,
            video = video?.let { VideoInfo(it.codec, it.width ?: 0, it.height ?: 0, it.averageFrameRate ?: it.realFrameRate, it.bitDepth, MediaTech.range(it.videoRangeType.serialName), it.bitRate) },
            audio = streams.filter { it.type == MediaStreamType.AUDIO }.map { track(it) },
            subtitles = streams.filter { it.type == MediaStreamType.SUBTITLE }.map { track(it) },
        )
    }

    /** The cast, then the few behind the camera a viewer looks for. */
    private fun people(all: List<BaseItemPerson>): List<Person> {
        val jobs = mapOf(PersonKind.DIRECTOR to Job.DIRECTOR, PersonKind.CREATOR to Job.WRITER, PersonKind.WRITER to Job.WRITER, PersonKind.PRODUCER to Job.PRODUCER, PersonKind.COMPOSER to Job.COMPOSER)
        val (crew, cast) = all.partition { it.type in jobs }
        return (cast.take(20) + crew.sortedBy { jobs.getValue(it.type).ordinal }.take(8)).map {
            Person(it.id, it.name.orEmpty(), it.role?.takeIf(String::isNotBlank), image(it.id, ImageType.PRIMARY, it.primaryImageTag, 240), jobs[it.type])
        }
    }

    /** The player needs the way to the server for itself now: what comes to be kept waits for a while. */
    fun hurry() {
        hurried = System.nanoTime()
    }

    @Volatile private var hurried: Long? = null
    internal val busy: Boolean get() = hurried?.let { System.nanoTime() - it < 3_000_000_000 } == true

    /** Runs a server call off the main thread; one that cannot reach the server looks for it and runs once more. */
    internal suspend fun <T> io(retry: Boolean = true, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block().also { if (retry) lost = null }
        } catch (e: Exception) {
            if (e is CancellationException || !retry || session == null || !isUnreachable(e)) throw e
            if (!relocate()) {
                lost = System.nanoTime()
                throw e
            }
            block()
        }
    }

    /** What the signed-in user keeps on this device. */
    internal suspend fun <T> kept(ask: suspend Downloads.() -> T): T {
        downloads.open(session?.userId)
        return downloads.ask()
    }

    /** The server's answer, or that of the [kept] titles while the server cannot be reached. */
    internal suspend fun <T> orKept(kept: suspend () -> T?, block: suspend () -> T): T {
        if (away) kept()?.let { return it }
        return try {
            io(block = block)
        } catch (e: Exception) {
            if (e is CancellationException || !isUnreachable(e)) throw e
            kept() ?: throw e
        }
    }

    internal suspend fun quiet(block: suspend () -> Unit) {
        runCatching { withContext(Dispatchers.IO) { block() } }
    }
}

/** The name its owner gave the device, as in "Living room TV": others see it when they choose where to play. */
private fun deviceName(context: Context): String =
    runCatching { android.provider.Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: android.os.Build.MODEL ?: "Android"

private fun installId(context: Context): String {
    val prefs = context.getSharedPreferences("install", Context.MODE_PRIVATE)
    return prefs.getString("id", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }
}

/** How long a title that is on this device waits for what the server knows of it. */
internal const val PATIENCE_MS = 1_500L

object Urls {
    private val credential = Regex("(?i)([?&])(api_key|ApiKey)=[^&]*&?")

    /** Removes `api_key` / `ApiKey` query parameters: the token goes in a header instead. */
    fun stripCredentials(url: String): String =
        credential.replace(url) { m -> if (m.value.endsWith("&")) m.groupValues[1] else "" }.trimEnd('?', '&')
}
