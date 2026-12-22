package com.medram.aurelplayer.core

import java.util.UUID
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.artistApi
import org.jellyfin.sdk.api.client.extensions.instantMixApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.lyricApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.LyricDto
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetAlbumArtistsRequest
import org.jellyfin.sdk.model.api.request.GetInstantMixFromItemRequest
import org.jellyfin.sdk.model.api.request.GetItemsRequest

/** Who made a song or an album, and which album a song is from. */
data class Track(
    val artist: String? = null, val artistId: UUID? = null, val album: String? = null, val albumId: UUID? = null,
    /** The server has its words. */
    val words: Boolean = false,
    /** What the server would add to its loudness, in dB, so that all songs sound equally loud. */
    val gain: Float? = null,
)

/** A line of a song. [atMs] is when it is sung, or null in words that carry no times. */
data class Verse(val atMs: Long?, val text: String)

object Verses {
    internal fun of(words: LyricDto): List<Verse> =
        words.lyrics.map { Verse(it.start?.let(Segments::ticksToMs), it.text.trim()) }.dropWhile { it.text.isEmpty() && it.atMs == null }.dropLastWhile { it.text.isEmpty() }

    /** The line sung at [ms], or -1 before the first and in words without times. */
    fun at(verses: List<Verse>, ms: Long): Int = verses.indexOfLast { it.atMs != null && it.atMs <= ms }
}

/** The parts of a music library. */
enum class Shelf { ALBUMS, ARTISTS, SONGS, PLAYLISTS }

suspend fun JellyfinClient.shelf(shelf: Shelf, q: Query, start: Int = 0, limit: Int = 60): Page = when (shelf) {
    Shelf.ALBUMS -> page(q.copy(deep = true), start, limit, kinds = listOf(BaseItemKind.MUSIC_ALBUM))
    Shelf.SONGS -> page(q.copy(deep = true), start, limit, kinds = listOf(BaseItemKind.AUDIO))
    Shelf.ARTISTS -> io {
        val r = api.artistApi.getAlbumArtists(
            GetAlbumArtistsRequest(
                userId = userId, parentId = q.parent, startIndex = start, limit = limit, fields = fields, enableUserData = true, enableTotalRecordCount = true,
                isFavorite = true.takeIf { q.filter == ItemFilter.FAVORITES },
                sortBy = listOf(ItemSortBy.fromName(q.sort.api), ItemSortBy.SORT_NAME), sortOrder = listOf(if (q.ascending) SortOrder.ASCENDING else SortOrder.DESCENDING),
            ),
        ).content
        Page(r.items.map(::map), r.totalRecordCount)
    }
    Shelf.PLAYLISTS -> io {
        // They lie outside the library, and only the kind of what is in them tells which are music.
        val r = api.libraryApi.getItems(
            GetItemsRequest(
                userId = userId, recursive = true, includeItemTypes = listOf(BaseItemKind.PLAYLIST), mediaTypes = listOf(MediaType.AUDIO), startIndex = start, limit = limit, fields = fields,
                enableUserData = true, isFavorite = true.takeIf { q.filter == ItemFilter.FAVORITES }, enableTotalRecordCount = true,
                sortBy = listOf(ItemSortBy.fromName(q.sort.api), ItemSortBy.SORT_NAME), sortOrder = listOf(if (q.ascending) SortOrder.ASCENDING else SortOrder.DESCENDING),
            ),
        ).content
        Page(r.items.map(::map), r.totalRecordCount)
    }
}

/** The songs of an album in its order, or of an artist, album by album from the newest on. */
suspend fun JellyfinClient.songsOf(item: Item): List<Item> = io {
    val artist = item.kind == ItemKind.ARTIST
    api.libraryApi.getItems(
        GetItemsRequest(
            userId = userId, recursive = true, includeItemTypes = listOf(BaseItemKind.AUDIO), fields = fields, enableUserData = true,
            parentId = item.id.takeIf { !artist }, artistIds = if (artist) listOf(item.id) else null, limit = MOST_SONGS,
            sortBy = listOfNotNull(ItemSortBy.PRODUCTION_YEAR.takeIf { artist }, ItemSortBy.ALBUM.takeIf { artist }, ItemSortBy.PARENT_INDEX_NUMBER, ItemSortBy.INDEX_NUMBER, ItemSortBy.SORT_NAME),
            sortOrder = if (artist) listOf(SortOrder.DESCENDING, SortOrder.ASCENDING, SortOrder.ASCENDING, SortOrder.ASCENDING, SortOrder.ASCENDING) else listOf(SortOrder.ASCENDING),
        ),
    ).content.items.map(::map)
}

/** The songs of [artist] this user played the most, if any was played. */
suspend fun JellyfinClient.favoritesOf(artist: UUID, limit: Int = 5): List<Item> = io {
    api.libraryApi.getItems(
        GetItemsRequest(
            userId = userId, recursive = true, includeItemTypes = listOf(BaseItemKind.AUDIO), fields = fields, enableUserData = true, artistIds = listOf(artist), limit = limit,
            isPlayed = true, sortBy = listOf(ItemSortBy.PLAY_COUNT, ItemSortBy.SORT_NAME), sortOrder = listOf(SortOrder.DESCENDING, SortOrder.ASCENDING),
        ),
    ).content.items.map(::map)
}

/** The albums of [artist], the newest first. */
suspend fun JellyfinClient.albumsOf(artist: UUID): List<Item> = io {
    api.libraryApi.getItems(
        GetItemsRequest(
            userId = userId, recursive = true, includeItemTypes = listOf(BaseItemKind.MUSIC_ALBUM), albumArtistIds = listOf(artist), fields = fields, enableUserData = true,
            sortBy = listOf(ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME), sortOrder = listOf(SortOrder.DESCENDING, SortOrder.ASCENDING),
        ),
    ).content.items.map(::map)
}

/** Songs that go with [id], a song, an album, an artist or a playlist, as the server mixes them. */
suspend fun JellyfinClient.mix(id: UUID): List<Item> = io {
    api.instantMixApi.getInstantMixFromItem(GetInstantMixFromItemRequest(itemId = id, userId = userId, limit = 100, fields = fields, enableUserData = true)).content.items.map(::map)
}.filter { it.kind == ItemKind.SONG }

/** A song's words, or nothing when the server has none. */
suspend fun JellyfinClient.words(song: UUID): List<Verse> = try {
    io { Verses.of(api.lyricApi.getLyrics(song).content) }
} catch (e: InvalidStatusException) {
    if (e.status == 404) emptyList() else throw e
}

/** Where a song's file is; [converted] asks the server to turn it into a kind every device plays. The credential goes in the header. */
fun JellyfinClient.songUrl(song: String, converted: Boolean): String {
    val base = "${session?.serverUrl.orEmpty()}/Audio/$song"
    // No kind of file is accepted as it is, so the server always converts.
    return if (converted) "$base/universal?container=none&transcodingContainer=mp4&transcodingProtocol=hls&audioCodec=aac&maxStreamingBitrate=320000&audioBitRate=320000&deviceId=${api.deviceInfo.id}"
    else "$base/stream?static=true"
}

fun JellyfinClient.coverUrl(item: String): String = "${session?.serverUrl.orEmpty()}/Items/$item/Images/Primary?maxWidth=480&quality=90"

/** What the server is told about a song that plays. */
fun heard(song: Item, converted: Boolean) = StreamInfo(
    song, url = "", method = if (converted) PlayMethod.TRANSCODE else PlayMethod.DIRECT_PLAY, mediaSourceId = song.id.toString().replace("-", ""), playSessionId = null, container = null,
    videoCodec = null, videoRange = null, width = null, height = null, bitrate = null, audio = emptyList(), subtitles = emptyList(), segments = emptyList(),
    support = SourceSupport(directPlay = !converted, directStream = false, transcodingUrl = null),
)

/** More than anyone plays through in one go. */
private const val MOST_SONGS = 500
