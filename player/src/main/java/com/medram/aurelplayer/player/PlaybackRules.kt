package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType

/** Small decisions of the player, kept pure so they can be tested. */
object PlaybackRules {
    const val COUNTDOWN_SEC = 10
    private const val TAIL_MS = 25_000L

    /** Where the "next episode" card appears: the outro start, or the last 25 seconds. */
    fun nextCardAt(durationMs: Long, segments: List<Segment>): Long? {
        if (durationMs <= 0) return null
        val outro = segments.filter { it.type == SegmentType.OUTRO && it.startMs > durationMs / 2 }.minOfOrNull { it.startMs }
        return outro ?: (durationMs - TAIL_MS).coerceAtLeast(0)
    }

    /** True when the viewer should be asked "Still watching?" before the next episode. */
    fun askStillWatching(autoPlayedInARow: Int, limit: Int): Boolean = limit > 0 && autoPlayedInARow >= limit

    /** Seek target for a horizontal drag of [fraction] of the screen width (full width = 90 s). */
    fun dragSeek(positionMs: Long, durationMs: Long, fraction: Float): Long =
        (positionMs + (fraction * 90_000).toLong()).coerceIn(0, durationMs.coerceAtLeast(0))

    /** Share of the screen height a drag must cover to go from 0 to 100 % brightness or volume. */
    const val LEVEL_DRAG_SPAN = 0.7f

    /**
     * Brightness or volume (0..1) after a vertical drag of [dragPx] (up is positive) that started at [start].
     * The whole drag is measured from its start, so small moves add up instead of each one jumping a step.
     */
    fun dragLevel(start: Float, dragPx: Float, heightPx: Float): Float =
        if (heightPx <= 0f) start else (start + dragPx / (heightPx * LEVEL_DRAG_SPAN)).coerceIn(0f, 1f)

    /** Volume step (0..max) for a level; changes only when the level reaches the next step. */
    fun volumeStep(level: Float, max: Int): Int = Math.round(level.coerceIn(0f, 1f) * max)

    fun formatTime(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(java.util.Locale.ROOT, "%d:%02d", m, s)
    }
}
