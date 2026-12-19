package com.medram.aurelplayer.player

import android.content.Context
import android.graphics.Color as AColor
import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.medram.aurelplayer.core.Passthrough
import com.medram.aurelplayer.core.PlayerSettings
import okhttp3.OkHttpClient

/** ExoPlayer with the FFmpeg audio decoder. */
@OptIn(UnstableApi::class)
class ExoEngine(
    context: Context,
    okHttp: OkHttpClient,
    authHeader: String,
    s: PlayerSettings,
) : PlaybackEngine, Player.Listener {
    override var listener: EngineListener? = null
    override val kind = EngineKind.EXO
    override val caps = setOf(Cap.FRAME_STEP, Cap.VOLUME_BOOST, Cap.EQUALIZER, Cap.CROP)
    private var enhancer: android.media.audiofx.LoudnessEnhancer? = null
    private var dropped = 0
    private var eq: android.media.audiofx.Equalizer? = null
    private var eqGains: List<Int>? = null
    private var cropState by androidx.compose.runtime.mutableStateOf<Crop?>(null)
    private var videoPx by androidx.compose.runtime.mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)

    private val player: ExoPlayer = run {
        val renderers = DefaultRenderersFactory(context)
            // OFF: FFmpeg decodes surround audio to PCM, so nothing is passed through to the receiver.
            .setExtensionRendererMode(
                if (s.passthrough == Passthrough.OFF) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON,
            )
            // Lets a Dolby Vision stream fall back to the HEVC (HDR10) decoder when needed.
            .setEnableDecoderFallback(s.doviFallback)
        val http = OkHttpDataSource.Factory(okHttp).setDefaultRequestProperties(mapOf("Authorization" to authHeader))
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http))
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
        ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(sources)
            .setLoadControl(load)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(step)
            .setSeekForwardIncrementMs(step)
            .build()
    }

    init {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .apply { if (s.audioLanguage.isNotBlank()) setPreferredAudioLanguage(s.audioLanguage) }
            .apply { if (s.subtitleLanguage.isNotBlank()) setPreferredTextLanguage(s.subtitleLanguage) }
            .build()
        player.addListener(this)
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                dropped += droppedFrames
            }
        })
    }

    override val sessionPlayer: Player get() = player

    override fun load(media: MediaSpec) {
        dropped = 0
        val subs = media.subtitles.map { t ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(t.url))
                .setMimeType(subtitleMime(t.codec))
                .setLanguage(t.language)
                .setLabel(t.label)
                .setSelectionFlags((if (t.forced) C.SELECTION_FLAG_FORCED else 0) or (if (t.default) C.SELECTION_FLAG_DEFAULT else 0))
                .build()
        }
        val item = MediaItem.Builder()
            .setUri(media.url)
            .setMediaId(media.id)
            .apply { if (media.hls) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .setSubtitleConfigurations(subs)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(media.title).setArtworkUri(media.artworkUrl?.let(Uri::parse)).build())
            .build()
        player.setMediaItem(item, media.startMs)
        player.prepare()
        player.playWhenReady = true
    }

    private fun subtitleMime(codec: String?): String = when (codec?.lowercase()) {
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "vtt", "webvtt" -> MimeTypes.TEXT_VTT
        else -> MimeTypes.APPLICATION_SUBRIP
    }

    /** A subtitle file the user picked on the phone. */
    override fun addSubtitle(uri: Uri, name: String?) {
        val item = player.currentMediaItem ?: return
        val lower = name?.lowercase().orEmpty()
        val mime = when {
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            lower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        val config = MediaItem.SubtitleConfiguration.Builder(uri).setMimeType(mime).setLabel(name ?: "File")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
        val existing = item.localConfiguration?.subtitleConfigurations.orEmpty()
        val pos = player.currentPosition
        player.setMediaItem(item.buildUpon().setSubtitleConfigurations(existing + config).build(), pos)
        player.prepare()
    }

    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    override fun seekBack() = player.seekBack()
    override fun seekForward() = player.seekForward()
    override fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)

    override fun snapshot(): EngineSnapshot {
        val v = player.videoFormat
        val a = player.audioFormat
        val size = player.videoSize
        val pos = player.currentPosition
        return EngineSnapshot(
            isPlaying = player.isPlaying,
            positionMs = pos,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: 0,
            bufferedMs = (player.bufferedPosition - pos).coerceAtLeast(0),
            speed = player.playbackParameters.speed,
            videoWidth = size.width,
            videoHeight = size.height,
            videoCodec = v?.codecs ?: v?.sampleMimeType,
            frameRate = v?.frameRate?.takeIf { it > 0 },
            bitrateKbps = v?.bitrate?.takeIf { it > 0 }?.div(1000),
            audioCodec = a?.codecs ?: a?.sampleMimeType,
            audioChannels = a?.channelCount?.takeIf { it > 0 },
            droppedFrames = dropped,
        )
    }

    override fun tracks(): List<TrackInfo> = buildList {
        player.currentTracks.groups.forEachIndexed { gi, g ->
            val type = when (g.type) {
                C.TRACK_TYPE_AUDIO -> TrackType.AUDIO
                C.TRACK_TYPE_TEXT -> TrackType.SUBTITLE
                else -> return@forEachIndexed
            }
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                add(info(f, "$gi:$i", type, i, g.isTrackSelected(i)))
            }
        }
    }

    private fun info(f: Format, id: String, type: TrackType, index: Int, selected: Boolean): TrackInfo {
        val lang = f.language?.takeIf { it != "und" && it != C.LANGUAGE_UNDETERMINED }
        return TrackInfo(
            id = id,
            type = type,
            title = f.label ?: lang?.let { java.util.Locale.forLanguageTag(it).displayLanguage } ?: "#${index + 1}",
            language = lang,
            codec = (f.codecs ?: f.sampleMimeType?.substringAfter('/'))?.uppercase(),
            channels = f.channelCount.takeIf { it > 0 },
            forced = f.selectionFlags and C.SELECTION_FLAG_FORCED != 0,
            sdh = f.roleFlags and (C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND or C.ROLE_FLAG_TRANSCRIBES_DIALOG) != 0 || f.label?.contains("SDH", true) == true,
            signs = f.label?.let { it.contains("sign", true) || it.contains("song", true) } == true,
            default = f.selectionFlags and C.SELECTION_FLAG_DEFAULT != 0,
            selected = selected,
        )
    }

    override fun selectTrack(type: TrackType, id: String?) {
        val exoType = if (type == TrackType.AUDIO) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
        val b = player.trackSelectionParameters.buildUpon()
        if (id == null) {
            b.setTrackTypeDisabled(exoType, true)
        } else {
            val (gi, ti) = id.split(':').map { it.toInt() }
            val group = player.currentTracks.groups.getOrNull(gi) ?: return
            b.setTrackTypeDisabled(exoType, false).setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, ti))
        }
        player.trackSelectionParameters = b.build()
    }

    override fun setVolumeBoost(percent: Int) {
        // LoudnessEnhancer adds gain in millibels; 100 % = no change, 200 % = +6 dB.
        val gain = (2000 * Math.log10(percent.coerceIn(100, 300) / 100.0)).toInt()
        runCatching {
            val e = enhancer ?: android.media.audiofx.LoudnessEnhancer(player.audioSessionId).also { enhancer = it }
            e.setTargetGain(gain)
            e.enabled = percent > 100
        }
    }

    override fun setEqualizer(gains: List<Int>?) {
        eqGains = gains
        applyEqualizer()
    }

    private fun applyEqualizer() {
        runCatching {
            val g = eqGains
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

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        runCatching { eq?.release() }
        eq = null
        applyEqualizer()
    }

    override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
        videoPx = androidx.compose.ui.unit.IntSize(videoSize.width, videoSize.height)
    }

    override fun setCrop(crop: Crop?) { cropState = crop?.takeUnless { it.isNone } }

    override fun setVideoEnabled(enabled: Boolean) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !enabled).build()
    }

    override fun frameStep(forward: Boolean) {
        player.pause()
        val fps = player.videoFormat?.frameRate?.takeIf { it > 0 } ?: 24f
        val step = (1000 / fps).toLong().coerceAtLeast(1)
        player.seekTo((player.currentPosition + if (forward) step else -step).coerceAtLeast(0))
    }

    override fun release() {
        enhancer?.release()
        runCatching { eq?.release() }
        player.release()
    }

    override fun onPlayerError(error: PlaybackException) {
        listener?.onError(error.errorCodeName)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) listener?.onEnded()
    }

    @Composable
    override fun Surface(modifier: Modifier, resize: ResizeMode, settings: PlayerSettings) {
        var box by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        val layout = if (resize == ResizeMode.FIT) cropState?.layout(videoPx.width, videoPx.height, box.width.toFloat(), box.height.toFloat()) else null
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setKeepContentOnPlayerReset(true)
                }
            },
            update = { view ->
                view.player = player
                view.resizeMode = when (resize) {
                    ResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    ResizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    ResizeMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                }
                view.subtitleView?.let { applySubtitleStyle(it, settings) }
            },
            modifier = modifier.onSizeChanged { box = it }.graphicsLayer {
                if (layout != null) { scaleX = layout[0]; scaleY = layout[0]; translationX = layout[1]; translationY = layout[2] }
            },
        )
    }

    private fun applySubtitleStyle(view: SubtitleView, s: PlayerSettings) {
        view.setApplyEmbeddedStyles(true)
        view.setStyle(
            CaptionStyleCompat(
                s.subtitleColor.toInt(),
                if (s.subtitleBackground) AColor.argb(170, 0, 0, 0) else AColor.TRANSPARENT,
                AColor.TRANSPARENT,
                if (s.subtitleBackground) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                AColor.BLACK,
                null,
            ),
        )
        view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * s.subtitleSize)
        view.setBottomPaddingFraction(s.subtitleBottomPercent / 100f)
    }
}
