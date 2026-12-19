package com.medram.aurelplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SegmentsTest {
    private val intro = Segment(SegmentType.INTRO, 10_000, 70_000)

    @Test
    fun activeSegmentAtPosition() {
        assertEquals(intro, Segments.active(listOf(intro), 10_000))
        assertEquals(intro, Segments.active(listOf(intro), 69_000))
        assertNull(Segments.active(listOf(intro), 69_600)) // last half second ignored
        assertNull(Segments.active(listOf(intro), 9_999))
    }

    @Test
    fun chaptersBecomeSegments() {
        val chapters = listOf(
            Chapter("Opening", 0),
            Chapter("Part A", 90_000),
            Chapter("Ending Credits", 1_200_000),
        )
        val s = Segments.fromChapters(chapters, 1_300_000)
        assertEquals(listOf(Segment(SegmentType.INTRO, 0, 90_000), Segment(SegmentType.OUTRO, 1_200_000, 1_300_000)), s)
    }

    @Test
    fun arabicChapterNames() {
        val s = Segments.fromChapters(listOf(Chapter("مقدمة", 0), Chapter("الحلقة", 60_000)), 600_000)
        assertEquals(listOf(Segment(SegmentType.INTRO, 0, 60_000)), s)
    }

    @Test
    fun serverSegmentsWinOverChapters() {
        val chapterIntro = Segment(SegmentType.INTRO, 0, 80_000)
        val chapterOutro = Segment(SegmentType.OUTRO, 900_000, 1_000_000)
        assertEquals(listOf(intro, chapterOutro), Segments.merge(listOf(intro), listOf(chapterIntro, chapterOutro)))
    }

    @Test
    fun ticksConversion() {
        assertEquals(1_000L, Segments.ticksToMs(10_000_000))
        assertEquals(10_000_000L, Segments.msToTicks(1_000))
    }
}
