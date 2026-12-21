package com.medram.aurelplayer.player

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Passthrough
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.RemoteSubtitle
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.Segments
import com.medram.aurelplayer.core.SettingsStore
import com.medram.aurelplayer.core.StreamDecision
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.SubtitleFormats
import com.medram.aurelplayer.core.TrackInfo
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class PlayerStats(
    val videoCodec: String? = null,
    val resolution: String? = null,
    val frameRate: Float? = null,
    val bitrateKbps: Int? = null,
    val audioCodec: String? = null,
    val audioChannels: Int? = null,
    val method: PlayMethod? = null,
    val container: String? = null,
    val range: String? = null,
    val droppedFrames: Int = 0,
    val bufferedSec: Int = 0,
)

data class PlayerUiState(
    val title: String = "",
    val subtitle: String? = null,
    /** The title logo Jellyfin has for the film or series, if any. */
    val logoUrl: String? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val canRetryTranscode: Boolean = false,
    val stream: StreamInfo? = null,
    val activeSegment: Segment? = null,
    val nextEpisode: Item? = null,
    val countdown: Int? = null,
    val stillWatching: Boolean = false,
    val fallbackNotice: Boolean = false,
    val settings: PlayerSettings = PlayerSettings(),
    val stats: PlayerStats = PlayerStats(),
    val subtitles: List<SubtitleOption> = emptyList(),
    /** The chosen subtitle's key, or null for none. */
    val subtitleKey: String? = null,
    /** Positive values show the subtitles later, negative ones earlier. */
    val subtitleOffsetMs: Long = 0,
    val subtitleLoading: Boolean = false,
    val subtitleFailed: Boolean = false,
    val search: SubtitleSearch = SubtitleSearch(),
)

data class SubtitleSearch(
    val language: String = "",
    val loading: Boolean = false,
    val searched: Boolean = false,
    val failed: Boolean = false,
    val results: List<RemoteSubtitle> = emptyList(),
    /** The result being added on the server. */
    val adding: String? = null,
)

@OptIn(UnstableApi::class)
class PlayerViewModel(
    app: Application,
    private val client: JellyfinClient,
    private val settingsStore: SettingsStore,
    private val okHttp: OkHttpClient,
) : AndroidViewModel(app), Player.Listener {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    var player: ExoPlayer? = null
        private set

    private var settings = PlayerSettings()
    private var current: StreamInfo? = null
    private var dropped = 0
    private var autoPlayedInARow = 0
    private var countdownJob: Job? = null
    private var nextDismissed = false
    private var started = false
    private var lastNetworkRetry = 0L
    private var subtitleJob: Job? = null
    private var fileCount = 0

    private val _cues = MutableStateFlow<List<Timed<List<Cue>>>>(emptyList())
    /** The chosen text subtitle's lines; the screen shows them at the playback position plus the offset. */
    val cues: StateFlow<List<Timed<List<Cue>>>> = _cues.asStateFlow()

    fun start(itemId: UUID, fromStart: Boolean) {
        if (started) return
        started = true
        viewModelScope.launch {
            settings = settingsStore.currentPlayer()
            _state.update { it.copy(settings = settings) }
            player = buildPlayer(settings)
            load(itemId, if (fromStart) 0 else null, forceTranscode = false)
            tick()
        }
        viewModelScope.launch { settingsStore.player.collect { s -> settings = s; _state.update { it.copy(settings = s) } } }
    }

    private fun buildPlayer(s: PlayerSettings): ExoPlayer {
        val ctx = getApplication<Application>()
        val renderers = DefaultRenderersFactory(ctx)
            // OFF: FFmpeg decodes surround audio to PCM, so nothing is passed through to the receiver.
            .setExtensionRendererMode(
                if (s.passthrough == Passthrough.OFF) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON,
            )
            // Lets a Dolby Vision stream fall back to the HEVC (HDR10) decoder when needed.
            .setEnableDecoderFallback(s.doviFallback)
        val http = OkHttpDataSource.Factory(okHttp)
            .setDefaultRequestProperties(mapOf("Authorization" to client.authHeader()))
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http))
        val load = if (s.cacheMb > 0) {
            DefaultLoadControl.Builder()
                .setTargetBufferBytes(s.cacheMb * 1024 * 1024)
                .setBufferDurationsMs(30_000, 600_000, 2_500, 5_000)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
        } else {
            DefaultLoadControl()
        }
        val step = s.seekStepSec * 1000L
        return ExoPlayer.Builder(ctx, renderers)
            .setMediaSourceFactory(sources)
            .setLoadControl(load)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(step)
            .setSeekForwardIncrementMs(step)
            .build()
            .also { p ->
                // Text subtitles are drawn by the app (see cues); ExoPlayer shows only picture subtitles when asked.
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .apply { if (s.audioLanguage.isNotBlank()) setPreferredAudioLanguage(s.audioLanguage) }
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
                p.addListener(this)
                p.addAnalyticsListener(object : AnalyticsListener {
                    override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                        dropped += droppedFrames
                    }
                })
            }
    }

    private suspend fun load(itemId: UUID, startMs: Long?, forceTranscode: Boolean) {
        val p = player ?: return
        _state.update { it.copy(loading = true, error = null, canRetryTranscode = false, nextEpisode = null, countdown = null, activeSegment = null) }
        try {
            val s = client.stream(itemId, settings, forceTranscode)
            current = s
            dropped = 0
            nextDismissed = false
            val item = s.item
            val start = startMs ?: item.positionMs
            p.setMediaItem(mediaItem(s), start)
            p.prepare()
            p.playWhenReady = true
            _state.update {
                it.copy(
                    title = if (item.kind == ItemKind.EPISODE) item.seriesName ?: item.name else item.name,
                    subtitle = if (item.kind == ItemKind.EPISODE) listOfNotNull(item.episodeLabel, item.name).joinToString(" · ") else item.year?.toString(),
                    logoUrl = item.logoUrl,
                    stream = s,
                    loading = false,
                )
            }
            setupSubtitles(s)
            client.reportStart(s, start)
            if (item.kind == ItemKind.EPISODE) {
                val next = runCatching { client.nextEpisode(item) }.getOrNull()
                _state.update { it.copy(nextEpisode = next) }
            }
        } catch (e: Exception) {
            _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
        }
    }

    private fun mediaItem(s: StreamInfo): MediaItem =
        MediaItem.Builder()
            .setUri(s.url)
            .setMediaId(s.item.id.toString())
            .apply { if (s.method != PlayMethod.DIRECT_PLAY) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .setMediaMetadata(MediaMetadata.Builder().setTitle(s.item.name).setArtworkUri(s.item.thumbUrl?.let(Uri::parse)).build())
            .build()

    // ---- Subtitles ----

    private fun options(tracks: List<TrackInfo>): List<SubtitleOption> {
        var image = 0
        return tracks.mapNotNull { t ->
            val text = SubtitleFormats.isText(t.codec)
            if (text && t.deliveryUrl == null) return@mapNotNull null
            SubtitleOption(
                key = "s:${t.index}",
                label = t.title,
                language = t.language,
                codec = t.codec,
                forced = t.forced,
                hearingImpaired = t.hearingImpaired,
                external = t.external,
                isDefault = t.default,
                url = t.deliveryUrl.takeIf { text },
                imageOrdinal = if (text) null else image++,
            )
        }
    }

    private fun setupSubtitles(s: StreamInfo) {
        fileCount = 0
        val list = options(s.subtitles)
        _state.update { it.copy(subtitles = list, subtitleOffsetMs = 0, search = SubtitleSearch()) }
        selectSubtitle(SubtitleChoice.default(list, settings.subtitleLanguage)?.key)
    }

    fun selectSubtitle(key: String?) {
        subtitleJob?.cancel()
        _cues.value = emptyList()
        val option = _state.value.subtitles.firstOrNull { it.key == key }
        _state.update { it.copy(subtitleKey = option?.key, subtitleLoading = option?.imageOrdinal == null && option != null, subtitleFailed = false) }
        applyImageTrack()
        if (option == null || option.imageOrdinal != null) return
        subtitleJob = viewModelScope.launch {
            val lines = runCatching { withContext(Dispatchers.IO) { readSubtitle(option) } }.getOrNull()
            if (lines != null) _cues.value = lines
            _state.update { it.copy(subtitleLoading = false, subtitleFailed = lines == null) }
        }
    }

    /** Shows a picture subtitle through ExoPlayer, or keeps ExoPlayer's text output off. */
    private fun applyImageTrack() {
        val p = player ?: return
        val ordinal = _state.value.subtitles.firstOrNull { it.key == _state.value.subtitleKey }?.imageOrdinal
        val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
        val group = ordinal?.let { n -> imageGroups(p.currentTracks).getOrNull(n) }
        if (group == null) {
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
        }
        p.trackSelectionParameters = b.build()
    }

    private fun imageGroups(tracks: Tracks): List<Tracks.Group> = tracks.groups.filter { g ->
        g.type == C.TRACK_TYPE_TEXT && g.length > 0 && g.getTrackFormat(0).sampleMimeType in imageMimes
    }

    override fun onTracksChanged(tracks: Tracks) {
        // Picture tracks become known only after the file is opened.
        val ordinal = _state.value.subtitles.firstOrNull { it.key == _state.value.subtitleKey }?.imageOrdinal ?: return
        val group = imageGroups(tracks).getOrNull(ordinal) ?: return
        if (!group.isSelected) applyImageTrack()
    }

    private fun readSubtitle(o: SubtitleOption): List<Timed<List<Cue>>> {
        val raw = when {
            o.uri != null -> getApplication<Application>().contentResolver.openInputStream(Uri.parse(o.uri))?.use { it.readBytes() }
            o.url != null -> okHttp.newCall(Request.Builder().url(o.url).build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}")
                r.body.bytes()
            }
            else -> null
        } ?: error("No subtitle source")
        if (raw.size > MAX_SUBTITLE_BYTES) error("Subtitle file too large")
        return parse(SubtitleText.toUtf8(raw), SubtitleText.kind(o.uri ?: o.url, o.codec))
    }

    private fun parse(bytes: ByteArray, kind: String): List<Timed<List<Cue>>> {
        val mime = when (kind) {
            "ass" -> MimeTypes.TEXT_SSA
            "vtt" -> MimeTypes.TEXT_VTT
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        val parser = DefaultSubtitleParserFactory().create(Format.Builder().setSampleMimeType(mime).build())
        val out = ArrayList<CuesWithTiming>()
        parser.parse(bytes, SubtitleParser.OutputOptions.allCues()) { out.add(it) }
        parser.reset()
        val sorted = out.filter { it.cues.isNotEmpty() && it.startTimeUs != C.TIME_UNSET }.sortedBy { it.startTimeUs }
        return sorted.mapIndexed { i, c ->
            val start = c.startTimeUs / 1000
            val end = if (c.durationUs != C.TIME_UNSET) start + c.durationUs / 1000 else sorted.getOrNull(i + 1)?.let { it.startTimeUs / 1000 } ?: (start + 5_000)
            Timed(start, end, c.cues.toList())
        }
    }

    /** A subtitle file the user picked on the phone. */
    fun addSubtitle(uri: Uri, name: String?) {
        val key = "f:${++fileCount}"
        val option = SubtitleOption(key = key, label = name ?: "File $fileCount", language = null, external = true, uri = uri.toString())
        _state.update { it.copy(subtitles = it.subtitles + option) }
        selectSubtitle(key)
    }

    /** Moves the subtitles by [deltaMs] (positive = later). */
    fun shiftSubtitles(deltaMs: Long) = _state.update { it.copy(subtitleOffsetMs = (it.subtitleOffsetMs + deltaMs).coerceIn(-600_000, 600_000)) }

    fun resetSubtitleOffset() = _state.update { it.copy(subtitleOffsetMs = 0) }

    fun searchSubtitles(language: String) {
        val s = current ?: return
        val code = Languages.searchCode(language) ?: return
        _state.update { it.copy(search = SubtitleSearch(language = code, loading = true)) }
        viewModelScope.launch {
            val found = runCatching { client.searchSubtitles(s.item.id, code) }
            _state.update {
                if (it.search.language != code) it
                else it.copy(search = it.search.copy(loading = false, searched = true, failed = found.isFailure, results = found.getOrDefault(emptyList())))
            }
        }
    }

    /** Saves a found subtitle on the server, then adds it to the list and shows it. */
    fun addRemoteSubtitle(r: RemoteSubtitle) {
        val s = current ?: return
        if (_state.value.search.adding != null) return
        _state.update { it.copy(search = it.search.copy(adding = r.id, failed = false)) }
        viewModelScope.launch {
            val known = _state.value.subtitles.map { it.key }.toSet()
            val added = runCatching {
                client.downloadSubtitle(s.item.id, r.id)
                // The server refreshes the item after saving the file; give it a moment.
                var fresh: List<SubtitleOption> = emptyList()
                for (attempt in 0 until 6) {
                    fresh = options(client.subtitles(s.item.id, s.mediaSourceId)).filter { it.key !in known }
                    if (fresh.isNotEmpty()) break
                    delay(1_500)
                }
                fresh
            }.getOrDefault(emptyList())
            _state.update {
                it.copy(
                    subtitles = it.subtitles + added.map { o -> o.copy(language = o.language ?: r.language, external = true) },
                    search = it.search.copy(adding = null, failed = added.isEmpty()),
                )
            }
            added.firstOrNull()?.let { selectSubtitle(it.key) }
        }
    }

    private suspend fun tick() {
        var sinceReport = 0
        while (viewModelScope.isActive) {
            delay(500)
            val p = player ?: continue
            val s = current ?: continue
            val pos = p.currentPosition
            val seg = Segments.active(s.segments, pos)
            if (seg != null && settings.autoSkipSegments && _state.value.activeSegment != seg) {
                p.seekTo(seg.endMs)
            }
            val v = p.videoFormat
            val a = p.audioFormat
            _state.update {
                it.copy(
                    activeSegment = seg,
                    stats = PlayerStats(
                        videoCodec = v?.codecs ?: v?.sampleMimeType ?: s.videoCodec,
                        resolution = v?.let { f -> "${f.width}×${f.height}" } ?: s.width?.let { w -> "$w×${s.height}" },
                        frameRate = v?.frameRate?.takeIf { f -> f > 0 },
                        bitrateKbps = (v?.bitrate?.takeIf { b -> b > 0 } ?: s.bitrate)?.div(1000),
                        audioCodec = a?.codecs ?: a?.sampleMimeType,
                        audioChannels = a?.channelCount?.takeIf { c -> c > 0 },
                        method = s.method,
                        container = s.container,
                        range = s.videoRange,
                        droppedFrames = dropped,
                        bufferedSec = ((p.bufferedPosition - pos) / 1000).toInt().coerceAtLeast(0),
                    ),
                )
            }
            checkNext(p, s, pos)
            if (++sinceReport >= 20) {
                sinceReport = 0
                client.reportProgress(s, pos, !p.isPlaying)
            }
        }
    }

    private fun checkNext(p: ExoPlayer, s: StreamInfo, pos: Long) {
        val next = _state.value.nextEpisode ?: return
        if (!settings.autoNextEpisode || nextDismissed || countdownJob != null) return
        val at = PlaybackRules.nextCardAt(p.duration.takeIf { it != C.TIME_UNSET } ?: 0, s.segments) ?: return
        if (pos < at) return
        countdownJob = viewModelScope.launch {
            for (sec in PlaybackRules.COUNTDOWN_SEC downTo 1) {
                _state.update { it.copy(countdown = sec) }
                delay(1000)
            }
            countdownJob = null
            playNext(auto = true, item = next)
        }
    }

    fun cancelNext() {
        countdownJob?.cancel()
        countdownJob = null
        nextDismissed = true
        _state.update { it.copy(countdown = null) }
    }

    fun playNext(auto: Boolean = false, item: Item? = _state.value.nextEpisode) {
        val next = item ?: return
        countdownJob?.cancel()
        countdownJob = null
        autoPlayedInARow = if (auto) autoPlayedInARow + 1 else 0
        viewModelScope.launch {
            current?.let { client.reportStop(it, player?.currentPosition ?: 0) }
            if (auto && PlaybackRules.askStillWatching(autoPlayedInARow, settings.stillWatchingAfter)) {
                player?.pause()
                _state.update { it.copy(stillWatching = true, countdown = null) }
                pendingNext = next
                return@launch
            }
            load(next.id, 0, forceTranscode = false)
        }
    }

    private var pendingNext: Item? = null

    fun stillWatchingAnswer(yes: Boolean) {
        _state.update { it.copy(stillWatching = false) }
        autoPlayedInARow = 0
        val next = pendingNext ?: return
        pendingNext = null
        if (yes) viewModelScope.launch { load(next.id, 0, forceTranscode = false) }
    }

    fun skipSegment() {
        val seg = _state.value.activeSegment ?: return
        player?.seekTo(seg.endMs)
    }

    fun retryWithTranscode() {
        val s = current ?: return
        val pos = player?.currentPosition ?: 0
        viewModelScope.launch { load(s.item.id, pos, forceTranscode = true) }
    }

    /** Changes the bitrate limit (0 = original quality) and reloads the stream where it is. */
    fun setQuality(maxMbps: Int) {
        val s = current ?: return
        if (settings.maxBitrateMbps == maxMbps) return
        val pos = player?.currentPosition ?: 0
        settings = settings.copy(maxBitrateMbps = maxMbps)
        _state.update { it.copy(settings = settings) }
        viewModelScope.launch {
            settingsStore.updatePlayer { it.copy(maxBitrateMbps = maxMbps) }
            load(s.item.id, pos, forceTranscode = false)
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    override fun onPlayerError(error: PlaybackException) {
        val s = current ?: return
        if (error.errorCode in NETWORK_ERRORS && System.currentTimeMillis() - lastNetworkRetry > 20_000) {
            // The server moved (new Wi-Fi, new address) or dropped for a moment: find it and carry on where it was.
            lastNetworkRetry = System.currentTimeMillis()
            val pos = player?.currentPosition ?: 0
            viewModelScope.launch {
                client.relocate()
                load(s.item.id, pos, forceTranscode = s.method == PlayMethod.TRANSCODE)
            }
            return
        }
        val fallback = StreamDecision.fallbackAfterError(s.method, settings.playbackMode, s.support)
        if (fallback != null && !_state.value.fallbackNotice) {
            // Automatic: a decoder or container failure is retried once with server transcoding.
            _state.update { it.copy(fallbackNotice = true) }
            retryWithTranscode()
        } else {
            _state.update {
                it.copy(
                    error = error.errorCodeName,
                    canRetryTranscode = s.method != PlayMethod.TRANSCODE && s.support.transcodingUrl != null,
                )
            }
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) {
            val next = _state.value.nextEpisode
            if (next != null && settings.autoNextEpisode && !nextDismissed && countdownJob == null) playNext(auto = true, item = next)
        }
    }

    fun savePlayer(change: (PlayerSettings) -> PlayerSettings) {
        viewModelScope.launch { settingsStore.updatePlayer(change) }
    }

    private companion object {
        val NETWORK_ERRORS = setOf(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )
        const val MAX_SUBTITLE_BYTES = 8 * 1024 * 1024
        val imageMimes = setOf(MimeTypes.APPLICATION_PGS, MimeTypes.APPLICATION_VOBSUB, MimeTypes.APPLICATION_DVBSUBS)
    }

    override fun onCleared() {
        val s = current
        val pos = player?.currentPosition ?: 0
        player?.release()
        player = null
        // The view model scope is gone: report the stop on a detached scope so the resume point is saved.
        if (s != null) CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { client.reportStop(s, pos) }
    }
}
