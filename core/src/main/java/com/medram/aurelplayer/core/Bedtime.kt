package com.medram.aurelplayer.core

import java.util.Calendar
import java.util.TimeZone

/** When the evening ends: at the time set for one day while it lies ahead, else at the usual one. */
object Bedtime {
    private const val MINUTE = 60_000L
    private const val FIVE = 5 * MINUTE
    private const val QUARTER = 15 * MINUTE
    private const val SOONEST = 10 * MINUTE
    private const val LONGEST = 12 * 60 * MINUTE
    private const val DAWN = 5 * 60
    private const val DUSK = 19 * 60

    /** The bedtime ahead of [now], or null once it has passed and the night is not over. */
    fun ahead(ui: UiSettings, now: Long, zone: TimeZone = TimeZone.getDefault()): Long? {
        if (ui.bedtimeOnce > now) return ui.bedtimeOnce
        val last = if (on(now, 0, ui.bedtime, zone) <= now) 0 else -1
        // A bedtime after midnight belongs to the night that ends the same morning.
        val dawn = on(now, if (ui.bedtime < DAWN) last else last + 1, DAWN, zone)
        return if (now < dawn) null else on(now, last + 1, ui.bedtime, zone)
    }

    /** [minutes] after midnight, [days] from the day of [now]. */
    private fun on(now: Long, days: Int, minutes: Int, zone: TimeZone): Long = Calendar.getInstance(zone).run {
        timeInMillis = now
        add(Calendar.DAY_OF_MONTH, days)
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        timeInMillis
    }

    /** [by] quarters of an hour later or earlier than [from], on the clock's own quarters. */
    fun step(from: Long?, by: Int, now: Long): Long {
        val soonest = roundUp(now + SOONEST, QUARTER)
        if (from == null) return soonest
        val next = (if (by > 0) from / QUARTER * QUARTER else roundUp(from, QUARTER)) + by * QUARTER
        return next.coerceIn(soonest, maxOf(from, soonest, now + LONGEST))
    }

    /** Every quarter of an hour that can be chosen from [now] on. */
    fun quarters(now: Long): List<Long> = (step(null, 1, now)..now + LONGEST step QUARTER).toList()

    /** The five minutes nearest to [at], for a line that is dragged. */
    fun near(at: Long, now: Long): Long = ((at + FIVE / 2) / FIVE * FIVE).coerceAtLeast(roundUp(now + SOONEST, FIVE))

    /** Sets the bedtime to [at]. One in the evening becomes the usual one; having to leave at five in the afternoon does not. */
    fun keep(ui: UiSettings, at: Long, zone: TimeZone = TimeZone.getDefault()): UiSettings {
        val day = Calendar.getInstance(zone).apply { timeInMillis = at }
        val minutes = day.get(Calendar.HOUR_OF_DAY) * 60 + day.get(Calendar.MINUTE)
        return ui.copy(bedtimeOnce = at, bedtime = if (minutes >= DUSK || minutes < DAWN) minutes else ui.bedtime)
    }

    private fun roundUp(at: Long, to: Long) = (at + to - 1) / to * to
}
