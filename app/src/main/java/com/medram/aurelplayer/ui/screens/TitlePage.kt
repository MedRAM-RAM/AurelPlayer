package com.medram.aurelplayer.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Job
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.core.collectionsOf
import com.medram.aurelplayer.core.extras
import com.medram.aurelplayer.core.inside
import com.medram.aurelplayer.core.trailers
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.looks.Shelf
import com.medram.aurelplayer.ui.looks.Slot
import java.util.UUID

/** Everything a title page shows and does, whichever look draws it. */
internal class TitlePage(
    val item: Item,
    /** What the play button starts: the title itself, the next episode of a series, or a collection's first unwatched title. */
    val target: Item?,
    val favorite: TitleToggleState,
    val watched: TitleToggleState,
    val seasons: Loaded<List<Item>>?,
    val browsingSeason: Item?,
    val pickSeason: (UUID) -> Unit,
    val episodes: Loaded<List<Item>>?,
    /** What lies in a collection. */
    val inside: Loaded<List<Item>>?,
    /** The collections the title belongs to, each with all it holds. */
    val sets: List<Pair<Item, List<Item>>>,
    /** Trailers and extras the server keeps beside the title. */
    val extras: List<Item>,
    val similar: List<Item>,
    /** Cast and crew. Who plays nobody is named by the work they did. */
    val people: List<Person>,
    /** Whether the menu with everything else to do is open. */
    val menu: MutableState<Boolean>,
    /** Asks again for the title and all that depends on what was watched. */
    val reload: () -> Unit,
    /** IMDb's rating, which only Aurel Server knows; null without one. */
    val imdb: Float? = null,
) {
    // Browsing another season below an episode must not redirect menu actions to that season.
    val season: Item? get() = browsingSeason.takeIf { item.kind == ItemKind.SERIES }
    val seasonList: List<Item> get() = seasons.list()
    // All three layouts use the same list. A server may repeat an episode in the response.
    val episodeList = episodes.list().filterNot { it.id == item.id }.distinctBy { it.id }
    val insideList: List<Item> get() = inside.list()

    /** Playing goes on from where it stopped, so starting over is one more choice. */
    val resumable: Boolean get() = target?.let { it.positionMs > 0 && !it.played } == true

    /** Plays [target]; in a collection the titles after it follow. */
    fun play(actions: Actions) {
        val first = target ?: return
        val all = insideList.filter { it.isPlayable }
        if (all.size > 1) actions.playAll(all, first) else actions.play(first, false)
    }

    /** The page's lists as rows: what belongs to the title first, then titles like it, then the people. */
    @Composable
    fun rows(): List<Shelf> = buildList {
        if (episodeList.isNotEmpty()) {
            add(Shelf("episodes", browsingSeason?.name ?: stringResource(R.string.set_episodes), episodeList))
        }
        if (inside != null && (insideList.isNotEmpty() || inside.state !is Load.Ok)) add(Shelf("inside", stringResource(R.string.collection_titles), insideList))
        sets.forEach { (set, items) -> add(Shelf("set:${set.id}", set.name, items)) }
        if (extras.isNotEmpty()) add(Shelf("extras", stringResource(R.string.extras), extras))
        if (similar.isNotEmpty()) add(Shelf("similar", stringResource(R.string.similar), similar))
        if (people.isNotEmpty()) add(Shelf("cast", stringResource(R.string.cast), emptyList(), slots = people.map(Slot::Who)))
    }

    private fun Loaded<List<Item>>?.list(): List<Item> = (this?.state as? Load.Ok)?.value.orEmpty()
}

/** Where a title page gets what surrounds its title. Tests answer in place of the server. */
internal class Sources(
    client: JellyfinClient,
    val seasons: suspend (UUID) -> List<Item> = client::seasons,
    val episodes: suspend (UUID, UUID?) -> List<Item> = client::episodes,
    val next: suspend (UUID) -> Item? = client::nextIn,
    val similar: suspend (UUID) -> List<Item> = client::similar,
    val inside: suspend (UUID) -> List<Item> = client::inside,
    val sets: suspend (UUID) -> List<Pair<Item, List<Item>>> = { id ->
        client.collectionsOf(id).take(3).map { it to client.inside(it.id) }.filter { (_, items) -> items.size > 1 }
    },
    val extras: suspend (Item) -> List<Item> = { item ->
        (if (item.localTrailers > 0) client.trailers(item.id) else emptyList()) + if (item.extras > 0) client.extras(item.id) else emptyList()
    },
)

private const val HOUR = 3_600_000L

/**
 * Loads what surrounds [item] and keeps its choices. The season that opens first is [open], or the one with the next
 * episode to watch. An episode page starts on its own season and keeps the same play target when browsing.
 */
@Composable
internal fun rememberTitlePage(
    item: Item, reload: () -> Unit, from: Sources, open: UUID? = null,
): TitlePage {
    val client = LocalContext.current.app.client
    // Kept here, above the lazy list, so an update in flight survives its header scrolling away.
    val favorite = rememberTitleToggle(item.id, item.favorite) { client.setFavorite(item.id, it) }
    val watched = rememberTitleToggle(item.id, item.played) {
        client.setPlayed(item.id, it)
        reload()
    }
    val menu = remember(item.id) { mutableStateOf(false) }
    val series = item.kind == ItemKind.SERIES
    val siblings = item.kind == ItemKind.EPISODE && item.seriesId != null
    val seriesId = if (series) item.id else item.seriesId.takeIf { siblings }
    val seasons = seriesId?.let { id -> rememberLoad(id, cacheKey = "seasons:$id") { from.seasons(id) } }
    val next = if (series) rememberLoad<Item?>(item.id, item.played, cacheKey = "next:${item.id}", freshMs = 0) { runCatching { from.next(item.id) }.getOrNull() } else null
    val up = (next?.state as? Load.Ok)?.value
    val list = (seasons?.state as? Load.Ok)?.value.orEmpty()
    var picked by rememberSaveable(item.id) { mutableStateOf(open) }
    val preferred = if (siblings) item.seasonId else up?.seasonId
    val season = list.find { it.id == picked }
        ?: list.find { it.id == preferred }
        ?: list.find { siblings && item.parentIndex != null && it.index == item.parentIndex }
        ?: list.firstOrNull()
    // A server may have episodes without season folders. Null requests all episodes.
    val episodes = if (seriesId != null && seasons?.state is Load.Ok && next?.state !is Load.Loading) {
        key(seriesId, season?.id, item.played) {
            rememberLoad(cacheKey = "episodes:$seriesId:${season?.id}", freshMs = 0) { from.episodes(seriesId, season?.id) }
        }
    } else null
    val inside = if (item.kind == ItemKind.COLLECTION) rememberLoad(item.id, item.played, cacheKey = "inside:${item.id}", freshMs = 0) { from.inside(item.id) } else null
    val titles = ((episodes ?: inside)?.state as? Load.Ok)?.value.orEmpty().filter { it.isPlayable }
    val target = when {
        siblings -> item.takeIf { it.isPlayable }
        item.isPlayable -> item
        series && picked == null && up != null -> titles.find { it.id == up.id } ?: up
        else -> titles.firstOrNull { !it.played } ?: titles.firstOrNull()
    }
    val whole = item.kind == ItemKind.MOVIE || series
    val sets = if (whole) rememberLoad(item.id, cacheKey = "sets:${item.id}", freshMs = HOUR) { from.sets(item.id) } else null
    val extras = if (item.extras + item.localTrailers > 0) rememberLoad(item.id, cacheKey = "extras:${item.id}", freshMs = HOUR) { from.extras(item) } else null
    val similar = if (whole || item.kind == ItemKind.VIDEO) rememberLoad(item.id, cacheKey = "similar:${item.id}", freshMs = HOUR) { from.similar(item.id) } else null
    val imdb = imdbRating(item)
    return TitlePage(
        item, target, favorite, watched, seasons, season, { picked = it }, episodes, inside,
        sets = (sets?.state as? Load.Ok)?.value.orEmpty(),
        extras = (extras?.state as? Load.Ok)?.value.orEmpty(),
        similar = (similar?.state as? Load.Ok)?.value.orEmpty(),
        people = credited(item.people), menu = menu,
        reload = {
            reload()
            listOf(seasons, next, episodes, inside).forEach { it?.reload?.invoke() }
        },
        imdb = imdb,
    )
}

/** Aurel Server tells who may ask for titles all about one, IMDb's rating with it. */
@Composable
private fun imdbRating(item: Item): Float? {
    val id = item.imdb?.takeIf { item.kind == ItemKind.MOVIE || item.kind == ItemKind.SERIES } ?: return null
    if (LocalSample.current || (rememberHost() as? Host.Aurel)?.asks != true) return null
    val aurel = LocalContext.current.app.aurel
    val all = rememberLoad(id, cacheKey = "wish:$id", freshMs = HOUR) { aurel.title(id, item.kind == ItemKind.SERIES) }
    return (all.state as? Load.Ok)?.value?.wish?.rating
}

@Composable
private fun credited(people: List<Person>): List<Person> {
    val jobs = Job.entries.associateWith { stringResource(it.label) }
    return remember(people, jobs) { people.map { if (it.role == null && it.job != null) it.copy(role = jobs[it.job]) else it } }
}

private val Job.label: Int
    get() = when (this) {
        Job.DIRECTOR -> R.string.job_director
        Job.WRITER -> R.string.job_writer
        Job.PRODUCER -> R.string.job_producer
        Job.COMPOSER -> R.string.job_composer
    }
