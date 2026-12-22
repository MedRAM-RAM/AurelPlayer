package com.medram.aurelplayer.core

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Listens for talk: how likely it is that somebody speaks, [RATE] times a second. */
class SpeechMeter {
    private val voice = Voice()
    private var likely = FloatArray(4_096)
    private var length = 0
    private val pieces = Pieces(Voice.PIECE, Voice.PIECE) { samples, from ->
        if (length == likely.size) likely = likely.copyOf(length * 2)
        likely[length++] = voice.of(samples, from)
    }

    fun add(samples: ShortArray, count: Int) = pieces.add(samples, count)

    fun curve(): FloatArray {
        val each = Voice.PIECE * RATE / Sound.RATE.toFloat()
        return FloatArray((length * each).toInt()) { i ->
            val at = (i + 0.5f) / each - 0.5f
            val before = at.toInt().coerceIn(0, length - 1)
            val after = (before + 1).coerceAtMost(length - 1)
            likely[before] + (likely[after] - likely[before]) * (at - before).coerceIn(0f, 1f)
        }
    }

    companion object {
        const val RATE = 50

        /** What stands out of the twenty seconds around it. */
        internal fun even(x: FloatArray): FloatArray {
            val around = average(x, 20 * RATE)
            return FloatArray(x.size) { x[it] - around[it] }
        }

        private fun average(x: FloatArray, width: Int): FloatArray {
            if (x.isEmpty()) return x
            val sums = DoubleArray(x.size + 1)
            for (i in x.indices) sums[i + 1] = sums[i] + x[i]
            return FloatArray(x.size) { i ->
                val from = (i - width / 2).coerceAtLeast(0)
                val to = (i - width / 2 + width).coerceAtMost(x.size)
                ((sums[to] - sums[from]) / (to - from)).toFloat()
            }
        }

        internal fun spread(x: FloatArray): Float {
            val mean = x.average()
            return sqrt(x.sumOf { (it - mean) * (it - mean) } / x.size.coerceAtLeast(1)).toFloat().coerceAtLeast(1e-6f)
        }
    }
}

/** A part of the film from [fromMs] on, with how likely somebody speaks in it [SpeechMeter.RATE] times a second. */
class Talk(val fromMs: Long, private val curve: FloatArray) {
    /** Sums from the beginning on: what was heard between two moments is one minus the other. */
    internal val sums: DoubleArray

    /** How much more is said after each moment than just before it. That is what the beginning of a line looks like. */
    internal val rise: DoubleArray

    /** Talk that is there by itself: subtitles that belong to the film say when somebody speaks as well as its sound does. */
    constructor(lines: List<LongRange>, untilMs: Long) : this(0, FloatArray((untilMs * SpeechMeter.RATE / 1000).toInt() + 1).also { curve ->
        for (l in lines) for (i in at(l.first)..at(l.last).coerceAtMost(curve.size - 1)) if (i >= 0) curve[i] = 1f
    })

    init {
        // The lines are compared with what stands out here, so a loud scene weighs no more than a quiet one.
        val even = SpeechMeter.even(SpeechMeter.even(curve))
        val spread = SpeechMeter.spread(even)
        sums = DoubleArray(even.size + 1)
        for (i in even.indices) sums[i + 1] = sums[i] + even[i] / spread
        fun mean(from: Int, to: Int) = (sums[to.coerceIn(0, even.size)] - sums[from.coerceIn(0, even.size)]) / (to - from)
        rise = DoubleArray(even.size) { mean(it, it + AFTER) - mean(it - BEFORE, it - SOON) }
        val usual = rise.average()
        for (i in rise.indices) rise[i] -= usual
    }

    val lengthMs: Long get() = curve.size * 1000L / SpeechMeter.RATE

    /** How long after [ms] of the film somebody begins to speak, or before it when negative; null when nobody does within [rangeMs]. */
    internal fun begin(ms: Double, rangeMs: Int): Int? {
        val near = ((ms - fromMs) * SpeechMeter.RATE / 1000).roundToInt()
        val range = rangeMs * SpeechMeter.RATE / 1000
        fun begins(i: Int) = i in QUIET until curve.size && curve[i] >= 0.5f && (1..QUIET).all { curve[i - it] < 0.5f }
        for (d in 0..range) {
            if (begins(near + d)) return d * 1000 / SpeechMeter.RATE
            if (begins(near - d)) return -d * 1000 / SpeechMeter.RATE
        }
        return null
    }

    private companion object {
        fun at(ms: Long) = (ms * SpeechMeter.RATE / 1000).toInt()
        const val AFTER = 40
        const val BEFORE = 22
        const val SOON = 3

        /** How long nobody spoke before somebody begins. */
        const val QUIET = 7
    }
}

/**
 * The timing that makes subtitles appear when somebody speaks: [offsetMs] later, with their times multiplied by [stretch].
 * [sure] says how far that stands out from every other timing, [clear] how far from the second best, [ahead] how far from the best at another speed.
 */
data class Timing(val offsetMs: Long, val stretch: Double = 1.0, val sure: Double = 0.0, val clear: Double = 0.0, val ahead: Double = 9.0) {
    /** Never so with the subtitles of another film. The limits come from trials on whole films, `docs/DECISIONS.md` has them. */
    val certain: Boolean get() = sure >= 5.4 && clear >= 1.6 && ahead >= 1.1

    /** So little that nobody sees it. Subtitles that fit are left as they are. */
    val none: Boolean get() = stretch == 1.0 && abs(offsetMs) < 250

    companion object {
        /** The timing under which the [lines] agree best with the [talk]. Null when there is nothing to compare. */
        fun of(lines: List<LongRange>, talk: List<Talk>): Timing? = TimingSearch(lines).also { talk.forEach(it::add) }.best()

        /**
         * Listens to a film of [durationMs] until the timing of its [lines] is certain: to two parts far from each other, then to more
         * of them, up to eight. [hear] gives what is said in a part, from a moment on and for so long; [heard] is told how far it is.
         */
        suspend fun by(lines: List<LongRange>, durationMs: Long, heard: (Float) -> Unit = {}, hear: suspend (Long, Long) -> Talk): Timing? {
            val parts = parts(lines, durationMs)
            val search = TimingSearch(lines)
            for ((i, from) in parts.withIndex()) {
                heard(i / parts.size.toFloat())
                search.add(hear(from, PART_MS))
                currentCoroutineContext().ensureActive()
                if (i % 2 == 1 || i == parts.lastIndex) search.best()?.takeIf { it.certain }?.let { return it }
            }
            return null
        }

        /** Where to listen: the two minutes with the most to read in each eighth of the film, the outer ones first, for they tell its speed. */
        internal fun parts(lines: List<LongRange>, durationMs: Long): List<Long> {
            val count = (durationMs / PART_MS).toInt().coerceIn(1, 8)
            val begins = lines.filterIndexed { i, l -> i == 0 || l.first - lines[i - 1].last > 300 }.map { it.first }
            val places = List(count) { i ->
                val from = durationMs * i / count
                val last = (durationMs * (i + 1) / count - PART_MS).coerceAtLeast(from)
                (from..last step 15_000).maxByOrNull { at -> begins.count { it in at..at + PART_MS } } ?: from
            }
            return ORDER.mapNotNull { places.getOrNull(it) }
        }

        const val PART_MS = 120_000L
        private val ORDER = listOf(1, 6, 3, 4, 0, 7, 2, 5)
    }
}

/** Compares [lines] with one part of a film after the other, for every timing up to [rangeMs] away from [aroundMs]. */
class TimingSearch(private val lines: List<LongRange>, aroundMs: Long = 0, rangeMs: Long = 120_000, speeds: Boolean = true) {
    private val first = aroundMs - rangeMs
    private val steps = (2 * rangeMs / STEP_MS).toInt() + 1
    private val stretches = if (speeds) SPEEDS else doubleArrayOf(1.0)
    private val sums = Array(stretches.size) { DoubleArray(steps) }
    private val talks = mutableListOf<Talk>()

    fun add(talk: Talk) {
        talks += talk
        for ((i, stretch) in stretches.withIndex()) for (l in lines) add(talk, l.first * stretch + first - talk.fromMs, l.last * stretch + first - talk.fromMs, sums[i])
    }

    /** Adds to [sums] how well one line fits, from [from] to [to] of a part of the film and every step later. */
    private fun add(t: Talk, from: Double, to: Double, sums: DoubleArray) {
        if (to + steps * STEP_MS < 0 || from > t.lengthMs) return
        val a = (from / STEP_MS).roundToInt()
        val b = (to / STEP_MS).roundToInt()
        val end = t.sums.size - 1
        for (k in 0 until steps) sums[k] += t.sums[(b + k).coerceIn(0, end)] - t.sums[(a + k).coerceIn(0, end)]
        for (k in (-a).coerceAtLeast(0) until (end - a).coerceAtMost(steps)) sums[k] += BEGIN * t.rise[a + k]
    }

    fun best(): Timing? {
        val span = (talks.maxOfOrNull { it.fromMs + it.lengthMs } ?: return null) - talks.minOf { it.fromMs }
        // Where another speed moves nothing by a second, it cannot be told from the usual one.
        fun apart(a: Double, b: Double) = abs(a - b) * span >= 1000
        val found = stretches.withIndex().filter { it.value == 1.0 || apart(it.value, 1.0) }.mapNotNull { (i, stretch) -> best(sums[i], stretch) }
        // The usual speed wins unless another one fits clearly better.
        val best = found.maxByOrNull { it.second * if (it.first.stretch == 1.0) 1.15 else 1.0 } ?: return null
        val rival = found.filter { apart(it.first.stretch, best.first.stretch) }.maxOfOrNull { it.second }
        return fine(fine(best.first.copy(ahead = if (rival == null) 9.0 else best.second / rival)))
    }

    /** The best timing at one speed, and how far it is above the usual one. */
    private fun best(fits: DoubleArray, stretch: Double): Pair<Timing, Double>? {
        val k = fits.indices.maxByOrNull { fits[it] } ?: return null
        val others = fits.filterIndexed { at, _ -> abs(at - k) > SpeechMeter.RATE }.ifEmpty { return null }
        val usual = others.average()
        val spread = sqrt(others.sumOf { (it - usual) * (it - usual) } / others.size)
        val above = fits[k] - usual
        return if (spread == 0.0 || above <= 0) null else Timing(first + k * STEP_MS, stretch, above / spread, above / (others.max() - usual)) to above
    }

    /**
     * The last tenths of a second. A line that follows a silence begins when somebody begins to speak, or a little before, so what counts
     * is not the middle of what was measured but a third from below. The detector takes [LATE_MS] to notice a voice.
     */
    private fun fine(t: Timing): Timing {
        val alone = lines.filterIndexed { i, l -> i == 0 || l.first - lines[i - 1].last > 300 }
        val off = talks.flatMap { talk -> alone.mapNotNull { talk.begin(it.first * t.stretch + t.offsetMs, 800) } }.sorted()
        return if (off.size < 4) t else t.copy(offsetMs = t.offsetMs + off[off.size / 3] - LATE_MS)
    }

    private companion object {
        const val STEP_MS = 1000L / SpeechMeter.RATE
        const val LATE_MS = 40

        /** What the beginning of a line counts for, against its whole length. */
        const val BEGIN = 60

        /** The speeds films are shown at. Subtitles made for one of them drift away from a file in another. */
        val SPEEDS = doubleArrayOf(1.0, 25 / 23.976, 23.976 / 25, 25.0 / 24, 24.0 / 25, 24 / 23.976, 23.976 / 24)
    }
}
