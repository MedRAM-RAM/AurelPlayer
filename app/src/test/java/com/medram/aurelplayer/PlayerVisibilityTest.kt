@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.medram.aurelplayer

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Chapter
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.Source
import com.medram.aurelplayer.core.SourceSupport
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.player.PlayerAppearance
import com.medram.aurelplayer.player.PlayerHost
import com.medram.aurelplayer.player.PlayerScreen
import com.medram.aurelplayer.player.PlayerUiState
import com.medram.aurelplayer.player.PlayerViewModel
import com.medram.aurelplayer.player.Shortcut
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private const val PLAYER_TV = "en-w960dp-h540dp-land-television-xhdpi"

/** Exercise the real panel host and Back handlers without loading a movie or contacting a server. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "en-w844dp-h390dp-land-xhdpi")
class PlayerVisibilityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val vm = PlayerViewModel(app, app.client, app.settings, app.http)
    private var cast = 0
    private var pip = 0
    private var engine: ExoPlayer? = null

    private fun open(origin: Source, menu: PlayerParts.Menu = PlayerParts.Menu.PANEL, local: Boolean = false) {
        val host = object : PlayerHost {
            override val source = origin
            override val pipSupported = true
            override val canHandOver = true
            override val canGather = true
            override val externalPlayerUrl: String? = null
            override fun handOver() { cast++ }
            override fun enterPip() { pip++ }
            override fun close() = Unit
            override fun pickSubtitleFile() = Unit
            override fun setBrightness(value: Float) = Unit
            override fun brightness() = -1f
            override fun openExternal(url: String) = Unit
        }
        val item = Item(UUID(0, 1), "Evening", ItemKind.EPISODE, seriesId = UUID(0, 2), chapters = listOf(Chapter("Opening", 0)))
        val state = PlayerUiState(
            title = "Dusk", loading = false, mpv = true, episodes = listOf(item), nextEpisode = item,
            settings = PlayerSettings(buttons = Shortcut.encode(Shortcut.entries), backgroundPlayback = true),
            stream = StreamInfo(item, "", PlayMethod.DIRECT_PLAY, "x", null, null, null, null, null, null, null,
                emptyList(), emptyList(), emptyList(), SourceSupport(true, false, null), local = local),
        )
        // Keep the published player API unchanged. Only the UI state and an idle player are needed.
        rule.runOnUiThread {
            engine = ExoPlayer.Builder(app).build()
            fun field(name: String) = PlayerViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }
            field("exo").set(vm, engine)
            @Suppress("UNCHECKED_CAST")
            val flow = field("_state").get(vm) as MutableStateFlow<PlayerUiState>
            flow.value = state
        }
        rule.setContent {
            MaterialTheme {
                PlayerAppearance(UiSettings(player = PlayerParts.of(PlayerParts.Form.LOGOS).copy(menu = menu))) {
                    PlayerScreen(vm, host, inPip = false)
                }
            }
        }
    }

    @After fun release() {
        rule.runOnUiThread { engine?.release() }
    }

    private fun text(label: String) = rule.onNodeWithText(label)
    private fun icon(label: String) = rule.onNodeWithContentDescription(label)
    private fun absent(vararg labels: String) = labels.forEach {
        text(it).assertDoesNotExist()
        icon(it).assertDoesNotExist()
    }
    private fun remote() {
        rule.onAllNodes(isFocused()).assertCountEquals(1)
        rule.onNode(isFocused()).assertIsDisplayed()
        absent("Close", "Lock screen", "Minimize (mini player)", "Rotate screen", "Picture in picture",
            "Screenshot", "Add file", "Keep audio playing in the background")
    }
    private fun back() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }
    private fun press(key: Key) = rule.onRoot().performKeyInput { pressKey(key) }

    private fun SemanticsNodeInteraction.chooseWithRemote() {
        requestFocus()
        assertIsFocused().assertIsDisplayed()
        press(Key.DirectionCenter)
    }

    @Test @Config(qualifiers = PLAYER_TV)
    fun everyPanelTakesTheRemoteAndBackReturnsToItsParent() {
        open(Source.JELLYFIN)
        val timeline = icon("Playback position")
        timeline.assertIsFocused()
        absent("Back", "Continue on another device", "Pause", "Play")
        remote()
        press(Key.DirectionDown)
        // All shortcuts were requested, including the three which a TV cannot use.
        repeat(7) { press(Key.DirectionRight) }
        icon("Player options").assertIsFocused()
        press(Key.DirectionUp)
        timeline.assertIsFocused()
        press(Key.DirectionDown)
        icon("Player options").assertIsFocused()
        press(Key.DirectionCenter)
        text("Fit").assertIsFocused()
        text("Playback tools").assertIsDisplayed()
        text("Continue on another device").assertExists()
        remote()
        text("Playback tools").chooseWithRemote()
        remote()
        for (page in listOf("Episodes", "Chapters", "Sleep timer", "Sound and equalizer", "Picture settings", "Customize buttons")) {
            text(page).chooseWithRemote()
            text(page).assertExists()
            remote()
            back()
            text("Playback tools").assertExists()
            remote()
        }
        back()
        text("Continue on another device").assertExists()
        remote()
        for (page in listOf("Audio", "Quality", "Speed", "Subtitles")) {
            text(page).chooseWithRemote()
            remote()
            when (page) {
                "Audio" -> icon("Equalizer and more").assertExists()
                "Quality" -> text("Original").assertIsFocused()
                "Speed" -> text("Normal").assertIsFocused()
                "Subtitles" -> text("Off").assertIsFocused()
            }
        }
        for (tool in listOf("Style", "Timing", "Search")) {
            icon(tool).chooseWithRemote()
            remote()
            back()
            icon(tool).assertExists()
            remote()
        }
        back()
        timeline.assertIsFocused()
    }

    @Test @Config(qualifiers = PLAYER_TV)
    fun aurelioWheelsHaveNoQualityFilePickerOrCloseButton() {
        open(Source.AURELIO, PlayerParts.Menu.REELS)
        icon("Playback position").assertIsFocused()
        press(Key.DirectionDown)
        icon("Audio").assertIsFocused()
        press(Key.DirectionRight)
        icon("Subtitles").assertIsFocused()
        press(Key.DirectionCenter)
        icon("Subtitles").assertIsFocused()
        remote()
        absent("Quality", "Watch together")
        icon("Search").assertExists()
        icon("Player options").chooseWithRemote()
        text("Continue on another device").assertExists()
        absent("Quality", "Watch together")
        remote()
        back()
        icon("Playback position").assertIsFocused()
    }

    @Test fun phoneHasCastLockMinimizeQualityAndPipInOptions() {
        open(Source.JELLYFIN)
        icon("Continue on another device").performClick()
        assertEquals(1, cast)
        icon("Lock screen").assertExists()
        icon("Minimize (mini player)").assertExists()
        absent("Picture in picture")
        icon("Player options").performClick()
        text("Watch together").assertExists()
        text("Quality").performClick()
        text("Original").assertExists()
        icon("Player options").performClick()
        text("Picture in picture").performClick()
        assertEquals(1, pip)
    }

    @Test fun aurelioKeepsCastAndSubtitleSearch() {
        open(Source.AURELIO)
        icon("Continue on another device").performClick()
        assertEquals(1, cast)
        absent("Quality", "Watch together")
        icon("Subtitles").performClick()
        icon("Search").assertExists()
        icon("Add file").assertExists()
        absent("Quality")
        icon("Player options").performClick()
        text("Playback tools").assertExists()
        absent("Quality", "Watch together", "Continue on another device")
    }

    @Test fun localPlaybackHasNoServerActions() {
        open(Source.JELLYFIN, local = true)
        icon("Player options").performClick()
        text("Playback tools").assertExists()
        absent("Quality", "Watch together")
    }
}
