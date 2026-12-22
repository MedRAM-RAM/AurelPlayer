package com.medram.aurelplayer.core

import java.util.UUID
import org.jellyfin.sdk.api.client.extensions.collectionApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.playlistApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CreatePlaylistDto
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.MetadataRefreshMode
import org.jellyfin.sdk.model.api.UpdatePlaylistDto
import org.jellyfin.sdk.model.api.request.GetPlaylistItemsRequest
import org.jellyfin.sdk.model.api.request.RefreshItemRequest

/** The user's playlists. */
suspend fun JellyfinClient.playlists(): List<Item> = items(null, limit = 200, kinds = listOf(BaseItemKind.PLAYLIST)).items

/** What is in a playlist, in its order. Each title carries its place as [Item.entryId]. */
suspend fun JellyfinClient.playlist(id: UUID): List<Item> = io {
    api.playlistApi.getPlaylistItems(GetPlaylistItemsRequest(playlistId = id, userId = userId, fields = fields, enableUserData = true)).content.items.map(::map)
}

/** Makes a private playlist that starts with [ids]. */
suspend fun JellyfinClient.createPlaylist(name: String, ids: List<UUID>, music: Boolean = false): String = io {
    api.playlistApi.createPlaylist(CreatePlaylistDto(name = name, ids = ids, userId = userId, mediaType = if (music) MediaType.AUDIO else MediaType.VIDEO, users = emptyList(), isPublic = false)).content.id
}

suspend fun JellyfinClient.addToPlaylist(playlist: UUID, ids: List<UUID>) = io {
    api.playlistApi.addItemToPlaylist(playlistId = playlist, ids = ids, userId = userId)
    Unit
}

suspend fun JellyfinClient.removeFromPlaylist(playlist: UUID, entries: List<String>) = io {
    api.playlistApi.removeItemFromPlaylist(playlistId = playlist.toString(), entryIds = entries)
    Unit
}

suspend fun JellyfinClient.moveInPlaylist(playlist: UUID, entry: String, to: Int) = io {
    api.playlistApi.moveItem(playlistId = playlist.toString(), itemId = entry, newIndex = to)
    Unit
}

suspend fun JellyfinClient.renamePlaylist(playlist: UUID, name: String) = io {
    api.playlistApi.updatePlaylist(playlistId = playlist, data = UpdatePlaylistDto(name = name))
    Unit
}

/** The server's collections. */
suspend fun JellyfinClient.collections(): List<Item> = items(null, limit = 200, kinds = listOf(BaseItemKind.BOX_SET)).items

suspend fun JellyfinClient.createCollection(name: String, ids: List<UUID>): UUID = io {
    api.collectionApi.createCollection(name = name, ids = ids.map(UUID::toString)).content.id
}

suspend fun JellyfinClient.addToCollection(collection: UUID, ids: List<UUID>) = io {
    api.collectionApi.addToCollection(collectionId = collection, ids = ids)
    Unit
}

suspend fun JellyfinClient.removeFromCollection(collection: UUID, ids: List<UUID>) = io {
    api.collectionApi.removeFromCollection(collectionId = collection, ids = ids)
    Unit
}

/** Deletes a title and its files from the server for good. */
suspend fun JellyfinClient.delete(id: UUID) = io {
    api.libraryApi.deleteItem(itemId = id)
    Unit
}

/** Has the server look for the title's missing details and pictures again. */
suspend fun JellyfinClient.refresh(id: UUID) = io {
    api.libraryApi.refreshItem(
        RefreshItemRequest(itemId = id, metadataRefreshMode = MetadataRefreshMode.FULL_REFRESH, imageRefreshMode = MetadataRefreshMode.FULL_REFRESH, replaceAllMetadata = false, replaceAllImages = false),
    )
    Unit
}
