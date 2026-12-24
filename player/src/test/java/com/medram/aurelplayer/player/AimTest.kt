package com.medram.aurelplayer.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.SourceSupport
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.Trickplay
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A finger on the timeline shows a place, a tap on what it shows goes there; and the lock opens only to a finger that stays. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ar-w844dp-h390dp-land-xhdpi")
class AimTest {
    @get:Rule val rule = createComposeRule()
    private val shots = System.getenv("SHOT_DIR")?.let(::File)
    private var aimed by mutableStateOf<Long?>(null)
    private val jumps = mutableListOf<Long?>()
    private var locks = 0
    private var outside = 0

    private fun state(pictured: Boolean) = PlayerUiState(
        title = "شحنة", subtitle = "2022", loading = false,
        stream = StreamInfo(
            Item(UUID(1, 1), "شحنة", ItemKind.MOVIE, year = 2022, runtimeMs = 6_000_000), "", PlayMethod.DIRECT_PLAY, "x", null, null, null, null, null, null, null, emptyList(), emptyList(), emptyList(),
            SourceSupport(true, true, null), trickplay = if (pictured) Trickplay(320, 180, 10, 10, 600, 10_000) else null,
        ),
    )

    private fun open(pictured: Boolean = true, asks: Boolean = true) = rule.setContent {
        val still = shots?.resolve("bg-sintel.jpg")?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }
        val frame = shots?.resolve("bg-charge.jpg")?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } ?: Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            MaterialTheme(darkColorScheme(primary = Color.White, onPrimary = Color.Black)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF16303A)).pointerInput(Unit) { detectTapGestures { outside++ } }) {
                    still?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Controls(
                        state = state(pictured), playing = true, position = aimed ?: 1_000_000, buffered = 2_000_000, duration = 6_000_000, pip = true, info = null, onInfo = {}, onBack = {}, onPlayPause = {},
                        onSeekBack = {}, onSeekForward = {}, onSeek = { aimed = it }, onAudio = {}, onSubtitles = {}, onOptions = {}, onLock = { locks++ }, onPip = {}, onNext = {}, onFit = {},
                        drawingInsets = WindowInsets(0), preview = { at -> if (shots == null) frame else still(at) }, previewAt = aimed, onJump = if (asks) ({ jumps += aimed; aimed = null }) else null,
                    )
                }
            }
        }
    }

    /** Another picture for each moment, so the order can be seen. */
    private fun still(at: Long): Bitmap? = listOf("spring", "charge", "hero", "sintel", "agent-327")[(at / 10_000 % 5).toInt()].let { shots?.resolve("bg-$it.jpg")?.takeIf { f -> f.isFile }?.let { f -> BitmapFactory.decodeFile(f.path) } }

    private fun shoot(name: String) {
        val out = shots?.resolve("out")?.apply { mkdirs() } ?: return
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        out.resolve("$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun drag(to: Float) = rule.onNodeWithContentDescription("موضع التشغيل").performTouchInput {
        down(Offset(width * 0.2f, centerY))
        repeat(8) { moveTo(Offset(width * (0.2f + (to - 0.2f) * (it + 1) / 8), centerY)) }
    }

    @Test
    fun whatTheFingerShowedWaitsForATap() {
        open()
        shoot("aim-none")
        drag(0.5f)
        rule.waitForIdle()
        shoot("aim-dragging")
        rule.onNodeWithTag("aim").assertIsDisplayed()
        rule.onNodeWithContentDescription("موضع التشغيل").performTouchInput { up() }
        rule.waitForIdle()
        shoot("aim-held")
        rule.runOnIdle { assertEquals(emptyList<Long?>(), jumps) }
        assertEquals(3_000_000f, aimed!!.toFloat(), 90_000f)
        rule.onNodeWithTag("aim").performClick()
        rule.runOnIdle { assertEquals(1, jumps.size) }
        rule.onNodeWithTag("aim").assertDoesNotExist()
        // The tap was for the picture, not for the screen behind it.
        assertEquals(0, outside)
    }

    @Test
    fun theMomentsBesideItAreOneTapAway() {
        open()
        rule.runOnIdle { aimed = 3_000_000 }
        rule.waitForIdle()
        for (time in listOf("49:50", "50:10")) rule.onNodeWithContentDescription(time, substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("50:10", substring = true).performClick()
        rule.waitForIdle()
        assertEquals(3_010_000L, aimed)
        assertEquals(emptyList<Long?>(), jumps)
        rule.onNodeWithContentDescription("50:20", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("moment").performClick()
        rule.runOnIdle { assertEquals(listOf<Long?>(3_010_000L), jumps) }
    }

    @Test
    fun theStripRollsAndComesToRestOnTheLastMoment() {
        open()
        rule.runOnIdle { aimed = 1_000_000 }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        repeat(12) { i ->
            rule.runOnIdle { aimed = 1_000_000L + (i + 1) * 70_000 }
            rule.mainClock.advanceTimeBy(16)
        }
        rule.mainClock.advanceTimeBy(48)
        shoot2("aim-rolling")
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        for (time in listOf("30:30", "30:50")) rule.onNodeWithContentDescription(time, substring = true).assertIsDisplayed()
    }

    @Test
    fun theFirstMomentHasNothingBeforeIt() {
        open()
        rule.runOnIdle { aimed = 0 }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("0:10", substring = true).assertIsDisplayed()
        shoot("aim-start")
    }

    @Test
    @Config(qualifiers = "ar-w390dp-h844dp-port-xhdpi")
    fun uprightTheOuterTwoLookIn() {
        open()
        rule.runOnIdle { aimed = 3_000_000 }
        shoot("aim-phone-held")
    }

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp-land-television-xhdpi")
    fun theRemoteSeesThemWithoutBeingAsked() {
        open(asks = false)
        rule.runOnIdle { aimed = 3_000_000 }
        rule.waitForIdle()
        rule.onNodeWithTag("moment").assertIsDisplayed()
        rule.onNodeWithText("انتقل إلى", substring = true).assertDoesNotExist()
        shoot("aim-tv")
    }

    @Test
    fun itStaysOnTheScreenAtBothEnds() {
        open()
        for (end in listOf(0f, 1f)) {
            rule.runOnIdle { aimed = (end * 6_000_000).toLong() }
            val all = rule.onRoot().fetchSemanticsNode().boundsInRoot
            val here = rule.onNodeWithTag("aim").fetchSemanticsNode().boundsInRoot
            assertTrue("$here", here.left >= all.left && here.right <= all.right && here.top >= 0)
        }
    }

    @Test
    @Config(qualifiers = "ar-w390dp-h844dp-port-xhdpi")
    fun withoutPicturesTheTimeAloneWaits() {
        open(pictured = false)
        shoot("aim-phone-none")
        drag(0.9f)
        rule.onNodeWithContentDescription("موضع التشغيل").performTouchInput { up() }
        rule.waitForIdle()
        shoot("aim-phone-time")
        rule.onNodeWithText("انتقل إلى", substring = true).performClick()
        rule.runOnIdle { assertEquals(1, jumps.size) }
    }

    @Test
    fun theLockStandsAtTheEdge() {
        open()
        val lock = rule.onNodeWithContentDescription("قفل الشاشة").fetchSemanticsNode().boundsInRoot
        val all = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("$lock", lock.left > all.width * 0.85f && lock.center.y in all.height * 0.35f..all.height * 0.65f)
        rule.onNodeWithContentDescription("قفل الشاشة").performClick()
        assertEquals(1, locks)
    }

    @Test
    fun theLockOpensOnlyWhenTheRingIsFull() {
        var opened = 0
        rule.setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MaterialTheme { Box(Modifier.fillMaxSize().background(Color(0xFF16303A))) { LockPlace { UnlockButton({}) { opened++ } } } } } }
        rule.mainClock.autoAdvance = false
        val lock = rule.onNodeWithContentDescription("فتح القفل")
        lock.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700)
        shoot2("unlock-half")
        lock.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1_500)
        assertEquals(0, opened)
        rule.onNodeWithText("استمر في الضغط لفتح القفل").assertIsDisplayed()
        lock.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1_300)
        lock.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(1, opened)
    }

    private fun shoot2(name: String) {
        val out = shots?.resolve("out")?.apply { mkdirs() } ?: return
        out.resolve("$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
