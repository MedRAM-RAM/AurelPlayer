package com.medram.aurelplayer

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Party
import com.medram.aurelplayer.core.PartyState
import com.medram.aurelplayer.core.Rights
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.TogetherContent
import com.medram.aurelplayer.ui.screens.TogetherPlate
import com.medram.aurelplayer.ui.screens.TogetherState
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The groups on the server, and the one this device is in. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TogetherPagesTest {
    @get:Rule val rule = createComposeRule()
    private val done = mutableListOf<String>()
    private val evening = Party(UUID(0, 1), "مجموعة سلمى", listOf("سلمى", "Omar"), PartyState.PLAYING)
    private val idle = Party(UUID(0, 2), "Ram's group", listOf("Ram"), PartyState.IDLE)
    private val both = Rights(joinGroups = true, openGroups = true)

    @Before fun seed() = SampleLibrary.seed()

    private fun state(party: Party? = null, groups: List<Party> = listOf(evening, idle), rights: Rights = both, note: String? = null, shared: Boolean = false, underWay: Boolean = party != null) = TogetherState(
        party, underWay, Loaded(Load.Ok(groups to rights)) {}, busy = false, note, shared,
        onOpen = { done += "open" }, onJoin = { done += "join ${it.name}" }, onLeave = { done += "leave" }, onReturn = if (underWay) ({ done += "return" }) else null,
    )

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            AurelTheme(Look.STAGE) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    Box(if (television()) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier) { content() }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shoot(name: String, dialog: Boolean = false) = SampleLibrary.shoot(rule, name, dialog)

    @Test fun joinsAGroupOrOpensOne() {
        show { TogetherContent(state(), {}) }
        shoot("together-phone")
        rule.onNodeWithText("مجموعة سلمى", substring = true).performClick()
        rule.onNodeWithText("مجموعة جديدة").performClick()
        rule.runOnIdle { assertEquals(listOf("join مجموعة سلمى", "open"), done) }
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteStartsOnTheFirstGroup() {
        show { TogetherContent(state(), {}) }
        shoot("together-tv")
        rule.onNodeWithText("مجموعة سلمى", substring = true).assertIsFocused()
    }

    @Test fun insideAGroup() {
        show { TogetherContent(state(evening), {}) }
        shoot("together-inside-phone")
        rule.onNodeWithText("العودة إلى الفيلم").performClick()
        rule.onNodeWithText("مغادرة المجموعة").performClick()
        rule.onNodeWithText("مجموعة جديدة").assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf("return", "leave"), done) }
    }

    @Test fun aGroupWithoutAFilmIsToldToChooseOne() {
        show { TogetherContent(state(idle, underWay = false), {}) }
        rule.onNodeWithText("اختر أي عنوان", substring = true).assertExists()
        rule.onNodeWithText("العودة إلى الفيلم").assertDoesNotExist()
    }

    @Test fun whoMayNotIsToldSo() {
        show { TogetherContent(state(groups = emptyList(), rights = Rights()), {}) }
        rule.onNodeWithText("الخادم لا يسمح", substring = true).assertExists()
        rule.onNodeWithText("مجموعة جديدة").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun overThePlayer() {
        show { PlateDialog({}) { TogetherPlate(state()) } }
        shoot("together-plate-landscape", dialog = true)
    }
}

/** What is started while this device is in a group. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class GatheringTest {
    private val server = FakeServer()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val film = Item(UUID(0, 2), "Spring", ItemKind.MOVIE, runtimeMs = 6_000_000, positionMs = 60_000)
    private val group = UUID(0, 9)

    @Before fun signIn() {
        app.client.use(Session(server.url, "Home", UUID(0, 1), "Ram", "k".repeat(32), "server"))
    }

    @After fun close() {
        app.client.use(null)
        server.close()
    }

    @Test fun withoutAGroupTheTitleIsThisDevicesOwn() {
        assertFalse(app.gathering.play(film))
        shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS)
        assertFalse(server.asked.any { it.path.startsWith("/SyncPlay") })
    }
}
