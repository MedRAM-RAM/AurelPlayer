package com.medram.aurelplayer.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApkAssetsTest {
    private val v = "4.50.0"
    private val all = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "universal").flatMap {
        listOf("AurelPlayer-v$v-$it.apk", "AurelPlayer-v$v-$it.apk.sha256")
    }

    private fun apk(vararg abis: String) = ApkAssets.pick(all, abis.toList())?.apk

    @Test fun arm64PhoneGetsArm64() = assertEquals("AurelPlayer-v$v-arm64-v8a.apk", apk("arm64-v8a", "armeabi-v7a", "armeabi"))

    @Test fun oldPhoneGetsV7() = assertEquals("AurelPlayer-v$v-armeabi-v7a.apk", apk("armeabi-v7a", "armeabi"))

    @Test fun emulatorGetsX86_64() = assertEquals("AurelPlayer-v$v-x86_64.apk", apk("x86_64", "arm64-v8a"))

    @Test fun checksumIsTheChosenFiles() =
        assertEquals("AurelPlayer-v$v-armeabi-v7a.apk.sha256", ApkAssets.pick(all, listOf("armeabi-v7a"))?.sha256)

    @Test fun missingOwnBuildFallsBackToUniversal() {
        val names = all.filterNot { it.contains("x86_64") }
        assertEquals("AurelPlayer-v$v-universal.apk", ApkAssets.pick(names, listOf("x86_64", "arm64-v8a"))?.apk)
    }

    @Test fun neverAnUnsuitableBuild() {
        val names = listOf("AurelPlayer-v$v-arm64-v8a.apk", "AurelPlayer-v$v-arm64-v8a.apk.sha256")
        assertNull(ApkAssets.pick(names, listOf("armeabi-v7a", "armeabi")))
        assertNull(ApkAssets.pick(names, listOf("x86")))
    }

    @Test fun oldUntaggedReleaseIsArm64Only() {
        val names = listOf("AurelPlayer-debug.apk", "AurelPlayer-debug.apk.sha256")
        assertEquals("AurelPlayer-debug.apk", ApkAssets.pick(names, listOf("arm64-v8a"))?.apk)
        assertNull(ApkAssets.pick(names, listOf("x86_64")))
    }

    @Test fun oldUniversalOnlyReleaseWorksEverywhere() {
        val names = listOf("AurelPlayer-v4.47.0-debug-universal.apk", "AurelPlayer-v4.47.0-debug-universal.apk.sha256")
        assertEquals("AurelPlayer-v4.47.0-debug-universal.apk", ApkAssets.pick(names, listOf("armeabi-v7a"))?.apk)
    }
}
