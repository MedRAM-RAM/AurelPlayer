package com.medram.aurelplayer.core

import java.io.Serializable


/** One copy of a title that a search site offers. */
data class Release(
    val guid: String,
    val indexerId: Int,
    val title: String,
    val site: String = "",
    /** "WEBDL-1080p", and the lines of its picture, 0 when nobody knows. */
    val quality: String = "",
    val lines: Int = 0,
    /** Where it was taken from, in the service's own word: "webdl", "bluray". */
    val source: String = "",
    val bytes: Long = 0,
    val hours: Long = 0,
    /** Null for what is not a torrent. */
    val seeders: Int? = null,
    val leechers: Int? = null,
    val torrent: Boolean = true,
    val score: Int = 0,
    /** English names, as the service has them. */
    val languages: List<String> = emptyList(),
    /** A whole season in one download, or the numbers of its episodes. */
    val whole: Boolean = false,
    val episodes: List<Int> = emptyList(),
    /** The server would take it by itself. Otherwise [why] says what keeps it from that. */
    val fits: Boolean = true,
    val why: List<String> = emptyList(),
) {
    val codec: Codec? get() = Codec.entries.find { it.sign.containsMatchIn(title) }
    val marks: Set<Mark> get() = Mark.entries.filter { it.sign.containsMatchIn(title) }.toSet()
}

/** How the picture is packed, as the names of releases say it. */
enum class Codec(val label: String, pattern: String) {
    AV1("AV1", "av1"), H265("H.265", "x265|h[ .]?265|hevc"), H264("H.264", "x264|h[ .]?264|avc");

    internal val sign = word(pattern)
}

/** What else the name of a release promises. */
enum class Mark(val label: String, pattern: String) {
    HDR("HDR", "hdr(10)?(\\+|plus|p)?"), VISION("Dolby Vision", "dv|dovi|dolby[ .]?vision"), ATMOS("Atmos", "atmos|ddpa[0-9. ]*"), SURROUND("5.1 / 7.1", "(dd|ddp|ddpa|dts|aac|eac3|ac3|truehd|flac|opus|dd\\+)?[ .-]?[57][ .]1"),
    DUBBED("Multi", "multi|dual([ .-]?audio)?|dubbed");

    internal val sign = word(pattern)
}

private fun word(pattern: String) = Regex("(?<![a-z0-9])(?:$pattern)(?![a-z0-9])", RegexOption.IGNORE_CASE)

enum class ReleaseOrder { SERVER, SEEDERS, SMALL, LARGE, NEW, QUALITY }

/** Which releases to show, and in which order. Within one kind of choice any may hold; the kinds hold together. */
data class Sift(
    /** Every word has to be in the name; one with a minus before it must not be. */
    val words: String = "",
    val lines: Set<Int> = emptySet(),
    val sources: Set<String> = emptySet(),
    val codecs: Set<Codec> = emptySet(),
    val marks: Set<Mark> = emptySet(),
    val languages: Set<String> = emptySet(),
    val sites: Set<String> = emptySet(),
    val least: Long? = null,
    val most: Long? = null,
    val seeders: Int? = null,
    val days: Int? = null,
    /** Whole seasons only, or single episodes only. */
    val whole: Boolean? = null,
    val torrent: Boolean? = null,
    val fitting: Boolean = false,
    val order: ReleaseOrder = ReleaseOrder.SERVER,
) : Serializable {
    /** How many choices narrow the list, the words apart. */
    val count: Int
        get() = lines.size + sources.size + codecs.size + marks.size + languages.size + sites.size + listOfNotNull(least, most, seeders, days, whole, torrent).size + if (fitting) 1 else 0

    /** Without any filter; the words and the order stay. */
    fun cleared() = Sift(words = words, order = order)

    fun of(all: List<Release>): List<Release> {
        val (out, wanted) = words.split(' ').filter { it.isNotBlank() }.partition { it.startsWith("-") }
        val left = all.filter { r ->
            (lines.isEmpty() || r.lines in lines) && (sources.isEmpty() || r.source in sources) && (codecs.isEmpty() || r.codec in codecs) && r.marks.containsAll(marks) &&
                (languages.isEmpty() || r.languages.any { it in languages }) && (sites.isEmpty() || r.site in sites) &&
                (least == null || r.bytes >= least) && (most == null || r.bytes <= most) &&
                // Only torrents have seeders.
                (seeders == null || !r.torrent || (r.seeders ?: 0) >= seeders) && (days == null || r.hours <= days * 24L) &&
                (whole == null || r.whole == whole) && (torrent == null || r.torrent == torrent) && (!fitting || r.fits) &&
                wanted.all { r.title.contains(it, ignoreCase = true) } && out.none { it.length > 1 && r.title.contains(it.drop(1), ignoreCase = true) }
        }
        return when (order) {
            ReleaseOrder.SERVER -> left
            ReleaseOrder.SEEDERS -> left.sortedByDescending { it.seeders ?: -1 }
            ReleaseOrder.SMALL -> left.sortedBy { it.bytes }
            ReleaseOrder.LARGE -> left.sortedByDescending { it.bytes }
            ReleaseOrder.NEW -> left.sortedBy { it.hours }
            ReleaseOrder.QUALITY -> left.sortedWith(compareByDescending<Release> { it.lines }.thenByDescending { it.bytes })
        }
    }
}
