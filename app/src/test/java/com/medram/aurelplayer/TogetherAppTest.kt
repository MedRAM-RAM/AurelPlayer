package com.medram.aurelplayer

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.PartyState
import com.medram.aurelplayer.core.Together
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The app in a group on a real Jellyfin server, with the same settings as the core's TogetherServerTest. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = LANDSCAPE)
class TogetherAppTest {
    private val address = System.getenv("AUREL_TEST_SERVER").orEmpty()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val scope = CoroutineScope(Dispatchers.Main + Job())

    /** Time goes by here and on the server alike. */
    private fun until(what: String, seconds: Int = 15, done: () -> Boolean) {
        val end = System.nanoTime() + seconds * 1_000_000_000L
        var last = System.nanoTime()
        while (!done()) {
            check(System.nanoTime() < end) { "Never came to pass: $what" }
            Thread.sleep(10)
            val now = System.nanoTime()
            shadowOf(Looper.getMainLooper()).idleFor((now - last) / 1_000_000, TimeUnit.MILLISECONDS)
            last = now
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> run(what: String, block: suspend () -> T): T {
        val answer = CompletableDeferred<T>()
        scope.launch { runCatching { block() }.fold(answer::complete, answer::completeExceptionally) }
        until(what) { answer.isCompleted }
        return answer.getCompleted()
    }

    @Test fun theGroupsFilmOpensHere() {
        assumeTrue(address.isNotEmpty())
        val (one, two) = System.getenv("AUREL_TEST_USERS").orEmpty().split(",")
        val word = System.getenv("AUREL_TEST_PASSWORD").orEmpty()
        val items = System.getenv("AUREL_TEST_ITEMS").orEmpty().split(",").map { UUID.fromString(it.replace(Regex("(.{8})(.{4})(.{4})(.{4})(.{12})"), "$1-$2-$3-$4-$5")) }
        val home = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val session = run("signed in") { app.client.login(address, one, word, "") }
        app.client.use(session)
        runBlocking { app.settings.saveSession(session) }

        app.getSharedPreferences("install", Context.MODE_PRIVATE).edit().putString("id", "test-other").commit()
        val other = JellyfinClient(app, "Aurel Player", "test")
        other.use(run("the other signed in") { other.login(address, two, word, "") })
        val peer = Together(other, scope)
        scope.launch { peer.listen() }
        run("a group is open") { peer.open("Evening") }
        assertTrue(run("it has a film") { peer.play(items, 0, 20_000) })
        peer.programme.value!!.now!!.let { turn -> peer.ready(turn.place, 20_000) }
        until("the other plays") { peer.party.value?.state == PartyState.PLAYING }

        val group = run("the group is found") { app.together.groups() }.single { it.name == "Evening" }
        run("joined") { app.together.join(group.id) }
        var opened: Intent? = null
        until("the player opens") { shadowOf(home.get()).nextStartedActivity.also { opened = it } != null }
        assertEquals(PlayerActivity::class.java.name, opened!!.component!!.className)

        home.pause().stop()
        val player = Robolectric.buildActivity(PlayerActivity::class.java, opened).setup()
        val vm = androidx.lifecycle.ViewModelProvider(player.get())[com.medram.aurelplayer.player.PlayerViewModel::class.java]
        until("the player knows its company") { vm.state.value.company != null }
        assertEquals(listOf(two), vm.state.value.company!!.people)
        until("the title is there") { vm.state.value.stream?.item?.id == items[0] }
        // Without a decoder nothing plays in a test, and that must not hold the other up.
        until("the other goes on") { peer.party.value?.state == PartyState.PLAYING }

        // Closing the player leaves the other to its film.
        player.get().finish()
        assertTrue(app.together.aside.value)
        player.pause().stop().destroy()
        home.restart().start().resume()
        assertNotNull(app.together.party.value)

        // What is started now is started for both.
        val next = run("the next title is known") { app.client.item(items[1]) }
        assertTrue(app.gathering.play(next, 0))
        until("the other has it too") { peer.programme.value?.now?.item == items[1] }
        until("and it opens here") { shadowOf(home.get()).nextStartedActivity?.component?.className == PlayerActivity::class.java.name }
        run("left") { app.together.leave() }
        run("closed") { peer.leave() }
        scope.cancel()
        app.client.use(null)
    }
}
