package com.medram.aurelplayer.core

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.UpdateUserItemDataDto
import org.jellyfin.sdk.model.api.UserItemDataDto
import org.jellyfin.sdk.model.api.request.GetEpisodesRequest
import org.jellyfin.sdk.model.api.request.GetItemsRequest

/** A storage of this device: [root] is where the app keeps titles on it. [name] is null for a storage without one. */
data class Place(val root: File, val name: String?, val free: Long)

object Places {
    /** The folders titles are kept in, the device's own storage first, then its cards and drives. */
    fun roots(context: Context): List<File> {
        val outside = context.getExternalFilesDirs(null).filterNotNull().filter { Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED }
        return (outside + context.filesDir).map { File(it, "downloads") }
    }

    /** The storages a viewer can choose from. The app's inner folder is not one of them: it is only used when nothing else is there. */
    fun all(context: Context): List<Place> {
        val storage = context.getSystemService(StorageManager::class.java)
        return roots(context).dropLast(1).map { root ->
            Place(root, storage?.getStorageVolume(root.parentFile ?: root)?.getDescription(context), (root.takeIf { it.exists() } ?: root.parentFile ?: root).usableSpace)
        }
    }
}

/** What has to be known of a title to show and play it without the server. */
private val whole = listOf(
    ItemFields.OVERVIEW, ItemFields.GENRES, ItemFields.STUDIOS, ItemFields.PEOPLE, ItemFields.TAGLINES, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO,
    ItemFields.MEDIA_SOURCES, ItemFields.MEDIA_STREAMS, ItemFields.CHAPTERS, ItemFields.TRICKPLAY,
)

/** Puts titles in line to be kept on this device, in this order. Those that are here or on their way already stay as they are. */
suspend fun JellyfinClient.keep(ids: List<UUID>, version: String? = null, root: File? = null) {
    val wanted = ids.distinct().filter { id -> kept { record(id) } == null }
    val found = io {
        wanted.chunked(50).flatMap { part ->
            api.libraryApi.getItems(GetItemsRequest(userId = userId, ids = part, fields = whole, enableUserData = true)).content.items
        }
    }.associateBy { it.id }
    wanted.mapNotNull(found::get).forEach { dto ->
        val source = dto.mediaSources.orEmpty().let { all -> all.firstOrNull { it.id == version } ?: all.firstOrNull() }
        downloads.add(dto, userId, source?.id ?: dto.id.toString(), source?.size ?: 0, root)
    }
}

/** A series' episodes with their files, to tell how much space they take. */
suspend fun JellyfinClient.files(series: UUID): List<Item> = io {
    api.showApi.getEpisodes(GetEpisodesRequest(seriesId = series, userId = userId, fields = listOf(ItemFields.MEDIA_SOURCES), enableUserData = true))
        .content.items.map(::map).filter { it.isPlayable }
}

/** Films and series that are here to watch without the server, the newest first. */
suspend fun JellyfinClient.keptTitles(): List<Item> = kept { titles() }

/** What of them was begun and waits to go on. */
suspend fun JellyfinClient.keptBegun(): List<Item> = kept { begun() }

/** True when the server runs on this device: its files are here anyway. */
val JellyfinClient.isHere: Boolean get() = session?.let { Addresses.isLoopback(Addresses.host(it.serverUrl)) } == true

/** True when the way to the server stays within the home network, whatever the internet of this device costs. */
val JellyfinClient.isNear: Boolean
    get() {
        val host = Addresses.host(session?.serverUrl ?: return false)
        return Addresses.isLoopback(host) || networks.networkFor(host) != null || networks.ownAddresses().any { Addresses.sameSubnet(it, host, 24) }
    }

/** The kept file of a title, or null when it is not here or another version is wanted. */
internal suspend fun JellyfinClient.keptStream(id: UUID, picks: Picks): StreamInfo? {
    var r = kept { record(id) }?.takeIf { it.step == Step.READY && it.video.isFile } ?: return null
    if (picks.version != null && picks.version != r.source) return null
    val source = r.dto.mediaSources.orEmpty().let { all -> all.firstOrNull { it.id == r.source } ?: all.firstOrNull() } ?: return null
    // The viewer may have gone on with it on another device since.
    if (!away) withTimeoutOrNull(PATIENCE_MS) { runCatching { settle(r) } }
    r = kept { record(id) } ?: return null
    val item = kept { item(id) } ?: return null
    return describe(
        item, Downloads.address(r.video), PlayMethod.DIRECT_PLAY, source, picks,
        // Should this device not manage the file, the server can still convert it.
        SourceSupport(directPlay = true, directStream = false, transcodingUrl = ""),
        r.segments, trickplay(r.dto, r.source),
        source.mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }.map { s ->
            track(s).copy(deliveryUrl = r.subtitle(s.index, s.codec).takeIf { SubtitleFormats.isText(s.codec) && it.isFile }?.let(Downloads::address))
        },
    ).copy(local = true, habits = lastHabits)
}

/**
 * Tells the server what was watched here while it was away, and learns how far the kept titles were watched elsewhere.
 * Of two different positions the later one counts.
 */
suspend fun JellyfinClient.settle() {
    if (away) return
    kept { untold() }.forEach { note ->
        try {
            io { if (userData(note.id).playedAt() <= note.seen) say(note) }
        } catch (e: InvalidStatusException) {
            // The title may be gone from the server too. Any other refusal is tried again.
            if (e.status != 404) throw e
        }
        downloads.forget(note)
    }
    val all = kept { records() }
    all.filter { it.seen != null }.forEach { settle(it) }
    val rest = all.filter { it.seen == null }.map { it.id }
    val now = io {
        rest.chunked(50).flatMap { part -> api.libraryApi.getItems(GetItemsRequest(userId = userId, ids = part, enableUserData = true)).content.items }
    }
    now.forEach { dto -> dto.userData?.let { learn(dto.id, it) } }
}

private suspend fun JellyfinClient.settle(r: Record) = io {
    val there = userData(r.id)
    if (r.seen == null || there.playedAt() > r.seen) return@io learn(r.id, there)
    say(Note(r.id, r.user, r.positionMs, r.played, r.seen))
    downloads.told(r.id)
}

private suspend fun JellyfinClient.userData(id: UUID) = api.userDataApi.getItemUserData(itemId = id, userId = userId).content

private suspend fun JellyfinClient.say(note: Note) {
    val seen = LocalDateTime.ofInstant(Instant.ofEpochMilli(note.seen), ZoneId.systemDefault())
    api.userDataApi.updateItemUserData(
        itemId = note.id, userId = userId,
        data = UpdateUserItemDataDto(playbackPositionTicks = Segments.msToTicks(note.positionMs), played = note.played, lastPlayedDate = seen),
    )
}

private suspend fun JellyfinClient.learn(id: UUID, data: UserItemDataDto) {
    val r = kept { record(id) } ?: return
    val position = Segments.ticksToMs(data.playbackPositionTicks)
    if (r.positionMs != position || r.played != data.played || r.seen != null) downloads.watched(id, position, data.played, known = true)
}

private fun UserItemDataDto.playedAt(): Long = lastPlayedDate?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0

internal suspend fun JellyfinClient.dto(id: UUID): BaseItemDto = io { api.libraryApi.getItem(itemId = id, userId = userId).content }
