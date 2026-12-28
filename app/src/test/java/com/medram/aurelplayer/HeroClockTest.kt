package com.medram.aurelplayer

import com.medram.aurelplayer.ui.screens.canAdvance
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroClockTest {
    @Test fun onlyAnIdleVisibleHeroAdvancesWithMotionEnabled() {
        assertTrue(canAdvance(true, true, false, false, 1f))
        assertFalse(canAdvance(false, true, false, false, 1f))
        assertFalse(canAdvance(true, false, false, false, 1f))
        assertFalse(canAdvance(true, true, true, false, 1f))
        assertFalse(canAdvance(true, true, false, true, 1f))
        assertFalse(canAdvance(true, true, false, false, 0f))
    }
}
