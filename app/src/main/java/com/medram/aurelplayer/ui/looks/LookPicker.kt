package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.figures
import com.medram.aurelplayer.ui.theme.indexFace
import kotlinx.coroutines.launch

internal val Look.title: Int
    get() = when (this) {
        Look.STAGE -> R.string.look_stage
        Look.WALL -> R.string.look_wall
        Look.INDEX -> R.string.look_index
        Look.TONIGHT -> R.string.look_tonight
        Look.CLASSIC -> R.string.look_classic
    }

private val Look.hint: Int
    get() = when (this) {
        Look.STAGE -> R.string.look_stage_hint
        Look.WALL -> R.string.look_wall_hint
        Look.INDEX -> R.string.look_index_hint
        Look.TONIGHT -> R.string.look_tonight_hint
        Look.CLASSIC -> R.string.look_classic_hint
    }

/** The designs that are ready to use. */
internal val looks: List<Look> = listOf(Look.STAGE, Look.WALL, Look.INDEX, Look.TONIGHT, Look.CLASSIC)

/** Choosing the interface: each design drawn small with this library's own pictures. The choice applies at once. */
@Composable
internal fun LooksScreen(onBack: (() -> Unit)?) {
    val app = LocalContext.current.app
    val ui by app.ui.collectAsState()
    val scope = rememberCoroutineScope()
    val home = remember { ScreenCache.get("home")?.value as? Home }
    Column(Modifier.fillMaxSize()) {
        PageHeading(stringResource(R.string.set_look), onBack)
        LookGrid(ui.look, remember(home) { home?.pictures().orEmpty() }) { look -> scope.launch { app.settings.updateUi { it.copy(look = look) } } }
    }
}

/** Choosing the player's design, apart from the interface or along with it. */
@Composable
internal fun PlayerLooksScreen(onBack: (() -> Unit)?) {
    val app = LocalContext.current.app
    val ui by app.ui.collectAsState()
    val scope = rememberCoroutineScope()
    val home = remember { ScreenCache.get("home")?.value as? Home }
    Column(Modifier.fillMaxSize()) {
        PageHeading(stringResource(R.string.set_player_look), onBack)
        PlayerLookGrid(ui.playerLook, ui.look, remember(home) { home?.pictures().orEmpty() }) { look -> scope.launch { app.settings.updateUi { it.copy(playerLook = look) } } }
    }
}

/** [current] is null as long as the player goes along with the interface's [look]. */
@Composable
internal fun PlayerLookGrid(current: Look?, look: Look, art: List<Item>, onPick: (Look?) -> Unit) {
    LazyVerticalGrid(
        GridCells.Adaptive(if (wideLook()) 250.dp else 158.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            ChoiceRow(stringResource(R.string.player_look_same), current == null, stringResource(look.title), initial = current == null) { onPick(null) }
        }
        items(looks) { LookCard(it, it == current, 16f / 9f, null, { onPick(it) }) { PlayerPreview(it, art) } }
    }
}

internal fun Home.pictures(): List<Item> = (unfinished(resume, nextUp) + featured).filter { it.backdropUrl != null }.distinctBy { it.seriesId ?: it.id }.take(12)

@Composable
internal fun LookGrid(current: Look, art: List<Item>, onPick: (Look) -> Unit) {
    val wide = wideLook()
    LazyVerticalGrid(
        GridCells.Adaptive(if (wide) 250.dp else 150.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        items(looks) { look ->
            LookCard(look, look == current, if (wide) 16f / 9f else 9f / 17f, stringResource(look.hint), { onPick(look) }) { Preview(look, wide, art) }
        }
    }
}

@Composable
private fun LookCard(look: Look, selected: Boolean, shape: Float, hint: String?, onPick: () -> Unit, preview: @Composable () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    Column(Modifier.tvFocus(initial = selected, ring = false).selectable(selected, touches, indication = null, role = Role.RadioButton, onClick = onPick)) {
        Box(
            Modifier.fillMaxWidth().border(if (focused || selected) 2.5.dp else 0.dp, if (focused) Color.White else if (selected) Color.White.copy(alpha = 0.55f) else Color.Transparent, RoundedCornerShape(16.dp))
                .padding(5.dp).clip(RoundedCornerShape(11.dp)).aspectRatio(shape).background(look.ground),
        ) { preview() }
        Row(Modifier.padding(start = 5.dp, end = 5.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(look.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Aurel.text)
            if (selected) Icon(PlayerIcons.Check, null, tint = Color.White, modifier = Modifier.size(17.dp))
        }
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp), color = Aurel.muted, modifier = Modifier.padding(horizontal = 5.dp))
    }
}

private val controlShade = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.3f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))

/** A sketch of the player's controls over a picture: where the title stands, how the timeline is drawn, and the end time. */
@Composable
private fun PlayerPreview(look: Look, art: List<Item>) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val u = maxWidth / 160
        val type = LocalDensity.current
        val film = art.getOrNull(looks.indexOf(look) % art.size.coerceAtLeast(1))
        Art(art, looks.indexOf(look), Modifier.fillMaxSize(), square = true)
        Box(Modifier.fillMaxSize().background(controlShade))
        val name = film?.let { it.seriesName ?: it.name }.orEmpty()
        val title = @Composable { size: Float, modifier: Modifier ->
            val size2 = with(type) { (u * size).toSp() }
            Text(name, modifier, style = if (look == Look.INDEX) indexFace else MaterialTheme.typography.titleMedium, fontSize = size2, lineHeight = size2 * 1.3f, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when (look) {
            Look.STAGE -> title(8.5f, Modifier.align(Alignment.TopCenter).padding(top = u * 5))
            Look.CLASSIC, Look.TONIGHT -> title(7f, Modifier.align(Alignment.TopStart).padding(start = u * 8, top = u * 6))
            Look.WALL -> title(10f, Modifier.align(Alignment.BottomStart).padding(start = u * 8, bottom = u * 22))
            Look.INDEX -> title(15f, Modifier.align(Alignment.BottomStart).padding(start = u * 8, bottom = u * 20))
        }
        Icon(PlayerIcons.Play, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(u * 15))
        if (look == Look.TONIGHT) Text("23:40", Modifier.align(Alignment.BottomStart).padding(start = u * 8, bottom = u * 19), style = figures, fontSize = with(type) { (u * 13).toSp() }, lineHeight = with(type) { (u * 15).toSp() }, color = Color.White)
        // The tools follow the language. The time runs from the left in every one of them, as in the player.
        Row(Modifier.align(Alignment.BottomStart).padding(start = u * 8, bottom = u * 5), horizontalArrangement = Arrangement.spacedBy(u * 4)) { repeat(3) { Dot(false, u * 5) } }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            val square = look == Look.INDEX
            val high = u * if (square) 3f else 2f
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = u * 8).padding(bottom = u * 15), horizontalArrangement = Arrangement.spacedBy(u * 1)) {
                val end = RoundedCornerShape(if (square) 0.dp else high)
                Box(Modifier.weight(0.42f).height(high).background(if (look == Look.CLASSIC) Aurel.accent else Color.White, end))
                Box(Modifier.weight(0.58f).height(high).background(Color.White.copy(alpha = 0.35f), end))
            }
        }
    }
}

/** A sketch of one design, a tenth of its size, with real pictures. Only the index shows words: they are its design. */
@Composable
private fun Preview(look: Look, wide: Boolean, art: List<Item>) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The sketches are drawn on a 160 x 90 (or 90 x 170) grid and follow the size of their box.
        val u = if (wide) maxWidth / 160 else maxWidth / 90
        when (look) {
            Look.CLASSIC -> if (wide) {
                Column(Modifier.align(Alignment.CenterStart).padding(start = u * 6), verticalArrangement = Arrangement.spacedBy(u * 8)) { repeat(4) { Dot(it == 0, u * 5) } }
                Column(Modifier.fillMaxSize().padding(start = u * 20, top = u * 6, end = u * 6), verticalArrangement = Arrangement.spacedBy(u * 5)) {
                    Art(art, 0, Modifier.fillMaxWidth().height(u * 44))
                    Row(horizontalArrangement = Arrangement.spacedBy(u * 3)) { repeat(4) { Art(art, it + 1, Modifier.size(u * 40, u * 23)) } }
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 5)) {
                    Art(art, 0, Modifier.fillMaxWidth().height(u * 84))
                    Row(Modifier.padding(start = u * 5), horizontalArrangement = Arrangement.spacedBy(u * 3)) { repeat(3) { Art(art, it + 1, Modifier.size(u * 44, u * 25)) } }
                    Row(Modifier.padding(start = u * 5), horizontalArrangement = Arrangement.spacedBy(u * 3)) { repeat(4) { Poster(art, it + 4, Modifier.size(u * 25, u * 37)) } }
                }
                BarDots(Modifier.align(Alignment.BottomCenter), u * 1)
            }
            Look.WALL -> if (wide) {
                Column(Modifier.fillMaxSize().padding(start = u * 26, top = u * 12), verticalArrangement = Arrangement.spacedBy(u * 2)) {
                    repeat(3) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(u * 2)) {
                            if (row == 0) Art(art, 0, Modifier.border(u * 0.7f, Color.White, RoundedCornerShape(u * 2)).padding(u * 0.7f).size(u * 51, u * 28))
                            repeat(if (row == 0) 4 else 7) { Poster(art, row * 7 + it + 1, Modifier.requiredSize(u * 19, u * 29).graphicsLayer { alpha = if (row == 0) 1f else 0.7f }) }
                        }
                    }
                }
                Column(Modifier.padding(start = u * 7, top = u * 24), verticalArrangement = Arrangement.spacedBy(u * 29)) { repeat(3) { Box(Modifier.size(u * 13, u * 2).background(Color.White.copy(alpha = if (it == 0) 1f else 0.4f), RoundedCornerShape(1.dp))) } }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 1)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(u * 1)) {
                        Poster(art, 0, Modifier.size(u * 59, u * 89), square = true)
                        Column(verticalArrangement = Arrangement.spacedBy(u * 1)) { repeat(2) { Poster(art, it + 1, Modifier.size(u * 30, u * 44), square = true) } }
                    }
                    Spacer(Modifier.height(u * 9))
                    Row(horizontalArrangement = Arrangement.spacedBy(u * 1)) { repeat(3) { Poster(art, it + 3, Modifier.size(u * 29.4f, u * 44), square = true) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(u * 1)) { repeat(3) { Poster(art, it + 6, Modifier.size(u * 29.4f, u * 44), square = true) } }
                }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(u * 14).background(look.ground))
                BarDots(Modifier.align(Alignment.BottomCenter), u * 1)
            }
            Look.INDEX -> {
                val shown = art.getOrNull(1 % art.size.coerceAtLeast(1))
                val names = art.map { it.seriesName ?: it.name }.ifEmpty { listOf("", "", "") }
                Box(Modifier.fillMaxSize().background(groundOf(shown)))
                if (wide) {
                    Art(art, 1, Modifier.align(Alignment.TopEnd).padding(top = u * 15, end = u * 8).size(u * 73, u * 42))
                    PreviewNames(names, u, Modifier.align(Alignment.CenterStart).padding(start = u * 8).width(u * 66), big = u * 13)
                } else {
                    Art(art, 1, Modifier.fillMaxWidth().height(u * 66), square = true)
                    PreviewNames(names.drop(1) + names.take(1), u, Modifier.padding(start = u * 6, top = u * 78).width(u * 78), big = u * 13, first = true)
                    BarDots(Modifier.align(Alignment.BottomCenter), u * 1)
                }
            }
            Look.TONIGHT -> {
                val heading = Modifier.background(Color.White, RoundedCornerShape(1.dp))
                if (wide) {
                    Box(Modifier.padding(start = u * 8, top = u * 9).size(u * 48, u * 5).then(heading))
                    listOf(84, 66, 44, 116, 134).forEachIndexed { n, long -> Art(art, n, Modifier.padding(start = u * 8, top = u * (25 + n * 13)).size(u * long, u * 11)) }
                    Box(Modifier.padding(start = u * 106).fillMaxSize().background(look.ground.copy(alpha = 0.7f)))
                    Box(Modifier.padding(start = u * 105.4f, top = u * 16).width(u * 1.2f).fillMaxHeight().background(Aurel.accent))
                    Box(Modifier.padding(start = u * 96, top = u * 13).size(u * 20, u * 7).background(Aurel.accent, RoundedCornerShape(u * 3.5f)))
                } else {
                    Box(Modifier.padding(start = u * 7, top = u * 10).size(u * 54, u * 6).then(heading))
                    listOf(90, 78, 66).forEachIndexed { n, long -> Art(art, n, Modifier.padding(start = u * (24 + n * 23), top = u * 26).requiredSize(u * 21, u * long)) }
                    repeat(3) { Box(Modifier.padding(start = u * 7, top = u * (40 + it * 26)).size(u * 9, u * 2).background(Color.White.copy(alpha = 0.4f), RoundedCornerShape(1.dp))) }
                    Box(Modifier.padding(top = u * 126.4f).fillMaxWidth().height(u * 1.2f).background(Aurel.accent))
                    Box(Modifier.padding(start = u * 3, top = u * 122.5f).size(u * 22, u * 9).background(Aurel.accent, RoundedCornerShape(u * 4.5f)))
                    BarDots(Modifier.align(Alignment.BottomCenter), u * 1)
                }
            }
            Look.STAGE -> if (wide) {
                Art(art, 0, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(previewShade))
                Logo(art, 0, Modifier.align(Alignment.BottomCenter).padding(bottom = u * 36).size(u * 56, u * 18))
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = u * 9), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                    Art(art, 4, Modifier.size(u * 25, u * 14)); Art(art, 3, Modifier.size(u * 25, u * 14))
                    Art(art, 0, Modifier.border(u * 0.7f, Color.White, RoundedCornerShape(u * 2)).padding(u * 1.1f).size(u * 32, u * 18))
                    Art(art, 1, Modifier.size(u * 25, u * 14)); Art(art, 2, Modifier.size(u * 25, u * 14))
                }
            } else {
                Art(art, 0, Modifier.fillMaxWidth().fillMaxHeight(0.76f))
                Box(Modifier.fillMaxSize().background(previewPhoneShade))
                Logo(art, 0, Modifier.align(Alignment.BottomCenter).padding(bottom = u * 52).size(u * 62, u * 20))
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = u * 28).size(u * 46, u * 12).background(Color.White, RoundedCornerShape(u * 3)))
                BarDots(Modifier.align(Alignment.BottomCenter), u * 1)
            }
        }
    }
}

private val previewShade = Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.92f))
private val previewPhoneShade = Brush.verticalGradient(0.34f to Color.Transparent, 0.74f to Color.Black, 1f to Color.Black)

/** Three names of the library in the index's face; the second one large, or the [first]. */
@Composable
private fun PreviewNames(names: List<String>, u: Dp, modifier: Modifier, big: Dp, first: Boolean = false) {
    val type = LocalDensity.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(u * 1)) {
        repeat(3) { n ->
            val on = n == if (first) 0 else 1
            Text(
                names[n % names.size], style = indexFace, fontSize = with(type) { (if (on) big else big * 0.62f).toSp() }, lineHeight = with(type) { (if (on) big * 1.3f else big * 0.9f).toSp() },
                color = Color.White.copy(alpha = if (on) 1f else 0.6f), maxLines = 1, overflow = TextOverflow.Clip, softWrap = false,
            )
        }
    }
}

@Composable
private fun Art(art: List<Item>, n: Int, modifier: Modifier, square: Boolean = false) {
    val item = art.getOrNull(if (art.isEmpty()) 0 else n % art.size)
    Box(modifier.clip(if (square) RectangleShape else RoundedCornerShape(2.dp)).background(Color(0xFF26262B))) {
        if (item != null) AsyncImage(sized(item.backdropUrl, 640), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun Poster(art: List<Item>, n: Int, modifier: Modifier, square: Boolean = false) {
    val item = art.getOrNull(if (art.isEmpty()) 0 else n % art.size)
    Box(modifier.clip(if (square) RectangleShape else RoundedCornerShape(2.dp)).background(Color(0xFF26262B))) {
        if (item != null) AsyncImage(item.posterUrl ?: item.backdropUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
private fun Logo(art: List<Item>, n: Int, modifier: Modifier) {
    art.getOrNull(n)?.logoUrl?.let { AsyncImage(it, null, modifier, contentScale = ContentScale.Fit, alignment = Alignment.BottomCenter) }
}

@Composable
private fun Dot(on: Boolean, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).background(Color.White.copy(alpha = if (on) 1f else 0.4f), RoundedCornerShape(1.dp)))
}

@Composable
private fun BoxScope.BarDots(modifier: Modifier, u: androidx.compose.ui.unit.Dp) {
    Row(modifier.fillMaxWidth().height(u * 14).padding(horizontal = u * 12), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        repeat(4) { Dot(it == 0, u * 5) }
    }
}
