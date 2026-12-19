package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRulesTest {
    @Test
    fun nextCardAtOutroOrTail() {
        val outro = Segment(SegmentType.OUTRO, 1_300_000, 1_400_000)
        assertEquals(1_300_000L, PlaybackRules.nextCardAt(1_400_000, listOf(outro)))
        assertEquals(1_375_000L, PlaybackRules.nextCardAt(1_400_000, emptyList()))
        // An "outro" in the first half is not the end credits.
        assertEquals(1_375_000L, PlaybackRules.nextCardAt(1_400_000, listOf(Segment(SegmentType.OUTRO, 10_000, 20_000))))
        assertNull(PlaybackRules.nextCardAt(0, emptyList()))
    }

    @Test
    fun stillWatching() {
        assertFalse(PlaybackRules.askStillWatching(2, 3))
        assertTrue(PlaybackRules.askStillWatching(3, 3))
        assertFalse(PlaybackRules.askStillWatching(10, 0))
    }

    @Test
    fun dragSeekIsClamped() {
        assertEquals(55_000L, PlaybackRules.dragSeek(10_000, 100_000, 0.5f))
        assertEquals(0L, PlaybackRules.dragSeek(10_000, 100_000, -1f))
        assertEquals(100_000L, PlaybackRules.dragSeek(90_000, 100_000, 1f))
    }

    @Test
    fun timeFormat() {
        assertEquals("0:05", PlaybackRules.formatTime(5_000))
        assertEquals("12:03", PlaybackRules.formatTime(723_000))
        assertEquals("1:02:03", PlaybackRules.formatTime(3_723_000))
    }

    @Test
    fun dragLevelIsSmoothAndBounded() {
        // A small 10 px move on a 1000 px tall screen changes the level by about 1.4 %, not a whole step.
        assertEquals(0.5143f, PlaybackRules.dragLevel(0.5f, 10f, 1000f), 0.001f)
        assertEquals(1f, PlaybackRules.dragLevel(0.5f, 5000f, 1000f), 0f)
        assertEquals(0f, PlaybackRules.dragLevel(0.5f, -5000f, 1000f), 0f)
        assertEquals(1f, PlaybackRules.dragLevel(0f, 700f, 1000f), 0.0001f)
    }

    @Test
    fun volumeStepWaitsForAWholeStep() {
        assertEquals(7, PlaybackRules.volumeStep(0.45f, 15))
        assertEquals(8, PlaybackRules.volumeStep(0.52f, 15))
        assertEquals(15, PlaybackRules.volumeStep(1f, 15))
    }
}
