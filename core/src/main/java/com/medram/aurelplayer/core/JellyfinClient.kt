package com.medram.aurelplayer.core

import android.content.Context
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.client.extensions.authenticateUserByName
import org.jellyfin.sdk.api.client.extensions.authenticationApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.mediaSegmentApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.subtitleApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.api.client.extensions.userViewApi
import org.jellyfin.sdk.createJellyfin
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.DirectPlayProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.EncodingContext
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemFilter as ApiFilter
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.PlaybackOrder
import org.jellyfin.sdk.model.api.PlaybackProgressInfo
import org.jellyfin.sdk.model.api.PlaybackStartInfo
import org.jellyfin.sdk.model.api.PlaybackStopInfo
import org.jellyfin.sdk.model.api.QuickConnectDto
import org.jellyfin.sdk.model.api.RepeatMode
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.jellyfin.sdk.model.api.SubtitleProfile
import org.jellyfin.sdk.model.api.TranscodeSeekInfo
import org.jellyfin.sdk.model.api.TranscodingProfile
import org.jellyfin.sdk.model.api.request.GetEpisodesRequest
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetLatestMediaRequest
import org.jellyfin.sdk.model.api.request.GetNextUpRequest
import org.jellyfin.sdk.model.api.request.GetResumeItemsRequest
import org.jellyfin.sdk.model.api.request.GetSeasonsRequest
import org.jellyfin.sdk.model.api.request.GetSimilarItemsRequest
import org.jellyfin.sdk.model.api.PlayMethod as ApiPlayMethod

/** All server calls. Never logs URLs, tokens or keys. */
class JellyfinClient(context: Context, appName: String, appVersion: String) {
    private val jellyfin = createJellyfin {
        clientInfo = ClientInfo(name = appName, version = appVersion)
        // Our own random install id instead of ANDROID_ID: stable for the server, private across apps.
        deviceInfo = DeviceInfo(id = installId(context), name = android.os.Build.MODEL ?: "Android")
        this.context = context.applicationContext
    }

    val api: ApiClient =
        jellyfin.createApi(
            httpClientOptions = HttpClientOptions(requestTimeout = 30.seconds, connectTimeout = 10.seconds, socketTimeout = 30.seconds),
        )

    var session: Session? = null
        private set

    private val userId: UUID get() = session?.userId ?: error("Not signed in")

    fun use(s: Session?) {
        session = s
        api.update(baseUrl = s?.serverUrl, accessToken = s?.token)
    }

    /** Header for video and image requests, so no credential is ever put in a URL. */
    fun authHeader(): String =
        AuthHeader.build(api.clientInfo.name, api.clientInfo.version, api.deviceInfo.id, api.deviceInfo.name, api.accessToken)

    // ---- Sign in ----

    /** Adds `http://` when missing. Returns the address that answered and the server name. */
    suspend fun probe(address: String): Pair<String, String> = io {
        val raw = address.trim().trimEnd('/')
        val withScheme = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "http://$raw"
        val candidates = buildList {
            add(withScheme)
            if (!Regex(":\\d+$").containsMatchIn(withScheme.substringAfter("://").substringBefore('/'))) {
                add(withScheme.replaceFirst(Regex("^(https?://[^/]+)"), "$1:8096"))
            }
        }
        var last: Exception? = null
        for (url in candidates) {
            try {
                api.update(baseUrl = url, accessToken = null)
                val info = api.systemApi.getPublicSystemInfo().content
                return@io url to (info.serverName ?: "Jellyfin")
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IllegalStateException("No server")
    }

    suspend fun login(address: String, user: String, password: String): Session = io {
        val (url, name) = probe(address)
        val result = api.authenticationApi.authenticateUserByName(user, password).content
        Session(url, name, result.user!!.id, result.user!!.name ?: user, result.accessToken!!)
    }

    suspend fun quickConnectEnabled(address: String): Boolean = io {
        probe(address)
        api.authenticationApi.getQuickConnectEnabled().content
    }

    /** Returns (code to show, secret to poll). */
    suspend fun quickConnectStart(): Pair<String, String> = io {
        val r = api.authenticationApi.initiateQuickConnect().content
        r.code to r.secret
    }

    suspend fun quickConnectDone(secret: String): Boolean = io {
        api.authenticationApi.getQuickConnectState(secret).content.authenticated
    }

    suspend fun quickConnectLogin(address: String, serverName: String, secret: String): Session = io {
        val r = api.authenticationApi.authenticateWithQuickConnect(QuickConnectDto(secret = secret)).content
        Session(address, serverName, r.user!!.id, r.user!!.name.orEmpty(), r.accessToken!!)
    }

    /** Aurel link: the gateway adds the real token, the SDK appends paths after `/k/<key>`. */
    suspend fun linkLogin(link: String): Session = io {
        val url = AurelLink.normalize(link)
        api.update(baseUrl = url, accessToken = AurelLink.PLACEHOLDER_TOKEN)
        val info = api.systemApi.getPublicSystemInfo().content
        val me = api.userApi.getCurrentUser().content
        Session(url, info.serverName ?: "Aurel", me.id, me.name.orEmpty(), AurelLink.PLACEHOLDER_TOKEN)
    }

    suspend fun logout() {
        runCatching { io { if (session?.isAurelLink == false) api.sessionApi.reportSessionEnded() } }
        use(null)
    }

    // ---- Browsing ----

    private val fields = listOf(ItemFields.OVERVIEW, ItemFields.GENRES, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO, ItemFields.CHILD_COUNT)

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
    ): Page = io {
        val r = api.libraryApi.getItems(
            GetItemsRequest(
                userId = userId,
                parentId = parentId,
                recursive = parentId == null || search != null || filter == ItemFilter.FAVORITES || kinds != null,
                searchTerm = search,
                sortBy = listOf(org.jellyfin.sdk.model.api.ItemSortBy.fromName(sort.api), org.jellyfin.sdk.model.api.ItemSortBy.SORT_NAME),
                sortOrder = listOf(if (ascending) SortOrder.ASCENDING else SortOrder.DESCENDING),
                filters = when (filter) {
                    ItemFilter.ALL -> null
                    ItemFilter.PLAYED -> listOf(ApiFilter.IS_PLAYED)
                    ItemFilter.UNPLAYED -> listOf(ApiFilter.IS_UNPLAYED)
                    ItemFilter.FAVORITES -> listOf(ApiFilter.IS_FAVORITE)
                },
                includeItemTypes = kinds ?: if (search != null || filter == ItemFilter.FAVORITES) listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.EPISODE) else null,
                fields = fields,
                enableUserData = true,
                startIndex = start,
                limit = limit,
                enableTotalRecordCount = true,
            ),
        ).content
        Page(r.items.map(::map), r.totalRecordCount)
    }

    suspend fun item(id: UUID): Item = io {
        map(api.libraryApi.getItem(itemId = id, userId = userId).content)
    }

    suspend fun seasons(seriesId: UUID): List<Item> = io {
        api.showApi.getSeasons(GetSeasonsRequest(seriesId = seriesId, userId = userId, enableUserData = true)).content.items.map(::map)
    }

    suspend fun episodes(seriesId: UUID, seasonId: UUID?): List<Item> = io {
        api.showApi.getEpisodes(GetEpisodesRequest(seriesId = seriesId, seasonId = seasonId, userId = userId, fields = fields, enableUserData = true)).content.items.map(::map)
    }

    /** The episode after [episode] in the series, or null. */
    suspend fun nextEpisode(episode: Item): Item? = io {
        val seriesId = episode.seriesId ?: return@io null
        val list = api.showApi.getEpisodes(GetEpisodesRequest(seriesId = seriesId, userId = userId, adjacentTo = episode.id, enableUserData = true)).content.items
        val i = list.indexOfFirst { it.id == episode.id }
        list.getOrNull(i + 1)?.let(::map)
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

    suspend fun stream(itemId: UUID, settings: PlayerSettings, forceTranscode: Boolean): StreamInfo = io {
        val item = api.libraryApi.getItem(itemId = itemId, userId = userId).content
        val maxBitrate = if (settings.maxBitrateMbps > 0) settings.maxBitrateMbps * 1_000_000 else 200_000_000
        val info = api.mediaInfoApi.getPostedPlaybackInfo(
            itemId,
            PlaybackInfoDto(
                userId = userId,
                maxStreamingBitrate = maxBitrate,
                deviceProfile = deviceProfile(maxBitrate),
                enableDirectPlay = !forceTranscode && settings.playbackMode != PlaybackMode.TRANSCODE,
                enableDirectStream = !forceTranscode && settings.playbackMode != PlaybackMode.TRANSCODE,
                enableTranscoding = true,
                autoOpenLiveStream = true,
            ),
        ).content
        val source = info.mediaSources.firstOrNull() ?: error("No media source")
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
            audio = streams.filter { it.type == MediaStreamType.AUDIO }.map { track(it) },
            subtitles = streams.filter { it.type == MediaStreamType.SUBTITLE }.map { track(it) },
            segments = segments(itemId, map(item)),
            support = support,
            trickplay = trickplay(item, source.id),
        )
    }

    private fun trickplay(item: BaseItemDto, sourceId: String?): Trickplay? {
        val all = item.trickplay.orEmpty()
        val bySource = all[sourceId] ?: all[item.id.toString().replace("-", "")] ?: all.values.firstOrNull() ?: return null
        val (width, t) = bySource.entries.maxByOrNull { it.key.toIntOrNull() ?: 0 } ?: return null
        return Trickplay(width.toIntOrNull() ?: t.width, t.height, t.tileWidth, t.tileHeight, t.thumbnailCount, t.interval.toLong())
    }

    /** One tile image of the seek preview. The request carries the Authorization header, never a token in the URL. */
    fun trickplayUrl(itemId: UUID, width: Int, tile: Int, sourceId: String): String =
        api.baseUrl!!.trimEnd('/') + "/Videos/$itemId/Trickplay/$width/$tile.jpg?mediaSourceId=$sourceId"

    // ---- Subtitles from the server's providers ----

    /** Asks the server's subtitle providers (Settings > Plugins on the server) for [language], a three-letter code. */
    suspend fun searchSubtitles(itemId: UUID, language: String): List<RemoteSubtitle> = io {
        api.subtitleApi.searchRemoteSubtitles(itemId, language, false).content.mapNotNull { r ->
            RemoteSubtitle(
                id = r.id ?: return@mapNotNull null,
                name = r.name ?: r.id.orEmpty(),
                provider = r.providerName.orEmpty(),
                language = r.threeLetterIsoLanguageName,
                format = r.format,
                rating = r.communityRating,
                downloads = r.downloadCount,
                hashMatch = r.isHashMatch == true,
                hearingImpaired = r.hearingImpaired == true,
            )
        }
    }

    /**
     * Has the server fetch and store the subtitle, then returns the new external track (the one not in [known]) and its
     * file URL; the request must carry the Authorization header.
     */
    suspend fun downloadSubtitle(itemId: UUID, subtitleId: String, sourceId: String, known: Set<Int>): Pair<TrackInfo, String>? = io {
        api.subtitleApi.downloadRemoteSubtitles(itemId, subtitleId)
        repeat(6) {
            val item = api.libraryApi.getItem(itemId = itemId, userId = userId).content
            val src = item.mediaSources.orEmpty().firstOrNull { it.id == sourceId } ?: item.mediaSources?.firstOrNull()
            val fresh = src?.mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE && it.isExternal && it.index !in known }
                .maxByOrNull { it.index }
            if (fresh != null) {
                val ext = if (fresh.codec.equals("ass", true) || fresh.codec.equals("ssa", true)) "ass" else "srt"
                return@io track(fresh) to api.baseUrl!!.trimEnd('/') + "/Videos/$itemId/$sourceId/Subtitles/${fresh.index}/0/Stream.$ext"
            }
            kotlinx.coroutines.delay(700)
        }
        null
    }

    private fun track(s: org.jellyfin.sdk.model.api.MediaStream) = TrackInfo(
        index = s.index,
        title = s.displayTitle ?: s.title ?: s.language ?: "#${s.index}",
        language = s.language,
        codec = s.codec,
        forced = s.isForced,
        hearingImpaired = s.isHearingImpaired == true,
        default = s.isDefault,
        external = s.isExternal,
        deliveryUrl = s.deliveryUrl?.takeIf { s.deliveryMethod == SubtitleDeliveryMethod.EXTERNAL }
            ?.let { api.baseUrl!!.trimEnd('/') + Urls.stripCredentials(it) },
    )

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

    suspend fun reportStart(s: StreamInfo, positionMs: Long) = quiet {
        api.sessionApi.reportPlaybackStart(
            PlaybackStartInfo(
                canSeek = true, itemId = s.item.id, mediaSourceId = s.mediaSourceId, playSessionId = s.playSessionId,
                positionTicks = Segments.msToTicks(positionMs), isPaused = false, isMuted = false,
                playMethod = s.method.api(), repeatMode = RepeatMode.REPEAT_NONE, playbackOrder = PlaybackOrder.DEFAULT,
            ),
        )
    }

    suspend fun reportProgress(s: StreamInfo, positionMs: Long, paused: Boolean) = quiet {
        api.sessionApi.reportPlaybackProgress(
            PlaybackProgressInfo(
                canSeek = true, itemId = s.item.id, mediaSourceId = s.mediaSourceId, playSessionId = s.playSessionId,
                positionTicks = Segments.msToTicks(positionMs), isPaused = paused, isMuted = false,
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

    private fun image(id: UUID, type: ImageType, tag: String?, maxWidth: Int): String? = tag?.let {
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
            BaseItemKind.FOLDER, BaseItemKind.COLLECTION_FOLDER -> ItemKind.FOLDER
            BaseItemKind.VIDEO, BaseItemKind.MUSIC_VIDEO -> ItemKind.VIDEO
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
            posterUrl = poster,
            thumbUrl = thumb,
            backdropUrl = backdrop,
            logoUrl = image(d.id, ImageType.LOGO, tags[ImageType.LOGO], 600)
                ?: d.parentLogoImageTag?.let { image(d.parentLogoItemId ?: d.id, ImageType.LOGO, it, 600) },
            people = d.people.orEmpty().take(20).map {
                Person(it.id, it.name.orEmpty(), it.role, image(it.id, ImageType.PRIMARY, it.primaryImageTag, 240))
            },
            chapters = d.chapters.orEmpty().map { Chapter(it.name.orEmpty(), Segments.ticksToMs(it.startPositionTicks)) },
        )
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    private suspend fun quiet(block: suspend () -> Unit) {
        runCatching { withContext(Dispatchers.IO) { block() } }
    }
}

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
