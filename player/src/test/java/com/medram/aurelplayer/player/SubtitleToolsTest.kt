package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.Chapter
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType
import java.nio.charset.Charset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleToolsTest {
    private val lines = listOf(Timed(1_000, 3_000, "a"), Timed(2_500, 4_000, "b"), Timed(10_000, 12_000, "c"))

    @Test
    fun activeAtFindsOverlappingLines() {
        assertEquals(emptyList<String>(), SubtitleTiming.activeAt(lines, 500))
        assertEquals(listOf("a"), SubtitleTiming.activeAt(lines, 1_000))
        assertEquals(listOf("a", "b"), SubtitleTiming.activeAt(lines, 2_800))
        assertEquals(listOf("b"), SubtitleTiming.activeAt(lines, 3_000))
        assertEquals(emptyList<String>(), SubtitleTiming.activeAt(lines, 4_000))
        assertEquals(listOf("c"), SubtitleTiming.activeAt(lines, 11_999))
    }

    @Test
    fun offsetMovesTheLines() {
        // A +2 s offset shows "a" from 3 s: the screen asks for position − offset.
        val offset = 2_000L
        assertEquals(emptyList<String>(), SubtitleTiming.activeAt(lines, 2_000 - offset))
        assertEquals(listOf("a"), SubtitleTiming.activeAt(lines, 3_000 - offset))
        assertEquals("+2.00 s", SubtitleTiming.formatOffset(offset))
        assertEquals("−0.10 s", SubtitleTiming.formatOffset(-100))
        assertEquals("0.00 s", SubtitleTiming.formatOffset(0))
    }

    @Test
    fun oldArabicFilesBecomeUtf8() {
        val text = "مرحبا بك"
        val legacy = text.toByteArray(Charset.forName("windows-1256"))
        assertEquals(text, String(SubtitleText.toUtf8(legacy), Charsets.UTF_8))
        val utf8 = text.toByteArray(Charsets.UTF_8)
        assertArrayEquals(utf8, SubtitleText.toUtf8(utf8))
        val french = "Déjà vu"
        assertEquals(french, String(SubtitleText.toUtf8(french.toByteArray(Charset.forName("windows-1252"))), Charsets.UTF_8))
    }

    @Test
    fun kindFromNameOrCodec() {
        assertEquals("ass", SubtitleText.kind("http://h/Stream.ass?x=1"))
        assertEquals("vtt", SubtitleText.kind("movie.VTT"))
        assertEquals("srt", SubtitleText.kind("content://x/y"))
        assertEquals("ass", SubtitleText.kind(null, "ssa"))
    }

    @Test
    fun languagesCompareAcrossCodeStyles() {
        assertTrue(Languages.same("ar", "ara"))
        assertTrue(Languages.same("fre", "fra"))
        assertTrue(Languages.same("fr-FR", "fre"))
        assertFalse(Languages.same("eng", "ara"))
        assertFalse(Languages.same(null, null))
        assertEquals("fre", Languages.searchCode("fr"))
        assertEquals("ara", Languages.searchCode("ar"))
        assertEquals("English", Languages.displayName("eng", java.util.Locale.ENGLISH))
    }

    @Test
    fun defaultPrefersFullLinesInTheChosenLanguage() {
        val opts = listOf(
            SubtitleOption("1", "Eng", "eng", isDefault = true),
            SubtitleOption("2", "Ar forced", "ara", forced = true),
            SubtitleOption("3", "Ar", "ara"),
        )
        assertEquals("3", SubtitleChoice.default(opts, "ara")?.key)
        assertEquals("1", SubtitleChoice.default(opts, "")?.key)
        assertEquals("1", SubtitleChoice.default(opts, "ger")?.key)
        assertNull(SubtitleChoice.default(listOf(SubtitleOption("x", "x", "spa")), ""))
        val groups = SubtitleChoice.groups(opts + SubtitleOption("4", "?", null), "ara")
        assertEquals(listOf("ara", "eng", null), groups.map { it.first })
    }

    @Test
    fun madeUpChaptersAreNotMarked() {
        val made = (0 until 24).map { Chapter("Chapter ${it + 1}", it * 300_000L) }
        assertTrue(SeekMarks.chapters(made, 7_200_000).isEmpty())
        val named = listOf(Chapter("Opening", 0), Chapter("Part A", 90_000), Chapter("Part B", 700_000), Chapter("Ending", 1_300_000))
        val marks = SeekMarks.chapters(named, 1_400_000)
        assertEquals(3, marks.size)
        assertEquals("Part B", SeekMarks.chapterAt(named, 1_400_000, 800_000))
        assertNull(SeekMarks.chapterAt(made, 7_200_000, 800_000))
    }

    @Test
    fun segmentsBecomeFractions() {
        val s = SeekMarks.segments(listOf(Segment(SegmentType.INTRO, 60_000, 150_000)), 600_000)
        assertEquals(0.1f, s.single().first.start, 0.0001f)
        assertEquals(0.25f, s.single().first.endInclusive, 0.0001f)
    }
}
