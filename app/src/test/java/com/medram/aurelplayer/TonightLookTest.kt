package com.medram.aurelplayer

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.SampleLibrary as Sample
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.ScreenCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TV)
class TonightLookTest : LookTest(Look.TONIGHT) {
    private fun assertOn(name: String) = rule.onNodeWithTag("rows").assertIsFocused().assert(hasContentDescription(name, substring = true))
    private fun assertBed(time: String) = rule.onNodeWithTag("bed").assertIsFocused().assert(hasContentDescription("أنام $time"))

    @Before fun evening() = itIs(21, 41)

    @Test
    @Config(qualifiers = TV)
    fun backOpensTheBar() = assertBackOpensTheBar()

    @Test
    fun theEveningOpensAtAnUnfinishedTitleAndCountsWhatEndsBeforeBed() {
        open()
        assertOn("شحنة")
        assertOn("ينتهي 10:21")
        rule.onNodeWithText("12 عنوانًا ينتهي قبل نومك").assertIsDisplayed()
        shoot("tonight-tv-home")
        stack.push(Route.Looks)
        shoot("tonight-tv-looks")
        back()
        press("DDDD")
        assertOn("التفرّد")
        assertOn("بعد نومك بـ 23 د")
        shoot("tonight-tv-down")
        press("D")
        assertOn("التفرّد")
    }

    @Test
    fun theArrowsMoveTheBedtime() {
        open()
        press("UUUUUUUUUU")
        assertBed("11:30")
        press("RR")
        assertBed("11:00")
        rule.onNodeWithText("5 عناوين تنتهي قبل نومك").assertIsDisplayed()
        shoot("tonight-tv-bed")
        press("L")
        assertBed("11:15")
        press("D")
        assertOn("ينتهي")
    }

    @Test
    fun aSeriesTakesAsManyEpisodesAsWantedAndPlaysThem() {
        open()
        press("D")
        assertOn("كامينانديس")
        press("LLL")
        assertOn("4 حلقات")
        assertOn("ينتهي 12:39")
        shoot("tonight-tv-series")
        press("O")
        rule.onNodeWithText("4 حلقات", substring = true).assertExists()
        shoot("tonight-tv-episode")
        press("O")
        assertEquals(listOf("طريق الجنوب x4"), played)
    }

    @Test
    fun aTitleSaysWhenItWouldEnd() {
        open()
        openPage(Sample.sintel)
        rule.onNodeWithText("10:58").assertIsDisplayed()
        rule.onNodeWithText("قبل نومك بـ 32 د").assertIsDisplayed()
        shoot("tonight-tv-title")
        press("D")
        shoot("tonight-tv-title-below")
        press("U")
        rule.onNodeWithText("10:58").assertIsDisplayed()
        back()
        assertOn("شحنة")
    }

    @Test
    fun afterTheBedtimeTheShortestComesFirst() {
        itIs(1, 10)
        open()
        rule.onNodeWithText("فات وقت نومك").assertIsDisplayed()
        assertOn("شحنة")
        press("UU")
        assertOn("مغسلة الكون")
        press("U")
        rule.onNodeWithTag("bed").assertIsFocused().assert(hasContentDescription("متى تنام؟"))
        press("L")
        assertBed("1:30")
        shoot("tonight-tv-past")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun inEnglishTimeRunsToTheRight() {
        open()
        rule.onNodeWithText("12 titles end before your bedtime").assertIsDisplayed()
        press("D")
        assertOn("كامينانديس")
        press("R")
        assertOn("2 episodes")
        shoot("tonight-tv-english")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhoneTheBedtimeIsALineToDrag() {
        open()
        rule.onNodeWithText("اسحب خط النوم للأعلى أو للأسفل").assertIsDisplayed()
        shoot("tonight-phone-home")
        rule.onNodeWithContentDescription("أنام 11:30").performTouchInput { swipe(center, center.copy(y = center.y - 330f), 600) }
        rule.waitForIdle()
        rule.onNodeWithText("3 عناوين تنتهي قبل نومك").assertIsDisplayed()
        shoot("tonight-phone-earlier")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aBannerOpensWhatItIs() {
        open()
        rule.onNodeWithContentDescription("رعب الجنيات", substring = true).performClick()
        rule.onNodeWithText("تشغيل").assertIsDisplayed()
        shoot("tonight-phone-sheet", dialog = true)
        rule.onNodeWithText("تشغيل").performClick()
        assertEquals(listOf("رعب الجنيات"), played)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theBedtimeCanBeSetExactly() {
        open()
        rule.onNodeWithContentDescription("أنام 11:30").performClick()
        rule.onNodeWithText("وقت النوم").assertIsDisplayed()
        fun quarter(time: String) = rule.onNode(hasText(time) and hasAnyAncestor(isDialog()))
        quarter("11:30").assertIsSelected()
        quarter("12:00").performClick()
        rule.waitForIdle()
        quarter("12:00").assertIsSelected()
        shoot("tonight-phone-picker", dialog = true)
        rule.onNodeWithText("حفظ").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("أنام 12:00").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aTitleOnAPhone() {
        open()
        openPage(Sample.sintel)
        rule.onNodeWithText("10:58").assertIsDisplayed()
        shoot("tonight-phone-title")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun afterTheBedtimeOnAPhone() {
        itIs(1, 10)
        open()
        rule.onNodeWithText("متى تنام؟").assertIsDisplayed()
        shoot("tonight-phone-past")
    }

    @Test
    @Config(qualifiers = "ar-w1280dp-h800dp-land-xhdpi")
    fun onATablet() {
        open()
        shoot("tonight-tablet-home")
        openPage(Sample.sintel)
        shoot("tonight-tablet-title")
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-land-xhdpi")
    fun onAPhoneOnItsSide() {
        open()
        shoot("tonight-side-home")
        openPage(Sample.sintel)
        shoot("tonight-side-title")
    }

    @Test
    fun anEmptyEveningLeadsToTheLibraries() {
        val endless = Sample.spring.copy(runtimeMs = null)
        ScreenCache.put("home", Sample.home.copy(resume = emptyList(), nextUp = emptyList(), latest = listOf(Sample.films to listOf(endless)), favorites = emptyList()))
        open()
        rule.onNodeWithText("لا عناوين معروفة المدة بعد").assertIsDisplayed()
        press("O")
        assertTrue(stack.top == Route.Libraries)
    }
}
