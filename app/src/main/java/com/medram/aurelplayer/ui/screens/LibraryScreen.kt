package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Choices
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.core.Query
import com.medram.aurelplayer.core.SortBy
import com.medram.aurelplayer.core.choices
import com.medram.aurelplayer.core.page
import com.medram.aurelplayer.core.shuffled
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.LibraryCard
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.rememberLanding
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.TitleMenu
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val DAY = 86_400_000L

@Composable
fun LibraryScreen(id: String, name: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    key(id) {
        val parent = remember { UUID.fromString(id) }
        val libraries = rememberLoad(cacheKey = "libraries", freshMs = DAY) { client.libraries() }
        val type = (libraries.state as? Load.Ok)?.value?.find { it.id == parent }?.type
        // Collections and playlists have no genres or years of their own to look for.
        val titles = type != "boxsets" && type != "playlists"
        when {
            libraries.state is Load.Loading -> PageHeading(name, onBack)
            type == "music" -> MusicScreen(parent, name, actions, onBack)
            else -> LibraryBrowser(
                name, actions, onBack, remember { Query(parent) }, cacheKey = "library:$id", series = type != "movies",
                choices = if (titles) suspend { client.choices(parent) } else null, shuffle = if (titles) { { client.shuffled(it) } } else null,
            ) { query, start -> client.page(query, start) }
        }
    }
}

/** Everything of one genre or one studio, from every library. */
@Composable
fun ListingScreen(name: String, studio: Boolean, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val base = remember(name, studio) { if (studio) Query(studio = name) else Query(genre = name) }
    LibraryBrowser(
        name, actions, onBack, base, cacheKey = "listing:$studio:$name",
        // Within one genre the others would only widen the list again.
        choices = { client.choices(null).let { if (studio) it else it.copy(genres = emptyList()) } }, shuffle = { client.shuffled(it) },
    ) { query, start -> client.page(query, start) }
}

/**
 * The titles of [base] in the order and with the filters chosen here. [choices] are what they can be narrowed by, and
 * [shuffle] draws some of them to play; without these the page does not offer it.
 */
@Composable
internal fun LibraryBrowser(
    name: String,
    actions: Actions,
    onBack: () -> Unit,
    base: Query = Query(),
    cacheKey: String? = null,
    series: Boolean = true,
    choices: (suspend () -> Choices)? = null,
    shuffle: (suspend (Query) -> List<Item>)? = null,
    /** Shows a list and never posters. */
    rows: Boolean = false,
    count: Int = R.plurals.library_count,
    /** Stands in the place of the usual filters and gets the one chosen. */
    tabs: (@Composable (ItemFilter, (ItemFilter) -> Unit) -> Unit)? = null,
    loadPage: suspend (Query, Int) -> Page,
) {
    var sort by rememberSaveable { mutableStateOf(base.sort) }
    var ascending by rememberSaveable { mutableStateOf(base.ascending) }
    var filter by rememberSaveable { mutableStateOf(base.filter) }
    var narrow by rememberSaveable { mutableStateOf(base.narrow) }
    var list by rememberSaveable { mutableStateOf(false) }
    var narrowing by rememberSaveable { mutableStateOf(false) }
    val query = remember(base, sort, ascending, filter, narrow) { base.copy(sort = sort, ascending = ascending, filter = filter, narrow = narrow) }
    // The loaded pages and the scroll position outlive the screen: back from a title shows the library as it was.
    val results = remember(query, cacheKey) { cacheKey?.let { ScreenCache.obtain("$it:$query") { LibraryResults() } } ?: LibraryResults() }
    var attempt by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(results, attempt) {
        results.catchUp()
        results.collectPages { start -> loadPage(query, start) }
    }

    Column(Modifier.fillMaxSize().background(Aurel.bg).windowInsetsPadding(WindowInsets.statusBars)) {
        LibraryToolbar(
            name, results.total, query, list, count,
            onBack = onBack, onLayout = if (rows) null else { { list = !list } },
            onNarrow = if (choices != null) { { narrowing = true } } else null,
            onShuffle = shuffle?.let { draw ->
                {
                    scope.launch {
                        val drawn = try { draw(query) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                        drawn.firstOrNull()?.let { actions.playAll(drawn, it) }
                    }
                }
            },
            onSort = {
                // Names and running times begin at the small end, everything else with the newest or the best.
                ascending = if (sort == it) !ascending else it == SortBy.NAME || it == SortBy.RUNTIME
                sort = it
            },
        )
        if (tabs != null) tabs(filter) { filter = it } else LibraryFilters(filter) { filter = it }
        LibraryGrid(results, list || rows, actions, stringResource(if (narrow.count > 0 || filter != ItemFilter.ALL) R.string.narrow_none else R.string.empty), onRetry = { attempt++ })
    }
    if (narrowing && choices != null) NarrowSheet(rememberLoad(cacheKey = cacheKey?.let { "choices:$it" }, freshMs = DAY) { choices() }, narrow, series) {
        narrow = it
        narrowing = false
    }
}

/** One sequential loader per query. Scrolling away from the end never cancels a page in flight. */
internal class LibraryResults {
    val items = mutableStateListOf<Item>()
    val grid = LazyGridState()
    var total by mutableIntStateOf(-1)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** The title that was opened last: its place is where the remote goes on, and it may have been watched meanwhile. */
    var opened: UUID? = null
    private val seen = hashSetOf<UUID>()
    private var offset = 0

    /** Takes over what the title's own page has learnt since. */
    fun catchUp() {
        val i = items.indexOfFirst { it.id == opened }
        (ScreenCache.get("item:$opened")?.value as? Item)?.let { if (i >= 0) items[i] = it }
    }

    suspend fun collectPages(fetch: suspend (Int) -> Page) {
        error = null
        try {
            while (total < 0 || offset < total) {
                snapshotFlow {
                    items.isEmpty() || (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= items.size - 18
                }.first { it }
                loading = true
                val page = fetch(offset)
                // Random order can repeat titles. Advance by the server's count, not the unique count.
                offset += page.items.size
                items.addAll(page.items.filter { seen.add(it.id) })
                total = if (page.items.isEmpty()) items.size else page.total
                loading = false
            }
        } catch (e: CancellationException) {
            loading = false
            throw e
        } catch (e: Exception) {
            loading = false
            error = e.message.orEmpty()
        }
    }
}

@Composable
private fun LibraryToolbar(
    name: String, total: Int, query: Query, list: Boolean, count: Int,
    onBack: () -> Unit, onLayout: (() -> Unit)?, onNarrow: (() -> Unit)?, onShuffle: (() -> Unit)?, onSort: (SortBy) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val sort = query.sort
    val ascending = query.ascending
    val order = stringResource(if (ascending) R.string.sort_ascending else R.string.sort_descending)
    val sortName = stringResource(sortLabel(sort))
    Row(
        Modifier.fillMaxWidth().padding(start = if (television()) 12.dp else 4.dp, end = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // As in PageHeading: the remote has its own Back key.
        if (!television()) IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(PlayerIcons.Back, stringResource(R.string.back), tint = Aurel.text)
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val all = if (total >= 0) pluralStringResource(count, total, total) else null
            val arrow = when {
                sort == SortBy.RANDOM -> ""
                ascending -> " ↑"
                else -> " ↓"
            }
            Text(
                listOfNotNull(all, sortName + arrow).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onNarrow != null) {
            val chosen = query.narrow.count
            Box {
                IconButton(onClick = onNarrow, modifier = Modifier.size(48.dp).tvFocus()) {
                    Icon(LibraryIcons.Filter, if (chosen == 0) stringResource(R.string.narrow) else stringResource(R.string.narrow_count, chosen), tint = Aurel.text, modifier = Modifier.size(22.dp))
                }
                if (chosen > 0) Text(
                    chosen.toString(), Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 5.dp).clearAndSetSemantics { },
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Aurel.text,
                )
            }
        }
        if (onLayout != null) IconButton(onClick = onLayout, modifier = Modifier.size(48.dp).tvFocus()) {
            Crossfade(list, animationSpec = tween(160), label = "library layout") { inList ->
                Icon(
                    if (inList) LibraryIcons.Grid else LibraryIcons.List,
                    stringResource(if (inList) R.string.library_grid else R.string.library_list),
                    tint = Aurel.text, modifier = Modifier.size(22.dp),
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp).tvFocus()) {
                Icon(PlayerIcons.Options, stringResource(R.string.sort), tint = Aurel.text, modifier = Modifier.size(22.dp))
            }
            DropdownMenu(
                expanded = menu, onDismissRequest = { menu = false },
                shape = MaterialTheme.shapes.medium, containerColor = Aurel.card,
            ) {
                SortBy.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(sortLabel(option)), color = if (sort == option) Aurel.text else Aurel.muted) },
                        leadingIcon = { if (sort == option) Icon(PlayerIcons.Check, null, tint = Aurel.text) },
                        trailingIcon = {
                            if (sort == option && sort != SortBy.RANDOM) {
                                Icon(LibraryIcons.Arrow, order, Modifier.graphicsLayer { rotationZ = if (ascending) 0f else 180f })
                            }
                        },
                        onClick = { menu = false; onSort(option) },
                    )
                }
                if (onShuffle != null) {
                    HorizontalDivider(color = Aurel.line)
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.shuffle), color = Aurel.text) },
                        leadingIcon = { Icon(LibraryIcons.Shuffle, null, tint = Aurel.text, modifier = Modifier.size(20.dp)) },
                        onClick = { menu = false; onShuffle() },
                    )
                }
            }
        }
    }
}

/** Filters as quiet text tabs. */
@Composable
private fun LibraryFilters(selected: ItemFilter, onSelect: (ItemFilter) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(ItemFilter.entries, key = { it.name }) { Chip(stringResource(filterLabel(it)), selected == it, role = Role.Tab) { onSelect(it) } }
    }
}

/** The titles as posters or as a list. [head] stands above them and scrolls away with them. */
@Composable
internal fun LibraryGrid(results: LibraryResults, list: Boolean, actions: Actions, emptyText: String, onRetry: () -> Unit, modifier: Modifier = Modifier, head: (@Composable () -> Unit)? = null) {
    val items = results.items
    val tv = television()
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    val minWidth = 104.dp * fontScale
    val itemFade = remember { tween<Float>(180) }
    val itemMove = remember { spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow) }
    val landing = rememberLanding(items.isNotEmpty())
    val heard = heardSong()
    var held by remember { mutableStateOf<Item?>(null) }
    held?.let { TitleMenu(it, actions, onChanged = {}) { held = null } }
    val at = remember(results, items.isEmpty()) { items.find { it.id == results.opened }?.id ?: items.firstOrNull()?.id }
    LazyVerticalGrid(
        columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(if (tv) 138.dp else minWidth),
        state = results.grid,
        // Room for the remote's ring around the first row.
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (tv) 14.dp else 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(if (list) 14.dp else 16.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        if (head != null) item(span = { GridItemSpan(maxLineSpan) }, contentType = "head") { head() }
        when {
            results.total == 0 -> item(span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                EmptyBox(emptyText)
            }
            items.isEmpty() && results.error == null -> items(if (list) 6 else 15, contentType = { "placeholder" }) {
                if (list) Skeleton(Modifier.fillMaxWidth().height(126.dp)) else PosterSkeleton()
            }
            else -> items(items, key = { it.id }, contentType = { if (list) "row" else "poster" }) { item ->
                if (item.kind == ItemKind.SONG && list) SongRow(
                    item, listOfNotNull(item.track?.artist, item.track?.album).joinToString(DOT), item.id == heard, { results.opened = item.id; actions.playAll(items.toList(), item) }, { held = item },
                    Modifier.offset(x = (-8).dp), if (item.id == at) Modifier.focusRequester(landing) else Modifier,
                ) else LibraryCard(
                    item, { results.opened = item.id; actions.open(item) },
                    Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemMove, fadeOutSpec = null).then(if (item.id == at) Modifier.focusRequester(landing) else Modifier), list,
                )
            }
        }
        if (results.error != null) {
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "error") { ErrorBox(results.error, onRetry) }
        } else if (results.loading && items.isNotEmpty() && !list) {
            items(6, contentType = { "placeholder" }) { PosterSkeleton() }
        }
    }
}

@Composable
private fun PosterSkeleton() {
    Column {
        Skeleton(Modifier.fillMaxWidth().aspectRatio(2f / 3f))
        Skeleton(Modifier.padding(top = 8.dp).fillMaxWidth(0.7f).height(12.dp))
    }
}

fun sortLabel(s: SortBy) = when (s) {
    SortBy.NAME -> R.string.sort_name
    SortBy.ADDED -> R.string.sort_added
    SortBy.RELEASED -> R.string.sort_released
    SortBy.RATING -> R.string.sort_rating
    SortBy.RUNTIME -> R.string.sort_runtime
    SortBy.PLAYED -> R.string.sort_played
    SortBy.RANDOM -> R.string.sort_random
}

fun filterLabel(f: ItemFilter) = when (f) {
    ItemFilter.ALL -> R.string.filter_all
    ItemFilter.UNPLAYED -> R.string.filter_unplayed
    ItemFilter.PLAYED -> R.string.filter_played
    ItemFilter.FAVORITES -> R.string.filter_favorites
}
