package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.Trickplay
import com.medram.aurelplayer.core.Source
import com.medram.aurelplayer.core.PlayerFeatures
import org.junit.Assert.*
import org.junit.Test

class PlaybackToolsTest {
    @Test fun sleepWinsOverRepeatAndCountdown() {
        val end = PlaybackTools().toggledRepeat().sleep(-1, 0)
        assertTrue(end.sleepAtEnd && end.blocksNext)
        assertFalse(end.repeat)
        val timed = end.sleep(10, 30)
        assertFalse(timed.expired(600029))
        assertTrue(timed.expired(600030))
        assertFalse(timed.sleep(0, 50).expired(900030))
    }

    @Test fun anEveningOfThreeEpisodesStopsAfterTheThird() {
        val first = PlaybackTools(episodes = 3)
        assertFalse(first.blocksNext)
        val last = first.next().next()
        assertTrue(last.sleepAtEnd && last.blocksNext)
        assertEquals(PlaybackTools(), last.next())
        assertEquals(PlaybackTools(episodes = 2), PlaybackTools().sleep(-2, 0))
        assertEquals(500L, PlaybackTools(deadline = 500).next().deadline)
    }

    @Test fun loopStartsOnlyWithTwoOrderedMarks() {
        val start = PlaybackTools().mark(8000).mark(2000)
        assertNull(start.loopStart(10000))
        val loop = start.mark(7000)
        assertNull(loop.loopStart(6999))
        assertEquals(2000L, loop.loopStart(7000))
        assertTrue(loop.blocksNext)
        assertFalse(loop.mark(9000).blocksNext)
        assertNull(loop.toggledRepeat().a)
    }

    @Test fun customizationAlwaysLeavesAPathToSettings() {
        assertEquals(Shortcut.standard, Shortcut.resolve("bad"))
        assertEquals(listOf(Shortcut.MINI, Shortcut.OPTIONS), Shortcut.resolve("MINI,MINI"))
        assertEquals(Shortcut.entries, Shortcut.resolve(Shortcut.encode(Shortcut.entries)))
    }

    @Test fun defaultsIncludeEpisodesAndTvPresetsKeepPhoneShortcuts() {
        assertEquals(listOf(Shortcut.NEXT, Shortcut.SUBS, Shortcut.AUDIO, Shortcut.EPISODES, Shortcut.OPTIONS, Shortcut.LOCK), Shortcut.resolve(""))
        val tv = PlayerFeatures(true, Source.JELLYFIN, false)
        val saved = Shortcut.resolve("MINI,LOCK,OPTIONS,ROTATE,AUDIO")
        assertEquals(listOf(Shortcut.MINI, Shortcut.LOCK, Shortcut.OPTIONS, Shortcut.ROTATE),
            tv.applyPreset(saved, listOf(Shortcut.OPTIONS)))
        val without = tv.applyPreset(listOf(Shortcut.OPTIONS), Shortcut.entries)
        assertTrue(without.none { it == Shortcut.MINI || it == Shortcut.LOCK || it == Shortcut.ROTATE })
        assertEquals(saved, Shortcut.resolve(Shortcut.encode(saved)))
    }

    @Test fun remoteBackReturnsToParent() {
        assertEquals(Panel.OPTIONS, Panel.TOOLS.parent)
        assertEquals(Panel.TOOLS, Panel.EPISODES.parent)
        assertEquals(Panel.SUBTITLES, Panel.SUB_SYNC.parent)
        assertNull(Panel.OPTIONS.parent)
    }

    @Test fun invalidTrickplayMetadataCannotCauseBadDivisions() {
        val t = Trickplay(160, 90, 10, 10, 105, 1000)
        assertTrue(t.valid())
        assertEquals(100, t.index(100000))
        assertEquals(104, t.index(Long.MAX_VALUE))
        assertEquals(0, t.index(-4000))
        assertFalse(t.copy(tileW = 0).valid())
        assertFalse(t.copy(intervalMs = 0).valid())
        assertFalse(t.copy(width = Int.MAX_VALUE).valid())
    }
}
