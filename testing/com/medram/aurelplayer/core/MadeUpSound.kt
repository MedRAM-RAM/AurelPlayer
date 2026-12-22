package com.medram.aurelplayer.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Sound worked out for tests: 8000 samples a second, as the player listens to it. */
internal object MadeUpSound {
    const val RATE = 8_000

    private val open = listOf(Triple(700.0, 90.0, 1.0), Triple(1200.0, 110.0, 0.5), Triple(2500.0, 160.0, 0.25))
    private val closed = listOf(Triple(300.0, 70.0, 1.0), Triple(2200.0, 140.0, 0.45), Triple(3000.0, 180.0, 0.25))

    /** Twelve syllables of a fifth of a second, each a little deeper than the one before. */
    val syllables: List<DoubleArray> by lazy {
        List(12) { k ->
            val out = DoubleArray((0.19 * RATE).toInt())
            val pitch = 130.0 - 2 * k
            for (h in 1 until (3600 / pitch).toInt()) {
                val strength = (if (k % 2 == 0) open else closed).sumOf { (at, width, much) -> much / (1 + ((h * pitch - at) / width).pow(2)) }
                for (i in out.indices) out[i] += 0.09 * sin(PI * i / out.size).pow(0.6) * strength * sin(2 * PI * h * pitch * i / RATE)
            }
            out
        }
    }

    /** Somebody speaks during these [lines] and nobody does otherwise. */
    fun talk(lines: List<LongRange>, fromMs: Long, lengthMs: Long): ShortArray {
        val out = ShortArray((lengthMs * RATE / 1000).toInt())
        for (l in lines) {
            var at = l.first
            var k = 0
            while (at + 190 <= l.last) {
                val from = ((at - fromMs) * RATE / 1000).toInt()
                syllables[k++ % 12].forEachIndexed { i, v -> if (from + i in out.indices) out[from + i] = (v * 32767).toInt().toShort() }
                at += 250
            }
        }
        return out
    }

    /** Notes that change five times a second, the same ones for the same [seed]. */
    fun music(seed: Int, ms: Long): ShortArray {
        val r = Random(seed)
        val each = RATE / 5
        val out = ShortArray((ms * RATE / 1000).toInt())
        for (from in out.indices step each) {
            val notes = List(4) { 300 + r.nextInt(2_600) }
            for (i in from until minOf(from + each, out.size)) out[i] = notes.sumOf { 4_000 * sin(2 * PI * it * i / RATE) }.toInt().toShort()
        }
        return out
    }

    fun bytes(samples: ShortArray, from: Int = 0): ByteArray =
        ByteBuffer.allocate((samples.size - from) * 2).order(ByteOrder.LITTLE_ENDIAN).also { b -> for (i in from until samples.size) b.putShort(samples[i]) }.array()

    /** Lines of a made-up film of [lengthMs]: talk with short and long silences in between. */
    fun lines(film: Int, lengthMs: Long): List<LongRange> {
        val r = Random(film)
        val out = ArrayList<LongRange>()
        var at = 20_000L
        while (at < lengthMs - 60_000) {
            val end = at + r.nextLong(900, 4_200)
            out += at..end
            at = end + if (r.nextInt(5) == 0) r.nextLong(6_000, 25_000) else r.nextLong(80, 2_500)
        }
        return out
    }
}
