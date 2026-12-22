package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.core.Query
import com.medram.aurelplayer.core.Shelf
import com.medram.aurelplayer.core.SortBy
import com.medram.aurelplayer.core.shelf
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.Chip
import java.util.UUID

/** A music library: its albums, artists, songs and playlists. */
@Composable
internal fun MusicScreen(library: UUID, name: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    MusicContent(
        name, remember(library) { Query(library) }, "music:$library", actions, onBack,
        shuffle = { client.shelf(Shelf.SONGS, it.copy(sort = SortBy.RANDOM), limit = 200).items },
    ) { shelf, query, start -> client.shelf(shelf, query, start) }
}

@Composable
internal fun MusicContent(
    name: String, base: Query, cacheKey: String?, actions: Actions, onBack: () -> Unit, shuffle: suspend (Query) -> List<Item>, loadPage: suspend (Shelf, Query, Int) -> Page,
) {
    var shelf by rememberSaveable { mutableStateOf(Shelf.ALBUMS) }
    LibraryBrowser(
        name, actions, onBack, base, cacheKey = "${cacheKey.orEmpty()}:$shelf", shuffle = shuffle, rows = shelf == Shelf.SONGS,
        count = when (shelf) {
            Shelf.ALBUMS -> R.plurals.music_albums_count
            Shelf.ARTISTS -> R.plurals.music_artists_count
            Shelf.SONGS -> R.plurals.music_songs_count
            Shelf.PLAYLISTS -> R.plurals.music_playlists_count
        },
        tabs = { filter, onFilter ->
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Shelf.entries, key = { it.name }) { Chip(stringResource(it.label), shelf == it, role = Role.Tab) { shelf = it } }
                item(key = "favorites") {
                    val on = filter == ItemFilter.FAVORITES
                    Chip(stringResource(R.string.filter_favorites), on) { onFilter(if (on) ItemFilter.ALL else ItemFilter.FAVORITES) }
                }
            }
        },
    ) { query, start -> loadPage(shelf, query, start) }
}

private val Shelf.label: Int
    get() = when (this) {
        Shelf.ALBUMS -> R.string.music_albums
        Shelf.ARTISTS -> R.string.music_artists
        Shelf.SONGS -> R.string.music_songs
        Shelf.PLAYLISTS -> R.string.music_playlists
    }
