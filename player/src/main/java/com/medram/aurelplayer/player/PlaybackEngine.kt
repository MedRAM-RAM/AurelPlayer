package com.medram.aurelplayer.player

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.media3.common.Player
import com.medram.aurelplayer.core.PlayerSettings

enum class EngineKind { EXO, MPV }

enum class TrackType { AUDIO, SUBTITLE }

/** How the picture fills the screen. */
enum class ResizeMode { FIT, FILL, STRETCH }

/** An audio or subtitle track, described the same way whatever engine plays it. */
data class EngineTrack(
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
    /** Whether it could go on at once: the place is found and there is enough of the film. */
    val ready: Boolean = true,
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
    val speedKbps: Int? = null,
)

interface EngineListener {
    fun onError(code: String)
    fun onEnded()
    /** Paused by the system and not by the viewer: a call came in, the headphones were pulled out. */
    fun onInterrupted() {}
}

/** What an engine can do beyond the basics; the screen only offers the buttons an engine supports. */
enum class Cap { SUBTITLE_DELAY, AUDIO_DELAY, VIDEO_ADJUST, SHADERS, ASPECT_OVERRIDE, SCREENSHOT, FRAME_STEP, VOLUME_BOOST, DEINTERLACE, EQUALIZER, CROP }

/** Picture adjustments, each -100..100 (0 = unchanged). */
data class VideoAdjust(val brightness: Int = 0, val contrast: Int = 0, val saturation: Int = 0, val gamma: Int = 0, val hue: Int = 0)

/** Upscaling and tone-mapping presets of the mpv engine. */
enum class Shader { NONE, ANIME, SHARP }

/** The player the screen talks to. ExoPlayer or libmpv. */
interface PlaybackEngine {
    var listener: EngineListener?

    val kind: EngineKind
    val caps: Set<Cap>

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
    fun tracks(): List<EngineTrack>

    /** [id] null turns the type off. Audio cannot be turned off. */
    fun selectTrack(type: TrackType, id: String?)
    fun release()

    // Optional features: only called when the matching [Cap] is in [caps].
    /** Shows the subtitles this much later, with their times multiplied by [stretch]. */
    fun setSubtitleTime(offsetMs: Long, stretch: Double) {}
    fun setAudioDelay(ms: Long) {}
    fun setVideoAdjust(a: VideoAdjust) {}
    fun setShader(shader: Shader) {}
    /** "16:9", "4:3", "2.35:1"... or null for the file's own ratio. */
    fun setAspect(ratio: String?) {}
    fun setVolumeBoost(percent: Int) {}
    fun setDeinterlace(on: Boolean) {}
    /** dB per [Eq.freqs] band; null = off. */
    fun setEqualizer(gains: List<Int>?) {}
    /** Cuts the black bars; null = the whole picture. */
    fun setCrop(crop: Crop?) {}

    /** Off while only the sound is wanted (background playback, audio-only mode). */
    fun setVideoEnabled(enabled: Boolean) {}
    fun frameStep(forward: Boolean) {}
    /** Saves the current frame as a JPEG and returns it, or null. */
    fun screenshot(dir: java.io.File): java.io.File? = null

    /** The video and the subtitles. */
    @Composable
    fun Surface(modifier: Modifier, resize: ResizeMode, settings: PlayerSettings)
}
