package com.medram.aurelplayer.player

import android.graphics.Bitmap
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.core.Chapter
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.core.SourceSupport
import com.medram.aurelplayer.core.Source
import com.medram.aurelplayer.core.PlayerFeatures
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.StreamInfo
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the player controls and panels; written only when SHOT_DIR is set. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xxhdpi")
class PlayerShotTest {
    @get:Rule val rule = createComposeRule()

    // "Ends at" follows the clock, which would otherwise move on between two pictures that have to be the same.
    @Before fun stopTheClock() { playerNow = { 1_800_000_000_000 } }
    @After fun startTheClock() { playerNow = System::currentTimeMillis }

    private val item = Item(
        id = UUID.randomUUID(), name = "The Long Night", kind = ItemKind.EPISODE, seriesName = "Northern Lights", index = 3, parentIndex = 1,
        overview = "A storm cuts the town off from the world, and the old lighthouse keeper finally tells what he saw that winter.",
        year = 2024, rating = 8.4f, runtimeMs = 3_120_000, officialRating = "TV-14", genres = listOf("Drama", "Mystery"),
        people = listOf("Ava Stone", "Liam Hart", "Noor Haddad", "Kenji Mori", "Sara Lind").map { Person(UUID.randomUUID(), it, "Role", null) },
        chapters = listOf(Chapter("Cold open", 0), Chapter("Intro", 60_000), Chapter("The storm", 700_000), Chapter("Lighthouse", 1_900_000), Chapter("Credits", 3_000_000)),
    )
    private val state = PlayerUiState(
        title = "Northern Lights", subtitle = "S1:E3 · The Long Night", loading = false,
        stream = StreamInfo(item, "", PlayMethod.DIRECT_PLAY, "x", null, null, null, null, null, null, null, emptyList(), emptyList(),
            listOf(Segment(SegmentType.INTRO, 60_000, 150_000), Segment(SegmentType.OUTRO, 3_000_000, 3_120_000)), SourceSupport(true, true, null)),
        nextEpisode = item,
        subtitles = listOf(
            SubtitleOption("s:1", "Arabic", "ara", codec = "srt", isDefault = true),
            SubtitleOption("s:2", "Arabic (forced)", "ara", codec = "srt", forced = true),
            SubtitleOption("s:3", "English SDH", "eng", codec = "ass", hearingImpaired = true),
            SubtitleOption("s:4", "English", "eng", codec = "pgssub", imageOrdinal = 0),
        ),
        subtitleKey = "s:1",
        subtitleOffsetMs = 350,
    )

    @Composable
    private fun Frame(ui: UiSettings = UiSettings(), content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
        MaterialTheme(colorScheme = darkColorScheme(primary = Color.White, onPrimary = Color.Black)) {
            CompositionLocalProvider(LocalLook provides ui.look) {
                PlayerAppearance(ui) {
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF3A5068), Color(0xFF1B2333), Color(0xFF6B5A40))))) { content() }
                }
            }
        }
    }

    private fun shot(name: String) {
        val dir = System.getenv("SHOT_DIR") ?: return
        rule.waitForIdle()
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun controls(
        info: InfoTab?,
        insets: WindowInsets? = null,
        play: () -> Unit = {},
    ) = @Composable {
        Controls(
            state = state, playing = true, position = 1_250_000, buffered = 1_600_000, duration = 3_120_000, info = info,
            onInfo = {}, onBack = {}, onPlayPause = play, drawingInsets = insets ?: WindowInsets.safeDrawing, onSeekBack = {}, onSeekForward = {}, onSeek = {}, onAudio = {}, onSubtitles = {},
            onOptions = {}, onLock = {}, onNext = {},
        )
    }

    @Test
    fun timelineStaysCenteredInBothRotations() {
        val right = mutableStateOf(true)
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (right.value) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                val insets = if (right.value) WindowInsets(right = 132) else WindowInsets(left = 132)
                Frame { controls(null, insets)() }
            }
        }
        for (side in listOf(true, false)) {
            rule.runOnIdle { right.value = side }
            val full = rule.onRoot().fetchSemanticsNode().boundsInRoot
            val bar = rule.onNodeWithContentDescription("Playback position").fetchSemanticsNode().boundsInRoot
            assertEquals(bar.left - full.left, full.right - bar.right, 1f)
            val margin = maxOf(132f, full.width * 0.05f, with(rule.density) { 48.dp.toPx() })
            assertEquals(full.width - 2 * margin, bar.width, 1.1f)
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun remoteStartsOnTimelineAndOmitsTouchTools() {
        var clicks = 0
        rule.setContent { Frame { controls(null, play = { clicks++ })() } }
        rule.onNodeWithContentDescription("Lock screen").assertDoesNotExist()
        rule.onNodeWithContentDescription("Picture in picture").assertDoesNotExist()
        rule.onNodeWithContentDescription("Pause").assertDoesNotExist()
        rule.onNodeWithContentDescription("Playback position").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun advancedRemoteLayoutKeepsOptionsAndOmitsPhoneActions() {
        val customized = state.copy(settings = state.settings.copy(buttons = "CHAPTERS,ROTATE,SLEEP,LOCK"))
        rule.setContent {
            Frame {
                Controls(customized, true, 0, 0, 100000, null, {}, {}, {}, {}, {}, {},
                    {}, {}, {}, {}, {})
            }
        }
        rule.onNodeWithContentDescription("Rotate screen").assertDoesNotExist()
        rule.onNodeWithContentDescription("Lock screen").assertDoesNotExist()
        rule.onNodeWithContentDescription("Chapters").assertExists()
        rule.onNodeWithContentDescription("Sleep timer").assertExists()
        rule.onNodeWithContentDescription("Player options").assertExists()
        rule.onNodeWithContentDescription("Pause").assertDoesNotExist()
        rule.onNodeWithContentDescription("Playback position").assertIsFocused()
    }

    @Test
    fun theControlsStandOnTheFilmInEveryLook() {
        val ui = mutableStateOf(UiSettings())
        rule.setContent { Frame(ui.value) { controls(null)() } }
        fun picture() = rule.onRoot().captureToImage().asAndroidBitmap()
        // No plate lies behind a button, whatever the switch for movement says.
        for (look in listOf(Look.CLASSIC, Look.STAGE, Look.STAGE)) {
            ui.value = UiSettings(look = look)
            val moving = picture()
            ui.value = ui.value.copy(app = AppParts(living = false))
            assertTrue(moving.sameAs(picture()))
        }
    }

    @Test
    @Config(qualifiers = "ar-w411dp-h891dp-xxhdpi")
    fun portraitArabic() {
        rule.setContent { Frame { controls(null)() } }
        shot("player-portrait-ar")
    }

    @Test
    fun controls() {
        rule.setContent { Frame { controls(null)() } }
        shot("player-controls")
    }

    @Test
    fun details() {
        rule.setContent { Frame { controls(InfoTab.DETAILS)() } }
        shot("player-details")
    }

    @Test
    fun cast() {
        rule.setContent { Frame { controls(InfoTab.CAST)() } }
        shot("player-cast")
    }

    @Test
    fun subtitles() {
        rule.setContent {
            Frame {
                SubtitlesPanel(state, {}, {}, {}, {}, Modifier.align(Alignment.CenterEnd).width(424.dp).fillMaxHeight())
            }
        }
        shot("player-subtitles")
    }

    @Test
    fun sync() {
        rule.setContent {
            Frame {
                androidx.compose.runtime.CompositionLocalProvider(LocalPanelEdge provides PanelEdge.TOP) { SubtitleSyncPanel(PlayerUiState(subtitles = listOf(SubtitleOption("s:1", "العربية", "ara")), subtitleKey = "s:1", sync = Sync.LISTENING, syncHeard = 0.25f), { 0 }, {}, {}, {}, {}, Modifier.align(Alignment.TopCenter).fillMaxWidth()) }
            }
        }
        shot("player-sync")
    }

    @Test
    fun style() {
        rule.setContent {
            Frame {
                androidx.compose.runtime.CompositionLocalProvider(LocalPanelEdge provides PanelEdge.TOP) { SubtitleStylePanel(state.settings, {}, {}, Modifier.align(Alignment.TopCenter).fillMaxWidth()) }
            }
        }
        shot("player-style")
    }

    /** Same series and clock for the two forms and both kinds of account. */
    private fun variants(screen: String, arabic: Boolean) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val tv = screen == "tv"
        val language = if (arabic) "ar" else "en"
        val form = mutableStateOf(PlayerParts.Form.PLAIN)
        val source = mutableStateOf(Source.JELLYFIN)
        val episode = item.copy(seriesId = UUID(0, 5), name = if (arabic) "الليلة" else "Night",
            chapters = listOf("Dawn", "Storm", "Rain").mapIndexed { i, title ->
                Chapter(if (arabic) listOf("الفجر", "العاصفة", "المطر")[i] else title, i * 600_000L)
            })
        val next = episode.copy(id = UUID(0, 6), name = if (arabic) "الفجر" else "Dawn", index = 4)
        val sample = state.copy(title = if (arabic) "الشمال" else "North", subtitle = "S1 E3 · " + episode.name,
            stream = state.stream!!.copy(item = episode), nextEpisode = next, subtitleKey = null)
        rule.setContent {
            Frame(UiSettings(player = PlayerParts.of(form.value))) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    LocalPlayerFeatures provides PlayerFeatures(television(), source.value, false),
                ) {
                    Controls(
                        state = sample, playing = true, position = 724_000, buffered = 940_000, duration = 2_594_000, info = null,
                        onInfo = {}, onBack = {}, onPlayPause = {}, onSeekBack = {}, onSeekForward = {}, onSeek = {},
                        onAudio = {}, onSubtitles = {}, onOptions = {}, onLock = {}, onNext = {}, onCast = {},
                        drawingInsets = WindowInsets(0), audio = "English 5.1", next = listOf(next),
                    )
                }
            }
        }
        fun icon(id: Int) = rule.onNodeWithContentDescription(context.getString(id), substring = true)
        for (kind in PlayerParts.Form.entries) for (account in listOf(Source.JELLYFIN, Source.AURELIO)) {
            rule.runOnIdle { form.value = kind; source.value = account }
            val file = "$screen-$language-${kind.name.lowercase()}-${account.name.lowercase()}"
            shot(file)
            val bar = icon(R.string.player_seek_bar).getUnclippedBoundsInRoot()
            val time = rule.onNodeWithText("12:04").getUnclippedBoundsInRoot()
            val options = icon(R.string.player_options).getUnclippedBoundsInRoot()
            val nextButton = icon(R.string.player_next).getUnclippedBoundsInRoot()
            assertTrue(file, nextButton.left < options.left && bar.bottom <= nextButton.top)
            val screenBounds = rule.onRoot().getUnclippedBoundsInRoot()
            assertTrue(file, options.right <= screenBounds.right && options.right - options.left >= 48.dp && options.bottom - options.top >= 48.dp)
            if (screen == "portrait") assertTrue(file, time.bottom <= options.top)
            else assertTrue(file, time.top >= options.top && time.bottom <= options.bottom && options.right <= time.left)
            assertEquals(file, emptyList<String>(), rule.cutTexts())
            if (tv) {
                icon(R.string.player_seek_bar).assertIsFocused()
                for (id in listOf(R.string.player_elsewhere, R.string.player_back, R.string.player_lock, R.string.player_pause)) icon(id).assertDoesNotExist()
            } else {
                icon(R.string.player_elsewhere).assertIsDisplayed()
                icon(R.string.player_lock).assertIsDisplayed()
                val pause = icon(R.string.player_pause).getUnclippedBoundsInRoot()
                if (screen == "portrait") assertEquals(file, (screenBounds.bottom - screenBounds.top).value / 2, (pause.top.value + pause.bottom.value) / 2, 1f)
                assertTrue(file, pause.top >= icon(R.string.player_lock).getUnclippedBoundsInRoot().bottom && pause.bottom <= bar.top)
            }
        }
    }

    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi") fun tvEnglish() = variants("tv", false)
    @Test @Config(qualifiers = "ar-w960dp-h540dp-land-television-xhdpi") fun tvArabic() = variants("tv", true)
    @Test @Config(qualifiers = "en-w844dp-h390dp-land-xhdpi") fun wideEnglish() = variants("landscape", false)
    @Test @Config(qualifiers = "ar-w844dp-h390dp-land-xhdpi") fun wideArabic() = variants("landscape", true)
    @Test @Config(qualifiers = "en-w640dp-h360dp-land-xhdpi", fontScale = 1.3f) fun compactEnglish() = variants("compact", false)
    @Test @Config(qualifiers = "ar-w640dp-h360dp-land-xhdpi", fontScale = 1.3f) fun compactArabic() = variants("compact", true)
    @Test @Config(qualifiers = "en-w360dp-h780dp-xhdpi", fontScale = 1.3f) fun portraitEnglish() = variants("portrait", false)
    @Test @Config(qualifiers = "ar-w360dp-h780dp-xhdpi", fontScale = 1.3f) fun portraitLargeArabic() = variants("portrait", true)
}
