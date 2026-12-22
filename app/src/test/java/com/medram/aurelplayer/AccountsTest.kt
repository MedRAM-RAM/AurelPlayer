package com.medram.aurelplayer

import android.os.Looper
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.JellyfinClient.Welcome
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.ui.screens.AdmitDialog
import com.medram.aurelplayer.ui.screens.WhoContent
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Who is watching, and the way in for another device. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WhoScreenTest {
    @get:Rule val rule = createComposeRule()
    private val ram = Session("http://127.0.0.1:1", "المنزل", UUID(0, 1), "Ram", "a", "one")
    private val salma = Session("http://127.0.0.1:1", "المنزل", UUID(0, 2), "سلمى", "b", "one")
    private val guest = Session("http://127.0.0.1:1", "Studio", UUID(0, 3), "Omar", "c", "two")
    private val done = mutableListOf<String>()

    @Before fun seed() = SampleLibrary.seed()

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { AurelTheme(Look.STAGE) { Surface { content() } } }
        rule.waitForIdle()
    }

    private fun who(vararg people: Session, entering: Session? = null, note: String? = null) =
        show { WhoContent(people.toList(), entering, note, { done += it.userName }, { done += "add" }) { done += "remove ${it.userName}" } }

    @Test fun oneTapComesIn() {
        who(ram, salma, guest)
        SampleLibrary.shoot(rule, "who-phone", false)
        rule.onNodeWithText("سلمى", useUnmergedTree = true).performClick()
        rule.onNodeWithText("إضافة حساب", useUnmergedTree = true).performClick()
        rule.runOnIdle { assertEquals(listOf("سلمى", "add"), done) }
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteStartsOnTheFirst() {
        who(ram, salma)
        SampleLibrary.shoot(rule, "who-tv", false)
        rule.onNodeWithText("Ram").assertIsFocused()
        rule.onNodeWithText("المنزل").assertDoesNotExist()
    }

    @Test fun removingAsksFirst() {
        who(ram, salma)
        rule.onNodeWithText("إزالة حساب").performClick()
        rule.onNodeWithText("سلمى", useUnmergedTree = true).performClick()
        SampleLibrary.shoot(rule, "who-remove-phone", true)
        rule.runOnIdle { assertTrue(done.isEmpty()) }
        rule.onNodeWithText("إزالة").performClick()
        rule.runOnIdle { assertEquals(listOf("remove سلمى"), done) }
    }

    @Test fun nothingElseOpensWhileOneDoes() {
        who(ram, salma, entering = ram)
        rule.onNodeWithText("سلمى", useUnmergedTree = true).performClick()
        rule.runOnIdle { assertTrue(done.isEmpty()) }
    }

    @Test fun aCodeLetsAnotherDeviceIn() {
        val asked = mutableListOf<String>()
        show { AdmitDialog({ asked += it; it == "123456" }) { done += "closed" } }
        rule.onNode(hasSetTextAction()).performTextInput("٠٠٠ ٠٠٠")
        rule.onNodeWithText("السماح بالدخول").assertIsEnabled().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("لا يوجد جهاز", substring = true).assertExists()
        SampleLibrary.shoot(rule, "admit-phone", true)
        rule.runOnIdle { assertEquals(listOf("000000"), asked) }
    }
}

/** Going from one account to another. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AccountsTest {
    private val server = FakeServer()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private val ram = Session(server.url, "Home", UUID(0, 1), "Ram", "r".repeat(32), "server")
    private val salma = Session(server.url, "Home", UUID(0, 2), "Salma", "s".repeat(32), "server")

    @After fun close() {
        run { app.accounts.all.value.forEach { app.settings.forget(it) }; app.settings.clearSession() }
        app.accounts.choosing.value = false
        app.client.use(null)
        scope.cancel()
        server.close()
    }

    private fun until(what: String, done: () -> Boolean) {
        repeat(1_000) {
            if (done()) return
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
        }
        error("Never came to pass: $what")
    }

    private fun <T> run(block: suspend () -> T): T {
        val answer = scope.async { block() }
        until("an answer") { answer.isCompleted }
        return runBlocking { answer.await() }
    }

    private fun known(user: Session) = """{"Name":"${user.userName}","Id":"${user.userId}","ServerId":"server","HasPassword":true,"HasConfiguredPassword":true,"HasConfiguredEasyPassword":false,"EnableAutoLogin":false}"""

    /** Knows both by their tokens; a token that is not in [welcome] is turned away. */
    private fun answer(vararg welcome: Session) = server.reply("GET /Users/Me") { ask ->
        welcome.firstOrNull { it.token in ask.auth.orEmpty() }?.let { FakeServer.Reply(200, known(it).toByteArray(), mapOf("Content-Type" to "application/json")) } ?: FakeServer.Reply(401)
    }

    @Test fun oneGoesAndTheOtherComes() {
        answer(ram, salma)
        run { app.accounts.welcome(salma); app.accounts.welcome(ram) }
        until("both are known") { app.accounts.all.value.size == 2 }
        app.accounts.choosing.value = true
        assertEquals(Welcome.WELCOME, run { app.accounts.enter(salma) })
        assertEquals(salma.userId, app.client.session?.userId)
        assertEquals(salma.userId, run { app.settings.currentSession() }?.userId)
        assertFalse(app.accounts.choosing.value)
        assertEquals(2, app.accounts.all.value.size)
    }

    @Test fun whoeverIsTurnedAwayIsNotSignedIn() {
        answer(ram)
        run { app.accounts.welcome(salma); app.accounts.welcome(ram) }
        until("both are known") { app.accounts.all.value.size == 2 }
        assertEquals(Welcome.REFUSED, run { app.accounts.enter(salma) })
        assertNull(app.client.session)
        assertNull(run { app.settings.currentSession() })
        assertEquals("nobody is forgotten", 2, app.accounts.all.value.size)
    }

    @Test fun choosingTheSameAccountChangesNothing() {
        run { app.accounts.welcome(ram) }
        app.accounts.choosing.value = true
        assertEquals(Welcome.WELCOME, run { app.accounts.enter(ram) })
        assertFalse(app.accounts.choosing.value)
        assertTrue(server.asked.isEmpty())
    }
}
