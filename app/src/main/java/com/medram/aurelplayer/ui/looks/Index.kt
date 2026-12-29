package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.graphics.lerp
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.floats
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.Ground
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.theme.LocalAppParts

/** The colour a title's pages stand on: the viewer's own, the one its picture is about, or the look's own while that is not known. */
private fun groundOf(item: Item?, own: Color, chosen: Boolean): Color = if (chosen) own else Ground.of(item?.hash)?.let(::Color) ?: own

@Composable
internal fun groundOf(item: Item?): Color {
    val own = LocalLook.current.ground
    val chosen = LocalAppParts.current.ground != null
    return remember(item?.hash, own, chosen) { groundOf(item, own, chosen) }
}

/** Turns the pages' ground to the colour of the title they stand on, once the focus rests on it. */
@Composable
internal fun SceneGround(scene: Scene) {
    val ground = groundOf(rememberSettled(scene.item))
    val led = scene.lead != null
    // While a reel leads, this one only keeps up unseen, so that the next page goes on from the same colour.
    LaunchedEffect(ground, led) { if (led) scene.ground.snapTo(ground) else scene.ground.animateTo(ground, tween(450, easing = Settle)) }
}

/**
 * A title in the look's large face, [size] dp tall whatever the system's text size. A long one gets smaller letters, and
 * two lines before they would get too small.
 */
@Composable
internal fun FitTitle(text: String, size: Float, width: Dp, modifier: Modifier = Modifier, color: ColorProducer = ColorProducer { Color.White }) {
    val density = LocalDensity.current
    val face = MaterialTheme.typography.displayLarge
    val measurer = rememberTextMeasurer(1)
    val style = remember(text, size, width, density, face) {
        with(density) {
            fun set(letters: Float, line: Float) = face.copy(fontSize = letters.dp.toSp(), lineHeight = (letters * line).dp.toSp(), textDirection = TextDirection.Content)
            val full = measurer.measure(text, set(size, 1.23f), softWrap = false, maxLines = 1).size.width.coerceAtLeast(1)
            val fit = size * width.toPx() / full
            when {
                fit >= size -> set(size, 1.23f)
                fit >= size * 0.6f -> set(fit * 0.99f, 1.23f)
                else -> set((fit * 1.8f).coerceIn(size * 0.4f, size * 0.54f), 1.1f)
            }
        }
    }
    BasicText(text, modifier.widthIn(max = width), style = style, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** What a place in a list is called. An episode has the name of its series. */
@Composable
internal fun Slot.title(): String = when (this) {
    is Slot.All -> stringResource(R.string.library_all, library.name)
    is Slot.Who -> person.name
    is Slot.Title -> item.seriesName ?: item.name
}

@Composable
internal fun Slot.line(words: TimeWords): String = when (this) {
    is Slot.Title -> facts(item, words)
    is Slot.All -> stringResource(R.string.library_all_hint)
    is Slot.Who -> person.role.orEmpty()
}

internal val Slot.wide: String? get() = when (this) {
    is Slot.Title -> item.picture
    is Slot.All -> library.imageUrl
    is Slot.Who -> person.imageUrl
}

internal val Slot.item: Item? get() = (this as? Slot.Title)?.item

/** The lists' names. On a television left and right, or up and down, go from one to the next, so they never take the focus. */
@Composable
private fun Sections(rows: List<Shelf>, index: Int, modifier: Modifier, side: Dp, size: Int, onPick: (String) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(index) { list.animateScrollToItem(index, if (index > 0) -180 else 0) }
    LazyRow(modifier, state = list, contentPadding = PaddingValues(horizontal = side - 11.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(rows, key = { _, row -> row.key }) { i, row ->
            val on by animateFloatAsState(if (i == index) 1f else 0f, tween(200), label = "section")
            Box(
                Modifier.height(48.dp).focusProperties { canFocus = false }
                    .selectable(i == index, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onPick(row.key) }.padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    row.name, style = MaterialTheme.typography.bodyLarge.copy(fontSize = size.sp), fontWeight = if (i == index) FontWeight.SemiBold else FontWeight.Medium,
                    color = Color.White, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = 0.76f + 0.24f * on },
                )
            }
        }
    }
}

/** One list of the index as its layouts draw it. */
internal class Leaf(val slots: List<Slot>, val reel: Reel, val onTap: (Int) -> Unit, val onHold: (Int) -> Unit) {
    val ids = slots.map { it.id }
}

private val topShade = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent)

/** Home as an index: lists of titles, each one a reel that a finger or the remote turns. How a title looks on it is [AppParts.index]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IndexHome(rows: List<Shelf>, actions: Actions, onHold: (Item) -> Unit, onRefresh: () -> Unit) {
    val scene = LocalScene.current
    val parts = LocalAppParts.current
    val layout = parts.index
    val wide = wideLook()
    val tv = television()
    val shown = pageShown()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val words = timeWords()
    val places = rememberPlaces()
    val index = rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0)
    val reels = remember { mutableMapOf<String, Reel>() }
    fun leaf(row: Shelf): Leaf {
        val slots = row.slots()
        val ids = slots.map { it.id }
        val at = places.index(row.key, ids)
        val reel = reels.getOrPut(row.key) { Reel(at) }
        return Leaf(slots, reel, { n -> if (n == places.index(row.key, ids)) slots.getOrNull(n)?.let(actions::openSlot) else places.put(row.key, ids, n) }, { n -> slots.getOrNull(n)?.item?.let(onHold) })
    }
    val shelf = rows[index]
    val leaf = leaf(shelf)
    val slots = leaf.slots
    val reel = leaf.reel
    val at = places.index(shelf.key, leaf.ids)
    val slot = slots.getOrNull(at)
    reel.last = slots.lastIndex.coerceAtLeast(0)
    reel.onRest = { places.put(shelf.key, leaf.ids, it) }
    LaunchedEffect(reel, at, slots.size) { reel.go(at, parts.living) }

    val own = LocalLook.current.ground
    val chosen = parts.ground != null
    val colours = remember(leaf.ids, own, chosen) { slots.map { groundOf(it.item, own, chosen) } }
    val drawn = remember { arrayOfNulls<Color>(1) }
    if (shown) DisposableEffect(scene, reel, colours, layout) {
        val from = drawn[0]
        val turn = reel.turned
        val mine = {
            val k = reel.near.coerceIn(0, reel.last)
            val here = colours.getOrNull(k) ?: own
            val now = lerp(here, colours.getOrNull(k + 1) ?: here, reel.at - k)
            (if (from == null || turn.value >= 1f) now else lerp(from, now, turn.value)).also { drawn[0] = it }
        }
        scene.lead = mine
        onDispose { if (scene.lead === mine) { scene.lead = null; scene.behind = null } }
    }
    // Another list, another colour: it comes in with the names.
    LaunchedEffect(reel) { if (drawn[0] != null) { reel.turned.snapTo(0f); reel.turned.animateTo(1f, tween(420, easing = Settle)) } }
    val line = slot?.line(words).orEmpty()
    if (shown) SideEffect { scene.show(slot?.item ?: scene.item, line, picture = slot?.wide) }
    if (layout == AppParts.Index.LOGOS && shown) {
        val behind = @Composable { LogoPictures(leaf, index, wide) }
        SideEffect { scene.behind = behind }
    }
    Prefetch(listOf(at + 1, at - 1, at + 2).mapNotNull { slots.getOrNull(it)?.item }, width = 1280)

    val menu = LocalNavigation.current
    fun walk(by: Int): Boolean {
        if (at + by !in slots.indices) return false
        places.put(shelf.key, leaf.ids, at + by)
        return true
    }
    fun turn(by: Int): Boolean {
        rows.getOrNull(index + by)?.let { places.row = it.key } ?: return false
        return true
    }
    // Beside each other the titles go left and right, and the lists up and down.
    val across = wide && layout == AppParts.Index.SLICES
    val name = slot?.title().orEmpty()
    val remote = if (!tv) Modifier else Modifier.tvFocus(initial = true, ring = false)
        .semantics { contentDescription = listOf(shelf.name, name, line).filter { it.isNotBlank() }.joinToString(", "); role = Role.Button }
        .remote(
            onMove = { move ->
                val row = if (across) at else index
                val column = if (across) index else at
                if (menu != null && menu.atEdge(move, row == 0, column == 0, column >= if (across) rows.lastIndex else slots.lastIndex)) menu.enter.requestFocus()
                else when (move) {
                    Move.NEXT -> { if (across) walk(1) else turn(1); true }
                    Move.BACK -> { if (across) walk(-1) else turn(-1); true }
                    Move.DOWN -> { if (across) turn(1) else walk(1); true }
                    Move.UP -> { if (across) turn(-1) else walk(-1); true }
                }
            },
            onOk = { slot?.let(actions::openSlot) }, onHold = { slot?.item?.let(onHold) }, onPlay = { slot?.item?.let(actions::start) },
        ).focusable()
    val travel = with(LocalDensity.current) { (if (wide) 56.dp else 40.dp).roundToPx() }
    val frame: @Composable (@Composable BoxScope.(Dp) -> Unit) -> Unit = { content -> if (wide) WideFrame(content = content) else TallFrame(content = content) }
    val page = @Composable {
        frame { height ->
            BoxWithConstraints(Modifier.fillMaxSize().testTag("rows").then(remote)) {
                val w = maxWidth.value
                val h = height.value
                val top = if (wide) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                AnimatedContent(
                    targetState = index, label = "list", contentKey = { rows.getOrNull(it)?.key },
                    transitionSpec = {
                        val way = (if (targetState > initialState) 1 else -1) * if (rtl) -1 else 1
                        if (!parts.living) fadeIn(tween(160)) togetherWith fadeOut(tween(160))
                        else if (across) (fadeIn(tween(240)) + slideInVertically(tween(420, easing = Settle)) { (if (targetState > initialState) 1 else -1) * travel }) togetherWith fadeOut(tween(200))
                        else (fadeIn(tween(260, 40)) + slideInHorizontally(tween(420, easing = Settle)) { way * travel }) togetherWith
                            (fadeOut(tween(160)) + slideOutHorizontally(tween(420, easing = Settle)) { -way * travel })
                    },
                ) { i ->
                    val row = rows.getOrNull(i) ?: return@AnimatedContent
                    val open = leaf(row)
                    // The remote has one stop for the whole list; a finger has every title.
                    Box(Modifier.fillMaxSize().then(if (tv) Modifier.clearAndSetSemantics {} else Modifier).reel(open.reel, across, !tv)) {
                        when (layout) {
                            AppParts.Index.LOGOS -> LogosLeaf(open, w, h, wide)
                            AppParts.Index.SLICES -> SlicesLeaf(open, w, h - (if (wide) 0f else LocalFoot.current.value) - if (wide) 0f else top.value + 52f, wide, if (wide) 0.dp else top + 52.dp)
                            AppParts.Index.REELS -> ReelsLeaf(open, w, h, wide)
                        }
                    }
                }
                if (layout == AppParts.Index.REELS) Box(
                    Modifier.width(if (wide) (w * 0.36f).dp else maxWidth).height(top + if (wide) 84.dp else 72.dp)
                        .drawBehind { val g = scene.color(); drawRect(Brush.verticalGradient(0.68f to g, 1f to g.copy(alpha = 0f))) },
                ) else if (wide) Box(Modifier.offset(y = (-60).dp).fillMaxWidth().height(156.dp).background(topShade))
                val cast = !tv && !parts.floats()
                Sections(
                    rows, index, Modifier.fillMaxWidth().padding(top = top + if (wide) 8.dp else 0.dp, end = if (cast) 56.dp else 0.dp), if (wide) 48.dp else 24.dp, if (wide) 18 else 16,
                ) { places.row = it }
            }
        }
    }
    if (tv) page() else PullToRefreshBox(isRefreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) { page() }
}
