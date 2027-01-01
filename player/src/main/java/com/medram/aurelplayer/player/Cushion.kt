package com.medram.aurelplayer.player

import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.DefaultAllocator
import java.util.concurrent.atomic.AtomicLong

/**
 * How much of the film has to lie ready before it goes on after it ran dry. Going on with two seconds, over a network a little
 * slower than the film, means a stop every few seconds: each stop that follows soon after another waits for more.
 */
class Cushion {
    private var stops = 0
    private var last = 0L

    /** It ran dry at [nowMs]: how long the film has to be covered now. */
    fun dry(nowMs: Long): Long {
        stops = if (stops > 0 && nowMs - last < CALM_MS) stops + 1 else 1
        last = nowMs
        return STEPS[(stops - 1).coerceAtMost(STEPS.lastIndex)]
    }

    private companion object {
        const val CALM_MS = 5 * 60_000L
        val STEPS = longArrayOf(5_000, 15_000, 30_000)
    }
}

/** What ExoPlayer loads ahead. [heap] is what the app may use in all: the film is kept there, and a full one stops everything. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PatientLoad(private val heap: Long = Runtime.getRuntime().maxMemory(), private val now: () -> Long = { System.nanoTime() / 1_000_000 }) : DefaultLoadControl(
    DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
    AHEAD_MS, DEFAULT_MIN_BUFFER_FOR_LOCAL_PLAYBACK_MS, AHEAD_MS, DEFAULT_MAX_BUFFER_FOR_LOCAL_PLAYBACK_MS,
    2_000, DEFAULT_BUFFER_FOR_PLAYBACK_FOR_LOCAL_PLAYBACK_MS, 5_000, DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_FOR_LOCAL_PLAYBACK_MS,
    DEFAULT_TARGET_BUFFER_BYTES, DEFAULT_PRIORITIZE_TIME_OVER_SIZE_THRESHOLDS, DEFAULT_PRIORITIZE_TIME_OVER_SIZE_THRESHOLDS_FOR_LOCAL_PLAYBACK,
    DEFAULT_BACK_BUFFER_DURATION_MS, DEFAULT_RETAIN_BACK_BUFFER_FROM_KEYFRAME,
) {
    private val cushion = Cushion()
    /** What the stop that is on waits for; null while there is none. */
    private var needMs: Long? = null

    override fun calculateTargetBufferBytes(parameters: LoadControl.Parameters, trackSelectionArray: Array<out ExoTrackSelection?>): Int =
        most(super.calculateTargetBufferBytes(parameters, trackSelectionArray), heap)

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        val enough = super.shouldStartPlayback(parameters)
        if (!parameters.rebuffering) {
            needMs = null
            return enough
        }
        val need = needMs ?: cushion.dry(now()).also { needMs = it }
        // Nothing more is loaded once the room for it is full.
        val ready = enough && (parameters.bufferedDurationUs >= need * 1000 * parameters.playbackSpeed || !shouldContinueLoading(parameters))
        if (ready) needMs = null
        return ready
    }

    companion object {
        private const val AHEAD_MS = 90_000
        private const val LEAST = 32L * 1024 * 1024

        fun most(wanted: Int, heap: Long): Int = minOf(wanted.toLong(), maxOf(LEAST, heap * 2 / 5)).toInt()
    }
}

/** How fast the film arrives. Counted only while it is being loaded: with enough ahead nothing is asked for. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class Meter : TransferListener {
    private val bytes = AtomicLong()
    private var since = 0L
    var kbps: Int? = null
        private set

    override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
    override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
    override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
        if (isNetwork) bytes.addAndGet(bytesTransferred.toLong())
    }
    override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit

    fun look(loading: Boolean, nowMs: Long) {
        if (!loading || since == 0L) {
            bytes.set(0)
            since = if (loading) nowMs else 0
        } else if (nowMs - since >= SPAN_MS) {
            kbps = (bytes.getAndSet(0) * 8 / (nowMs - since)).toInt()
            since = nowMs
        }
    }

    private companion object { const val SPAN_MS = 2_000L }
}
