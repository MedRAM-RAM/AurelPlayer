package com.medram.aurelplayer.ui.screens

import android.os.Parcelable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Catalog
import com.medram.aurelplayer.core.Wish
import com.medram.aurelplayer.core.Wishes
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.rememberLanding
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.wallClock
import com.medram.aurelplayer.ui.theme.Aurel
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.parcelize.Parcelize

/** Which list is open: films or series, the best known or the newest, of one genre or of one year. */
@Parcelize
internal data class Shelved(val series: Boolean = false, val catalog: Catalog = Catalog.POPULAR, val genre: String? = null, val year: String? = null) : Parcelable {
    /** What the list is narrowed by; a list of a year has no genres. */
    val word: String? get() = if (catalog == Catalog.YEAR) year else genre
}

/** Films and series of the world, to ask Aurel Server for. */
@Composable
fun DiscoverScreen(actions: Actions, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var shelf by rememberSaveable { mutableStateOf(Shelved()) }
    // The loaded pages and the scroll position outlive the page, as in a library.
    val results = remember(shelf) { ScreenCache.obtain("discover:$shelf") { WishResults() } }
    DiscoverContent(shelf, { shelf = it }, results, actions, onBack) { from -> worded(ctx) { ctx.app.aurel.discover(shelf.series, shelf.catalog, shelf.word, from) } }
}

private enum class Choosing { GENRE, YEAR }

@Composable
internal fun DiscoverContent(shelf: Shelved, onShelf: (Shelved) -> Unit, results: WishResults, actions: Actions, onBack: () -> Unit, load: suspend (Int) -> Wishes) {
    var attempt by remember { mutableIntStateOf(0) }
    var choosing by remember { mutableStateOf<Choosing?>(null) }
    LaunchedEffect(results, attempt) {
        results.catchUp()
        results.collect(load)
    }
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.discover), onBack) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // The genre goes along where the other kind has it too. Only films have a list of what is new.
                fun turn(series: Boolean) = onShelf(shelf.copy(series = series, catalog = shelf.catalog.takeUnless { it == Catalog.NEW } ?: Catalog.POPULAR, genre = shelf.genre?.takeIf { it in genresOf(series) }))
                Chip(stringResource(R.string.wish_films), !shelf.series, role = Role.Tab) { turn(false) }
                Chip(stringResource(R.string.wish_series), shelf.series, role = Role.Tab) { turn(true) }
            }
        }
        Lists(shelf, onShelf) { choosing = it }
        WishGrid(results, onRetry = { attempt++ }) { wish ->
            results.opened = wish.imdb
            know(wish)
            actions.go(Route.Wish(wish.imdb, wish.series, wish.name))
        }
    }
    choosing?.let { what ->
        PlateDialog({ choosing = null }) {
            if (what == Choosing.GENRE) {
                val all = stringResource(R.string.wish_genre_all)
                Choices(R.string.narrow_genre, listOf(null) + genresOf(shelf.series), shelf.genre.takeIf { shelf.catalog != Catalog.YEAR }, { if (it == null) all else genreName(it) }) {
                    choosing = null
                    onShelf(shelf.copy(catalog = if (shelf.catalog == Catalog.RATED) Catalog.RATED else Catalog.POPULAR, genre = it))
                }
            } else {
                val now = remember { Instant.ofEpochMilli(wallClock()).atZone(ZoneId.systemDefault()).year }
                Choices<String?>(R.string.wish_year, (now downTo 1950).map { it.toString() }, shelf.year.takeIf { shelf.catalog == Catalog.YEAR }, { it.orEmpty() }) {
                    choosing = null
                    onShelf(shelf.copy(catalog = Catalog.YEAR, year = it))
                }
            }
        }
    }
}

/** The lists there are, and the two that ask for a word first. */
@Composable
private fun Lists(shelf: Shelved, onShelf: (Shelved) -> Unit, onChoose: (Choosing) -> Unit) {
    val lists = listOfNotNull(
        Catalog.POPULAR to R.string.catalog_popular, Catalog.RATED to R.string.catalog_rated, (Catalog.NEW to R.string.catalog_new).takeIf { !shelf.series },
    )
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(lists.size, key = { lists[it].first.name }) { i ->
            val (catalog, name) = lists[i]
            Chip(stringResource(name), shelf.catalog == catalog, role = Role.Tab) { onShelf(shelf.copy(catalog = catalog, genre = shelf.genre.takeIf { catalog != Catalog.NEW })) }
        }
        item(key = "genre") {
            val genre = shelf.genre.takeIf { shelf.catalog != Catalog.YEAR }
            Chip(genre?.let { genreName(it) } ?: stringResource(R.string.narrow_genre), genre != null, role = Role.Button, end = PlayerIcons.Chevron) { onChoose(Choosing.GENRE) }
        }
        item(key = "year") {
            val on = shelf.catalog == Catalog.YEAR
            Chip(shelf.year?.takeIf { on } ?: stringResource(R.string.wish_year), on, role = Role.Button, end = PlayerIcons.Chevron) { onChoose(Choosing.YEAR) }
        }
    }
}

/** One of many short words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: Int, all: List<T>, chosen: T, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    val at = if (chosen in all) chosen else all.first()
    Plate(stringResource(title)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            all.forEach { Chip(label(it), it == chosen, role = Role.RadioButton, initial = television() && it == at) { onPick(it) } }
        }
    }
}

/** The pages of one list, fetched one after the other as its end comes near. */
internal class WishResults {
    val items = mutableStateListOf<Wish>()
    val grid = LazyGridState()
    var error by mutableStateOf<String?>(null)

    /** No page is left. */
    var whole by mutableStateOf(false)

    /** The title that was opened last: its place is where the remote goes on, and it may have been asked for meanwhile. */
    var opened: String? = null
    private val seen = hashSetOf<String>()
    private var from = 0

    /** Takes over what the title's own page has learnt since. */
    fun catchUp() {
        val i = items.indexOfFirst { it.imdb == opened }
        if (i >= 0) known(items[i].imdb)?.let { items[i] = items[i].copy(standing = it.standing) }
    }

    suspend fun collect(fetch: suspend (Int) -> Wishes) {
        error = null
        try {
            while (!whole) {
                snapshotFlow { items.isEmpty() || (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= items.size - 18 }.first { it }
                val page = fetch(from)
                items.addAll(page.items.filter { seen.add(it.imdb) })
                whole = page.next == null || page.items.isEmpty()
                from = page.next ?: from
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message.orEmpty()
        }
    }
}

@Composable
private fun WishGrid(results: WishResults, onRetry: () -> Unit, onOpen: (Wish) -> Unit) {
    val items = results.items
    val landing = rememberLanding(items.isNotEmpty())
    val at = remember(results, items.isEmpty()) { items.find { it.imdb == results.opened }?.imdb ?: items.firstOrNull()?.imdb }
    LazyVerticalGrid(
        posterCells(), Modifier.fillMaxSize(), results.grid,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (television()) 14.dp else 8.dp, bottom = 24.dp + LocalFoot.current),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val error = results.error
        items(items, key = { it.imdb }, contentType = { "poster" }) { WishCard(it, { onOpen(it) }, if (it.imdb == at) Modifier.focusRequester(landing) else Modifier) }
        when {
            error != null -> item(key = "error", span = { GridItemSpan(maxLineSpan) }) { ErrorBox(error, onRetry) }
            results.whole -> if (items.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { EmptyBox(stringResource(R.string.search_none)) }
            else -> items(if (items.isEmpty()) 12 else 3, contentType = { "placeholder" }) { Skeleton(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
        }
    }
}
