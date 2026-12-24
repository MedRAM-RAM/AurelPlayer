package com.medram.aurelplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleasesTest {
    private val gb = 1_000_000_000L
    private val web = Release("a", 1, "Spring.2019.1080p.WEB-DL.DDP5.1.H.264-GRP", "One", lines = 1080, source = "webdl", bytes = 4 * gb, hours = 50, seeders = 12, languages = listOf("English"))
    private val disc = Release("b", 2, "Spring 2019 2160p BluRay x265 DV HDR10+ TrueHD 7.1 Atmos", "Two", lines = 2160, source = "bluray", bytes = 30 * gb, hours = 900, seeders = 3, languages = listOf("English", "French"), fits = false)
    private val small = Release("c", 1, "Spring.2019.720p.HEVC.MULTi", "One", lines = 720, source = "webrip", bytes = gb / 2, hours = 2, seeders = 80, languages = listOf("Arabic"))
    private val news = Release("d", 3, "Spring.2019.1080p.AV1", "News", lines = 1080, bytes = 2 * gb, hours = 10, torrent = false)
    private val all = listOf(web, disc, small, news)

    private fun Sift.names() = of(all).joinToString("") { it.guid }

    @Test fun theNameTellsHowItIsMade() {
        assertEquals(listOf(Codec.H264, Codec.H265, Codec.H265, Codec.AV1), all.map { it.codec })
        assertEquals(setOf(Mark.SURROUND), web.marks)
        assertEquals(setOf(Mark.HDR, Mark.VISION, Mark.SURROUND, Mark.ATMOS), disc.marks)
        assertEquals(setOf(Mark.DUBBED), small.marks)
        assertNull("part of a word is no sign", Release("e", 1, "Advent.Hdrive.Xavc7").codec)
        assertEquals(emptySet<Mark>(), Release("e", 1, "Advent.Hdrive.2015.1080p").marks)
    }

    @Test fun everyFilterNarrows() {
        assertEquals("abcd", Sift().names())
        assertEquals("abd", Sift(lines = setOf(1080, 2160)).names())
        assertEquals("b", Sift(sources = setOf("bluray")).names())
        assertEquals("bc", Sift(codecs = setOf(Codec.H265)).names())
        assertEquals("b", Sift(marks = setOf(Mark.HDR, Mark.ATMOS)).names())
        assertEquals("bc", Sift(languages = setOf("French", "Arabic")).names())
        assertEquals("ac", Sift(sites = setOf("One")).names())
        assertEquals("ad", Sift(least = gb, most = 8 * gb).names())
        assertEquals("usenet has no seeders", "acd", Sift(seeders = 5).names())
        assertEquals("cd", Sift(days = 1).names())
        assertEquals("d", Sift(torrent = false).names())
        assertEquals("acd", Sift(fitting = true).names())
        assertEquals("", Sift(whole = true).names())
        assertEquals("ad", Sift(words = "spring 1080p").names())
        assertEquals("a", Sift(words = "1080P -av1").names())
        assertEquals("a", Sift(lines = setOf(1080), sites = setOf("One")).names())
    }

    @Test fun theOrders() {
        fun order(o: ReleaseOrder) = Sift(order = o).names()
        assertEquals("abcd", order(ReleaseOrder.SERVER))
        assertEquals("cabd", order(ReleaseOrder.SEEDERS))
        assertEquals("cdab", order(ReleaseOrder.SMALL))
        assertEquals("badc", order(ReleaseOrder.LARGE))
        assertEquals("cdab", order(ReleaseOrder.NEW))
        assertEquals("badc", order(ReleaseOrder.QUALITY))
    }

    @Test fun clearingKeepsTheWordsAndTheOrder() {
        val sift = Sift("web", lines = setOf(1080), least = gb, fitting = true, order = ReleaseOrder.NEW)
        assertEquals(3, sift.count)
        assertEquals(Sift("web", order = ReleaseOrder.NEW), sift.cleared())
        assertEquals(0, sift.cleared().count)
    }
}
