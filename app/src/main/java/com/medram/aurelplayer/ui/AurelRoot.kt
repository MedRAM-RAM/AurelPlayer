package com.medram.aurelplayer.ui

import android.app.ActivityOptions
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.AwayBar
import com.medram.aurelplayer.ElsewhereBar
import com.medram.aurelplayer.GroupBar
import com.medram.aurelplayer.PlayerActivity
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.looks.LookShell
import com.medram.aurelplayer.ui.looks.LooksScreen
import com.medram.aurelplayer.ui.looks.PlayerDesignScreen
import com.medram.aurelplayer.ui.screens.DetailScreen
import com.medram.aurelplayer.ui.screens.DevicesScreen
import com.medram.aurelplayer.ui.screens.DiscoverScreen
import com.medram.aurelplayer.ui.screens.DownloadsScreen
import com.medram.aurelplayer.ui.screens.FavoritesScreen
import com.medram.aurelplayer.ui.screens.HERE
import com.medram.aurelplayer.ui.screens.HomeRowsScreen
import com.medram.aurelplayer.ui.screens.HomeScreen
import com.medram.aurelplayer.ui.screens.LibrariesScreen
import com.medram.aurelplayer.ui.screens.LibraryScreen
import com.medram.aurelplayer.ui.screens.ListingScreen
import com.medram.aurelplayer.ui.screens.LoginScreen
import com.medram.aurelplayer.ui.screens.PersonScreen
import com.medram.aurelplayer.ui.screens.PlaylistScreen
import com.medram.aurelplayer.ui.screens.RemoteScreen
import com.medram.aurelplayer.ui.screens.RequestsScreen
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.screens.SearchScreen
import com.medram.aurelplayer.ui.screens.ServerScreen
import com.medram.aurelplayer.ui.screens.SettingsPartScreen
import com.medram.aurelplayer.ui.screens.SettingsScreen
import com.medram.aurelplayer.ui.screens.TogetherScreen
import com.medram.aurelplayer.ui.screens.WishScreen
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.update.UpdateBar
import com.medram.aurelplayer.update.UpdatePrompts
import java.util.UUID

/** Opens an item: playable ones go to its page too, playback starts from the page's button. */
class Actions(
    val open: (Item) -> Unit, val play: (Item, Boolean) -> Unit, val library: (String, String) -> Unit,
    /** Opens one of the app's own pages on top of this one. */
    val go: (Route) -> Unit = {},
    /** Plays an episode and the ones after it, that many in all, and stops. */
    val playSeveral: (Item, Int) -> Unit = { item, _ -> play(item, false) },
    /** Plays the file and the tracks picked for a title. */
    val playPicked: (Item, Picks) -> Unit = { item, _ -> play(item, false) },
    /** Plays titles one after the other, beginning with the second argument. */
    val playAll: (List<Item>, Item) -> Unit = { _, item -> play(item, false) },
    /** Plays a title from a place in it, with the file and the tracks it had elsewhere. */
    val playFrom: (Item, Long, Picks) -> Unit = { item, _, _ -> play(item, false) },
)

/** A title of the library on [server], or of the one that is signed in when none is named. */
data class Titled(val item: UUID, val server: String? = null)

@Composable
fun AurelRoot(
    openUpdate: Boolean = false, onUpdateOpened: () -> Unit = {}, openDownloads: Boolean = false, onDownloadsOpened: () -> Unit = {},
    /** A title another app or a note asks for. */
    openTitle: Titled? = null, onTitleOpened: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val session by ctx.app.settings.session.collectAsState(initial = ctx.app.client.session)
    val choosing by ctx.app.accounts.choosing.collectAsState()
    if (session == null || choosing) {
        LoginScreen()
        return
    }
    val tv = television()
    val stack = rememberBackStack()
    // Every page on the stack keeps its scroll positions and choices while a page above it is open.
    val saved = rememberSaveableStateHolder()
    val keys = remember { mutableSetOf<String>() }
    val live = stack.entries.mapIndexed { i, r -> "$i:$r" }
    LaunchedEffect(live) {
        (keys - live.toSet()).forEach(saved::removeState)
        keys.retainAll(live.toSet())
        keys.addAll(live)
    }
    BackHandler(enabled = stack.entries.size > 1 || stack.tab != Route.Home) { if (!stack.pop()) stack.selectTab(Route.Home) }
    LaunchedEffect(stack) {
        // Another device turns this one to a page. The four places replace whatever is open, a title lies on top of it.
        ctx.app.receiver.pages.collect { if (it is Route.Detail || it is Route.Playlist || it is Route.Person || it is Route.Library) stack.push(it) else stack.selectTab(it) }
    }
    LaunchedEffect(openDownloads) {
        if (!openDownloads) return@LaunchedEffect
        if (stack.top != Route.Downloads) stack.push(Route.Downloads)
        onDownloadsOpened()
    }
    LaunchedEffect(openTitle) {
        val title = openTitle ?: return@LaunchedEffect
        // Another library does not know this id.
        if (title.server != null && !title.server.equals(session?.serverId, ignoreCase = true)) Toast.makeText(ctx, R.string.watch_elsewhere, Toast.LENGTH_LONG).show()
        else Route.Detail(title.item.toString()).let { if (stack.top != it) stack.push(it) }
        onTitleOpened()
    }
    val look = LocalLook.current
    val actions = remember(stack, look) {
        fun play(item: Item, fromStart: Boolean = false, episodes: Int = 0, queue: List<Item> = emptyList(), picks: Picks = Picks(), startMs: Long? = null) {
            val from = startMs ?: if (fromStart) 0 else item.positionMs
            if (ctx.app.gathering.play(item, from, queue.map { it.id })) return
            // The player opens on the picture already behind the title, so a fade joins the two pages.
            val fade = if (look == Look.CLASSIC) null else ActivityOptions.makeCustomAnimation(ctx, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()
            ctx.startActivity(PlayerActivity.intent(ctx, item, fromStart, episodes, queue.map { it.id }, picks, startMs), fade)
        }
        Actions(
            open = {
                ScreenCache.seed("item:${it.id}", it)
                stack.push(it.route())
            },
            play = { item, fromStart -> play(item, fromStart) },
            library = { id, name -> stack.push(Route.Library(id, name)) },
            go = stack::push,
            playSeveral = { item, episodes -> play(item, episodes = episodes) },
            playPicked = { item, picks -> play(item, picks = picks) },
            playAll = { items, first -> play(first, queue = items) },
            playFrom = { item, startMs, picks -> play(item, picks = picks, startMs = startMs) },
        )
    }
    if (look != Look.CLASSIC) {
        LookShell(stack, actions, saved, openUpdate, onUpdateOpened)
        return
    }
    ClassicShell(stack, actions, saved, openUpdate, onUpdateOpened)
}

/** The frame around every page of the classic look: the four places below on a phone, beside the page on a television. */
@Composable
internal fun ClassicShell(stack: BackStack, actions: Actions, saved: SaveableStateHolder, openUpdate: Boolean, onUpdateOpened: () -> Unit) {
    val updater = LocalContext.current.app.updater
    val tv = television()
    val rail = remember { FocusRequester() }
    var onRail by remember { mutableStateOf(false) }
    // However far the remote has gone into a page, one Back brings it to the four places, and from there on out.
    BackHandler(enabled = tv && stack.entries.size == 1 && !onRail) { rail.requestFocus() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column {
                AwayBar()
                com.medram.aurelplayer.MiniPlayer()
                ElsewhereBar(stack.top, stack::push)
                GroupBar(stack.top, stack::push)
                if (!tv) TabBar {
                    Tab(stack, Route.Home, AurelIcons.Home, R.string.tab_home)
                    Tab(stack, Route.Search, AurelIcons.Search, R.string.tab_search)
                    Tab(stack, Route.Favorites, AurelIcons.Favorite, R.string.tab_favorites)
                    Tab(stack, Route.Settings, AurelIcons.Settings, R.string.tab_settings)
                }
            }
        },
    ) { pad ->
        Row(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())
            .then(if (tv) Modifier.padding(horizontal = 32.dp, vertical = 20.dp) else Modifier)) {
            if (tv && stack.entries.size == 1) TelevisionRail(stack, rail) { onRail = it }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                LaunchedEffect(Unit) { updater.checkIfDue() }
                val depth = stack.entries.size
                AnimatedContent(
                    targetState = depth to stack.top,
                    transitionSpec = {
                        val forward = targetState.first > initialState.first
                        val shift = if (forward) 0.06f else -0.06f
                        (fadeIn(tween(200, delayMillis = 40)) + slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { (it * shift).toInt() }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -(it * shift).toInt() })
                    },
                    contentKey = { (d, r) -> "${d - 1}:$r" },
                    label = "nav",
                ) { (d, route) ->
                    saved.SaveableStateProvider("${d - 1}:$route") {
                        RemotePage(stack, d, route) { PageOf(route, stack, actions) }
                    }
                }
                UpdateBar(updater, Modifier.align(Alignment.BottomCenter))
                UpdatePrompts(updater, openUpdate, onUpdateOpened)
            }
        }
    }
}

@Composable
internal fun PageOf(route: Route, stack: BackStack, actions: Actions) {
    val back: () -> Unit = { stack.pop() }
    // A tab has nothing to go back to; the same page opened from another one does.
    val backIfPushed = remember(route) { back.takeIf { stack.entries.size > 1 && stack.tab != route } }
    when (route) {
        Route.Home -> HomeScreen(actions)
        Route.Search -> SearchScreen(actions, backIfPushed)
        Route.Favorites -> FavoritesScreen(actions, backIfPushed)
        Route.Settings -> SettingsScreen(actions, backIfPushed)
        Route.Libraries -> LibrariesScreen(actions, backIfPushed)
        is Route.SettingsPage -> SettingsPartScreen(route.part, actions, back)
        Route.Looks -> LooksScreen(back)
        Route.PlayerLooks -> PlayerDesignScreen(back)
        Route.HomeRows -> HomeRowsScreen(back)
        Route.Devices -> DevicesScreen(actions, onBack = back)
        Route.Together -> TogetherScreen(onBack = back)
        Route.Downloads -> DownloadsScreen(actions, onBack = back)
        Route.Discover -> DiscoverScreen(actions, onBack = back)
        Route.Requests -> RequestsScreen(actions, onBack = back)
        Route.Server -> ServerScreen(actions, onBack = back)
        is Route.Wish -> WishScreen(route, actions, onHere = { stack.swap(route, Route.Detail(it.toString())) }, onBack = back)
        is Route.Remote -> RemoteScreen(route.id, route.name, actions, onBack = back)
        is Route.Library -> if (route.id == HERE.toString()) DownloadsScreen(actions, onBack = back) else LibraryScreen(route.id, route.name, actions, onBack = back)
        is Route.Detail -> DetailScreen(route.id, route.season, actions, onBack = back)
        is Route.Playlist -> PlaylistScreen(route.id, route.name, actions, onBack = back)
        is Route.Person -> PersonScreen(route.id, route.name, actions, onBack = back)
        is Route.Listing -> ListingScreen(route.name, route.studio, actions, onBack = back)
    }
}

/**
 * The four places beside a television's page. The remote enters at the open one by going towards them, never by going up
 * or down in the page, and [onOpen] tells whether it is there.
 */
@Composable
internal fun TelevisionRail(stack: BackStack, enter: FocusRequester = remember { FocusRequester() }, onOpen: (Boolean) -> Unit = {}) {
    // A page that was opened from here gets the remote back when it returns; the rail has it only when the app starts.
    val returning = remember { stack.returning }
    DisposableEffect(Unit) { onDispose { onOpen(false) } }
    Column(
        Modifier.width(110.dp).fillMaxHeight().padding(end = 10.dp).onFocusChanged { onOpen(it.hasFocus) }.focusProperties {
            onEnter = { if (upOrDown(requestedFocusDirection)) cancelFocusChange() else enter.requestFocus() }
            onExit = { if (upOrDown(requestedFocusDirection)) cancelFocusChange() }
        }.focusGroup(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        @Composable
        fun item(route: Route, icon: ImageVector, label: Int) = RailItem(stack, route, icon, label, if (stack.tab == route) Modifier.focusRequester(enter) else Modifier, start = !returning)
        item(Route.Home, AurelIcons.Home, R.string.tab_home)
        item(Route.Search, AurelIcons.Search, R.string.tab_search)
        item(Route.Favorites, AurelIcons.Favorite, R.string.tab_favorites)
        item(Route.Settings, AurelIcons.Settings, R.string.tab_settings)
    }
}

private fun upOrDown(way: FocusDirection) = way == FocusDirection.Up || way == FocusDirection.Down

@Composable
private fun RailItem(stack: BackStack, route: Route, icon: ImageVector, label: Int, modifier: Modifier, start: Boolean) {
    val selected = stack.tab == route
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val ink = if (focused) Color.Black else if (selected) Aurel.text else Aurel.muted
    Column(
        modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(12.dp))
            .background(if (focused) Color.White else if (selected) Aurel.card2 else Aurel.bg)
            .tvFocus(initial = selected && start, ring = false)
            .selectable(selected, touches, indication = null, role = Role.Tab) { if (!selected) stack.selectTab(route) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, tint = ink)
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
    }
}

/** A flat bar on the canvas colour with a hairline on top; no pill, no tint. */
@Composable
private fun TabBar(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxWidth().background(Aurel.bg).windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Aurel.line))
        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** Icon and name; the open tab is white and a touch larger, the others muted. Tapping it again goes back to its top. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.Tab(stack: BackStack, route: Route, icon: ImageVector, label: Int) {
    val selected = stack.tab == route
    val tint by animateColorAsState(if (selected) Aurel.text else Aurel.dim, tween(180), label = "tab tint")
    val scale by animateFloatAsState(if (selected) 1.08f else 1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow), label = "tab scale")
    androidx.compose.foundation.layout.Column(
        Modifier.weight(1f).fillMaxHeight()
            .selectable(selected, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) {
                if (selected) { while (stack.pop()) Unit } else stack.selectTab(route)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp).graphicsLayer { scaleX = scale; scaleY = scale })
        Text(
            stringResource(label), color = tint, style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
