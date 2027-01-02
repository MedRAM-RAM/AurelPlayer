package com.medram.aurelplayer.player

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import com.medram.aurelplayer.core.Deck
import com.medram.aurelplayer.core.Ear
import com.medram.aurelplayer.core.EngineChoice
import com.medram.aurelplayer.core.Follower
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.Party
import com.medram.aurelplayer.core.PartyNews
import com.medram.aurelplayer.core.PartyState
import com.medram.aurelplayer.core.Passthrough
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.forSource
import com.medram.aurelplayer.core.source
import com.medram.aurelplayer.core.Source
import com.medram.aurelplayer.core.Programme
import com.medram.aurelplayer.core.Recognizer
import com.medram.aurelplayer.core.RemoteSubtitle
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.core.Segments
import com.medram.aurelplayer.core.SettingsStore
import com.medram.aurelplayer.core.StreamDecision
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.SubtitleFormats
import com.medram.aurelplayer.core.Subtitled
import com.medram.aurelplayer.core.Talk
import com.medram.aurelplayer.core.Timing
import com.medram.aurelplayer.core.Together
import com.medram.aurelplayer.core.TrackInfo
import com.medram.aurelplayer.core.Turn
import com.medram.aurelplayer.core.intros
import com.medram.aurelplayer.core.isNear
import com.medram.aurelplayer.core.items
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    /** How fast the film last arrived. */
    val speedKbps: Int? = null,
)

/** How many pictures the film has in a second. */
val PlayerUiState.rate: Float? get() = stream?.let { s -> s.item.versions.firstOrNull { it.id == s.mediaSourceId }?.video?.fps }

data class PlayerUiState(
    val title: String = "",
    val subtitle: String? = null,
    /** The title logo Jellyfin has for the film or series, if any. */
    val logoUrl: String? = null,
    /** The title's wide picture, shown until the first frame. */
    val cover: String? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val canRetryTranscode: Boolean = false,
    val stream: StreamInfo? = null,
    val activeSegment: Segment? = null,
    val nextEpisode: Item? = null,
    val countdown: Int? = null,
    /** It has come to its end and nothing follows. */
    val over: Boolean = false,
    val stillWatching: Boolean = false,
    val fallbackNotice: Boolean = false,
    val settings: PlayerSettings = PlayerSettings(),
    val stats: PlayerStats = PlayerStats(),
    val subtitles: List<SubtitleOption> = emptyList(),
    /** The chosen subtitle's key, or null for none. */
    val subtitleKey: String? = null,
    /** The language subtitles are wanted in, chosen here or by itself. */
    val subtitleLanguage: String = "",
    /** Positive values show the subtitles later, negative ones earlier. */
    val subtitleOffsetMs: Long = 0,
    /** How much longer the film runs than the subtitles were made for; 1 when they fit. */
    val subtitleStretch: Double = 1.0,
    val subtitleLoading: Boolean = false,
    val subtitleFailed: Boolean = false,
    val sync: Sync = Sync.NONE,
    /** How much of what it takes was listened to, from 0 to 1. */
    val syncHeard: Float = 0f,
    /** The subtitles were just moved by themselves, which the viewer is told for a moment. */
    val syncNotice: Boolean = false,
    val tools: PlaybackTools = PlaybackTools(),
    /** The series' episodes, or the queue's titles while one is played. */
    val episodes: List<Item>? = null,
    val episodeError: Boolean = false,
    val queue: PlayQueue = PlayQueue(),
    val mpv: Boolean = false,
    val mpvFailed: Boolean = false,
    val audioOnly: Boolean = false,
    val boost: Int = 100,
    val audioDelay: Long = 0,
    val picture: PictureOptions = PictureOptions(),
    val detecting: Boolean = false,
    val detectFailed: Boolean = false,
    val search: SubtitleSearch = SubtitleSearch(),
    /** The group it plays with, if any. */
    val company: Company? = null,
    /** One of the server's intros plays, and the film comes after it. */
    val before: Boolean = false,
)

/** What is known about a title before its stream is. */
data class Opening(val title: String = "", val logo: String? = null, val picture: String? = null)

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
    private val together: Together? = null,
) : AndroidViewModel(app), Player.Listener {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var exo: ExoPlayer? = null
    internal var mpv: MpvEngine? = null
        private set
    private val adapter = lazy { EngineSessionPlayer { mpv } }
    private val bridge by adapter
    /** What really plays here. In a group only the group moves it. */
    private val own: Player? get() = if (mpv != null) bridge else exo
    /** What the screen, the remote and the notification move: this player, or the group's with all of its players. */
    val player: Player? get() {
        val own = own ?: return null
        if (turn == null || together == null) return own
        return shared?.takeIf { it.wrappedPlayer === own } ?: GroupPlayer(own, together) { settings.seekStepSec * 1000L }.also { shared = it }
    }
    /** Draws the picture. */
    internal val screen: Player? get() = exo
    /** Whether something plays here at this moment, whatever the group does. */
    val running: Boolean get() = own?.isPlaying == true
    val mpvAvailable get() = android.os.Build.VERSION.SDK_INT >= 26 && current?.method == PlayMethod.DIRECT_PLAY
    private var triedMpv = false
    private var ended = false
    /** The last few sheets of small pictures as they came, never a full-size bitmap of one on a low RAM TV box. A finger goes back and forth between neighbours. */
    private val previewCache = object : LinkedHashMap<Int, ByteArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>?) = size > 4
    }
    private var reporting: Job? = null
    private var pausedDuringSetup = false
    private var loadGeneration = 0
    private var advancing = false
    private var detection: Job? = null
    private var episodeRequest: Job? = null


    private var settings = PlayerSettings()
    private var current: StreamInfo? = null
    private var dropped = 0
    private var autoPlayedInARow = 0
    private var countdownJob: Job? = null
    private var nextDismissed = false
    private var started = false
    private var picks = Picks()
    /** The sound track picked before playing, until the file is open and it can be chosen. */
    private var audioPick: Int? = null
    private var lastNetworkRetry = 0L
    private var networkTries = 0
    private var subtitleJob: Job? = null
    private var fileCount = 0
    private val ear = Ear(client, okHttp)
    private val listener = SubtitleListener(ear)
    private var syncing: Job? = null
    private val recognizer = Recognizer(client, ear, java.io.File(app.cacheDir, "sound"))
    private var finding: Job? = null
    /** The parts of this title that can be skipped: those the server knows, and those found here. */
    private var parts = emptyList<Segment>()

    private val _cues = MutableStateFlow<List<Timed<List<Cue>>>>(emptyList())
    /** The chosen text subtitle's lines; the screen shows them at the playback position plus the offset. */
    val cues: StateFlow<List<Timed<List<Cue>>>> = _cues.asStateFlow()

    fun start(request: PlayRequest) {
        if (started) return
        started = true
        picks = request.picks
        val opening = request.opening
        _state.update {
            it.copy(title = opening.title, logoUrl = opening.logo, cover = opening.picture, tools = PlaybackTools(episodes = request.episodes), queue = PlayQueue.of(request))
        }
        viewModelScope.launch {
            settings = settingsStore.currentPlayer().forSource(client.session?.source)
            _state.update { it.copy(settings = settings) }
            exo = buildPlayer(settings)
            viewModelScope.launch { tick() }
            val group = together?.takeIf { it.party.value != null && it.programme.value?.now != null }
            if (together != null) join(together)
            if (group == null) open(request)
        }
        viewModelScope.launch {
            settingsStore.player.collect { saved ->
                settings = saved.forSource(client.session?.source)
                _state.update { it.copy(settings = settings) }
            }
        }
    }

    // ---- Before the film ----

    /** The film that comes after the server's intros, and those still to come. */
    private var film: PlayRequest? = null
    private var intros = emptyList<UUID>()

    private suspend fun open(request: PlayRequest) {
        if (request.fresh && settings.cinemaIntros && client.online.value) {
            // They are a welcome and not worth waiting for.
            intros = withTimeoutOrNull(INTROS_MS) { runCatching { client.intros(request.item) }.getOrNull() }.orEmpty() - request.item
            if (turn != null) return
        }
        if (intros.isEmpty()) return begin(request)
        film = request
        picks = Picks()
        nextIntro()
    }

    private suspend fun begin(request: PlayRequest) = load(request.item, request.startMs ?: if (request.fromStart) 0 else null, forceTranscode = false)

    private suspend fun nextIntro() {
        val intro = intros.firstOrNull() ?: return toFilm()
        intros = intros.drop(1)
        endCurrent()
        _state.update { it.copy(before = true) }
        load(intro, 0, forceTranscode = false)
        if (state.value.error != null) toFilm()
    }

    private suspend fun toFilm() {
        val request = film ?: return
        film = null
        intros = emptyList()
        // The film opens as if nothing had been before it.
        endCurrent()
        picks = request.picks
        _state.update { it.copy(before = false, error = null) }
        begin(request)
    }

    private fun endCurrent() {
        val s = current ?: return
        val pos = own?.currentPosition ?: 0
        own?.pause()
        current = null
        viewModelScope.launch { client.reportStop(s, pos) }
    }

    fun skipIntros() {
        if (film == null) return
        viewModelScope.launch { toFilm() }
    }

    private val meter = Meter()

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
            .setTransferListener(meter)
            .setDefaultRequestProperties(mapOf("Authorization" to client.authHeader()))
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http))
        val load = if (s.cacheMb > 0) {
            DefaultLoadControl.Builder()
                .setTargetBufferBytes(s.cacheMb * 1024 * 1024)
                .setBufferDurationsMs(30_000, 600_000, 2_500, 10_000)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
        } else {
            PatientLoad()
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

    /** What could not be opened, to try it again. */
    private var failed: Pair<UUID, Long?>? = null

    fun tryAgain() {
        val (id, at) = failed ?: current?.let { it.item.id to player?.currentPosition } ?: return
        networkTries = 0
        viewModelScope.launch { load(id, at, forceTranscode = false) }
    }

    private suspend fun load(itemId: UUID, startMs: Long?, forceTranscode: Boolean) {
        failed = null
        val generation = ++loadGeneration
        pausedDuringSetup = false
        val newTitle = current?.item?.id != itemId
        reporting?.cancel()
        countdownJob?.cancel()
        countdownJob = null
        if (newTitle) {
            detection?.cancel()
            episodeRequest?.cancel()
            previewCache.clear()
            if (current != null) picks = Picks()
            _state.update { it.copy(tools = if (current == null) it.tools else it.tools.next(), episodes = it.episodes.takeIf { _ -> it.queue.ids.isNotEmpty() },
                episodeError = false, picture = PictureOptions(), detecting = false, detectFailed = false,
                fallbackNotice = false, audioDelay = 0, mpvFailed = false) }
        }
        _state.update { it.copy(loading = true, error = null, canRetryTranscode = false, nextEpisode = null, countdown = null, activeSegment = null) }
        try {
            val s = client.stream(itemId, settings, forceTranscode, picks)
            if (generation != loadGeneration || !viewModelScope.isActive) return
            current = s
            parts = s.segments
            dropped = 0
            nextDismissed = false
            val item = s.item
            val start = startMs ?: item.positionMs
            triedMpv = false
            // A transcoded stream holds only the track asked for.
            audioPick = s.audioPick.takeIf { s.method == PlayMethod.DIRECT_PLAY }
            val waitForText = turn == null && picks.subtitle?.let { id ->
                s.subtitles.any { it.index == id && com.medram.aurelplayer.core.SubtitleFormats.isText(it.codec) }
            } == true
            begin(s, start, preferred(s, settings.engine), go = !waitForText)
            _state.update {
                it.copy(
                    title = if (item.kind == ItemKind.EPISODE) item.seriesName ?: item.name else item.name,
                    subtitle = if (item.kind == ItemKind.EPISODE) listOfNotNull(item.episodeLabel, item.name).joinToString(" · ") else item.year?.toString(),
                    logoUrl = item.logoUrl,
                    cover = it.cover ?: item.backdropUrl ?: item.thumbUrl,
                    stream = s,
                    loading = false,
                )
            }
            findParts(s)
            setupSubtitles(s)
            if (waitForText) {
                withTimeoutOrNull(1500) { subtitleJob?.join() }
                if (generation != loadGeneration || current !== s) return
                if (turn == null && !pausedDuringSetup) player?.play()
            }
            told = Told(false, start, volume(), SystemClock.elapsedRealtime())
            client.reportStart(s, start, audioIndex(), subtitleIndex(), told.volume)
            val next = following(item)
            if (current === s) _state.update { it.copy(nextEpisode = next) }
        } catch (e: Exception) {
            if (generation != loadGeneration || !viewModelScope.isActive) return
            follower?.rest()
            failed = itemId to startMs
            _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
        }
    }

    /** What plays after [item]: the queue's next title the server still has, or the next episode of the series. */
    private suspend fun following(item: Item): Item? {
        if (film != null) return null
        val queue = state.value.queue
        if (queue.ids.isEmpty()) return if (item.kind == ItemKind.EPISODE) runCatching { client.nextEpisode(item) }.getOrNull() else null
        return queue.rest.firstNotNullOfOrNull { runCatching { client.item(it) }.getOrNull() }
    }

    /** The server's number of the sound track being heard; it remembers it for the next time. */
    private fun audioIndex(): Int? = if (current?.method == PlayMethod.DIRECT_PLAY) audioAt()?.let { current?.audio?.getOrNull(it) }?.index else picks.audio

    /** Its place among the file's sound tracks. */
    private fun audioAt(): Int? {
        val engine = mpv
        val at = if (engine != null) engine.tracks().filter { it.type == TrackType.AUDIO }.indexOfFirst { it.selected }
        else exo?.currentTracks?.groups.orEmpty().filter { it.type == C.TRACK_TYPE_AUDIO }.indexOfFirst { it.isSelected }
        return at.takeIf { it >= 0 }
    }

    /** The same for the subtitles; none for a file of the phone's own, which the server does not know. */
    private fun subtitleIndex(): Int? {
        val key = state.value.subtitleKey ?: return Picks.NO_SUBTITLE
        return key.removePrefix("s:").toIntOrNull()
    }

    private fun preferred(s: StreamInfo, choice: EngineChoice) =
        EngineRules.pick(choice, mpvAvailable, s.method, s.subtitles.map { it.codec })

    fun switchEngine(choice: EngineChoice) {
        val s = current ?: return
        val p = own ?: return
        settings = settings.copy(engine = choice)
        savePlayer { it.copy(engine = choice) }
        val kind = preferred(s, choice)
        if ((mpv != null) == (kind == EngineKind.MPV)) return
        val speed = p.playbackParameters.speed
        triedMpv = false
        audioPick = audioAt()
        begin(s, p.currentPosition, kind, p.playWhenReady)
        if (turn == null) own?.setPlaybackSpeed(speed)
        showSubtitle(state.value.subtitleKey)
    }

    private fun begin(s: StreamInfo, start: Long, kind: EngineKind, go: Boolean) {
        ended = false
        _state.update { it.copy(over = false) }
        val e = exo ?: return
        // In a group it waits for the word.
        val play = go && turn == null
        if (mpv != null) {
            mpv?.release()
            mpv = null
        }
        if (kind == EngineKind.MPV && mpvAvailable) {
            triedMpv = true
            val m = runCatching { MpvEngine(getApplication(), client.authHeader(), settings) }.getOrNull()
            if (m != null) {
                e.stop()
                mpv = m
                m.listener = object : EngineListener {
                    override fun onEnded() {
                        if (mpv === m) onPlaybackStateChanged(Player.STATE_ENDED)
                    }
                    override fun onError(code: String) {
                        if (mpv !== m) return
                        val snap = m.snapshot()
                        _state.update { it.copy(mpvFailed = true) }
                        begin(s, snap.positionMs, EngineKind.EXO, true)
                        showSubtitle(state.value.subtitleKey)
                    }
                    override fun onInterrupted() {
                        if (mpv === m && turn != null) together?.pause()
                    }
                }
                bridge.onNext = { playNext() }
                bridge.title = s.item.name
                bridge.artist = s.item.seriesName
                audioPick?.let { m.selectTrack(TrackType.AUDIO, (it + 1).toString()) }
                m.load(MediaSpec(s.item.id.toString(), s.url, s.item.name, null, false, start, emptyList()))
                if (!play) m.pause()
                m.setEqualizer(Eq.parse(settings.equalizer))
                m.setVolumeBoost(state.value.boost)
                m.setAudioDelay(state.value.audioDelay)
                applyPicture(state.value.picture)
                bridge.refresh()
            }
        }
        if (mpv == null) {
            e.setMediaItem(mediaItem(s), start)
            e.prepare()
            e.playWhenReady = play
        }
        _state.update { it.copy(mpv = mpv != null, mpvFailed = kind == EngineKind.MPV && mpv == null || it.mpvFailed && mpv == null) }
        audioOnly(state.value.audioOnly)
        turn?.takeIf { it.item == s.item.id }?.let { follower?.opened(it.place) }
    }

    // ---- Watching together ----

    /** The title of the group's list that plays here. Null while this player plays for itself. */
    private var turn: Turn? = null
    private var shared: GroupPlayer? = null
    private val follower: Follower? = together?.let {
        Follower(it, object : Deck {
            override val positionMs: Long get() = mpv?.snapshot()?.positionMs ?: exo?.currentPosition ?: 0
            override val ready: Boolean get() = !state.value.loading && (mpv?.snapshot()?.ready ?: (exo?.playbackState == Player.STATE_READY || over))
            override val playing: Boolean get() = mpv?.snapshot()?.isPlaying ?: (exo?.playWhenReady == true)
            override val over: Boolean get() = ended || mpv == null && exo?.playbackState == Player.STATE_ENDED
            override fun play() { val m = mpv; if (m != null) m.play() else exo?.play() }
            override fun pause() { val m = mpv; if (m != null) m.pause() else exo?.pause() }
            override fun seek(positionMs: Long) { ended = false; val m = mpv; if (m != null) m.seekTo(positionMs) else exo?.seekTo(positionMs) }
            override fun speed(factor: Float) { val m = mpv; if (m != null) m.setSpeed(factor) else exo?.setPlaybackSpeed(factor) }
        }, viewModelScope)
    }

    private fun join(group: Together) {
        viewModelScope.launch { group.cues.collect { follower?.on(it); shared?.heard(it) } }
        viewModelScope.launch { group.news.collect { if (it is PartyNews.Back) follower?.back() } }
        viewModelScope.launch {
            group.party.collect { party ->
                if (party == null && turn != null) {
                    turn = null
                    follower?.stop()
                }
                tellCompany(party)
            }
        }
        viewModelScope.launch { group.programme.collect { if (it != null) take(it) } }
    }

    private fun tellCompany(party: Party? = together?.party?.value) = _state.update {
        it.copy(company = if (turn == null || party == null) null else Company(party.name, party.people - client.session?.userName.orEmpty(), party.state == PartyState.WAITING))
    }

    /** The group has another list, or has come to another title of it. */
    private fun take(programme: Programme) {
        val now = programme.now ?: return
        film = null
        _state.update { it.copy(before = false) }
        val same = now.place == turn?.place
        turn = now
        if (!same) cancelNext()
        // What repeats or stops here would leave the others.
        _state.update { it.copy(queue = PlayQueue(programme.turns.map { t -> t.item }, programme.at), episodes = null, tools = PlaybackTools(deadline = it.tools.deadline)) }
        tellCompany()
        val s = current
        if (same) {
            if (s != null) viewModelScope.launch { val next = following(s.item); if (current === s) _state.update { it.copy(nextEpisode = next) } }
            return
        }
        own?.pause()
        own?.setPlaybackSpeed(1f)
        if (s?.item?.id == now.item && !state.value.loading) {
            // It plays here already: the others come to it.
            ended = false
            if (kotlin.math.abs((own?.currentPosition ?: 0) - programme.startMs) > 1_000) own?.seekTo(programme.startMs)
            follower?.opened(now.place)
            viewModelScope.launch { val next = following(s.item); if (current === s) _state.update { it.copy(nextEpisode = next) } }
            return
        }
        val pos = own?.currentPosition ?: 0
        viewModelScope.launch {
            if (s != null) launch { client.reportStop(s, pos) }
            load(now.item, programme.startMs, forceTranscode = false)
        }
    }

    /** What a new group starts with: what plays here, what follows it, and the place in it. */
    fun offer(): Triple<List<UUID>, Int, Long>? {
        val s = current ?: return null
        val queue = state.value.queue
        return if (s.item.id in queue.ids) Triple(queue.ids, queue.at, own?.currentPosition ?: 0) else Triple(listOf(s.item.id), 0, own?.currentPosition ?: 0)
    }

    /** The player leaves the screen. A group goes on without it. */
    fun hide() {
        if (turn != null) follower?.rest() else own?.pause()
    }

    /** It is back on the screen, and finds the others where they are now. */
    fun show() {
        if (turn != null) follower?.resume()
    }

    fun audioOnly(on: Boolean) {
        _state.update { it.copy(audioOnly = on) }
        val e = exo ?: return
        e.trackSelectionParameters = e.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, on).build()
        mpv?.setVideoEnabled(!on)
    }

    private fun mediaItem(s: StreamInfo): MediaItem =
        MediaItem.Builder()
            .setUri(s.url)
            .setMediaId(s.item.id.toString())
            .apply { if (s.method != PlayMethod.DIRECT_PLAY) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .setMediaMetadata(MediaMetadata.Builder().setTitle(s.item.name).setArtworkUri(s.item.thumbUrl?.let(Uri::parse)).build())
            .build()

    // ---- Subtitles ----

    private suspend fun setupSubtitles(s: StreamInfo) {
        fileCount = 0
        val list = SubtitleOption.of(s.subtitles)
        times.clear()
        val item = s.item
        val app = Locale.getDefault().language
        val last = chosen?.takeIf { it.first == item.id }?.second ?: remembered(item.id)
        val file = last?.file?.takeIf { uri -> withContext(Dispatchers.IO) { opens(uri) } }
            ?.let { SubtitleOption(key = "f:${++fileCount}", label = last.label, language = last.language, external = true, uri = it) }
        val all = list + listOfNotNull(file)
        _state.update {
            it.copy(
                subtitles = all, subtitleOffsetMs = 0, subtitleStretch = 1.0, search = SubtitleSearch(),
                subtitleLanguage = settings.subtitleLanguage.ifBlank { s.habits?.subtitle ?: app },
            )
        }
        val pick = s.subtitlePick
        if (pick == Picks.NO_SUBTITLE || all.any { it.key == "s:$pick" }) {
            val key = "s:$pick"
            val correction = picks.timing
            if (correction != null && pick != Picks.NO_SUBTITLE) times[key] = correction.offsetMs to correction.stretch
            else if (last?.timed == true && SubtitleChoice.again(all, last)?.key == key) times[key] = last.offsetMs to last.stretch
            showSubtitle("s:$pick".takeIf { pick != Picks.NO_SUBTITLE })
            return remember(series = false)
        }
        val option = SubtitleChoice.begin(s, all, last, item.seriesId?.let { remembered(it) }, settings, app)
        if (option != null && last?.timed == true && option == SubtitleChoice.again(all, last)) times[option.key] = last.offsetMs to last.stretch
        showSubtitle(option?.key)
        if (last?.untold == true && !s.local) remember(series = false)
    }

    private var chosen: Pair<UUID, Subtitled>? = null
    /** How far each subtitle of this title was moved, by key. */
    private val times = HashMap<String, Pair<Long, Double>>()

    private suspend fun remembered(id: UUID): Subtitled? = client.session?.userId?.let { settingsStore.subtitled(it, id) }

    private fun opens(uri: String): Boolean = runCatching { getApplication<Application>().contentResolver.openInputStream(Uri.parse(uri))?.use { true } }.getOrNull() == true

    /** Keeps the subtitle and its timing for the next time this title plays, and the kind of it for the rest of the [series]. */
    private fun remember(series: Boolean = true) {
        val s = current?.takeIf { film == null } ?: return
        val user = client.session?.userId ?: return
        val now = state.value
        val o = now.subtitles.firstOrNull { it.key == now.subtitleKey }
        val what = if (o == null) Subtitled(Picks.NO_SUBTITLE, untold = s.local)
        else Subtitled(o.key.removePrefix("s:").toIntOrNull(), o.language, o.label, o.forced, o.uri, now.subtitleOffsetMs, now.subtitleStretch, o.key in times, untold = s.local)
        chosen = s.item.id to what
        viewModelScope.launch { settingsStore.remember(user, what, s.item.id, s.item.seriesId.takeIf { series }) }
    }

    /** The viewer's choice, by key; null for no subtitles. */
    fun selectSubtitle(key: String?) {
        showSubtitle(key)
        remember()
    }

    private fun showSubtitle(key: String?) {
        subtitleJob?.cancel()
        syncing?.cancel()
        _cues.value = emptyList()
        val option = _state.value.subtitles.firstOrNull { it.key == key }
        // Each subtitle has a timing of its own.
        val (offset, stretch) = times[option?.key] ?: (0L to 1.0)
        _state.update {
            it.copy(
                subtitleKey = option?.key, subtitleLoading = option?.imageOrdinal == null && option != null, subtitleFailed = false,
                subtitleOffsetMs = offset, subtitleStretch = stretch, sync = Sync.NONE, syncNotice = false,
            )
        }
        val m = mpv
        if (m != null) {
            // libass can render embedded styles. Keep app timing/search/file support for other text.
            val embedded = current?.subtitles.orEmpty().filterNot { it.external }
            val index = embedded.indexOfFirst { "s:${it.index}" == key }
            val native = index >= 0 && (option?.imageOrdinal != null || option?.codec?.lowercase() in listOf("ass", "ssa"))
            m.selectTrack(TrackType.SUBTITLE, if (native) (index + 1).toString() else null)
            m.setSubtitleTime(offset, stretch)
            if (native) {
                _state.update { it.copy(subtitleLoading = false) }
                return
            }
        } else applyImageTrack()
        if (option == null || option.imageOrdinal != null) return
        subtitleJob = viewModelScope.launch {
            val lines = runCatching { withContext(Dispatchers.IO) { readSubtitle(option) } }.getOrNull()
            if (!isActive || state.value.subtitleKey != option.key) return@launch
            if (lines != null) _cues.value = lines
            _state.update { it.copy(subtitleLoading = false, subtitleFailed = lines == null) }
            // Those inside the file were made for it. The others may come from another edition of the film.
            if (lines != null && option.external && option.key !in times && settings.syncSubtitles && listens()) sync(option, asked = false)
        }
    }

    private fun listens() = current?.local == false && (client.isNear || !metered())

    private fun metered() = getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == true

    /** Brings the chosen subtitles in time with what is said, now. */
    fun syncSubtitles() {
        state.value.subtitles.firstOrNull { it.key == state.value.subtitleKey }?.let { sync(it, asked = true) }
    }

    private fun sync(o: SubtitleOption, asked: Boolean) {
        val s = current?.takeIf { film == null } ?: return
        syncing?.cancel()
        syncing = viewModelScope.launch {
            if (!asked) playing()
            _state.update { it.copy(sync = Sync.LISTENING, syncHeard = 0f) }
            val duration = s.item.runtimeMs ?: player?.duration?.takeIf { it > 0 } ?: 0
            val found = runCatching {
                val lines = said(o)
                runCatching { listener.find(s, duration, lines) { part -> _state.update { it.copy(syncHeard = part) } } }.let { it.getOrNull() ?: beside(o, lines, duration) ?: it.getOrThrow() }
            }
            ensureActive()
            // A server that could not be asked is asked again the next time.
            if (found.isFailure) return@launch _state.update { it.copy(sync = if (asked) Sync.UNSURE else Sync.NONE) }
            val timing = found.getOrNull()
            if (timing == null) {
                keepTime()
                return@launch _state.update { it.copy(sync = Sync.UNSURE) }
            }
            val before = state.value.subtitleOffsetMs to state.value.subtitleStretch
            val right = if (timing.none) 0L to 1.0 else timing.offsetMs to timing.stretch
            timeSubtitles(right.first, right.second)
            _state.update { it.copy(sync = if (right == before) Sync.RIGHT else Sync.MOVED, syncNotice = !asked && right != before) }
            delay(NOTICE_MS)
            _state.update { it.copy(syncNotice = false) }
        }
    }

    /** The timing that brings [lines] in line with subtitles inside the file, which fit it by themselves. */
    private suspend fun beside(o: SubtitleOption, lines: List<LongRange>, durationMs: Long): Timing? {
        val own = state.value.subtitles.filter { !it.external && !it.forced && it.url != null && it.key != o.key }
        val right = said(own.firstOrNull { !it.hearingImpaired } ?: own.firstOrNull() ?: return null)
        return withContext(Dispatchers.Default) { Timing.of(lines, listOf(Talk(right, durationMs))) }?.takeIf { it.certain }
    }

    private suspend fun said(o: SubtitleOption): List<LongRange> {
        val lines = cues.value.takeIf { o.key == state.value.subtitleKey && it.isNotEmpty() } ?: withContext(Dispatchers.IO) { readSubtitle(o) }
        return spoken(lines) { all -> all.joinToString(" ") { it.text ?: "" } }
    }

    /** Shows a picture subtitle through ExoPlayer, or keeps ExoPlayer's text output off. */
    private fun applyImageTrack() {
        val p = exo ?: return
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
        audioPick?.let { pick ->
            val group = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.getOrNull(pick) ?: return@let
            audioPick = null
            val p = exo ?: return@let
            if (!group.isSelected && group.isSupported) p.trackSelectionParameters =
                p.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
        }
        // Picture tracks become known only after the file is opened.
        val ordinal = _state.value.subtitles.firstOrNull { it.key == _state.value.subtitleKey }?.imageOrdinal ?: return
        val group = imageGroups(tracks).getOrNull(ordinal) ?: return
        if (!group.isSelected) applyImageTrack()
    }

    private fun readSubtitle(o: SubtitleOption): List<Timed<List<Cue>>> {
        val raw = when {
            o.uri != null -> getApplication<Application>().contentResolver.openInputStream(Uri.parse(o.uri))?.use { it.readBytes() }
            o.url != null -> read(o.url, MAX_SUBTITLE_BYTES)
            else -> null
        } ?: error("No subtitle source")
        if (raw.size > MAX_SUBTITLE_BYTES) error("Subtitle file too large")
        return parse(SubtitleText.toUtf8(raw), SubtitleText.kind(o.uri ?: o.url, o.codec))
    }

    /** A small file from the server, or from this device when the title is kept here. Null when it has more than [limit] bytes. */
    private fun read(url: String, limit: Int): ByteArray? {
        if (url.startsWith("file://")) return java.io.File(url.removePrefix("file://")).takeIf { it.length() <= limit }?.readBytes()
        return okHttp.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            if (r.body.contentLength() > limit || r.body.source().request(limit + 1L)) null else r.body.bytes()
        }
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
            .map { CuesWithTiming(it.cues.map(Standing::plain), it.startTimeUs, it.durationUs) }
        val texts = SubtitleText.fromTheRight(sorted.flatMap { it.cues }.map { it.text ?: "" }).iterator()
        return sorted.mapIndexed { i, c ->
            val start = c.startTimeUs / 1000
            val end = if (c.durationUs != C.TIME_UNSET) start + c.durationUs / 1000 else sorted.getOrNull(i + 1)?.let { it.startTimeUs / 1000 } ?: (start + 5_000)
            Timed(start, end, c.cues.map { cue -> texts.next().let { if (it === cue.text || cue.text == null) cue else cue.buildUpon().setText(it).build() } })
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
    fun shiftSubtitles(deltaMs: Long) {
        shiftTo((state.value.subtitleOffsetMs + deltaMs).coerceIn(-600_000, 600_000), state.value.subtitleStretch)
    }

    fun resetSubtitleOffset() = shiftTo(0, 1.0)

    /** The viewer's timing; what was being found out no longer counts. */
    private fun shiftTo(offsetMs: Long, stretch: Double) {
        syncing?.cancel()
        _state.update { it.copy(sync = Sync.NONE, syncNotice = false) }
        timeSubtitles(offsetMs, stretch)
    }

    private fun timeSubtitles(offsetMs: Long, stretch: Double) {
        _state.update { it.copy(subtitleOffsetMs = offsetMs, subtitleStretch = stretch) }
        mpv?.setSubtitleTime(offsetMs, stretch)
        keepTime()
    }

    /** The timing of the chosen subtitles is settled, and stays so for this title. */
    private fun keepTime() {
        val now = state.value
        times[now.subtitleKey ?: return] = now.subtitleOffsetMs to now.subtitleStretch
        remember(series = false)
    }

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
                    fresh = SubtitleOption.of(client.subtitles(s.item.id, s.mediaSourceId)).filter { it.key !in known }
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

    private var told = Told(true, 0, null, 0)
    private val sound = app.getSystemService(android.media.AudioManager::class.java)

    private fun volume(): Int? = runCatching {
        val stream = android.media.AudioManager.STREAM_MUSIC
        sound.getStreamVolume(stream) * 100 / sound.getStreamMaxVolume(stream)
    }.getOrNull()

    private suspend fun tick() {
        while (viewModelScope.isActive) {
            delay(250)
            if (mpv != null) {
                bridge.hasNext = state.value.nextEpisode != null
                bridge.refresh()
            }
            val p = own ?: continue
            val s = current ?: continue
            val pos = p.currentPosition
            val tools = state.value.tools
            val alone = turn == null
            if (tools.expired(SystemClock.elapsedRealtime())) {
                cancelNext()
                if (!alone) goAlone()
                p.pause()
                _state.update { it.copy(tools = PlaybackTools()) }
                continue
            }
            if (p.isPlaying) tools.loopStart(pos)?.let { p.seekTo(it) }
            val seg = Segments.active(parts, pos)
            if (alone && !tools.blocksNext && seg != null && settings.autoSkipSegments && _state.value.activeSegment != seg) {
                p.seekTo(seg.endMs)
            }
            val snap = mpv?.snapshot()
            val ahead = snap?.bufferedMs ?: (p.bufferedPosition - pos).coerceAtLeast(0)
            val rest = (p.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE) - pos
            if (!s.local && p.playWhenReady && ahead < minOf(COMFORT_MS, rest - 1_000)) client.hurry()
            meter.look(mpv == null && !s.local && exo?.isLoading == true, SystemClock.elapsedRealtime())
            val v = exo?.videoFormat
            val a = exo?.audioFormat
            _state.update {
                it.copy(
                    activeSegment = seg,
                    stats = PlayerStats(
                        videoCodec = snap?.videoCodec ?: v?.codecs ?: v?.sampleMimeType ?: s.videoCodec,
                        resolution = v?.let { f -> "${f.width}×${f.height}" } ?: s.width?.let { w -> "$w×${s.height}" },
                        frameRate = snap?.frameRate ?: v?.frameRate?.takeIf { f -> f > 0 },
                        bitrateKbps = snap?.bitrateKbps ?: (v?.bitrate?.takeIf { b -> b > 0 } ?: s.bitrate)?.div(1000),
                        audioCodec = snap?.audioCodec ?: a?.codecs ?: a?.sampleMimeType,
                        audioChannels = snap?.audioChannels ?: a?.channelCount?.takeIf { c -> c > 0 },
                        method = s.method,
                        container = s.container,
                        range = s.videoRange,
                        droppedFrames = snap?.droppedFrames ?: dropped,
                        bufferedSec = (ahead / 1000).toInt(),
                        speedKbps = if (s.local) null else if (snap != null) snap.speedKbps else meter.kbps,
                    ),
                )
            }
            if (p.isPlaying) ended = false
            if (alone && !tools.blocksNext && p.isPlaying && !advancing && !state.value.loading) checkNext(p, s, pos)
            val paused = !p.playWhenReady
            val volume = volume()
            val now = SystemClock.elapsedRealtime()
            if (reporting?.isActive != true && !advancing && !state.value.loading && told.isOld(paused, pos, volume, p.playbackParameters.speed, now)) {
                told = Told(paused, pos, volume, now)
                val audio = audioIndex()
                val subtitle = subtitleIndex()
                reporting = viewModelScope.launch { client.reportProgress(s, pos, paused, audio, subtitle, volume) }
            }
        }
    }

    /** Whether the next title starts by itself: always when a number of episodes or a queue was asked for. */
    private fun goesOn() = settings.autoNextEpisode || state.value.tools.episodes > 1 || state.value.queue.ids.isNotEmpty()

    private fun checkNext(p: Player, s: StreamInfo, pos: Long) {
        val next = _state.value.nextEpisode ?: return
        if (!goesOn() || nextDismissed || countdownJob != null) return
        val at = PlaybackRules.nextCardAt(p.duration.takeIf { it != C.TIME_UNSET } ?: 0, parts) ?: return
        if (pos < at) return
        countdownJob = viewModelScope.launch {
            for (sec in PlaybackRules.COUNTDOWN_SEC downTo 1) {
                if (current !== s || state.value.tools.blocksNext || p.currentPosition < at ||
                    (!p.playWhenReady && p.playbackState != Player.STATE_ENDED)) {
                    countdownJob = null
                    _state.update { it.copy(countdown = null) }
                    return@launch
                }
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
        val group = together
        val here = turn
        if (group != null && here != null) {
            val programme = group.programme.value ?: return
            val later = programme.turns.drop(programme.at + 1)
            val goal = later.firstOrNull { it.item == next.id } ?: programme.turns.firstOrNull { it.item == next.id } ?: return
            return if (goal == later.firstOrNull()) group.next(here) else group.turnTo(goal)
        }
        if (advancing || state.value.loading) return
        advancing = true
        player?.pause()
        countdownJob?.cancel()
        countdownJob = null
        autoPlayedInARow = if (auto) autoPlayedInARow + 1 else 0
        viewModelScope.launch {
            current?.let { client.reportStop(it, player?.currentPosition ?: 0) }
            advancing = false
            if (auto && (nextDismissed || state.value.tools.blocksNext)) return@launch
            if (auto && state.value.tools.episodes == 0 && PlaybackRules.askStillWatching(autoPlayedInARow, settings.stillWatchingAfter)) {
                player?.pause()
                _state.update { it.copy(stillWatching = true, countdown = null) }
                pendingNext = next
                return@launch
            }
            loadNext(next)
        }
    }

    /** Back to the beginning, or, from the first seconds, to the title before this one. */
    fun playPrevious() {
        val p = player ?: return
        val item = current?.item ?: return
        if (p.currentPosition > 5_000) return p.seekTo(0)
        val here = turn
        if (here != null && state.value.queue.at > 0) { together?.previous(here); return }
        if (here != null) return p.seekTo(0)
        val queue = state.value.queue
        viewModelScope.launch {
            val before = runCatching {
                if (queue.ids.isEmpty()) client.previousEpisode(item) else queue.ids.getOrNull(queue.at - 1)?.let { client.item(it) }
            }.getOrNull()
            if (before != null) playNext(item = before) else p.seekTo(0)
        }
    }

    /** Plays the sound track with this number in the server's list. */
    fun selectAudio(index: Int) {
        val s = current ?: return
        val at = s.audio.indexOfFirst { it.index == index }.takeIf { it >= 0 } ?: return
        if (s.method != PlayMethod.DIRECT_PLAY) {
            // The stream holds one sound track: another one is another stream.
            picks = picks.copy(audio = index)
            val pos = player?.currentPosition ?: 0
            viewModelScope.launch { load(s.item.id, pos, forceTranscode = s.method == PlayMethod.TRANSCODE) }
            return
        }
        mpv?.let { it.selectTrack(TrackType.AUDIO, (at + 1).toString()); return }
        audioPick = at
        exo?.let { onTracksChanged(it.currentTracks) }
    }

    /** Does what another device asks, as far as it concerns what is playing. */
    fun order(order: Order) {
        val p = player ?: return
        when (order) {
            Order.Pause -> { pausedDuringSetup = true; p.pause() }
            Order.Resume -> p.play()
            Order.Toggle -> if (p.playWhenReady) p.pause() else p.play()
            is Order.Seek -> p.seekTo(order.positionMs)
            Order.Rewind -> p.seekBack()
            Order.Forward -> p.seekForward()
            Order.Next -> playNext()
            Order.Previous -> playPrevious()
            is Order.Audio -> selectAudio(order.index)
            is Order.Subtitle -> {
                if (order.shiftMs != 0L) {
                    if (order.index == subtitleIndex()) shiftSubtitles(order.shiftMs)
                } else selectSubtitle("s:${order.index}")
            }
            is Order.Queue -> {
                if (turn != null) { together?.queue(order.items, order.end); return }
                val item = current?.item ?: return
                _state.update { it.copy(queue = it.queue.plus(order.items, item.id, order.end), episodes = null) }
                viewModelScope.launch {
                    val next = following(item)
                    if (current?.item === item) _state.update { it.copy(nextEpisode = next) }
                }
            }
            else -> Unit
        }
    }

    /** What to ask another device for so that it goes on from here. */
    fun handOver(): Order.Play? {
        val s = current ?: return null
        val queue = state.value.queue
        val ids = if (queue.ids.isEmpty()) listOfNotNull(s.item.id, state.value.nextEpisode?.id.takeIf { goesOn() }) else queue.ids.drop(queue.at)
        return Order.Play(ids, positionMs = player?.currentPosition ?: 0, picks = Picks(s.mediaSourceId, audioIndex(), subtitleIndex(),
            state.value.let { com.medram.aurelplayer.core.CaptionClock(it.subtitleOffsetMs, it.subtitleStretch) }))
    }

    private suspend fun loadNext(next: Item) {
        _state.update { it.copy(queue = it.queue.to(next.id)) }
        load(next.id, 0, forceTranscode = false)
    }

    private var pendingNext: Item? = null

    fun stillWatchingAnswer(yes: Boolean) {
        _state.update { it.copy(stillWatching = false) }
        autoPlayedInARow = 0
        val next = pendingNext ?: return
        pendingNext = null
        if (yes) viewModelScope.launch { loadNext(next) }
    }

    /** Listens for the intro and the credits of an episode when the server knows nothing of them. What was heard before is there at once. */
    private fun findParts(s: StreamInfo) {
        finding?.cancel()
        val missing = setOf(SegmentType.INTRO, SegmentType.OUTRO) - s.segments.map { it.type }.toSet()
        if (!settings.findIntros || missing.isEmpty() || s.item.kind != ItemKind.EPISODE || film != null) return
        fun show(found: List<Segment>) {
            if (current !== s) return
            parts = Segments.merge(s.segments, found.filter { it.type in missing })
            _state.update { it.copy(stream = it.stream?.copy(segments = parts)) }
        }
        finding = viewModelScope.launch {
            show(recognizer.known(s.item.id))
            // Whole episodes are listened to, which only a server in the house can be asked for.
            if (s.local || !client.isNear) return@launch
            playing()
            runCatching { recognizer.look(s.item, missing, ::show) }
        }
    }

    /** Waits until the picture runs: what is watched comes first. */
    private suspend fun playing() = withTimeoutOrNull(10_000) { while (!running) delay(200) }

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
        if (s.local || client.session?.source == Source.AURELIO || settings.maxBitrateMbps == maxMbps) return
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
        if (film != null) return skipIntros()
        if (turn != null) follower?.rest()
        val now = System.currentTimeMillis()
        if (now - lastNetworkRetry > 60_000) networkTries = 0
        if (error.errorCode in NETWORK_ERRORS && networkTries < NETWORK_TRIES) {
            // The server moved (new Wi-Fi, new address) or dropped for a moment: find it and carry on where it was.
            lastNetworkRetry = now
            val wait = 2_000L * networkTries++
            val pos = player?.currentPosition ?: 0
            viewModelScope.launch {
                delay(wait)
                if (current !== s) return@launch
                client.relocate()
                load(s.item.id, pos, forceTranscode = s.method == PlayMethod.TRANSCODE)
            }
            return
        }
        if (error.errorCode !in NETWORK_ERRORS && EngineRules.afterError(settings.engine, mpvAvailable, EngineKind.EXO, triedMpv) != null) {
            begin(s, player?.currentPosition ?: 0, EngineKind.MPV, true)
            showSubtitle(state.value.subtitleKey)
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
        if (playbackState == Player.STATE_ENDED && !ended && film != null) {
            ended = true
            viewModelScope.launch { nextIntro() }
            return
        }
        if (playbackState == Player.STATE_ENDED && !ended) {
            val tools = state.value.tools
            if (tools.sleepAtEnd || tools.expired(SystemClock.elapsedRealtime())) {
                cancelNext()
                if (turn != null) goAlone()
                own?.pause()
                _state.update { it.copy(tools = PlaybackTools()) }
                return
            }
            if (tools.repeat || tools.b != null) {
                player?.seekTo(tools.a ?: 0)
                player?.play()
                return
            }
            if (tools.blocksNext) return
            ended = true
            // Every device of the group says so, and the server moves on once.
            turn?.let { together?.next(it); return }
            val next = _state.value.nextEpisode
            when {
                countdownJob != null -> Unit
                next != null && goesOn() && !nextDismissed -> playNext(auto = true, item = next)
                else -> _state.update { it.copy(over = true) }
            }
        }
    }

    fun previousChapter() {
        val e = player ?: return
        val pos = e.currentPosition
        val starts = current?.item?.chapters.orEmpty().map { it.startMs }
        val target = starts.lastOrNull { it < pos - 3000 } ?: 0L
        e.seekTo(target)
    }

    fun nextChapter() {
        val e = player ?: return
        val pos = e.currentPosition
        current?.item?.chapters.orEmpty().map { it.startMs }.firstOrNull { it > pos + 500 }?.let(e::seekTo)
    }


    fun updateTools(tools: PlaybackTools) {
        if (tools.blocksNext) cancelNext()
        nextDismissed = false
        _state.update { it.copy(tools = tools) }
    }

    fun loadEpisodes() {
        val item = current?.item ?: return
        val queue = state.value.queue.ids
        if (queue.isEmpty() && item.seriesId == null) return
        if (state.value.episodes != null || episodeRequest?.isActive == true) return
        _state.update { it.copy(episodeError = false) }
        episodeRequest = viewModelScope.launch {
            val result = runCatching { if (queue.isEmpty()) client.episodes(item.seriesId!!, null) else client.items(queue) }
            if (isActive && item.id == current?.item?.id)
                _state.update { it.copy(episodes = result.getOrNull(), episodeError = result.isFailure) }
        }
    }

    fun step() {
        val p = player ?: return
        p.pause()
        mpv?.let { it.frameStep(true); return }
        val fps = state.value.stats.frameRate ?: 24f
        p.seekTo(p.currentPosition + (1000f / fps).toLong().coerceAtLeast(1))
    }

    fun applyPicture(value: PictureOptions) {
        mpv?.run {
            setVideoAdjust(value.adjust)
            setAspect(value.aspect)
            setShader(value.shader)
            setDeinterlace(value.deinterlace)
            setCrop(value.crop)
        }
        _state.update { it.copy(picture = value) }
    }

    fun screenshot(dir: java.io.File): java.io.File? = mpv?.screenshot(dir)

    fun audioDelay(ms: Long) {
        mpv?.setAudioDelay(ms)
        _state.update { it.copy(audioDelay = ms) }
    }

    fun setCrop(crop: Crop?, label: String? = null) {
        detection?.cancel()
        _state.update { it.copy(detecting = false, detectFailed = false) }
        applyPicture(state.value.picture.copy(crop = crop, cropLabel = label))
    }

    fun cropToRatio(label: String, ratio: Float) {
        val v = mpv?.snapshot()
        setCrop(Crop.forRatio(ratio, v?.videoWidth ?: exo?.videoSize?.width ?: 0,
            v?.videoHeight ?: exo?.videoSize?.height ?: 0), label)
    }

    /** Looks for black bars in the server's preview thumbnails across the film. */
    fun detectBars() {
        val s = current ?: return
        if (_state.value.detecting) return
        _state.update { it.copy(detecting = true, detectFailed = false) }
        detection = viewModelScope.launch {
            val dur = player?.duration?.takeIf { it > 0 } ?: s.item.runtimeMs ?: 0L
            val found = run {
                val frames = mutableListOf<Crop>()
                if (dur > 0) for (i in 1..6) {
                    val bmp = preview(dur * i / 7) ?: continue
                    withContext(Dispatchers.Default) {
                        val px = IntArray(bmp.width * bmp.height)
                        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                        val luma = IntArray(px.size) { k -> val c = px[k]; ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000 }
                        BarDetector.frame(luma, bmp.width, bmp.height)?.let { frames += it }
                    }
                }
                BarDetector.combine(frames)
            }
            _state.update { it.copy(detecting = false) }
            if (found != null) setCrop(found, "auto") else _state.update { it.copy(detectFailed = true) }
        }
    }


    suspend fun preview(positionMs: Long): Bitmap? {
        val s = current ?: return null
        val t = s.trickplay ?: return null
        val index = t.index(positionMs)
        val tile = index / t.perTile
        val x = (index % t.tileW) * t.width
        val y = (index % t.perTile / t.tileW) * t.height
        val cached = previewCache[tile]
        val bytes = cached ?: withContext(Dispatchers.IO) {
            runCatching { client.preview(s, tile)?.let { read(it, MAX_PREVIEW_BYTES) } }.getOrNull()
        } ?: return null
        if (s !== current) return null
        previewCache[tile] = bytes
        return withContext(Dispatchers.Default) {
            runCatching {
                @Suppress("DEPRECATION")
                val decoder = android.graphics.BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
                    ?: return@runCatching null
                try {
                    if (x + t.width > decoder.width || y + t.height > decoder.height) null
                    else decoder.decodeRegion(android.graphics.Rect(x, y, x + t.width, y + t.height), BitmapFactory.Options())
                } finally { decoder.recycle() }
            }.getOrNull()
        }
    }

    private var eq: android.media.audiofx.Equalizer? = null
    private var enhancer: android.media.audiofx.LoudnessEnhancer? = null
    private fun releaseEffects() {
        runCatching { eq?.release() }
        runCatching { enhancer?.release() }
        eq = null
        enhancer = null
    }
    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        releaseEffects()
        if (audioSessionId > 0 && mpv == null) {
            applyEqualizer(Eq.parse(settings.equalizer))
            boost(state.value.boost)
        }
    }
    fun boost(percent: Int) {
        _state.update { it.copy(boost = percent) }
        mpv?.let { it.setVolumeBoost(percent); return }
        if (percent == 100 && enhancer == null) return
        val player = exo?.takeIf { it.audioSessionId > 0 } ?: return
        // LoudnessEnhancer adds gain in millibels; 100 % = no change, 200 % = +6 dB.
        val gain = (2000 * Math.log10(percent.coerceIn(100, 300) / 100.0)).toInt()
        runCatching {
            val e = enhancer ?: android.media.audiofx.LoudnessEnhancer(player.audioSessionId).also { enhancer = it }
            e.setTargetGain(gain)
            e.enabled = percent > 100
        }
    }


    fun equalizer(gains: List<Int>?) {
        savePlayer { it.copy(equalizer = gains?.let(Eq::serialize).orEmpty()) }
        applyEqualizer(gains)
    }

    private fun applyEqualizer(g: List<Int>?) {
        mpv?.let { it.setEqualizer(g); return }
        val player = exo?.takeIf { it.audioSessionId > 0 } ?: return
        runCatching {
            if (g == null || g.all { it == 0 }) { eq?.enabled = false; return }
            val e = eq ?: android.media.audiofx.Equalizer(0, player.audioSessionId).also { eq = it }
            val range = e.bandLevelRange
            for (b in 0 until e.numberOfBands) {
                val hz = e.getCenterFreq(b.toShort()) / 1000.0
                val mb = (Eq.levelAt(hz, g) * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                e.setBandLevel(b.toShort(), mb.toShort())
            }
            e.enabled = true
        }
    }

    fun savePlayer(change: (PlayerSettings) -> PlayerSettings) {
        viewModelScope.launch { settingsStore.updatePlayer(change) }
    }

    private companion object {
        const val NETWORK_TRIES = 4
        val NETWORK_ERRORS = setOf(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )
        const val MAX_SUBTITLE_BYTES = 8 * 1024 * 1024
        const val MAX_PREVIEW_BYTES = 4 * 1024 * 1024
        /** With less than this ahead of it the player needs the whole way to the server. */
        const val COMFORT_MS = 20_000L
        /** How long the viewer is told that the subtitles were moved. */
        const val NOTICE_MS = 5_000L
        const val INTROS_MS = 2_500L
        val imageMimes = setOf(MimeTypes.APPLICATION_PGS, MimeTypes.APPLICATION_VOBSUB, MimeTypes.APPLICATION_DVBSUBS)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        // A call came in, or the headphones were pulled out: the others wait as well.
        val taken = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS || reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
        if (!playWhenReady && taken && turn != null && mpv == null) together?.pause()
    }

    private fun goAlone() {
        turn = null
        follower?.stop()
        tellCompany()
        viewModelScope.launch { runCatching { together?.leave() } }
    }

    override fun onCleared() {
        val s = current
        val pos = own?.currentPosition ?: 0
        follower?.stop()
        releaseEffects()
        exo?.release()
        exo = null
        if (adapter.isInitialized()) bridge.release()
        mpv?.release()
        mpv = null
        // The view model scope is gone: report the stop on a detached scope so the resume point is saved.
        if (s != null) CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { client.reportStop(s, pos) }
    }
}

/** What the server was last told of the player, to notice when something else has to be said. */
internal class Told(val paused: Boolean, val positionMs: Long, val volume: Int?, val at: Long) {
    /** True once the player is not where the server believes it to be: paused, moved, louder. */
    fun isOld(paused: Boolean, positionMs: Long, volume: Int?, speed: Float, now: Long): Boolean {
        val expected = this.positionMs + if (this.paused) 0 else ((now - at) * speed).toLong()
        return now - at >= 10_000 || paused != this.paused || volume != this.volume || kotlin.math.abs(positionMs - expected) > 3_000
    }
}
