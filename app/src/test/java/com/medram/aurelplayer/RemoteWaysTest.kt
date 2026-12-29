package com.medram.aurelplayer

import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.AppParts
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.ClassicShell
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.rememberBackStack
import com.medram.aurelplayer.ui.route
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Goes through the classic pages with a television's remote. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TV)
class RemoteWaysTest {
    @get:Rule(order = 0) val language = DeviceLanguage()
    @get:Rule(order = 1) val rule = createComposeRule()
    private lateinit var stack: BackStack
    private lateinit var keys: OnBackPressedDispatcher

    @Before fun seed() {
        SampleLibrary.seed()
        val home = SampleLibrary.home
        // A picture's address is enough for the large titles on top.
        ScreenCache.put("home", home.copy(latest = home.latest.map { (l, items) -> l to items.map { it.copy(backdropUrl = it.backdropUrl ?: "file:///none") } }))
    }

    private fun open(parts: AppParts = AppParts(tvBar = AppParts.TvBar.SIDE)) {
        rule.setContent {
            keys = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            AurelTheme(Look.CLASSIC, parts) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    stack = rememberBackStack()
                    ClassicShell(stack, Actions({ stack.push(it.route()) }, { _, _ -> }, { id, name -> stack.push(Route.Library(id, name)) }, stack::push), rememberSaveableStateHolder(), false) {}
                }
            }
        }
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnIdle { keys.onBackPressed() }
        rule.waitForIdle()
    }

    private fun assertAt(name: String) = rule.onNode(isFocused()).assert(hasText(name, substring = true))

    @Test
    fun fromDeepInARowOneBackLeadsToSearchAndSettings() {
        open()
        assertAt("الرئيسية")
        rule.press("LLLL")
        assertAt(SampleLibrary.laundromat.name)
        SampleLibrary.shoot(rule, "remote-home-card")
        back()
        assertAt("الرئيسية")
        SampleLibrary.shoot(rule, "remote-home-rail")
        rule.press("DDDD")
        assertAt("الإعدادات")
        // Nothing beyond the ends of the places takes the remote away.
        rule.press("DDUUUUUU")
        assertAt("الرئيسية")
        rule.press("DO")
        rule.runOnIdle { assertEquals(Route.Search, stack.tab) }
        assertAt("البحث")
    }

    @Test
    fun goingUpAndDownInThePageNeverLandsOnThePlacesBesideIt() {
        open()
        rule.press("LU")
        rule.onNode(isFocused()).assert(hasTestTag("hero"))
        SampleLibrary.shoot(rule, "remote-home-top")
        rule.press("DDDDDDDD")
        val low = rule.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        assertTrue("the remote is in the page", low.right < 1800)
        // From the start of any row the open place is one step away.
        rule.press("RRRRRR")
        assertAt("الرئيسية")
    }

    @Test
    fun backFromATitleTheRemoteIsWhereItWasOpened() {
        open()
        rule.press("LLLO")
        rule.runOnIdle { assertEquals(Route.Detail(SampleLibrary.steel.id.toString()), stack.top) }
        rule.waitForIdle()
        rule.runOnIdle { stack.pop() }
        rule.waitForIdle()
        assertAt(SampleLibrary.steel.name)
        rule.press("L")
        assertAt(SampleLibrary.laundromat.name)
        rule.press("O")
        rule.waitForIdle()
        rule.runOnIdle { stack.pop() }
        rule.waitForIdle()
        assertAt(SampleLibrary.laundromat.name)
    }

    @Test fun wordsAtTheFootNeverHideWhereTheRemoteIs() = foot(AppParts.TvBar.WORDS)
    @Test fun picturesAtTheFootNeverHideWhereTheRemoteIs() = foot(AppParts.TvBar.PICTURES)
    @Test fun aPlateAtTheFootNeverHidesWhereTheRemoteIs() = foot(AppParts.TvBar.FLOATING)

    private fun foot(style: AppParts.TvBar) {
        open(AppParts(tvBar = style))
        assertAt("الرئيسية")
        SampleLibrary.shoot(rule, "remote-${style.name.lowercase()}-start")
        rule.press("LL")
        assertAt("المكتبة")
        rule.press("U")
        repeat(8) {
            rule.waitForIdle()
            // Its pictures rise while the remote is on them.
            val bar = rule.onNodeWithTag("rail").getUnclippedBoundsInRoot()
            val at = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
            assertTrue("hidden behind the bar: $at under $bar", at.top >= bar.top || at.bottom <= bar.top && at.top >= 0.dp)
            rule.press("D")
        }
        // Down past the end of the page leads to the open place.
        assertAt("الرئيسية")
        SampleLibrary.shoot(rule, "remote-${style.name.lowercase()}-end")
        rule.press("U")
        SampleLibrary.shoot(rule, "remote-${style.name.lowercase()}-page")
        back()
        assertAt("الرئيسية")
    }

    @Test
    fun aBarAtTheTopIsReachedUpwards() {
        open(AppParts(tvBar = AppParts.TvBar.TOP))
        assertAt("الرئيسية")
        rule.press("D")
        rule.onNode(isFocused()).assert(hasTestTag("hero"))
        SampleLibrary.shoot(rule, "remote-top-bar")
        rule.press("UL")
        assertAt("البحث")
    }

    @Test
    fun aBackThatIsQuickerThanThePageFindsThePlaceToo() {
        open()
        rule.press("LL")
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { stack.push(SampleLibrary.sintel.route()) }
        rule.mainClock.advanceTimeBy(80)
        rule.runOnUiThread { stack.pop() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertAt(SampleLibrary.sintel.name)
    }
}
