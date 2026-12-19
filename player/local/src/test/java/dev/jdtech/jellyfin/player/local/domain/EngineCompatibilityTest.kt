package dev.jdtech.jellyfin.player.local.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class EngineCompatibilityTest {
    @Test
    fun usesExoplayerWhenMpvIsRequestedBelowApi26() {
        assertEquals("exoplayer", compatibleBackend("mpv", 24))
        assertEquals("exoplayer", compatibleBackend("mpv", 25))
    }

    @Test
    fun keepsRequestedEngineOnSupportedDevices() {
        assertEquals("mpv", compatibleBackend("mpv", 26))
        assertEquals("exoplayer", compatibleBackend("exoplayer", 24))
    }

    @Test
    fun autoStartsWithExoplayerAndOverrideWins() {
        assertEquals("exoplayer", resolveBackend("auto", null, 30))
        assertEquals("mpv", resolveBackend("auto", "mpv", 30))
        assertEquals("exoplayer", resolveBackend("auto", "mpv", 24))
        assertEquals("mpv", resolveBackend("mpv", null, 30))
    }

    @Test
    fun offersTheOtherEngine() {
        assertEquals("mpv", otherEngine("exoplayer", 26))
        assertEquals(null, otherEngine("exoplayer", 25))
        assertEquals("exoplayer", otherEngine("mpv", 30))
    }
}
