package com.medram.aurelplayer

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Asked
import com.medram.aurelplayer.core.AurelLink
import com.medram.aurelplayer.core.Change
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Part
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.Wish
import com.medram.aurelplayer.wishes.AskedJob
import com.medram.aurelplayer.wishes.Asks
import com.medram.aurelplayer.wishes.tellAsked
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What was asked for from this device, remembered until it can be watched. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "ar")
class AskedTest {
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val server = FakeServer()
    private val key = "k".repeat(32)
    private val told = mutableListOf<String>()
    private var now = 1_800_000_000_000
    private val asks = Asks(app.aurel, app.settings, { now }) { asked, item -> told += "${asked.name} $item" }
    private val film = Wish("tt1", false, "ربيع", "2019")
    private val series = Wish("tt2", true, "المرفأ", "2024")

    @Before fun signIn() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        server.on("GET /aurel/hello", """{"Service":"Aurel Server","Name":"Home","Id":"server","Version":"5.3.02","Api":2}""")
        server.on("GET /k/$key/aurel/api/info", """{"userId":"${UUID(0, 1)}","userName":"Ram","version":"5.3.02","api":2,"request":true,"manage":false}""")
        server.on("POST /k/$key/aurel/api/request", """{"ok":true,"id":1,"state":"wanted"}""")
        app.client.use(Session("${server.url}/k/$key", "Home", UUID(0, 1), "Ram", AurelLink.PLACEHOLDER_TOKEN, "server"))
        runBlocking { app.settings.updateAsked { emptyList() }; app.aurel.look() }
    }

    @After fun close() {
        server.close()
        runBlocking { app.settings.updateAsked { emptyList() } }
        app.client.use(null)
    }

    private fun list() = runBlocking { app.settings.asked.first() }
    private fun ask(wish: Wish, had: Int = 0) = runBlocking { asks.ask(wish, had, Part.ALL, emptyList()) }

    /** The server still looks for [wish], of which it has [have], or does no longer when that is null. In the library it is [item]. */
    private fun title(wish: Wish, item: UUID?, have: Int? = null, whole: Boolean = true) {
        val row = have?.let { """{"service":"","type":"${if (wish.series) "series" else "movie"}","imdb":"${wish.imdb}","title":"${wish.name}","year":"","poster":"","ready":true,"have":$it,"aired":10}""" }
        server.on("GET /k/$key/aurel/api/wanted", """{"items":[${row.orEmpty()}],"unavailable":[${if (whole) "" else "\"radarr\""}]}""")
        server.on("GET /k/$key/aurel/api/item", """{"item":"${item ?: ""}"}""")
    }

    @Test fun aFilmIsToldOfOnceWhenItIsHere() {
        ask(film)
        assertEquals(listOf(Asked("tt1", false, "ربيع", 0, now)), list())
        title(film, null, have = 0)
        runBlocking { asks.check() }
        // The server has it and the library has not read it yet.
        title(film, null)
        runBlocking { asks.check() }
        // Nobody can tell while the service for films does not answer.
        title(film, UUID(0, 7), whole = false)
        runBlocking { asks.check() }
        assertEquals(emptyList<String>(), told)
        title(film, UUID(0, 7))
        runBlocking { asks.check(); asks.check() }
        assertEquals(listOf("ربيع ${UUID(0, 7)}"), told)
        assertEquals(emptyList<Asked>(), list())
    }

    @Test fun moreOfASeriesIsWaitedForWhereSomeIsHereAlready() {
        ask(series, had = 3)
        title(series, UUID(0, 9), have = 3)
        runBlocking { asks.check() }
        assertEquals("nothing new yet", emptyList<String>(), told)
        title(series, UUID(0, 9), have = 4)
        runBlocking { asks.check() }
        assertEquals(1, told.size)
    }

    @Test fun oneThatNeverComesIsForgottenInTheEnd() {
        ask(film)
        title(film, null, have = 0)
        now += 61L * 24 * 3_600_000
        runBlocking { asks.check() }
        assertEquals(emptyList<Asked>(), list())
        assertEquals(emptyList<String>(), told)
    }

    @Test fun aServerThatIsAwayForgetsNothing() {
        ask(film)
        server.close()
        runBlocking { asks.quietly() }
        assertEquals(1, list().size)
    }

    @Test fun anAskThatIsRefusedIsNotWaitedFor() {
        server.reply("POST /k/$key/aurel/api/request") { FakeServer.Reply(502, """{"error":"off","reason":"off"}""".toByteArray()) }
        assertTrue(runCatching { ask(film) }.isFailure)
        assertEquals(emptyList<Asked>(), list())
    }

    @Test fun theLibrarySaysWhenToLookAndAJobLooksBesides() {
        val scope = CoroutineScope(Dispatchers.Main)
        val changes = MutableSharedFlow<Change>(extraBufferCapacity = 4)
        val jobs = app.getSystemService(JobScheduler::class.java)
        asks.start(app, scope, changes)
        fun until(what: () -> Boolean) {
            val end = System.nanoTime() + 15_000_000_000
            while (!what() && System.nanoTime() < end) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
                Thread.sleep(10)
            }
            assertTrue(what())
        }
        ask(film)
        until { jobs.getPendingJob(AskedJob.ID) != null }
        title(film, UUID(0, 7))
        changes.tryEmit(Change.LIBRARY)
        // The app looks as well when it starts, and whoever is first tells it.
        until { told.size + shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.size == 1 }
        until { list().isEmpty() }
        until { jobs.getPendingJob(AskedJob.ID) == null }
        scope.cancel()
    }

    @Test fun theNoteOpensTheTitle() {
        tellAsked(app, Asked("tt1", false, "ربيع"), UUID(0, 7))
        val notes = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        val note = notes.single()
        assertEquals("ربيع", note.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertNotNull(note.extras.getCharSequence(Notification.EXTRA_TEXT))
        val intent: Intent = shadowOf(note.contentIntent).savedIntent
        assertEquals(UUID(0, 7).toString(), intent.getStringExtra(MainActivity.EXTRA_ITEM))
        assertEquals("server", intent.getStringExtra(MainActivity.EXTRA_SERVER))
    }
}
