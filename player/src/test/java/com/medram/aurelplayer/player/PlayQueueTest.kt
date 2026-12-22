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

    @Test fun goingBackAndLeaving() {
        val q = PlayQueue(listOf(a, b, c), 2)
        assertEquals(0, q.to(a).at)
        assertTrue(q.to(UUID(9, 9)).ids.isEmpty())
        assertTrue(PlayQueue.of(PlayRequest(a, queue = listOf(b, c))).ids.isEmpty())
    }
}
