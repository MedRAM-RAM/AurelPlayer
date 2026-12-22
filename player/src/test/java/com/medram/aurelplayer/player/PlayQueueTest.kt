package com.medram.aurelplayer.player

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayQueueTest {
    private val a = UUID(0, 1)
    private val b = UUID(0, 2)
    private val c = UUID(0, 3)

    @Test fun startsAtTheTitleThatWasPressed() {
        assertEquals(1, PlayQueue.of(PlayRequest(b, queue = listOf(a, b, c))).at)
        assertEquals(listOf(c), PlayQueue.of(PlayRequest(b, queue = listOf(a, b, c))).rest)
    }

    @Test fun aTitleStandingTwiceIsPlayedTwiceAndNotForever() {
        var q = PlayQueue(listOf(a, a, b))
        q = q.to(a)
        assertEquals(1, q.at)
        assertEquals(listOf(b), q.rest)
        assertEquals(2, q.to(b).at)
        assertTrue(q.to(b).rest.isEmpty())
    }

    @Test fun moreTitlesComeNextOrLast() {
        val q = PlayQueue(listOf(a, b), 0)
        assertEquals(listOf(a, c, b), q.plus(listOf(c), a, end = false).ids)
        assertEquals(listOf(a, b, c), q.plus(listOf(c), a, end = true).ids)
        // What plays alone is the first of the queue it becomes.
        assertEquals(PlayQueue(listOf(a, c), 0), PlayQueue().plus(listOf(c), a, end = false))
    }

    @Test fun goingBackAndLeaving() {
        val q = PlayQueue(listOf(a, b, c), 2)
        assertEquals(0, q.to(a).at)
        assertTrue(q.to(UUID(9, 9)).ids.isEmpty())
        assertTrue(PlayQueue.of(PlayRequest(a, queue = listOf(b, c))).ids.isEmpty())
    }
}
