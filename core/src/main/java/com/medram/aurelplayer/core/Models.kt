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
) {
    val progress: Float?
        get() = runtimeMs?.takeIf { it > 0 && positionMs > 0 }?.let { (positionMs.toFloat() / it).coerceIn(0f, 1f) }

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

/** Preview thumbnails the server cuts from the video: [count] images of [width]x[height] in tiles of [tileW]x[tileH]. */
data class Trickplay(val width: Int, val height: Int, val tileW: Int, val tileH: Int, val count: Int, val intervalMs: Long) {
    val perTile: Int get() = (tileW * tileH).coerceAtLeast(1)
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

/** One subtitle the server's providers (the Jellyarr plugin: SubDL, OpenSubtitles, SubSource) offer for an item. */
data class RemoteSubtitle(
    val id: String,
    val name: String,
    val provider: String,
    val language: String?,
    val format: String?,
    val rating: Float?,
    val downloads: Int?,
    val hashMatch: Boolean,
    val hearingImpaired: Boolean,
)
