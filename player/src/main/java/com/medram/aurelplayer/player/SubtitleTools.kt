package com.medram.aurelplayer.player

import android.text.SpannableStringBuilder
import com.medram.aurelplayer.core.Chapter
import com.medram.aurelplayer.core.Habits
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.SubtitleFormats
import com.medram.aurelplayer.core.Subtitled
import com.medram.aurelplayer.core.TrackInfo
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale
import kotlin.math.roundToLong

/** Something shown from [startMs] until [endMs] (exclusive). */
data class Timed<T>(val startMs: Long, val endMs: Long, val value: T)

/** A subtitle the viewer can pick: one of the item's streams, a file from the phone, or a downloaded one. */
data class SubtitleOption(
    val key: String,
    val label: String,
    val language: String?,
    val codec: String? = null,
    val forced: Boolean = false,
    val hearingImpaired: Boolean = false,
    val external: Boolean = false,
    val isDefault: Boolean = false,
    /** Text subtitles are fetched from here and drawn by the app, so their timing can be shifted. */
    val url: String? = null,
    /** A file picked on the phone. */
    val uri: String? = null,
    /** Picture subtitles (PGS, VobSub) stay with ExoPlayer: the n-th picture track of the file. */
    val imageOrdinal: Int? = null,
) {
    companion object {
        /** The subtitles the server has for a title. */
        fun of(tracks: List<TrackInfo>): List<SubtitleOption> {
            var image = 0
            return tracks.mapNotNull { t ->
                val text = SubtitleFormats.isText(t.codec)
                if (text && t.deliveryUrl == null) return@mapNotNull null
                SubtitleOption(
                    key = "s:${t.index}",
                    label = t.title,
                    language = t.language,
                    codec = t.codec,
                    forced = t.forced,
                    hearingImpaired = t.hearingImpaired,
                    external = t.external,
                    isDefault = t.default,
                    url = t.deliveryUrl.takeIf { text },
                    imageOrdinal = if (text) null else image++,
                )
            }
        }
    }
}

object SubtitleTiming {
    /** Values shown at [timeMs]. The list is sorted by start. */
    fun <T> activeAt(list: List<Timed<T>>, timeMs: Long): List<T> {
        if (list.isEmpty()) return emptyList()
        // Skip everything that starts after timeMs with a binary search, then look back.
        var lo = 0
        var hi = list.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].startMs <= timeMs) lo = mid + 1 else hi = mid
        }
        val out = ArrayList<T>(2)
        var i = lo - 1
        // Lines rarely stay longer than a minute; stop looking back after that.
        while (i >= 0 && timeMs - list[i].startMs < 120_000) {
            if (timeMs < list[i].endMs) out.add(0, list[i].value)
            i--
        }
        return out
    }

    /** The moment of the subtitles that belongs to a position of the film, when they are shown later and run longer than they say. */
    fun within(positionMs: Long, offsetMs: Long, stretch: Double): Long = ((positionMs - offsetMs) / stretch).roundToLong()

    /** Text for an offset: "+0.30 s", "−1.25 s", "0.00 s". */
    fun formatOffset(ms: Long): String {
        val sign = if (ms > 0) "+" else if (ms < 0) "−" else ""
        return sign + String.format(Locale.ROOT, "%.2f s", kotlin.math.abs(ms) / 1000.0)
    }
}

object SubtitleText {
    /**
     * Subtitle bytes as UTF-8. Files with a byte order mark and valid UTF-8 stay as they are; older files are read as
     * Windows-1256 when they hold Arabic letters, else as Windows-1252.
     */
    fun toUtf8(bytes: ByteArray): ByteArray {
        if (bytes.size >= 2 && ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) || (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))) return bytes
        if (isUtf8(bytes)) return bytes
        val arabic = String(bytes, Charset.forName("windows-1256"))
        val letters = arabic.count { it in '\u0600'..'\u06FF' }
        val text = if (letters > arabic.count { it.isLetter() } / 4) arabic else String(bytes, Charset.forName("windows-1252"))
        return text.toByteArray(Charsets.UTF_8)
    }

    private fun isUtf8(bytes: ByteArray): Boolean = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
        true
    } catch (_: CharacterCodingException) {
        false
    }

    /**
     * The library draws every line as if it were English, so an Arabic one ends with its full stop on the wrong side. This puts
     * such lines between marks that make them run from the right. Files written for players that never knew better have their
     * full stops typed at the beginning; those, and lines that bring marks of their own, stay as they are.
     */
    fun fromTheRight(lines: List<CharSequence>): List<CharSequence> {
        val all = lines.flatMap { it.split('\n') }.map { it.trim() }.filter { it.any(Char::isLetter) }
        val arabic = all.filter { it.any(::fromRight) }
        val atStart = arabic.count { it.first() in STOPS && it.last() !in STOPS }
        val atEnd = arabic.count { it.first() !in STOPS && it.last() in STOPS }
        if (arabic.isEmpty() || atStart > atEnd) return lines
        // An Arabic word in an English line does not turn the line round; an English name at the start of an Arabic one must not either.
        val mostly = arabic.size * 2 > all.size
        return lines.map { marked(it) { line -> if (mostly) line.any(::fromRight) else line.firstOrNull(Char::isLetter)?.let(::fromRight) == true } }
    }

    private fun marked(text: CharSequence, turns: (String) -> Boolean): CharSequence {
        var out: SpannableStringBuilder? = null
        var at = 0
        for (line in text.split('\n')) {
            if (turns(line) && line.none { it in MARKS }) {
                val to = out ?: SpannableStringBuilder(text).also { out = it }
                to.insert(at, "\u202B").insert(at + 1 + line.length, "\u202C")
                at += 2
            }
            at += line.length + 1
        }
        return out ?: text
    }

    private const val STOPS = ".,!?:;…،؛؟"
    private const val MARKS = "\u200E\u200F\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069"

    private fun fromRight(c: Char) = Character.getDirectionality(c).let { it == Character.DIRECTIONALITY_RIGHT_TO_LEFT || it == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC }

    /** "srt", "ass" or "vtt" from a URL or file name, ignoring the query. */
    fun kind(nameOrUrl: String?, codec: String? = null): String {
        val c = codec?.lowercase()
        if (c == "ass" || c == "ssa") return "ass"
        if (c == "vtt" || c == "webvtt") return "vtt"
        val path = nameOrUrl?.substringBefore('?')?.lowercase().orEmpty()
        return when {
            path.endsWith(".ass") || path.endsWith(".ssa") -> "ass"
            path.endsWith(".vtt") -> "vtt"
            else -> "srt"
        }
    }
}

object Languages {
    /** ISO 639-2/B codes Jellyfin uses where Java has the /T code. */
    private val bToT = mapOf(
        "alb" to "sqi", "arm" to "hye", "baq" to "eus", "bur" to "mya", "chi" to "zho", "cze" to "ces", "dut" to "nld",
        "fre" to "fra", "geo" to "kat", "ger" to "deu", "gre" to "ell", "ice" to "isl", "mac" to "mkd", "mao" to "mri",
        "may" to "msa", "per" to "fas", "rum" to "ron", "slo" to "slk", "tib" to "bod", "wel" to "cym",
    )
    private val iso3to2: Map<String, String> by lazy {
        Locale.getISOLanguages().mapNotNull { two -> runCatching { Locale(two).isO3Language to two }.getOrNull() }.toMap()
    }

    /** A comparable code (ISO 639-2/T) for "ar", "ara", "fre", "fr-FR"…; null when unknown. */
    fun normalize(code: String?): String? {
        val c = code?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_')?.takeIf { it.isNotEmpty() && it != "und" } ?: return null
        return when (c.length) {
            2 -> runCatching { Locale(c).isO3Language }.getOrNull()?.takeIf { it.isNotEmpty() } ?: c
            3 -> bToT[c] ?: c
            else -> c
        }
    }

    fun same(a: String?, b: String?): Boolean = normalize(a)?.let { it == normalize(b) } == true

    /** The language's name in [ui], or null when the code is unknown. */
    fun displayName(code: String?, ui: Locale = Locale.getDefault()): String? {
        val t = normalize(code) ?: return null
        val two = iso3to2[t] ?: t
        return Locale(two).getDisplayLanguage(ui).takeIf { it.isNotBlank() && !it.equals(two, true) }
            ?.replaceFirstChar { it.titlecase(ui) }
    }

    /** The ISO 639-2/B code the server's subtitle search expects. */
    fun searchCode(code: String?): String? {
        val t = normalize(code) ?: return null
        return bToT.entries.firstOrNull { it.value == t }?.key ?: t
    }
}

object SubtitleChoice {
    /** The same for a title that is about to play: what of it is heard, and what the server says, follow from [s]. */
    fun begin(s: StreamInfo, options: List<SubtitleOption>, last: Subtitled?, series: Subtitled?, settings: PlayerSettings, app: String): SubtitleOption? {
        // What the server says of a title that was never played is a guess of its own, and one that is told nothing knows nothing.
        val there = s.subtitleDefault?.takeIf { settings.history && (last != null || s.item.positionMs > 0 || s.item.played) }
        val heard = (s.audioPick?.let(s.audio::getOrNull) ?: s.audio.firstOrNull { Languages.same(it.language, settings.audioLanguage) }
            ?: s.audio.firstOrNull { it.default } ?: s.audio.firstOrNull())?.language
        return begin(options, last, there, series, settings.subtitleLanguage, s.habits, app, heard)
    }

    /**
     * The subtitle a title begins with, null for none. [last] is what was chosen for it on this device, [there] what the server
     * has for it, [series] what was chosen for the episode before. Without any of them it goes by language: [own] is the one set
     * in this player, [habits] what the account says, [app] the language the app speaks; [heard] is that of the sound.
     */
    fun begin(
        options: List<SubtitleOption>, last: Subtitled?, there: Int?, series: Subtitled?, own: String, habits: Habits?, app: String, heard: String?,
    ): SubtitleOption? {
        val mine = last?.takeIf { !it.isNone }?.let { again(options, it) }
        // The number moved since: another device chose after this one.
        if (there != null && last?.untold != true && habits?.remembers != false && (mine == null || last.index != null && mine.key == "s:${last.index}")) {
            if (there == Picks.NO_SUBTITLE) return null
            options.firstOrNull { it.key == "s:$there" }?.let { return it }
        }
        if (mine != null) return mine
        if (last?.isNone == true) return null
        if (series != null) {
            if (series.isNone) return null
            again(options, series)?.let { return it }
        }
        return if (own.isNotBlank()) default(options, own) else usual(options, habits, app, heard)
    }

    /** The subtitle chosen before: by its number while that still means the same one, else the one most like it. */
    fun again(options: List<SubtitleOption>, last: Subtitled): SubtitleOption? {
        if (last.file != null) return options.firstOrNull { it.uri == last.file }
        val alike = options.filter { it.uri == null && it.forced == last.forced && Languages.normalize(it.language) == Languages.normalize(last.language) }
        val number = "s:${last.index}"
        return alike.firstOrNull { it.key == number && it.label == last.label } ?: alike.firstOrNull { it.label == last.label }
            ?: alike.firstOrNull { it.key == number } ?: alike.firstOrNull { !it.hearingImpaired } ?: alike.firstOrNull()
    }

    /** As the account has it, in its language or else in that of the app. */
    private fun usual(options: List<SubtitleOption>, habits: Habits?, app: String, heard: String?): SubtitleOption? {
        val wanted = habits?.subtitle ?: app
        val mode = habits?.mode ?: Habits.Mode.DEFAULT
        val forced = options.filter { it.forced }.let { all -> all.firstOrNull { Languages.same(it.language, wanted) } ?: all.firstOrNull { Languages.same(it.language, heard) } }
        val understood = Languages.same(heard, wanted)
        return when {
            mode == Habits.Mode.NONE -> null
            mode == Habits.Mode.FORCED -> forced
            // Whoever understands the sound needs only what it does not say, or what the file itself brings.
            understood && mode == Habits.Mode.SMART -> forced
            understood && mode == Habits.Mode.DEFAULT -> options.firstOrNull { it.isDefault } ?: forced
            else -> default(options, wanted)
        }
    }

    /** The subtitle to start with: the preferred language (full lines before forced ones), else the file's default. */
    fun default(options: List<SubtitleOption>, preferredLanguage: String): SubtitleOption? {
        if (preferredLanguage.isNotBlank()) {
            val same = options.filter { Languages.same(it.language, preferredLanguage) }
            val pick = same.firstOrNull { !it.forced && it.isDefault } ?: same.firstOrNull { !it.forced } ?: same.firstOrNull()
            if (pick != null) return pick
        }
        return options.firstOrNull { it.isDefault } ?: options.firstOrNull { it.forced }
    }

    /** Options grouped by language, the preferred language first, unknown languages last. */
    fun groups(options: List<SubtitleOption>, preferredLanguage: String): List<Pair<String?, List<SubtitleOption>>> =
        options.groupBy { Languages.normalize(it.language) }.toList().sortedWith(
            compareBy<Pair<String?, List<SubtitleOption>>> { (lang, _) ->
                when {
                    lang == null -> 2
                    Languages.same(lang, preferredLanguage) -> 0
                    else -> 1
                }
            },
        )
}

object SeekMarks {
    private val numbered = Regex("""^(chapter|capitulo|capítulo|chapitre|kapitel|الفصل|فصل)?\s*\d+$""", RegexOption.IGNORE_CASE)

    /**
     * Chapter starts worth marking on the timeline, as fractions of [durationMs]. Chapters the server made up on its
     * own (numbered and evenly spaced, every five minutes by default) mean nothing and are left out.
     */
    fun chapters(chapters: List<Chapter>, durationMs: Long): List<Float> {
        if (durationMs <= 0 || chapters.size < 2) return emptyList()
        val sorted = chapters.sortedBy { it.startMs }
        val generic = sorted.all { it.name.isBlank() || numbered.matches(it.name.trim()) }
        if (generic) {
            val gaps = sorted.zipWithNext { a, b -> b.startMs - a.startMs }
            if (gaps.isNotEmpty() && gaps.all { kotlin.math.abs(it - gaps.first()) <= 2_000 }) return emptyList()
        }
        return sorted.map { it.startMs.toFloat() / durationMs }.filter { it > 0.01f && it < 0.99f }
    }

    /** The name of the chapter playing at [positionMs], when chapters have real names. */
    fun chapterAt(chapters: List<Chapter>, durationMs: Long, positionMs: Long): String? {
        if (chapters(chapters, durationMs).isEmpty()) return null
        return chapters.sortedBy { it.startMs }.lastOrNull { it.startMs <= positionMs }?.name?.takeIf { it.isNotBlank() && !numbered.matches(it.trim()) }
    }

    /** Intro, recap, credits and preview ranges as fractions of [durationMs]. */
    fun segments(segments: List<Segment>, durationMs: Long): List<Pair<ClosedFloatingPointRange<Float>, SegmentType>> {
        if (durationMs <= 0) return emptyList()
        return segments.filter { it.endMs > it.startMs && it.type != SegmentType.COMMERCIAL }.map {
            (it.startMs.toFloat() / durationMs).coerceIn(0f, 1f)..(it.endMs.toFloat() / durationMs).coerceIn(0f, 1f) to it.type
        }
    }
}
