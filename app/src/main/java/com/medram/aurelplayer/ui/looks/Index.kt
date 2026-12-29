package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalConfiguration
import com.medram.aurelplayer.ui.theme.LocalAppParts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Ground
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.TitlePage
import kotlin.math.abs
import kotlin.math.roundToInt

/** The colour a title's pages stand on: the viewer's own, the one its picture is about, or the look's own while that is not known. */
@Composable
internal fun groundOf(item: Item?): Color {
    val own = LocalLook.current.ground
    val chosen = LocalAppParts.current.ground != null
    return remember(item?.hash, own, chosen) { if (chosen) own else Ground.of(item?.hash)?.let(::Color) ?: own }
}

/** Turns the pages' ground to the colour of the title they stand on, once the focus rests on it. */
@Composable
internal fun SceneGround(scene: Scene) {
    val ground = groundOf(rememberSettled(scene.item))
    LaunchedEffect(ground) { scene.ground.animateTo(ground, tween(450, easing = Settle)) }
}

/**
 * The picture's window on the wide index, in dp from the top end corner of a frame [height] tall: small beside the list of
 * names, half the screen beside a title. The picture is laid out once at the size of the open window and only scaled.
 */
private class Window(private val height: Float) {
    private val tall = (height - 288f).coerceAtMost(252f)
    val wide = tall * 440f / 252f

    /** What stands under the closed window starts here. */
    val foot = TOP + tall + 24f

    fun scale(open: Float) = lerp(tall / height, 1f, open)
    fun top(open: Float) = lerp(TOP, 0f, open)
    fun across(open: Float) = lerp(wide, OPEN, open)
    fun end(open: Float) = lerp(END, 0f, open)

    fun shape(open: Float) = object : Shape {
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
            val w = across(open).dp.toPx()
            val left = if (layoutDirection == LayoutDirection.Rtl) end(open).dp.toPx() else size.width - end(open).dp.toPx() - w
            val y = top(open).dp.toPx()
            Outline.Rounded(RoundRect(left, y, left + w, y + size.height * scale(open), CornerRadius((10f * (1f - open)).dp.toPx())))
        }
    }

    private companion object {
        const val TOP = 96f
        const val END = 48f
        const val OPEN = 500f
    }
}

private val windowFoot = Brush.verticalGradient(0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.62f))

/** Behind the pages of the wide index: the colour of the title, and its picture in a window that opens on the title's page. */
@Composable
internal fun IndexScene(scene: Scene) {
    val picture = rememberSettled(scene.picture)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val open = animateFloatAsState(if (scene.raised) 1f else 0f, tween(500, easing = Settle), label = "window")
    val blurred = blurred()
    WideFrame(Modifier.drawBehind { if (!blurred) drawRect(scene.ground.value) }) { height ->
        val window = remember(height) { Window(height.value) }
        Box(
            Modifier.fillMaxSize().graphicsLayer { clip = true; shape = window.shape(open.value); alpha = if (picture == null) 0f else 1f }
                .drawWithContent {
                    drawRect(Color.Black, alpha = 0.25f)
                    drawContent()
                    if (open.value > 0f) drawRect(windowFoot, alpha = open.value)
                },
        ) {
            Backdrop(
                picture, still = true, width = if (scene.raised) null else 1280,
                modifier = Modifier.align(Alignment.TopEnd).wrapContentSize(Alignment.TopEnd, unbounded = true).size(height * 16 / 9, height).graphicsLayer {
                    val v = open.value
                    val scale = window.scale(v)
                    transformOrigin = TransformOrigin(if (rtl) 0f else 1f, 0f)
                    scaleX = scale; scaleY = scale
                    // The middle of the picture stays in the middle of the window.
                    val middle = window.end(v).dp.toPx() + window.across(v).dp.toPx() / 2 - size.width * scale / 2
                    translationX = if (rtl) middle else -middle
                    translationY = window.top(v).dp.toPx()
                },
            )
        }
    }
}

/** How a column of names is set: the height of a line, the letters and the width of the chosen one, and how quiet the others are. */
internal class RollStyle(val pitch: Dp, val size: Float, val width: Dp, val chosen: Float, val rest: Float, val near: Float, val far: Float)

/**
 * Names in the look's large face, one below the other; the chosen one always stands [top] below the upper edge and is the
 * largest. A finger scrolls the column and it comes to rest on a name; with the remote it follows [at]. Names fade out
 * towards both ends, from the first to the second value of [head] and of [foot].
 */
@Composable
internal fun Roll(
    names: List<String>, at: Int, onAt: (Int) -> Unit, style: RollStyle, height: Dp, top: Dp, head: Pair<Dp, Dp>, foot: Pair<Dp, Dp>, onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier, lit: () -> Float = { 1f }, onHold: ((Int) -> Unit)? = null, onRest: ((Boolean) -> Unit)? = null,
) {
    val blurred = blurred()
    val tv = television()
    val scene = LocalScene.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pitch = with(LocalDensity.current) { style.pitch.roundToPx() }
    val list = rememberLazyListState(at)
    fun position() = list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset / pitch.toFloat()
    val near by remember(pitch) { derivedStateOf { position().roundToInt() } }
    // True while the column follows [at] instead of a finger.
    var led by remember { mutableStateOf(false) }
    val report by rememberUpdatedState(onAt)
    LaunchedEffect(at, pitch) {
        if (abs(at - position()) < 0.02f || list.isScrollInProgress && !led && near == at) return@LaunchedEffect
        led = true
        try {
            // A long way back is walked only at its end.
            if (abs(at - position()) > 6) list.scrollToItem(if (position() > at) at + 6 else at - 6)
            list.animateScrollBy((at - position()) * pitch, tween(420, easing = Settle))
        } finally {
            led = false
        }
    }
    if (!tv) LaunchedEffect(near, led) { if (!led && list.isScrollInProgress) report(near.coerceIn(names.indices)) }
    if (onRest != null) LaunchedEffect(list.isScrollInProgress) { onRest(!list.isScrollInProgress) }
    /** How bright the name [n] is where it stands now. */
    fun light(n: Int): Float {
        val away = n - position()
        val d = abs(away)
        val middle = (top + style.pitch * (away + 0.5f)).value
        fun edge(at: Pair<Dp, Dp>) = ((middle - at.second.value) / (at.first.value - at.second.value)).coerceIn(0f, 1f)
        val quiet = if (d < 1f) lerp(1f - 0.3f * (1f - lit()), style.near, d) else lerp(style.near, style.far, (d - 1f).coerceAtMost(1f))
        return quiet * edge(head) * edge(foot)
    }
    LazyColumn(
        modifier.fillMaxWidth().height(height), state = list, userScrollEnabled = !tv, flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start),
        contentPadding = PaddingValues(top = top, bottom = (height - top - style.pitch).coerceAtLeast(0.dp)),
    ) {
        items(names.size, contentType = { "name" }) { n ->
            Box(
                Modifier.fillMaxWidth().height(style.pitch).focusProperties { canFocus = false }
                    .combined({ if (n == at) onOpen(n) else onAt(n) }, onHold?.let { hold -> { hold(n) } })
                    .graphicsLayer {
                        val scale = lerp(lerp(1f, style.chosen, lit()), style.rest, abs(n - position()).coerceAtMost(1f))
                        scaleX = scale; scaleY = scale
                        transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                // Mixed with the ground instead of made transparent: the joined letters of this face overlap, and that would show.
                FitTitle(names[n], style.size, style.width) { Color.White.copy(alpha = light(n)).compositeOver(if (blurred) BlurInk else scene.ground.value) }
            }
        }
    }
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

/** What a place in a list is called. An episode has the name of its series, except [among] the episodes of one. */
@Composable
private fun name(slot: Slot, words: TimeWords, among: Boolean = false): String = when (slot) {
    is Slot.All -> stringResource(R.string.library_all, slot.library.name)
    is Slot.Who -> slot.person.name
    is Slot.Title -> {
        val item = slot.item
        if (among && item.index != null) "${item.index}. ${words.name(item.name)}" else item.seriesName ?: item.name
    }
}

/** The lists' names in the top bar. Left and right on the remote go from one to the next, so they never take the focus. */
@Composable
private fun Sections(rows: List<Shelf>, index: Int, modifier: Modifier = Modifier, plate: Boolean = true, onPick: (String) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(index) { list.animateScrollToItem(index, if (index > 0) -180 else 0) }
    LazyRow(modifier, state = list, contentPadding = PaddingValues(horizontal = if (plate) 0.dp else 13.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(rows, key = { _, row -> row.key }) { i, row ->
            val on by animateFloatAsState(if (i == index) 1f else 0f, tween(200), label = "section")
            Box(
                Modifier.height(if (plate) 40.dp else 48.dp).focusProperties { canFocus = false }
                    .selectable(i == index, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onPick(row.key) }
                    .drawBehind { if (plate && on > 0f) drawRoundRect(Color.Black, cornerRadius = CornerRadius(8.dp.toPx()), alpha = 0.34f * on) }
                    .padding(horizontal = if (plate) 14.dp else 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    row.name, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp), fontWeight = if (i == index && !plate) FontWeight.SemiBold else FontWeight.Medium,
                    color = Color.White, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = 0.78f + 0.22f * on },
                )
            }
        }
    }
}

private val wideRoll = RollStyle(76.dp, 62f, 372.dp, chosen = 1.1f, rest = 0.72f, near = 0.62f, far = 0.5f)

/** Lists of names beside the picture's window: up and down walk the names, left and right the lists. */
@Composable
private fun BoxScope.IndexLists(
    rows: List<Shelf>, places: Places, focus: FocusRequester, height: Dp, onOpen: (Slot) -> Unit, onHold: (Item) -> Unit, onPlay: (Item) -> Unit,
    menu: TvMenu? = null, onUp: (() -> Unit)? = null, behind: Item? = null,
) {
    val scene = LocalScene.current
    val shown = pageShown()
    val tv = television()
    val words = timeWords()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var focused by remember { mutableStateOf(false) }
    val index = rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0)
    val shelf = rows[index]
    val slots = shelf.slots()
    val ids = slots.map { it.id }
    val at = places.index(shelf.key, ids)
    val slot = slots.getOrNull(at)
    val title = (slot as? Slot.Title)?.item
    val line = when (slot) {
        is Slot.Title -> facts(slot.item, words)
        is Slot.All -> stringResource(R.string.library_all_hint)
        is Slot.Who -> slot.person.role.orEmpty()
        null -> ""
    }
    val picture = when (slot) {
        is Slot.Title -> if (slot.item.kind == ItemKind.EPISODE && behind != null) slot.item.thumbUrl ?: slot.item.picture else slot.item.picture
        is Slot.All -> slot.library.imageUrl ?: scene.picture
        else -> behind?.picture
    }
    if (shown) SideEffect { scene.show(title ?: behind ?: scene.item, line, picture = picture) }
    Prefetch(listOf(at + 1, at - 1).mapNotNull { (slots.getOrNull(it) as? Slot.Title)?.item }, width = 1280)
    fun walk(by: Int): Boolean {
        if (slots.isEmpty() || at + by !in slots.indices) return false
        places.put(shelf.key, ids, at + by)
        return true
    }
    fun turn(by: Int): Boolean {
        rows.getOrNull(index + by)?.let { places.row = it.key }
        return true
    }
    val window = remember(height) { Window(height.value) }
    val lit = animateFloatAsState(if (focused || !tv) 1f else 0f, tween(200), label = "lit")
    val name = slot?.let { name(it, words, shelf.key == "episodes") }.orEmpty()
    Box(
        Modifier.fillMaxSize().testTag("rows").focusRequester(focus).tvFocus(initial = true, ring = false).onFocusChanged { focused = it.isFocused }
            .then(if (tv) Modifier.semantics { contentDescription = listOf(shelf.name, name, line).filter { it.isNotBlank() }.joinToString(", "); role = Role.Button } else Modifier)
            .remote(
                onMove = { move ->
                    if (menu != null && menu.atEdge(move, index == 0, at == 0, at >= slots.lastIndex)) menu.enter.requestFocus()
                    else when (move) {
                        Move.NEXT -> turn(1)
                        Move.BACK -> turn(-1)
                        Move.DOWN -> { walk(1); true }
                        Move.UP -> walk(-1) || run { onUp?.invoke(); true }
                    }
                },
                onOk = { slot?.let(onOpen) },
                onHold = { title?.let(onHold) },
                onPlay = { title?.let(onPlay) },
            ).focusable(),
    ) {
        val travel = with(LocalDensity.current) { 56.dp.roundToPx() }
        AnimatedContent(
            targetState = index, label = "list", contentKey = { rows.getOrNull(it)?.key },
            transitionSpec = {
                val way = (if (targetState > initialState) 1 else -1) * if (rtl) -1 else 1
                (fadeIn(tween(260, 40)) + slideInHorizontally(tween(420, easing = Settle)) { way * travel }) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(420, easing = Settle)) { -way * travel })
            },
            modifier = Modifier.align(Alignment.TopStart).padding(start = 48.dp).width(414.dp).fillMaxHeight()
                .part(fadeIn(tween(300, 80)) + slideInHorizontally(tween(500, easing = Settle)) { if (rtl) travel else -travel }, fadeOut(tween(220)) + slideOutHorizontally(tween(500, easing = Settle)) { if (rtl) travel else -travel }),
        ) { i ->
            val row = rows.getOrNull(i) ?: return@AnimatedContent
            val own = row.slots()
            val keys = own.map { it.id }
            Roll(
                own.map { name(it, words, row.key == "episodes") }, places.index(row.key, keys), { places.put(row.key, keys, it) }, wideRoll, height, top = height / 2 - 38.dp,
                head = 126.dp to 84.dp, foot = height - 100.dp to height - 4.dp, lit = { lit.value }, onOpen = { own.getOrNull(it)?.let(onOpen) },
                onHold = { (own.getOrNull(it) as? Slot.Title)?.item?.let(onHold) },
            )
        }
        Column(
            Modifier.align(Alignment.TopEnd).padding(top = window.foot.dp, end = 48.dp).width(window.wide.dp).part(fadeIn(tween(300, 80)), fadeOut(tween(200))),
        ) {
            Text(line.wholeFacts(), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val story = title?.overview?.takeIf { it.isNotBlank() }
            val lines = ((height.value - window.foot - 78f) / 27f).toInt().coerceIn(1, 5)
            if (story != null) Text(
                story, Modifier.padding(top = 6.dp).widthIn(max = 424.dp), color = Color.White.copy(alpha = 0.88f), maxLines = lines, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 27.sp, lineBreak = LineBreak.Paragraph, textDirection = TextDirection.Content),
            )
            title?.progress?.let { Box(Modifier.padding(top = 16.dp).width(220.dp).clip(RoundedCornerShape(2.dp))) { Watched(it) } }
        }
    }
}

/** Home on a wide screen as lists of names set large. */
@Composable
internal fun IndexHome(rows: List<Shelf>, actions: Actions, onHold: (Item) -> Unit) {
    val places = rememberPlaces()
    val names = remember { FocusRequester() }
    val menu = LocalNavigation.current
    WideFrame { height ->
        IndexLists(rows, places, names, height, actions::openSlot, onHold, actions::start, menu = menu)
        Box(Modifier.padding(start = 48.dp, top = 16.dp)) {
            Sections(rows, rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0), Modifier.offset(x = (-14).dp)) { places.row = it }
        }
    }
}

/** A title on the wide index: its name set large, the words and choices below it, the picture along the other side. */
@Composable
internal fun IndexTitle(page: TitlePage, actions: Actions, onHold: (Item) -> Unit) {
    val scene = LocalScene.current
    val shown = pageShown()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val people = if (com.medram.aurelplayer.player.television()) page.people else emptyList()
    val actors = remember { FocusRequester() }
    val buttons = remember { FocusRequester() }
    val rows = page.rows().filterNot { people.isNotEmpty() && it.key == "cast" }
    val places = rememberPlaces()
    page.startAtNext(places)
    var below by rememberSaveable { mutableStateOf(false) }
    val under = below && rows.isNotEmpty()
    BackHandler(enabled = under && shown) { below = false }
    val names = remember { FocusRequester() }
    if (shown && !under) SideEffect { scene.show(page.item, "", raised = true, picture = page.item.picture) }
    val side = with(LocalDensity.current) { 40.dp.roundToPx() } * if (rtl) 1 else -1
    val enter = fadeIn(tween(300, 100)) + slideInHorizontally(tween(500, easing = Settle)) { side }
    val exit = fadeOut(tween(200)) + slideOutHorizontally(tween(500, easing = Settle)) { side }
    WideFrame { height ->
        // A phone on its side has room for the choices and a little of the story.
        val roomy = height >= 520.dp
        val many = page.resumable
        AnimatedVisibility(!under, Modifier.align(Alignment.CenterStart), enter = enter, exit = exit) {
            Column(Modifier.part(enter, exit).padding(start = 48.dp).width(388.dp)) {
                FitTitle(page.item.name, if (roomy) 72f else 60f, 380.dp)
                Text(
                    facts(page.item, timeWords()).wholeFacts(), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
                    color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Synopsis(page.item.overview, Modifier.padding(top = 8.dp).offset(x = (-8).dp).width(396.dp), TextAlign.Start, size = 17, inset = 8.dp, lines = if (!roomy) 1 else if (many) 2 else 3)
                val file = fileFacts(page.item, page.item.tech ?: page.target?.tech)
                if (file.isNotEmpty() && roomy) Text(
                    file, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 22.sp), color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                TitleChoices(
                    page, actions, Modifier.focusRequester(buttons).then(if (people.isEmpty()) Modifier else Modifier.focusProperties { up = actors }).padding(top = 18.dp).offset(x = (-18).dp).width(286.dp), height = if (roomy && !many) 48.dp else 44.dp,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium),
                ) { if (rows.isNotEmpty()) { below = true; true } else false }
            }
        }
        if (!under && people.isNotEmpty()) CastShelf(page, actions, actors, buttons)
        if (!under && rows.isNotEmpty()) BelowHint(rows.first().name, Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 26.dp), alpha = 1f) { below = true }
        AnimatedVisibility(under, enter = fadeIn(tween(300)), exit = fadeOut(tween(200)), modifier = Modifier.part(fadeIn(tween(200)), fadeOut(tween(160)))) {
            Box(Modifier.fillMaxSize()) {
                IndexLists(rows, places, names, height, actions::openListed, onHold, actions::start, onUp = { below = false }, behind = page.item)
                Row(Modifier.fillMaxWidth().padding(start = 34.dp, end = 48.dp, top = 27.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Sections(rows, rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0), Modifier.weight(1f)) { places.row = it }
                    Text(page.item.name, Modifier.widthIn(max = 300.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp), color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val coverShade = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.3f to Color.Transparent)

/** Height of the picture on the phone's index, as a share of the page; a title's page grows it from there. */
internal const val INDEX_COVER = 0.37f

/** Home on an upright screen: the chosen title's picture, and the names below it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IndexPhone(rows: List<Shelf>, actions: Actions, onHold: (Item) -> Unit, onRefresh: () -> Unit) {
    val scene = LocalScene.current
    val words = timeWords()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val places = rememberPlaces()
    val index = rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0)
    val shelf = rows[index]
    val slots = shelf.slots()
    // The page's colour comes from the scene, which the bar at the foot shares.
    val at = places.index(shelf.key, slots.map { it.id })
    val slot = slots.getOrNull(at)
    val title = (slot as? Slot.Title)?.item
    val item = rememberSettled(title ?: scene.item)
    val door = (slot as? Slot.All)?.library?.imageUrl
    if (pageShown()) SideEffect { (title ?: scene.item).let { scene.show(it, "", picture = door ?: it?.picture) } }
    var resting by remember { mutableStateOf(true) }
    val beside by animateFloatAsState(if (resting) 1f else 0f, tween(if (resting) 200 else 90), label = "beside")
    Prefetch(listOf(at + 1, at - 1).mapNotNull { (slots.getOrNull(it) as? Slot.Title)?.item }, width = 1280)
    val blurred = blurred()
    TallFrame(Modifier.drawBehind { if (!blurred) drawRect(scene.ground.value) }) { height ->
        val cover = height * INDEX_COVER
        val width = LocalConfiguration.current.screenWidthDp.dp
        val roll = remember(width) {
            RollStyle(64.dp, 50f, (width - 48.dp).coerceIn(160.dp, 400.dp), chosen = 1f, rest = 0.7f, near = 0.6f, far = 0.6f)
        }
        PullToRefreshBox(isRefreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                val picture = door ?: item?.picture
                Box(Modifier.fillMaxWidth().height(cover).combined({ slot?.let(actions::openSlot) }) { title?.let(onHold) }) {
                    Backdrop(picture, Modifier.fillMaxSize(), still = true, fadeMs = 340)
                    Box(Modifier.fillMaxSize().background(coverShade))
                    if (title != null) {
                        val time = if (title.positionMs > 0 && !title.played) title.leftMs?.let(words::left)
                            else title.runtimeMs?.takeIf { it > 0 }?.let(words::duration) ?: title.year?.toString()
                        Row(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QuickPlay(title) { actions.play(title, false) }
                            Spacer(Modifier.weight(1f))
                            if (time != null) Text(
                                time, Modifier.graphicsLayer { alpha = beside }
                                    .background(Color.Black.copy(alpha = 0.52f), CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
                                style = MaterialTheme.typography.labelLarge, color = Color.White,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        title.progress?.let { Watched(it, Modifier.align(Alignment.BottomStart), height = 3.dp) }
                    }
                }
                Sections(rows, index, Modifier.fillMaxWidth().padding(top = 8.dp), plate = false) { places.row = it }
                Box(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp)) {
                    val room = height - cover - 64.dp
                    val travel = with(LocalDensity.current) { 40.dp.roundToPx() }
                    AnimatedContent(
                        targetState = index, label = "list", contentKey = { rows.getOrNull(it)?.key },
                        transitionSpec = {
                            val way = (if (targetState > initialState) 1 else -1) * if (rtl) -1 else 1
                            (fadeIn(tween(240, 40)) + slideInHorizontally(tween(400, easing = Settle)) { way * travel }) togetherWith
                                (fadeOut(tween(140)) + slideOutHorizontally(tween(400, easing = Settle)) { -way * travel })
                        },
                    ) { i ->
                        val row = rows.getOrNull(i) ?: return@AnimatedContent
                        val own = row.slots()
                        val keys = own.map { it.id }
                        Roll(
                            own.map { name(it, words) }, places.index(row.key, keys), { places.put(row.key, keys, it) }, roll, room, top = 0.dp,
                            head = 22.dp to (-10).dp, foot = room * 0.76f to room, onOpen = { own.getOrNull(it)?.let(actions::openSlot) },
                            onHold = { (own.getOrNull(it) as? Slot.Title)?.item?.let(onHold) }, onRest = { resting = it }, modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }
            }
        }
    }
}
