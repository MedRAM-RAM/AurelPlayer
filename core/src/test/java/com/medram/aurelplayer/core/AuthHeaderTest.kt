package com.medram.aurelplayer.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthHeaderTest {
    @Test
    fun headerCarriesClientDeviceAndToken() {
        val h = AuthHeader.build("Aurel Player", "1.0.0", "dev1", "Phone", "tok")
        assertTrue(h.startsWith("MediaBrowser "))
        assertTrue(h.contains("Client=\"Aurel+Player\""))
        assertTrue(h.contains("Version=\"1.0.0\""))
        assertTrue(h.contains("DeviceId=\"dev1\""))
        assertTrue(h.contains("Token=\"tok\""))
    }

    @Test
    fun headerWithoutTokenHasNoTokenField() {
        assertFalse(AuthHeader.build("A", "1", "d", "n", null).contains("Token="))
    }

    @Test
    fun credentialsAreStrippedFromServerUrls() {
        assertEquals("/videos/1/master.m3u8?MediaSourceId=a&x=2", Urls.stripCredentials("/videos/1/master.m3u8?MediaSourceId=a&api_key=SECRET&x=2"))
        assertEquals("/videos/1/master.m3u8", Urls.stripCredentials("/videos/1/master.m3u8?ApiKey=SECRET"))
        assertEquals("/a?b=1", Urls.stripCredentials("/a?b=1&ApiKey=SECRET"))
    }

    private fun assertEquals(expected: String, actual: String) = org.junit.Assert.assertEquals(expected, actual)
}

