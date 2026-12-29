package com.medram.aurelplayer

import android.content.Intent
import android.content.pm.PackageManager
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PAGE = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"

/** Trailers from YouTube, shown in the app. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
class TrailerTest {
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()

    @Before fun browser() = shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WEBVIEW, true)

    private fun opened(url: String): Intent {
        val from = Robolectric.buildActivity(ComponentActivity::class.java).get()
        assertTrue(TrailerActivity.open(from, url, "Spring"))
        return shadowOf(from).nextStartedActivity
    }

    @Test fun aTrailerFromYoutubeStaysInTheApp() {
        assertEquals(TrailerActivity::class.java.name, opened(PAGE).component?.className)
        assertEquals("another site knows its own player", Intent.ACTION_VIEW, opened("https://vimeo.com/76979871").action)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WEBVIEW, false)
        assertEquals("a television without a browser", Intent.ACTION_VIEW, opened(PAGE).action)
    }

    @Test fun thePageNamesTheAppAndTheFilm() {
        val intent = opened(PAGE)
        ActivityScenario.launch<TrailerActivity>(Intent(app, TrailerActivity::class.java).putExtras(intent)).use { scenario ->
            scenario.onActivity { activity ->
                val page = shadowOf(activity.page).lastLoadDataWithBaseURL
                assertEquals("https://com.medram.aurelplayer", page.baseUrl)
                assertTrue("videoId: 'aqz-KE-bpKQ'" in page.data)
                assertTrue("origin: 'https://com.medram.aurelplayer'" in page.data)
                assertTrue("nothing was left out", Regex("'\\{\\w+\\}'|: \\{\\w+\\}").find(page.data) == null)
            }
        }
    }

    @Test fun theRemotePlaysAndSkips() {
        assertEquals("toggle()", TrailerActivity.order(KeyEvent.KEYCODE_DPAD_CENTER, steering = false))
        assertEquals("skip(10)", TrailerActivity.order(KeyEvent.KEYCODE_DPAD_RIGHT, steering = false))
        assertNull("the player's own buttons take it", TrailerActivity.order(KeyEvent.KEYCODE_DPAD_CENTER, steering = true))
        assertEquals("pause()", TrailerActivity.order(KeyEvent.KEYCODE_MEDIA_PAUSE, steering = true))
        assertNull(TrailerActivity.order(KeyEvent.KEYCODE_VOLUME_UP, steering = false))
        assertEquals(listOf(Trouble.LOST, Trouble.GONE, Trouble.CLOSED, Trouble.CLOSED, Trouble.CLOSED), listOf(0, 100, 101, 150, 153).map(Trouble::of))
    }
}

/** What stands around the player. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrailerScreenTest {
    @get:Rule val rule = createComposeRule()
    private var trouble by mutableStateOf<Trouble?>(null)
    private var outside by mutableStateOf(true)
    private val bars = mutableListOf<Boolean>()
    private var retried = 0

    private fun show(film: Boolean) = rule.setContent {
        AurelTheme(Look.STAGE) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val view = androidx.compose.runtime.remember { View(context).apply { setBackgroundColor(0xFF37474F.toInt()) } }
            TrailerContent("Spring", view.takeIf { film }, trouble, outside, { bars += it }, {}, { retried++ }) { outside = false }
        }
    }

    @Test fun thePlayerStandsBelowTheTitle() {
        show(film = true)
        SampleLibrary.shoot(rule, "trailer-phone", false)
        rule.runOnIdle { assertEquals(listOf(true), bars) }
    }

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun onItsSideThePhoneShowsNothingElse() {
        show(film = true)
        rule.onNodeWithText("Spring").assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf(false), bars) }
    }

    @Test fun aLostTrailerIsAskedForAgain() {
        trouble = Trouble.LOST
        show(film = false)
        SampleLibrary.shoot(rule, "trailer-lost-phone", false)
        rule.onNodeWithText("إعادة المحاولة").performClick()
        rule.runOnIdle { assertEquals(1, retried) }
        rule.onNodeWithText("فتح في YouTube").performClick()
        rule.onNodeWithText("لا تطبيق على هذا الجهاز", substring = true).assertExists()
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteLandsOnTheWayOut() {
        trouble = Trouble.CLOSED
        show(film = false)
        SampleLibrary.shoot(rule, "trailer-closed-tv", false)
        rule.onNodeWithText("فتح في YouTube").assertIsFocused()
    }
}
