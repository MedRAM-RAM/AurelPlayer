package com.medram.aurelplayer.player

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.SubtitleEdge
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SIDEWAYS = "ar-w844dp-h390dp-land-xhdpi"
private const val UPRIGHT = "ar-w360dp-h780dp-xhdpi"
private const val TELEVISION = "ar-w960dp-h540dp-land-television-xhdpi"

/** What the panels for sound and subtitles say and do. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SIDEWAYS)
class PlayerPanelsTest {
    @get:Rule val rule = createComposeRule()
    private var picked by mutableStateOf("الإنجليزية")
    private var preferred by mutableStateOf("")
    private var boost by mutableIntStateOf(100)
    private var tools = 0

    /** A film behind the panel, and everything from the right as in Arabic. */
    @Composable
    private fun Frame(content: @Composable BoxScope.() -> Unit) = MaterialTheme(colorScheme = darkColorScheme(primary = Color.White, onPrimary = Color.Black)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(Modifier.fillMaxSize().background(remember { Brush.linearGradient(listOf(Color(0xFF3A5068), Color(0xFF1B2333), Color(0xFF6B5A40))) }), content = content)
        }
    }

    private fun audio() = rule.setContent {
        Frame {
            fun sound(name: String, detail: String?, channels: String, language: String) = Sound(name, detail, channels, language, picked == name) { picked = name }
            AudioPanel(
                listOf(sound("الإنجليزية", "Dolby Atmos", "7.1", "eng"), sound("العربية", "دبلجة · AAC", "Stereo", "ara"), sound("اليابانية", "Dolby Digital Plus", "5.1", "jpn")),
                preferred, boost, { it.pick() }, { preferred = it }, { boost = it }, { tools++ }, {}, Modifier.align(Alignment.CenterEnd).width(424.dp).fillMaxHeight(),
            )
        }
    }

    private val titles = PlayerUiState(
        title = "كامينانديس", loading = false, subtitleKey = "s:1", subtitleOffsetMs = 350,
        subtitles = listOf(
            SubtitleOption("s:1", "Aurel 1", "ara", codec = "srt", external = true, isDefault = true), SubtitleOption("s:2", "Netflix", "ara", codec = "ass"),
            SubtitleOption("s:3", "للكلام الأجنبي فقط", "ara", codec = "srt", forced = true), SubtitleOption("s:4", "SDH", "eng", codec = "srt", hearingImpaired = true),
            SubtitleOption("s:5", "Blu-ray", "eng", codec = "pgssub", imageOrdinal = 0), SubtitleOption("s:6", "Français", "fre", codec = "srt"), SubtitleOption("s:7", "Forced", "ger", codec = "srt"),
        ),
    )

    /** The panels where the player puts them, in the order a viewer meets them. */
    private fun pictures(name: String, vararg edges: PanelEdge) {
        var shown by mutableIntStateOf(0)
        var s by mutableStateOf(PlayerSettings())
        val side = edges.first()
        rule.setContent {
            Frame {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val edge = if (shown == 3) PanelEdge.TOP else if (shown == 2) edges.last() else side
                    if (shown == 2) {
                        // Keep the preview in the part of the video left visible by the panel.
                        val preview = when {
                            edge == PanelEdge.END -> Modifier.fillMaxSize().padding(end = (maxWidth * 0.44f).coerceIn(320.dp, 420.dp))
                            maxHeight > maxWidth -> Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.28f)
                            else -> Modifier.fillMaxSize()
                        }
                        SubtitleSample(s, preview)
                    }
                    CompositionLocalProvider(LocalPanelEdge provides edge) {
                        Box(panelPlace(edge), propagateMinConstraints = true) {
                            androidx.compose.runtime.key(shown) {
                                when (shown) {
                                    0 -> AudioPanel(
                                        listOf(Sound("الإنجليزية", "Dolby Atmos", "7.1", "eng", true) {}, Sound("العربية", "دبلجة · AAC", "Stereo", "ara", false) {}, Sound("اليابانية", "Dolby Digital Plus", "5.1", "jpn", false) {}),
                                        "", 100, {}, {}, {}, {}, {}, Modifier,
                                    )
                                    1 -> SubtitlesPanel(titles, {}, {}, {}, {}, Modifier)
                                    2 -> SubtitleStylePanel(s, { s = it(s) }, {}, Modifier)
                                    3 -> SubtitleSyncPanel(titles.copy(subtitleOffsetMs = 2_340, sync = Sync.MOVED), { 0 }, {}, {}, {}, {}, Modifier)
                                    else -> Box(Modifier.fillMaxSize()) { SyncNotice(Modifier.align(Alignment.TopCenter).padding(top = 20.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        for ((i, what) in listOf("audio", "subs", "style", "sync", "notice").withIndex()) {
            rule.runOnIdle { shown = i }
            shoot("panel-$name-$what")
            rule.waitForIdle()
            assertEquals("cut off in $what", emptyList<String>(), rule.cutTexts())
        }
    }

    @Test fun picturesSideways() = pictures("side", PanelEdge.END)
    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi") fun picturesOnASmallPhone() = pictures("small", PanelEdge.BOTTOM, PanelEdge.TOP)
    @Test @Config(qualifiers = UPRIGHT, fontScale = 1.3f) fun picturesInLargeLetters() = pictures("large", PanelEdge.BOTTOM, PanelEdge.TOP)
    @Test @Config(qualifiers = UPRIGHT) fun picturesUpright() = pictures("up", PanelEdge.BOTTOM, PanelEdge.TOP)
    @Test @Config(qualifiers = TELEVISION) fun picturesOnATelevision() = pictures("tv", PanelEdge.END, PanelEdge.TOP)

    private fun shoot(name: String) {
        val out = System.getenv("SHOT_DIR")?.let { File(it).resolve("out") }?.apply { mkdirs() } ?: return
        rule.waitForIdle()
        out.resolve("$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(vararg codes: Int) = codes.forEach {
        rule.onRoot().performKeyInput { pressKey(Key(it)) }
        rule.waitForIdle()
    }

    @Test
    fun aSoundIsPickedAndKeptForLater() {
        audio()
        shoot("panel-audio-phone")
        rule.onNodeWithText("العربية").performClick()
        rule.onNodeWithText("العربية").assertIsSelected()
        rule.onNodeWithText("ابدأ دائمًا بالعربية", substring = true).performClick().assertIsOn()
        assertEquals("ara", preferred)
    }

    @Test
    @Config(qualifiers = TELEVISION)
    fun theRemoteWalksThroughTheSound() {
        audio()
        shoot("panel-audio-tv")
        rule.onNodeWithText("الإنجليزية").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        rule.onNodeWithText("العربية").assertIsSelected()
    }

    @Test
    @Config(qualifiers = TELEVISION)
    fun theStyleOfSubtitlesOnATelevision() {
        var s by mutableStateOf(PlayerSettings())
        rule.setContent {
            Frame {
                SubtitleSample(s, Modifier.fillMaxSize())
                CompositionLocalProvider(LocalPanelEdge provides PanelEdge.TOP) { SubtitleStylePanel(s, { s = it(s) }, {}, Modifier.align(Alignment.TopCenter).fillMaxWidth()) }
            }
        }
        shoot("panel-style-tv")
        rule.onNodeWithText("واضح").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_CENTER)
        rule.onNodeWithText("سينمائي").assertIsSelected()
        assertEquals(SubtitleEdge.SHADOW, s.subtitleEdge)
        shoot("panel-style-cinema-tv")
    }

    @Test
    fun aStyleLeavesSizeAndPlaceAlone() {
        val mine = PlayerSettings(subtitleSize = 1.4f, subtitleBottomPercent = 20)
        for (p in SubtitlePreset.entries) p.on(mine).let { assertEquals(1.4f, it.subtitleSize); assertEquals(20, it.subtitleBottomPercent) }
        assertEquals(PlayerSettings(), SubtitlePreset.CLEAR.on(PlayerSettings()))
        val boxed = SubtitlePreset.BOXED.on(mine)
        assertTrue(boxed.subtitleBackground)
        assertFalse(SubtitlePreset.CINEMA.on(boxed).subtitleBackground)
    }

    @Test
    fun soundHasTheNamesOnTheBox() {
        assertEquals("Dolby Atmos", SoundNames.codec("audio/eac3-joc", null))
        assertEquals("Dolby Digital Plus", SoundNames.codec("audio/eac3", null))
        assertEquals("Dolby Digital", SoundNames.codec("audio/ac3", null))
        assertEquals("Dolby TrueHD", SoundNames.codec("audio/true-hd", null))
        assertEquals("DTS-HD", SoundNames.codec("audio/vnd.dts.hd", null))
        assertEquals("AAC", SoundNames.codec("audio/mp4a-latm", null))
        assertEquals("MP3", SoundNames.codec("audio/mpeg", null))
        assertEquals("FLAC", SoundNames.codec("flac", null))
        assertNull(SoundNames.codec(null, null))
        assertEquals(listOf(null, "Mono", "Stereo", "5.1", "7.1"), listOf(-1, 1, 2, 6, 8).map(SoundNames::channels))
    }
}
