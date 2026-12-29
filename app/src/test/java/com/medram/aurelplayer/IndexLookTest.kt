package com.medram.aurelplayer

import com.medram.aurelplayer.core.AppParts
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.SampleLibrary as Sample
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Route
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TV)
class IndexLookTest : LookTest(Look.INDEX) {
    private fun assertOn(name: String) = rule.onNodeWithTag("rows").assertIsFocused().assert(hasContentDescription(name, substring = true))

    @Test
    @Config(qualifiers = TV)
    fun backOpensTheBar() = assertBackOpensTheBar()

    @Test fun fixedAcrossPages() = persistentBar()

    @Test
    fun theBlurredPictureStandsBehindTheTelevisionsPages() {
        open(parts = AppParts(blur = true))
        shoot("index-blur-tv-home")
        press("DD")
        assertOn("دموع من فولاذ")
        openPage(Sample.sintel)
        shoot("index-blur-tv-title")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theBlurredPictureGoesOnBehindTheBar() {
        open(parts = AppParts(blur = true))
        shoot("index-blur-phone-home")
        openPage(Sample.sintel)
        shoot("index-blur-phone-title")
        rule.runOnIdle { stack.selectTab(Route.Libraries) }
        rule.waitForIdle()
        shoot("index-blur-phone-libraries")
    }

    @Test
    fun theRemoteWalksTheNamesAndTheirLists() {
        open()
        assertOn("تابع, شحنة")
        shoot("index-tv-home")
        press("DD")
        assertOn("دموع من فولاذ")
        press("LL")
        assertOn("الأفلام, التفرّد")
        rule.onNodeWithText("الأفلام").assertIsSelected()
        press("DDDD")
        shoot("index-tv-films")
        press("DDDDDDDD")
        shoot("index-tv-end")
        press("RR")
        assertOn("دموع من فولاذ")
        press("UUU")
        rule.onNodeWithText("البحث").assertIsFocused()
        shoot("index-tv-top")
        press("D")
        assertOn("شحنة")
    }

    @Test
    fun aTitleOpensBesideItsPictureAndComesBackToItsName() {
        open()
        press("DO")
        rule.onNodeWithText("متابعة من 41:18").assertIsDisplayed().assertIsFocused()
        shoot("index-tv-title")
        press("O")
        assertEquals(listOf("سينتل"), played)
        back()
        assertOn("سينتل")
    }

    @Test
    fun aSeriesHasItsEpisodesAsNames() {
        open()
        openPage(Sample.llama)
        shoot("index-tv-series")
        press("DDDDD")
        assertOn("الموسم 1, 2. طريق الجنوب")
        shoot("index-tv-episodes")
        press("DO")
        assertEquals(listOf("السياج"), played)
        press("L")
        assertOn("أعمال مشابهة")
        press("U")
        rule.onNodeWithText("من 14:00", substring = true).assertIsFocused()
        press("U")
        rule.onNodeWithText("Colin Levy").assertIsFocused()
        shoot("index-tv-cast")
        press("D")
        rule.onNodeWithText("من 14:00", substring = true).assertIsDisplayed().assertIsFocused()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aFingerScrollsTheNames() {
        open()
        rule.onNodeWithText("باقي 40 د").assertIsDisplayed()
        shoot("index-phone-home")
        rule.onNodeWithText("متابعة").performClick()
        assertEquals(listOf(Sample.charge.name), played)
        assertEquals(Route.Home, stack.top)
        rule.onNodeWithText("سينتل").performClick()
        rule.onNodeWithText("باقي 1 س 17 د").assertIsDisplayed()
        rule.onNodeWithText("الأفلام").performClick().assertIsSelected()
        rule.waitForIdle()
        rule.onNodeWithText("رعب الجنيات").performTouchInput { swipeUp(startY = centerY, endY = centerY - 300f, durationMillis = 600) }
        rule.waitForIdle()
        shoot("index-phone-films")
        rule.onNodeWithText("العميل 327").performClick()
        rule.onNodeWithText("العميل 327").performClick()
        assertEquals(Route.Detail(Sample.agent.id.toString()), stack.top)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aTitleOnAPhone() {
        open()
        openPage(Sample.sintel)
        rule.onNodeWithText("متابعة من 41:18").assertIsDisplayed()
        shoot("index-phone-title")
        rule.runOnIdle { stack.push(Route.Detail(Sample.llama.id.toString())) }
        shoot("index-phone-series")
        back()
        back()
        rule.onNodeWithText("شحنة").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ar-w1280dp-h800dp-land-xhdpi")
    fun aTabletShowsTheSameByTouch() {
        open()
        rule.onNodeWithText("سينتل").performClick()
        shoot("index-tablet-home")
        rule.onNodeWithText("سينتل").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("أعمال مشابهة").performClick()
        shoot("index-tablet-similar")
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-land-xhdpi")
    fun aPhoneOnItsSide() {
        open()
        shoot("index-phone-side")
        openPage(Sample.sintel)
        rule.onNodeWithText("Resume from 41:18").assertIsDisplayed()
        shoot("index-phone-side-title")
    }
}
