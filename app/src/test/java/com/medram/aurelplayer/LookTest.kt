package com.medram.aurelplayer

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import com.medram.aurelplayer.core.AppParts
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Language
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.LookShell
import com.medram.aurelplayer.ui.looks.wallClock
import com.medram.aurelplayer.ui.rememberBackStack
import com.medram.aurelplayer.ui.route
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.Calendar
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.rules.ExternalResource

/** The app speaks the language of the test's own device, on a television too, before anything is drawn. */
class DeviceLanguage : ExternalResource() {
    override fun before() = Language.choose(ApplicationProvider.getApplicationContext(), Language.SYSTEM)
}

/** Opens one look with the sample library, on its home page, and records what is played. */
abstract class LookTest(private val look: Look) {
    @get:Rule(order = 0) val language = DeviceLanguage()
    @get:Rule(order = 1) val rule = createComposeRule()
    internal lateinit var stack: BackStack
    internal val played = mutableListOf<String>()
    private lateinit var keys: OnBackPressedDispatcher

    @Before fun seed() {
        SampleLibrary.seed()
        runBlocking { ApplicationProvider.getApplicationContext<AurelApp>().settings.updateUi { UiSettings() } }
    }

    @After fun freeClock() { wallClock = System::currentTimeMillis }

    /** Stops the clock at this time today. */
    internal fun itIs(hour: Int, minute: Int) {
        val at = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        wallClock = { at }
    }

    internal fun open(parts: AppParts = AppParts()) = open { parts }

    internal fun open(parts: () -> AppParts) = rule.setContent {
        keys = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
        AurelTheme(look, parts()) {
            // As in MainActivity: the surface gives every text without a colour of its own the light one.
            Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                stack = rememberBackStack()
                val actions = Actions(
                    { stack.push(it.route()) }, { item, _ -> played += item.name }, { id, name -> stack.push(Route.Library(id, name)) }, stack::push,
                    playSeveral = { item, episodes -> played += "${item.name} x$episodes" }, playPicked = { item, picks -> played += "${item.name} $picks" },
                    playAll = { items, first -> played += "${first.name} of ${items.size}" },
                )
                LookShell(stack, actions, rememberSaveableStateHolder(), false) {}
            }
        }
    }

    internal fun press(keys: String) = rule.press(keys)

    /** The remote's Back key, as far as the open page answers it. */
    internal fun pressBack() {
        rule.runOnIdle { keys.onBackPressed() }
        rule.waitForIdle()
    }

    /** From deep in the page Back leads to the bar at the foot, whose last place is the settings. */
    internal fun assertBackOpensTheBar(before: Int = 1) {
        open()
        press("DDDLL")
        repeat(before) { pressBack() }
        rule.onNodeWithText("الرئيسية").assertIsFocused().assertIsDisplayed()
        press("LLL")
        rule.onNodeWithText("الإعدادات").assertIsFocused()
        press("O")
        rule.runOnIdle { assertEquals(Route.Settings, stack.top) }
    }

    /** The bar stays in its place on every page. */
    internal fun persistentBar(style: AppParts.TvBar = AppParts.TvBar.TOP) {
        open(AppParts(tvBar = style))
        val top = style == AppParts.TvBar.TOP
        val first = "الرئيسية"
        val bar = rule.onNodeWithTag("top-bar")
        val bounds = bar.getUnclippedBoundsInRoot()
        if (top) press("U") else pressBack()
        rule.onNodeWithText(first).assertIsFocused()
        // Back into the page: down from the top, and away from the edge the places stand on.
        press(if (top) "D" else if (style == AppParts.TvBar.RIGHT) "L" else "R")
        rule.onNodeWithTag("rows").assertIsFocused()
        for ((name, route) in listOf("home" to Route.Home, "search" to Route.Search, "library" to Route.Libraries,
            "settings" to Route.Settings, "title" to Route.Detail(SampleLibrary.sintel.id.toString()))) {
            rule.runOnIdle { if (route != Route.Home) stack.push(route) }
            rule.waitForIdle()
            shoot("navigation-$look-$style-$name")
            assertEquals(bounds, bar.assertIsDisplayed().getUnclippedBoundsInRoot())
        }
        pressBack()
        // A title is none of the places, so the first of them takes the remote.
        rule.onNodeWithText(first).assertIsFocused()
    }

    /** Play has the remote, the episodes and the people wait below, and back up the whole head shows again. */
    internal fun assertSeriesPage(name: String) {
        open()
        openPage(SampleLibrary.llama)
        val play = rule.onNodeWithContentDescription("من 14:00", substring = true)
        play.assertIsFocused()
        val top = play.getUnclippedBoundsInRoot().top
        shoot("$name-tv-series")
        // Play, the row of choices under it, the episodes.
        press("DD")
        rule.onNode(isFocused()).assert(hasText("طريق الجنوب", substring = true))
        shoot("$name-tv-episodes")
        press("UU")
        play.assertIsFocused()
        assertEquals("the head is cut off", top, play.getUnclippedBoundsInRoot().top)
        press("DDLO")
        rule.runOnIdle { assertEquals(Route.Detail(SampleLibrary.episodes[2].id.toString()), stack.top) }
    }

    /** Puts the remote on [text], wherever on the page it is. */
    internal fun standOn(text: String) {
        rule.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasAnyDescendant(hasText(text)))
        rule.onNode(hasText(text) and isFocusable()).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        rule.onNode(isFocused()).assert(hasText(text))
    }

    internal fun openPage(item: Item) {
        rule.runOnIdle { stack.push(Route.Detail(item.id.toString())) }
        rule.waitForIdle()
    }

    internal fun back() {
        rule.runOnIdle { stack.pop() }
        rule.waitForIdle()
    }

    internal fun shoot(name: String, dialog: Boolean = false) = SampleLibrary.shoot(rule, name, dialog)
}

internal const val TV = "ar-w960dp-h540dp-land-television-xhdpi"
internal const val PHONE = "ar-w360dp-h780dp-xhdpi"
internal const val LANDSCAPE = "ar-w844dp-h390dp-land-xhdpi"
