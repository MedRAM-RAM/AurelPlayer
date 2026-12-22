package com.medram.aurelplayer.ui.looks

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.MediaTech
import com.medram.aurelplayer.core.TrackInfo
import com.medram.aurelplayer.core.Version
import java.text.SimpleDateFormat
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** Running times in the interface language with Western digits. */
internal class TimeWords(
    private val hoursMinutes: String, private val hours: String, private val minutes: String, private val left: String, private val rtl: Boolean = false,
    private val airs: String = "%1\$s", private val absent: String = "", private val locale: Locale = Locale.ROOT,
) {
    fun duration(ms: Long): String {
        val all = ((ms + 30_000) / 60_000).toInt().coerceAtLeast(1)
        val h = all / 60
        val m = all % 60
        return when {
            h == 0 -> minutes.format(Locale.ROOT, m)
            m == 0 -> hours.format(Locale.ROOT, h)
            else -> hoursMinutes.format(Locale.ROOT, h, m)
        }
    }

    fun left(ms: Long): String = left.format(Locale.ROOT, duration(ms))

    /** When an episode without a file is shown, or that the library lacks it when it already was. */
    fun airing(item: Item): String {
        val today = LocalDate.now(Clock.fixed(Instant.ofEpochMilli(wallClock()), ZoneId.systemDefault())).toEpochDay()
        return item.since?.takeIf { it >= today }?.let { airs.format(Locale.ROOT, day(it, locale, today, weekday = true)) } ?: absent
    }

    /** A name written the other way than the interface, kept whole (Unicode isolates) so the line around it does not tear it apart. */
    fun name(text: String): String {
        val foreign = if (rtl) text.any { it.isDigit() || (it.isLetter() && it !in RTL) } else text.any { it in RTL }
        return if (foreign) "\u2068$text\u2069" else text
    }

    private companion object {
        val RTL = '\u0590'..'\u08FF'
    }
}

@Composable
internal fun timeWords(): TimeWords {
    val hm = stringResource(R.string.time_hours_minutes)
    val h = stringResource(R.string.time_hours)
    val m = stringResource(R.string.time_minutes)
    val left = stringResource(R.string.time_left)
    val airs = stringResource(R.string.airs_on)
    val absent = stringResource(R.string.not_in_library)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val locale = LocalConfiguration.current.locales[0]
    return remember(hm, h, m, left, rtl, locale) { TimeWords(hm, h, m, left, rtl, airs, absent, locale) }
}

/** A day in the interface language with Western digits; the year only when it is another one. */
internal fun day(at: Long, locale: Locale, today: Long, weekday: Boolean = false): String {
    val western = Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("nu", "latn").build()
    val date = LocalDate.ofEpochDay(at)
    val parts = (if (weekday) "EEEE" else "") + "dMMMM" + if (date.year == LocalDate.ofEpochDay(today).year) "" else "yyyy"
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(western, parts), western).format(Date.from(date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()))
}

internal const val DOT = " · "

/** The one line under a logo: what it is, how long, and what is left when it was started. */
internal fun facts(item: Item, words: TimeWords, left: Boolean = true): String {
    val remaining = item.leftMs?.takeIf { left && item.positionMs > 0 }?.let(words::left)
    return when (item.kind) {
        ItemKind.EPISODE -> listOfNotNull(
            item.episodeLabel?.let(words::name), item.name.takeIf { it.isNotBlank() }?.let(words::name),
            if (item.missing) words.airing(item).ifEmpty { null } else remaining ?: item.runtimeMs?.takeIf { it > 0 }?.let(words::duration),
        )
        ItemKind.SONG -> listOfNotNull(item.track?.artist?.let(words::name), item.track?.album?.let(words::name))
        ItemKind.ALBUM -> listOfNotNull(item.track?.artist?.let(words::name), item.year?.toString())
        ItemKind.SERIES -> listOfNotNull(item.year?.toString()) + item.genres.take(2).map(words::name)
        else -> listOfNotNull(item.year?.toString(), item.runtimeMs?.takeIf { it > 0 }?.let(words::duration), item.genres.firstOrNull()?.let(words::name), remaining)
    }.joinToString(DOT)
}

/** The same line, which may only break between two facts. */
internal fun String.wholeFacts(): String = split(DOT).joinToString(DOT) { it.replace(' ', '\u00A0') }

/** The quiet line under the actions: age rating, score and what the file offers, then [subtitles] when they fit there. */
@Composable
internal fun fileFacts(item: Item, tech: MediaTech? = item.tech, subtitles: Boolean = true): String {
    val words = timeWords()
    val sound = tech?.sound?.let { if (it[0].isDigit()) stringResource(R.string.facts_sound, words.name(it)) else words.name(it) }
    val score = item.rating?.takeIf { it > 0 }?.let { stringResource(R.string.facts_rating, "%.1f".format(Locale.ROOT, it)) }
    return listOfNotNull(
        item.officialRating?.takeIf { it.isNotBlank() }?.let(words::name), score, tech?.quality?.let(words::name), tech?.range?.let(words::name), sound,
        if (subtitles) subtitleFacts(tech) else null,
    ).joinToString(DOT)
}

/** "Subtitles: Arabic, English", three languages at most. */
@Composable
internal fun subtitleFacts(tech: MediaTech?): String? {
    val locale = LocalConfiguration.current.locales[0]
    val names = tech?.subtitles.orEmpty().filter { it.length in 2..3 && it != "und" }.map { languageName(it, locale) }.distinct()
    if (names.isEmpty()) return null
    return stringResource(R.string.facts_subtitles, names.take(3).joinToString(stringResource(R.string.list_separator)))
}

/** Names a language from its ISO 639-1 or 639-2 code; falls back to the code. */
internal fun languageName(code: String, locale: Locale): String {
    val tag = threeLetter[code.lowercase()] ?: code
    return Locale.forLanguageTag(tag).getDisplayLanguage(locale).ifBlank { code }.replaceFirstChar { it.titlecase(locale) }
}

/** Jellyfin stores the bibliographic codes; Android names the terminological ones. */
private val threeLetter = mapOf(
    "ara" to "ar", "eng" to "en", "fre" to "fr", "fra" to "fr", "ger" to "de", "deu" to "de", "spa" to "es", "ita" to "it", "por" to "pt", "tur" to "tr",
    "rus" to "ru", "jpn" to "ja", "kor" to "ko", "chi" to "zh", "zho" to "zh", "hin" to "hi", "per" to "fa", "fas" to "fa", "urd" to "ur", "dut" to "nl",
    "nld" to "nl", "gre" to "el", "ell" to "el", "rum" to "ro", "ron" to "ro", "cze" to "cs", "ces" to "cs", "heb" to "he", "ind" to "id", "may" to "ms", "msa" to "ms",
)

/** The time of day. Tests set it, so an evening always looks the same. */
internal var wallClock: () -> Long = System::currentTimeMillis

/** The current time, refreshed when the minute changes. */
@Composable
internal fun rememberNow(): State<Long> = produceState(wallClock()) {
    while (true) {
        delay(60_000 - wallClock() % 60_000 + 50)
        value = wallClock()
    }
}

/** The same picture at another width: Jellyfin sizes it on the server. */
internal fun sized(url: String?, width: Int): String? = url?.replace(maxWidth, "maxWidth=$width")

private val maxWidth = Regex("maxWidth=\\d+")

/** One line that tells a file from its siblings: "4K · HDR10 · 5.1 · 12.4 GB". */
@Composable
internal fun versionFacts(version: Version): String {
    val words = timeWords()
    val tech = version.tech
    return listOfNotNull(tech?.quality, tech?.range, tech?.sound, version.bytes?.let(::bytes)).joinToString(DOT) { words.name(it) }
}

/** What there is to know about a file, each line with the name of what it tells. */
@Composable
internal fun fileLines(version: Version): List<Pair<Int, String>> {
    val words = timeWords()
    val video = version.video
    val picture = video?.let {
        listOfNotNull(
            it.codec?.uppercase(), if (it.width > 0 && it.height > 0) "${it.width}×${it.height}" else null, it.fps?.let { f -> "%.3f".format(Locale.ROOT, f).trimEnd('0').trimEnd('.') + " fps" },
            it.bits?.let { b -> "$b-bit" }, it.range, it.bitrate?.let(::megabits),
        ).joinToString(DOT)
    }
    fun tracks(all: List<TrackInfo>) = all.joinToString("\n") { words.name(it.title) }.ifEmpty { null }
    return listOfNotNull(
        picture?.let { R.string.file_video to words.name(it) },
        tracks(version.audio)?.let { R.string.file_audio to it },
        tracks(version.subtitles)?.let { R.string.file_subtitles to it },
        listOfNotNull(version.container?.uppercase(), version.bytes?.let(::bytes), version.bitrate?.let(::megabits)).joinToString(DOT).ifEmpty { null }?.let { R.string.file_container to words.name(it) },
        version.path?.takeIf { it.isNotBlank() }?.let { R.string.file_path to "\u2066$it\u2069" },
    )
}

/** The number and its unit stay on one line. */
internal fun bytes(n: Long): String = if (n >= 1_000_000_000) "%.1f\u00A0GB".format(Locale.ROOT, n / 1e9) else "%d\u00A0MB".format(Locale.ROOT, n / 1_000_000)

private fun megabits(n: Int): String = "%.1f Mbps".format(Locale.ROOT, n / 1e6)
