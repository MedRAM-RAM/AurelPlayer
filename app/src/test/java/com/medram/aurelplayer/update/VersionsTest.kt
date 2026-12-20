package com.medram.aurelplayer.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionsTest {
    @Test
    fun comparesNumerically() {
        assertTrue(Versions.newer("v1.7.0", "1.6.0"))
        assertTrue(Versions.newer("1.10", "1.9.3"))
        assertFalse(Versions.newer("v1.6.0", "1.6.0"))
        assertFalse(Versions.newer("1.5.9", "1.6.0"))
        assertTrue(Versions.newer("2", "1.99"))
    }

    @Test
    fun picksTheApkForThePhone() {
        val names = listOf("AurelPlayer-1.7.0-armeabi-v7a.apk", "AurelPlayer-1.7.0-arm64-v8a.apk", "AurelPlayer-1.7.0-arm64-v8a.apk.sha256")
        assertEquals("AurelPlayer-1.7.0-arm64-v8a.apk", Versions.pickApk(names, listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals("AurelPlayer-1.7.0-armeabi-v7a.apk", Versions.pickApk(names, listOf("armeabi-v7a")))
        assertNull(Versions.pickApk(names, listOf("x86_64")))
    }
}
