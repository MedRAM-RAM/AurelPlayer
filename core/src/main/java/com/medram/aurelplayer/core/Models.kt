package com.medram.aurelplayer.core

import java.io.Serializable
import java.util.UUID

enum class ItemKind { MOVIE, SERIES, SEASON, EPISODE, COLLECTION, PLAYLIST, FOLDER, VIDEO, PERSON, OTHER }

enum class Job { DIRECTOR, WRITER, PRODUCER, COMPOSER }

/** Someone in a title: an actor with a [role], or behind the camera with a [job]. */
data class Person(val id: UUID, val name: String, val role: String?, val imageUrl: String?, val job: Job? = null)

/** A trailer on another site. */
data class Trailer(val name: String, val url: String)

/** The title's page on another site. */
data class Link(val name: String, val url: String)

private val youtubePage = Regex("https?://(?:(?:www|m|music)\\.)?(?:youtube(?:-nocookie)?\\.com/(?:watch\\?(?:[^#]*&)?v=|embed/|shorts/|live/|v/)|youtu\\.be/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-]).*", RegexOption.IGNORE_CASE)

/** The film a YouTube address leads to; null for any other address. */
fun youtubeId(url: String): String? = youtubePage.matchEntire(url.trim())?.groupValues?.get(1)

/** One file a title can be played from: another cut, another resolution. */
data class Version(
    val id: String,
    val name: String,
    val tech: MediaTech? = null,
    val container: String? = null,
    val bytes: Long? = null,
    val bitrate: Int? = null,
    val path: String? = null,
    val video: VideoInfo? = null,
    val audio: List<TrackInfo> = emptyList(),
    val subtitles: List<TrackInfo> = emptyList(),
)

data class VideoInfo(val codec: String?, val width: Int, val height: Int, val fps: Float?, val bits: Int?, val range: String?, val bitrate: Int?)

/** A correction belongs to one subtitle on the original film timeline. */
data class CaptionClock(val offsetMs: Long, val stretch: Double) {
    companion object {
        fun checked(offset: Long?, stretch: Double?): CaptionClock? =
            if (offset != null && offset in -600000L..600000L && stretch != null && stretch in 0.5..2.0)
                CaptionClock(offset, stretch) else null
    }
}

/** What was chosen on a title's page before playing: which file and which of its tracks. Null leaves it to the usual rules. */
data class Picks(val version: String? = null, val audio: Int? = null, val subtitle: Int? = null, val timing: CaptionClock? = null) {
    companion object {
        /** The subtitle picked is none at all. */
        const val NO_SUBTITLE = -1
    }
}

/** A library entry as the screens need it. Image URLs carry no credentials. */
data class Item(
    val id: UUID,
    val name: String,
    val kind: ItemKind,
    val overview: String? = null,
    val year: Int? = null,
    val runtimeMs: Long? = null,
    val rating: Float? = null,
    /** How many of a hundred critics liked it. */
    val critics: Float? = null,
    val officialRating: String? = null,
    val genres: List<String> = emptyList(),
    val seriesId: UUID? = null,
    val seriesName: String? = null,
    val seasonId: UUID? = null,
    val index: Int? = null,
    val parentIndex: Int? = null,
    val played: Boolean = false,
    val favorite: Boolean = false,
    val positionMs: Long = 0,
    val unplayedCount: Int? = null,
    val posterUrl: String? = null,
    val thumbUrl: String? = null,
    val backdropUrl: String? = null,
    val logoUrl: String? = null,
    val people: List<Person> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val resolution: String? = null,
    val tech: MediaTech? = null,
    /** BlurHash of the widest picture, see [Ground]. */
    val hash: String? = null,
    val tagline: String? = null,
    val studios: List<String> = emptyList(),
    /** Its files, known only on its own page. */
    val versions: List<Version> = emptyList(),
    val trailers: List<Trailer> = emptyList(),
    val links: List<Link> = emptyList(),
    /** How many trailers and extras the server keeps beside it. */
    val localTrailers: Int = 0,
    val extras: Int = 0,
    val canDelete: Boolean = false,
    /** Its place in the playlist it was listed from: a title can stand in one twice. */
    val entryId: String? = null,
    /** First shown, or a person's birthday, and the day they died, in days since 1970. */
    val since: Long? = null,
    val until: Long? = null,
    /** Where a person was born. */
    val place: String? = null,
    val childCount: Int? = null,
    /** An episode the server knows of without having its file, such as one that is not out yet. */
    val missing: Boolean = false,
    /** Its id at IMDb, known only on its own page. */
    val imdb: String? = null,
) {
    val progress: Float?
        get() = runtimeMs?.takeIf { it > 0 && positionMs > 0 }?.let { (positionMs.toFloat() / it).coerceIn(0f, 1f) }

    /** What is left to watch: the whole runtime for a title not started or already seen. */
    val leftMs: Long?
        get() = runtimeMs?.takeIf { it > 0 }?.let { if (played && positionMs == 0L) it else (it - positionMs).coerceAtLeast(0) }

    val isPlayable: Boolean get() = !missing && (kind == ItemKind.MOVIE || kind == ItemKind.EPISODE || kind == ItemKind.VIDEO)

    /** "S1:E3" for episodes. */
    val episodeLabel: String?
        get() = if (kind == ItemKind.EPISODE && index != null) "S${parentIndex ?: 0}:E$index" else null
}

data class Library(val id: UUID, val name: String, val type: String?, val imageUrl: String?)

data class Page(val items: List<Item>, val total: Int)

enum class SortBy(val api: String) {
    NAME("SortName"), ADDED("DateCreated"), RELEASED("PremiereDate"), RATING("CommunityRating"),
    RUNTIME("Runtime"), PLAYED("DatePlayed"), RANDOM("Random"),
}

enum class ItemFilter { ALL, UNPLAYED, PLAYED, FAVORITES }

/** Something a title has or is, to narrow a library by. */
enum class Trait { UHD, SUBTITLED, CONTINUING, ENDED }

/** The choices of a library's filter page; several of one kind mean any of them. */
data class Narrow(
    /** A first letter, or [OTHER] for digits and signs. */
    val letter: String? = null,
    val genres: Set<String> = emptySet(),
    val decades: Set<Int> = emptySet(),
    val ratings: Set<String> = emptySet(),
    val audio: Set<String> = emptySet(),
    val subtitles: Set<String> = emptySet(),
    val traits: Set<Trait> = emptySet(),
) : Serializable {
    /** How many choices are made. */
    val count: Int get() = genres.size + decades.size + ratings.size + audio.size + subtitles.size + traits.size + if (letter == null) 0 else 1

    val years: List<Int> get() = decades.sorted().flatMap { it until it + 10 }

    companion object {
        const val OTHER = "#"
    }
}

/** A page of titles: where they come from, how they are narrowed and in which order. */
data class Query(
    val parent: UUID? = null,
    val sort: SortBy = SortBy.NAME,
    val ascending: Boolean = true,
    val filter: ItemFilter = ItemFilter.ALL,
    val narrow: Narrow = Narrow(),
    /** Everything of one genre; [Narrow.genres] then says nothing. */
    val genre: String? = null,
    val studio: String? = null,
    val person: UUID? = null,
    /** Films and series wherever they are, not only what lies directly in [parent]. */
    val deep: Boolean = false,
)

/** What a library can be narrowed by: only what occurs in it. Languages are pairs of code and name. */
data class Choices(
    val genres: List<String> = emptyList(),
    val decades: List<Int> = emptyList(),
    val ratings: List<String> = emptyList(),
    val audio: List<Pair<String, String>> = emptyList(),
    val subtitles: List<Pair<String, String>> = emptyList(),
)

/** Why the server recommends a row of titles. */
enum class Reason { WATCHED, LIKED, DIRECTOR, ACTOR }

/** Titles recommended because of [name], a title or a person. */
data class Because(val reason: Reason, val name: String, val items: List<Item>)

/** What the signed-in user may do on the server. */
data class Rights(
    val admin: Boolean = false,
    val collections: Boolean = false,
    val delete: Boolean = false,
    val download: Boolean = false,
    /** Whether it may look for subtitles, add some and delete them. */
    val subtitles: Boolean = false,
    /** Whether it may watch with a group, and start one. */
    val joinGroups: Boolean = false,
    val openGroups: Boolean = false,
)

data class TrackInfo(
    val index: Int,
    val title: String,
    val language: String?,
    val codec: String?,
    val forced: Boolean = false,
    val hearingImpaired: Boolean = false,
    val default: Boolean = false,
    val external: Boolean = false,
    val deliveryUrl: String? = null,
)

/** A subtitle found by the server's subtitle providers. */
data class RemoteSubtitle(
    val id: String,
    val name: String,
    val provider: String?,
    val format: String?,
    val downloads: Int?,
    val rating: Float?,
    val hearingImpaired: Boolean,
    val language: String,
    /** Made for this very file. */
    val exact: Boolean = false,
    val forced: Boolean = false,
    /** Translated by a machine. */
    val machine: Boolean = false,
    /** Who made or uploaded it. */
    val author: String? = null,
    /** The frames per second it was timed for. */
    val fps: Float? = null,
)

object SubtitleFormats {
    private val text = setOf("srt", "subrip", "ass", "ssa", "vtt", "webvtt", "mov_text", "tx3g", "text", "sub", "smi", "ttml")

    /** True for subtitles made of text (they can be restyled and shifted); false for pictures such as PGS. */
    fun isText(codec: String?): Boolean = codec == null || codec.lowercase() in text

    /** The format the server is asked to deliver: ASS keeps its styles, the rest becomes SRT. */
    fun extension(codec: String?): String = when (codec?.lowercase()) {
        "ass", "ssa" -> "ass"
        "vtt", "webvtt" -> "vtt"
        else -> "srt"
    }
}

/** Everything the player needs to start one item. */
data class StreamInfo(
    val item: Item,
    val url: String,
    val method: PlayMethod,
    val mediaSourceId: String,
    val playSessionId: String?,
    val container: String?,
    val videoCodec: String?,
    val videoRange: String?,
    val width: Int?,
    val height: Int?,
    val bitrate: Int?,
    val audio: List<TrackInfo>,
    val subtitles: List<TrackInfo>,
    val segments: List<Segment>,
    val support: SourceSupport,
    val trickplay: Trickplay? = null,
    /** The audio track to start with, counted among the file's audio tracks; null for the player's own choice. */
    val audioPick: Int? = null,
    /** The stream index of the subtitle to start with, [Picks.NO_SUBTITLE] for none, null for the usual rules. */
    val subtitlePick: Int? = null,
    /** Played from this device's own copy. */
    val local: Boolean = false,
    /** The stream index of the subtitle the server would begin with: the one chosen last, or one its own rules lead to. */
    val subtitleDefault: Int? = null,
    val habits: Habits? = null,
)

data class Trickplay(val width: Int, val height: Int, val tileW: Int, val tileH: Int, val count: Int, val intervalMs: Long) {
    val perTile get() = tileW * tileH
    fun valid() = width in 1..1280 && height in 1..1280 && tileW in 1..100 && tileH in 1..100 &&
        count > 0 && intervalMs > 0 && width.toLong() * height * perTile <= 8_000_000
    fun index(ms: Long) = (ms / intervalMs).coerceIn(0, count.toLong() - 1).toInt()
}
