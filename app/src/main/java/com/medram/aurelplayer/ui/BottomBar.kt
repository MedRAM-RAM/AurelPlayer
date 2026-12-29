package com.medram.aurelplayer.ui

import com.medram.aurelplayer.ui.looks.pageShown
import com.medram.aurelplayer.player.LocalSample
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Brush
import android.content.res.Configuration
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import com.medram.aurelplayer.ui.components.calmSpring
import com.medram.aurelplayer.player.television
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.AppParts.Bar
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.LocalAppParts

/** On its side a phone is too low for a bar that lies over the page. */
@Composable
internal fun AppParts.floats(): Boolean = bar == Bar.FLOAT && !television() &&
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
        if (floats) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(room + 20.dp).drawBehind {
            drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.45f to base().copy(alpha = 0.82f), 1f to base()))
        })
        if (floats) Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { height = it.height }) {
            strips()
            BottomBar(stack, base)
        }
    }
}

/** The app's places at the foot of an upright screen. [page] is the colour of the page above it. */
@Composable
internal fun BottomBar(stack: BackStack, page: () -> Color) {
    if (LocalAppParts.current.floats()) {
        FloatingBar(stack, page)
        return
    }
    Column(
        Modifier.fillMaxWidth().drawBehind { drawRect(page()) }.windowInsetsPadding(WindowInsets.navigationBars),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Aurel.line))
        Row(Modifier.fillMaxWidth().height(tall).testTag("bar"), verticalAlignment = Alignment.CenterVertically) { Places(stack) }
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
private fun FloatingBar(stack: BackStack, ground: () -> Color) {
    // Solid and without an edge: the page fades out behind it, so there is nothing to see through.
    val plate = Color.White.copy(alpha = 0.13f).compositeOver(ground())
    val selected = destinations.indexOfFirst { it.route == stack.tab }
    val position by animateFloatAsState(selected.coerceAtLeast(0).toFloat(), calmSpring, label = "selected place")
    Row(
        Modifier.windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
            .widthIn(max = 520.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (stack.entries.size > 1) {
            // Let editors with unsaved changes handle Back before popping the page.
            val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            Box(Modifier.size(tall).clip(CircleShape).background(plate)
                .testTag("bar-back").clickable(role = Role.Button) {
                    if (dispatcher?.hasEnabledCallbacks() == true) dispatcher.onBackPressed() else stack.pop()
                }, contentAlignment = Alignment.Center) {
                Icon(PlayerIcons.Back, stringResource(R.string.back), tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
        Row(
            Modifier.weight(1f).height(tall).testTag("bar").clip(CircleShape).background(plate)
                .padding(horizontal = 5.dp).drawBehind {
                    if (selected < 0) return@drawBehind
                    val width = size.width / destinations.size
                    val slot = if (layoutDirection == LayoutDirection.Rtl) destinations.lastIndex - position else position
                    val inset = 5.dp.toPx()
                    drawRoundRect(Color.White,
                        topLeft = Offset(slot * width, inset), size = Size(width, size.height - 2 * inset),
                        cornerRadius = CornerRadius(size.height / 2))
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Places(stack)
        }
        if (stack.top == Route.Home) {
            CastButton(Modifier.size(tall).clip(CircleShape).background(plate))
        }
    }
}

@Composable
private fun RowScope.Places(stack: BackStack) = destinations.forEach { Place(stack, it, Modifier.weight(1f)) }

/** One place. Tapping the open one goes back to its top. */
@Composable
private fun Place(stack: BackStack, place: Destination, modifier: Modifier) {
    val open = stack.tab == place.route
    val tint by animateColorAsState(if (open && LocalAppParts.current.floats()) Color.Black else Color.White.copy(alpha = if (open) 1f else 0.66f), tween(200), label = "place")
    Column(
        modifier.fillMaxHeight().selectable(open, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) {
            stack.selectTab(place.route)
        },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        val size = Modifier.size(27.dp)
        val name = stringResource(place.label)
        // The launcher artwork occupies the central 48 units of its 108-unit adaptive canvas.
        if (place.icon == null) Icon(
            painterResource(R.drawable.ic_launcher_monochrome),
            name, tint = tint, modifier = size.scale(1.94f).testTag("home-mark"),
        ) else Icon(place.icon, name, tint = tint, modifier = size)
    }
}
