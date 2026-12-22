package com.medram.aurelplayer

import androidx.compose.material3.Surface
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.SampleLibrary as Sample
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.LookGrid
import com.medram.aurelplayer.ui.looks.LookShell
import com.medram.aurelplayer.ui.rememberBackStack
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TV)
class StageLookTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var stack: BackStack
    private val played = mutableListOf<String>()

    @Before fun seed() = Sample.seed()

    private fun open(look: Look = Look.STAGE) = rule.setContent {
        AurelTheme(look) {
            stack = rememberBackStack()
            val actions = Actions({ stack.push(Route.Detail(it.id.toString())) }, { item, _ -> played += item.name }, { id, name -> stack.push(Route.Library(id, name)) }, stack::push)
            LookShell(stack, actions, rememberSaveableStateHolder(), false) {}
        }
    }

    private fun press(keys: String) = rule.press(keys)

    @Test
    fun theRemoteWalksTheRowsAndOpensATitle() {
        open()
        rule.onNodeWithTag("rows").assertIsFocused()
        rule.onNodeWithText("متابعة المشاهدة").assertIsDisplayed()
        Sample.shoot(rule, "stage-tv-home")
        // Left goes on in Arabic.
        press("L")
        rule.onNodeWithText("2010 · 1 س 58 د · مغامرة · باقي 1 س 17 د").assertIsDisplayed()
        press("DD")
        rule.onNodeWithText("الأفلام").assertIsDisplayed()
        Sample.shoot(rule, "stage-tv-films")
        press("UU")
        rule.onNodeWithText("متابعة المشاهدة").assertIsDisplayed()
        press("O")
        rule.onNodeWithText("متابعة من 41:18").assertIsDisplayed().assertIsFocused()
        Sample.shoot(rule, "stage-tv-title")
        press("O")
        assertEquals(listOf("سينتل"), played)
    }

    @Test
    fun upReachesTheOtherPagesAndDownComesBack() {
        open()
        press("U")
        rule.onNodeWithText("البحث").assertIsFocused()
        press("L")
        rule.onNodeWithText("المكتبة").assertIsFocused()
        Sample.shoot(rule, "stage-tv-top")
        press("D")
        rule.onNodeWithTag("rows").assertIsFocused()
        press("ULO")
        rule.runOnIdle { assertEquals(Route.Libraries, stack.top) }
        Sample.shoot(rule, "stage-tv-library")
        rule.runOnIdle { stack.pop() }
        rule.onNodeWithTag("rows").assertIsFocused()
    }

    @Test
    fun aSeriesShowsItsNextEpisodeAndTheOthersBelow() {
        open()
        rule.runOnIdle { stack.push(Route.Detail(Sample.llama.id.toString())) }
        rule.waitForIdle()
        rule.onNodeWithText("من 14:00", substring = true).assertIsFocused()
        Sample.shoot(rule, "stage-tv-series")
        press("D")
        rule.onNodeWithTag("rows").assertIsFocused()
        Sample.shoot(rule, "stage-tv-episodes")
        press("LO")
        assertEquals(listOf("السياج"), played)
        press("D")
        Sample.shoot(rule, "stage-tv-similar")
        press("D")
        Sample.shoot(rule, "stage-tv-cast")
    }

    @Test
    fun theChosenLookIsMarkedAndAnotherCanBePicked() {
        val picks = mutableListOf<Look>()
        rule.setContent { AurelTheme(Look.STAGE) { Surface(color = Aurel.bg) { LookGrid(Look.STAGE, Sample.home.resume + Sample.home.featured) { picks += it } } } }
        Sample.shoot(rule, "looks-tv")
        press("LO")
        assertEquals(1, picks.size)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhoneEachTitleHasItsPage() {
        open()
        rule.onNodeWithText("تابع").assertIsDisplayed()
        Sample.shoot(rule, "stage-phone-home")
        rule.onNodeWithText("جديد").performClick()
        rule.waitForIdle()
        Sample.shoot(rule, "stage-phone-new")
        rule.runOnIdle { stack.push(Route.Detail(Sample.llama.id.toString())) }
        Sample.shoot(rule, "stage-phone-series")
        rule.onNodeWithContentDescription("المكتبة").performClick()
        Sample.shoot(rule, "stage-phone-library")
    }

    @Test
    @Config(qualifiers = "ar-w1280dp-h800dp-land-xhdpi")
    fun aTabletGetsTheWideStage() {
        open()
        rule.onNodeWithTag("rows").assertIsDisplayed()
        Sample.shoot(rule, "stage-tablet-home")
    }

    @Test
    @Config(qualifiers = "ar-w800dp-h1280dp-port-xhdpi")
    fun aTabletHeldUprightGetsTheTallStage() {
        open()
        rule.onNodeWithText("تابع").assertIsDisplayed()
        Sample.shoot(rule, "stage-tablet-tall")
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-land-xhdpi")
    fun aPhoneOnItsSideKeepsEveryPart() {
        open()
        rule.onNodeWithText("Continue watching").assertIsDisplayed()
        rule.onNodeWithText("Settings").assertIsDisplayed()
        Sample.shoot(rule, "stage-phone-side")
        rule.runOnIdle { stack.push(Route.Detail(Sample.sintel.id.toString())) }
        rule.onNodeWithText("Resume from 41:18").assertIsDisplayed()
        Sample.shoot(rule, "stage-phone-side-title")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theLooksAreShownUprightOnAPhone() {
        rule.setContent { AurelTheme(Look.STAGE) { Surface(color = Aurel.bg) { LookGrid(Look.CLASSIC, Sample.home.resume + Sample.home.featured) {} } } }
        Sample.shoot(rule, "looks-phone")
    }
}

internal const val TV = "ar-w960dp-h540dp-land-television-xhdpi"
internal const val PHONE = "ar-w390dp-h844dp-xhdpi"
