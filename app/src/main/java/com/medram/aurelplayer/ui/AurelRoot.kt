package com.medram.aurelplayer.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.material3.Surface
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.ui.looks.TvNavigation
import com.medram.aurelplayer.ui.theme.LocalAppParts
import com.medram.aurelplayer.core.AppParts.Side
import com.medram.aurelplayer.core.AppParts.Names
import com.medram.aurelplayer.core.AppParts.BarGround
import com.medram.aurelplayer.core.AppParts.Bar
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import com.medram.aurelplayer.player.PlayerIcons
import android.app.ActivityOptions
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.ui.screens.CastChoice
import com.medram.aurelplayer.ui.screens.DevicePlate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.core.Device
import com.medram.aurelplayer.castReason
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.looks.LookShell
import com.medram.aurelplayer.ui.looks.BarDesignScreen
import com.medram.aurelplayer.ui.looks.LibraryDesignScreen
import com.medram.aurelplayer.ui.looks.PagesDesignScreen
import com.medram.aurelplayer.ui.looks.PlayerDesignScreen
import com.medram.aurelplayer.ui.looks.TitleDesignScreen
import com.medram.aurelplayer.ui.screens.DetailScreen
import com.medram.aurelplayer.ui.screens.DevicesScreen
import com.medram.aurelplayer.ui.screens.DiscoverScreen
import com.medram.aurelplayer.ui.screens.DownloadsScreen
import com.medram.aurelplayer.ui.screens.EditScreen
import com.medram.aurelplayer.ui.screens.FavoritesScreen
import com.medram.aurelplayer.ui.screens.HERE
import com.medram.aurelplayer.ui.screens.HomeRowsScreen
import com.medram.aurelplayer.ui.screens.HomeScreen
import com.medram.aurelplayer.ui.screens.IdentifyScreen
import com.medram.aurelplayer.ui.screens.JellyfinScreen
import com.medram.aurelplayer.ui.screens.LibrariesScreen
import com.medram.aurelplayer.ui.screens.LibraryScreen
import com.medram.aurelplayer.ui.screens.ListingScreen
import com.medram.aurelplayer.ui.screens.LoginScreen
import com.medram.aurelplayer.ui.screens.PersonScreen
import com.medram.aurelplayer.ui.screens.PicturesScreen
import com.medram.aurelplayer.ui.screens.PlaylistScreen
import com.medram.aurelplayer.ui.screens.RemoteScreen
import com.medram.aurelplayer.ui.screens.ReleasesScreen
import com.medram.aurelplayer.ui.screens.RequestsScreen
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.screens.SearchScreen
import com.medram.aurelplayer.ui.screens.ServerScreen
import com.medram.aurelplayer.ui.screens.SettingsPartScreen
import com.medram.aurelplayer.ui.screens.SettingsScreen
import com.medram.aurelplayer.ui.screens.SubtitlesScreen
import com.medram.aurelplayer.ui.screens.TogetherScreen
import com.medram.aurelplayer.ui.screens.WishScreen
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.update.UpdateEntry
import com.medram.aurelplayer.update.UpdateTop
import com.medram.aurelplayer.update.moving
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
    openRemote: Route.Remote? = null, onRemoteOpened: () -> Unit = {},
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
    LaunchedEffect(openRemote) {
        val remote = openRemote ?: return@LaunchedEffect
        if (stack.top != remote) stack.push(remote)
        onRemoteOpened()
    }
    LaunchedEffect(openTitle) {
        val title = openTitle ?: return@LaunchedEffect
        // Another library does not know this id.
        if (title.server != null && !title.server.equals(session?.serverId, ignoreCase = true)) Toast.makeText(ctx, R.string.watch_elsewhere, Toast.LENGTH_LONG).show()
        else Route.Detail(title.item.toString()).let { if (stack.top != it) stack.push(it) }
        onTitleOpened()
    }
    val look = LocalLook.current
    val castScope = rememberCoroutineScope()
    var retry by remember { mutableStateOf<((Device, Boolean) -> Unit)?>(null) }
    var failedDevice by remember { mutableStateOf<Device?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    retry?.let { again ->
        PlateDialog({ retry = null }) { DevicePlate(failure, sending, initial = failedDevice, onPick = again) }
    }
    val actions = remember(stack, look) {
        fun play(item: Item, fromStart: Boolean = false, episodes: Int = 0, queue: List<Item> = emptyList(), picks: Picks = Picks(), startMs: Long? = null) {
            val from = startMs ?: if (fromStart) 0 else item.positionMs
            if (ctx.app.gathering.play(item, from, queue.map { it.id })) return
            val destination = ctx.app.elsewhere.target.value
            if (destination != null) {
                fun sendTo(device: Device, compatible: Boolean) {
                    sending = true
                    castScope.launch {
                        try {
                            val series = item.seriesId
                            val ids = if (queue.isNotEmpty()) queue.map { it.id } else if (episodes > 0 && series != null) {
                                val all = ctx.app.client.episodes(series, null).map { it.id }
                                val index = all.indexOf(item.id)
                                if (index < 0) listOf(item.id) else all.drop(index).take(episodes)
                            } else listOf(item.id)
                            val first = ids.indexOf(item.id).coerceAtLeast(0)
                            ctx.app.elsewhere.play(device, item, Order.Play(ids, first, from, picks), compatible)
                            retry = null
                        }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) {
                            ctx.app.elsewhere.disconnect()
                            failedDevice = device
                            failure = ctx.getString(e.castReason())
                            retry = ::sendTo
                        } finally { sending = false }
                    }
                }
                sendTo(destination, false)
                return
            }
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
    com.medram.aurelplayer.ui.screens.ConnectedPages(stack) {
        if (look != Look.CLASSIC) LookShell(stack, actions, saved, openUpdate, onUpdateOpened)
        else ClassicShell(stack, actions, saved, openUpdate, onUpdateOpened)
    }
}

@Composable
internal fun androidx.compose.foundation.layout.BoxScope.HomeCast(stack: BackStack) {
    if (stack.top != Route.Home || television() || LocalSample.current || LocalAppParts.current.glassBar(LocalLook.current)) return
    CastButton(Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.statusBars)
        .padding(horizontal = 10.dp, vertical = 6.dp).background(Color.Black.copy(alpha = 0.48f), CircleShape))
}

@Composable
internal fun CastButton(modifier: Modifier = Modifier, ink: Color = Color.White) {
    if (LocalSample.current) {
        Box(modifier, contentAlignment = Alignment.Center) { Icon(PlayerIcons.Cast, null, tint = ink) }
        return
    }
    val ctx = LocalContext.current
    var castChoice by remember { mutableStateOf(false) }
    val castTarget by ctx.app.elsewhere.target.collectAsState()
    val showing by ctx.app.casting.now.collectAsState()
    val connected = castTarget != null || showing != null
    IconButton(onClick = { castChoice = true }, modifier = modifier) {
        Icon(if (connected) PlayerIcons.CastConnected else PlayerIcons.Cast, stringResource(R.string.devices), tint = ink)
    }
    if (castChoice) CastChoice { castChoice = false }
}

/** The frame around every page of the classic look: its places below on a phone, beside the page on a television. */
@Composable
internal fun ClassicShell(stack: BackStack, actions: Actions, saved: SaveableStateHolder, openUpdate: Boolean, onUpdateOpened: () -> Unit) {
    val updater = LocalContext.current.app.updater
    val tv = television()
    val rail = remember { FocusRequester() }
    var onRail by remember { mutableStateOf(false) }
    // However far the remote has gone into a page, one Back brings it to the places, and from there on out.
    BackHandler(enabled = tv && stack.entries.size == 1 && !onRail) { rail.requestFocus() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val page = Aurel.bg
        Footed(stack, { page }, bar = !tv, strips = {
            AwayBar()
            com.medram.aurelplayer.MiniPlayer()
            ElsewhereBar(stack.top, stack::push)
            GroupBar(stack.top, stack::push)
        }) {
            UpdateTop(updater, shown = !tv && stack.entries.size == 1, ground = { page }, modifier = Modifier.fillMaxSize()) { BesidePlaces(stack, tv, true, rail, { onRail = it }) {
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
                        RemotePage(stack, d, route) {
                            if (tv || !LocalAppParts.current.living) PageOf(route, stack, actions)
                            else ClassicCardMenu(actions) { PageOf(route, stack, actions) }
                        }
                    }
                }
                UpdatePrompts(updater, openUpdate, onUpdateOpened)
            }
                HomeCast(stack)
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
        Route.Looks -> PagesDesignScreen(back, stack)
        Route.BarLooks -> BarDesignScreen(back, stack)
        Route.LibraryLooks -> LibraryDesignScreen(back, stack)
        Route.TitleLooks -> TitleDesignScreen(back, stack)
        Route.PlayerLooks -> PlayerDesignScreen(back, stack)
        Route.HomeRows -> HomeRowsScreen(back)
        Route.Devices -> DevicesScreen(actions, onBack = back)
        Route.Together -> TogetherScreen(onBack = back)
        Route.Downloads -> DownloadsScreen(actions, onBack = back)
        Route.Discover -> DiscoverScreen(actions, onBack = back)
        Route.Requests -> RequestsScreen(actions, onBack = back)
        Route.Server -> ServerScreen(actions, onBack = back)
        is Route.Wish -> WishScreen(route, actions, onHere = { stack.swap(route, Route.Detail(it.toString())) }, onBack = back)
        is Route.Releases -> ReleasesScreen(route, actions, onBack = back)
        is Route.Remote -> RemoteScreen(route.id, route.name, actions, onBack = back)
        is Route.Library -> if (route.id == HERE.toString()) DownloadsScreen(actions, onBack = back) else LibraryScreen(route.id, route.name, actions, onBack = back)
        is Route.Detail -> DetailScreen(route.id, route.season, actions, onBack = back)
        is Route.Playlist -> PlaylistScreen(route.id, route.name, actions, onBack = back)
        is Route.Person -> PersonScreen(route.id, route.name, actions, onBack = back)
        is Route.Subtitles -> SubtitlesScreen(route.id, route.name, onBack = back)
        is Route.Edit -> EditScreen(route.id, route.name, onBack = back)
        is Route.Pictures -> PicturesScreen(route.id, route.name, onBack = back)
        is Route.Identify -> IdentifyScreen(route.id, route.name, onBack = back)
        Route.Jellyfin -> JellyfinScreen(actions, onBack = back)
        is Route.Listing -> ListingScreen(route.name, route.studio, actions, onBack = back)
    }
}

/** The page of a television with the app's places at the side that was chosen for them. A bar that floats at the foot lies over the page. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BesidePlaces(stack: BackStack, tv: Boolean, shown: Boolean, enter: FocusRequester, onOpen: (Boolean) -> Unit, page: @Composable () -> Unit) {
    if (!tv) return page()
    val parts = LocalAppParts.current
    val style = parts.tvBar
    if (shown && style != null) return TvNavigation(stack, style, enter, onOpen, page)
    val side = parts.barSide
    val scale = parts.barScale / 100f
    val floats = parts.bar == Bar.FLOAT
    val over = shown && floats && side == Side.BOTTOM
    val across = side == Side.TOP || side == Side.BOTTOM
    // Along the side of the page, or as high as one of its places.
    val thick = if (across) 66.dp * scale + (if (floats) 12.dp else 0.dp) else 100.dp * scale + (if (floats) 16.dp else 0.dp)
    val away = if (over) parts.barLift.dp else 0.dp
    val room = if (shown) thick + 10.dp else 0.dp
    var tall by remember { mutableIntStateOf(0) }
    val foot = if (over) room + away else 0.dp
    val usual = LocalBringIntoViewSpec.current
    val hidden = with(LocalDensity.current) { foot.toPx() }
    // What the remote goes to is scrolled clear of the bar. Rows are wider than the page is high, and nothing covers their ends.
    val clear = remember(usual, hidden, tall) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                usual.calculateScrollDistance(offset, size, if (containerSize <= tall) containerSize - hidden else containerSize)
        }
    }
    Box(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = 20.dp, bottom = if (over) 0.dp else 20.dp)) {
        Box(
            Modifier.fillMaxSize().padding(
                start = if (side == Side.START) room else 0.dp, end = if (side == Side.END) room else 0.dp,
                top = if (side == Side.TOP) room else 0.dp, bottom = if (side == Side.BOTTOM && !over) room else 0.dp,
            ).onSizeChanged { tall = it.height },
        ) {
            CompositionLocalProvider(LocalFoot provides foot, LocalBringIntoViewSpec provides clear, content = page)
        }
        if (shown) Box(
            when (side) {
                Side.START -> Modifier.align(Alignment.CenterStart).width(thick).fillMaxHeight()
                Side.END -> Modifier.align(Alignment.CenterEnd).width(thick).fillMaxHeight()
                Side.TOP -> Modifier.align(Alignment.TopCenter).height(thick).fillMaxWidth()
                // The page goes on behind the bar, so nothing of it counts as above.
                Side.BOTTOM -> Modifier.align(Alignment.BottomCenter).padding(bottom = away).height(thick).fillMaxWidth()
                    .onKeyEvent { over && it.key == Key.DirectionUp && it.type == KeyEventType.KeyDown && stack.toPage() }
            },
            contentAlignment = Alignment.Center,
        ) { TelevisionRail(stack, enter, onOpen) }
    }
}

/**
 * The places at the side of a television's page. The remote enters at the open one by going towards them, never by going
 * along the page, and [onOpen] tells whether it is there.
 */
@Composable
internal fun TelevisionRail(stack: BackStack, enter: FocusRequester = remember { FocusRequester() }, onOpen: (Boolean) -> Unit = {}) {
    // A page that was opened from here gets the remote back when it returns; the rail has it only when the app starts.
    val returning = remember { stack.returning }
    DisposableEffect(Unit) { onDispose { onOpen(false) } }
    val parts = LocalAppParts.current
    val across = parts.barSide == Side.TOP || parts.barSide == Side.BOTTOM
    val floats = parts.bar == Bar.FLOAT
    val shape = RoundedCornerShape(14.dp)
    fun along(way: FocusDirection) = if (across) way == FocusDirection.Left || way == FocusDirection.Right else way == FocusDirection.Up || way == FocusDirection.Down
    val whole = (if (floats) Modifier.floating(parts.under(), shape, Aurel.bg).padding(if (across) PaddingValues(horizontal = 14.dp, vertical = 6.dp) else PaddingValues(8.dp)) else Modifier)
        .testTag("rail").onFocusChanged { onOpen(it.hasFocus) }.focusProperties {
            onEnter = { if (along(requestedFocusDirection)) cancelFocusChange() else enter.requestFocus() }
            onExit = { if (along(requestedFocusDirection)) cancelFocusChange() }
        }.focusGroup()
    val places = @Composable { each: Modifier ->
        @Composable
        fun item(route: Route, icon: ImageVector, label: Int) = RailItem(stack, route, icon, label, if (stack.tab == route) each.focusRequester(enter) else each, start = !returning)
        UpdateEntry(LocalContext.current.app.updater) { notice, open -> RailUpdate(notice.short, notice.progress?.let { notice.moving() }, each, open) }
        item(Route.Home, AurelIcons.Home, R.string.tab_home)
        item(Route.Search, AurelIcons.Search, R.string.tab_search)
        item(Route.Libraries, AurelIcons.Library, R.string.tab_library)
        item(Route.Settings, AurelIcons.Settings, R.string.tab_settings)
    }
    val scale = parts.barScale / 100f
    if (across) Row(
        whole.fillMaxHeight().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) { places(Modifier.width(112.dp * scale).fillMaxHeight()) }
    else Column(
        whole.fillMaxWidth().then(if (parts.bar == Bar.FLOAT) Modifier.fillMaxHeight() else Modifier), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        // Larger ones share the height that there is.
    ) { places(Modifier.fillMaxWidth().weight(1f, fill = false).height(76.dp * scale)) }
}

@Composable
private fun railLetters() = MaterialTheme.typography.labelMedium.let { it.copy(fontSize = it.fontSize * (LocalAppParts.current.barScale / 100f), lineHeight = it.lineHeight * (LocalAppParts.current.barScale / 100f)) }

@Composable
private fun RailItem(stack: BackStack, route: Route, icon: ImageVector, label: Int, modifier: Modifier, start: Boolean) {
    val parts = LocalAppParts.current
    val selected = stack.tab == route
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    // On a white bar everything is the other way round.
    val white = parts.bar == Bar.FLOAT && parts.under() == BarGround.WHITE
    val strong = if (white) Color.Black else Aurel.text
    val ink = if (focused) (if (white) Color.White else Color.Black) else if (selected) strong else if (white) Color.Black.copy(alpha = 0.6f) else Aurel.muted
    val named = when (parts.names(Look.CLASSIC)) { Names.ALL -> true; Names.OPEN -> selected || focused; Names.NONE -> false }
    val name = stringResource(label)
    Column(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(if (focused) strong else if (selected) strong.copy(alpha = 0.12f) else Color.Transparent)
            .tvFocus(initial = selected && start, ring = false)
            .selectable(selected, touches, indication = null, role = Role.Tab) { if (!selected) stack.selectTab(route) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, if (named) null else name, tint = ink, modifier = Modifier.size(24.dp * (parts.barScale / 100f)))
        if (named) Text(name, style = railLetters(), color = ink, maxLines = 1)
    }
}

/** An update on top of the places, filled as far as it has been downloaded. */
@Composable
private fun RailUpdate(text: String, progress: Float?, modifier: Modifier, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val ink = if (focused) Color.Black else Aurel.text
    val fill = if (focused) Color(0xFFC9C9CE) else Aurel.text.copy(alpha = 0.2f)
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (focused) Color.White else Aurel.card2)
            .drawBehind { if (progress != null) drawRect(fill, Offset(0f, size.height * (1f - progress)), size) }
            .tvFocus(ring = false).clickable(touches, indication = null, role = Role.Button, onClick = onClick).padding(horizontal = 6.dp).testTag("update"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(PlayerIcons.Download, null, tint = ink)
        Text(text, style = railLetters(), color = ink, maxLines = 2, textAlign = TextAlign.Center)
    }
}

internal class CardMenu {
    var held by mutableStateOf<Item?>(null)
    val changes = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

internal val LocalCardMenu = androidx.compose.runtime.compositionLocalOf<CardMenu?> { null }

@Composable
private fun ClassicCardMenu(actions: Actions, content: @Composable () -> Unit) {
    val menu = remember { CardMenu() }
    CompositionLocalProvider(LocalCardMenu provides menu, content = content)
    menu.held?.let { item ->
        com.medram.aurelplayer.ui.looks.TitleMenu(item, actions, onChanged = { menu.changes.tryEmit(Unit) }) {
            menu.held = null
        }
    }
}
