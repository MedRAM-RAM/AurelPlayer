package com.medram.aurelplayer

import android.app.Activity
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.UiSettings
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** A title that Aurel Server on the same device, or a note, opens in this app. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OpenTitleTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()

    @Before fun signIn() {
        SampleLibrary.seed()
        ShadowToast.reset()
        // Nothing answers at this address, and nothing has to: the pages come from the cache.
        val session = Session("http://127.0.0.1:9", "البيت", UUID(0, 1), "Ram", "secret", "server")
        app.client.use(session)
        runBlocking { app.settings.updateUi { UiSettings() }; app.settings.saveSession(session) }
    }

    @After fun signOut() {
        runBlocking { app.settings.clearSession() }
        app.client.use(null)
    }

    private fun watch(item: String?, server: String?) = ActivityScenario.launch<Activity>(
        Intent("com.medram.aurelplayer.action.WATCH").setPackage(app.packageName).putExtra("item", item).putExtra("server", server),
    )

    private fun shows(text: String) = rule.waitUntil(20_000) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.onAllNodes(hasText(text, substring = true) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun aTitleOfThisLibraryOpensItsPage() {
        watch(SampleLibrary.spring.id.toString().replace("-", ""), "SERVER").use {
            shows(SampleLibrary.spring.overview!!)
            assertNull(ShadowToast.getTextOfLatestToast())
        }
    }

    @Test fun aTitleOfAnotherServerIsExplained() {
        watch(SampleLibrary.spring.id.toString(), "neighbour").use {
            rule.waitUntil(20_000) {
                shadowOf(Looper.getMainLooper()).idle()
                ShadowToast.getTextOfLatestToast() != null
            }
            assertEquals(app.getString(R.string.watch_elsewhere), ShadowToast.getTextOfLatestToast())
            rule.onNode(hasText(SampleLibrary.spring.overview!!)).assertDoesNotExist()
        }
    }

    @Test fun nonsenseOnlyOpensTheApp() {
        watch("../../etc", "server").use {
            shows("الإعدادات")
            assertNull(ShadowToast.getTextOfLatestToast())
        }
    }
}
