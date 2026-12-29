package com.medram.aurelplayer

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.ClassicShell
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.LookShell
import com.medram.aurelplayer.ui.rememberBackStack
import com.medram.aurelplayer.ui.route
import com.medram.aurelplayer.ui.theme.AurelTheme
import com.medram.aurelplayer.update.Release
import com.medram.aurelplayer.update.UpdateState
import com.medram.aurelplayer.update.key
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** An update is a part of the top of the screen, and a few steps of the remote lead to it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpdateTopTest {
    @get:Rule(order = 0) val language = DeviceLanguage()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val release = Release(999, "9.9.9", "- Faster", "https://example.org/a.apk", null, 1000, false, "")
    private val half = UpdateState.Downloading(release, 420, 1000)
    private lateinit var stack: BackStack
    private lateinit var keys: OnBackPressedDispatcher

    @Before fun seed() {
        SampleLibrary.seed()
        runBlocking { app.settings.updateUi { UiSettings() } }
        // Looked for a moment ago: the test asks no server.
        app.getSharedPreferences("updates", 0).edit().clear().putLong("checked", System.currentTimeMillis()).commit()
    }

    @After fun idle() = app.updater.pretend(UpdateState.Idle)

    private fun open(look: Look, state: UpdateState) {
        app.updater.pretend(state)
        rule.setContent {
            keys = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            AurelTheme(look) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    stack = rememberBackStack()
                    val actions = Actions({ stack.push(it.route()) }, { _, _ -> }, { _, _ -> }, stack::push)
                    if (look == Look.CLASSIC) ClassicShell(stack, actions, rememberSaveableStateHolder(), false) {} else LookShell(stack, actions, rememberSaveableStateHolder(), false) {}
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shoot(name: String, dialog: Boolean = false) = SampleLibrary.shoot(rule, name, dialog)
    private fun back() { rule.runOnIdle { keys.onBackPressed() }; rule.waitForIdle() }

    private fun assertOnTopOfThePhone(look: Look) {
        open(look, half)
        rule.onNodeWithText("جاري التنزيل 9.9.9 · 42%").assertIsDisplayed()
        shoot("update-${look.name.lowercase()}-phone")
        assertTrue("the update is not at the top", rule.onNodeWithTag("update").getUnclippedBoundsInRoot().top < 40.dp)
        rule.runOnIdle { stack.push(SampleLibrary.sintel.route()) }
        rule.waitForIdle()
        rule.onNodeWithTag("update").assertDoesNotExist()
    }

    @Test fun onTopOfTheWall() = assertOnTopOfThePhone(Look.WALL)
    @Test fun onTopOfTheIndex() = assertOnTopOfThePhone(Look.INDEX)
    @Test fun onTopOfTheClassicHome() = assertOnTopOfThePhone(Look.CLASSIC)

    @Test @Config(qualifiers = "ar-w320dp-h640dp-port-xhdpi") fun aReadyUpdateTellsWhatIsNewAndCanBeHidden() {
        open(Look.WALL, UpdateState.Ready(release, File("none.apk")))
        val cast = rule.onNodeWithContentDescription(app.getString(com.medram.aurelplayer.R.string.devices))
        val close = rule.onNodeWithContentDescription("إخفاء")
        assertTrue(cast.assertIsDisplayed().getUnclippedBoundsInRoot().top >= close.getUnclippedBoundsInRoot().bottom)
        rule.onNodeWithText("التحديث 9.9.9 جاهز للتثبيت").performClick()
        rule.onNodeWithText("- Faster").assertIsDisplayed()
        rule.onNodeWithText("لاحقًا").performClick()
        rule.onNodeWithContentDescription("إخفاء").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("update").assertDoesNotExist()
        rule.runOnIdle { assertEquals(release.key, app.updater.barClosedFor) }
    }

    /** Back, one step to the start, OK. */
    private fun assertOneStepFromTheBar(look: Look) {
        open(look, half)
        rule.press("D")
        back()
        rule.onNode(isFocused()).assert(hasText("الرئيسية"))
        rule.press("R")
        rule.onNodeWithTag("update").assertIsFocused().assert(hasText("التحديث 42%"))
        shoot("update-${look.name.lowercase()}-tv")
        // The download goes on under the remote.
        rule.runOnIdle { app.updater.pretend(UpdateState.Downloading(release, 700, 1000)) }
        rule.onNodeWithTag("update").assertIsFocused().assert(hasText("التحديث 70%"))
        rule.press("O")
        rule.onNode(isDialog()).assertExists()
        rule.onNode(isFocused().and(hasText("متابعة التنزيل"))).assertExists()
        shoot("update-${look.name.lowercase()}-notes-tv", dialog = true)
        rule.runOnIdle { assertEquals(Route.Home, stack.top) }
    }

    @Test @Config(qualifiers = TV) fun oneStepFromTheBarOfTheWall() = assertOneStepFromTheBar(Look.WALL)
    @Test @Config(qualifiers = TV) fun oneStepFromTheBarOfTheIndex() = assertOneStepFromTheBar(Look.INDEX)

    @Test @Config(qualifiers = TV) fun onTopOfTheFourPlaces() {
        open(Look.CLASSIC, UpdateState.Ready(release, File("none.apk")))
        rule.press("UD")
        rule.press("U")
        back()
        rule.press("R")
        rule.onNodeWithTag("update").assertIsFocused().assert(hasText("تثبيت التحديث"))
        shoot("update-classic-tv")
        rule.press("O")
        rule.onNode(isFocused().and(hasText("تثبيت").or(hasText("السماح")))).assertExists()
    }
}
