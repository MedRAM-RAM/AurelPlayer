package com.medram.aurelplayer.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CushionTest {
    private var now = 1_000L
    private val load = PatientLoad(512L shl 20) { now }.also { it.onPrepared(PlayerId.UNSET) }

    private val film = SinglePeriodTimeline(3_600_000_000, true, false, false, null, MediaItem.fromUri("http://192.168.1.2:8097/film.mkv"))

    private fun starts(bufferedMs: Long, again: Boolean) = load.shouldStartPlayback(
        LoadControl.Parameters(PlayerId.UNSET, film, MediaPeriodId(film.getUidOfPeriod(0)), 0, bufferedMs * 1000, 1f, true, again, C.TIME_UNSET, C.TIME_UNSET),
    )

    @Test fun eachStopWaitsForMore() {
        val c = Cushion()
        assertEquals(listOf(5_000L, 15_000L, 30_000L, 30_000L), List(4) { c.dry(1_000L + it * 10_000) })
        assertEquals(5_000L, c.dry(40_000 + 6 * 60_000))
    }

    @Test fun theFilmBeginsSoonAndGoesOnWithEnough() {
        assertTrue(starts(2_000, again = false))
        assertFalse(starts(4_000, again = true))
        assertTrue(starts(5_000, again = true))
        now += 20_000
        assertFalse(starts(14_000, again = true))
        assertTrue(starts(15_000, again = true))
    }

    /** A film of 10 Mb/s over 8 Mb/s, for ten minutes. */
    private fun stops(again: (Double) -> Boolean): Int {
        var ahead = 2.0; var playing = true; var stops = 0
        repeat(6_000) {
            now += 100
            ahead += 0.08
            if (playing) { ahead -= 0.1; if (ahead <= 0) { playing = false; stops++ } } else playing = again(ahead)
        }
        return stops
    }

    @Test fun aSlowNetworkStopsItSeldom() {
        val before = stops { it >= 2 }
        val after = stops { starts((it * 1000).toLong(), again = true) }
        assertTrue("$before before, $after after", before >= 25 && after <= 5)
    }

    @Test fun theFilmLeavesRoomInTheMemory() {
        assertEquals(140 shl 20, PatientLoad.most(140 shl 20, 512L shl 20))
        assertEquals((128L shl 20).toInt() * 2 / 5, PatientLoad.most(140 shl 20, 128L shl 20))
    }

    @Test fun theSpeedIsThatOfLoading() {
        val m = Meter()
        m.look(true, 1_000)
        assertEquals(null, m.kbps)
        m.look(false, 2_000)
        assertEquals(null, m.kbps)
    }
}
