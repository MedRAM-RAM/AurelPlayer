package com.medram.aurelplayer.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Two devices watch together on a real Jellyfin server: AUREL_TEST_SERVER is its address, AUREL_TEST_USERS two names,
 * AUREL_TEST_PASSWORD the password of both, AUREL_TEST_ITEMS two titles of three minutes or more. Left out without them.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TogetherServerTest {
    private val address = System.getenv("AUREL_TEST_SERVER").orEmpty()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)

    private inner class Seat(name: String, slow: Long, pace: Double = 1.0) {
        val client: JellyfinClient
        val together: Together
        val deck = FakeDeck({ System.nanoTime() / 1_000_000 }, slow, pace)
        val follower: Follower
        val news = mutableListOf<PartyNews>()

        init {
            context.getSharedPreferences("install", Context.MODE_PRIVATE).edit().putString("id", "test-$name").commit()
            client = JellyfinClient(context, "Aurel Player", "test")
            together = Together(client, scope)
            follower = Follower(together, deck, scope)
        }

        suspend fun sit(name: String) {
            client.use(client.login(address, name, System.getenv("AUREL_TEST_PASSWORD").orEmpty(), ""))
            scope.launch { together.listen() }
            scope.launch { together.cues.collect { follower.on(it) } }
            scope.launch { together.news.collect { news += it; if (it is PartyNews.Back) follower.back() } }
            scope.launch {
                var open: UUID? = null
                together.programme.collect {
                    val now = it?.now ?: return@collect
                    if (now.place == open) return@collect
                    open = now.place
                    deck.pause()
                    deck.seek(it.startMs)
                    follower.opened(now.place)
                }
            }
        }
    }

    private suspend fun until(what: String, ms: Long = 8_000, test: () -> Boolean) = try {
        withTimeout(ms) { while (!withContext(main) { test() }) delay(50) }
    } catch (e: Exception) {
        throw AssertionError("not in time: $what", e)
    }

    private suspend fun apart(a: Seat, b: Seat): Long = withContext(main) { abs(a.deck.positionMs - b.deck.positionMs) }

    @Test fun twoDevicesStayTogether() {
        assumeTrue(address.isNotEmpty())
        val (one, two) = System.getenv("AUREL_TEST_USERS").orEmpty().split(",")
        val items = System.getenv("AUREL_TEST_ITEMS").orEmpty().split(",").map { UUID.fromString(it.replace(Regex("(.{8})(.{4})(.{4})(.{4})(.{12})"), "$1-$2-$3-$4-$5")) }
        runBlocking {
            val a = Seat("a", slow = 300)
            val b = Seat("b", slow = 1_200, pace = 1.004)
            a.sit(one); b.sit(two)
            a.together.open("Friday")
            assertEquals(listOf("Friday"), b.together.groups().map { it.name })
            assertTrue(withContext(main) { a.together.play(items, 0, 20_000) })
            until("a alone") { a.deck.playing }
            delay(1_500)

            b.together.join(b.together.groups().single().id)
            until("b with a") { a.deck.playing && b.deck.playing && a.together.party.value?.people?.size == 2 }
            delay(2_500)
            assertTrue("apart ${apart(a, b)}", apart(a, b) < 150)
            assertTrue("${a.news}", a.news.any { it is PartyNews.Came })

            b.together.pause()
            until("both still") { !a.deck.playing && !b.deck.playing }
            delay(300)
            assertTrue("apart ${apart(a, b)}", apart(a, b) < 300)

            a.together.seek(90_000)
            until("both there") { a.deck.positionMs == 90_000L && b.deck.positionMs == 90_000L }
            delay(1_500)
            assertFalse(a.deck.playing)
            a.together.resume()
            until("both go on") { a.deck.playing && b.deck.playing }

            withContext(main) { b.deck.starve(3_000) }
            until("a waits for b") { !a.deck.playing }
            until("and goes on") { a.deck.playing && b.deck.playing }
            delay(2_500)
            assertTrue("apart ${apart(a, b)}", apart(a, b) < 150)

            withContext(main) { b.follower.rest(); b.together.stepAside() }
            a.together.seek(120_000)
            until("a goes on without b") { a.deck.playing && a.deck.positionMs > 120_000 }
            assertFalse(b.deck.playing)
            withContext(main) { b.together.comeBack(); b.follower.resume() }
            until("b finds a again") { b.deck.playing }
            delay(2_500)
            assertTrue("apart ${apart(a, b)}", apart(a, b) < 150)

            val turn = a.together.programme.value!!.now!!
            a.together.next(turn); b.together.next(turn)
            until("the second title") { a.together.programme.value?.at == 1 && b.together.programme.value?.at == 1 && a.deck.playing && b.deck.playing }
            delay(1_000)
            assertTrue("apart ${apart(a, b)}", apart(a, b) < 150)

            b.together.leave()
            until("b is gone") { b.together.party.value == null && a.together.party.value?.people?.size == 1 }
            assertTrue(a.deck.playing)
            assertFalse("${a.news}", a.news.any { it is PartyNews.Unheard } || b.news.any { it is PartyNews.Unheard })
            a.together.leave()
        }
        scope.cancel()
        main.close()
    }
}
