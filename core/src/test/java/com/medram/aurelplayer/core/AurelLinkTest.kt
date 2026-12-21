package com.medram.aurelplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AurelLinkTest {
    @Test
    fun validatesServerIdentityAndPort() {
        assertFalse(AurelLink.matchesServer("home", ""))
        assertFalse(AurelLink.matchesServer("home", "other"))
        assertFalse(AurelLink.matchesServer("", "null"))
        assertTrue(AurelLink.matchesServer("home", "HOME"))
        assertEquals("http://127.0.0.1:9010/k/abc", AurelLink.local("abc", 9010))
    }

    @Test
    fun acceptsGatewayLinks() {
        assertTrue(AurelLink.isAurelLink("http://192.168.1.5:8097/k/abc_DEF-123"))
        assertTrue(AurelLink.isAurelLink(" http://192.168.1.5:8097/k/abc/ "))
        assertTrue(AurelLink.isAurelLink("https://home.example/aurel/k/abc"))
    }

    @Test
    fun rejectsOtherAddresses() {
        assertFalse(AurelLink.isAurelLink("http://192.168.1.5:8096"))
        assertFalse(AurelLink.isAurelLink("192.168.1.5:8097/k/abc"))
        assertFalse(AurelLink.isAurelLink("http://host/k/"))
        assertFalse(AurelLink.isAurelLink("http://host/k/abc?x=1"))
    }

    @Test
    fun normalizesAndMasks() {
        assertEquals("http://h:8097/k/abc", AurelLink.normalize(" http://h:8097/k/abc/ "))
        assertEquals("http://h:8097/k/•••", AurelLink.masked("http://h:8097/k/secret"))
    }
}
