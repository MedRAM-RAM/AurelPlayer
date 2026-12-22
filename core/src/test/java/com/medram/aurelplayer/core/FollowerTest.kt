package com.medram.aurelplayer.core

import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FollowerTest {
    private val place = UUID.randomUUID()

    private class Said(private val clock: () -> Long) : Crew {
        val words = mutableListOf<String>()
        override fun now() = clock()
        override fun ready(place: UUID, positionMs: Long) { words += "ready $positionMs" }
        override fun stalled(place: UUID, positionMs: Long) { words += "stalled" }
        override fun excuse(on: Boolean) { words += "excuse $on" }
    }

    private class Stage(val scope: TestScope, slow: Long, pace: Double) {
        val said = Said { scope.currentTime }
        val deck = FakeDeck({ scope.currentTime }, slow, pace)
        val follower = Follower(said, deck, scope.backgroundScope)
        fun after(ms: Long) = scope.apply { advanceTimeBy(ms); runCurrent() }
        /** How far the player is from a group that was at [position] at the moment [at]. */
        fun off(position: Long, at: Long) = abs(deck.positionMs - (position + scope.currentTime - at))
    }

    private fun stage(slow: Long = 300, pace: Double = 1.0, play: Stage.() -> Unit) = runTest { Stage(this, slow, pace).play() }

    private fun Stage.tell(kind: Cue.Kind, position: Long, at: Long = scope.currentTime) { follower.on(Cue(kind, place, position, at)); scope.runCurrent() }

    @Test
    fun `it says when it could start and starts at the moment it was told`() = stage {
        follower.opened(place)
        after(100)
        assertTrue(said.words.isEmpty())
        after(400)
        assertEquals(listOf("ready 0"), said.words)

        tell(Cue.Kind.PLAY, 0, at = 1_500)
        after(900)
        assertFalse(deck.playing)
        after(200)
        assertTrue(deck.playing)
        after(5_000)
        assertTrue("off ${off(0, 1_500)}", off(0, 1_500) < 30)
        assertTrue(deck.jumps.isEmpty())
    }

    @Test
    fun `whoever comes while the others play meets them on the way`() = stage(slow = 900) {
        follower.opened(place)
        after(1_000)
        tell(Cue.Kind.PLAY, 60_000, at = -30_000)
        after(4_000)
        assertTrue(deck.playing)
        assertTrue("off ${off(60_000, -30_000)}", off(60_000, -30_000) < 60)
    }

    @Test
    fun `a slow network still ends up with the others`() = stage(slow = 3_500) {
        follower.opened(place)
        after(4_000)
        tell(Cue.Kind.PLAY, 60_000, at = 0)
        after(15_000)
        assertTrue(deck.playing)
        assertTrue("off ${off(60_000, 0)}", off(60_000, 0) < 130)
        assertTrue("jumps ${deck.jumps}", deck.jumps.size <= 2)
    }

    @Test
    fun `the same word again changes nothing`() = stage {
        follower.opened(place)
        after(400)
        tell(Cue.Kind.PLAY, 0, at = 1_000)
        after(3_000)
        tell(Cue.Kind.PLAY, 0, at = 1_000)
        after(1_000)
        assertTrue(deck.playing)
        assertTrue(deck.jumps.isEmpty())
    }

    @Test
    fun `a pause ends on the same picture and a jump asks who is ready`() = stage {
        follower.opened(place)
        after(400)
        tell(Cue.Kind.PLAY, 0, at = 1_000)
        after(5_000)
        tell(Cue.Kind.PAUSE, deck.positionMs - 100)
        assertFalse(deck.playing)
        assertTrue(deck.jumps.isEmpty())
        tell(Cue.Kind.PAUSE, 2_000)
        assertEquals(2_000, deck.positionMs)

        said.words.clear()
        tell(Cue.Kind.SEEK, 90_000)
        after(400)
        assertEquals(listOf("ready 90000"), said.words)
        assertFalse(deck.playing)
        tell(Cue.Kind.PLAY, 90_000, at = scope.currentTime + 500)
        after(1_000)
        assertTrue(deck.playing)
    }

    @Test
    fun `when it runs dry the others are told and it is ready again`() = stage {
        follower.opened(place)
        after(400)
        tell(Cue.Kind.PLAY, 0, at = 1_000)
        after(5_000)
        said.words.clear()
        deck.starve(3_000)
        after(700)
        assertTrue(said.words.isEmpty())
        after(700)
        assertEquals(listOf("stalled"), said.words)
        assertFalse(deck.playing)
        after(2_000)
        assertEquals(2, said.words.size)
        assertTrue(said.words[1].startsWith("ready"))
    }

    @Test
    fun `a pause for another's sake does not make it forget to say it is ready`() = stage(slow = 2_000) {
        follower.opened(place)
        after(500)
        tell(Cue.Kind.PAUSE, 0)
        after(2_000)
        assertEquals(listOf("ready 0"), said.words)
    }

    @Test
    fun `a player that runs fast is evened out without a jump`() = stage(pace = 1.01) {
        follower.opened(place)
        after(400)
        tell(Cue.Kind.PLAY, 0, at = 1_000)
        var worst = 0L
        repeat(240) { after(500); worst = maxOf(worst, off(0, 1_000).takeIf { scope.currentTime > 1_000 } ?: 0) }
        assertTrue("worst $worst", worst < 220)
        assertTrue(deck.jumps.isEmpty())
        assertTrue(deck.speeds.toSet() == setOf(0.95f, 1f))
    }

    @Test
    fun `the others do not wait for one that cannot follow for half a minute`() = stage(slow = 45_000) {
        follower.opened(place)
        after(31_000)
        assertEquals(listOf("excuse true"), said.words)
        after(15_000)
        assertEquals(listOf("excuse true", "excuse false", "ready 0"), said.words)
    }

    @Test
    fun `off the screen it rests and comes back to where the others are`() = stage {
        follower.opened(place)
        after(400)
        tell(Cue.Kind.PLAY, 0, at = 1_000)
        after(4_000)
        said.words.clear()
        follower.rest()
        assertFalse(deck.playing)
        tell(Cue.Kind.PLAY, 50_000, at = scope.currentTime)
        after(1_000)
        assertFalse(deck.playing)
        follower.resume()
        after(500)
        assertEquals(listOf("excuse true", "excuse false"), said.words.take(2))
        assertTrue(said.words[2].startsWith("ready"))
        val at = scope.currentTime - 1_500
        tell(Cue.Kind.PLAY, 50_000, at)
        after(3_000)
        assertTrue(deck.playing)
        assertTrue("off ${off(50_000, at)}", off(50_000, at) < 60)
    }

    @Test
    fun `a change of quality keeps the others waiting until it is loaded`() = stage {
        follower.opened(place)
        after(400)
        tell(Cue.Kind.PLAY, 0, at = 1_000)
        after(4_000)
        said.words.clear()
        deck.pause()
        deck.starve(2_000)
        follower.opened(place)
        after(1_000)
        assertEquals(listOf("stalled"), said.words)
        after(1_500)
        assertEquals(2, said.words.size)
        assertTrue(said.words[1].startsWith("ready"))
    }

    @Test
    fun `after a lost line the group is told everything again`() = stage {
        follower.opened(place)
        after(400)
        follower.rest()
        said.words.clear()
        follower.back()
        assertEquals(listOf("excuse true"), said.words)
        follower.resume()
        after(400)
        said.words.clear()
        follower.back()
        after(400)
        assertEquals(1, said.words.size)
        assertTrue(said.words[0].startsWith("ready"))
    }

    @Test
    fun `what is said about another title is not for this one`() = stage {
        follower.opened(place)
        after(400)
        follower.on(Cue(Cue.Kind.PLAY, UUID.randomUUID(), 0, scope.currentTime))
        after(1_000)
        assertFalse(deck.playing)
    }
}

class ServerClockTest {
    @Test
    fun `the answer that travelled the shortest way sets the clock`() {
        var here = 0L
        val clock = ServerClock { here }
        // The server is 5000 ahead. One answer came back late, one at once.
        clock.learn(sent = 0, received = 5_010, answered = 5_010, got = 400)
        assertEquals(4_810, clock.now())
        clock.learn(sent = 1_000, received = 6_004, answered = 6_006, got = 1_010)
        here = 2_000
        assertEquals(7_000, clock.now())
        assertEquals(4, clock.ping)
        repeat(8) { clock.learn(sent = 3_000, received = 8_100, answered = 8_100, got = 3_200) }
        assertEquals("an old answer does not count for ever", 7_000, clock.now())
        clock.forget()
        assertFalse(clock.known)
    }
}
