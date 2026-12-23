package com.medram.aurelplayer

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.SampleLibrary as Sample
import com.medram.aurelplayer.core.Face
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.LookGrid
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TV)
class StageLookTest : LookTest(Look.STAGE) {
    @Test
    @Config(qualifiers = TV)
    fun backOpensTheBar() = assertBackOpensTheBar()

    @Test
    fun theRemoteWalksTheRowsAndOpensATitle() {
        open()
        rule.onNodeWithTag("rows").assertIsFocused()
        rule.onNodeWithText("متابعة المشاهدة").assertIsDisplayed()
        shoot("stage-tv-home")
        // Left goes on in Arabic.
        press("L")
        rule.onNodeWithText("2010 · 1 س 58 د · مغامرة · باقي 1 س 17 د").assertIsDisplayed()
        press("DD")
        rule.onNodeWithText("الأفلام").assertIsDisplayed()
        shoot("stage-tv-films")
        press("UU")
        rule.onNodeWithText("متابعة المشاهدة").assertIsDisplayed()
        press("O")
        rule.onNodeWithText("متابعة من 41:18").assertIsDisplayed().assertIsFocused()
        shoot("stage-tv-title")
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
        shoot("stage-tv-top")
        press("D")
        rule.onNodeWithTag("rows").assertIsFocused()
        press("ULO")
        rule.runOnIdle { assertEquals(Route.Libraries, stack.top) }
        shoot("stage-tv-library")
        back()
        rule.onNodeWithTag("rows").assertIsFocused()
    }

    @Test
    fun aSeriesShowsItsNextEpisodeAndTheOthersBelow() {
        open()
        openPage(Sample.llama)
        rule.onNodeWithText("من 14:00", substring = true).assertIsFocused()
        shoot("stage-tv-series")
        press("D")
        rule.onNodeWithTag("rows").assertIsFocused()
        shoot("stage-tv-episodes")
        press("LO")
        assertEquals(listOf("السياج"), played)
        press("D")
        shoot("stage-tv-similar")
        press("D")
        shoot("stage-tv-cast")
    }

    @Test
    fun theChosenLookIsMarkedAndAnotherCanBePicked() {
        val picks = mutableListOf<Look>()
        rule.setContent { AurelTheme(Look.STAGE) { Surface(color = Aurel.bg) { LookGrid(Look.STAGE, Sample.home.resume + Sample.home.featured) { picks += it } } } }
        shoot("looks-tv")
        press("LO")
        assertEquals(1, picks.size)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theViewersFontIsThatOfEveryPage() {
        open(Face.CAIRO)
        rule.onNodeWithText("تابع").assertIsDisplayed()
        shoot("font-cairo-phone-home")
        openPage(Sample.llama)
        shoot("font-cairo-phone-series")
    }

    @Test
    fun theViewersFontOnATelevision() {
        open(Face.AMIRI)
        shoot("font-amiri-tv-home")
        openPage(Sample.llama)
        shoot("font-amiri-tv-series")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhoneEachTitleHasItsPage() {
        open()
        rule.onNodeWithText("تابع").assertIsDisplayed()
        shoot("stage-phone-home")
        rule.onNodeWithText("جديد").performClick()
        rule.waitForIdle()
        shoot("stage-phone-new")
        openPage(Sample.llama)
        shoot("stage-phone-series")
        rule.onNodeWithContentDescription("المكتبة").performClick()
        shoot("stage-phone-library")
    }

    @Test
    @Config(qualifiers = "ar-w1280dp-h800dp-land-xhdpi")
    fun aTabletGetsTheWideStage() {
        open()
        rule.onNodeWithTag("rows").assertIsDisplayed()
        shoot("stage-tablet-home")
    }

    @Test
    @Config(qualifiers = "ar-w800dp-h1280dp-port-xhdpi")
    fun aTabletHeldUprightGetsTheTallStage() {
        open()
        rule.onNodeWithText("تابع").assertIsDisplayed()
        shoot("stage-tablet-tall")
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-land-xhdpi")
    fun aPhoneOnItsSideKeepsEveryPart() {
        open()
        rule.onNodeWithText("Continue watching").assertIsDisplayed()
        rule.onNodeWithText("Settings").assertIsDisplayed()
        shoot("stage-phone-side")
        openPage(Sample.sintel)
        rule.onNodeWithText("Resume from 41:18").assertIsDisplayed()
        shoot("stage-phone-side-title")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theLooksAreShownUprightOnAPhone() {
        rule.setContent { AurelTheme(Look.STAGE) { Surface(color = Aurel.bg) { LookGrid(Look.CLASSIC, Sample.home.resume + Sample.home.featured) {} } } }
        shoot("looks-phone")
    }
}
