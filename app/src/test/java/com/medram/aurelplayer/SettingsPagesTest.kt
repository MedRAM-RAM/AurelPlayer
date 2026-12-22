package com.medram.aurelplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.PlayerLookGrid
import com.medram.aurelplayer.ui.screens.SettingsPartScreen
import com.medram.aurelplayer.ui.screens.SettingsScreen
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The settings: the list of subjects, and each subject. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsPagesTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val gone = mutableListOf<Route>()
    private val actions = Actions({}, { _, _ -> }, { _, _ -> }, { gone += it })

    @Before fun seed() {
        SampleLibrary.seed()
        runBlocking { app.settings.saveSession(Session("http://127.0.0.1:1/k/${"k".repeat(32)}", "المنزل", UUID(0, 1), "سلمى", "aurel-link", "server")) }
    }

    @After fun reset() = runBlocking {
        app.settings.updatePlayer { PlayerSettings() }
        app.settings.updateUi { UiSettings() }
        app.settings.clearSession()
    }

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            AurelTheme(Look.STAGE) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    Box(if (television()) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier) { content() }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shoot(name: String, dialog: Boolean = false) {
        SampleLibrary.shoot(rule, name, dialog)
        assertEquals("cut off in $name", emptyList<String>(), rule.cutTexts())
    }

    /** A choice is written before it shows. */
    private fun becomes(what: (PlayerSettings) -> Boolean) {
        rule.waitUntil(5_000) { what(app.player.value) }
        rule.waitForIdle()
    }

    @Test fun everySubjectOpensItsPage() {
        show { SettingsScreen(actions) }
        // The account is read from the device, which can take a moment.
        rule.waitUntil(5_000) { rule.onAllNodesWithText("سلمى").fetchSemanticsNodes().isNotEmpty() }
        shoot("settings-phone")
        rule.onNodeWithText("سلمى").performClick()
        rule.onNodeWithText("المظهر").performClick()
        rule.onNodeWithText("الترجمة والصوت").performScrollTo().performClick()
        assertEquals(listOf("ACCOUNT", "LOOK", "SUBTITLES"), gone.map { (it as Route.SettingsPage).part })
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteSeesASubjectAsSoonAsItReachesIt() {
        show { SettingsScreen(actions) }
        rule.onNodeWithText("المظهر").assertIsFocused()
        rule.onNodeWithText("لغة التطبيق").assertExists()
        shoot("settings-tv")
        rule.press("D")
        shoot("settings-subtitles-tv")
        rule.onNodeWithText("شكل الترجمة").assertExists()
        rule.press("DD")
        rule.onNodeWithText("خطوة التقديم").assertExists()
        rule.press("L")
        rule.onNodeWithText("خطوة التقديم").assertIsFocused()
        rule.press("R")
        rule.onNodeWithText("التحكم").assertIsFocused()
    }

    @Test fun theHistoryCanBeSwitchedOff() {
        show { SettingsPartScreen("ACCOUNT", actions) {} }
        shoot("settings-account-phone")
        rule.onNodeWithText("حفظ ما أشاهده هنا").performScrollTo().performClick()
        becomes { !it.history }
        rule.waitUntil(5_000) { !app.client.history }
        rule.onNodeWithText("حفظ ما أشاهده هنا").assertIsOff()
    }

    @Test fun subtitlesAreStyledInOneTapOrPieceByPiece() {
        show { SettingsPartScreen("SUBTITLES", actions) {} }
        shoot("settings-subtitles-phone")
        rule.onNodeWithText("بخلفية").performClick()
        becomes { it.subtitleBackground && it.subtitleBoxPercent == 80 }
        shoot("settings-subtitles-boxed-phone")
        rule.onNodeWithText("سينمائي").performClick()
        becomes { !it.subtitleBackground }
        rule.onNodeWithText("سينمائي").assertIsSelected()
    }

    @Test fun theInterfaceAndThePlayerAreChosenApart() {
        show { SettingsPartScreen("LOOK", actions) {} }
        shoot("settings-look-phone")
        rule.onNodeWithText("المشغّل").performClick()
        assertEquals(Route.PlayerLooks, gone.single())
        rule.onNodeWithText("لغة التطبيق").performClick()
        shoot("settings-language-phone", dialog = true)
    }

    @Test fun thePlayersLooksAreShown() {
        val picks = mutableListOf<Look?>()
        show { PlayerLookGrid(null, Look.STAGE, SampleLibrary.home.resume + SampleLibrary.home.featured) { picks += it } }
        shoot("player-looks-phone")
        rule.onNodeWithText("مثل الواجهة").assertIsSelected().performClick()
        rule.runOnIdle { assertEquals(listOf<Look?>(null), picks) }
    }

    @Test
    @Config(qualifiers = TV)
    fun thePlayersLooksOnATelevision() {
        show { PlayerLookGrid(Look.WALL, Look.STAGE, SampleLibrary.home.resume + SampleLibrary.home.featured) {} }
        shoot("player-looks-tv")
    }

    @Test fun theOtherSubjectsAreDrawn() {
        var part by mutableStateOf("PLAYBACK")
        show { key(part) { SettingsPartScreen(part, actions) {} } }
        shoot("settings-playback-phone")
        for (next in listOf("CONTROLS", "APP")) { rule.runOnIdle { part = next }; rule.waitForIdle(); shoot("settings-${next.lowercase()}-phone") }
        rule.onNodeWithText("التحقق", substring = true).assertExists()
    }

    /** Every page from top to bottom. */
    private fun nothingIsCut(size: String) {
        val pages = listOf("", "ACCOUNT", "LOOK", "SUBTITLES", "PLAYBACK", "CONTROLS", "APP")
        var part by mutableStateOf("")
        show { key(part) { if (part.isEmpty()) SettingsScreen(actions) else SettingsPartScreen(part, actions) {} } }
        for (next in pages) {
            rule.runOnIdle { part = next }
            shoot("settings-$size-${next.lowercase()}-1")
            for (n in 2..4) {
                rule.onRoot().performTouchInput { swipeUp() }
                shoot("settings-$size-${next.lowercase()}-$n")
            }
        }
    }

    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi") fun nothingIsCutOnASmallPhone() = nothingIsCut("small")
    @Test @Config(qualifiers = "en-w360dp-h780dp-xhdpi", fontScale = 1.3f) fun nothingIsCutInLargeEnglishLetters() = nothingIsCut("large")
}
