package com.medram.aurelplayer.ui.screens

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import com.medram.aurelplayer.ui.components.photoShade
import com.medram.aurelplayer.ui.components.scale
import com.medram.aurelplayer.core.AppParts.TileName
import com.medram.aurelplayer.core.AppParts.Tiles
import com.medram.aurelplayer.ui.theme.LocalAppParts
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
    val parts = LocalAppParts.current
    val wide = if (parts.tiles == Tiles.SQUARE) (if (tv) 150.dp else 104.dp) else (if (tv) 210.dp else 158.dp)
    val cells = if (parts.tiles == Tiles.LIST) GridCells.Fixed(1) else GridCells.Adaptive(wide * scale(parts.tileSize))
    LazyVerticalGrid(
        cells, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(if (parts.tiles != Tiles.LIST && parts.tileName == TileName.BELOW) 18.dp else 12.dp),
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
            Load.Loading -> items(5) { Skeleton(if (parts.tiles == Tiles.LIST) Modifier.fillMaxWidth().height(63.dp) else Modifier.fillMaxWidth().aspectRatio(if (parts.tiles == Tiles.SQUARE) 1f else 16f / 9f)) }
        }
    }
}

/** One place of the page, as wide, square or as a line, with its name where it was chosen to be. */
@Composable
private fun Tile(name: String, picture: String?, icon: ImageVector, first: Boolean = false, onClick: () -> Unit) {
    val parts = LocalAppParts.current
    val touches = remember { MutableInteractionSource() }
    val corner = (parts.corner ?: 10).dp
    val place = Modifier.fillMaxWidth().tvFocus(initial = first, ring = false).clickable(touches, indication = null, role = Role.Button, onClick = onClick)
    @Composable
    fun face(modifier: Modifier, over: Boolean) = Box(modifier.framed(touches, corner).clip(RoundedCornerShape(corner)).background(Aurel.card2), contentAlignment = Alignment.Center) {
        if (picture != null) AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(icon, null, tint = Aurel.text, modifier = Modifier.size(30.dp))
        if (over) {
            if (picture != null) Box(Modifier.matchParentSize().background(photoShade))
            Text(name, Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 9.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (parts.tiles == Tiles.LIST) {
        Row(place, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            face(Modifier.width(112.dp * scale(parts.tileSize)).aspectRatio(16f / 9f), over = false)
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = Aurel.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    // A sign alone does not say which place it is.
    val named = if (parts.tileName == TileName.NONE && picture == null) TileName.OVER else parts.tileName
    Column(if (named == TileName.NONE) place.semantics { contentDescription = name } else place) {
        face(Modifier.fillMaxWidth().aspectRatio(if (parts.tiles == Tiles.SQUARE) 1f else 16f / 9f), over = named == TileName.OVER)
        if (named == TileName.BELOW) Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}
