package com.medram.aurelplayer

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.activity.ComponentDialog
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Footed
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.TitleMenu
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class ClassicBarTest {
    @get:Rule val rule = createComposeRule()

    @Test fun backIsOnTheReadingSideAndOnlyOnInnerPages() {
        val stack = BackStack(mutableStateListOf(Route.Home))
        val parts = mutableStateOf(AppParts())
        var foot = 0.dp
        rule.setContent {
            AurelTheme(Look.CLASSIC, parts = parts.value) {
                val page = Aurel.bg
                Footed(stack, { page }) { foot = LocalFoot.current }
            }
        }
        rule.onNodeWithTag("bar-back").assertDoesNotExist()
        rule.onNodeWithTag("home-mark", useUnmergedTree = true).assertIsDisplayed()
        SampleLibrary.shoot(rule, "launcher-home")
        rule.onNodeWithContentDescription("المكتبة").performClick()
        rule.onNodeWithContentDescription("المكتبة").assertIsSelected()
        rule.runOnIdle {
            assertTrue(foot >= 56.dp)
            stack.push(Route.Settings)
        }
        val back = rule.onNodeWithTag("bar-back").assertIsDisplayed()
        assertTrue(back.getUnclippedBoundsInRoot().left >= rule.onNodeWithTag("bar").getUnclippedBoundsInRoot().right)
        SampleLibrary.shoot(rule, "classic-inner-rtl")
        back.performClick()
        rule.runOnIdle {
            assertEquals(Route.Libraries, stack.top)
            parts.value = AppParts.decode("bar=EDGE")
        }
        rule.runOnIdle {
            assertEquals(0.dp, foot)
            parts.value = AppParts(living = false)
        }
        // Movement goes; the bar stays where it was chosen to be.
        rule.runOnIdle { assertTrue(foot >= 56.dp) }
        rule.onNodeWithTag("bar-back").assertDoesNotExist()
    }

    /** The three bars hold the same places, and each opens them. */
    @Test fun everyBarOpensEveryPlace() {
        SampleLibrary.seed()
        val stack = BackStack(mutableStateListOf(Route.Home))
        val parts = mutableStateOf(AppParts())
        val started = mutableListOf<String>()
        rule.setContent {
            AurelTheme(Look.CLASSIC, parts = parts.value) {
                val page = Aurel.bg
                androidx.compose.runtime.CompositionLocalProvider(com.medram.aurelplayer.ui.LocalStart provides { started += it.name }) { Footed(stack, { page }) {} }
            }
        }
        for (bar in AppParts.Bar.entries) {
            rule.runOnIdle { parts.value = parts.value.copy(bar = bar) }
            for ((name, route) in listOf("البحث" to Route.Search, "المكتبة" to Route.Libraries, "الإعدادات" to Route.Settings, "الرئيسية" to Route.Home)) {
                rule.onNodeWithContentDescription(name).performClick().assertIsSelected()
                rule.runOnIdle { assertEquals(route, stack.top) }
                SampleLibrary.shoot(rule, "bar-${bar.name.lowercase()}-${route.toString().substringAfterLast('.').substringBefore('@').lowercase()}")
            }
        }
        // Beside the places is the title that was left, and one tap goes on with it.
        rule.onNodeWithContentDescription(SampleLibrary.charge.name, substring = true).performClick()
        rule.runOnIdle { assertEquals(listOf(SampleLibrary.charge.name), started) }
    }

    @Test fun onlyOneBackButtonWhenSwitchingBetweenFloatingAndEdge() {
        val stack = BackStack(mutableStateListOf(Route.Home, Route.Settings))
        val parts = mutableStateOf(AppParts())
        rule.setContent {
            AurelTheme(parts = parts.value) {
                val page = Aurel.bg
                Footed(stack, { page }) { PageHeading("Settings", { stack.pop() }) }
            }
        }
        val back = rule.onAllNodesWithContentDescription(androidx.test.core.app.ApplicationProvider.getApplicationContext<AurelApp>().getString(R.string.back))
        rule.onNodeWithTag("bar-back").assertIsDisplayed()
        back.assertCountEquals(1)
        rule.runOnIdle { parts.value = parts.value.copy(bar = AppParts.Bar.LIGHT) }
        rule.onNodeWithTag("bar-back").assertDoesNotExist()
        back.assertCountEquals(1)
        back[0].performClick()
        rule.runOnIdle { assertEquals(Route.Home, stack.top) }
    }

    private fun menu(living: Boolean = true) {
        SampleLibrary.seed()
        val shown = mutableStateOf(true)
        rule.setContent {
            AurelTheme(Look.CLASSIC, parts = AppParts(living = living)) {
                if (shown.value) TitleMenu(SampleLibrary.charge, Actions({}, { _, _ -> }, { _, _ -> }), {}) {
                    shown.value = false
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun sheetShowsTheStoryAndClosesOnBack() {
        menu()
        rule.onNodeWithText(SampleLibrary.charge.overview!!).assertIsDisplayed()
        assertTrue(rule.onNodeWithTag("title-sheet").getUnclippedBoundsInRoot().top > 0.dp)
        SampleLibrary.shoot(rule, "classic-menu-rtl", dialog = true)
        rule.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithTag("title-sheet").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "en-w411dp-h891dp-xxhdpi")
    fun sheetDismissesOnDrag() {
        menu()
        SampleLibrary.shoot(rule, "classic-menu-phone", dialog = true)
        rule.onNodeWithTag("title-sheet").performTouchInput { swipeDown() }
        rule.onNodeWithTag("title-sheet").assertDoesNotExist()
    }

    @Test fun theSheetStaysWithoutMovement() {
        menu(living = false)
        rule.onNodeWithText(SampleLibrary.charge.overview!!).assertIsDisplayed()
        rule.onNodeWithTag("title-sheet").assertIsDisplayed()
    }

    @Test @Config(qualifiers = TV) fun televisionKeepsThePlate() {
        menu()
        rule.onNodeWithText(SampleLibrary.charge.name).assertIsDisplayed()
        rule.onNodeWithTag("title-sheet").assertDoesNotExist()
        SampleLibrary.shoot(rule, "classic-menu-tv", dialog = true)
    }
}
