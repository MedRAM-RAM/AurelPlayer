package com.medram.aurelplayer

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assert
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.SampleLibrary as Sample
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.ScreenCache
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TV)
class StageLookTest : LookTest(Look.STAGE) {
    @Test fun actorsRtl() = actors("rtl")
    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi")
    fun actorsLtr() = actors("ltr")

    private fun actors(suffix: String) {
        val bios = listOf("A director and visual effects artist working in animation and short films.", "An animator working on the studio’s short films.")
        Sample.charge.people.take(2).forEachIndexed { i, actor ->
            com.medram.aurelplayer.ui.screens.ScreenCache.put("item:${actor.id}", Sample.charge.copy(id = actor.id, name = actor.name, overview = bios[i]))
        }
        open()
        openPage(Sample.charge)
        standOn(Sample.charge.people.first().name)
        rule.onNodeWithText(bios.first()).assertIsDisplayed()
        shoot("actors-$suffix")
        press(if (suffix == "rtl") "L" else "R")
        rule.onNodeWithText(bios.last()).assertIsDisplayed()
        press("D")
    }

    private fun rows() = rule.onNodeWithTag("rows")
    private fun assertOn(name: String) = rows().assertIsFocused().assert(hasContentDescription(name, substring = true))

    @Test
    @Config(qualifiers = TV)
    fun backOpensTheBar() = assertBackOpensTheBar()

    /** The edges are the screen's: the right one is where an Arabic row starts, the left one where it ends. */
    @Test fun aBarOnTheRightIsReachedFromTheStartOfAnArabicRow() {
        open(AppParts(tvBar = AppParts.TvBar.RIGHT))
        press("R")
        rule.onNodeWithText("الرئيسية").assertIsFocused()
        shoot("stage-tv-bar-right")
        press("L")
        rule.onNodeWithTag("rows").assertIsFocused()
    }

    @Test fun aBarOnTheLeftIsReachedFromTheEndOfAnArabicRow() {
        open(AppParts(tvBar = AppParts.TvBar.LEFT))
        press("LLLL")
        assertOn("كامينانديس")
        press("L")
        rule.onNodeWithText("الرئيسية").assertIsFocused()
        shoot("stage-tv-bar-left")
        press("R")
        assertOn("كامينانديس")
    }

    @Test fun fixedAcrossPages() = persistentBar()

    @Test fun fixedOnTheRightToo() = persistentBar(AppParts.TvBar.RIGHT)

    @Test fun fixedOnTheLeftToo() = persistentBar(AppParts.TvBar.LEFT)

    @Test
    fun theFocusedPostersPictureFillsTheScreenAndGrowsIntoItsPage() {
        open()
        assertOn("متابعة المشاهدة, شحنة")
        shoot("stage-tv-home")
        press("L")
        assertOn("سينتل")
        shoot("stage-tv-second")
        press("O")
        rule.onNodeWithContentDescription("متابعة من 41:18").assertIsDisplayed().assertIsFocused()
        shoot("stage-tv-title")
        press("O")
        assertEquals(listOf("سينتل"), played)
        back()
        assertOn("سينتل")
    }

    @Test
    fun theEndsOfARowStopTheFocusAndEachRowKeepsItsPlace() {
        open(AppParts(tvBar = AppParts.TvBar.TOP))
        press("R")
        assertOn("شحنة")
        press("LLLLLLLL")
        assertOn("كامينانديس")
        shoot("stage-tv-row-end")
        press("D")
        assertOn("أُضيف حديثًا")
        press("LLL")
        shoot("stage-tv-second-row")
        press("DD")
        shoot("stage-tv-lower")
        press("DDDD")
        shoot("stage-tv-last-row")
        press("UUUUUUU")
        rule.onNodeWithText("الرئيسية").assertIsFocused()
        press("D")
        assertOn("كامينانديس")
    }

    @Test
    fun browsingSeasonsWithTheRemoteKeepsTheOriginalEpisode() {
        val second = Sample.season.copy(id = UUID.randomUUID(), name = "الموسم 2", index = 2)
        val other = Sample.episodes.first().copy(id = UUID.randomUUID(), seasonId = second.id, parentIndex = 2, played = false)
        ScreenCache.put("seasons:${Sample.llama.id}", listOf(Sample.season, second))
        ScreenCache.put("episodes:${Sample.llama.id}:${second.id}", listOf(other))
        open()
        openPage(Sample.episodes[1])
        rule.onNodeWithText(Sample.season.name).assertIsSelected()
        standOn(second.name)
        press("O")
        rule.onNodeWithText(second.name).assertIsSelected()
        press("UU")
        rule.onNodeWithContentDescription("من 14:00", substring = true).assertIsFocused()
        press("O")
        assertEquals(listOf(Sample.episodes[1].name), played)
    }

    /** The places at the top lie over the picture; the page itself begins at the screen's edge. */
    @Test
    fun aTitlesPictureReachesTheTopOfTheScreen() {
        open(AppParts(tvBar = AppParts.TvBar.TOP))
        openPage(Sample.sintel)
        assertEquals(0f, rule.onNodeWithTag("layout-COVER").getUnclippedBoundsInRoot().top.value, 0.5f)
    }

    @Test
    fun aSeriesOpensItsEpisodesBelow() = assertSeriesPage("stage")

    @Test
    @Config(qualifiers = PHONE)
    fun aTappedPosterOpensAPanelUnderItsRow() {
        open()
        rule.onNodeWithText("متابعة").assertDoesNotExist()
        shoot("stage-phone-home")
        rule.onNodeWithText("الأفلام").performClick()
        // Below the large picture the lower rows are reached by scrolling.
        rule.onNodeWithContentDescription("العميل 327").performScrollTo().performClick()
        rule.onNodeWithText("عميل سري", substring = true).assertExists()
        shoot("stage-phone-panel")
        // The poster, not the panel below it, which carries the same name.
        rule.onNode(hasContentDescription("العميل 327") and isSelected()).performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("عميل سري", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aTitleOnAPhone() {
        open()
        openPage(Sample.sintel)
        rule.onNodeWithContentDescription("متابعة من 41:18").assertIsDisplayed().performClick()
        assertEquals(listOf("سينتل"), played)
        shoot("stage-phone-title")
        rule.runOnIdle { stack.push(Route.Detail(Sample.llama.id.toString())) }
        shoot("stage-phone-series")
    }

    @Test
    @Config(qualifiers = "ar-w1280dp-h800dp-land-xhdpi")
    fun aTabletGetsMoreColumns() {
        open()
        rule.onNodeWithContentDescription("ارتجال").performClick()
        shoot("stage-tablet-home")
        openPage(Sample.llama)
        shoot("stage-tablet-title")
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-land-xhdpi")
    fun aPhoneOnItsSideHasOneRowOnTop() {
        open()
        rule.onNodeWithText("New").assertExists()
        shoot("stage-phone-side")
    }
}
