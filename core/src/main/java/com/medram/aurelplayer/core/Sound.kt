package com.medram.aurelplayer.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** The sound of a title as the player listens to it without playing it: one channel, as fine as a telephone. */
object Sound {
    const val RATE = 8_000

    internal fun ms(frames: Int, hop: Int): Long = frames * hop * 1000L / RATE
}

/** How strong each pitch is in a piece of sound of [size] samples, a power of two. */
internal class Spectrum(val size: Int) {
    private val half = size / 2
    private val window = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / size)).toFloat() }
    private val re = FloatArray(half)
    private val im = FloatArray(half)
    private val cosines = FloatArray(half) { cos(2 * PI * it / size).toFloat() }
    private val sines = FloatArray(half) { sin(2 * PI * it / size).toFloat() }
    private val swaps = IntArray(half).also { r -> for (i in 1 until half) r[i] = r[i shr 1] shr 1 or if (i and 1 == 1) half shr 1 else 0 }

    /** Writes the strength of the pitches 0 until [size] / 2 to [out], and of the last one where there is room for it. Two samples go into one complex number, which halves the work. */
    fun of(samples: FloatArray, from: Int, out: FloatArray) {
        for (i in 0 until half) {
            val to = swaps[i]
            re[to] = samples[from + 2 * i] * window[2 * i]
            im[to] = samples[from + 2 * i + 1] * window[2 * i + 1]
        }
        var span = 1
        while (span < half) {
            val step = size / (2 * span)
            var at = 0
            while (at < half) {
                for (k in 0 until span) {
                    val c = cosines[k * step]
                    val s = sines[k * step]
                    val a = at + k
                    val b = a + span
                    val x = re[b] * c + im[b] * s
                    val y = im[b] * c - re[b] * s
                    re[b] = re[a] - x
                    im[b] = im[a] - y
                    re[a] += x
                    im[a] += y
                }
                at += 2 * span
            }
            span *= 2
        }
        for (k in 0 until half) {
            val m = (half - k) and (half - 1)
            val er = (re[k] + re[m]) / 2
            val ei = (im[k] - im[m]) / 2
            val or = (im[k] + im[m]) / 2
            val oi = (re[m] - re[k]) / 2
            val x = er + or * cosines[k] + oi * sines[k]
            val y = ei + oi * cosines[k] - or * sines[k]
            out[k] = x * x + y * y
        }
        if (out.size > half) out[half] = (re[0] - im[0]) * (re[0] - im[0])
    }
}

/** Cuts a stream of samples into overlapping pieces of [size], one every [hop], and hands each to [piece]. */
internal class Pieces(private val size: Int, private val hop: Int, private val piece: (FloatArray, Int) -> Unit) {
    private val kept = FloatArray(size * 4)
    private var length = 0

    fun add(samples: ShortArray, count: Int) {
        var from = 0
        while (from < count) {
            val part = minOf(count - from, kept.size - length)
            for (i in 0 until part) kept[length + i] = samples[from + i] / 32768f
            length += part
            from += part
            var at = 0
            while (at + size <= length) {
                piece(kept, at)
                at += hop
            }
            kept.copyInto(kept, 0, at, length)
            length -= at
        }
    }
}

/**
 * What a sound is recognised by: a number for every eighth of a second whose bits say whether a pitch grew stronger against the
 * one above it. They stay the same when the sound is louder, weaker or saved in another format.
 */
class SoundPrint {
    private val spectrum = Spectrum(SIZE)
    private val power = FloatArray(SIZE / 2)
    private val edges = IntArray(BANDS + 1) { (LOW * (HIGH / LOW).pow(it / BANDS.toDouble()) * SIZE / Sound.RATE).roundToInt() }
    private val last = Array(3) { FloatArray(BANDS) }
    private var count = 0
    private var words = IntArray(1024)
    private var length = 0
    private val pieces = Pieces(SIZE, HOP, ::piece)

    fun add(samples: ShortArray, count: Int) = pieces.add(samples, count)

    /** One number for each piece; 0 where nothing was to be heard. */
    fun words(): IntArray = words.copyOf(length)

    private fun piece(samples: FloatArray, from: Int) {
        spectrum.of(samples, from, power)
        val now = last[count % 3]
        var sum = 0f
        for (b in 0 until BANDS) {
            var e = 0f
            for (k in edges[b] until edges[b + 1].coerceAtLeast(edges[b] + 1)) e += power[k]
            sum += e
            now[b] = ln(e + 1e-9f)
        }
        val before = last[(count + 1) % 3]
        count++
        if (count < 3) return
        var word = 0
        for (b in 0 until BANDS - 1) if (now[b] - now[b + 1] > before[b] - before[b + 1]) word = word or (1 shl b)
        if (length == words.size) words = words.copyOf(length * 2)
        words[length++] = if (sum < SILENCE) 0 else if (word == 0) 1 else word
    }

    companion object {
        internal const val SIZE = 2_048
        internal const val HOP = 1_024
        private const val BANDS = 33
        private const val LOW = 300.0
        private const val HIGH = 3_000.0
        private const val SILENCE = 0.02f
    }
}

/** A stretch of sound two episodes have in common, where it is in the [first] and in the [second], in milliseconds. */
data class Refrain(val first: LongRange, val second: LongRange) {
    companion object {
        /** How long a title sequence is at least, and at most. */
        private val LENGTH = 15_000L..150_000L

        private const val HOP = SoundPrint.HOP
        /** So many numbers in a row, three seconds, are looked at together. */
        private const val WINDOW = 24
        /** Two sounds that have nothing in common differ in half of the bits, and by chance never in less than 39 of a hundred for so long. */
        private const val ALIKE = (0.365 * 32 * WINDOW).toInt()
        /** A voice over the music may drown it for so long. */
        private const val GAP = 28
        private const val NOTHING = 16

        /** The longest stretch the two have in common, null when there is none that could be a title sequence. */
        fun of(a: IntArray, b: IntArray): Refrain? {
            var best = 0
            var at = 0
            var shift = 0
            for (s in WINDOW - a.size..b.size - WINDOW) runs(a, b, s, 0) { from, to, weight -> if (weight > best) { best = weight; at = (from + to) / 2; shift = s } }
            if (best == 0) return null
            // Copies of one recording run at slightly different speeds: the neighbouring shifts belong to it.
            var found: IntRange? = null
            runs(a, b, shift, 1) { from, to, _ -> if (at in from..to) found = from..to }
            val run = found ?: return null
            val from = edge(a, b, shift, run.first, forward = true)
            val to = edge(a, b, shift, run.last, forward = false)
            val first = Sound.ms(from, HOP)..Sound.ms(to + 1, HOP)
            if (first.last - first.first !in LENGTH) return null
            val moved = Sound.ms(shift, HOP)
            return Refrain(first, (first.first + moved).coerceAtLeast(0)..first.last + moved)
        }

        private fun differ(a: IntArray, b: IntArray, i: Int, j: Int): Int =
            if (i < 0 || j < 0 || i >= a.size || j >= b.size || a[i] == 0 || b[j] == 0) NOTHING else Integer.bitCount(a[i] xor b[j])

        /** Reports each stretch where [a] is like [b] moved by [shift], or by up to [slack] more or less, with how much they are alike. */
        private inline fun runs(a: IntArray, b: IntArray, shift: Int, slack: Int, found: (Int, Int, Int) -> Unit) {
            val from = maxOf(0, -shift)
            val to = minOf(a.size, b.size - shift)
            if (to - from < WINDOW) return
            val sums = IntArray(2 * slack + 1)
            for (k in sums.indices) for (i in from until from + WINDOW) sums[k] += differ(a, b, i, i + shift + k - slack)
            var start = -1
            var end = 0
            var weight = 0
            var i = from
            while (true) {
                var least = sums[0]
                for (k in 1 until sums.size) if (sums[k] < least) least = sums[k]
                if (least < ALIKE) {
                    if (start < 0) { start = i; weight = 0 }
                    end = i + WINDOW - 1
                    weight += ALIKE - least
                } else if (start >= 0 && i - (end - WINDOW + 1) > GAP) {
                    found(start, end, weight)
                    start = -1
                }
                if (i + WINDOW >= to) break
                for (k in sums.indices) {
                    val s = shift + k - slack
                    sums[k] += differ(a, b, i + WINDOW, i + WINDOW + s) - differ(a, b, i, i + s)
                }
                i++
            }
            if (start >= 0) found(start, end, weight)
        }

        /** Where exactly the two begin to be alike, or cease to be: the place that parts the numbers best into alike and not. */
        private fun edge(a: IntArray, b: IntArray, shift: Int, near: Int, forward: Boolean): Int {
            val way = if (forward) 1 else -1
            val s = (shift - 1..shift + 1).minByOrNull { t -> (0 until 2 * WINDOW).sumOf { differ(a, b, near + way * it, near + way * it + t) } } ?: shift
            var best = near
            var most = 0
            var sum = 0
            // From well inside the common part outwards: alike counts for it, unlike against it.
            for (k in 2 * WINDOW downTo -2 * WINDOW) {
                val i = near + way * k
                if (i !in a.indices) break
                sum += BETWEEN - differ(a, b, i, i + s)
                if (sum > most) { most = sum; best = i }
            }
            return best
        }

        /** Halfway between the bits that differ in the same sound and in two others. */
        private const val BETWEEN = 12
    }
}
