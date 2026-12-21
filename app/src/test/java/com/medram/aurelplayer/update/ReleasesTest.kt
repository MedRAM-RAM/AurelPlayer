package com.medram.aurelplayer.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReleasesTest {
    private fun release(tag: String, pre: Boolean, published: String, body: String) = """
        {"tag_name":"$tag","prerelease":$pre,"draft":false,"published_at":"$published","body":${org.json.JSONObject.quote(body)},
         "assets":[
          {"name":"AurelPlayer-x-arm64-v8a.apk","browser_download_url":"https://x/$tag/a64.apk","size":100},
          {"name":"AurelPlayer-x-arm64-v8a.apk.sha256","browser_download_url":"https://x/$tag/a64.sha","size":1},
          {"name":"AurelPlayer-x-armeabi-v7a.apk","browser_download_url":"https://x/$tag/v7.apk","size":90}]}
    """

    private val list = "[" + listOf(
        release("build-88-2.0.1", true, "2026-12-23T10:00:00Z", "## New\n- beta fix\n\nversionCode: 16"),
        release("v2.0.0", false, "2026-12-22T10:00:00Z", "## What's new\n- updates\n\nversionCode: 15"),
        release("v1.9.0", false, "2026-12-21T10:00:00Z", "## Old"),
    ).joinToString(",") + "]"

    @Test
    fun readsTheNewestStableAndBeta() {
        val r = Releases.parse(list, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("2.0.0", r.stable?.name)
        assertEquals(15, r.stable?.code)
        assertEquals("https://x/v2.0.0/a64.apk", r.stable?.apkUrl)
        assertEquals("https://x/v2.0.0/a64.sha", r.stable?.shaUrl)
        assertEquals("## What's new\n- updates", r.stable?.notes)
        assertEquals("2.0.1", r.beta?.name)
        assertEquals(16, r.beta?.code)
    }

    @Test
    fun betaOnlyWhenSwitchedOnAndNewer() {
        val r = Releases.parse(list, listOf("arm64-v8a"))
        assertEquals("2.0.0", r.pick(betaEnabled = false)?.name)
        assertEquals("2.0.1", r.pick(betaEnabled = true)?.name)
        val older = r.copy(beta = r.beta!!.copy(published = "2026-01-01T00:00:00Z"))
        assertEquals("2.0.0", older.pick(betaEnabled = true)?.name)
    }

    @Test
    fun picksTheApkForThisProcessor() {
        val r = Releases.parse(list, listOf("armeabi-v7a"))
        assertEquals("https://x/v2.0.0/v7.apk", r.stable?.apkUrl)
        assertNull(r.stable?.shaUrl)
        assertNull(Releases.parse(list, listOf("x86_64")).stable)
    }

    @Test
    fun comparesBuildNumbersThenNames() {
        val r = Releases.parse(list, listOf("arm64-v8a"))
        val stable = r.stable!!
        assertTrue(Versions.isUpdate(stable, 14, "1.9.0"))
        assertFalse(Versions.isUpdate(stable, 15, "2.0.0"))
        // Old releases carry no build number: the version name decides.
        val old = stable.copy(code = -1, name = "1.9.0")
        assertFalse(Versions.isUpdate(old, 15, "2.0.0"))
        assertTrue(Versions.isUpdate(old, 13, "1.8.0"))
    }

    @Test
    fun readsTheBuildNumberLine() {
        assertEquals(15, Releases.codeOf("notes\n\nversionCode: 15\n"))
        assertEquals(7, Releases.codeOf("versioncode=7"))
        assertEquals(-1, Releases.codeOf("no number here"))
        assertEquals("2.0.1", Releases.nameOf("build-120-2.0.1"))
        assertEquals("2.0.1", Releases.nameOf("v2.0.1"))
    }

    @Test
    fun whatsNewShowsTheBlockInTheUiLanguage() {
        val notes = "## الجديد في 2.0.0\n\n- عربي\n\n## What's new in 2.0.0\n\n- English"
        assertEquals("- عربي", notesFor(notes, arabic = true))
        assertEquals("- English", notesFor(notes, arabic = false))
        assertEquals("plain", notesFor("plain", arabic = false))
    }
}
