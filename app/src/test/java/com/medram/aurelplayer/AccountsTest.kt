package com.medram.aurelplayer

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.DeadObjectException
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
import com.medram.aurelplayer.core.AurelLink
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.JellyfinClient.Welcome
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Refusal
import com.medram.aurelplayer.core.Refused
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
import org.robolectric.shadows.ShadowContentResolver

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

    private val key = "k".repeat(32)
    private val json = mapOf("Content-Type" to "application/json")

    /** The link of [ram], opened by somebody else. */
    private val shared = Session("${server.url}/k/${ram.token}", "Home", ram.userId, "Ram", AurelLink.PLACEHOLDER_TOKEN, "server")

    /** The gateway with one link, that of [person]. */
    private fun link(person: Session) {
        val hello = """{"Service":"Aurel Server","Name":"Home","Id":"server","Version":"5.4.01","Api":3}"""
        server.on("GET /aurel/hello", hello).on("GET /k/$key/aurel/hello", hello)
        server.on("GET /k/$key/System/Info/Public", """{"Id":"server","ServerName":"Home","Version":"10.11.0"}""")
        server.reply("GET /k/$key/Users/Me") { FakeServer.Reply(200, known(person).toByteArray(), json) }
    }

    @Test fun whoeverSharedAnAccountGoesOnAsThemselves() {
        link(salma)
        server.on("POST /k/${ram.token}/aurel/api/person", """{"key":"$key","user":"Salma","port":8097}""")
        run { app.accounts.welcome(shared) }
        run { app.accounts.goOnAs("Salma") }
        assertEquals("${server.url}/k/$key", app.client.session?.serverUrl)
        assertEquals(salma.userId, app.client.session?.userId)
        until("the shared account is gone from here") { app.accounts.all.value.map { it.userId } == listOf(salma.userId) }
    }

    @Test fun withoutAnAccountOfTheirOwnTheSharedOneStays() {
        server.reply("POST /k/${ram.token}/aurel/api/person") { FakeServer.Reply(400, """{"reason":"bad_name"}""".toByteArray(), json) }
        run { app.accounts.welcome(shared) }
        assertEquals(Refusal.BAD_NAME, (run { runCatching { app.accounts.goOnAs("Salma") } }.exceptionOrNull() as Refused).why)
        assertEquals(ram.userId, app.client.session?.userId)
        assertEquals(ram.userId, run { app.settings.currentSession() }?.userId)
    }

    /** Aurel Server on this device as far as another app sees it. */
    private class Provider(private val say: (String, String?) -> Bundle) : ContentProvider() {
        val asked = mutableListOf<String>()
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle { asked += listOfNotNull(method, arg).joinToString(" "); return say(method, arg) }
        override fun onCreate() = true
        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
        override fun getType(u: Uri): String? = null
        override fun insert(u: Uri, v: ContentValues?): Uri? = null
        override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    }

    private fun provide(authority: String = ServerHere.AUTHORITY, say: (String, String?) -> Bundle) =
        Provider(say).also { ShadowContentResolver.registerProviderInternal(authority, it) }

    private fun says(vararg pairs: Pair<String, Any>) = Bundle().apply { pairs.forEach { (k, v) -> if (v is Int) putInt(k, v) else putString(k, v as String) } }

    @Test fun theServerOnThisDeviceLetsItsPeopleInWithoutAnAddress() {
        link(salma)
        var ready = false
        val provider = provide { method, _ ->
            when {
                method == "people" && !ready -> { ready = true; says("error" to "starting") }
                method == "people" -> says("people" to """[{"id":"1","name":"Ram"},{"id":"2","name":"Salma"}]""")
                else -> says("key" to key, "port" to server.url.substringAfterLast(':').toInt(), "serverId" to "server")
            }
        }
        var waited = 0
        val people = run { app.here.people { waited++ } }
        assertEquals(listOf("Ram", "Salma"), people.map { it.name })
        assertEquals("a library that starts is waited for", 1, waited)
        val session = run { app.here.enter(people[1]) }
        assertEquals("${server.url}/k/$key", session.serverUrl)
        assertEquals(salma.userId, session.userId)
        assertEquals(listOf("people", "people", "link 2"), provider.asked)
    }

    @Test fun twoServersOnThisDeviceAreAskedApart() {
        provide { _, _ -> says("people" to """[{"id":"1","name":"Ram"}]""") }
        provide(ServerHere.Server.YTSTOR.authority) { _, _ -> says("people" to """[{"id":"9","name":"Sara"}]""") }
        val all = run { ServerHere.Server.entries.flatMap { app.here.people(it) } }
        assertEquals(listOf(ServerHere.Server.AUREL to "Ram", ServerHere.Server.YTSTOR to "Sara"), all.map { it.server to it.name })
    }

    @Test fun aServerAppSendsItsOwnerToItsOwnLibrary() {
        app.accounts.joinHere("com.medram.ytstor")
        assertEquals(ServerHere.Server.YTSTOR, app.accounts.joiningHere.value)
        app.accounts.joinHere(null)
        assertEquals("Aurel Server sends no name", ServerHere.Server.AUREL, app.accounts.joiningHere.value)
    }

    @Test fun aServerThatRefusesSaysWhy() {
        for ((word, why) in listOf("off" to ServerHere.Why.OFF, "gateway" to ServerHere.Why.GATEWAY, "no_user" to ServerHere.Why.NO_USER, "caller" to ServerHere.Why.CALLER, "?" to ServerHere.Why.FAILED)) {
            provide { _, _ -> says("error" to word) }
            assertEquals(why, (run { runCatching { app.here.people() } }.exceptionOrNull() as ServerHere.Refused).why)
        }
    }

    @Test fun aServerThatDiesMeanwhileIsAskedAgain() {
        var deaths = 2
        val provider = provide { _, _ -> if (deaths-- > 0) throw DeadObjectException() else says("people" to """[{"id":"1","name":"Ram"}]""") }
        assertEquals(listOf("Ram"), run { app.here.people() }.map { it.name })
        assertEquals(3, provider.asked.size)
    }

    @Test fun aServerThatNeverAnswersIsGivenUp() {
        val provider = provide { _, _ -> throw DeadObjectException() }
        assertEquals(ServerHere.Why.FAILED, (run { runCatching { app.here.people() } }.exceptionOrNull() as ServerHere.Refused).why)
        assertEquals(4, provider.asked.size)
    }
}
