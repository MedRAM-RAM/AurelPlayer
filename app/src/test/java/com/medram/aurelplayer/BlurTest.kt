package com.medram.aurelplayer

import com.medram.aurelplayer.ui.looks.Blur
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlurTest {
    private fun light(c: Int) = 0.299f * (c shr 16 and 0xFF) + 0.587f * (c shr 8 and 0xFF) + 0.114f * (c and 0xFF)

    @Test fun aWhitePictureIsDarkEnoughForWhiteWords() {
        val out = Blur.soften(IntArray(48 * 27) { -1 }, 48, 27)
        assertTrue(out.all { light(it) <= Blur.LIGHT + 1 })
        assertTrue("every point covers what is below it", out.all { it ushr 24 == 0xFF })
    }

    @Test fun aDarkPictureKeepsItsColour() {
        val red = 0xFF400000.toInt()
        val out = Blur.soften(IntArray(100) { red }, 10, 10)
        assertEquals((0x40 * 0.7f).roundToInt(), out[55] shr 16 and 0xFF)
        assertEquals(0, out[55] and 0xFFFF)
    }

    @Test fun anEdgeBecomesASlope() {
        val out = Blur.soften(IntArray(48 * 10) { if (it % 48 < 24) 0xFF000000.toInt() else -1 }, 48, 10)
        val row = (0 until 48).map { light(out[5 * 48 + it]) }
        assertTrue("one side stays darker", row.first() < 5 && row.last() > 60)
        assertTrue("a hard step is left", row.zipWithNext().all { (a, b) -> b - a in -1f..12f })
    }
}
