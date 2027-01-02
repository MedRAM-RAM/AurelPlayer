package com.medram.aurelplayer.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Chapter
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.core.SourceSupport
import com.medram.aurelplayer.core.StreamInfo
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = TV)
class LookControlsTest {
    @get:Rule val rule = createComposeRule()
    private val shots = System.getenv("SHOT_DIR")?.let(::File)
    private val pressed = mutableListOf<String>()

    private val item = Item(
        UUID(1, 1), "طريق الجنوب", ItemKind.EPISODE, seriesId = UUID(1, 2), seriesName = "كامينانديس", index = 2, parentIndex = 1, year = 2016, runtimeMs = 6_240_000,
        overview = "اللاما كورو والبطريق يتنافسان على آخر حبات التوت.", rating = 7.9f, genres = listOf("كوميديا"),
        people = listOf("Pablo Vazquez", "Beorn Leonard", "Hjalti Hjálmarsson").map { Person(UUID.randomUUID(), it, "تحريك", null) },
        chapters = listOf("البداية", "السياج", "الطريق", "العاصفة", "النهاية").mapIndexed { i, n -> Chapter(n, i * 1_300_000L) },
        logoUrl = null, backdropUrl = null,
    )

    private fun state(kind: ItemKind = ItemKind.EPISODE) = PlayerUiState(
        title = if (kind == ItemKind.EPISODE) "كامينانديس" else "شحنة", subtitle = if (kind == ItemKind.EPISODE) "S1:E2 · طريق الجنوب" else "2022", loading = false,
        stream = StreamInfo(if (kind == ItemKind.EPISODE) item else item.copy(kind = ItemKind.MOVIE, name = "شحنة", seriesId = null), "", PlayMethod.DIRECT_PLAY, "x", null, null, null, null, null, null, null, emptyList(), emptyList(),
            listOf(Segment(SegmentType.INTRO, 60_000, 150_000)), SourceSupport(true, true, null)),
        nextEpisode = item, subtitles = listOf(SubtitleOption("s:1", "Arabic", "ara", codec = "srt")), subtitleKey = "s:1",
    )

    private fun open(look: Look, state: PlayerUiState = state(), playing: Boolean = true, frame: Boolean = false, tab: InfoTab? = null, parts: PlayerParts? = null, cast: (() -> Unit)? = null, direction: LayoutDirection = LayoutDirection.Rtl) = rule.setContent {
        var at by remember { mutableLongStateOf(3_869_000L) }
        var info by remember { mutableStateOf(tab) }
        val picture = remember { shots?.resolve("bg-charge.jpg")?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } }
        CompositionLocalProvider(LocalLook provides look, LocalPlayerParts provides parts, LocalLayoutDirection provides direction) {
            MaterialTheme(darkColorScheme(primary = Color.White, onPrimary = Color.Black), typography = type(look)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF16303A))) {
                    picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Controls(
                        state = state, playing = playing, position = at, buffered = 4_400_000, duration = 6_240_000, info = info, drawingInsets = WindowInsets(0),
                        onInfo = { info = if (info == it) null else it }, onBack = { pressed += "back" }, onPlayPause = { pressed += "play" },
                        onSeekBack = { at -= 10_000 }, onSeekForward = { at += 10_000 }, onSeek = { at = it }, onAudio = { pressed += "audio" }, onSubtitles = { pressed += "subtitles" },
                        onCast = cast, onOptions = {}, onLock = {}, onNext = {}, preview = { picture }, previewAt = at.takeIf { frame }, audio = "الإنجليزية 5.1",
                    )
                }
            }
        }
    }

    /** The app's own title faces, so the pictures show what a device shows. */
    private fun type(look: Look): Typography {
        fun face(name: String) = FontFamily(Font(File("../app/src/main/res/font/$name.ttf")))
        val plex = face("plex_arabic_medium")
        val title = if (look == Look.STAGE) face("lalezar") else plex
        val t = Typography()
        fun TextStyle.f() = copy(fontFamily = plex)
        return t.copy(headlineMedium = t.headlineMedium.copy(fontFamily = title), headlineSmall = t.headlineSmall.copy(fontFamily = title), titleMedium = t.titleMedium.f(), bodyLarge = t.bodyLarge.f(), bodyMedium = t.bodyMedium.f())
    }

    private fun shoot(name: String) {
        val out = shots?.resolve("out")?.apply { mkdirs() } ?: return
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        out.resolve("$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = UPRIGHT) fun phoneRtl() = phoneTools(true)
    @Test @Config(qualifiers = "en-w390dp-h844dp-xhdpi") fun phoneLtr() = phoneTools(false)

    private fun phoneTools(rtl: Boolean) {
        open(Look.STAGE, direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr)
        val labels = if (rtl) listOf("الصوت", "الترجمة", "معلومات") else listOf("Audio", "Subtitles", "Info")
        for (label in labels) {
            val node = rule.onNodeWithContentDescription(label, substring = true)
            node.requestFocus()
            rule.waitForIdle()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue(bounds.left >= 48.dp && bounds.right <= 342.dp)
        }
    }

    @Test fun timelineWithCenterButtons() {
        open(Look.STAGE, parts = PlayerParts(tvButtons = true))
        rule.onNodeWithContentDescription("موضع التشغيل").assertIsFocused()
        shoot("tv-timeline-buttons")
        assertEquals(listOf(1, 2, 4), listOf(0, 11, 25).map(::seekMultiplier))
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("play"), pressed)
    }

    @Test fun castRtl() = castTrip(true)
    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi")
    fun castLtr() = castTrip(false)

    private fun castTrip(rtl: Boolean) {
        val suffix = if (rtl) "rtl" else "ltr"
        open(Look.STAGE, cast = { pressed += "cast" }, direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr)
        press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        shoot("first-$suffix")
        val focus = rule.onNode(androidx.compose.ui.test.isFocused())
        val first = focus.getUnclippedBoundsInRoot()
        assertTrue(first.left >= 48.dp && first.right <= 912.dp)
        press(android.view.KeyEvent.KEYCODE_DPAD_UP)
        rule.onNodeWithContentDescription(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(R.string.player_seek_bar)).assertIsFocused()
        press(android.view.KeyEvent.KEYCODE_DPAD_UP)
        rule.onNodeWithContentDescription(if (rtl) "متابعة على جهاز آخر" else "Continue on another device").assertDoesNotExist()
        // Above the timeline there is only the time left, which the remote can swap.
        rule.onNodeWithContentDescription(if (rtl) "المتبقي" else "left", substring = true).assertIsFocused()
        shoot("no-header-$suffix")
        press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithContentDescription(if (rtl) "موضع التشغيل" else "Playback position").assertIsFocused()
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("play"), pressed)
        press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(first, focus.getUnclippedBoundsInRoot())
        repeat(10) {
            press(if (rtl) android.view.KeyEvent.KEYCODE_DPAD_LEFT else android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
            val bounds = focus.getUnclippedBoundsInRoot()
            assertTrue(bounds.left >= 48.dp && bounds.right <= 912.dp)
        }
    }

    private fun press(vararg codes: Int) = codes.forEach {
        rule.onRoot().performKeyInput { pressKey(Key(it)) }
        rule.waitForIdle()
    }

    @Test
    fun aGroupIsNamedUnderTheTitle() {
        open(Look.STAGE, state().copy(company = Company("مجموعة سلمى", listOf("سلمى", "Omar"), waiting = false)))
        rule.onNodeWithText("مع \u2068سلمى\u2069، \u2068Omar\u2069", substring = true).assertIsDisplayed()
        shoot("controls-group-stage")
    }

    @Test
    fun aFilmWithAGroupNamesOnlyTheGroup() {
        open(Look.STAGE, state(ItemKind.MOVIE).copy(company = Company("مجموعة سلمى", emptyList(), waiting = false)))
        rule.onNodeWithText("\u2068مجموعة سلمى\u2069").assertIsDisplayed()
    }

    @Test
    fun theWaitIsToldOnlyWhenItLasts() {
        var waiting by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.setContent { MaterialTheme { WaitingNote(waiting, Modifier) } }
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithText("بانتظار بقية المجموعة").assertDoesNotExist()
        rule.mainClock.advanceTimeBy(700)
        rule.onNodeWithText("بانتظار بقية المجموعة").assertIsDisplayed()
        rule.runOnIdle { waiting = false }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithText("بانتظار بقية المجموعة").assertDoesNotExist()
    }

    @Test
    fun theRemoteStartsOnTheTimelineAndFindsTheToolsBelow() {
        open(Look.STAGE)
        rule.onNodeWithContentDescription("موضع التشغيل").assertIsFocused()
        rule.onNodeWithText("1:44:00").assertIsDisplayed()
        rule.onNodeWithContentDescription("المتبقي \u2068−39:31\u2069").assertIsDisplayed()
        press(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNodeWithContentDescription("المتبقي \u2068−39:21\u2069").assertIsDisplayed()
        press(android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_LEFT)
        rule.onNodeWithContentDescription("المتبقي \u2068−39:41\u2069").assertIsDisplayed()
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("play"), pressed)
        press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithContentDescription("الحلقة التالية").assertIsFocused()
        // The row reads from the right in Arabic, so onwards is to the left.
        press(android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_LEFT)
        rule.onNodeWithContentDescription("الصوت: الإنجليزية 5.1").assertIsFocused()
        press(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("play", "subtitles"), pressed)
        repeat(4) { press(android.view.KeyEvent.KEYCODE_DPAD_LEFT) }
        rule.onNodeWithContentDescription("خيارات المشغّل").assertIsFocused()
        rule.onNodeWithText("خيارات المشغّل").assertIsDisplayed()
        shoot("player-stage-tools")
        press(android.view.KeyEvent.KEYCODE_DPAD_UP)
        rule.onNodeWithContentDescription("موضع التشغيل").assertIsFocused()
        // Down again finds the tool it left, not the first one.
        press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithText("خيارات المشغّل").assertIsDisplayed()
    }

    /** Without subtitles, which take the room at the foot. */
    private val clear = state(ItemKind.MOVIE).copy(subtitleKey = null)

    @Test
    @Config(qualifiers = SIDE)
    fun thePiecesStandWhereTheyWereChosen() {
        open(Look.STAGE, clear, parts = PlayerParts(title = PlayerParts.Title.FOOT, bar = 12, round = false, barColor = 0xFFFFE26A, knob = PlayerParts.Knob.LINE, toolsAbove = true, largeButtons = false))
        fun top(node: androidx.compose.ui.test.SemanticsNodeInteraction) = node.getUnclippedBoundsInRoot().top
        val order = listOf(rule.onNodeWithText("شحنة"), rule.onNodeWithContentDescription("خيارات المشغّل"), rule.onNodeWithText("1:44:00"), rule.onNodeWithContentDescription("موضع التشغيل"), rule.onNodeWithContentDescription("ينتهي", substring = true)).map(::top)
        assertEquals("title, tools, length, timeline, end", order.sorted(), order)
        shoot("player-parts-foot")
    }

    private val logo = shots?.resolve("logo-charge.png")?.path ?: "file:///none"

    @Test
    @Config(qualifiers = SIDE)
    fun theNameStandsApartFromTheLogo() {
        open(Look.STAGE, state().copy(subtitleKey = null, logoUrl = logo), parts = PlayerParts(sign = PlayerParts.Sign.BOTH, name = PlayerParts.Title.FOOT, nameSize = PlayerParts.Size.MEDIUM))
        val timeline = rule.onNodeWithContentDescription("موضع التشغيل").getUnclippedBoundsInRoot().top
        val name = rule.onNodeWithText("كامينانديس").getUnclippedBoundsInRoot()
        assertTrue(rule.onNodeWithTag("logo").getUnclippedBoundsInRoot().bottom < timeline / 2)
        assertTrue(name.top > timeline / 2 && name.bottom <= timeline)
        shoot("player-parts-apart")
    }

    @Test
    @Config(qualifiers = SIDE)
    fun theLogoInTheMiddleAndTheNameBesideItDoNotTouch() {
        open(Look.STAGE, state().copy(title = "اسم طويل جدًا لعمل لا ينتهي اسمه إلا بعد كلمات كثيرة", logoUrl = logo), parts = PlayerParts(title = PlayerParts.Title.MIDDLE, sign = PlayerParts.Sign.BOTH, name = PlayerParts.Title.SIDE, episode = false))
        val name = rule.onNodeWithText("اسم طويل", substring = true).getUnclippedBoundsInRoot()
        val sign = rule.onNodeWithTag("logo").getUnclippedBoundsInRoot()
        assertTrue("$sign $name", sign.right <= name.left)
        rule.onNodeWithText("طريق الجنوب", substring = true).assertDoesNotExist()
        shoot("player-parts-beside")
    }

    @Test
    fun uprightAndWithoutALogoNothingIsLost() {
        open(Look.STAGE, state().copy(logoUrl = null), parts = PlayerParts(sign = PlayerParts.Sign.LOGO))
        rule.onNodeWithText("كامينانديس").assertIsDisplayed()
        rule.onNodeWithTag("logo").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = SIDE)
    fun whatIsHiddenIsNotThere() {
        open(Look.STAGE, clear, parts = PlayerParts(title = PlayerParts.Title.NONE, ends = PlayerParts.Ends.NONE, knob = PlayerParts.Knob.NONE, words = false, shade = PlayerParts.Shade.LIGHT))
        rule.onNodeWithText("شحنة").assertDoesNotExist()
        rule.onNodeWithText("ينتهي", substring = true).assertDoesNotExist()
        rule.onNodeWithContentDescription("ينتهي", substring = true).assertDoesNotExist()
        rule.onNodeWithText("الإنجليزية 5.1").assertDoesNotExist()
        rule.onNodeWithContentDescription("الصوت: الإنجليزية 5.1").assertIsDisplayed()
        shoot("player-parts-bare")
    }

    @Test
    @Config(qualifiers = SIDE)
    fun aTitleAtTheFootMakesWayForSubtitles() {
        open(Look.STAGE, parts = PlayerParts(title = PlayerParts.Title.FOOT, titleSize = PlayerParts.Size.LARGE, toolsAbove = true))
        fun top(node: androidx.compose.ui.test.SemanticsNodeInteraction) = node.getUnclippedBoundsInRoot().top
        assertTrue(top(rule.onNodeWithText("كامينانديس")) < top(rule.onNodeWithContentDescription("إيقاف مؤقت")))
        assertTrue(top(rule.onNodeWithContentDescription("موضع التشغيل")) < top(rule.onNodeWithContentDescription("خيارات المشغّل")))
        shoot("player-parts-subtitled")
    }

    @Test
    @Config(qualifiers = SIDE)
    fun everyHeadOfTheTimeline() {
        var parts by mutableStateOf(PlayerParts(barColor = 0xFFC4B5FF, knobSize = PlayerParts.Size.LARGE))
        rule.setContent {
            CompositionLocalProvider(LocalPlayerParts provides parts) {
                Controls(
                    state = clear, playing = true, position = 3_869_000, buffered = 4_400_000, duration = 6_240_000, info = null, onInfo = {}, onBack = {}, onPlayPause = {}, onSeekBack = {},
                    onSeekForward = {}, onSeek = {}, onAudio = {}, onSubtitles = {}, onOptions = {}, onLock = {}, onNext = {}, drawingInsets = WindowInsets(0),
                )
            }
        }
        for (knob in PlayerParts.Knob.entries) {
            rule.runOnIdle { parts = parts.copy(knob = knob) }
            rule.onNodeWithContentDescription("موضع التشغيل").assertIsDisplayed()
            shoot("player-head-${knob.name.lowercase()}")
        }
    }

    @Test @Config(qualifiers = SIDE) fun infoOpensDetailsAndPeopleInPlace() {
        open(Look.STAGE)
        rule.onNodeWithContentDescription("الممثلون").assertDoesNotExist()
        rule.onNodeWithContentDescription("معلومات").performClick()
        rule.onNodeWithContentDescription("التفاصيل").assertIsDisplayed()
        rule.onNodeWithContentDescription("الممثلون").performClick()
        rule.onNodeWithText("Pablo Vazquez").assertIsDisplayed()
        rule.onNodeWithContentDescription("التفاصيل").performClick()
        rule.onNodeWithText(item.overview!!).assertExists()
        rule.onNodeWithContentDescription("معلومات").performClick()
        rule.onNodeWithContentDescription("الممثلون").assertDoesNotExist()
    }

    @Test @Config(qualifiers = SIDE) fun emptyCastDoesNotHaveATab() {
        val movie = clear.stream!!
        open(Look.CLASSIC, clear.copy(stream = movie.copy(item = movie.item.copy(people = emptyList()))))
        rule.onNodeWithContentDescription("معلومات").performClick()
        rule.onNodeWithContentDescription("التفاصيل").assertIsDisplayed()
        rule.onNodeWithContentDescription("الممثلون").assertDoesNotExist()
    }

    /** The user's places: the length and the time left above the timeline where reading starts, the episode across from them, the end below at the far side. */
    @Test @Config(qualifiers = SIDE) fun theTimesStandWhereReadingStarts() = places(rtl = true)
    @Test @Config(qualifiers = "en-w844dp-h390dp-land-xhdpi") fun theTimesMirrorInEnglish() = places(rtl = false)

    private fun places(rtl: Boolean) {
        open(Look.CLASSIC, direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr)
        val line = rule.onNodeWithContentDescription(if (rtl) "موضع التشغيل" else "Playback position").getUnclippedBoundsInRoot()
        val length = rule.onNodeWithText("1:44:00").getUnclippedBoundsInRoot()
        val episode = rule.onNodeWithText("طريق الجنوب", substring = true).getUnclippedBoundsInRoot()
        val end = rule.onNodeWithContentDescription(if (rtl) "ينتهي" else "Ends", substring = true).getUnclippedBoundsInRoot()
        val tool = rule.onNodeWithContentDescription(if (rtl) "معلومات" else "Info").getUnclippedBoundsInRoot()
        val middle = (line.left + line.right) / 2
        assertTrue(length.bottom <= line.top + 16.dp && episode.bottom <= line.top + 16.dp)
        assertTrue(end.top >= line.bottom - 16.dp)
        assertEquals(rtl, length.left > middle)
        assertEquals(rtl, episode.right < middle)
        assertEquals(rtl, end.right < middle)
        assertEquals(rtl, tool.left > middle)
    }

    /** A tap on the time left asks for the time passed. */
    @Test @Config(qualifiers = SIDE) fun aTapSwapsTheTimeLeft() {
        var asked = 0
        var state by mutableStateOf(state())
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Controls(
                    state = state, playing = true, position = 3_869_000, buffered = 4_400_000, duration = 6_240_000, info = null, onInfo = {}, onBack = {}, onPlayPause = {}, onSeekBack = {},
                    onSeekForward = {}, onSeek = {}, onAudio = {}, onSubtitles = {}, onOptions = {}, onLock = {}, onNext = {}, drawingInsets = WindowInsets(0),
                    onElapsed = { asked++; state = state.copy(settings = state.settings.copy(showElapsed = !state.settings.showElapsed)) },
                )
            }
        }
        rule.onNodeWithContentDescription("المتبقي \u2068−39:31\u2069").performClick()
        rule.onNodeWithContentDescription("المنقضي \u20681:04:29\u2069").assertIsDisplayed().performClick()
        rule.onNodeWithContentDescription("المتبقي \u2068−39:31\u2069").assertIsDisplayed()
        assertEquals(2, asked)
    }

    @Test fun classic() { open(Look.CLASSIC); shoot("player-classic") }
    @Test @Config(qualifiers = SIDE) fun classicOnAPhoneSideways() { open(Look.CLASSIC, clear); shoot("player-classic-side") }
    @Test @Config(qualifiers = UPRIGHT) fun classicUpright() { open(Look.CLASSIC); shoot("player-classic-phone") }
    @Test @Config(qualifiers = UPRIGHT) fun theLargestPiecesUpright() {
        open(Look.STAGE, parts = PlayerParts(title = PlayerParts.Title.FOOT, titleSize = PlayerParts.Size.LARGE, bar = 14, toolsAbove = true, shade = PlayerParts.Shade.DARK))
        shoot("player-parts-large-phone")
    }

    @Test fun stagePreview() { open(Look.STAGE, frame = true); shoot("player-stage-frame") }
    @Test fun stagePaused() { open(Look.STAGE, state(ItemKind.MOVIE), playing = false); shoot("player-stage-paused") }
    @Test fun stageDetails() { open(Look.STAGE, tab = InfoTab.DETAILS); shoot("player-stage-details") }
    @Test fun stage() { open(Look.STAGE); shoot("player-stage") }
    @Test @Config(qualifiers = SIDE) fun stageOnAPhoneSideways() { open(Look.STAGE); shoot("player-stage-side") }
    @Test @Config(qualifiers = UPRIGHT) fun stageUpright() { open(Look.STAGE); shoot("player-stage-phone") }

    @Test
    @Config(qualifiers = UPRIGHT)
    fun stageUprightKeepsEveryToolInReach() {
        open(Look.STAGE)
        shoot("player-stage-upright")
        rule.onNodeWithContentDescription("إيقاف مؤقت").performClick()
        rule.onNodeWithContentDescription("الترجمة: العربية").performClick()
        rule.onNodeWithContentDescription("رجوع").performClick()
        assertEquals(listOf("play", "subtitles", "back"), pressed)
    }
}

private const val TV = "ar-w960dp-h540dp-land-television-xhdpi"
private const val SIDE = "ar-w844dp-h390dp-land-xhdpi"
private const val UPRIGHT = "ar-w390dp-h844dp-xhdpi"
