package com.medram.aurelplayer.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Chapter
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.PlayerParts.Form
import com.medram.aurelplayer.core.SourceSupport
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.Trickplay
import java.io.File
import java.util.UUID
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "ar-w844dp-h390dp-land-xhdpi"
private const val UPRIGHT = "ar-w390dp-h844dp-xhdpi"
private const val SCREEN = "ar-w960dp-h540dp-land-television-xhdpi"
private const val LENGTH = 6_264_000L

/** The page of playback of each look: what it is built around, and what happens where a film has none of that. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class PlayerFormsTest {
    @get:Rule val rule = createComposeRule()
    private val art = System.getenv("SHOT_DIR")?.let(::File)
    private var at by mutableLongStateOf(2_537_000)
    private val told = mutableListOf<String>()

    private fun film(name: String, slug: String) = Item(
        UUID.nameUUIDFromBytes(slug.toByteArray()), name, ItemKind.MOVIE, year = 2010, runtimeMs = LENGTH, posterUrl = art?.resolve("poster-$slug.jpg")?.path,
        logoUrl = art?.resolve("logo-$slug.png")?.takeIf { it.isFile }?.path,
    )

    private val sintel = film("سينتل", "sintel").copy(chapters = listOf("الثلج", "سكالز", "فوق السطوح", "السماء", "الكهف", "النهاية").mapIndexed { n, name -> Chapter(name, n * 1_200_000L) })
    private val rest = listOf(film("دموع من فولاذ", "tears-of-steel"), film("ربيع", "spring"), film("الأرنب الكبير", "big-buck-bunny"), film("شحنة", "charge"))

    private fun state(item: Item = sintel, pictures: Boolean = true) = PlayerUiState(
        title = item.name, loading = false, logoUrl = item.logoUrl, nextEpisode = rest[0], episodes = listOf(item) + rest,
        stream = StreamInfo(item, "", PlayMethod.DIRECT_PLAY, "x", null, null, null, null, null, null, null, emptyList(), emptyList(), emptyList(), SourceSupport(true, true, null),
            trickplay = Trickplay(320, 180, 10, 10, 200, LENGTH / 200).takeIf { pictures }),
        subtitles = listOf(SubtitleOption("s:1", "Arabic", "ara", codec = "pgssub", imageOrdinal = 0)), subtitleKey = "s:1",
    )

    @Composable
    private fun Theme(look: Look, parts: PlayerParts, content: @Composable () -> Unit) {
        val plex = FontFamily(Font(File("../app/src/main/res/font/plex_arabic_medium.ttf")))
        val title = if (look == Look.STAGE) FontFamily(Font(File("../app/src/main/res/font/lalezar.ttf"))) else plex
        val t = Typography()
        val type = t.copy(headlineMedium = t.headlineMedium.copy(fontFamily = title), titleMedium = t.titleMedium.copy(fontFamily = plex), bodyLarge = t.bodyLarge.copy(fontFamily = plex), bodyMedium = t.bodyMedium.copy(fontFamily = plex))
        CompositionLocalProvider(LocalLook provides look, LocalPlayerParts provides parts, LocalLayoutDirection provides LayoutDirection.Rtl, LocalPanelGround provides Color(0xFF4A2210)) {
            MaterialTheme(darkColorScheme(primary = Color.White, onPrimary = Color.Black), typography = type) {
                Box(Modifier.fillMaxSize().background(Color(0xFF16303A))) {
                    art?.resolve("bg-sintel.jpg")?.takeIf { it.isFile }?.let { Image(BitmapFactory.decodeFile(it.path).asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    content()
                }
            }
        }
    }

    private val frames = listOf("sintel", "charge", "spring", "hero", "tears-of-steel", "coffee-run", "singularity")

    /** A picture that says which moment was asked for. */
    private fun frame(ms: Long): Bitmap = art?.resolve("bg-${frames[(ms * 14 / LENGTH).toInt() % frames.size]}.jpg")?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 4 }) }
        ?: Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).apply { eraseColor((0xFF shl 24) or (ms * 255 / LENGTH).toInt()) }

    private fun open(form: Form, state: PlayerUiState = state(), look: Look = if (form == Form.PLAIN) Look.CLASSIC else Look.STAGE) = rule.setContent {
        Theme(look, PlayerParts.of(form)) {
            Controls(
                state = state, playing = true, position = at, buffered = 3_000_000, duration = LENGTH, info = null, onInfo = {}, onBack = {}, onPlayPause = {}, onSeekBack = { at -= 10_000 }, onSeekForward = { at += 10_000 },
                onSeek = { at = it }, onAudio = {}, onSubtitles = {}, onOptions = {}, onLock = {}, onNext = {}, drawingInsets = WindowInsets(0), audio = "الإنجليزية 5.1", preview = ::frame,
                next = state.upcoming(), onTitle = { told += it.name },
            )
        }
    }

    private fun shoot(name: String) {
        rule.waitForIdle()
        val out = art?.resolve("out")?.apply { mkdirs() } ?: return
        out.resolve("$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(vararg codes: Int) = codes.forEach { rule.onRoot().performKeyInput { pressKey(Key(it)) }; rule.waitForIdle() }

    /** Speed and quality live in the menu. The next title remains a shortcut on a phone. */
    @Test
    fun logosHaveIconsAndTheNextTitle() {
        open(Form.LOGOS)
        shoot("form-logos")
        rule.onNodeWithContentDescription("السرعة: عادية").assertDoesNotExist()
        rule.onNodeWithContentDescription("الجودة: الأصلية").assertDoesNotExist()
        rule.onNodeWithContentDescription("الصوت: الإنجليزية 5.1").assertIsDisplayed()
        rule.onNodeWithText("الإنجليزية 5.1").assertDoesNotExist()
        rule.onNodeWithContentDescription("التالي: دموع من فولاذ").performClick()
        assertEquals(listOf("دموع من فولاذ"), told)
    }

    @Test
    fun theClassicPage() { open(Form.PLAIN); shoot("form-plain") }

    @Test @Config(qualifiers = UPRIGHT) fun logosUpright() = upright(Form.LOGOS)

    private fun upright(form: Form) {
        open(form)
        shoot("form-${form.name.lowercase()}-up")
        for (part in listOf("موضع التشغيل", "إيقاف مؤقت", "خيارات المشغّل")) rule.onNodeWithContentDescription(part).assertIsDisplayed()
        rule.onNodeWithText("42:17", substring = true).assertIsDisplayed()
    }

    @Test @Config(qualifiers = SCREEN) fun logosOnATelevision() = remote(Form.LOGOS)

    /** Whatever the page looks like, the remote starts on the timeline, seeks with it and finds the tools below. */
    private fun remote(form: Form) {
        open(form)
        shoot("form-${form.name.lowercase()}-tv")
        rule.onNodeWithContentDescription("التالي: دموع من فولاذ").assertDoesNotExist()
        val line = rule.onNodeWithContentDescription("موضع التشغيل")
        line.assertIsFocused()
        press(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.runOnIdle { assertEquals(2_547_000, at) }
        press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        val tool = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
        assertTrue(tool.top > line.getUnclippedBoundsInRoot().top)
        press(android.view.KeyEvent.KEYCODE_DPAD_UP)
        line.assertIsFocused()
    }

    private val many = state().copy(
        subtitles = listOf(
            SubtitleOption("s:1", "Netflix", "ara", codec = "srt"), SubtitleOption("s:2", "WEB", "ara", codec = "srt"), SubtitleOption("s:3", "SDH", "eng", codec = "srt", hearingImpaired = true),
        ),
    )

    @Composable
    private fun Menu(page: Panel, onPage: (Panel) -> Unit, state: PlayerUiState, onSelect: (String?) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
        val edge = if (maxHeight > maxWidth) PanelEdge.BOTTOM else PanelEdge.END
        CompositionLocalProvider(LocalPanelEdge provides edge, LocalTabs provides Tabs(page, MENU.map { it.first }, onPage)) {
            Box(panelPlace(edge), propagateMinConstraints = true) {
                androidx.compose.runtime.key(page) {
                    when (page) {
                        Panel.AUDIO -> AudioPanel(listOf(Sound("الإنجليزية", "Dolby Atmos", "7.1", "eng", true) {}, Sound("العربية", "AAC", "Stereo", "ara", false) {}), "", 100, {}, {}, {}, {}, {}, Modifier)
                        Panel.QUALITY -> QualityPanel(8, { told += "$it" }, {}, Modifier)
                        Panel.SPEED -> SpeedPanel(1f, { told += "$it" }, {}, Modifier)
                        else -> SubtitlesPanel(state, onSelect, {}, {}, {}, Modifier, onStyle = { told += it(state.settings).subtitleSize.toString() })
                    }
                }
            }
        }
    }

    private fun menu(name: String) {
        var page by mutableStateOf(Panel.SUBTITLES)
        var key by mutableStateOf<String?>("s:1")
        rule.setContent { Theme(Look.STAGE, PlayerParts.of(Form.LOGOS)) { Menu(page, { page = it }, many.copy(subtitleKey = key)) { key = it } } }
        shoot("menu-$name-subtitles")
        rule.onNodeWithText("الإنجليزية").performClick()
        rule.runOnIdle { assertEquals("s:3", key) }
        rule.onNodeWithText("إيقاف").performClick()
        rule.runOnIdle { assertEquals(null, key) }
        for ((title, what) in listOf("الصوت" to "sound", "الجودة" to "quality", "السرعة" to "speed")) {
            rule.onNodeWithText(title).performClick()
            rule.onNodeWithText(title).assertIsSelected()
            shoot("menu-$name-$what")
            assertEquals("cut off in $what", emptyList<String>(), rule.cutTexts())
        }
        rule.onNodeWithText("1.25×", substring = true).performClick()
        assertEquals("1.25", told.last())
    }

    @Test fun onePanelForEverything() = menu("side")
    @Test @Config(qualifiers = UPRIGHT) fun onePanelUpright() = menu("up")
    @Test @Config(qualifiers = SCREEN) fun onePanelOnATelevision() = menu("tv")

    private fun wheels(name: String): () -> Int {
        var sound by mutableIntStateOf(0)
        var key by mutableStateOf<String?>("s:1")
        rule.setContent {
            Theme(Look.STAGE, PlayerParts.of(Form.LOGOS)) {
                Wheels(
                    listOf(
                        subtitleWheel(many.copy(subtitleKey = key)) { key = it },
                        Wheel("الصوت", listOf("الإنجليزية 5.1", "العربية", "اليابانية").mapIndexed { n, s -> Choice(s) { sound = n; told += s } }, sound),
                        Wheel("السرعة", speeds.map { Choice(speedName(it)) {} }, 2), Wheel("الجودة", listOf("أصلية", "1080p", "720p", "480p").map { Choice(it) {} }, 0),
                    ),
                    0, listOf(Triple(PlayerIcons.Style, "الشكل") {}, Triple(PlayerIcons.Options, "خيارات") {}),
                ) {}
            }
        }
        shoot("wheels-$name")
        return { sound }
    }

    @Test
    fun aWheelRestsOnWhatItIsTurnedTo() {
        val sound = wheels("side")
        rule.onNodeWithText("اليابانية").performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.runOnIdle { assertEquals(2, sound()) }
        assertEquals("nothing on the way was chosen", listOf("اليابانية"), told)
        rule.onNodeWithText("اليابانية").assertIsSelected()
    }

    @Test
    fun aFingerTurnsAWheel() {
        val sound = wheels("finger")
        rule.onNodeWithText("الإنجليزية 5.1").performTouchInput { swipeUp(centerY, centerY - 92.dp.toPx(), 600) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.runOnIdle { assertTrue("turned to ${sound()}", sound() > 0) }
    }

    @Test @Config(qualifiers = UPRIGHT) fun wheelsUpright() { wheels("up"); rule.onNodeWithText("الجودة").assertIsDisplayed() }

    @Test
    @Config(qualifiers = SCREEN)
    fun theRemoteTurnsAWheelAndGoesToTheNext() {
        val sound = wheels("tv")
        press(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
        fun wheel() = rule.onNode(isFocused())
        wheel().assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("الصوت")))
        press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        rule.mainClock.advanceTimeBy(800)
        rule.runOnIdle { assertEquals(1, sound()) }
        press(android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_UP)
        wheel().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun everyFormIsKept() {
        for (form in Form.entries) for (menu in PlayerParts.Menu.entries) PlayerParts.of(form).copy(menu = menu).let { assertEquals(it, PlayerParts.decode(it.encode())) }
        assertEquals("a player set before there were forms stays as it is", Form.PLAIN, PlayerParts.decode("title=FOOT,bar=9").form)
    }
}
