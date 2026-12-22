package com.medram.aurelplayer.core

import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimingTest {
    private val length = 100 * 60_000L

    private fun lines(film: Int) = MadeUpSound.lines(film, length)

    /** What is heard of these lines: never quite certain, with some talk that has no line and lines nobody hears. */
    private fun hear(lines: List<LongRange>, fromMs: Long, lengthMs: Long): Talk {
        val r = Random(fromMs)
        val curve = FloatArray((lengthMs * SpeechMeter.RATE / 1000).toInt()) { r.nextFloat() * 0.2f }
        for ((i, l) in lines.withIndex()) {
            if (i % 11 == 3) continue
            val late = if (i % 13 == 5) 9_000 else 0
            for (t in l.first + late..l.last + late step 1000L / SpeechMeter.RATE) {
                val k = ((t - fromMs) * SpeechMeter.RATE / 1000).toInt()
                if (t >= fromMs && k in curve.indices) curve[k] = 0.7f + r.nextFloat() * 0.3f
            }
        }
        return Talk(fromMs, curve)
    }

    private fun List<LongRange>.moved(ms: Long, stretch: Double = 1.0) = map { (it.first * stretch).toLong() + ms..(it.last * stretch).toLong() + ms }

    private var asked = 0

    private fun find(subtitles: List<LongRange>, film: Int = 1): Timing? = runBlocking {
        asked = 0
        Timing.by(subtitles, length) { from, much -> asked++; hear(lines(film), from, much) }
    }

    private fun assertBrings(subtitles: List<LongRange>, film: List<LongRange>, t: Timing?) {
        assertNotNull(t)
        val off = subtitles.zip(film).maxOf { (s, f) -> abs(s.first * t!!.stretch + t.offsetMs - f.first) }
        assertTrue("$t is $off ms off", off < 130)
    }

    @Test
    fun subtitlesThatAreLateOrEarlyAreBroughtInTime() {
        for (ms in listOf(-48_000L, -2_300L, 700L, 31_500L)) {
            val s = lines(1).moved(ms)
            assertBrings(s, lines(1), find(s))
            assertEquals("Two parts are enough where it is clear", 2, asked)
        }
    }

    @Test
    fun subtitlesOfAnotherFilmSpeedAreStretched() {
        for (stretch in listOf(25 / 23.976, 23.976 / 25, 25 / 24.0)) {
            val s = lines(1).moved(1_200, stretch)
            val t = find(s)
            assertBrings(s, lines(1), t)
            assertEquals(1 / stretch, t!!.stretch, 1e-6)
        }
    }

    @Test
    fun subtitlesThatFitAreLeftAlone() {
        val t = find(lines(1))
        assertTrue("$t", t!!.none)
        assertTrue(Timing(240).none)
        assertFalse(Timing(-260).none)
        assertFalse(Timing(0, 25.0 / 24).none)
    }

    @Test
    fun subtitlesOfAnotherFilmAreNeverTaken() {
        for (film in 2..9) assertNull("film $film", find(lines(film)))
        assertEquals("It listened everywhere before giving up", 8, asked)
    }

    @Test
    fun nothingToReadOrToHearSaysNothing() {
        assertNull(find(emptyList()))
        assertNull(runBlocking { Timing.by(lines(1), length) { from, much -> Talk(from, FloatArray((much * SpeechMeter.RATE / 1000).toInt())) } })
        assertNull(runBlocking { Timing.by(lines(1), length) { from, _ -> Talk(from, FloatArray(0)) } })
    }

    @Test
    fun otherSubtitlesOfTheFilmTellTheTimeAsWell() {
        // Another language breaks its lines at other places.
        val own = lines(1).filterIndexed { i, _ -> i % 7 != 2 }.map { it.first + 90..it.last - 200 }
        val s = lines(1).moved(-5_400)
        val t = Timing.of(s, listOf(Talk(own, length)))
        assertTrue("$t", t!!.certain)
        assertEquals(5_400.0, t.offsetMs.toDouble(), 150.0)
        assertFalse(Timing.of(lines(3), listOf(Talk(own, length)))?.certain == true)
    }

    @Test
    fun itListensWhereMostIsSaidAndFarApart() {
        val parts = Timing.parts(lines(1), length)
        assertEquals(8, parts.size)
        assertEquals("The whole film is covered", (0 until 8).toList(), parts.map { (it * 8 / length).toInt() }.sorted())
        assertTrue("The first two are far from each other", abs(parts[0] - parts[1]) > length / 2)
        assertTrue(parts.all { it >= 0 && it + Timing.PART_MS <= length })
        // The only lines of an eighth are the ones to listen to.
        val few = listOf(700_000L..702_000L, 705_000L..707_000L)
        assertTrue(Timing.parts(few, length).any { from -> few.all { it.first in from..from + Timing.PART_MS } })
        // A short film is heard whole.
        assertEquals(listOf(0L), Timing.parts(few, 100_000))
        assertEquals(listOf(0L), Timing.parts(few, 0))
    }

    @Test
    fun howFarItIsIsTold() {
        val told = mutableListOf<Float>()
        runBlocking { Timing.by(lines(2), length, told::add) { from, much -> hear(lines(1), from, much) } }
        assertEquals(List(8) { it / 8f }, told)
    }
}
