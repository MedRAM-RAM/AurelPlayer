package com.medram.aurelplayer.ui.looks

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.input.key.*
import com.medram.aurelplayer.ui.HomeCast
import com.medram.aurelplayer.ui.Footed
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.focus.FocusRequester
import com.medram.aurelplayer.core.AppParts.TvBar
import com.medram.aurelplayer.ui.theme.LocalAppParts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.AwayBar
import com.medram.aurelplayer.ElsewhereBar
import com.medram.aurelplayer.GroupBar
import com.medram.aurelplayer.MiniPlayer
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.PageOf
import com.medram.aurelplayer.ui.RemotePage
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.update.UpdateTop
import com.medram.aurelplayer.update.UpdatePrompts

/**
 * The frame around every page of the new looks: what stands behind them, the change from one to the next, and on upright
 * screens the bar with the four places.
 */
@Composable
internal fun LookShell(stack: BackStack, actions: Actions, saved: SaveableStateHolder, openUpdate: Boolean, onUpdateOpened: () -> Unit) {
    val updater = LocalContext.current.app.updater
    val look = LocalLook.current
    val scene = remember { Scene() }
    // The stage's home lies on what the scene draws, which goes on behind the places of a television.
    val staged = look == Look.STAGE
    LaunchedEffect(Unit) { updater.checkIfDue() }
    LookFrame(stack, scene, strips = {
        AwayBar()
        MiniPlayer()
        ElsewhereBar(stack.top, stack::push)
        GroupBar(stack.top, stack::push)
    }) {
        Pages(stack, actions, saved, bare = { staged && it == Route.Home })
        UpdatePrompts(updater, openUpdate, onUpdateOpened)
    }
}

/** The editor supplies sample data and omits live playback and update prompts. */
@Composable
internal fun LookFrame(stack: BackStack, scene: Scene, strips: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    val look = LocalLook.current
    val tv = television()
    val stage = look.ground
    val plain = Aurel.bg
    val ground = { if (!stack.top.own) plain else if (look == Look.STAGE) scene.color() else stage }
    Box(Modifier.fillMaxSize().background(stage)) {
        if (look == Look.STAGE) SceneGround(scene)
        Footed(stack, ground, bar = !tv, strips = strips) {
            UpdateTop(LocalContext.current.app.updater, shown = !tv && !LocalSample.current && stack.entries.size == 1,
                ground = ground, modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalScene provides scene) {
                    scene.behind?.takeIf { look == Look.STAGE && stack.top == Route.Home }?.invoke()
                    WithNavigation(stack, content)
                }
                HomeCast(stack)
            }
        }
    }
}

/** A page that fills the screen with the look's own ground. */
private val Route.own: Boolean get() = this == Route.Home || this is Route.Detail || this is Route.Wish

/**
 * The open page. A [bare] page has no ground of its own and lets the scene show through, so going between two of them
 * moves only their parts. Every other page fades in
 * over the last one, and fades away from it. The deeper page always lies on top.
 */
@Composable
private fun Pages(stack: BackStack, actions: Actions, saved: SaveableStateHolder, bare: (Route) -> Boolean) {
    val tv = television()
    AnimatedContent(
        targetState = stack.entries.size to stack.top,
        contentKey = { (depth, route) -> "${depth - 1}:$route" },
        transitionSpec = {
            val back = targetState.first < initialState.first
            val from = initialState.second
            val to = targetState.second
            when {
                bare(from) && bare(to) -> EnterTransition.None togetherWith ExitTransition.None
                back -> EnterTransition.None togetherWith fadeOut(tween(180))
                else -> fadeIn(tween(220)) togetherWith ExitTransition.KeepUntilTransitionsFinished
            }.apply { targetContentZIndex = targetState.first.toFloat() }
        },
        label = "page",
    ) { (depth, route) ->
        saved.SaveableStateProvider("${depth - 1}:$route") {
            CompositionLocalProvider(LocalPageScope provides this@AnimatedContent) {
                val own = route.own
                Placed(route) {
                    Box(
                        if (bare(route)) Modifier.fillMaxSize()
                        else Modifier.fillMaxSize().background(if (own) LocalLook.current.ground else Aurel.bg)
                            .then(if (tv && !own) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier),
                    ) {
                        // The look's own pages keep their place in their rows by themselves.
                        if (own) PageOf(route, stack, actions) else RemotePage(stack, depth, route) { PageOf(route, stack, actions) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WithNavigation(stack: BackStack, content: @Composable () -> Unit) {
    if (!television()) return content()
    TvNavigation(stack, LocalAppParts.current.tvBar, perPage = true, content = content)
}

/** How much of the top of a title page the television's places lie over, its picture running behind them. */
internal val LocalHead = compositionLocalOf { 0.dp }

/** The room the television's places take from each side of a page. */
internal class PlacesRoom(val left: Dp, val top: Dp, val right: Dp, val bottom: Dp)

internal val LocalPlacesRoom = compositionLocalOf<PlacesRoom?> { null }

/**
 * A page keeps clear of the places. A title page keeps clear only of those at a side: its picture goes on to the other
 * edges of the screen, and behind the places at the top, which [LocalHead] tells it about.
 */
@Composable
internal fun Placed(route: Route, content: @Composable () -> Unit) {
    val room = LocalPlacesRoom.current ?: return content()
    if (route !is Route.Detail) {
        Box(Modifier.fillMaxSize().absolutePadding(room.left, room.top, room.right, room.bottom)) { content() }
        return
    }
    val side = LocalAppParts.current.tvBar
    Box(Modifier.fillMaxSize().absolutePadding(
        left = if (side == TvBar.LEFT) room.left else 0.dp, right = if (side == TvBar.RIGHT) room.right else 0.dp,
    )) {
        CompositionLocalProvider(LocalHead provides if (side == TvBar.TOP) room.top else 0.dp, content = content)
    }
}

/** Reserve only the collapsed footprint. Opening the side labels never moves the page. */
@Composable
internal fun TvNavigation(
    stack: BackStack, style: TvBar, enter: FocusRequester = remember { FocusRequester() },
    onOpen: (Boolean) -> Unit = {}, perPage: Boolean = false, content: @Composable () -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val menu = remember(enter, style, rtl) { TvMenu(enter, style, rtl) }
    val sample = LocalSample.current
    val classic = LocalLook.current == Look.CLASSIC
    val height = 34.dp
    val gutter = if (classic) 16.dp else 0.dp
    val scene = LocalScene.current
    val plain = Aurel.bg
    BackHandler(!classic && !sample && !menu.open) { enter.requestFocus() }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent {
        !sample && it.type == KeyEventType.KeyDown && it.key == Key.Menu && enter.requestFocus()
    }) {
        val room = PlacesRoom(
            left = if (style == TvBar.LEFT) height + 22.dp else gutter,
            top = if (style == TvBar.TOP) height + 10.dp else gutter,
            right = if (style == TvBar.RIGHT) height + 22.dp else gutter,
            bottom = gutter,
        )
        // Where each page places itself, a page that is leaving keeps its place while the next one comes.
        Box(Modifier.fillMaxSize()
            .then(if (perPage) Modifier else Modifier.absolutePadding(room.left, room.top, room.right, room.bottom))
            .focusRequester(menu.below).focusGroup()) {
            CompositionLocalProvider(LocalNavigation provides menu, LocalPlacesRoom provides room.takeIf { perPage }, content = content)
        }
        // The places have no plate of their own: the page's colour comes up softly behind them from the edge they stand on.
        val opened = menu.open && style != TvBar.TOP
        val wide by animateDpAsState(if (opened) 300.dp else 80.dp, label = "shade")
        Box(Modifier.align(if (style == TvBar.TOP) Alignment.TopCenter else if (style == TvBar.RIGHT) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft)
            .then(if (style == TvBar.TOP) Modifier.fillMaxWidth().height(76.dp) else Modifier.fillMaxHeight().width(wide))
            .drawBehind {
                // Over a title's picture only a light shade, so that the picture is seen to the very top.
                val bleeds = perPage && style == TvBar.TOP && stack.top is Route.Detail
                val g = if (bleeds) Color.Black else if (classic || !stack.top.own) plain else scene.color()
                // Open, the names lie over the page, which steps further back.
                val shade = listOf(
                    g.copy(alpha = if (bleeds) 0.55f else if (opened) 0.98f else 0.94f),
                    g.copy(alpha = if (bleeds) 0.3f else if (opened) 0.93f else 0.72f), g.copy(alpha = 0f),
                )
                drawRect(
                    when (style) {
                        TvBar.TOP -> Brush.verticalGradient(shade)
                        TvBar.LEFT -> Brush.horizontalGradient(shade)
                        TvBar.RIGHT -> Brush.horizontalGradient(shade.reversed())
                    },
                )
            })
        val position = when (style) {
            TvBar.TOP -> Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)
            TvBar.RIGHT -> Modifier.align(AbsoluteAlignment.CenterRight).absolutePadding(right = 10.dp, top = 8.dp, bottom = 8.dp)
            TvBar.LEFT -> Modifier.align(AbsoluteAlignment.CenterLeft).absolutePadding(left = 10.dp, top = 8.dp, bottom = 8.dp)
        }
        NavigationBar(stack, menu, style, position, onOpen)
    }
}
