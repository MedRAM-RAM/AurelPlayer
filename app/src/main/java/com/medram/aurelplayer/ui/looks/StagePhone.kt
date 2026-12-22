package com.medram.aurelplayer.ui.looks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.DetailBack
import com.medram.aurelplayer.ui.screens.TitlePage
import com.medram.aurelplayer.ui.screens.TitleToggleState
import com.medram.aurelplayer.ui.screens.rememberTitleToggle
import com.medram.aurelplayer.ui.screens.titleSections
import kotlin.math.abs

private val pageShade = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.6f), 0.16f to Color.Transparent, 0.32f to Color.Transparent,
    0.52f to Color.Black.copy(alpha = 0.34f), 0.72f to Color.Black.copy(alpha = 0.88f), 0.86f to Color.Black, 1f to Color.Black,
)

/** Home on a phone: one title to a page, the next one a swipe up. The rows are the words on top; a sideways swipe changes them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StagePhone(rows: List<Shelf>, actions: Actions, onHold: (Item) -> Unit, onRefresh: () -> Unit) {
    var key by rememberSaveable { mutableStateOf(rows.first().key) }
    val index = rows.indexOfFirst { it.key == key }.coerceAtLeast(0)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var pulled by remember { mutableFloatStateOf(0f) }
    val far = with(LocalDensity.current) { 56.dp.toPx() }
    val swipe = rememberDraggableState { pulled += it }
    TallFrame(Modifier.background(Color.Black)) { height ->
        PullToRefreshBox(isRefreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = index, contentKey = { rows.getOrNull(it)?.key }, label = "shelf",
                transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
                modifier = Modifier.fillMaxSize().draggable(
                    swipe, Orientation.Horizontal, onDragStarted = { pulled = 0f },
                    onDragStopped = { speed ->
                        val way = pulled + speed * 0.1f
                        if (abs(way) > far) rows.getOrNull(index + if ((way > 0) == rtl) 1 else -1)?.let { key = it.key }
                    },
                ),
            ) { i ->
                val slots = rows.getOrNull(i)?.slots().orEmpty()
                val pager = rememberPagerState { slots.size }
                Box(Modifier.fillMaxSize()) {
                    VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { slots.getOrNull(it)?.id ?: it }) { page ->
                        slots.getOrNull(page)?.let { PhonePage(it, height, pager, page, actions, onHold) }
                    }
                    if (slots.size > 1) PageMarks(pager, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
                }
            }
        }
        RowNames(rows, index, Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).padding(top = 6.dp)) { key = it }
    }
}

@Composable
private fun PhonePage(slot: Slot, height: Dp, pager: PagerState, page: Int, actions: Actions, onHold: (Item) -> Unit) {
    val item = (slot as? Slot.Title)?.item
    val open: () -> Unit = {
        when (slot) {
            is Slot.Title -> actions.open(slot.item)
            is Slot.All -> actions.library(slot.library.id.toString(), slot.library.name)
            is Slot.Who -> Unit
        }
    }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        val picture = item?.picture ?: (slot as? Slot.All)?.library?.imageUrl
        AsyncImage(
            sized(picture, 1920), null, contentScale = ContentScale.Crop, alignment = if (item?.backdropUrl != null || item == null) Alignment.Center else PhotoTop,
            modifier = Modifier.fillMaxWidth().height(height * 0.76f).graphicsLayer {
                // The picture trails its page a little, which gives the swipe its depth.
                translationY = pager.getOffsetDistanceInPages(page).coerceIn(-1f, 1f) * size.height * 0.22f
            }.combined(open) { item?.let(onHold) },
        )
        Box(Modifier.fillMaxSize().background(pageShade))
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 28.dp).padding(bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (item != null) PhoneTitleBlock(item, actions, open)
            else if (slot is Slot.All) {
                Text(stringResource(R.string.library_all, slot.library.name), style = MaterialTheme.typography.headlineMedium, color = Color.White, textAlign = TextAlign.Center)
                Line(stringResource(R.string.library_all_hint), Modifier.padding(top = 10.dp))
                TextAction(stringResource(R.string.tab_library), open, Modifier.padding(top = 20.dp).width(200.dp), icon = PlayerIcons.Shelves, corner = 14.dp, solid = true)
            }
        }
    }
}

@Composable
private fun PhoneTitleBlock(item: Item, actions: Actions, open: () -> Unit) {
    val client = LocalContext.current.app.client
    val favorite = rememberTitleToggle(item.id, item.favorite) { client.setFavorite(item.id, it) }
    TitleArt(item, 268.dp, 104.dp)
    Line(facts(item, timeWords()), Modifier.padding(top = 16.dp))
    item.overview?.takeIf { it.isNotBlank() }?.let {
        Text(
            it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 25.sp, lineBreak = LineBreak.Paragraph), color = Color.White,
            textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp).widthIn(max = 316.dp),
        )
    }
    Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        HeartToggle(favorite)
        if (item.isPlayable) TextAction(
            stringResource(if (item.progress != null) R.string.shelf_resume else R.string.play), { actions.play(item, false) }, Modifier.width(200.dp),
            icon = PlayerIcons.Play, corner = 14.dp, solid = true, style = MaterialTheme.typography.titleMedium,
        ) else TextAction(stringResource(R.string.details), open, Modifier.width(200.dp), corner = 14.dp, solid = true, style = MaterialTheme.typography.titleMedium)
        IconAction(PlayerIcons.Details, stringResource(R.string.details), open)
    }
    // Always takes its height, so the buttons stay on one line from page to page.
    Box(Modifier.padding(top = 14.dp).width(200.dp).height(3.dp).clip(RoundedCornerShape(2.dp))) {
        item.progress?.let { Watched(it, height = 3.dp) }
    }
}

@Composable
internal fun Line(text: String, modifier: Modifier = Modifier) {
    if (text.isNotEmpty()) Text(
        text, modifier, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = Color.White.copy(alpha = 0.86f),
        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun HeartToggle(state: TitleToggleState) {
    Box(
        Modifier.size(52.dp).toggleable(state.checked, remember { MutableInteractionSource() }, indication = null, role = Role.Checkbox, onValueChange = state.change),
        contentAlignment = Alignment.Center,
    ) { Icon(if (state.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, stringResource(R.string.favorite), tint = Color.White, modifier = Modifier.size(25.dp)) }
}

@Composable
internal fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(24.dp)) }
}

/** The rows' names on one line; the open one in full white. They scroll when a server has many libraries. */
@Composable
private fun RowNames(rows: List<Shelf>, index: Int, modifier: Modifier, onPick: (String) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(index) { list.animateScrollToItem(index.coerceAtLeast(0), scrollOffset = if (index > 0) -260 else 0) }
    LazyRow(modifier, state = list, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.Center) {
        itemsIndexed(rows, key = { _, row -> row.key }) { i, row ->
            val on by animateFloatAsState(if (i == index) 1f else 0.72f, tween(220), label = "name")
            Box(
                Modifier.height(48.dp).selectable(i == index, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onPick(row.key) }.padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    row.name, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp), fontWeight = if (i == index) FontWeight.SemiBold else FontWeight.Medium,
                    color = Color.White, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = on },
                )
            }
        }
    }
}

/** Where the page stands among the first titles of its row. */
@Composable
private fun PageMarks(pager: PagerState, modifier: Modifier) {
    val shown = pager.pageCount.coerceAtMost(9)
    val first = (pager.currentPage - shown / 2).coerceIn(0, pager.pageCount - shown)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(shown) { n ->
            val on = first + n == pager.currentPage
            val tall by animateFloatAsState(if (on) 26f else 10f, tween(300, easing = Settle), label = "mark")
            Box(Modifier.width(3.dp).height(tall.dp).background(Color.White.copy(alpha = if (on) 1f else 0.42f), RoundedCornerShape(2.dp)))
        }
    }
}

private val coverShade = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.55f), 0.2f to Color.Transparent, 0.5f to Color.Transparent, 0.8f to Color.Black.copy(alpha = 0.72f), 1f to Color.Black,
)

/** A title on a phone: its picture and logo as on the page it came from, then the lists. */
@Composable
internal fun StagePhoneTitle(page: TitlePage, actions: Actions, onBack: () -> Unit) {
    val item = page.item
    TallFrame(Modifier.background(Color.Black)) { height ->
        val list = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "cover") {
                Box(Modifier.fillMaxWidth().height(height * 0.58f).clipToBounds()) {
                    AsyncImage(
                        sized(item.picture, 1920), null, contentScale = ContentScale.Crop, alignment = if (item.backdropUrl != null) Alignment.Center else PhotoTop,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            if (list.firstVisibleItemIndex == 0) translationY = list.firstVisibleItemScrollOffset * 0.35f
                        },
                    )
                    Box(Modifier.fillMaxSize().background(coverShade))
                    TitleArt(item, 280.dp, 108.dp, Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
                }
            }
            item(key = "about") { PhoneAbout(page, actions) }
            titleSections(page, actions)
        }
        DetailBack(onBack)
    }
}

@Composable
private fun PhoneAbout(page: TitlePage, actions: Actions) {
    val item = page.item
    val target = page.target
    val resume = target?.takeIf { it.positionMs > 0 && !it.played }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Line(facts(item, timeWords()), Modifier.padding(top = 10.dp))
        val tech = item.tech ?: target?.tech
        listOfNotNull(fileFacts(item, tech, subtitles = false).ifEmpty { null }, subtitleFacts(tech)).forEach {
            Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 21.sp), color = Color.White.copy(alpha = 0.66f), textAlign = TextAlign.Center)
        }
        if (item.isPlayable || target != null || page.seasons != null) TextAction(
            playLabel(item, target), { target?.let { actions.play(it, false) } }, Modifier.padding(top = 18.dp).widthIn(max = 420.dp).fillMaxWidth(),
            icon = PlayerIcons.Play, corner = 14.dp, solid = true, ready = target != null, style = MaterialTheme.typography.titleMedium,
        )
        resume?.progress?.let {
            Box(Modifier.padding(top = 12.dp).widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(2.dp))) { Watched(it, height = 3.dp) }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PhoneChoice(if (page.favorite.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, stringResource(R.string.favorite), page.favorite)
            PhoneChoice(if (page.watched.checked) PlayerIcons.Check else PlayerIcons.Eye, stringResource(R.string.watched), page.watched)
            if (resume != null) PhoneChoice(PlayerIcons.Reset, stringResource(R.string.from_start)) { actions.play(resume, true) }
        }
        item.overview?.takeIf { it.isNotBlank() }?.let { Story(it) }
    }
}

/** An icon over its name, for the choices beside the play button. */
@Composable
internal fun PhoneChoice(icon: ImageVector, label: String, toggle: TitleToggleState? = null, onClick: () -> Unit = {}) {
    val touches = remember { MutableInteractionSource() }
    Column(
        Modifier.widthIn(min = 84.dp).heightIn(min = 60.dp).then(
            if (toggle != null) Modifier.toggleable(toggle.checked, touches, indication = null, role = Role.Checkbox, onValueChange = toggle.change)
            else Modifier.clickable(touches, indication = null, role = Role.Button, onClick = onClick),
        ).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(23.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
    }
}

/** The story, four lines until it is tapped. */
@Composable
internal fun Story(text: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable(text) { mutableStateOf(false) }
    Text(
        text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 26.sp), color = Color.White.copy(alpha = 0.9f),
        maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth().padding(top = 8.dp).clickable(remember { MutableInteractionSource() }, indication = null) { open = !open },
    )
}
