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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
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
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.Segments
import com.medram.aurelplayer.core.SettingsStore
import com.medram.aurelplayer.core.StreamDecision
import com.medram.aurelplayer.core.StreamInfo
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
import okhttp3.OkHttpClient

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
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .apply { if (s.audioLanguage.isNotBlank()) setPreferredAudioLanguage(s.audioLanguage) }
                    .apply { if (s.subtitleLanguage.isNotBlank()) setPreferredTextLanguage(s.subtitleLanguage) }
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
            client.reportStart(s, start)
            if (item.kind == ItemKind.EPISODE) {
                val next = runCatching { client.nextEpisode(item) }.getOrNull()
                _state.update { it.copy(nextEpisode = next) }
            }
        } catch (e: Exception) {
            _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
        }
    }

    private fun mediaItem(s: StreamInfo): MediaItem {
        val subs = s.subtitles.filter { it.deliveryUrl != null }.map { t ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(t.deliveryUrl))
                .setMimeType(subtitleMime(t.codec))
                .setLanguage(t.language)
                .setLabel(t.title)
                .setSelectionFlags((if (t.forced) C.SELECTION_FLAG_FORCED else 0) or (if (t.default) C.SELECTION_FLAG_DEFAULT else 0))
                .build()
        }
        return MediaItem.Builder()
            .setUri(s.url)
            .setMediaId(s.item.id.toString())
            .apply { if (s.method != PlayMethod.DIRECT_PLAY) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .setSubtitleConfigurations(subs)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(s.item.name).setArtworkUri(s.item.thumbUrl?.let(Uri::parse)).build())
            .build()
    }

    private fun subtitleMime(codec: String?): String = when (codec?.lowercase()) {
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "vtt", "webvtt" -> MimeTypes.TEXT_VTT
        else -> MimeTypes.APPLICATION_SUBRIP
    }

    /** A subtitle file the user picked on the phone. */
    fun addSubtitle(uri: Uri, name: String?) {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        val lower = name?.lowercase().orEmpty()
        val mime = when {
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            lower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        val config = MediaItem.SubtitleConfiguration.Builder(uri).setMimeType(mime).setLabel(name ?: "File")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
        val existing = item.localConfiguration?.subtitleConfigurations.orEmpty()
        val pos = p.currentPosition
        p.setMediaItem(item.buildUpon().setSubtitleConfigurations(existing + config).build(), pos)
        p.prepare()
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

    override fun onCleared() {
        val s = current
        val pos = player?.currentPosition ?: 0
        player?.release()
        player = null
        // The view model scope is gone: report the stop on a detached scope so the resume point is saved.
        if (s != null) CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { client.reportStop(s, pos) }
    }
}
