package com.medram.aurelplayer.update

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateVersionTest {
    private fun rel(body: String) = JSONObject().put("body", body)

    @Test fun readsVersionCodeLine() = assertEquals(7, UpdateManager.extractVersionCode(rel("Notes\n\nversionCode: 7")))

    @Test fun acceptsEqualsSign() = assertEquals(12, UpdateManager.extractVersionCode(rel("versionCode = 12")))

    @Test fun releaseWithoutCodeIsIgnored() = assertEquals(-1, UpdateManager.extractVersionCode(rel("Old release, no code")))

    @Test fun noReleaseIsIgnored() = assertEquals(-1, UpdateManager.extractVersionCode(null))
}
