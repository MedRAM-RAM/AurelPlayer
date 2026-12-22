package com.medram.aurelplayer

import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.Rows
import com.medram.aurelplayer.ui.screens.ScreenCache
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Recommended and coming titles on the home page, with every other row hidden and the viewer's own order. */
@Config(sdk = [35], qualifiers = TV)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class HomeMoreTest(look: Look, private val name: String, private val toUpcoming: String) : LookTest(look) {
    private fun arranged() {
        ScreenCache.put("more:${listOf(Rows.BECAUSE, Rows.SUGGESTED, Rows.UPCOMING)}", SampleLibrary.more)
        val hidden = listOf(Rows.RESUME, Rows.RECENT, SampleLibrary.films.id.toString(), SampleLibrary.shows.id.toString()).map { "-$it" }
        runBlocking { ApplicationProvider.getApplicationContext<AurelApp>().settings.updateUi { it.copy(rows = listOf(Rows.SUGGESTED, Rows.BECAUSE, Rows.UPCOMING) + hidden) } }
        open()
    }

    @Test
    fun onTelevision() {
        arranged()
        shoot("more-$name-tv-1")
        press("D")
        shoot("more-$name-tv-2")
        press(toUpcoming)
        shoot("more-$name-tv-3")
        // It cannot be played yet; its series can be read about.
        press("O")
        rule.runOnIdle {
            assertEquals(emptyList<String>(), played)
            assertEquals(Route.Detail(SampleLibrary.llama.id.toString(), SampleLibrary.season.id.toString()), stack.top)
        }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone() {
        arranged()
        shoot("more-$name-phone-1")
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f, durationMillis = 400) }
        shoot("more-$name-phone-2")
    }
}

@RunWith(AndroidJUnit4::class) class StageMoreTest : HomeMoreTest(Look.STAGE, "stage", "DD")
@RunWith(AndroidJUnit4::class) class WallMoreTest : HomeMoreTest(Look.WALL, "wall", "DD")
@RunWith(AndroidJUnit4::class) class IndexMoreTest : HomeMoreTest(Look.INDEX, "index", "LLL")
