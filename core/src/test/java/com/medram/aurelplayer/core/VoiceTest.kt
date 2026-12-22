package com.medram.aurelplayer.core

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTest {
    /** Twelve syllables between the first second and the fourth, then a chord from the fifth to the seventh. */
    private fun sound(): ShortArray {
        val rate = Sound.RATE
        val x = DoubleArray(rate * 8)
        for ((k, syllable) in MadeUpSound.syllables.withIndex()) syllable.forEachIndexed { i, v -> x[((1 + k * 0.25) * rate).toInt() + i] += v }
        for (pitch in listOf(262, 330, 392, 523)) for (i in 0 until 2 * rate) x[5 * rate + i] += 0.08 * sin(2 * PI * pitch * i / rate)
        return ShortArray(x.size) { Math.rint(x[it] * 32767).toInt().toShort() }
    }

    @Test
    fun answersAsTheOriginalNetworkDoes() {
        // Every eighth answer of Silero's own network to this sound, from the fourth on.
        val original = floatArrayOf(
            0.115f, 0.27f, 0.2f, 0.155f, 0.952f, 0.962f, 0.866f, 0.979f, 0.603f, 0.933f, 0.718f, 0.812f, 0.43f, 0.832f, 0.492f, 0.509f,
            0.027f, 0.019f, 0.017f, 0.014f, 0.012f, 0.019f, 0.015f, 0.012f, 0.007f, 0.009f, 0.005f, 0.001f, 0.002f, 0.002f, 0.001f,
        )
        val samples = sound().let { s -> FloatArray(s.size) { s[it] / 32768f } }
        val voice = Voice()
        val said = List(samples.size / Voice.PIECE) { voice.of(samples, it * Voice.PIECE) }
        for ((i, wanted) in original.withIndex()) assertEquals("piece ${3 + 8 * i}", wanted, said[3 + 8 * i], 0.01f)
    }

    @Test
    fun aVoiceIsHeardWhereItIsWhateverSizeTheSoundComesIn() {
        fun curve(piece: Int): FloatArray {
            val all = sound()
            val meter = SpeechMeter()
            for (from in all.indices step piece) all.copyOfRange(from, minOf(from + piece, all.size)).let { meter.add(it, it.size) }
            return meter.curve()
        }
        val curve = curve(1_000)
        assertEquals(8f * SpeechMeter.RATE, curve.size.toFloat(), 2f)
        fun usual(from: Double, to: Double) = curve.slice((from * SpeechMeter.RATE).toInt() until (to * SpeechMeter.RATE).toInt()).average()
        assertTrue(usual(1.1, 3.9) > 0.6)
        assertTrue(usual(5.0, 7.0) < 0.05)
        assertEquals(curve.toList(), curve(8_192).toList())
        assertEquals(0, SpeechMeter().curve().size)
    }
}
