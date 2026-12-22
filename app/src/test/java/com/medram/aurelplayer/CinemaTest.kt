package com.medram.aurelplayer

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.FakeServer.Companion.item
import com.medram.aurelplayer.core.FakeServer.Companion.list
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.player.PlayRequest
import com.medram.aurelplayer.player.PlayerViewModel
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the server shows before a film. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CinemaTest {
    private val server = FakeServer()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val film = UUID(0, 2)
    private val intro = UUID(0, 3)
    private val vm by lazy { PlayerViewModel(app, app.client, app.settings, app.http, app.together) }

    @Before fun signIn() {
        app.client.use(Session(server.url, "Home", UUID(0, 1), "Ram", "k".repeat(32), "server"))
        server.on("GET /Items/$film/Intros", list(item(intro, "Coming soon")))
        listOf(film to "Spring", intro to "Coming soon").forEach { (id, name) ->
            val source = """{"Id":"${id.toString().replace("-", "")}","Name":"$name","Path":"/a.mkv","Protocol":"File","Type":"Default","IsRemote":false,"RunTimeTicks":6000000000,"SupportsTranscoding":true,"SupportsDirectStream":true,"SupportsDirectPlay":true,
                "ReadAtNativeFramerate":false,"IgnoreDts":false,"IgnoreIndex":false,"GenPtsInput":false,"IsInfiniteStream":false,"RequiresOpening":false,"RequiresClosing":false,"RequiresLooping":false,"SupportsProbing":true,"HasSegments":false,"TranscodingSubProtocol":"http","Container":"mkv","MediaStreams":[]}"""
            server.on("GET /Items/$id", item(id, name, more = """"RunTimeTicks":6000000000,"MediaSources":[$source]"""))
            server.on("POST /Items/$id/PlaybackInfo", """{"MediaSources":[$source],"PlaySessionId":"$name"}""")
        }
    }

    @After fun close() {
        runBlocking { app.settings.updatePlayer { it.copy(cinemaIntros = true) } }
        app.client.use(null)
        server.close()
    }

    /** The titles the player asked the server to play, in order. */
    private fun played() = server.asked.filter { it.path.endsWith("/PlaybackInfo") }.map { UUID.fromString(it.path.split('/')[2]) }.distinct()

    private fun until(what: String, done: () -> Boolean) {
        repeat(600) {
            if (done()) return
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
        }
        error("Never came to pass: $what; played ${played()}, ${vm.state.value.error}, asked ${server.asked.map { it.method + " " + it.path }}")
    }

    @Test fun anIntroRunsFirstAndCanBeSkipped() {
        vm.start(PlayRequest(film, fresh = true))
        until("the intro opens") { vm.state.value.before && played() == listOf(intro) }
        vm.skipIntros()
        until("the film opens") { played() == listOf(intro, film) }
        until("the film is shown") { vm.state.value.title == "Spring" }
        assertFalse(vm.state.value.before)
    }

    @Test fun anIntroThatDoesNotPlayGivesWayToTheFilm() {
        // The server of this test has no file for it, so the player gives up on it by itself.
        vm.start(PlayRequest(film, fresh = true))
        until("the film opens") { played() == listOf(intro, film) }
        assertFalse(vm.state.value.before)
    }

    @Test fun aFilmThatGoesOnHasNoIntro() {
        vm.start(PlayRequest(film))
        until("the film opens") { played() == listOf(film) }
        assertFalse(server.asked.any { it.path.endsWith("/Intros") })
    }

    @Test fun noneWhenTheyAreSwitchedOff() {
        runBlocking { app.settings.updatePlayer { it.copy(cinemaIntros = false) } }
        vm.start(PlayRequest(film, fresh = true))
        until("the film opens") { played() == listOf(film) }
        assertEquals(0, server.asked.count { it.path.endsWith("/Intros") })
    }
}
