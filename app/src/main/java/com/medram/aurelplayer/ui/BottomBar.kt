package com.medram.aurelplayer.ui

import android.content.res.Configuration
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.animateFloatAsState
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
import com.medram.aurelplayer.ui.looks.LocalBackdrop
import com.medram.aurelplayer.ui.looks.glass
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.looks.rememberBackdrop
import dev.chrisbanes.haze.hazeSource
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.AppParts.Bar
import com.medram.aurelplayer.core.AppParts.BarGround
import com.medram.aurelplayer.core.AppParts.Names
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.LocalAppParts

/** The pieces of the bar as they are drawn: what was not chosen goes along with the design. */
internal fun AppParts.names(look: Look): Names = barNames ?: if (look == Look.CLASSIC) Names.ALL else Names.NONE

@Composable
internal fun AppParts.glassBar(look: Look) = look == Look.CLASSIC && living && bar != Bar.EDGE && !television() &&
    LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT

@Composable
internal fun AppParts.barKind(look: Look): Bar = bar ?: if (glassBar(look)) Bar.FLOAT else Bar.EDGE

internal fun AppParts.under(kind: Bar = bar ?: Bar.EDGE): BarGround =
    barGround ?: if (kind == Bar.FLOAT) BarGround.RAISED else BarGround.PAGE

/** Only a visible glass Back button replaces the page's own arrow. */
internal val LocalFootBack = compositionLocalOf { false }

/** Space occupied by the bottom overlay, including the active playback strips. */
internal val LocalFoot = compositionLocalOf { 0.dp }

private val AppParts.tall: Dp get() = (60.dp * (barScale / 100f)).coerceAtLeast(48.dp)

/**
 * The page and its bar on an upright screen. A bar that floats lies over the page, which goes on behind and around it; one
 * along the edge has its place below. What plays ([strips]) stands right above the bar and takes the page's room with it.
 */
@Composable
internal fun Footed(stack: BackStack, ground: () -> Color, bar: Boolean = true, strips: @Composable () -> Unit = {}, page: @Composable () -> Unit) {
    val parts = LocalAppParts.current
    val floats = bar && parts.barKind(LocalLook.current) == Bar.FLOAT
    val backAtFoot = floats && parts.glassBar(LocalLook.current) && stack.entries.size > 1
    val backdrop = rememberBackdrop()
    val source = if (backdrop == null) Modifier else Modifier.hazeSource(backdrop)
    var height by remember { mutableIntStateOf(0) }
    val room = with(androidx.compose.ui.platform.LocalDensity.current) { height.toDp() }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().then(source)) {
                CompositionLocalProvider(
                    LocalFoot provides if (floats) room else 0.dp,
                    LocalFootBack provides backAtFoot,
                    LocalBackdrop provides backdrop,
                    content = page,
                )
            }
            if (!floats) {
                strips()
                if (bar) BottomBar(stack, ground)
            }
        }
        // Measure the whole overlay, including gesture insets and every active playback strip.
        if (floats) Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { height = it.height }) {
            strips()
            CompositionLocalProvider(LocalBackdrop provides backdrop) { BottomBar(stack, ground) }
        }
    }
}

/** What a floating bar is made of. In the page's own colour it lets the page be seen through it. */
@Composable
internal fun Modifier.floating(under: BarGround, shape: Shape, page: Color): Modifier = when (under) {
    BarGround.PAGE -> background(page.copy(alpha = 0.72f), shape).border(1.5.dp, Aurel.line2, shape)
    BarGround.RAISED -> background(Aurel.card2.copy(alpha = 0.94f), shape)
    BarGround.WHITE -> background(Color.White, shape)
}

/** The app's places at the foot of an upright screen. [page] is the colour of the page above it. */
@Composable
internal fun BottomBar(stack: BackStack, page: () -> Color) {
    val parts = LocalAppParts.current
    val look = LocalLook.current
    val kind = parts.barKind(look)
    if (kind == Bar.FLOAT && parts.glassBar(look)) {
        GlassBar(stack, parts)
        return
    }
    val edge = kind == Bar.EDGE
    val under = parts.under(kind)
    val ground = when (under) { BarGround.PAGE -> null; BarGround.RAISED -> Aurel.card2; BarGround.WHITE -> Color.White }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().drawBehind { if (edge) drawRect(ground ?: page()) }.windowInsetsPadding(WindowInsets.navigationBars),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (edge && look == Look.CLASSIC) Box(Modifier.fillMaxWidth().height(1.dp).background(Aurel.line))
        Row(
            (if (edge) Modifier.fillMaxWidth().padding(horizontal = if (look == Look.CLASSIC) 0.dp else 16.dp)
            else Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = parts.barLift.dp).fillMaxWidth()
                .floating(under, shape, Aurel.bg).clip(shape).padding(horizontal = 8.dp)).height(parts.tall).testTag("bar"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Places(stack, parts, look, under == BarGround.WHITE)
        }
    }
}

private class Destination(val route: Route, val icon: ImageVector?, val classic: ImageVector?, val label: Int)

private val destinations = listOf(
    Destination(Route.Home, null, null, R.string.tab_home),
    Destination(Route.Search, PlayerIcons.Search, AurelIcons.Search, R.string.tab_search),
    Destination(Route.Libraries, PlayerIcons.Shelves, AurelIcons.Library, R.string.tab_library),
    Destination(Route.Settings, PlayerIcons.Options, AurelIcons.Settings, R.string.tab_settings),
)

@Composable
private fun GlassBar(stack: BackStack, parts: AppParts) {
    val under = parts.under(Bar.FLOAT)
    val dark = under == BarGround.WHITE
    val tint = when (under) {
        BarGround.PAGE -> Aurel.bg
        BarGround.RAISED -> Aurel.card2
        BarGround.WHITE -> Color.White
    }
    val ink = if (dark) Color.Black else Color.White
    val selected = destinations.indexOfFirst { it.route == stack.tab }
    val position by animateFloatAsState(selected.coerceAtLeast(0).toFloat(), calmSpring, label = "selected place")
    Row(
        Modifier.windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = parts.barLift.dp)
            .widthIn(max = 520.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (stack.entries.size > 1) {
            // Let editors with unsaved changes handle Back before popping the page.
            val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            Box(Modifier.size(parts.tall.coerceAtMost(64.dp)).glass(CircleShape, tint)
                .testTag("bar-back").clickable(role = Role.Button) {
                    if (dispatcher?.hasEnabledCallbacks() == true) dispatcher.onBackPressed() else stack.pop()
                }, contentAlignment = Alignment.Center) {
                Icon(PlayerIcons.Back, stringResource(R.string.back), tint = ink, modifier = Modifier.size(26.dp))
            }
        }
        Row(
            Modifier.weight(1f).height(parts.tall).testTag("bar").glass(CircleShape, tint)
                .padding(horizontal = 5.dp).drawBehind {
                    if (selected < 0) return@drawBehind
                    val width = size.width / destinations.size
                    val slot = if (layoutDirection == LayoutDirection.Rtl) destinations.lastIndex - position else position
                    val inset = 5.dp.toPx()
                    drawRoundRect(ink.copy(alpha = if (dark) 0.12f else 0.17f),
                        topLeft = Offset(slot * width, inset), size = Size(width, size.height - 2 * inset),
                        cornerRadius = CornerRadius(size.height / 2))
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Places(stack, parts, Look.CLASSIC, dark, glass = true)
        }
        if (stack.top == Route.Home) {
            CastButton(Modifier.size(parts.tall.coerceAtMost(64.dp)).glass(CircleShape, tint), ink)
        }
    }
}

@Composable
private fun RowScope.Places(stack: BackStack, parts: AppParts, look: Look, dark: Boolean, glass: Boolean = false) {
    destinations.forEach { item ->
        Place(stack, item.route, if (look == Look.CLASSIC) item.classic else item.icon, item.label,
            parts, look, dark, glass, Modifier.weight(1f))
    }
}

/** One place. Tapping the open one goes back to its top. */
@Composable
private fun Place(stack: BackStack, route: Route, icon: ImageVector?, label: Int, parts: AppParts, look: Look, dark: Boolean, glass: Boolean, modifier: Modifier) {
    val open = stack.tab == route
    val ink = if (dark) Color.Black else Color.White
    val tint by animateColorAsState(if (open) ink else ink.copy(alpha = if (glass) 0.82f else if (dark) 0.6f else 0.62f), tween(200), label = "place")
    val name = stringResource(label)
    val names = parts.names(look)
    val letters = MaterialTheme.typography.labelSmall.let { it.copy(fontSize = it.fontSize * (parts.barScale / 100f), lineHeight = it.lineHeight * (parts.barScale / 100f)) }
    val named = names == Names.ALL || names == Names.OPEN && open
    Box(
        modifier.fillMaxHeight().selectable(open, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) {
            stack.selectTab(route)
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            val size = Modifier.size(25.dp * (parts.barScale / 100f))
            val description = if (named) null else name
            if (icon == null) {
                // The launcher artwork occupies the central 48 units of its 108-unit adaptive canvas.
                val color = open && !dark
                Icon(
                    painterResource(if (color) R.drawable.ic_launcher_foreground else R.drawable.ic_launcher_monochrome),
                    description, tint = if (color) Color.Unspecified else tint,
                    modifier = size.scale(1.94f).testTag("home-mark"),
                )
            } else Icon(icon, description, tint = tint, modifier = size)
            if (named) Text(
                name, Modifier.padding(top = 2.dp), color = tint, style = letters,
                fontWeight = if (open) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                // Five names side by side have little room, less still in large letters.
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = letters.fontSize, stepSize = 0.5.sp),
            )
        }
    }
}
