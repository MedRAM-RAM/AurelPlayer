package com.medram.aurelplayer.core

/** A part of the video that can be skipped (intro, recap, credits...). Times in milliseconds. */
data class Segment(val type: SegmentType, val startMs: Long, val endMs: Long)

enum class SegmentType { INTRO, RECAP, PREVIEW, OUTRO, COMMERCIAL }

data class Chapter(val name: String, val startMs: Long)

object Segments {
    /** Ticks are 100 ns. */
    fun ticksToMs(ticks: Long): Long = ticks / 10_000

    fun msToTicks(ms: Long): Long = ms * 10_000

    /** The segment playing at [positionMs], ignoring the last half second so a skip never loops. */
    fun active(segments: List<Segment>, positionMs: Long): Segment? =
        segments.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - 500 }

    private val introNames = Regex("(?i)\\b(intro|opening|op)\\b|مقدمة|شارة البداية")
    private val outroNames = Regex("(?i)\\b(outro|credits|ending|ed)\\b|شارة النهاية|النهاية")
    private val recapNames = Regex("(?i)\\b(recap|previously)\\b|ملخص")

    /**
     * Segments from named chapters, for servers without Media Segments: a chapter named "Intro",
     * "Opening", "Credits"... lasts until the next chapter (or [durationMs]).
     */
    fun fromChapters(chapters: List<Chapter>, durationMs: Long): List<Segment> {
        val sorted = chapters.sortedBy { it.startMs }
        return sorted.mapIndexedNotNull { i, c ->
            val type = when {
                introNames.containsMatchIn(c.name) -> SegmentType.INTRO
                recapNames.containsMatchIn(c.name) -> SegmentType.RECAP
                outroNames.containsMatchIn(c.name) -> SegmentType.OUTRO
                else -> return@mapIndexedNotNull null
            }
            val end = sorted.getOrNull(i + 1)?.startMs ?: durationMs
            if (end > c.startMs) Segment(type, c.startMs, end) else null
        }
    }

    /** Server segments win; chapter segments fill only types the server did not send. */
    fun merge(server: List<Segment>, chapters: List<Segment>): List<Segment> {
        val types = server.map { it.type }.toSet()
        return (server + chapters.filter { it.type !in types }).sortedBy { it.startMs }
    }
}
