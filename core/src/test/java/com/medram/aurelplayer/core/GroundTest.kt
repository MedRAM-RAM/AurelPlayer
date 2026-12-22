package com.medram.aurelplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The summaries are those of the open films' stills, as a server would store them. */
class GroundTest {
    private fun channels(argb: Int) = Triple(argb shr 16 and 255, argb shr 8 and 255, argb and 255)

    @Test fun aFireRedStillGivesARedGround() {
        val (r, g, b) = channels(Ground.of("WwFWOJ\$\$\$\$NInQV]}XxYxYNInjaM-9fis-WDf8jIX5R+oJf8W;oL")!!)
        assertTrue("$r $g $b", r > 2 * g && g > b)
    }

    @Test fun aNightBlueStillGivesABlueGround() {
        val (r, g, b) = channels(Ground.of("W95YmXDgMc%Na_Rk%iMwjYo#WAWBISt8tRRjV@t8axogV@o#V@of")!!)
        assertTrue("$r $g $b", b > g && g > r)
    }

    @Test fun aPictureWithoutColourStaysNeutral() {
        // One component: a flat grey.
        val (r, g, b) = channels(Ground.of("00Eyb[")!!)
        assertTrue("$r $g $b", maxOf(r, g, b) - minOf(r, g, b) <= 3)
    }

    @Test fun whiteTextReadsOnEveryGround() {
        listOf("WIBxTT0}E2-pbHRP5k\$*t7aKR*X8R*oKs:NaoJs:ahkBjsWBkCoe", "WI9@YKOZNI~AI9IpW-xtxWV@WAs+NGoet6NIoft6k9a_WVj?oJWB", "WF7B\$jI79D-Dt8OaNDsFt8NZV[t1D}s;%4SuadaKtAR%e+sqX9aP").forEach { hash ->
            val ground = Ground.of(hash)
            assertNotNull(hash, ground)
            val (r, g, b) = channels(ground!!)
            fun linear(v: Int) = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
            val contrast = 1.05 / (0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b) + 0.05)
            assertTrue("$contrast", contrast > 11.5)
        }
    }

    @Test fun aNarrowSliceShowsWhatStandsOut() {
        // The rabbit stands right of the middle, the evening sun far to the left.
        assertTrue(Ground.slice("WI9@YKOZNI~AI9IpW-xtxWV@WAs+NGoet6NIoft6k9a_WVj?oJWB") in 0.2f..0.7f)
        assertTrue(Ground.slice("WwFWOJ\$\$\$\$NInQV]}XxYxYNInjaM-9fis-WDf8jIX5R+oJf8W;oL") in -0.9f..-0.3f)
        assertEquals(0f, Ground.slice(null))
        assertEquals(0f, Ground.slice("abc"))
    }

    @Test fun whatIsNotASummaryGivesNothing() {
        listOf(null, "", "abc", "W35E%7WA9Dx^-:IT", "\u0000\u0000\u0000\u0000\u0000\u0000").forEach { assertNull(it, Ground.of(it)) }
        assertEquals(Ground.of("00Eyb["), Ground.of("00Eyb["))
    }
}
