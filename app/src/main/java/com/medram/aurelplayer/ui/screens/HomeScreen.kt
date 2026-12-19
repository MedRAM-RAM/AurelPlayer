package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.CardRow
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.SkeletonRow
import com.medram.aurelplayer.ui.components.WideCard
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private data class Home(val resume: List<Item>, val nextUp: List<Item>, val libraries: List<Library>, val latest: List<Pair<Library, List<Item>>>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(actions: Actions) {
    val client = LocalContext.current.app.client
    val load = rememberLoad {
        coroutineScope {
            val resume = async { runCatching { client.resume() }.getOrDefault(emptyList()) }
            val next = async { runCatching { client.nextUp() }.getOrDefault(emptyList()) }
            val libs = client.libraries()
            val latest = libs.filter { it.type in setOf("movies", "tvshows", "homevideos", "mixed", null) }
                .map { lib -> async { lib to runCatching { client.latest(lib.id) }.getOrDefault(emptyList()) } }
            Home(resume.await(), next.await().filter { n -> resume.await().none { it.id == n.id } }, libs, latest.map { it.await() })
        }
    }
    PullToRefreshBox(isRefreshing = false, onRefresh = load.reload, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, color = Aurel.text)
                }
            }
            when (val s = load.state) {
                Load.Loading -> item { Column { SkeletonRow(wide = true); SkeletonRow(wide = false); SkeletonRow(wide = false) } }
                is Load.Fail -> item { ErrorBox(s.message, load.reload) }
                is Load.Ok -> {
                    val h = s.value
                    item { CardRow(stringResource(R.string.home_continue), h.resume) { WideCard(it, { actions.open(it) }) } }
                    item { CardRow(stringResource(R.string.home_next_up), h.nextUp) { WideCard(it, { actions.open(it) }) } }
                    if (h.libraries.isNotEmpty()) {
                        item {
                            SectionTitle(stringResource(R.string.home_libraries))
                            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(h.libraries) { lib -> LibraryTile(lib) { actions.library(lib.id.toString(), lib.name) } }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    h.latest.forEach { (lib, items) ->
                        item(key = lib.id) { CardRow(stringResource(R.string.home_latest_in, lib.name), items) { Poster(it, { actions.open(it) }) } }
                    }
                    if (h.libraries.isEmpty()) item { com.medram.aurelplayer.ui.components.EmptyBox(stringResource(R.string.home_empty)) }
                }
            }
        }
    }
}

@Composable
private fun LibraryTile(lib: Library, onClick: () -> Unit) {
    Box(
        Modifier.width(200.dp).aspectRatio(16f / 9f).clip(MaterialTheme.shapes.medium).background(Aurel.card)
            .border(1.dp, Aurel.line, MaterialTheme.shapes.medium).clickable(onClick = onClick),
    ) {
        AsyncImage(lib.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(com.medram.aurelplayer.ui.components.BackdropFade))
        Text(lib.name, style = MaterialTheme.typography.titleSmall, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp))
    }
}
