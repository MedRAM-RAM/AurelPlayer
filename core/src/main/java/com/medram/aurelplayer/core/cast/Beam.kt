package com.medram.aurelplayer.core.cast

import com.medram.aurelplayer.core.Item

/** A subtitle the screen fetches and draws itself. */
data class Lines(val index: Int, val title: String, val language: String?, val url: String,
    val originMs: Long = 0, val correction: com.medram.aurelplayer.core.CaptionClock? = null)

enum class Pieces { TS, MP4 }

/** One title as a screen gets it: addresses it can reach, and what to write about it. */
data class Reel(
    val item: Item,
    val url: String,
    val mime: String,
    /** What the server cuts the film into; null for a film in one piece. */
    val pieces: Pieces?,
    /** The file as it lies on the server, not one the server makes meanwhile. */
    val direct: Boolean,
    val title: String,
    val detail: String? = null,
    val picture: String? = null,
    val durationMs: Long = 0,
    /** Where to begin, on the clock of what is sent. */
    val startMs: Long = 0,
    val lines: List<Lines> = emptyList(),
    /** The one of [lines] to show, by its index. */
    val shown: Int? = null,
)

enum class Stage {
    /** It loads, or waits for the network. */
    WAITING,
    PLAYING, PAUSED,
    /** The film ran to its end. */
    ENDED,
    /** The screen cannot show it. */
    FAILED,
    /** Somebody stopped it on the screen, or another app took the screen. */
    GONE,
    /** The remote stopped the film and it did not resume during the transition grace period. */
    STOPPED,
}

data class Told(val stage: Stage, val positionMs: Long = 0, val volume: Int? = null, val muted: Boolean = false)

/** The way to one screen, in its own language. An [java.io.IOException] means that it did not answer. */
interface Beam : AutoCloseable {
    suspend fun probe() {}
    suspend fun load(reel: Reel)
    suspend fun told(): Told
    suspend fun play()
    suspend fun pause()
    suspend fun stop()
    suspend fun seek(positionMs: Long)
    suspend fun volume(percent: Int)
    suspend fun mute(on: Boolean)

    /** Shows one of the reel's lines, or none. False when the title has to be sent again for it. */
    suspend fun lines(index: Int?): Boolean
}
