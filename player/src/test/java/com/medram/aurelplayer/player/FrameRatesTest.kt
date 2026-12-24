package com.medram.aurelplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameRatesTest {
    private fun mode(id: Int, rate: Float, wide: Int = 3840) = FrameRates.Mode(id, wide, wide * 9 / 16, rate)
    private val all = listOf(mode(1, 60f), mode(2, 59.94f), mode(3, 50f), mode(4, 24f), mode(5, 23.976f), mode(6, 25f), mode(7, 24f, 1920))

    @Test fun aFilmGetsItsOwnRate() {
        assertEquals(5, FrameRates.best(all, 1, 23.976025f))
        assertEquals(4, FrameRates.best(all, 1, 24f))
        assertEquals(3, FrameRates.best(all, 1, 25f))
        assertEquals(2, FrameRates.best(all, 1, 29.97003f))
    }

    @Test fun whatFitsAlreadyStays() {
        assertEquals(1, FrameRates.best(all, 1, 30f))
        assertEquals(6, FrameRates.best(all, 6, 25f))
    }

    @Test fun theNearestWillDoAndTheSizeStays() {
        assertEquals(4, FrameRates.best(all.filter { it.id != 5 }, 1, 23.976f))
        assertNull(FrameRates.best(listOf(mode(1, 60f), mode(7, 24f, 1920)), 1, 24f))
        assertNull(FrameRates.best(all, 1, 0f))
    }
}
