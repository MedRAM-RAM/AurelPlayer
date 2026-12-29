package com.medram.aurelplayer.ui

import android.content.res.Configuration
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.AppParts.Bar
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.components.calmSpring
import com.medram.aurelplayer.ui.looks.PhotoTop
import com.medram.aurelplayer.ui.looks.pageShown
import com.medram.aurelplayer.ui.looks.picture
import com.medram.aurelplayer.ui.looks.playLabel
import com.medram.aurelplayer.ui.looks.rememberPicture
import com.medram.aurelplayer.ui.looks.unfinished
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.LocalAppParts
import kotlin.math.roundToInt

/** On its side a phone is too low for a bar that lies over the page. */
@Composable
internal fun AppParts.floats(): Boolean = bar == Bar.WORDS && !television() &&
    LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT

/** Only a visible Back button of the bar replaces the page's own arrow. */
internal val LocalFootBack = compositionLocalOf { false }

/** Space occupied by the bottom overlay, including the active playback strips. */
internal val LocalFoot = compositionLocalOf { 0.dp }

private val tall = 56.dp

/** The colour the open page ends in, where that is not the app's own. */
internal class PageGround { var color by mutableStateOf<(() -> Color)?>(null) }
internal val LocalPageGround = staticCompositionLocalOf<PageGround?> { null }

/** Tells the bar below what the page stands on, for as long as it is the open one. */
@Composable
internal fun StandsOn(ground: () -> Color) {
    val below = LocalPageGround.current ?: return
    val now by rememberUpdatedState(ground)
    if (LocalSample.current || pageShown()) DisposableEffect(below) {
        val mine = { now() }
        below.color = mine
        onDispose { if (below.color === mine) below.color = null }
    }
}

/**
 * The page and its bar on an upright screen. A bar that floats lies over the page, which goes on behind and around it; one
 * along the edge has its place below. What plays ([strips]) stands right above the bar and takes the page's room with it.
 */
@Composable
internal fun Footed(stack: BackStack, ground: () -> Color, bar: Boolean = true, strips: @Composable () -> Unit = {}, page: @Composable () -> Unit) {
    val parts = LocalAppParts.current
    val floats = bar && parts.floats()
    val backAtFoot = floats && stack.entries.size > 1
    val open = remember { PageGround() }
    // Another page, another colour: it changes while the pages change places, starting from what was last drawn.
    val drawn = remember { arrayOfNulls<Color>(1) }
    val from = remember(stack.top) { drawn[0] }
    val turn = remember(stack.top) { Animatable(if (from == null) 1f else 0f) }
    LaunchedEffect(turn) { turn.animateTo(1f, tween(220)) }
    val base = {
        val to = open.color?.invoke() ?: ground()
        if (from == null || turn.value >= 1f) to else lerp(from, to, turn.value)
    }
    var height by remember { mutableIntStateOf(0) }
    val room = with(androidx.compose.ui.platform.LocalDensity.current) { height.toDp() }
    // What the page leaves free, beside the places of a television, has its colour too.
    Box(Modifier.fillMaxSize().drawBehind { base().let { drawn[0] = it; drawRect(it) } }) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                CompositionLocalProvider(
                    LocalFoot provides if (floats) room else 0.dp,
                    LocalFootBack provides backAtFoot,
                    LocalPageGround provides open,
                    content = page,
                )
            }
            if (!floats) {
                strips()
                if (bar) BottomBar(stack, base)
            }
        }
        // Measure the whole overlay, including gesture insets and every active playback strip.
        // Fades the end of the page out, so that no line of it stands between the buttons.
        if (floats) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(room + 56.dp).drawBehind {
            val g = base()
            drawRect(Brush.verticalGradient(0f to g.copy(alpha = 0f), 0.34f to g.copy(alpha = 0.6f), 0.6f to g))
        })
        if (floats) Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { height = it.height }) {
            strips()
            BottomBar(stack, base)
        }
    }
}

/** What starts a title from the bar itself; null in a sample, where nothing can be pressed. */
internal val LocalStart = staticCompositionLocalOf<((Item) -> Unit)?> { null }

/** The app's places at the foot of an upright screen. [page] is the colour of the page above it. */
@Composable
internal fun BottomBar(stack: BackStack, page: () -> Color) {
    val style = LocalAppParts.current.bar
    val floats = LocalAppParts.current.floats()
    // Along the edge the bar is a little lighter than the page, so nobody needs a line between them.
    Row(
        Modifier.fillMaxWidth().then(if (floats) Modifier else Modifier.drawBehind { drawRect(lerp(page(), Color.White, 0.07f)) })
            .windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = if (style == Bar.WORDS) 10.dp else 0.dp)
            .padding(bottom = if (floats) 10.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (floats && stack.entries.size > 1) {
            // Let editors with unsaved changes handle Back before popping the page.
            val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            Box(Modifier.size(48.dp, tall).testTag("bar-back").clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
                if (dispatcher?.hasEnabledCallbacks() == true) dispatcher.onBackPressed() else stack.pop()
            }, contentAlignment = Alignment.Center) {
                Icon(PlayerIcons.Back, stringResource(R.string.back), tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
        val watching = if (style == Bar.NOW) rememberWatching() else null
        Box(if (watching == null) Modifier.weight(1f).height(tall).testTag("bar") else Modifier.width(208.dp).height(tall).testTag("bar")) {
            when (style) {
                Bar.WORDS -> WordPlaces(stack)
                Bar.LIGHT -> LightPlaces(stack)
                Bar.NOW -> Row(Modifier.fillMaxSize()) { destinations.forEach { IconPlace(stack, it, Modifier.weight(1f)) } }
            }
        }
        if (watching != null) WatchingTile(watching, Modifier.weight(1f).height(tall))
        if (floats && stack.top == Route.Home) CastButton(Modifier.size(48.dp, tall))
    }
}

private class Destination(val route: Route, val icon: ImageVector?, val label: Int)

private val destinations = listOf(
    Destination(Route.Home, null, R.string.tab_home),
    Destination(Route.Search, PlayerIcons.Search, R.string.tab_search),
    Destination(Route.Libraries, PlayerIcons.Shelves, R.string.tab_library),
    Destination(Route.Settings, PlayerIcons.Options, R.string.tab_settings),
)

@Composable
private fun Modifier.place(stack: BackStack, place: Destination): Modifier {
    val name = stringResource(place.label)
    return selectable(stack.tab == place.route, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { stack.selectTab(place.route) }
        .semantics { contentDescription = name }
}

@Composable
private fun PlaceIcon(place: Destination, modifier: Modifier) {
    // The launcher artwork occupies the central 48 units of its 108-unit adaptive canvas.
    if (place.icon == null) Icon(painterResource(R.drawable.ic_launcher_monochrome), null, tint = Color.White, modifier = modifier.size(27.dp).scale(1.94f).testTag("home-mark"))
    else Icon(place.icon, null, tint = Color.White, modifier = modifier.size(27.dp))
}

/** The open place is written out where its icon was, and the others make room for the word. */
@Composable
private fun WordPlaces(stack: BackStack) {
    val open = destinations.map { place -> animateFloatAsState(if (stack.tab == place.route) 1f else 0f, calmSpring, label = "place") }
    Layout(content = {
        destinations.forEachIndexed { i, place ->
            Box(Modifier.fillMaxHeight().place(stack, place), contentAlignment = Alignment.Center) {
                PlaceIcon(place, Modifier.graphicsLayer {
                    val on = open[i].value
                    alpha = 0.74f * (1f - on).coerceIn(0f, 1f)
                    val z = 1f - 0.4f * on
                    scaleX = z; scaleY = z
                })
                Text(
                    stringResource(place.label), Modifier.padding(horizontal = 12.dp).graphicsLayer {
                        val on = open[i].value
                        alpha = (on * 1.6f - 0.6f).coerceIn(0f, 1f)
                        translationY = 10.dp.toPx() * (1f - on)
                    }.clearAndSetSemantics {},
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }) { items, room ->
        val least = 44.dp.roundToPx()
        val on = open.map { it.value.coerceIn(0f, 1f) }
        val word = items.map { it.maxIntrinsicWidth(room.maxHeight).coerceAtMost(room.maxWidth - least * (items.size - 1)).coerceAtLeast(least) }
        // What the words leave is shared, so the row is full on every frame between two places.
        val shared = (room.maxWidth - on.indices.sumOf { (on[it] * word[it]).toDouble() }.toFloat()) / (items.size - on.sum()).coerceAtLeast(1f)
        val placed = items.mapIndexed { i, it -> it.measure(Constraints.fixed((shared * (1f - on[i]) + word[i] * on[i]).roundToInt().coerceAtLeast(0), room.maxHeight)) }
        layout(room.maxWidth, room.maxHeight) {
            var x = 0
            placed.forEach { it.placeRelative(x, 0); x += it.width }
        }
    }
}

@Composable
private fun IconPlace(stack: BackStack, place: Destination, modifier: Modifier) {
    val on by animateFloatAsState(if (stack.tab == place.route) 1f else 0f, tween(200), label = "place")
    Box(modifier.fillMaxHeight().place(stack, place), contentAlignment = Alignment.Center) { PlaceIcon(place, Modifier.graphicsLayer { alpha = 0.62f + 0.38f * on }) }
}

/** A line of light on the bar's edge, above the open place. */
@Composable
private fun LightPlaces(stack: BackStack) {
    val selected = destinations.indexOfFirst { it.route == stack.tab }
    val at by animateFloatAsState(selected.coerceAtLeast(0).toFloat(), calmSpring, label = "light")
    Row(Modifier.fillMaxSize().drawBehind {
        if (selected < 0) return@drawBehind
        val room = size.width / destinations.size
        val x = (if (layoutDirection == LayoutDirection.Rtl) destinations.lastIndex - at else at) * room
        drawRect(Color.White, Offset(x + (room - 44.dp.toPx()) / 2, 0f), Size(44.dp.toPx(), 4.dp.toPx()))
    }) { destinations.forEach { IconPlace(stack, it, Modifier.weight(1f)) } }
}

/** The title that was left last, or the next episode to see. */
@Composable
private fun rememberWatching(): Item? = (ScreenCache.get("home")?.value as? Home)?.let { unfinished(it.resume, it.nextUp).firstOrNull() }

@Composable
private fun WatchingTile(item: Item, modifier: Modifier) {
    val start = LocalStart.current
    val name = item.seriesName ?: item.name
    val label = playLabel(item, item)
    Box(modifier.clipToBounds().clickable(enabled = start != null, role = Role.Button) { start?.invoke(item) }.semantics { contentDescription = "$name, $label" }) {
        AsyncImage(rememberPicture(item.thumbUrl ?: item.picture, 480), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = PhotoTop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(PlayerIcons.Play, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        item.progress?.let { done -> Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(done).height(3.dp).background(Color.White)) }
    }
}
