package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.core.isHere
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.framed
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.theme.Aurel

/** Everything the server holds, by place: the favourites and each library. */
@Composable
fun LibrariesScreen(actions: Actions, onBack: (() -> Unit)?) {
    val client = LocalContext.current.app.client
    val load = rememberLoad(cacheKey = "libraries") { client.libraries() }
    Column(Modifier.fillMaxSize()) {
        PageHeading(stringResource(R.string.tab_library), onBack)
        LibrariesContent(load, actions, rememberHost())
    }
}

@Composable
internal fun LibrariesContent(load: Loaded<List<Library>>, actions: Actions, host: Host = Host.Unknown) {
    val state = load.state
    val client = LocalContext.current.app.client
    val kept by client.downloads.list.collectAsState()
    val tv = television()
    LazyVerticalGrid(
        GridCells.Adaptive(if (tv) 210.dp else 158.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        val lost = state is Load.Fail
        // Without the server the titles on this device are all there is.
        if (!lost) item(key = "favorites") { Tile(stringResource(R.string.tab_favorites), null, PlayerIcons.Heart, first = true) { actions.go(Route.Favorites) } }
        if (kept.isNotEmpty() || !lost && !client.isHere) item(key = "downloads") { Tile(stringResource(R.string.downloads), null, PlayerIcons.Download, first = lost) { actions.go(Route.Downloads) } }
        if (!lost) item(key = "together") { Tile(stringResource(R.string.together), null, PlayerIcons.Cast) { actions.go(Route.Together) } }
        if (!lost && host is Host.Aurel) {
            if (host.asks && !tv) item(key = "discover") { Tile(stringResource(R.string.discover), null, LibraryIcons.Compass) { actions.go(Route.Discover) } }
            item(key = "requests") { Tile(stringResource(R.string.requests), null, LibraryIcons.Inbox) { actions.go(Route.Requests) } }
        }
        when (state) {
            is Load.Ok -> items(state.value, key = { it.id }, contentType = { "library" }) { lib -> Tile(lib.name, lib.imageUrl, PlayerIcons.Shelves) { actions.library(lib.id.toString(), lib.name) } }
            is Load.Fail -> item(key = "lost", span = { GridItemSpan(maxLineSpan) }) { ErrorBox(state.message, load.reload) }
            Load.Loading -> items(5) { Skeleton(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) }
        }
    }
}

@Composable
private fun Tile(name: String, picture: String?, icon: ImageVector, first: Boolean = false, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    Column(Modifier.fillMaxWidth().tvFocus(initial = first, ring = false).clickable(touches, indication = null, role = Role.Button, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).framed(touches, 10.dp).clip(RoundedCornerShape(10.dp)).background(Aurel.card2), contentAlignment = Alignment.Center) {
            if (picture != null) AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(icon, null, tint = Aurel.text, modifier = Modifier.size(30.dp))
        }
        Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}
