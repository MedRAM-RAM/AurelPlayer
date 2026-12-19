package com.medram.aurelplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerActionTest {
    @Test
    fun emptySaveGivesTheDefaultButtons() {
        val list = PlayerAction.resolve("")
        assertTrue(PlayerAction.AUDIO in list)
        assertFalse(PlayerAction.FRAME in list)
        assertEquals(PlayerAction.entries.filter { it.defaultOn }, list)
    }

    @Test
    fun savedOrderIsKeptAndUnknownIdsAreDropped() {
        val list = PlayerAction.resolve("speed, nope ,audio,speed")
        assertEquals(listOf(PlayerAction.SPEED, PlayerAction.AUDIO), list)
    }

    @Test
    fun serializeAndResolveRoundTrip() {
        val list = listOf(PlayerAction.SLEEP, PlayerAction.FRAME, PlayerAction.PIP)
        assertEquals(list, PlayerAction.resolve(PlayerAction.serialize(list)))
    }

    @Test
    fun idsAreUnique() {
        assertEquals(PlayerAction.entries.size, PlayerAction.entries.map { it.id }.toSet().size)
    }
}
