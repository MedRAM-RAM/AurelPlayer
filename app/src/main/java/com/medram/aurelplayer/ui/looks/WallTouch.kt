package com.medram.aurelplayer.ui.looks

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.clickable
import com.medram.aurelplayer.ui.floats
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.R as PlayerR
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.components.cardScale
import com.medram.aurelplayer.update.LocalTopTaken
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.rememberTitleToggle
import kotlin.math.roundToInt

private val GAP = 3.dp

/**
 * Home on an upright screen: the titles to go on with fill the top, one at a time, each a whole picture with its logo. Below
 * them the posters without a gap, in as many columns as the screen has room for. The page takes the colour of the picture.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun StageTouch(rows: List<Shelf>, actions: Actions, onHold: (Item) -> Unit, onRefresh: () -> Unit) {
    val resume = rows.find { it.key == "resume" }?.items.orEmpty()
    val tabs = rows.filter { it.key != "resume" }.ifEmpty { rows }
    var key by rememberSaveable { mutableStateOf(tabs.first().key) }
    val shelf = tabs.find { it.key == key } ?: tabs.first()
    var open by rememberSaveable(shelf.key) { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    if (!LocalSample.current) BackHandler(enabled = open != null && pageShown()) { open = null }
    val scale = cardScale()
    val scene = LocalScene.current
    val leads = remember(resume, shelf) { (resume + shelf.items.filter { new -> resume.none { it.id == new.id } }).take(LEADS) }
    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { drawRect(scene.color()) }) {
        val usual = (maxWidth / 132.dp).roundToInt().coerceAtLeast(3)
        val columns = (usual / scale).roundToInt().coerceAtLeast(2)
        val cell = DpSize((maxWidth - GAP * (columns - 1)) / columns, (maxWidth - GAP * (columns - 1)) / columns * 1.5f)
        // The picture leaves the names and a little of the posters in sight below it.
        // On its side a screen is low: the posters need their half.
        val tall = if (maxWidth > maxHeight) (maxHeight * 0.52f).coerceAtLeast(170.dp) else (maxHeight * 0.64f).coerceAtMost(maxHeight - 130.dp).coerceAtLeast(180.dp)
        val lines = remember(shelf, columns) { shelf.slots().chunked(columns) }
        PullToRefreshBox(isRefreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp + LocalFoot.current)) {
                if (leads.isNotEmpty()) item(key = "top") { StageHero(leads, tall, actions, onHold) }
                stickyHeader(key = "tabs") { WallTabs(tabs, shelf.key, list) { key = it } }
                items(lines, key = { shelf.key + it.first().id }, contentType = { "line" }) { line ->
                    WallLine(line, cell, open, { slot -> if (slot is Slot.Title) open = slot.id.takeIf { it != open } else actions.openSlot(slot) }, onHold, actions)
                }
            }
        }
    }
}

/** How many titles take turns at the top. */
private const val LEADS = 6

/** The titles at the top, one screen wide each: swiped through, the picture moving slower than the words over it. */
@Composable
private fun StageHero(leads: List<Item>, height: Dp, actions: Actions, onHold: (Item) -> Unit) {
    val scene = LocalScene.current
    val pager = rememberPagerState { leads.size }
    val words = timeWords()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shown = pageShown()
    val current = leads[pager.currentPage.coerceAtMost(leads.lastIndex)]
    if (shown) SideEffect { scene.show(current, facts(current, words)) }
    Box(Modifier.fillMaxWidth().height(height)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { leads[it].id }) { n ->
            val item = leads[n]
            val going = item.positionMs > 0 && !item.played
            Box(Modifier.fillMaxSize().clipToBounds().combined({ actions.open(item) }) { onHold(item) }.semantics(mergeDescendants = true) { contentDescription = item.seriesName ?: item.name }) {
                AsyncImage(
                    sized(item.picture, 1280), null, Modifier.fillMaxSize().absent(item).graphicsLayer {
                        val off = (pager.currentPage - n) + pager.currentPageOffsetFraction
                        translationX = off * size.width * 0.45f * if (rtl) -1 else 1
                    },
                    contentScale = ContentScale.Crop, alignment = PhotoTop,
                )
                Box(Modifier.fillMaxSize().drawBehind {
                    val g = scene.color()
                    drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.2f to Color.Transparent, 0.42f to g.copy(alpha = 0f), 0.78f to g.copy(alpha = 0.82f), 1f to g))
                })
                Column(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TitleArt(item, 280.dp, 108.dp, align = Alignment.BottomStart, style = MaterialTheme.typography.headlineLarge)
                    val line = item.leftMs?.takeIf { going }?.let(words::left)?.let { left -> listOfNotNull(item.episodeLabel?.let(words::name), left).joinToString(" · ") } ?: facts(item, words)
                    Text(line, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    item.progress?.let { Watched(it, Modifier.width(180.dp), height = 4.dp) }
                }
            }
        }
        if (leads.size > 1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(leads.size) { n ->
                val on by animateFloatAsState(if (n == pager.currentPage) 1f else 0f, tween(200), label = "dot")
                Box(Modifier.size(width = (6 + 10 * on).dp, height = 4.dp).background(Color.White.copy(alpha = 0.34f + 0.66f * on)))
            }
        }
    }
}

/** The rows' names. They stay at the top while the wall scrolls, below the status bar and with the wall's colour behind it. */
@Composable
private fun WallTabs(tabs: List<Shelf>, current: String, list: LazyListState, onPick: (String) -> Unit) {
    // Below an update, and in a sample, the page has no status bar above it.
    val bar = if (LocalTopTaken.current) 0f else WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
    val scene = LocalScene.current
    val names = rememberLazyListState()
    val index = tabs.indexOfFirst { it.key == current }.coerceAtLeast(0)
    LaunchedEffect(index) { names.animateScrollToItem(index, if (index > 0) -160 else 0) }
    fun inset(): Float {
        val top = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 } ?: return bar
        return (bar - (top.offset + top.size)).coerceIn(0f, bar)
    }
    Row(
        Modifier.fillMaxWidth().height(58.dp).graphicsLayer { translationY = inset() }
            .drawBehind { val up = inset(); drawRect(scene.color(), Offset(0f, -up), Size(size.width, size.height + up)) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            Modifier.weight(1f).padding(end = if (LocalSample.current) 0.dp else 56.dp), state = names, contentPadding = PaddingValues(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(tabs, key = { it.key }) { tab ->
                val on = tab.key == current
                val tint by animateColorAsState(if (on) Color.White else Color(0xFFA6A6AE), tween(200), label = "tab")
                Box(
                    Modifier.height(48.dp).tvFocus().selectable(on, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onPick(tab.key) }.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(tab.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp), color = tint, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun WallLine(line: List<Slot>, cell: DpSize, open: String?, onPick: (Slot) -> Unit, onHold: (Item) -> Unit, actions: Actions) {
    val chosen = line.find { it.id == open } as? Slot.Title
    // A closing panel keeps its title until it is gone.
    val last = remember { arrayOfNulls<Item>(1) }
    if (chosen != null) last[0] = chosen.item
    Column {
        Row(Modifier.padding(bottom = GAP), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            line.forEach { slot ->
                WallPoster(slot, cell, chosen = chosen?.let { it.id == slot.id }, onHold = (slot as? Slot.Title)?.let { { onHold(it.item) } }) { onPick(slot) }
            }
        }
        AnimatedVisibility(
            chosen != null, enter = expandVertically(tween(400, easing = Settle), Alignment.Top) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(320, easing = Settle), Alignment.Top) + fadeOut(tween(200)),
        ) { last[0]?.let { WallPanel(it, actions) { chosen?.let(onPick) } } }
    }
}

/** One poster edge to edge. [chosen] is true for the open one, false for its neighbours, null while nothing in the row is open. */
@Composable
private fun WallPoster(slot: Slot, cell: DpSize, chosen: Boolean? = null, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    val item = (slot as? Slot.Title)?.item
    val shown by animateFloatAsState(if (chosen == false) 0.45f else 1f, tween(250), label = "poster")
    // The wall has no gaps and no corners unless they are asked for.
    val corner = 0.dp
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val sunk by animateFloatAsState(if (pressed) 0.95f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press")
    Box(
        Modifier.size(cell).graphicsLayer { scaleX = sunk; scaleY = sunk }.clip(RoundedCornerShape(corner)).background(cardGround).tvFocus(frame = true, corner = corner)
            .combinedClickable(touches, indication = null, role = Role.Button, onLongClick = onHold, onClick = onClick)
            .semantics { contentDescription = item?.name ?: (slot as? Slot.All)?.library?.name.orEmpty(); if (chosen == true) selected = true },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown }) { PosterFace(slot, still = false) }
        item?.progress?.let { Watched(it, Modifier.align(Alignment.BottomStart)) }
        if (chosen == true) Box(Modifier.fillMaxSize().border(3.dp, Color.White, RoundedCornerShape(corner)))
    }
}

private val panelShade = Brush.verticalGradient(0.16f to Color.Transparent, 0.56f to Color.Black.copy(alpha = 0.72f), 1f to Color.Black.copy(alpha = 0.94f))

/** What a tapped poster tells, right under its row: the picture, and the facts. Tapping it opens the page. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WallPanel(item: Item, actions: Actions, close: () -> Unit) {
    val client = LocalContext.current.app.client
    val favorite = rememberTitleToggle(item.id, item.favorite) { client.setFavorite(item.id, it) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(item.id) {
        withFrameNanos { }
        view.bringIntoView()
    }
    Box(Modifier.fillMaxWidth().padding(bottom = GAP).height(318.dp).bringIntoViewRequester(view).background(cardGround)
        .clickable(remember { MutableInteractionSource() }, indication = null) { actions.open(item) }) {
        AsyncImage(sized(item.picture, 1280), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = PhotoTop)
        Box(Modifier.fillMaxSize().drawBehind { drawRect(if (wide) sideShade(Color.Black, size.width, rtl) else panelShade) })
        IconButton(onClick = close, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
            .background(Color.Black.copy(alpha = 0.60f), CircleShape)) {
            Icon(PlayerIcons.Close, stringResource(PlayerR.string.player_close), tint = Color.White)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = if (wide) 28.dp else 18.dp, vertical = 14.dp).widthIn(max = 460.dp)) {
            TitleArt(item, 200.dp, 72.dp, align = Alignment.BottomStart, style = MaterialTheme.typography.headlineSmall)
            Text(
                facts(item, timeWords()), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            item.overview?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp, textDirection = TextDirection.Content),
                    color = Color.White, maxLines = if (wide) 3 else 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HeartToggle(favorite)
                IconAction(PlayerIcons.Details, stringResource(R.string.details)) { actions.open(item) }
            }
        }
    }
}
