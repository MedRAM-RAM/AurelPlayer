package com.medram.aurelplayer.player

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.media3.common.Player
import com.medram.aurelplayer.core.PlayerSettings

enum class TrackType { AUDIO, SUBTITLE }

/** How the picture fills the screen. */
enum class ResizeMode { FIT, FILL, STRETCH }

/** An audio or subtitle track, described the same way whatever engine plays it. */
data class TrackInfo(
    /** Opaque, only meaningful to the engine that produced it. */
    val id: String,
    val type: TrackType,
    val title: String,
    val language: String? = null,
    val codec: String? = null,
    val channels: Int? = null,
    val forced: Boolean = false,
    val sdh: Boolean = false,
    val signs: Boolean = false,
    val default: Boolean = false,
    val external: Boolean = false,
    val selected: Boolean = false,
)

data class SubtitleSpec(
    val url: String,
    val codec: String?,
    val language: String?,
    val label: String?,
    val forced: Boolean,
    val default: Boolean,
)

/** Everything an engine needs to start one stream. */
data class MediaSpec(
    val id: String,
    val url: String,
    val title: String,
    val artworkUrl: String?,
    /** True for a server transcode (HLS). */
    val hls: Boolean,
    val startMs: Long,
    val subtitles: List<SubtitleSpec>,
)

/** What is playing right now, sampled by the screen and the view model. */
data class EngineSnapshot(
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    /** 0 while unknown. */
    val durationMs: Long = 0,
    val bufferedMs: Long = 0,
    val speed: Float = 1f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoCodec: String? = null,
    val frameRate: Float? = null,
    val bitrateKbps: Int? = null,
    val audioCodec: String? = null,
    val audioChannels: Int? = null,
    val droppedFrames: Int = 0,
)

interface EngineListener {
    fun onError(code: String)
    fun onEnded()
}

/** The player the screen talks to. ExoPlayer today, libmpv next. */
interface PlaybackEngine {
    var listener: EngineListener?

    /** A Media3 player for the media session and notification, or null when the engine has none. */
    val sessionPlayer: Player?

    fun load(media: MediaSpec)
    fun addSubtitle(uri: Uri, name: String?)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun seekBack()
    fun seekForward()
    fun setSpeed(speed: Float)
    fun snapshot(): EngineSnapshot
    fun tracks(): List<TrackInfo>

    /** [id] null turns the type off. Audio cannot be turned off. */
    fun selectTrack(type: TrackType, id: String?)
    fun release()

    /** The video and the subtitles. */
    @Composable
    fun Surface(modifier: Modifier, resize: ResizeMode, settings: PlayerSettings)
}
