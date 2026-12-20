package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import com.medram.aurelplayer.ui.components.PosterBackdrop
import com.medram.aurelplayer.ui.components.PosterLight
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.glass
import com.medram.aurelplayer.ui.components.libraryLight
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

@Composable
fun LibraryScreen(id: String, name: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    key(id) {
        val parent = remember { UUID.fromString(id) }
        LibraryBrowser(name, onBack, actions.open) { sort, ascending, filter, start ->
            client.items(parent, sort, ascending, filter, start = start)
        }
    }
}

@Composable
internal fun LibraryBrowser(
    name: String,
    onBack: () -> Unit,
    onOpen: (Item) -> Unit,
    loadPage: suspend (SortBy, Boolean, ItemFilter, Int) -> Page,
) {
    var sort by rememberSaveable { mutableStateOf(SortBy.NAME) }
    var ascending by rememberSaveable { mutableStateOf(true) }
    var filter by rememberSaveable { mutableStateOf(ItemFilter.ALL) }
    var list by rememberSaveable { mutableStateOf(false) }
    val results = remember(sort, ascending, filter) { LibraryResults() }
    val grid = key(sort, ascending, filter) { rememberLazyGridState() }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(results, attempt) {
        results.collectPages(grid) { start -> loadPage(sort, ascending, filter, start) }
    }

    val light by animateFloatAsState(
        filter.ordinal.toFloat() / ItemFilter.entries.lastIndex, tween(580), label = "filter light",
    )
    val backdrop = remember(results) { PosterLight() }
    Box(Modifier.fillMaxSize().libraryLight { light }) {
        PosterBackdrop(backdrop, Modifier.matchParentSize())
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            LibraryToolbar(
                name, results.total, sort, ascending, list,
                onBack = onBack, onLayout = { list = !list },
                onSort = {
                    ascending = if (sort == it) !ascending else it == SortBy.NAME
                    sort = it
                },
            )
            LibraryFilters(filter) { filter = it }
            LibraryGrid(grid, results, list, backdrop, onOpen, onRetry = { attempt++ })
        }
    }
}

/** One sequential loader per query. Scrolling away from the end never cancels a page in flight. */
private class LibraryResults {
    val items = mutableStateListOf<Item>()
    var total by mutableIntStateOf(-1)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private val seen = hashSetOf<UUID>()
    private var offset = 0

    suspend fun collectPages(grid: LazyGridState, fetch: suspend (Int) -> Page) {
        error = null
        try {
            while (total < 0 || offset < total) {
                snapshotFlow {
                    items.isEmpty() || (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= items.size - 12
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
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp).glass(CircleShape)) {
            Icon(PlayerIcons.Back, stringResource(R.string.back), tint = Aurel.text)
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.headlineSmall, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val count = if (total >= 0) pluralStringResource(R.plurals.library_count, total, total) else null
            val arrow = when {
                sort == SortBy.RANDOM -> ""
                ascending -> " ↑"
                else -> " ↓"
            }
            Text(
                listOfNotNull(count, sortName + arrow).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1D4F4), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Row(Modifier.glass(CircleShape), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onLayout, modifier = Modifier.size(48.dp)) {
                Crossfade(list, animationSpec = tween(160), label = "library layout") { inList ->
                    Icon(
                        if (inList) LibraryIcons.Grid else LibraryIcons.List,
                        stringResource(if (inList) R.string.library_grid else R.string.library_list),
                        tint = Aurel.text, modifier = Modifier.size(22.dp),
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                    Icon(PlayerIcons.Options, stringResource(R.string.sort), tint = Aurel.text, modifier = Modifier.size(22.dp))
                }
                DropdownMenu(
                    expanded = menu, onDismissRequest = { menu = false },
                    shape = MaterialTheme.shapes.large, containerColor = Color(0xF31C1E3E),
                ) {
                    SortBy.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(sortLabel(option))) },
                            leadingIcon = { if (sort == option) Icon(PlayerIcons.Check, null, tint = Aurel.accent) },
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
}

private val selectedGlass = Brush.linearGradient(listOf(Color(0xFFE1DAFF), Color(0xFFAF9BFF)))

@Composable
private fun LibraryFilters(selected: ItemFilter, onSelect: (ItemFilter) -> Unit) {
    val width = LocalConfiguration.current.screenWidthDp
    val compact = width < 360
    val inset = when {
        compact -> 7.dp
        width < 390 -> 10.dp
        else -> 14.dp
    }
    PrimaryScrollableTabRow(
        selectedTabIndex = selected.ordinal, edgePadding = 16.dp, minTabWidth = if (compact) 48.dp else 56.dp,
        containerColor = Color.Transparent, divider = {},
        indicator = {
            Box(
                Modifier.tabIndicatorOffset(selected.ordinal, matchContentSize = false)
                    .fillMaxSize().padding(vertical = 4.dp)
                    .background(selectedGlass, CircleShape).glass(CircleShape),
            )
        },
    ) {
        ItemFilter.entries.forEach { option ->
            val active = selected == option
            Box(
                Modifier.zIndex(1f).heightIn(min = 48.dp)
                    .selectable(active, role = Role.Tab) { onSelect(option) }
                    .padding(horizontal = inset, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(filterLabel(option)), style = MaterialTheme.typography.titleSmall,
                    fontSize = if (compact) 13.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold, color = if (active) Aurel.accentInk else Aurel.text,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun LibraryGrid(
    grid: LazyGridState, results: LibraryResults, list: Boolean, backdrop: PosterLight,
    onOpen: (Item) -> Unit, onRetry: () -> Unit,
) {
    val items = results.items
    val isEmpty = items.isEmpty()
    // A single short reveal for the viewport, independent of the number of posters and pages.
    val reveal = remember(list, isEmpty) { Animatable(0f) }
    LaunchedEffect(reveal) {
        if (!isEmpty) reveal.animateTo(1f, tween(440, easing = LinearEasing))
    }
    val focusedIndex by remember(grid, results) {
        derivedStateOf {
            if (grid.isScrollInProgress) null else grid.layoutInfo.visibleItemsInfo.firstOrNull { cell ->
                val item = items.getOrNull(cell.index)
                item != null && (item.posterUrl != null || item.thumbUrl != null || item.backdropUrl != null)
            }?.index
        }
    }
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    val minWidth = 102.dp * fontScale
    val cardSize = if (list) {
        Modifier.fillMaxWidth().heightIn(min = 154.dp * fontScale, max = 260.dp).aspectRatio(2.2f)
    } else {
        Modifier.fillMaxWidth().aspectRatio(2f / 3f)
    }
    LazyVerticalGrid(
        columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(minWidth),
        state = grid,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        when {
            results.total == 0 -> item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyBox(stringResource(R.string.empty))
            }
            isEmpty && results.error == null -> items(if (list) 6 else 15, contentType = { "placeholder" }) {
                Skeleton(cardSize)
            }
            else -> itemsIndexed(items, key = { _, item -> item.id }, contentType = { _, _ -> list }) { index, item ->
                val motion = cardSize.graphicsLayer {
                    val t = ((reveal.value - index.coerceAtMost(9) * 0.035f) / 0.68f).coerceIn(0f, 1f)
                    val remaining = (1f - t) * (1f - t)
                    alpha = 1f - remaining
                    translationY = 22.dp.toPx() * remaining
                    scaleX = 1f - 0.05f * remaining
                    scaleY = scaleX
                }
                LibraryCard(item, { onOpen(item) }, motion, list, if (index == focusedIndex) backdrop else null)
            }
        }
        if (results.error != null) item(span = { GridItemSpan(maxLineSpan) }) {
            ErrorBox(results.error, onRetry)
        } else if (results.loading && !isEmpty) item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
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
