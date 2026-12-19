package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.SortBy
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.Skeleton
import java.util.UUID

@Composable
fun LibraryScreen(id: String, name: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    var sort by rememberSaveable { mutableStateOf(SortBy.NAME) }
    var ascending by rememberSaveable { mutableStateOf(true) }
    var filter by rememberSaveable { mutableStateOf(ItemFilter.ALL) }
    var menu by remember { mutableStateOf(false) }
    val items = remember(sort, ascending, filter) { mutableStateListOf<Item>() }
    var total by remember(sort, ascending, filter) { mutableStateOf(-1) }
    var loading by remember(sort, ascending, filter) { mutableStateOf(false) }
    var error by remember(sort, ascending, filter) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val grid = rememberLazyGridState()
    val nearEnd by remember { derivedStateOf { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= grid.layoutInfo.totalItemsCount - 12 } ?: true } }

    LaunchedEffect(sort, ascending, filter, nearEnd, attempt) {
        if (loading || error != null || (total >= 0 && items.size >= total) || !nearEnd) return@LaunchedEffect
        loading = true
        try {
            val page = client.items(UUID.fromString(id), sort, ascending, filter, start = items.size)
            items.addAll(page.items)
            total = page.total
        } catch (e: Exception) {
            error = e.message ?: "?"
        }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(AurelIcons.Back, stringResource(R.string.back)) }
            Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(AurelIcons.Sort, stringResource(R.string.sort)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    SortBy.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(stringResource(sortLabel(s))) },
                            leadingIcon = { if (sort == s) Icon(AurelIcons.Check, null) },
                            onClick = {
                                if (sort == s) ascending = !ascending else { sort = s; ascending = s == SortBy.NAME }
                                menu = false
                            },
                        )
                    }
                }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ItemFilter.entries) { f ->
                FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(stringResource(filterLabel(f))) })
            }
        }
        when {
            error != null && items.isEmpty() -> ErrorBox(error, onRetry = { error = null; attempt++ })
            total == 0 -> EmptyBox(stringResource(R.string.empty))
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(112.dp),
                state = grid,
                contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (items.isEmpty()) {
                    items(18) { Skeleton(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
                } else {
                    items(items, key = { it.id }) { Poster(it, { actions.open(it) }, width = 200.dp, modifier = Modifier.fillMaxWidth()) }
                }
                if (loading && items.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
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
