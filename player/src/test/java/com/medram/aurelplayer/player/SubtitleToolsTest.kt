package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.Chapter
import com.medram.aurelplayer.core.Habits
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.core.Subtitled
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

    // ---- Which subtitle a title begins with

    private val english = SubtitleOption("s:2", "English", "eng", isDefault = true)
    private val englishSdh = SubtitleOption("s:3", "English SDH", "eng", hearingImpaired = true)
    private val arabic = SubtitleOption("s:4", "Arabic", "ara", external = true)
    private val arabicSigns = SubtitleOption("s:5", "Arabic signs", "ara", forced = true)
    private val all = listOf(english, englishSdh, arabic, arabicSigns)

    private fun begin(
        options: List<SubtitleOption> = all, last: Subtitled? = null, there: Int? = null, series: Subtitled? = null, own: String = "", habits: Habits? = Habits(), app: String = "ar", heard: String? = "eng",
    ) = SubtitleChoice.begin(options, last, there, series, own, habits, app, heard)

    @Test
    fun theSubtitleChosenLastForATitleComesBack() {
        val last = Subtitled(3, "eng", "English SDH")
        assertEquals(englishSdh, begin(last = last))
        assertNull("No subtitles is a choice as well", begin(last = Subtitled(Picks.NO_SUBTITLE)))
        // A file was added in front of it since: the name says which one it was.
        val moved = listOf(SubtitleOption("s:3", "French", "fre")) + all.map { it.copy(key = "s:${it.key.drop(2).toInt() + 2}") }
        assertEquals("s:5", begin(moved, last)?.key)
        // The one with this name is gone: another in its language is nearer than any rule.
        assertEquals(english, begin(listOf(arabic, english), last))
        assertEquals("Nothing is left of its language", arabic, begin(listOf(arabic), last))
    }

    @Test
    fun aFileOfThisDeviceComesBackOnlyAsItself() {
        val file = SubtitleOption("f:1", "mine.srt", null, external = true, uri = "content://mine")
        assertEquals(file, begin(all + file, Subtitled(label = "mine.srt", file = "content://mine")))
        assertEquals("Without it the rules decide", arabic, begin(last = Subtitled(label = "mine.srt", file = "content://mine")))
        assertNull(SubtitleChoice.again(all + file, Subtitled(9, null, "mine.srt")))
    }

    @Test
    fun aChoiceMadeOnAnotherDeviceIsTheNewerOne() {
        val last = Subtitled(3, "eng", "English SDH")
        assertEquals(arabic, begin(last = last, there = 4))
        assertNull(begin(last = last, there = Picks.NO_SUBTITLE))
        assertEquals("This one was made while the server was away", englishSdh, begin(last = last.copy(untold = true), there = 4))
        assertEquals("An account that remembers nothing has nothing to say", englishSdh, begin(last = last, there = 4, habits = Habits(remembers = false)))
        assertEquals("The server's number is of a file that is gone", englishSdh, begin(last = last, there = 17))
    }

    @Test
    fun theNextEpisodeGoesOnWithTheSameKind() {
        assertEquals(englishSdh, begin(series = Subtitled(null, "eng", "English SDH")))
        assertEquals(arabicSigns, begin(series = Subtitled(null, "ara", "whatever", forced = true)))
        assertNull(begin(series = Subtitled(Picks.NO_SUBTITLE)))
        assertEquals("What was chosen for the title itself counts more", arabic, begin(last = Subtitled(4, "ara", "Arabic"), series = Subtitled(null, "eng", "English")))
    }

    @Test
    fun withoutAChoiceTheLanguageDecides() {
        assertEquals("That of the app", arabic, begin())
        assertEquals("The account's comes before it, which the plugin sets", englishSdh.copy(hearingImpaired = false), begin(listOf(arabic, englishSdh.copy(hearingImpaired = false)), habits = Habits(subtitle = "eng"), heard = "jpn"))
        assertEquals("The player's own comes before both", arabic, begin(own = "ara", habits = Habits(subtitle = "eng"), app = "en"))
        assertEquals("Nothing in that language: the file's own default", english, begin(listOf(english, englishSdh), app = "fr"))
        assertEquals("An account that was never asked", arabic, begin(habits = null))
    }

    @Test
    fun theAccountSaysWhenSubtitlesShow() {
        fun mode(mode: Habits.Mode, heard: String?, options: List<SubtitleOption> = all) = begin(options, habits = Habits(subtitle = "ara", mode = mode), heard = heard)
        for (heard in listOf("eng", "ara")) {
            assertEquals(arabic, mode(Habits.Mode.ALWAYS, heard))
            assertEquals(arabicSigns, mode(Habits.Mode.FORCED, heard))
            assertNull(mode(Habits.Mode.NONE, heard))
        }
        assertEquals("Another language is spoken", arabic, mode(Habits.Mode.SMART, "eng"))
        assertEquals("The viewer's own language is spoken", arabicSigns, mode(Habits.Mode.SMART, "ara"))
        assertNull(mode(Habits.Mode.SMART, "ara", listOf(english, arabic)))
        assertEquals(arabic, mode(Habits.Mode.DEFAULT, "eng"))
        assertEquals("What the file brings by itself", english, mode(Habits.Mode.DEFAULT, "ara"))
    }

    @Test
    fun onlyWhatIsSaidCountsForTheTiming() {
        val all = listOf(
            Timed(0, 1_000, "[door closes]"), Timed(2_000, 3_000, "(sighs) Where is he?"), Timed(4_000, 5_000, "♪ la la la ♪"),
            Timed(6_000, 7_000, "- "), Timed(8_000, 8_000, "no time"), Timed(9_000, 11_000, "أين هو؟"), Timed(10_000, 12_000, "لا أدري"),
        )
        assertEquals(listOf(2_000L..3_000L, 9_000L..12_000L), spoken(all) { it })
    }

    @Test
    fun aStretchedSubtitleIsAskedForAtTheRightMoment() {
        // Its line of the first hour belongs two and a half minutes later.
        assertEquals(3_600_000L, SubtitleTiming.within(3_752_500, 2_500, 25.0 / 24))
        assertEquals(5_000L, SubtitleTiming.within(7_000, 2_000, 1.0))
    }
}
