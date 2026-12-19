package com.medram.aurelplayer.player

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.JellyfinClient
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

class PlayerViewModel(
    app: Application,
    private val client: JellyfinClient,
    private val settingsStore: SettingsStore,
    private val okHttp: OkHttpClient,
) : AndroidViewModel(app), EngineListener {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /** The engine playing the stream; null until the settings are loaded. */
    var engine: PlaybackEngine? by mutableStateOf(null)
        private set

    private var settings = PlayerSettings()
    private var current: StreamInfo? = null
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
            engine = ExoEngine(getApplication(), okHttp, client.authHeader(), settings).also { it.listener = this@PlayerViewModel }
            load(itemId, if (fromStart) 0 else null, forceTranscode = false)
            tick()
        }
        viewModelScope.launch { settingsStore.player.collect { s -> settings = s; _state.update { it.copy(settings = s) } } }
    }

    private suspend fun load(itemId: UUID, startMs: Long?, forceTranscode: Boolean) {
        val p = engine ?: return
        _state.update { it.copy(loading = true, error = null, canRetryTranscode = false, nextEpisode = null, countdown = null, activeSegment = null) }
        try {
            val s = client.stream(itemId, settings, forceTranscode)
            current = s
            nextDismissed = false
            val item = s.item
            val start = startMs ?: item.positionMs
            p.load(mediaSpec(s, start))
            _state.update {
                it.copy(
                    title = if (item.kind == ItemKind.EPISODE) item.seriesName ?: item.name else item.name,
                    subtitle = if (item.kind == ItemKind.EPISODE) listOfNotNull(item.episodeLabel, item.name).joinToString(" · ") else item.year?.toString(),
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

    private fun mediaSpec(s: StreamInfo, startMs: Long) = MediaSpec(
        id = s.item.id.toString(),
        url = s.url,
        title = s.item.name,
        artworkUrl = s.item.thumbUrl,
        hls = s.method != PlayMethod.DIRECT_PLAY,
        startMs = startMs,
        subtitles = s.subtitles.filter { it.deliveryUrl != null }.map { t ->
            SubtitleSpec(t.deliveryUrl!!, t.codec, t.language, t.title, t.forced, t.default)
        },
    )

    /** A subtitle file the user picked on the phone. */
    fun addSubtitle(uri: Uri, name: String?) {
        engine?.addSubtitle(uri, name)
    }

    private suspend fun tick() {
        var sinceReport = 0
        while (viewModelScope.isActive) {
            delay(500)
            val p = engine ?: continue
            val s = current ?: continue
            val snap = p.snapshot()
            val pos = snap.positionMs
            val seg = Segments.active(s.segments, pos)
            if (seg != null && settings.autoSkipSegments && _state.value.activeSegment != seg) {
                p.seekTo(seg.endMs)
            }
            _state.update {
                it.copy(
                    activeSegment = seg,
                    stats = PlayerStats(
                        videoCodec = snap.videoCodec ?: s.videoCodec,
                        resolution = if (snap.videoWidth > 0) "${snap.videoWidth}×${snap.videoHeight}" else s.width?.let { w -> "$w×${s.height}" },
                        frameRate = snap.frameRate,
                        bitrateKbps = snap.bitrateKbps ?: s.bitrate?.div(1000),
                        audioCodec = snap.audioCodec,
                        audioChannels = snap.audioChannels,
                        method = s.method,
                        container = s.container,
                        range = s.videoRange,
                        droppedFrames = snap.droppedFrames,
                        bufferedSec = (snap.bufferedMs / 1000).toInt(),
                    ),
                )
            }
            checkNext(snap, s)
            if (++sinceReport >= 20) {
                sinceReport = 0
                client.reportProgress(s, pos, !snap.isPlaying)
            }
        }
    }

    private fun checkNext(snap: EngineSnapshot, s: StreamInfo) {
        val next = _state.value.nextEpisode ?: return
        if (!settings.autoNextEpisode || nextDismissed || countdownJob != null) return
        val at = PlaybackRules.nextCardAt(snap.durationMs, s.segments) ?: return
        if (snap.positionMs < at) return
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
            current?.let { client.reportStop(it, engine?.snapshot()?.positionMs ?: 0) }
            if (auto && PlaybackRules.askStillWatching(autoPlayedInARow, settings.stillWatchingAfter)) {
                engine?.pause()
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
        engine?.seekTo(seg.endMs)
    }

    fun retryWithTranscode() {
        val s = current ?: return
        val pos = engine?.snapshot()?.positionMs ?: 0
        viewModelScope.launch { load(s.item.id, pos, forceTranscode = true) }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    override fun onError(code: String) {
        val s = current ?: return
        val fallback = StreamDecision.fallbackAfterError(s.method, settings.playbackMode, s.support)
        if (fallback != null && !_state.value.fallbackNotice) {
            // Automatic: a decoder or container failure is retried once with server transcoding.
            _state.update { it.copy(fallbackNotice = true) }
            retryWithTranscode()
        } else {
            _state.update {
                it.copy(
                    error = code,
                    canRetryTranscode = s.method != PlayMethod.TRANSCODE && s.support.transcodingUrl != null,
                )
            }
        }
    }

    override fun onEnded() {
        val next = _state.value.nextEpisode
        if (next != null && settings.autoNextEpisode && !nextDismissed && countdownJob == null) playNext(auto = true, item = next)
    }

    fun savePlayer(change: (PlayerSettings) -> PlayerSettings) {
        viewModelScope.launch { settingsStore.updatePlayer(change) }
    }

    override fun onCleared() {
        val s = current
        val pos = engine?.snapshot()?.positionMs ?: 0
        engine?.release()
        engine = null
        // The view model scope is gone: report the stop on a detached scope so the resume point is saved.
        if (s != null) CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { client.reportStop(s, pos) }
    }
}
