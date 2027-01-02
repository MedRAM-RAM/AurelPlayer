package com.medram.aurelplayer.player

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.text.Cue
import androidx.media3.ui.SubtitleView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.SourceSupport
import com.medram.aurelplayer.core.StreamInfo
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val WIDE = 16f / 9

/** Where subtitles stand: in the black below the picture held upright, between the pause button and the timeline held sideways. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ar-w844dp-h390dp-land-xhdpi")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SubtitlePlaceTest {
    @Test fun titleMakesRoomOnlyForSpeechOnItsLine() {
        val lines = listOf(Rect(300f, 300f, 660f, 340f), Rect(180f, 340f, 780f, 380f))
        assertNull(titleRoom(lines, 40f, 260f, 300f, true, 10f))
        assertNull(titleRoom(emptyList(), 40f, 310f, 338f, true, 10f))
        assertEquals(250f, titleRoom(lines, 40f, 310f, 338f, true, 10f))
        assertEquals(250f, titleRoom(lines, 920f, 310f, 338f, false, 10f))
        assertEquals(130f, titleRoom(lines, 40f, 325f, 355f, true, 10f))
    }

    @get:Rule val rule = createComposeRule()

    /** The phone in the owner's pictures: 1080 x 2400, letters of 57 pixels. */
    private fun upright(ratio: Float = WIDE, cut: Boolean = false, percent: Int = 8, band: ClosedFloatingPointRange<Float>? = null) = SubtitlePlace.of(1080, 2400, ratio, cut, 80f, percent, band, 20f)
    private fun sideways(percent: Int = 8, band: ClosedFloatingPointRange<Float>? = null) = SubtitlePlace.of(2400, 1080, WIDE, false, 80f, percent, band, 20f)

    @Test
    fun uprightTheyStandInTheMiddleOfTheBlack() {
        // The picture ends at 1503; half way to the lower edge is 1952.
        val rest = upright()
        assertEquals(1952f, rest.middle!!, 1f)
        assertEquals(0f, rest.shift)
        // A wider picture leaves more black, a 4:3 one less.
        assertEquals(1913f, upright(2.39f).middle!!, 1f)
        assertEquals(2003f, upright(4f / 3).middle!!, 1f)
        // The viewer's own margin moves them from there.
        assertEquals(1952f - 240, upright(percent = 18).middle!!, 1f)
        assertEquals(1952f + 192, upright(percent = 0).middle!!, 1f)
    }

    @Test
    fun withoutBlackTheyKeepToTheLowerEdge() {
        assertNull("filled", upright(cut = true).middle)
        assertNull("a film made upright", upright(9f / 16).middle)
        assertNull("not known yet", upright(0f).middle)
        assertNull("sideways", sideways().middle)
        assertNull("a small window", SubtitlePlace.of(600, 640, WIDE, false, 80f, 8, null, 20f).middle)
    }

    @Test
    fun uprightTheControlsPushThemOnlyWhenTheyMust() {
        assertEquals(0f, upright(band = 1300f..2060f).shift, 1f)
        // The first row at 1950: both lines end 20 above it.
        assertEquals(1950f - 20 - 80 - 1952, upright(band = 1300f..1950f).shift, 1f)
        assertEquals(1f, upright(band = 1300f..1950f).scale)
    }

    @Test
    fun sidewaysTheyGoBetweenTheButtonAndTheTimeline() {
        val p = sideways(band = 530f..775f)
        val bottom = 1080 * 0.92f + p.shift
        assertEquals(755f, bottom, 1f)
        assertEquals(1f, p.scale)
        assertTrue("the upper line is clear of the button", bottom - 160 >= 530)
        // Those that stand high because the viewer wants it so come down below the button.
        assertEquals(755f, 1080 * 0.6f + sideways(40, 530f..775f).shift, 1f)
        // Where two lines do not fit they grow smaller instead of lying on something.
        val tight = sideways(band = 610f..775f)
        assertEquals(125f / 160, tight.scale, 0.01f)
    }

    @Test
    fun withNothingInTheMiddleTheyOnlyRise() {
        assertEquals(0f, sideways(40, 0f..775f).shift)
        assertTrue(sideways(8, 0f..775f).shift < 0)
    }

    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi")
    fun onlyTheTrackSetsTheRaisedMargin() {
        var lines by mutableStateOf(1)
        rule.setContent {
            CompositionLocalProvider(LocalFreeBand provides band) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 100.dp)) {
                        Text(List(lines) { "Title" }.joinToString("\n"))
                        Box(Modifier.fillMaxWidth().height(44.dp).trackBoundary(6.dp))
                    }
                }
            }
        }
        val track = 1080f - px(100.dp + 22.dp + 3.dp)
        for (count in 1..3) {
            rule.runOnIdle { lines = count }
            rule.waitForIdle()
            val bottom = 1080 * 0.92f + sideways(band = band.range).shift
            assertEquals(1080 - track + 20f, 1080 - bottom, 0.01f)
        }
    }

    @Test fun onlyTopSignsClearTheVisibleLogo() {
        val sign = cue("sign").setLine(0.05f, Cue.LINE_TYPE_FRACTION).build()
        val number = cue("sign").setLine(0f, Cue.LINE_TYPE_NUMBER).build()
        val bottom = cue("speech").setLine(0.95f, Cue.LINE_TYPE_FRACTION).build()
        assertSame(sign, Standing.clearLogo(sign, 0f, 0.05f))
        assertSame(bottom, Standing.clearLogo(bottom, 0.2f, 0.05f))
        for (edge in listOf(0.12f, 0.2f)) for (top in listOf(sign, number)) {
            assertEquals(edge, Standing.clearLogo(top, edge, 0.05f).line, 0.001f)
        }
    }

    private fun cue(text: String) = Cue.Builder().setText(text)

    @Test
    fun theUsualPlaceIsNoPlaceOfItsOwn() {
        val srt = cue("a").build()
        assertSame(srt, Standing.plain(srt))
        val ssa = cue("a").setLine(0.95f, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_END).build()
        val vtt = cue("a").setLine(-1f, Cue.LINE_TYPE_NUMBER).build()
        listOf(ssa, vtt).forEach { assertTrue(Standing.stands(Standing.plain(it))) }
        val top = cue("a").setLine(0.08f, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START).build()
        assertSame("a sign at the top stays there", top, Standing.plain(top))
        assertTrue(!Standing.stands(top))
    }

    @Test
    fun whatIsSaidAtOnceGoesOneBelowTheOther() {
        val top = cue("sign").setLine(0.08f, Cue.LINE_TYPE_FRACTION).build()
        val out = Standing.place(listOf(cue("one").build(), top, cue("two").build()), 0.8f)
        assertEquals(listOf("sign", "one\ntwo"), out.map { it.text.toString() })
        assertEquals(0.8f, out.last().line)
        assertEquals(Cue.ANCHOR_TYPE_MIDDLE, out.last().lineAnchor)
        assertEquals(0.08f, out.first().line)
        val alone = listOf(top)
        assertSame(alone, Standing.place(alone, 0.8f))
    }

    // ---- The whole of it, drawn ----

    private val words = "لا أحد يعرف متى تنتهي هذه الحرب.\nلكننا سنبقى هنا حتى النهاية."
    private var band = FreeBand()

    private fun open(look: Look, controls: Boolean, s: PlayerSettings = PlayerSettings(subtitleColor = 0xFF00FF00), rtl: Boolean = true, logo: Boolean = false) = rule.setContent {
        val shots = System.getenv("SHOT_DIR")?.let(::File)
        val picture = remember { shots?.resolve("bg-charge.jpg")?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } }
        var screen by remember { mutableStateOf(IntSize.Zero) }
        var view by remember { mutableStateOf<SubtitleView?>(null) }
        CompositionLocalProvider(LocalLook provides look, LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr, LocalFreeBand provides band) {
            MaterialTheme(darkColorScheme(primary = Color.White, onPrimary = Color.Black)) {
                Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { screen = it }) {
                    val film = if (screen.height > screen.width) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
                    Box(film.aspectRatio(WIDE).align(Alignment.Center).background(Color(0xFF3A5068))) { picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                    val place = SubtitlePlace.of(screen.width, screen.height, WIDE, false, subtitleLine(LocalContext.current, s), s.subtitleBottomPercent, band.range.takeIf { controls }, with(LocalDensity.current) { 8.dp.toPx() })
                    if (controls) ControlsShade(false)
                    SubtitleLayer(s, place, 0.dp) { view = it }
                    LaunchedEffect(view, place.middle) { view?.setCues(Standing.place(listOf(sampleCue(words)), place.middle?.div(screen.height))) }
                    if (logo) {
                        var sign by remember { mutableStateOf<SubtitleView?>(null) }
                        SubtitleLayer(s, SubtitlePlace(null, 0f, 1f), 0.dp) { sign = it }
                        val edge = (band.logoBottom + with(LocalDensity.current) { 8.dp.toPx() }) / screen.height.coerceAtLeast(1)
                        LaunchedEffect(sign, edge) {
                            val top = cue("Chapter 1").setLine(0.02f, Cue.LINE_TYPE_FRACTION).build()
                            sign?.setCues(listOf(Standing.clearLogo(top, edge, 0.05f)))
                        }
                    }
                    if (controls) Controls(
                        onCast = {},
                        shade = false, state = PlayerUiState(
                            logoUrl = if (logo) shots?.resolve("logo-charge.png")?.path else null, title = "كامينانديس", subtitle = "S1:E2 · طريق الجنوب", loading = false, subtitles = listOf(SubtitleOption("s:1", "Arabic", "ara", codec = "srt")), subtitleKey = "s:1",
                            stream = StreamInfo(Item(UUID(1, 1), "طريق الجنوب", ItemKind.EPISODE), "", PlayMethod.DIRECT_PLAY, "x", null, null, null, null, null, null, null, emptyList(), emptyList(), emptyList(), SourceSupport(true, true, null)),
                        ),
                        playing = true, position = 3_869_000, buffered = 4_400_000, duration = 6_240_000, info = null, drawingInsets = WindowInsets(0), onInfo = {}, onBack = {}, onPlayPause = {}, onSeekBack = {}, onSeekForward = {},
                        onSeek = {}, onAudio = {}, onSubtitles = {}, onOptions = {}, onLock = {}, onNext = {}, preview = { null }, previewAt = null, audio = null,
                    )
                }
            }
        }
    }

    /** The first and last row of the picture that hold something of the subtitles, which are the only green thing in it. */
    private fun rows(name: String): IntRange {
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        val b = rule.onRoot().captureToImage().asAndroidBitmap()
        System.getenv("SHOT_DIR")?.let { File(it).resolve("out") }?.apply { mkdirs() }?.resolve("$name.png")?.outputStream()?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val line = IntArray(b.width)
        val green = (0 until b.height).filter { y ->
            b.getPixels(line, 0, b.width, 0, y, b.width, 1)
            line.count { android.graphics.Color.green(it) > 230 && android.graphics.Color.red(it) < 60 && android.graphics.Color.blue(it) < 60 } > 2
        }
        assertTrue("no subtitles in $name", green.isNotEmpty())
        return green.first()..green.last()
    }

    private fun px(dp: androidx.compose.ui.unit.Dp) = with(rule.density) { dp.toPx() }

    private fun betweenButtonAndTimes(look: Look, name: String) {
        open(look, controls = true)
        val ink = rows(name)
        val button = px(rule.onNodeWithContentDescription("إيقاف مؤقت").getUnclippedBoundsInRoot().run { (top + bottom) / 2 })
        val times = band.bottom
        assertTrue("$name: $ink over the button at $button", ink.first > button + px(12.dp))
        assertTrue("$name: $ink over the times at $times", ink.last < times)
    }

    @Test @Config(qualifiers = "ar-w960dp-h540dp-land-television-xhdpi")
    fun hiddenRtl() { open(Look.STAGE, false); rows("hidden-rtl") }
    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi")
    fun hiddenLtr() { open(Look.STAGE, false, rtl = false); rows("hidden-ltr") }
    @Test @Config(qualifiers = "ar-w960dp-h540dp-land-television-xhdpi")
    fun logoRtl() { open(Look.CLASSIC, true, logo = true); rows("logo-rtl") }
    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi")
    fun logoLtr() { open(Look.CLASSIC, true, rtl = false, logo = true); rows("logo-ltr") }
    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi")
    fun shownLtr() { open(Look.STAGE, true, rtl = false); rows("shown-ltr") }
    @Test fun sidewaysInWall() = betweenButtonAndTimes(Look.STAGE, "place-side-wall")
    @Test fun sidewaysInIndex() = betweenButtonAndTimes(Look.STAGE, "place-side-index")
    @Test fun sidewaysInTheClassicLook() = betweenButtonAndTimes(Look.CLASSIC, "place-side-classic")

    @Test
    fun sidewaysWithoutControlsTheyStandLow() {
        open(Look.STAGE, controls = false)
        val ink = rows("place-side-clean")
        assertTrue("$ink", ink.last > px(390.dp) * 0.8f)
    }

    @Test
    @Config(qualifiers = "ar-w390dp-h844dp-xhdpi")
    fun uprightInTheBlack() {
        open(Look.STAGE, controls = false)
        val ink = rows("place-up-clean")
        val edge = px(844.dp) / 2 + px(390.dp) / WIDE / 2
        val middle = (edge + px(844.dp)) / 2
        assertEquals("$ink", middle, (ink.first + ink.last) / 2f, px(8.dp))
    }

    @Test
    @Config(qualifiers = "ar-w390dp-h844dp-xhdpi")
    fun uprightWithTheControls() {
        for (look in listOf(Look.STAGE)) {
            open(look, controls = true)
            val ink = rows("place-up-controls")
            val times = band.bottom
            assertTrue("$ink over the times at $times", ink.last < times)
            val title = rule.onNodeWithText("كامينانديس").getUnclippedBoundsInRoot()
            assertTrue("$ink overlaps the title at $title", ink.last < px(title.top))
            assertTrue("$ink on the picture", ink.first > px(844.dp) / 2 + px(390.dp) / WIDE / 2)
        }
    }

    @Test
    @Config(qualifiers = "ar-w960dp-h540dp-land-television-xhdpi")
    fun onATelevisionTheyRise() {
        open(Look.STAGE, controls = true)
        val ink = rows("shown-rtl")
        val times = band.bottom
        assertTrue("$ink over the times at $times", ink.last < times)
    }
}
