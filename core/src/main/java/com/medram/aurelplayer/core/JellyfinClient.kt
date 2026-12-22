package com.medram.aurelplayer.core

import android.content.Context
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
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
import org.jellyfin.sdk.createJellyfin
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.BaseItemPerson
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
    }

    val api: ApiClient =
        jellyfin.createApi(
            httpClientOptions = HttpClientOptions(requestTimeout = 30.seconds, connectTimeout = 5.seconds, socketTimeout = 30.seconds),
        )

    val networks = LocalNetworks(context)
    val locator = ServerLocator(context, networks)

    /** Called when the server moved to another address (new Wi-Fi, server on this phone, ...): save the session. */
    var onSessionChanged: ((Session) -> Unit)? = null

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
        if (here == null) {
            lastSearch = 0
            relocate()
        } else if (s.serverId.isEmpty() && here.serverId.isNotEmpty()) {
            relocating.withLock { moveTo(s, here) }
        }
    }

    private fun moveTo(s: Session, found: ServerLocator.Found) {
        if (session != s) return
        val next = s.at(found.origin).let { if (it.serverId.isEmpty()) it.copy(serverId = found.serverId) else it }
        networks.bindFor(Addresses.host(next.serverUrl))
        if (next == s) return
        session = next
        api.update(baseUrl = next.serverUrl, accessToken = next.token)
        onSessionChanged?.invoke(next)
    }

    private fun isUnreachable(e: Throwable): Boolean {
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
        }
        val found = ServerLocator.race(candidates) { locator.check(it) } ?: throw java.io.IOException("No server")
        networks.bindFor(Addresses.host(found.base))
        api.update(baseUrl = found.base, accessToken = null)
        found
    }

    suspend fun login(address: String, user: String, password: String, expectedId: String): Session = io(retry = false) {
        val server = probe(address)
        if (!AurelLink.matchesServer(expectedId, server.serverId)) throw java.io.IOException("Server changed")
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

    suspend fun logout() {
        runCatching { io { if (session?.isAurelLink == false) api.sessionApi.reportSessionEnded() } }
        use(null)
    }

    // ---- Browsing ----

    internal val fields = listOf(ItemFields.OVERVIEW, ItemFields.GENRES, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO, ItemFields.CHILD_COUNT)

    suspend fun libraries(): List<Library> = io {
        api.userViewApi.getUserViews(userId = userId).content.items.map {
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
    suspend fun nextIn(seriesId: UUID): Item? = io {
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

    suspend fun item(id: UUID): Item = io {
        map(api.libraryApi.getItem(itemId = id, userId = userId).content)
    }

    suspend fun seasons(seriesId: UUID): List<Item> = io {
        api.showApi.getSeasons(GetSeasonsRequest(seriesId = seriesId, userId = userId, enableUserData = true)).content.items.map(::map)
    }

    suspend fun episodes(seriesId: UUID, seasonId: UUID?): List<Item> = io {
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

    private suspend fun beside(episode: Item, step: Int): Item? = io {
        val seriesId = episode.seriesId ?: return@io null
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

    suspend fun setPlayed(id: UUID, played: Boolean) = io {
        if (played) api.userDataApi.markPlayedItem(itemId = id, userId = userId) else api.userDataApi.markUnplayedItem(itemId = id, userId = userId)
        Unit
    }

    /** Keeps the language choices on the Jellyfin account too, when the server allows it. */
    suspend fun saveLanguages(audio: String, subtitle: String) = quiet {
        val me = api.userApi.getCurrentUser().content
        val config = me.configuration ?: return@quiet
        api.userApi.updateUserConfiguration(
            userId = me.id,
            data = config.copy(
                audioLanguagePreference = audio.ifBlank { null },
                subtitleLanguagePreference = subtitle.ifBlank { null },
                playDefaultAudioTrack = audio.isBlank(),
            ),
        )
    }

    // ---- Playback ----

    suspend fun stream(itemId: UUID, settings: PlayerSettings, forceTranscode: Boolean, picks: Picks = Picks()): StreamInfo = io {
        val item = api.libraryApi.getItem(itemId = itemId, userId = userId).content
        val maxBitrate = if (settings.maxBitrateMbps > 0) settings.maxBitrateMbps * 1_000_000 else 200_000_000
        val info = api.mediaInfoApi.getPostedPlaybackInfo(
            itemId,
            PlaybackInfoDto(
                userId = userId,
                maxStreamingBitrate = maxBitrate,
                mediaSourceId = picks.version,
                audioStreamIndex = picks.audio,
                subtitleStreamIndex = picks.subtitle,
                deviceProfile = deviceProfile(maxBitrate),
                enableDirectPlay = !forceTranscode && settings.playbackMode != PlaybackMode.TRANSCODE,
                enableDirectStream = !forceTranscode && settings.playbackMode != PlaybackMode.TRANSCODE,
                enableTranscoding = true,
                autoOpenLiveStream = true,
            ),
        ).content
        val source = info.mediaSources.firstOrNull { it.id == picks.version } ?: info.mediaSources.firstOrNull() ?: error("No media source")
        val support = SourceSupport(source.supportsDirectPlay, source.supportsDirectStream, source.transcodingUrl)
        val method = StreamDecision.choose(support, settings.playbackMode, forceTranscode) ?: error("This file cannot be played")
        val url = when (method) {
            PlayMethod.DIRECT_PLAY -> api.createUrl(
                "/Videos/{itemId}/stream",
                pathParameters = mapOf("itemId" to itemId),
                queryParameters = mapOf("static" to true, "mediaSourceId" to source.id, "playSessionId" to info.playSessionId),
                ignorePathParameters = false,
            )
            else -> api.baseUrl!!.trimEnd('/') + Urls.stripCredentials(source.transcodingUrl ?: error("No transcoding URL"))
        }
        val streams = source.mediaStreams.orEmpty()
        val video = streams.firstOrNull { it.type == MediaStreamType.VIDEO }
        val audio = streams.filter { it.type == MediaStreamType.AUDIO }
        StreamInfo(
            item = map(item),
            url = url,
            method = method,
            mediaSourceId = source.id ?: itemId.toString(),
            playSessionId = info.playSessionId,
            container = source.container,
            videoCodec = video?.codec,
            videoRange = video?.videoRangeType?.serialName,
            width = video?.width,
            height = video?.height,
            bitrate = source.bitrate,
            audio = audio.map { track(it) },
            subtitles = streams.filter { it.type == MediaStreamType.SUBTITLE }.map { track(it, itemId, source.id) },
            audioPick = picks.audio?.let { pick -> audio.indexOfFirst { it.index == pick }.takeIf { it >= 0 } },
            subtitlePick = picks.subtitle,
            segments = segments(itemId, map(item)),
            support = support,
            trickplay = trickplay(item, source.id),
        )
    }

    private fun trickplay(item: BaseItemDto, sourceId: String?): Trickplay? {
        val all = item.trickplay.orEmpty()
        val bySource = all[sourceId] ?: all[item.id.toString().replace("-", "")] ?: all.values.firstOrNull() ?: return null
        val (width, t) = bySource.entries.minByOrNull { it.key.toIntOrNull() ?: 0 } ?: return null
        return Trickplay(width.toIntOrNull() ?: t.width, t.height, t.tileWidth, t.tileHeight, t.thumbnailCount, t.interval.toLong()).takeIf { it.valid() }
    }

    /** One tile image of the seek preview. The request carries the Authorization header, never a token in the URL. */
    fun trickplayUrl(itemId: UUID, width: Int, tile: Int, sourceId: String): String =
        api.createUrl("/Videos/$itemId/Trickplay/$width/$tile.jpg", queryParameters = mapOf("mediaSourceId" to sourceId))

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
    suspend fun searchSubtitles(itemId: UUID, language: String): List<RemoteSubtitle> = io {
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
            )
        }.filter { it.id.isNotEmpty() }.sortedByDescending { it.downloads ?: 0 }
    }

    /** Saves a found subtitle beside the video on the server. */
    suspend fun downloadSubtitle(itemId: UUID, subtitleId: String) = io {
        api.subtitleApi.downloadRemoteSubtitles(itemId = itemId, subtitleId = subtitleId)
        Unit
    }

    private suspend fun segments(itemId: UUID, item: Item): List<Segment> {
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
    suspend fun reportStart(s: StreamInfo, positionMs: Long, audio: Int? = null, subtitle: Int? = null, volume: Int? = null) = quiet {
        api.sessionApi.reportPlaybackStart(
            PlaybackStartInfo(
                canSeek = true, itemId = s.item.id, mediaSourceId = s.mediaSourceId, playSessionId = s.playSessionId,
                audioStreamIndex = audio, subtitleStreamIndex = subtitle,
                positionTicks = Segments.msToTicks(positionMs), isPaused = false, isMuted = volume == 0, volumeLevel = volume,
                playMethod = s.method.api(), repeatMode = RepeatMode.REPEAT_NONE, playbackOrder = PlaybackOrder.DEFAULT,
            ),
        )
    }

    suspend fun reportProgress(s: StreamInfo, positionMs: Long, paused: Boolean, audio: Int? = null, subtitle: Int? = null, volume: Int? = null) = quiet {
        api.sessionApi.reportPlaybackProgress(
            PlaybackProgressInfo(
                canSeek = true, itemId = s.item.id, mediaSourceId = s.mediaSourceId, playSessionId = s.playSessionId,
                audioStreamIndex = audio, subtitleStreamIndex = subtitle,
                positionTicks = Segments.msToTicks(positionMs), isPaused = paused, isMuted = volume == 0, volumeLevel = volume,
                playMethod = s.method.api(), repeatMode = RepeatMode.REPEAT_NONE, playbackOrder = PlaybackOrder.DEFAULT,
            ),
        )
    }

    suspend fun reportStop(s: StreamInfo, positionMs: Long) = quiet {
        api.sessionApi.reportPlaybackStopped(
            PlaybackStopInfo(
                itemId = s.item.id, mediaSourceId = s.mediaSourceId, playSessionId = s.playSessionId,
                positionTicks = Segments.msToTicks(positionMs), failed = false,
            ),
        )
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

    internal fun image(id: UUID, type: ImageType, tag: String?, maxWidth: Int): String? = tag?.let {
        api.createUrl(
            "/Items/{itemId}/Images/{imageType}",
            pathParameters = mapOf("itemId" to id, "imageType" to type.serialName),
            queryParameters = mapOf("maxWidth" to maxWidth, "tag" to it, "quality" to 90),
            ignorePathParameters = false,
        )
    }

    fun map(d: BaseItemDto): Item {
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
        val poster = when {
            tags[ImageType.PRIMARY] != null && kind != ItemKind.EPISODE -> image(d.id, ImageType.PRIMARY, tags[ImageType.PRIMARY], 480)
            d.seriesId != null && d.seriesPrimaryImageTag != null -> image(d.seriesId!!, ImageType.PRIMARY, d.seriesPrimaryImageTag, 480)
            else -> image(d.id, ImageType.PRIMARY, tags[ImageType.PRIMARY], 480)
        }
        val backdrop = d.backdropImageTags?.firstOrNull()?.let { image(d.id, ImageType.BACKDROP, it, 1280) }
            ?: d.parentBackdropImageTags?.firstOrNull()?.let { image(d.parentBackdropItemId ?: d.id, ImageType.BACKDROP, it, 1280) }
        val thumb = when (kind) {
            ItemKind.EPISODE -> image(d.id, ImageType.PRIMARY, tags[ImageType.PRIMARY], 640)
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
            overview = d.overview,
            year = d.productionYear,
            runtimeMs = d.runTimeTicks?.let(Segments::ticksToMs),
            rating = d.communityRating,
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
            localTrailers = d.localTrailerCount ?: 0,
            extras = d.specialFeatureCount ?: 0,
            canDelete = d.canDelete == true,
            entryId = d.playlistItemId,
            since = d.premiereDate?.epochDay(),
            until = d.endDate?.epochDay(),
            place = d.productionLocations?.firstOrNull { it.isNotBlank() }.takeIf { kind == ItemKind.PERSON },
            childCount = d.childCount,
            missing = d.locationType == LocationType.VIRTUAL,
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

    /** Runs a server call off the main thread; one that cannot reach the server looks for it and runs once more. */
    internal suspend fun <T> io(retry: Boolean = true, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: Exception) {
            if (e is CancellationException || !retry || session == null || !isUnreachable(e) || !relocate()) throw e
            block()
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

object Urls {
    private val credential = Regex("(?i)([?&])(api_key|ApiKey)=[^&]*&?")

    /** Removes `api_key` / `ApiKey` query parameters: the token goes in a header instead. */
    fun stripCredentials(url: String): String =
        credential.replace(url) { m -> if (m.value.endsWith("&")) m.groupValues[1] else "" }.trimEnd('?', '&')
}
