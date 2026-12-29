package com.medram.aurelplayer.player

import android.content.Context
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The time of day as the device writes it (12 or 24 hours), always in Western digits and without AM / PM. */
fun clock(ctx: Context, at: Long): String =
    SimpleDateFormat(if (DateFormat.is24HourFormat(ctx)) "H:mm" else "h:mm", Locale.ROOT).format(Date(at))

/** Now, for what the player shows of the time. Tests set it: two pictures of the same controls must not differ by a minute. */
internal var playerNow: () -> Long = System::currentTimeMillis
