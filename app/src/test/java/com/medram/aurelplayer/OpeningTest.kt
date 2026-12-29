package com.medram.aurelplayer

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.ui.Film
import com.medram.aurelplayer.ui.Opening
import com.medram.aurelplayer.ui.OpeningState
import com.medram.aurelplayer.ui.rememberFilm
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The play button that unfolds into the house, and the way through it. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ar-w390dp-h844dp-xhdpi")
class OpeningTest {
    @get:Rule val rule = createComposeRule()

    private var built = 0

    @Composable
    private fun App() {
        remember { built++ }
        Box(Modifier.fillMaxSize().background(Color.Blue)) { Text("the app") }
    }

    private fun play(state: OpeningState) {
        rule.mainClock.autoAdvance = false
        rule.setContent { Opening(state) { App() } }
    }

    private fun color(x: Float, y: Float) = rule.onRoot().captureToImage().asAndroidBitmap().let { it.getPixel((it.width * x).toInt(), (it.height * y).toInt()) }

    @Test
    fun theAppComesWhenTheHouseStandsAndStaysWhenItIsOver() {
        val state = OpeningState(true)
        play(state)
        rule.mainClock.advanceTimeBy(600)
        assertFalse("nothing is put together while something moves", state.ready)
        rule.mainClock.advanceTimeBy(Film.STANDS.toLong() - 500)
        assertTrue(state.ready)
        assertEquals("the app is behind, not in sight", 0f, state.into)
        rule.mainClock.advanceTimeBy(1_000)
        assertTrue(state.over)
        rule.onNodeWithText("the app").assertIsDisplayed()
        assertEquals("the app is not put together a second time", 1, built)
        assertEquals(android.graphics.Color.BLUE, color(0.5f, 0.5f))
    }

    @Test
    fun aTapCutsItShort() {
        val state = OpeningState(true)
        play(state)
        rule.mainClock.advanceTimeBy(200)
        rule.onRoot().performTouchInput { click() }
        rule.mainClock.advanceTimeBy(600)
        assertTrue(state.over)
    }

    @Test
    fun withoutItTheAppIsThereAtOnce() {
        play(OpeningState(false))
        rule.onNodeWithText("the app").assertIsDisplayed()
    }

    @Test
    fun itRunsOnceAndOnlyFromTheLauncher() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<AurelApp>()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        fun afresh(intent: Intent) = AurelApp::class.java.getDeclaredField("opened").apply { isAccessible = true }.setBoolean(app, false).let { app.opens(intent) }
        assertTrue(afresh(launcher))
        assertFalse("once is enough", app.opens(launcher))
        assertFalse("a note leads somewhere", afresh(Intent(launcher).putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)))
        assertFalse("so does another app", afresh(Intent("com.medram.aurelplayer.action.WATCH")))
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertFalse("this device moves nothing", afresh(launcher))
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        app.settings.updateUi { it.copy(app = it.app.copy(living = false)) }
        while (app.ui.value.app.living) Thread.sleep(10)
        assertFalse("switched off", afresh(launcher))
    }

    @Test fun picturesOnAPhone() = pictures("phone")

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp-land-television-xhdpi")
    fun picturesOnATelevision() = pictures("tv")

    /** With SHOT_DIR set, some of the pictures; with FILM set too, all of them, going into a home page drawn before. */
    private fun pictures(name: String) {
        var at by mutableStateOf(0f to 0f)
        val home = System.getenv("FILM")?.let { BitmapFactory.decodeFile(File(it, "home-$name.png").path) }
        rule.setContent {
            Box(Modifier.fillMaxSize().background(Color(0xFF09090B))) {
                if (home != null && at.second > 0) Image(home.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { with(OpeningState.Companion) { behind(at.second) } }, contentScale = ContentScale.FillBounds)
                val film = rememberFilm()
                Canvas(Modifier.fillMaxSize()) { with(film) { picture(at.first, at.second) } }
            }
        }
        // The button stands in the middle, where the system drew it before.
        val b = rule.onRoot().captureToImage().asAndroidBitmap()
        assertTrue("gold in the middle", android.graphics.Color.red(b.getPixel(b.width / 2, b.height / 2)) > 220)
        at = Film.STANDS to 0f
        rule.waitForIdle()
        assertTrue("an opening in the house", android.graphics.Color.red(color(0.5f, 0.5f)) < 80)
        val out = System.getenv("SHOT_DIR")?.let { File(it).resolve(if (home == null) "out" else "film") }?.apply { mkdirs() } ?: return
        val times = if (home != null) {
            val step = 1000f / 60
            generateSequence(0f) { it + step }.takeWhile { it < Film.STANDS }.map { it to 0f } + List(14) { Film.STANDS to 0f } +
                generateSequence(step) { it + step }.takeWhile { it < Film.THROUGH }.map { Film.STANDS to it / Film.THROUGH }
        } else (listOf(0f, 200f, 320f, 440f, 560f, 700f, 900f).map { it to 0f } + listOf(0.2f, 0.45f, 0.7f).map { Film.STANDS to it }).asSequence()
        times.forEachIndexed { i, t ->
            at = t
            rule.waitForIdle()
            out.resolve("film-$name-${i.toString().padStart(3, '0')}.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
