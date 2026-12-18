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
}
