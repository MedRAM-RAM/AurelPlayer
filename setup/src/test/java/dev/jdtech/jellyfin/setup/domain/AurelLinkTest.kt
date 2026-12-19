package dev.jdtech.jellyfin.setup.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AurelLinkTest {
    @Test
    fun acceptsGatewayLink() {
        assertTrue(AurelLink.isAurelLink("http://192.168.1.5:8097/k/abc_DEF-123"))
        assertTrue(AurelLink.isAurelLink(" http://192.168.1.5:8097/k/abc/ "))
    }

    @Test
    fun rejectsPlainServerAddresses() {
        assertFalse(AurelLink.isAurelLink("http://192.168.1.5:8096"))
        assertFalse(AurelLink.isAurelLink("192.168.1.5:8097/k/abc"))
        assertFalse(AurelLink.isAurelLink("http://host/k/"))
    }

    @Test
    fun normalizeStripsSpaceAndSlash() {
        assertEquals("http://h:8097/k/abc", AurelLink.normalize(" http://h:8097/k/abc/ "))
    }
}
