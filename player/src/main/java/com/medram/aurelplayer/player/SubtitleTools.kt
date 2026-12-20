package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.Chapter
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale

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
)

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
