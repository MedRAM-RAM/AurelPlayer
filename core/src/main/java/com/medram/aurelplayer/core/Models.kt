package com.medram.aurelplayer.core

import java.util.UUID

enum class ItemKind { MOVIE, SERIES, SEASON, EPISODE, COLLECTION, FOLDER, VIDEO, OTHER }

data class Person(val id: UUID, val name: String, val role: String?, val imageUrl: String?)

/** A library entry as the screens need it. Image URLs carry no credentials. */
data class Item(
    val id: UUID,
    val name: String,
    val kind: ItemKind,
    val overview: String? = null,
    val year: Int? = null,
    val runtimeMs: Long? = null,
    val rating: Float? = null,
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
) {
    val progress: Float?
        get() = runtimeMs?.takeIf { it > 0 && positionMs > 0 }?.let { (positionMs.toFloat() / it).coerceIn(0f, 1f) }

    /** What is left to watch: the whole runtime for a title not started or already seen. */
    val leftMs: Long?
        get() = runtimeMs?.takeIf { it > 0 }?.let { if (played && positionMs == 0L) it else (it - positionMs).coerceAtLeast(0) }

    val isPlayable: Boolean get() = kind == ItemKind.MOVIE || kind == ItemKind.EPISODE || kind == ItemKind.VIDEO

    /** "S1:E3" for episodes. */
    val episodeLabel: String?
        get() = if (kind == ItemKind.EPISODE && index != null) "S${parentIndex ?: 0}:E$index" else null
}

data class Library(val id: UUID, val name: String, val type: String?, val imageUrl: String?)

data class Page(val items: List<Item>, val total: Int)

enum class SortBy(val api: String) { NAME("SortName"), ADDED("DateCreated"), RELEASED("PremiereDate"), RATING("CommunityRating"), RANDOM("Random") }

enum class ItemFilter { ALL, UNPLAYED, PLAYED, FAVORITES }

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
)

data class Trickplay(val width: Int, val height: Int, val tileW: Int, val tileH: Int, val count: Int, val intervalMs: Long) {
    val perTile get() = tileW * tileH
    fun valid() = width in 1..1280 && height in 1..1280 && tileW in 1..100 && tileH in 1..100 &&
        count > 0 && intervalMs > 0 && width.toLong() * height * perTile <= 8_000_000
    fun index(ms: Long) = (ms / intervalMs).coerceIn(0, count.toLong() - 1).toInt()
}
