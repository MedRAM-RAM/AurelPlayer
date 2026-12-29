package com.medram.aurelplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class WallLookTest : LookTest(Look.WALL) {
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
        press("U")
        rule.onNodeWithText(bios.first()).assertIsDisplayed()
        shoot("actors-$suffix")
        press(if (suffix == "rtl") "L" else "R")
        rule.onNodeWithText(bios.last()).assertIsDisplayed()
        press("D")
    }

    private fun wall() = rule.onNodeWithTag("rows")
    private fun assertOn(name: String) = wall().assertIsFocused().assert(hasContentDescription(name, substring = true))

    @Test
    @Config(qualifiers = TV)
    fun backOpensTheBar() = assertBackOpensTheBar()

    @Test fun sideBarOpensAtTheStartOfAnArabicRow() {
        open(parts = AppParts(tvBar = AppParts.TvBar.SIDE))
        press("R")
        rule.onNodeWithText("البحث").assertIsFocused()
        press("L")
        rule.onNodeWithTag("rows").assertIsFocused()
    }

    @Test fun floatingBarReturnsToContentWithUp() {
        open(parts = AppParts(tvBar = AppParts.TvBar.FLOATING))
        pressBack()
        rule.onNodeWithText("البحث").assertIsFocused()
        press("U")
        rule.onNodeWithTag("rows").assertIsFocused()
    }

    @Test fun fixedAcrossPages() = persistentBar()

    @Test
    fun theFocusedPosterOpensInPlaceAndGrowsIntoItsPage() {
        open()
        assertOn("متابعة المشاهدة, شحنة")
        shoot("wall-tv-home")
        press("L")
        assertOn("سينتل")
        shoot("wall-tv-second")
        press("O")
        rule.onNodeWithText("متابعة من 41:18").assertIsDisplayed().assertIsFocused()
        shoot("wall-tv-title")
        press("O")
        assertEquals(listOf("سينتل"), played)
        back()
        assertOn("سينتل")
    }

    @Test
    fun theEndsOfARowStopTheFocusAndEachRowKeepsItsPlace() {
        open()
        press("R")
        assertOn("شحنة")
        press("LLLLLLLL")
        assertOn("كامينانديس")
        shoot("wall-tv-row-end")
        press("D")
        assertOn("أُضيف حديثًا")
        press("LLL")
        shoot("wall-tv-second-row")
        press("DD")
        shoot("wall-tv-lower")
        press("DDDD")
        shoot("wall-tv-last-row")
        press("UUUUUUU")
        rule.onNodeWithText("البحث").assertIsFocused()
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
        rule.onNodeWithText("المزيد").performClick()
        rule.onNodeWithText("المواسم").performClick()
        rule.onNode(hasText(Sample.season.name) and isSelected()).assertIsFocused()
        rule.press("DO", dialog = true)
        rule.onNodeWithText(second.name).assertIsDisplayed()
        rule.onNodeWithText("من 14:00", substring = true).performClick()
        assertEquals(listOf(Sample.episodes[1].name), played)
    }

    @Test
    fun aSeriesOpensItsEpisodesBelow() {
        open()
        openPage(Sample.llama)
        rule.onNodeWithText("من 14:00", substring = true).assertIsFocused()
        shoot("wall-tv-series")
        press("DDDDD")
        assertOn("الموسم 1")
        shoot("wall-tv-episodes")
        press("LO")
        assertEquals(listOf("السياج"), played)
        press("D")
        shoot("wall-tv-similar")
        press("D")
        shoot("wall-tv-cast")
        press("UUU")
        rule.onNodeWithText("من 14:00", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aTappedPosterOpensAPanelUnderItsRow() {
        open()
        rule.onNodeWithText("متابعة").assertIsDisplayed()
        shoot("wall-phone-home")
        rule.onNodeWithText("الأفلام").performClick()
        rule.onNodeWithContentDescription("العميل 327").performClick()
        rule.onNodeWithText("عميل سري", substring = true).assertExists()
        shoot("wall-phone-panel")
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
        rule.onNodeWithText("متابعة من 41:18").assertIsDisplayed().performClick()
        assertEquals(listOf("سينتل"), played)
        shoot("wall-phone-title")
        rule.runOnIdle { stack.push(Route.Detail(Sample.llama.id.toString())) }
        shoot("wall-phone-series")
    }

    @Test
    @Config(qualifiers = "ar-w1280dp-h800dp-land-xhdpi")
    fun aTabletGetsMoreColumns() {
        open()
        // The first one is on top, among the new titles beside the lead.
        rule.onAllNodesWithContentDescription("ارتجال")[1].performClick()
        shoot("wall-tablet-home")
        openPage(Sample.llama)
        shoot("wall-tablet-title")
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-land-xhdpi")
    fun aPhoneOnItsSideHasOneRowOnTop() {
        open()
        rule.onNodeWithText("New").assertExists()
        shoot("wall-phone-side")
    }
}
