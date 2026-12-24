package com.medram.aurelplayer.player

import kotlin.math.abs
import kotlin.math.roundToInt

/** Finds the picture rate of a television at which every picture of a film stands equally long. */
object FrameRates {
    /** How long a television may stay dark while it changes. */
    const val CHANGE_MS = 2_000L

    data class Mode(val id: Int, val width: Int, val height: Int, val rate: Float)

    /**
     * The mode for a film with [fps] pictures in a second, as large as the one in use ([now]). Null when none suits it.
     * 23.976 goes before 24, and the mode in use stays when it is as good as any other.
     */
    fun best(modes: List<Mode>, now: Int, fps: Float): Int? {
        val used = modes.firstOrNull { it.id == now } ?: return null
        if (fps < 10f) return null
        return modes.filter { it.width == used.width && it.height == used.height }
            .mapNotNull { mode -> off(mode.rate, fps)?.let { mode to it } }
            .minWithOrNull(compareBy({ it.second > EXACT }, { it.first.id != now }, { -it.first.rate }))?.first?.id
    }

    /** How far [rate] is from showing each picture a whole number of times; null when it is too far. */
    private fun off(rate: Float, fps: Float): Float? {
        val times = (rate / fps).roundToInt()
        if (times < 1) return null
        return abs(rate / (times * fps) - 1).takeIf { it < NEAR }
    }

    /** 24 and 23.976 are one part in a thousand apart. */
    private const val EXACT = 0.0004f
    private const val NEAR = 0.002f
}
