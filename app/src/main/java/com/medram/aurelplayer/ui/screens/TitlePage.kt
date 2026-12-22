package com.medram.aurelplayer.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.ui.looks.Shelf
import com.medram.aurelplayer.ui.looks.Slot
import java.util.UUID

/** Everything a title page shows and does, whichever look draws it. */
internal class TitlePage(
    val item: Item,
    /** What the play button starts: the title itself, or the next episode of a series. */
    val target: Item?,
    val favorite: TitleToggleState,
    val watched: TitleToggleState,
    val seasons: Loaded<List<Item>>?,
    val season: Item?,
    val pickSeason: (UUID) -> Unit,
    val episodes: Loaded<List<Item>>?,
    val similar: List<Item>,
    val reload: () -> Unit,
) {
    val seasonList: List<Item> get() = (seasons?.state as? Load.Ok)?.value.orEmpty()
    val episodeList: List<Item> get() = (episodes?.state as? Load.Ok)?.value.orEmpty()

    /** The page's lists as rows: the open season's episodes, then titles like it, then the cast. */
    @Composable
    fun rows(): List<Shelf> = buildList {
        if (item.kind == ItemKind.SERIES) {
            val name = season?.name ?: stringResource(R.string.set_episodes)
            if (episodeList.isNotEmpty() || episodes?.state !is Load.Ok) add(Shelf("episodes", name, episodeList))
        }
        if (similar.isNotEmpty()) add(Shelf("similar", stringResource(R.string.similar), similar))
        if (item.people.isNotEmpty()) add(Shelf("cast", stringResource(R.string.cast), emptyList(), slots = item.people.map(Slot::Who)))
    }
}

/**
 * Loads what surrounds [item] and keeps its choices. The season that opens first is the one with the next episode to
 * watch; without an answer from the server it is the first, and its first unwatched episode is next.
 */
@Composable
internal fun rememberTitlePage(
    item: Item, reload: () -> Unit,
    seasonsFor: suspend (UUID) -> List<Item>, episodesFor: suspend (UUID, UUID?) -> List<Item>, similarFor: suspend (UUID) -> List<Item>, nextFor: suspend (UUID) -> Item?,
): TitlePage {
    val client = LocalContext.current.app.client
    // Kept here, above the lazy list, so an update in flight survives its header scrolling away.
    val favorite = rememberTitleToggle(item.id, item.favorite) { client.setFavorite(item.id, it) }
    val watched = rememberTitleToggle(item.id, item.played) {
        client.setPlayed(item.id, it)
        reload()
    }
    val series = item.kind == ItemKind.SERIES
    val seasons = if (series) rememberLoad(item.id, cacheKey = "seasons:${item.id}") { seasonsFor(item.id) } else null
    val next = if (series) rememberLoad<Item?>(item.id, item.played, cacheKey = "next:${item.id}", freshMs = 0) { runCatching { nextFor(item.id) }.getOrNull() } else null
    val up = (next?.state as? Load.Ok)?.value
    val list = (seasons?.state as? Load.Ok)?.value.orEmpty()
    var picked by rememberSaveable(item.id) { mutableStateOf<UUID?>(null) }
    val season = list.find { it.id == picked } ?: list.find { it.id == up?.seasonId } ?: list.firstOrNull()
    // A server may have episodes without season folders. Null requests all episodes.
    val episodes = if (seasons?.state is Load.Ok && next?.state !is Load.Loading) {
        key(item.id, season?.id, item.played) {
            rememberLoad(cacheKey = "episodes:${item.id}:${season?.id}", freshMs = 0) { episodesFor(item.id, season?.id) }
        }
    } else null
    val titles = (episodes?.state as? Load.Ok)?.value.orEmpty()
    val target = when {
        item.isPlayable -> item
        series && picked == null && up != null -> titles.find { it.id == up.id } ?: up
        series -> titles.firstOrNull { !it.played } ?: titles.firstOrNull()
        else -> null
    }
    val similar = if (item.kind != ItemKind.EPISODE) rememberLoad(item.id, cacheKey = "similar:${item.id}", freshMs = 600_000) { similarFor(item.id) } else null
    return TitlePage(item, target, favorite, watched, seasons, season, { picked = it }, episodes, (similar?.state as? Load.Ok)?.value.orEmpty(), reload)
}
