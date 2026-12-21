package com.medram.aurelplayer.core

import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressesTest {
    @Test
    fun splitsOriginHostPortAndPath() {
        val s = Session("http://192.168.1.5:8097/k/abc", "Home", UUID.randomUUID(), "me", AurelLink.PLACEHOLDER_TOKEN)
        assertEquals("http://192.168.1.5:8097", s.origin)
        assertEquals("/k/abc", s.path)
        assertEquals("192.168.1.5", Addresses.host(s.serverUrl))
        assertEquals(8097, Addresses.port(s.serverUrl, 1))
        assertEquals(8096, Addresses.port("http://h", 8096))
        assertEquals("abc", AurelLink.key(s.serverUrl))
        assertEquals("http://127.0.0.1:8097/k/abc", AurelLink.local("abc"))
    }

    @Test
    fun movingKeepsThePathAndRemembersAddresses() {
        val s = Session("http://192.168.1.5:8097/k/abc", "Home", UUID.randomUUID(), "me", AurelLink.PLACEHOLDER_TOKEN)
        val moved = s.at("http://10.0.0.7:8097")
        assertEquals("http://10.0.0.7:8097/k/abc", moved.serverUrl)
        assertEquals(listOf("http://10.0.0.7:8097", "http://192.168.1.5:8097"), moved.addresses)
    }

    @Test
    fun localAddresses() {
        assertTrue(Addresses.isLocal("192.168.43.1"))
        assertTrue(Addresses.isLocal("10.1.2.3"))
        assertTrue(Addresses.isLocal("172.20.0.1"))
        assertTrue(Addresses.isLocal("127.0.0.1"))
        assertFalse(Addresses.isLocal("8.8.8.8"))
        assertTrue(Addresses.sameSubnet("192.168.1.5", "192.168.1.200", 24))
        assertFalse(Addresses.sameSubnet("192.168.1.5", "192.168.2.5", 24))
        assertEquals(253, Addresses.neighbours("192.168.1.5").size)
        assertFalse("192.168.1.5" in Addresses.neighbours("192.168.1.5"))
    }

    @Test
    fun raceReturnsTheFirstAnswer() = runTest {
        val r = ServerLocator.race(listOf(300L, 10L, 100L)) { ms -> delay(ms); if (ms == 300L) null else ms }
        assertEquals(10L, r)
        assertNull(ServerLocator.race(listOf(1, 2)) { null })
    }
}
