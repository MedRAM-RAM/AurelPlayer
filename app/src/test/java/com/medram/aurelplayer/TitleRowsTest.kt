package com.medram.aurelplayer

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.ScreenCache
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What a title page has besides the title: the rest of its collection, extras, and episodes the library lacks. */
@Config(sdk = [35], qualifiers = TV)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class TitleRowsTest(look: Look, private val name: String, private val toEpisodes: String, private val onward: String) : LookTest(look) {
    @Test
    fun aCollectionPlaysFromWhereItWasLeft() {
        open()
        openPage(SampleLibrary.saga)
        shoot("rows-$name-tv-collection")
        press("O")
        rule.runOnIdle { assertEquals(listOf("حلم الأفيال of 5"), played) }
    }

    @Test
    fun theRestOfTheCollectionAndTheExtrasStandBelowATitle() {
        open()
        openPage(SampleLibrary.charge)
        press(toEpisodes)
        shoot("rows-$name-tv-below")
    }

    @Test
    fun anEpisodeTheLibraryLacksShowsItsDay() {
        missing()
        open()
        openPage(SampleLibrary.llama)
        press(toEpisodes + onward)
        shoot("rows-$name-tv-missing")
        // It cannot be played, and it has no page of its own.
        press("O")
        rule.runOnIdle {
            assertEquals(emptyList<String>(), played)
            assertEquals(Route.Detail(SampleLibrary.llama.id.toString()), stack.top)
        }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone() {
        missing()
        open()
        openPage(SampleLibrary.saga)
        rule.onNodeWithText("تشغيل الكل").performClick()
        rule.runOnIdle { assertEquals(listOf("حلم الأفيال of 5"), played) }
        shoot("rows-$name-phone-collection")
        openPage(SampleLibrary.charge)
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 400) }
        shoot("rows-$name-phone-below")
        openPage(SampleLibrary.llama)
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 400) }
        shoot("rows-$name-phone-missing")
    }

    private fun missing() = with(SampleLibrary) {
        val coming = episodes[3].copy(missing = true, since = LocalDate.now().plusDays(3).toEpochDay(), positionMs = 0, played = false)
        ScreenCache.put("episodes:${llama.id}:${season.id}", episodes.take(3) + coming)
    }
}

@RunWith(AndroidJUnit4::class) class StageRowsTest : TitleRowsTest(Look.STAGE, "stage", "D", "LL")
@RunWith(AndroidJUnit4::class) class WallRowsTest : TitleRowsTest(Look.WALL, "wall", "DDDDD", "LL")
@RunWith(AndroidJUnit4::class) class IndexRowsTest : TitleRowsTest(Look.INDEX, "index", "DDDDD", "DD")
@RunWith(AndroidJUnit4::class) class TonightRowsTest : TitleRowsTest(Look.TONIGHT, "tonight", "D", "LL")
