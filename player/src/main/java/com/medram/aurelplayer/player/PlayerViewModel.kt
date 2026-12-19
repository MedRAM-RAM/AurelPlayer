package com.medram.aurelplayer.player

import android.app.Application
import com.medram.aurelplayer.core.RemoteSubtitle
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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.util.UUID
import android.util.LruCache
import kotlinx.coroutines.withContext
import okhttp3.Request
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

enum class Repeat { OFF, ONE }

/** Loop between two points: A set, then B set → looping. */
data class AbLoop(val a: Long? = null, val b: Long? = null)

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
    val repeat: Repeat = Repeat.OFF,
    /** Seconds left on the sleep timer, null = off. */
    val sleepSec: Int? = null,
    val sleepAtEnd: Boolean = false,
    val ab: AbLoop = AbLoop(),
    val episodes: List<Item> = emptyList(),
    val engineKind: EngineKind? = null,
    val caps: Set<Cap> = emptySet(),
    val subtitleDelayMs: Long = 0,
    val audioDelayMs: Long = 0,
    val adjust: VideoAdjust = VideoAdjust(),
    val shader: Shader = Shader.NONE,
    val aspect: String? = null,
    val boost: Int = 100,
    val eq: List<Int>? = null,
    val crop: Crop? = null,
    val cropLabel: String? = null,
    val detecting: Boolean = false,
    val detectFailed: Boolean = false,
    val audioOnly: Boolean = false,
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
    private var forcedKind: EngineKind? = null

    /** What the media session and notification control; works with either engine. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    val sessionPlayer = EngineSessionPlayer { engine }.also {
        it.onNext = { playNext() }
        PlaybackHolder.player = it
    }
    private var triedMpv = false

    fun start(itemId: UUID, fromStart: Boolean) {
        if (started) return
        started = true
        viewModelScope.launch {
            settings = settingsStore.currentPlayer()
            _state.update { it.copy(settings = settings, eq = Eq.parse(settings.equalizer)?.takeIf { g -> g.any { it != 0 } }) }
            load(itemId, if (fromStart) 0 else null, forceTranscode = false)
            tick()
        }
        viewModelScope.launch { settingsStore.player.collect { s -> settings = s; _state.update { it.copy(settings = s) } } }
    }

    private suspend fun load(itemId: UUID, startMs: Long?, forceTranscode: Boolean) {
        _state.update { it.copy(loading = true, error = null, canRetryTranscode = false, nextEpisode = null, countdown = null, activeSegment = null) }
        try {
            val s = client.stream(itemId, settings, forceTranscode)
            current = s
            nextDismissed = false
            triedMpv = false
            val start = startMs ?: s.item.positionMs
            begin(s, start, newFile = true)
            val item = s.item
            _state.update {
                it.copy(
                    title = if (item.kind == ItemKind.EPISODE) item.seriesName ?: item.name else item.name,
                    subtitle = if (item.kind == ItemKind.EPISODE) listOfNotNull(item.episodeLabel, item.name).joinToString(" · ") else item.year?.toString(),
                    stream = s,
                    loading = false,
                )
            }
            sessionPlayer.title = _state.value.title
            sessionPlayer.artist = _state.value.subtitle
            sessionPlayer.artworkUrl = item.thumbUrl
            client.reportStart(s, start)
            if (item.kind == ItemKind.EPISODE) {
                val next = runCatching { client.nextEpisode(item) }.getOrNull()
                sessionPlayer.hasNext = next != null
                _state.update { it.copy(nextEpisode = next) }
            }
        } catch (e: Exception) {
            _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
        }
    }

    /** Picks the engine for [s] (or [forcedKind]) and starts it at [start]. */
    private fun begin(s: StreamInfo, start: Long, newFile: Boolean) {
        val kind = forcedKind ?: EngineRules.pick(settings.engine, mpvAvailable, s.method, s.subtitles.map { it.codec })
        forcedKind = null
        val keepSpeed = engine?.snapshot()?.speed ?: 1f
        if (engine?.kind != kind) {
            engine?.release()
            engine = null
            engine = createEngine(kind)
        }
        val p = engine ?: return
        previewCache.evictAll()
        p.load(mediaSpec(s, start))
        if (_state.value.audioOnly) p.setVideoEnabled(false)
        if (keepSpeed != 1f) p.setSpeed(keepSpeed)
        val st = _state.value
        if (st.boost != 100 && Cap.VOLUME_BOOST in p.caps) p.setVolumeBoost(st.boost)
        if (Cap.VIDEO_ADJUST in p.caps) p.setVideoAdjust(st.adjust)
        if (Cap.SHADERS in p.caps) p.setShader(st.shader)
        if (Cap.ASPECT_OVERRIDE in p.caps) p.setAspect(st.aspect)
        if (Cap.EQUALIZER in p.caps) p.setEqualizer(st.eq)
        if (Cap.CROP in p.caps) p.setCrop(st.crop)
        if (!newFile) {
            if (Cap.SUBTITLE_DELAY in p.caps && st.subtitleDelayMs != 0L) p.setSubtitleDelay(st.subtitleDelayMs)
            if (Cap.AUDIO_DELAY in p.caps && st.audioDelayMs != 0L) p.setAudioDelay(st.audioDelayMs)
        }
        _state.update {
            it.copy(
                engineKind = p.kind,
                caps = p.caps,
                ab = if (newFile) AbLoop() else it.ab,
                subtitleDelayMs = if (newFile) 0 else it.subtitleDelayMs,
                audioDelayMs = if (newFile) 0 else it.audioDelayMs,
            )
        }
    }

    private fun createEngine(kind: EngineKind): PlaybackEngine = when (kind) {
        EngineKind.MPV -> MpvEngine(getApplication(), client.authHeader(), settings)
        EngineKind.EXO -> ExoEngine(getApplication(), okHttp, client.authHeader(), settings)
    }.also { it.listener = this }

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

    /** Result of the server-side subtitle search shown in the sheet. */
    sealed interface SubSearch {
        data object Idle : SubSearch
        data object Loading : SubSearch
        data class Done(val results: List<RemoteSubtitle>) : SubSearch
        data class Failed(val message: String?) : SubSearch
    }

    var subSearch by mutableStateOf<SubSearch>(SubSearch.Idle)
        private set
    var subDownloading by mutableStateOf<String?>(null)
        private set
    var subDownloaded by mutableStateOf(false)
        private set
    val subtitleLanguage: String get() = settings.subtitleLanguage.ifBlank { "eng" }

    fun searchSubtitles(language: String) {
        val s = current ?: return
        subSearch = SubSearch.Loading
        subDownloaded = false
        viewModelScope.launch {
            subSearch = runCatching { client.searchSubtitles(s.item.id, language) }
                .fold({ SubSearch.Done(it) }, { SubSearch.Failed(it.message) })
        }
    }

    /** The server fetches the file; it is then pulled to the phone and attached to the running engine. */
    fun downloadSubtitle(r: RemoteSubtitle) {
        val s = current ?: return
        if (subDownloading != null) return
        subDownloading = r.id
        viewModelScope.launch {
            val ok = runCatching {
                val known = s.subtitles.map { it.index }.toSet() + knownSubIndexes
                val (track, url) = client.downloadSubtitle(s.item.id, r.id, s.mediaSourceId, known) ?: error("not stored")
                knownSubIndexes += track.index
                val file = withContext(Dispatchers.IO) {
                    val req = Request.Builder().url(url).header("Authorization", client.authHeader()).build()
                    val bytes = okHttp.newCall(req).execute().use { resp -> check(resp.isSuccessful); resp.body!!.bytes() }
                    java.io.File(getApplication<Application>().cacheDir, "sub-${s.item.id}-${track.index}.${if (url.endsWith("ass")) "ass" else "srt"}")
                        .also { it.writeBytes(bytes) }
                }
                engine?.addSubtitle(Uri.fromFile(file), "${r.language.orEmpty()} · ${r.provider}".trim(' ', '·'))
            }.isSuccess
            subDownloading = null
            subDownloaded = ok
            if (!ok) subSearch = SubSearch.Failed(null)
        }
    }

    private val knownSubIndexes = mutableSetOf<Int>()

    private suspend fun tick() {
        var sinceReport = 0
        while (viewModelScope.isActive) {
            delay(250)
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
            sessionPlayer.refresh()
            abLoop(p, pos)
            sleepTick(p)
            if (++sinceReport >= 40) {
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
        // Automatic mode: libmpv gets one try on the same stream before the server is asked to convert it.
        val failed = engine?.kind
        if (failed != null) {
            val next = EngineRules.afterError(settings.engine, mpvAvailable, failed, triedMpv)
            if (next != null) {
                triedMpv = true
                switchEngine(next)
                return
            }
        }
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
        val st = _state.value
        if (st.repeat == Repeat.ONE) { engine?.seekTo(0); engine?.play(); return }
        if (st.sleepAtEnd) { sleepDeadline = null; _state.update { it.copy(sleepSec = null, sleepAtEnd = false) }; return }
        val next = _state.value.nextEpisode
        if (next != null && settings.autoNextEpisode && !nextDismissed && countdownJob == null) playNext(auto = true, item = next)
    }

    // ---- Extra controls ----

    private var sleepDeadline: Long? = null
    private val previewCache = LruCache<Int, Bitmap>(6)

    fun cycleRepeat() = _state.update { it.copy(repeat = if (it.repeat == Repeat.OFF) Repeat.ONE else Repeat.OFF) }

    /** First tap sets A, second sets B and starts looping, third clears. */
    fun toggleAb() {
        val pos = engine?.snapshot()?.positionMs ?: return
        _state.update {
            val ab = it.ab
            it.copy(ab = when {
                ab.a == null -> AbLoop(a = pos)
                ab.b == null && pos > ab.a -> AbLoop(ab.a, pos)
                else -> AbLoop()
            })
        }
    }

    private fun abLoop(p: PlaybackEngine, pos: Long) {
        val ab = _state.value.ab
        val a = ab.a ?: return
        val b = ab.b ?: return
        if (pos >= b || pos < a - 1000) p.seekTo(a)
    }

    /** [minutes] null cancels; [atEnd] stops when the current episode or film ends. */
    fun setSleep(minutes: Int?, atEnd: Boolean = false) {
        sleepDeadline = minutes?.let { System.currentTimeMillis() + it * 60_000L }
        _state.update { it.copy(sleepSec = minutes?.let { m -> m * 60 }, sleepAtEnd = atEnd) }
    }

    private fun sleepTick(p: PlaybackEngine) {
        val at = sleepDeadline ?: return
        val left = ((at - System.currentTimeMillis()) / 1000).toInt()
        if (left <= 0) {
            sleepDeadline = null
            p.pause()
            _state.update { it.copy(sleepSec = null) }
        } else {
            _state.update { it.copy(sleepSec = left) }
        }
    }

    fun loadEpisodes() {
        val item = current?.item ?: return
        val series = item.seriesId ?: return
        if (_state.value.episodes.isNotEmpty()) return
        viewModelScope.launch {
            runCatching { client.episodes(series, null) }.onSuccess { list -> _state.update { it.copy(episodes = list) } }
        }
    }

    fun playEpisode(item: Item) = playNext(auto = false, item = item)

    fun previousChapter() {
        val e = engine ?: return
        val pos = e.snapshot().positionMs
        val starts = current?.item?.chapters.orEmpty().map { it.startMs }
        val target = starts.lastOrNull { it < pos - 3000 } ?: 0L
        e.seekTo(target)
    }

    fun nextChapter() {
        val e = engine ?: return
        val pos = e.snapshot().positionMs
        current?.item?.chapters.orEmpty().map { it.startMs }.firstOrNull { it > pos + 500 }?.let(e::seekTo)
    }

    fun setSubtitleDelay(ms: Long) { engine?.setSubtitleDelay(ms); _state.update { it.copy(subtitleDelayMs = ms) } }
    fun setAudioDelay(ms: Long) { engine?.setAudioDelay(ms); _state.update { it.copy(audioDelayMs = ms) } }
    fun setAdjust(a: VideoAdjust) { engine?.setVideoAdjust(a); _state.update { it.copy(adjust = a) } }
    fun setShader(sh: Shader) { engine?.setShader(sh); _state.update { it.copy(shader = sh) } }
    fun setAspect(r: String?) { engine?.setAspect(r); _state.update { it.copy(aspect = r) } }
    fun setEqualizer(gains: List<Int>?) {
        engine?.setEqualizer(gains)
        _state.update { it.copy(eq = gains) }
        savePlayer { s -> s.copy(equalizer = gains?.let { Eq.serialize(it) }.orEmpty()) }
    }

    fun setCrop(crop: Crop?, label: String? = null) {
        val c = crop?.takeUnless { it.isNone }
        engine?.setCrop(c)
        _state.update { it.copy(crop = c, cropLabel = if (c == null) null else label, detectFailed = false) }
    }

    /** Crops to a content ratio such as 2.39:1. */
    fun cropToRatio(label: String, ratio: Float) {
        val snap = engine?.snapshot() ?: return
        setCrop(Crop.forRatio(ratio, snap.videoWidth, snap.videoHeight), label)
    }

    /** Looks for black bars in the server's preview thumbnails across the film. */
    fun detectBars() {
        val s = current ?: return
        if (_state.value.detecting) return
        _state.update { it.copy(detecting = true, detectFailed = false) }
        viewModelScope.launch {
            val dur = engine?.snapshot()?.durationMs?.takeIf { it > 0 } ?: s.item.runtimeMs ?: 0L
            val found = withContext(Dispatchers.Default) {
                val frames = mutableListOf<Crop>()
                if (dur > 0) for (i in 1..14) {
                    val bmp = preview(dur * i / 15) ?: continue
                    val px = IntArray(bmp.width * bmp.height)
                    bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                    val luma = IntArray(px.size) { k -> val c = px[k]; ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000 }
                    BarDetector.frame(luma, bmp.width, bmp.height)?.let { frames += it }
                }
                BarDetector.combine(frames)
            }
            _state.update { it.copy(detecting = false) }
            if (found != null) setCrop(found, "auto") else _state.update { it.copy(detectFailed = true) }
        }
    }

    fun setBoost(percent: Int) { engine?.setVolumeBoost(percent); _state.update { it.copy(boost = percent) } }

    /** The seek-bar preview picture for [positionMs], or null when the server has none. */
    suspend fun preview(positionMs: Long): Bitmap? {
        val s = current ?: return null
        val t = s.trickplay ?: return null
        if (t.intervalMs <= 0) return null
        val index = (positionMs / t.intervalMs).toInt().coerceIn(0, (t.count - 1).coerceAtLeast(0))
        val tile = index / t.perTile
        val sheet = previewCache.get(tile) ?: withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(client.trickplayUrl(s.item.id, t.width, tile, s.mediaSourceId))
                    .header("Authorization", client.authHeader()).build()
                okHttp.newCall(req).execute().use { r -> r.body?.byteStream()?.let(BitmapFactory::decodeStream) }
            }.getOrNull()
        }?.also { previewCache.put(tile, it) } ?: return null
        val within = index % t.perTile
        val x = (within % t.tileW) * t.width
        val y = (within / t.tileW) * t.height
        if (x + t.width > sheet.width || y + t.height > sheet.height) return null
        return Bitmap.createBitmap(sheet, x, y, t.width, t.height)
    }

    /** libmpv is in the build but needs Android 8 or newer. */
    val mpvAvailable: Boolean get() = android.os.Build.VERSION.SDK_INT >= 26

    /** Moves the playback to another engine at the same position, without asking the server again. */
    fun switchEngine(kind: EngineKind) {
        val s = current ?: return
        if (engine?.kind == kind) return
        val pos = engine?.snapshot()?.positionMs ?: 0
        forcedKind = kind
        _state.update { it.copy(error = null) }
        begin(s, pos, newFile = false)
    }

    fun toggleAudioOnly() {
        val on = !_state.value.audioOnly
        _state.update { it.copy(audioOnly = on) }
        engine?.setVideoEnabled(!on)
    }

    /** The screen was left. Returns true when the sound keeps playing (a service shows the notification). */
    fun enterBackground(force: Boolean = false): Boolean {
        val e = engine ?: return false
        if (!(force || settings.backgroundPlayback) || !e.snapshot().isPlaying) return false
        e.setVideoEnabled(false)
        return true
    }

    fun leaveBackground() {
        engine?.setVideoEnabled(!_state.value.audioOnly)
    }

    fun savePlayer(change: (PlayerSettings) -> PlayerSettings) {
        viewModelScope.launch { settingsStore.updatePlayer(change) }
    }

    override fun onCleared() {
        val s = current
        val pos = engine?.snapshot()?.positionMs ?: 0
        engine?.release()
        engine = null
        PlaybackHolder.player = null
        // The view model scope is gone: report the stop on a detached scope so the resume point is saved.
        if (s != null) CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { client.reportStop(s, pos) }
    }
}
