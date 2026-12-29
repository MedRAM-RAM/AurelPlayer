package com.medram.aurelplayer

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.activity.ComponentDialog
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.ui.Route
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TitleMenuTest : LookTest(Look.STAGE) {
    private fun menu(of: Item = SampleLibrary.charge) {
        open()
        openPage(of)
        rule.onNodeWithContentDescription("المزيد").performClick()
        rule.waitForIdle()
    }

    /** Back on the remote, as the window itself gets it. */
    private fun backInWindow() {
        rule.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    /** By the remote from Play: down to the row of choices, then along it to the last one. */
    private fun more() {
        press("D")
        val more = rule.onNodeWithContentDescription("المزيد")
        var steps = 0
        while (steps++ < 6 && !more.fetchSemanticsNode().config.getOrElse(SemanticsProperties.Focused) { false }) press("L")
        more.assertIsFocused()
        press("O")
    }

    private fun choose(text: String) {
        rule.onNodeWithText(text).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test
    fun playsTheFileAndTheTracksThatWerePicked() {
        menu()
        shoot("menu-phone", dialog = true)
        choose("الملف والصوت والترجمة")
        choose("1080p")
        // Another file has other tracks, so what was picked of the first one is gone with it.
        rule.onNodeWithText("English - PGSSUB").assertDoesNotExist()
        choose("4K HDR")
        choose("العربية - AAC - Stereo")
        choose("بلا ترجمة")
        shoot("menu-tracks-phone", dialog = true)
        rule.onNodeWithText("تشغيل").performClick()
        rule.runOnIdle { assertEquals(listOf("شحنة ${Picks("a", 1, Picks.NO_SUBTITLE)}"), played) }
        rule.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun genresAndStudiosOpenTheirOwnPage() {
        menu()
        choose("النوع والاستوديو")
        shoot("menu-browse-phone", dialog = true)
        choose("Blender Studio")
        rule.runOnIdle { assertEquals(Route.Listing("Blender Studio", studio = true), stack.top) }
    }

    @Test
    fun showsWhatTheServerKnowsOfEveryFile() {
        menu()
        choose("معلومات الملف")
        rule.onNodeWithText("23.6 Mbps", substring = true).assertIsDisplayed()
        shoot("menu-file-phone", dialog = true)
    }

    @Test
    @Config(qualifiers = TV)
    fun backLeadsToTheMenuBeforeItClosesAndTheRemoteStaysWhereItWas() {
        open()
        openPage(SampleLibrary.charge)
        more()
        rule.onNode(isDialog()).assertIsDisplayed()
        shoot("menu-tv", dialog = true)
        rule.onNodeWithText("تشغيل على جهاز آخر").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText("الملف والصوت والترجمة").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        rule.onNodeWithText("4K HDR").assertIsFocused()
        shoot("menu-tracks-tv", dialog = true)
        backInWindow()
        rule.onNodeWithText("الملف والصوت والترجمة").assertIsFocused()
        backInWindow()
        rule.onNode(isDialog()).assertDoesNotExist()
        rule.runOnIdle { assertEquals(Route.Detail(SampleLibrary.charge.id.toString()), stack.top) }
    }

    @Test
    @Config(qualifiers = TV)
    fun deletingAsksFirstAndStartsOnTheWayOut() {
        open()
        openPage(SampleLibrary.charge)
        more()
        rule.onNodeWithText("حذف من الخادم").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("إلغاء").assertIsFocused()
        rule.onNode(hasText("شحنة", substring = true) and hasText("نهائيًا", substring = true)).assertIsDisplayed()
        shoot("menu-delete-tv", dialog = true)
    }

    @Test
    fun anAdministratorChangesTheTitleOnTheServer() {
        menu()
        choose("تعديل على الخادم")
        shoot("menu-edit-phone", dialog = true)
        choose("تعديل البيانات")
        rule.runOnIdle { assertEquals(Route.Edit(SampleLibrary.charge.id.toString(), SampleLibrary.charge.name), stack.top) }
    }

    @Test
    fun subtitlesAreLookedForFromTheTitle() {
        menu()
        choose("الترجمات: بحث وإضافة")
        rule.runOnIdle { assertEquals(Route.Subtitles(SampleLibrary.charge.id.toString(), SampleLibrary.charge.name), stack.top) }
    }
}
