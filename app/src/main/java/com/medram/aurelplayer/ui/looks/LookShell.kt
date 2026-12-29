package com.medram.aurelplayer.ui.looks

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
    // The index's home lies on what the scene draws, which goes on behind the places of a television.
    val staged = look == Look.INDEX
    LaunchedEffect(Unit) { updater.checkIfDue() }
    CompositionLocalProvider(com.medram.aurelplayer.ui.LocalStart provides actions::start) { LookFrame(stack, scene, strips = {
        AwayBar()
        MiniPlayer()
        ElsewhereBar(stack.top, stack::push)
        GroupBar(stack.top, stack::push)
    }) {
        Pages(stack, actions, saved, bare = { staged && it == Route.Home })
        UpdatePrompts(updater, openUpdate, onUpdateOpened)
    } }
}

/** The editor supplies sample data and omits live playback and update prompts. */
@Composable
internal fun LookFrame(stack: BackStack, scene: Scene, strips: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    val look = LocalLook.current
    val tv = television()
    val stage = look.ground
    val plain = Aurel.bg
    val ground = { if (!stack.top.own) plain else if (look == Look.INDEX) scene.color() else stage }
    Box(Modifier.fillMaxSize().background(stage)) {
        if (look == Look.INDEX) SceneGround(scene)
        Footed(stack, ground, bar = !tv, strips = strips) {
            UpdateTop(LocalContext.current.app.updater, shown = !tv && !LocalSample.current && stack.entries.size == 1,
                ground = ground, modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalScene provides scene) {
                    scene.behind?.takeIf { look == Look.INDEX && stack.top == Route.Home }?.invoke()
                    WithNavigation(stack, content)
                }
                if (look != Look.WALL) HomeCast(stack)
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

@Composable
internal fun WithNavigation(stack: BackStack, content: @Composable () -> Unit) {
    if (!television()) return content()
    TvNavigation(stack, LocalAppParts.current.tvBar, content = content)
}

/** Reserve only the collapsed footprint. Opening the side labels never moves the page. */
@Composable
internal fun TvNavigation(
    stack: BackStack, style: TvBar, enter: FocusRequester = remember { FocusRequester() },
    onOpen: (Boolean) -> Unit = {}, content: @Composable () -> Unit,
) {
    val menu = remember(enter, style) { TvMenu(enter, style) }
    val sample = LocalSample.current
    val classic = LocalLook.current == Look.CLASSIC
    val side = style == TvBar.SIDE
    val top = style == TvBar.TOP
    val height = 34.dp
    val foot = when (style) { TvBar.FLOATING -> height + 24.dp; TvBar.WORDS -> FOOT_WORDS + 10.dp; TvBar.PICTURES -> FOOT_PICTURES + 4.dp; else -> null }
    val gutter = if (classic) 16.dp else 0.dp
    BackHandler(!classic && !sample && !menu.open) { enter.requestFocus() }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent {
        !sample && it.type == KeyEventType.KeyDown && it.key == Key.Menu && enter.requestFocus()
    }) {
        Box(Modifier.fillMaxSize().padding(
            start = if (side) height + 22.dp else gutter,
            end = gutter,
            top = if (top) height + 10.dp else gutter,
            bottom = foot ?: gutter,
        ).focusRequester(menu.below).focusGroup()) {
            CompositionLocalProvider(LocalNavigation provides menu, content = content)
        }
        val position = when (style) {
            TvBar.TOP -> Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)
            TvBar.SIDE -> Modifier.align(Alignment.CenterStart).padding(start = 8.dp, top = 8.dp, bottom = 8.dp)
            TvBar.FLOATING -> Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
            TvBar.WORDS -> Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
            TvBar.PICTURES -> Modifier.align(Alignment.BottomCenter)
        }
        if (style == TvBar.WORDS || style == TvBar.PICTURES) FootPlaces(stack, menu, style, position, onOpen) else NavigationBar(stack, menu, style, position, onOpen)
    }
}
