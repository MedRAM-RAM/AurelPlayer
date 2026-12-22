package com.medram.aurelplayer.ui.looks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.min

/**
 * Geometry of a row whose focus never moves: the frames slide under it. Positions are counted without end, so a row
 * longer than [LOOP] turns round, and a distance [d] is a fraction while the row is moving. Values are dp.
 */
internal class Strip(val pitch: Float = 166f, val gap: Float = 26f, val zoom: Float = 1.3f) {
    fun x(d: Float): Float = d * pitch + gap * d.coerceIn(-1f, 1f)

    fun scale(d: Float): Float = zoom + (1f - zoom) * min(abs(d), 1f)

    /** Frames beside the focus are quieter, and one that is about to change sides is already gone. */
    fun alpha(d: Float, size: Int): Float {
        val quiet = 1f - 0.28f * min(abs(d), 1f)
        if (size <= LOOP) return quiet
        val edge = size / 2f - abs(d)
        return quiet * (edge / 0.5f).coerceIn(0f, 1f)
    }

    companion object {
        const val LOOP = 4
        private const val REACH = 4

        /** The positions to draw around [at]; every title appears once at most. */
        fun window(at: Int, size: Int): IntRange {
            if (size <= 0) return IntRange.EMPTY
            if (size <= LOOP) return 0 until size
            val before = size / 2
            return at - min(before, REACH)..at + min(size - 1 - before, REACH)
        }

        fun step(at: Int, by: Int, size: Int): Int = when {
            size <= 0 -> 0
            size > LOOP -> at + by
            else -> (at + by).coerceIn(0, size - 1)
        }

        /** Where a row that was at [at] shows index [index] now, by the shortest way round. */
        fun toward(at: Int, index: Int, size: Int): Int {
            if (size <= 0) return 0
            if (size <= LOOP) return index
            var d = (index - at).mod(size)
            if (d > size / 2) d -= size
            return at + d
        }
    }
}

/**
 * Which row is current and where each one stands. A row remembers its title besides its position, so when the list is
 * reordered after watching it still rests on the same one.
 */
@Stable
internal class Places(row: String? = null, saved: Map<String, Spot> = emptyMap()) {
    data class Spot(val at: Int, val id: String)

    var row by mutableStateOf(row)
    private val spots = mutableStateMapOf<String, Spot>().apply { putAll(saved) }

    fun at(key: String, ids: List<String>): Int {
        val spot = spots[key] ?: return 0
        if (ids.isEmpty()) return 0
        val here = if (ids.size > Strip.LOOP) spot.at else spot.at.coerceIn(0, ids.lastIndex)
        if (ids[here.mod(ids.size)] == spot.id) return here
        val now = ids.indexOf(spot.id)
        return if (now >= 0) Strip.toward(here, now, ids.size) else here
    }

    fun put(key: String, ids: List<String>, at: Int) {
        if (ids.isNotEmpty()) spots[key] = Spot(at, ids[at.mod(ids.size)])
    }

    /** The same place counted from the start of the row, for looks whose rows have two ends. */
    fun index(key: String, ids: List<String>): Int = if (ids.isEmpty()) 0 else at(key, ids).mod(ids.size)

    /** Sets where a row opens the first time. */
    fun start(key: String, id: String) {
        if (key !in spots) spots[key] = Spot(0, id)
    }

    operator fun contains(key: String) = key in spots

    companion object {
        val Saver = listSaver<Places, String>(
            save = { p -> listOf(p.row.orEmpty()) + p.spots.flatMap { (key, spot) -> listOf(key, spot.at.toString(), spot.id) } },
            restore = { list -> Places(list[0].ifEmpty { null }, list.drop(1).chunked(3).associate { (key, at, id) -> key to Spot(at.toInt(), id) }) },
        )
    }
}

@Composable
internal fun rememberPlaces(): Places = rememberSaveable(saver = Places.Saver) { Places() }
