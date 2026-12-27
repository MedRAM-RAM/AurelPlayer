package com.medram.aurelplayer.core.cast

import com.medram.aurelplayer.core.CaptionClock
import java.util.Locale
import kotlin.math.roundToLong

/** Translate full Jellyfin SRT/VTT cues to a progressive stream's clock exactly once. */
internal class CaptionTimeline(private val origin: Long, private val correction: CaptionClock?) {
    private fun time(value: String): Long {
        val parts = value.split(':', ',', '.').map(String::toLong)
        val ms = parts.foldIndexed(0L) { i, n, v -> n * (if (i == parts.lastIndex) 1000 else 60) + v }
        return (ms * (correction?.stretch ?: 1.0)).roundToLong() + (correction?.offsetMs ?: 0) - origin
    }

    fun render(text: String, vtt: Boolean): ByteArray {
        fun stamp(ms: Long) = String.format(Locale.ROOT, "%02d:%02d:%02d%c%03d",
            ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, if (vtt) '.' else ',', ms % 1000)
        return buildString {
            if (vtt) append("WEBVTT\n\n")
            var number = 0
            for (block in text.removePrefix("\uFEFF").replace("\r\n", "\n").split(blank)) {
                val match = cue.find(block)
                if (match == null) {
                    if (vtt && (block.startsWith("STYLE") || block.startsWith("REGION"))) append(block).append("\n\n")
                    continue
                }
                val start = time(match.groupValues[1]).coerceAtLeast(0)
                val end = time(match.groupValues[2])
                if (end <= start) continue
                if (!vtt) append(++number).append('\n')
                append(stamp(start)).append(" --> ").append(stamp(end))
                append(block.substring(match.range.last + 1).trimEnd()).append("\n\n")
            }
        }.toByteArray()
    }

    companion object {
        private const val clock = """((?:\d{1,5}:)?\d{2}:\d{2}[,.]\d{3})"""
        private val cue = Regex("""(?m)^[ \t]*$clock[ \t]+-->[ \t]+$clock""")
        private val blank = Regex("""\n[ \t]*\n+""")
    }
}
