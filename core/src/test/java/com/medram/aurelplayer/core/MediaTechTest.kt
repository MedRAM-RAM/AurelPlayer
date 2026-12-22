package com.medram.aurelplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaTechTest {
    @Test
    fun wideFilmsKeepTheirQualityName() {
        assertEquals("4K", MediaTech.quality(3840, 1600))
        assertEquals("1080p", MediaTech.quality(1920, 800))
        assertEquals("1080p", MediaTech.quality(1440, 1080))
        assertEquals("720p", MediaTech.quality(1280, 536))
        assertEquals("480p", MediaTech.quality(854, 480))
        assertNull(MediaTech.quality(0, 0))
    }

    @Test
    fun rangeNamesFollowTheBadgeAndSdrStaysSilent() {
        assertEquals("Dolby Vision", MediaTech.range("DOVIWithHDR10"))
        assertEquals("HDR10+", MediaTech.range("HDR10Plus"))
        assertEquals("HDR10", MediaTech.range("HDR10"))
        assertEquals("HLG", MediaTech.range("HLG"))
        assertNull(MediaTech.range("SDR"))
        assertNull(MediaTech.range(null))
    }

    @Test
    fun spatialSoundWinsOverChannels() {
        assertEquals("Dolby Atmos", MediaTech.sound(8, "DolbyAtmos"))
        assertEquals("5.1", MediaTech.sound(6, "None"))
        assertEquals("2.0", MediaTech.sound(2, null))
        assertNull(MediaTech.sound(null, null))
    }
}
