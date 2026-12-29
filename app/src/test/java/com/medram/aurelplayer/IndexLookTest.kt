package com.medram.aurelplayer

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.SampleLibrary as Sample
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.AppParts.TvBar
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.Slices
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TV)
class IndexLookTest : LookTest(Look.INDEX) {
    private fun assertOn(name: String) = rule.onNodeWithTag("rows").assertIsFocused().assert(hasContentDescription(name, substring = true))

    private fun shaped(index: AppParts.Index) = AppParts(index = index)

    /** The picture and the logo of a title carry no text of their own; its button says its name. */
    private fun named(name: String) = rule.onNodeWithContentDescription(name)

    /** A shut strip shows only its upper edge. */
    private fun tap(name: String) = named(name).performTouchInput { click(Offset(centerX, 12f)) }

    @Test fun backOpensTheBar() = assertBackOpensTheBar()

    @Test fun fixedAcrossPages() = persistentBar()

    @Test fun fixedAtTheTopToo() = persistentBar(TvBar.TOP)

    /** The line of facts, whose numbers stay with their units. */
    private fun says(text: String) = rule.onNode(SemanticsMatcher("says $text") { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text in it.text.replace('\u00a0', ' ').replace(Regex("[\u2066-\u2069]"), "") } })

    private fun walk(form: AppParts.Index) {
        val across = form == AppParts.Index.SLICES
        // Beside each other the titles go left and right, and the lists up and down.
        val on = if (across) "L" else "D"
        val list = if (across) "D" else "L"
        val name = form.name.lowercase()
        open(shaped(form))
        assertOn("تابع, شحنة")
        shoot("index-$name-tv")
        press(on + on)
        assertOn("دموع من فولاذ")
        press(list + list)
        assertOn("الأفلام, التفرّد")
        rule.onNodeWithText("الأفلام").assertIsSelected()
        press(on.repeat(4))
        shoot("index-$name-tv-films")
        press(on.repeat(7))
        assertOn("شحنة")
        shoot("index-$name-tv-end")
        press(if (across) "UU" else "RR")
        assertOn("دموع من فولاذ")
    }

    @Test fun theRemoteWalksTheLogos() = walk(AppParts.Index.LOGOS)

    @Test fun theRemoteWalksTheSlices() = walk(AppParts.Index.SLICES)

    @Test fun theRemoteWalksTheReels() = walk(AppParts.Index.REELS)

    @Test
    fun belowTheLastTitleIsTheBar() {
        open()
        press("DDDDD")
        rule.onNodeWithText("الرئيسية").assertIsFocused()
        shoot("index-tv-bar")
        press("L")
        rule.onNodeWithText("البحث").assertIsFocused()
        press("U")
        rule.onNodeWithTag("rows").assertIsFocused()
    }

    @Test
    fun aTitleOpensAndComesBackToItsName() {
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
    fun aSeriesOpensItsEpisodesBelow() = assertSeriesPage("index")

    private fun turn(form: AppParts.Index) {
        val name = form.name.lowercase()
        open(shaped(form))
        shoot("index-$name-phone")
        says("باقي 40 د").assertIsDisplayed()
        tap("سينتل")
        says("باقي 1 س 17 د").assertIsDisplayed()
        assertEquals("the first tap only turns to it", Route.Home, stack.top)
        rule.onNodeWithText("الأفلام").performClick().assertIsSelected()
        rule.waitForIdle()
        named("التفرّد").performTouchInput { swipeUp(startY = centerY, endY = centerY - 420f, durationMillis = 700) }
        rule.waitForIdle()
        shoot("index-$name-phone-films")
        tap("رعب الجنيات")
        rule.waitForIdle()
        tap("العميل 327")
        rule.waitForIdle()
        tap("العميل 327")
        assertEquals(Route.Detail(Sample.agent.id.toString()), stack.top)
    }

    @Test @Config(qualifiers = PHONE) fun aFingerTurnsTheLogos() = turn(AppParts.Index.LOGOS)

    @Test @Config(qualifiers = PHONE) fun aFingerTurnsTheSlices() = turn(AppParts.Index.SLICES)

    @Test @Config(qualifiers = PHONE) fun aFingerTurnsTheReels() = turn(AppParts.Index.REELS)

    @Test
    @Config(qualifiers = PHONE)
    fun aFlickGoesOnAndRestsOnATitle() {
        open()
        rule.onNodeWithText("الأفلام").performClick()
        rule.waitForIdle()
        named("التفرّد").performTouchInput { swipeUp(startY = centerY, endY = centerY - 400f, durationMillis = 90) }
        rule.waitForIdle()
        val opened = listOf(Sample.wingIt, Sample.fright, Sample.agent, Sample.coffee, Sample.elephants, Sample.bunny, Sample.spring, Sample.hero, Sample.steel, Sample.sintel, Sample.charge)
        val shown = opened.filter { rule.onAllNodesWithText("${it.year}", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("it stands between two titles", shown.isNotEmpty())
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
        named("شحنة").assertIsDisplayed()
    }

    private fun byTouch(name: String) {
        val form = mutableStateOf(AppParts.Index.LOGOS)
        open { shaped(form.value) }
        tap("سينتل")
        for (f in AppParts.Index.entries) {
            rule.runOnIdle { form.value = f }
            rule.waitForIdle()
            named("سينتل").assertIsDisplayed()
            shoot("index-$name-${f.name.lowercase()}")
        }
    }

    @Test
    @Config(qualifiers = "ar-w1280dp-h800dp-land-xhdpi")
    fun aTabletShowsTheSameByTouch() = byTouch("tablet")

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun aPhoneOnItsSide() = byTouch("side")
}

/** The arithmetic of the open strip among the shut ones. */
class SlicesTest {
    private fun check(slices: Slices) {
        var at = 0f
        while (at <= slices.count - 1) {
            for (n in 1 until slices.count) assertEquals("no hole and no overlap at $at", slices.from(n - 1, at) + slices.long(n - 1, at) + slices.gap, slices.from(n, at), 0.01f)
            assertTrue("a hole at the start at $at", slices.from(0, at) <= 0.01f)
            val last = slices.count - 1
            assertTrue("a hole at the end at $at", slices.from(last, at) + slices.long(last, at) >= slices.view - 0.01f)
            at += 0.125f
        }
    }

    @Test
    fun theStripsFillTheScreenWhereverItStands() {
        for (count in listOf(2, 3, 7, 13, 60)) { check(Slices(674f, 352f, 84f, 3f, count)); check(Slices(960f, 540f, 62f, 4f, count)) }
        assertEquals("a single title has it all", 674f, Slices(674f, 352f, 84f, 3f, 1).long(0, 0f), 0f)
    }
}
