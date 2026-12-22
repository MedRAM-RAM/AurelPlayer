package com.medram.aurelplayer.ui.looks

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
import java.util.Locale
import kotlinx.coroutines.delay

/** Running times in the interface language with Western digits. */
internal class TimeWords(
    private val hoursMinutes: String, private val hours: String, private val minutes: String, private val left: String, private val rtl: Boolean = false,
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
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return remember(hm, h, m, left, rtl) { TimeWords(hm, h, m, left, rtl) }
}

internal const val DOT = " · "

/** The one line under a logo: what it is, how long, and what is left when it was started. */
internal fun facts(item: Item, words: TimeWords, left: Boolean = true): String {
    val remaining = item.leftMs?.takeIf { left && item.positionMs > 0 }?.let(words::left)
    return when (item.kind) {
        ItemKind.EPISODE -> listOfNotNull(item.episodeLabel?.let(words::name), item.name.takeIf { it.isNotBlank() }?.let(words::name), remaining ?: item.runtimeMs?.takeIf { it > 0 }?.let(words::duration))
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
