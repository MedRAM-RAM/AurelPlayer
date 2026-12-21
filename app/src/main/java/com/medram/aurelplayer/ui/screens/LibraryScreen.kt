package com.medram.aurelplayer.ui.screens

import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.player.television
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.core.SortBy
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.LibraryCard
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

@Composable
fun LibraryScreen(id: String, name: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    key(id) {
        val parent = remember { UUID.fromString(id) }
        LibraryBrowser(name, onBack, actions.open, cacheKey = "library:$id") { sort, ascending, filter, start ->
            client.items(parent, sort, ascending, filter, start = start)
        }
    }
}

@Composable
internal fun LibraryBrowser(
    name: String,
    onBack: () -> Unit,
    onOpen: (Item) -> Unit,
    cacheKey: String? = null,
    loadPage: suspend (SortBy, Boolean, ItemFilter, Int) -> Page,
) {
    var sort by rememberSaveable { mutableStateOf(SortBy.NAME) }
    var ascending by rememberSaveable { mutableStateOf(true) }
    var filter by rememberSaveable { mutableStateOf(ItemFilter.ALL) }
    var list by rememberSaveable { mutableStateOf(false) }
    // The loaded pages and the scroll position outlive the screen: back from a title shows the library as it was.
    val results = remember(sort, ascending, filter) {
        cacheKey?.let { ScreenCache.obtain("$it:$sort:$ascending:$filter") { LibraryResults() } } ?: LibraryResults()
    }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(results, attempt) {
        results.collectPages { start -> loadPage(sort, ascending, filter, start) }
    }

    Column(Modifier.fillMaxSize().background(Aurel.bg).windowInsetsPadding(WindowInsets.statusBars)) {
        LibraryToolbar(
            name, results.total, sort, ascending, list,
            onBack = onBack, onLayout = { list = !list },
            onSort = {
                ascending = if (sort == it) !ascending else it == SortBy.NAME
                sort = it
            },
        )
        LibraryFilters(filter) { filter = it }
        LibraryGrid(results, list, onOpen, onRetry = { attempt++ })
    }
}

/** One sequential loader per query. Scrolling away from the end never cancels a page in flight. */
internal class LibraryResults {
    val items = mutableStateListOf<Item>()
    val grid = LazyGridState()
    var total by mutableIntStateOf(-1)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private val seen = hashSetOf<UUID>()
    private var offset = 0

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
    name: String, total: Int, sort: SortBy, ascending: Boolean, list: Boolean,
    onBack: () -> Unit, onLayout: () -> Unit, onSort: (SortBy) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val order = stringResource(if (ascending) R.string.sort_ascending else R.string.sort_descending)
    val sortName = stringResource(sortLabel(sort))
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp).tvFocus()) {
            Icon(PlayerIcons.Back, stringResource(R.string.back), tint = Aurel.text)
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val count = if (total >= 0) pluralStringResource(R.plurals.library_count, total, total) else null
            val arrow = when {
                sort == SortBy.RANDOM -> ""
                ascending -> " ↑"
                else -> " ↓"
            }
            Text(
                listOfNotNull(count, sortName + arrow).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onLayout, modifier = Modifier.size(48.dp).tvFocus()) {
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
            }
        }
    }
}

/** Filters as quiet text tabs; the chosen one is a solid white chip. */
@Composable
private fun LibraryFilters(selected: ItemFilter, onSelect: (ItemFilter) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(ItemFilter.entries, key = { it.name }) { option ->
            val active = selected == option
            val fill by animateColorAsState(if (active) Color.White else Color.Transparent, label = "filter fill")
            val ink by animateColorAsState(if (active) Color.Black else Aurel.muted, label = "filter text")
            Box(
                Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp)).background(fill)
                    .tvFocus().selectable(active, role = Role.Tab) { onSelect(option) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(filterLabel(option)), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun LibraryGrid(results: LibraryResults, list: Boolean, onOpen: (Item) -> Unit, onRetry: () -> Unit) {
    val items = results.items
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    val minWidth = 104.dp * fontScale
    val itemFade = remember { tween<Float>(180) }
    val itemMove = remember { spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow) }
    LazyVerticalGrid(
        columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(if (television()) 138.dp else minWidth),
        state = results.grid,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(if (list) 14.dp else 16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        when {
            results.total == 0 -> item(span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                EmptyBox(stringResource(R.string.empty))
            }
            items.isEmpty() && results.error == null -> items(if (list) 6 else 15, contentType = { "placeholder" }) {
                if (list) Skeleton(Modifier.fillMaxWidth().height(126.dp)) else PosterSkeleton()
            }
            else -> items(items, key = { it.id }, contentType = { if (list) "row" else "poster" }) { item ->
                LibraryCard(item, { onOpen(item) }, Modifier.animateItem(fadeInSpec = itemFade, placementSpec = itemMove, fadeOutSpec = null), list)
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
    SortBy.RANDOM -> R.string.sort_random
}

fun filterLabel(f: ItemFilter) = when (f) {
    ItemFilter.ALL -> R.string.filter_all
    ItemFilter.UNPLAYED -> R.string.filter_unplayed
    ItemFilter.PLAYED -> R.string.filter_played
    ItemFilter.FAVORITES -> R.string.filter_favorites
}
