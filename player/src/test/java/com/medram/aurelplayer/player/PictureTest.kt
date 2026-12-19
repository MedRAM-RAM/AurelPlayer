package com.medram.aurelplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureTest {
    @Test fun ratioCropOfLetterboxedFile() {
        val c = Crop.forRatio(2.39f, 1920, 1080)
        assertEquals(0f, c.left, 0.001f)
        assertEquals((1 - (16f / 9) / 2.39f) / 2, c.top, 0.001f)
        assertEquals(c.top, c.bottom, 0f)
    }

    @Test fun sameRatioMeansNoCrop() = assertTrue(Crop.forRatio(16f / 9, 1920, 1080).isNone)

    @Test fun pillarboxedContentCutsSides() {
        val c = Crop.forRatio(4f / 3, 1920, 1080)
        assertTrue(c.left > 0.1f && c.top == 0f)
    }

    @Test fun layoutFillsTheBox() {
        val c = Crop(top = 0.125f, bottom = 0.125f)
        val l = c.layout(1920, 1080, 2560f, 1080f) // a wide phone screen
        assertEquals(1080f / (1080f * 0.75f), l[0], 0.001f)
        assertEquals(0f, l[1], 0.5f)
        assertEquals(0f, l[2], 0.5f)
    }

    @Test fun asymmetricCropShiftsTowardTheKeptPart() {
        val l = Crop(top = 0.2f).layout(1000, 1000, 1000f, 1000f)
        assertTrue(l[2] < 0) // kept part is lower, so the picture moves up
    }

    @Test fun rectIsEvenAndInside() {
        val r = Crop(0.1f, 0.1f, 0.1f, 0.1f).rect(1921, 1081)
        assertTrue(r[0] % 2 == 0 && r[1] % 2 == 0 && r[2] % 2 == 0 && r[3] % 2 == 0)
        assertTrue(r[0] + r[2] <= 1921 && r[1] + r[3] <= 1081)
    }

    private fun frame(w: Int, h: Int, barTop: Int, barBottom: Int): IntArray =
        IntArray(w * h) { i -> val y = i / w; if (y < barTop || y >= h - barBottom) 0 else 120 }

    @Test fun detectsBarsInOneFrame() {
        val c = BarDetector.frame(frame(160, 90, 12, 12), 160, 90)!!
        assertEquals(12f / 90, c.top, 0.02f)
        assertEquals(12f / 90, c.bottom, 0.02f)
        assertEquals(0f, c.left, 0.01f)
    }

    @Test fun blackFrameGivesNothing() = assertNull(BarDetector.frame(IntArray(160 * 90), 160, 90))

    @Test fun combineKeepsTheSmallestCut() {
        val frames = listOf(Crop(top = 0.13f, bottom = 0.13f), Crop(top = 0.2f, bottom = 0.2f), Crop(top = 0.12f, bottom = 0.14f))
        val c = BarDetector.combine(frames)!!
        assertEquals(0.116f, c.top, 0.002f)
        assertEquals(0.126f, c.bottom, 0.002f)
    }

    @Test fun tooFewFramesOrTinyBarsGiveNothing() {
        assertNull(BarDetector.combine(listOf(Crop(top = 0.1f))))
        assertNull(BarDetector.combine(List(5) { Crop(top = 0.004f) }))
    }

    @Test fun equalizerInterpolatesAndClamps() {
        val g = listOf(6, 0, 0, 0, -6)
        assertEquals(6.0, Eq.levelAt(20.0, g), 0.001)
        assertEquals(-6.0, Eq.levelAt(20000.0, g), 0.001)
        assertEquals(0.0, Eq.levelAt(910.0, g), 0.001)
        assertTrue(Eq.levelAt(100.0, g) in 0.0..6.0)
    }

    @Test fun equalizerParseAndFilter() {
        assertEquals(listOf(1, 2, 3, 4, -5), Eq.parse("1,2,3,4,-5"))
        assertNull(Eq.parse("1,2"))
        assertEquals(12, Eq.parse("99,0,0,0,0")!![0])
        assertEquals("", Eq.mpvFilter(listOf(0, 0, 0, 0, 0)))
        assertNotNull(Regex("^lavfi=\\[equalizer=f=60:t=o:w=2:g=3\\]$").matchEntire(Eq.mpvFilter(listOf(3, 0, 0, 0, 0))))
    }
}
