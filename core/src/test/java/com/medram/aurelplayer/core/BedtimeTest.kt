package com.medram.aurelplayer.core

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BedtimeTest {
    private val zone = TimeZone.getTimeZone("Asia/Riyadh")
    private val usual = UiSettings()

    private fun at(day: Int, hour: Int, minute: Int): Long = Calendar.getInstance(zone).run {
        clear()
        set(2026, Calendar.DECEMBER, day, hour, minute)
        timeInMillis
    }

    @Test fun theUsualBedtimeIsTheNextOne() {
        assertEquals(at(22, 23, 30), Bedtime.ahead(usual, at(22, 21, 41), zone))
        assertEquals(at(22, 23, 30), Bedtime.ahead(usual, at(22, 9, 0), zone))
        assertEquals(at(23, 1, 0), Bedtime.ahead(usual.copy(bedtime = 60), at(23, 0, 20), zone))
        assertEquals(at(23, 1, 0), Bedtime.ahead(usual.copy(bedtime = 60), at(22, 22, 0), zone))
    }

    @Test fun afterItTheNightLastsUntilFive() {
        assertNull(Bedtime.ahead(usual, at(22, 23, 40), zone))
        assertNull(Bedtime.ahead(usual, at(23, 2, 0), zone))
        assertNull(Bedtime.ahead(usual.copy(bedtime = 60), at(23, 2, 0), zone))
        assertEquals(at(23, 23, 30), Bedtime.ahead(usual, at(23, 5, 0), zone))
        assertEquals(at(24, 1, 0), Bedtime.ahead(usual.copy(bedtime = 60), at(23, 5, 0), zone))
    }

    @Test fun aTimeSetForTodayCountsUntilItHasPassed() {
        val out = Bedtime.keep(usual, at(22, 17, 0), zone)
        assertEquals(at(22, 17, 0), Bedtime.ahead(out, at(22, 15, 0), zone))
        // It was an afternoon errand, so in the evening the usual bedtime is back.
        assertEquals(at(22, 23, 30), Bedtime.ahead(out, at(22, 20, 0), zone))
        val late = Bedtime.keep(usual, at(23, 0, 45), zone)
        assertEquals(at(23, 0, 45), Bedtime.ahead(late, at(22, 23, 50), zone))
        assertEquals(45, late.bedtime)
        assertNull(Bedtime.ahead(late, at(23, 1, 0), zone))
    }

    @Test fun stepsStopAtTheQuartersAndNeverBeforeNow() {
        val now = at(22, 21, 41)
        assertEquals(at(22, 23, 45), Bedtime.step(at(22, 23, 30), 1, now))
        assertEquals(at(22, 23, 15), Bedtime.step(at(22, 23, 20), -1, now))
        assertEquals(at(22, 23, 30), Bedtime.step(at(22, 23, 20), 1, now))
        assertEquals(at(22, 22, 0), Bedtime.step(at(22, 22, 0), -1, now))
        assertEquals(at(23, 1, 15), Bedtime.step(null, 1, at(23, 1, 2)))
        assertEquals(at(23, 23, 30), Bedtime.step(at(23, 23, 30), 1, at(23, 6, 0)))
    }

    @Test fun theQuartersReachTwelveHoursAhead() {
        val quarters = Bedtime.quarters(at(22, 21, 41))
        assertEquals(at(22, 22, 0), quarters.first())
        assertEquals(at(22, 22, 15), quarters[1])
        assertEquals(at(23, 9, 30), quarters.last())
    }

    @Test fun aDraggedLineRestsOnFiveMinutes() {
        val now = at(22, 21, 41)
        assertEquals(at(22, 23, 10), Bedtime.near(at(22, 23, 12), now))
        assertEquals(at(22, 23, 15), Bedtime.near(at(22, 23, 13), now))
        assertEquals(at(22, 21, 55), Bedtime.near(at(22, 21, 0), now))
    }
}
