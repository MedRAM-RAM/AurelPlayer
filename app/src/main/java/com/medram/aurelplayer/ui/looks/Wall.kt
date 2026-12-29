package com.medram.aurelplayer.ui.looks

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/**
 * Geometry of the wall in dp, counted from the start edge. The rows go from one edge of the screen to the other with their
 * names above them, and the first one is taller. The focused poster opens to the width of a still and pushes the ones after
 * it aside. The focus is a fraction while it moves on, and `on` says how far its row is the current one.
 */
internal object Wall {
    const val START = 48f
    const val NAME = 40f
    private const val GAP = 4f

    /** Posters that stay whole before the focused one. */
    private const val BEFORE = 2

    /** Where the name of the current row rests once the wall has left its first row. */
    private const val REST = 150f

    fun high(row: Int): Float = if (row == 0) 230f else 192f

    fun poster(high: Float): Float = high * 2 / 3

    fun open(high: Float): Float = high * 16 / 9

    private fun step(high: Float) = poster(high) + GAP

    /** How far a row of [count] has moved on in a wall as wide as [width]: never past its end, so no row leaves an empty place behind it. */
    fun shift(focus: Float, on: Float, high: Float, count: Int, width: Float): Float {
        val long = count * step(high) - GAP + (open(high) - poster(high)) * on
        return ((focus - BEFORE) * step(high)).coerceAtMost(long - (width - 2 * START)).coerceAtLeast(0f)
    }

    fun x(n: Int, focus: Float, on: Float, high: Float, count: Int, width: Float): Float =
        n * step(high) - shift(focus, on, high, count, width) + (open(high) - poster(high)) * on * (n - focus).coerceIn(0f, 1f)

    /** The first poster of which something is in sight. */
    fun from(focus: Float, on: Float, high: Float, count: Int, width: Float): Int = ((shift(focus, on, high, count, width) - START) / step(high)).toInt().coerceAtLeast(0)

    fun amount(n: Int, focus: Float, on: Float): Float = on * (1f - abs(n - focus)).coerceAtLeast(0f)

    /** The top of a row, its name, counted from the top of the first one. */
    fun top(row: Int): Float = if (row == 0) 0f else NAME + high(0) + (row - 1) * (NAME + high(1))

    /** The row at [y], counted like [top]. */
    fun rowAt(y: Float): Int = if (y < top(1)) 0 else 1 + ((y - top(1)) / (NAME + high(1))).toInt()

    /** How far the wall has moved up when [row] is current. */
    fun scroll(row: Float, rows: Int, first: Float, height: Float): Float {
        val end = (first + top(rows) + 24f - height).coerceAtLeast(0f)
        fun rest(r: Int) = (first + top(r) - REST).coerceIn(0f, end)
        val r = floor(row).toInt()
        return lerp(rest(r), rest(r + 1), row - r)
    }
}

/** A card as wide as it is open, measured from the start edge; its layout never changes, so opening it costs no relayout. */
private class CardShape(private val width: Float, private val corner: Float, private val rtl: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val left = if (rtl) size.width - width else 0f
        return Outline.Rounded(RoundRect(left, 0f, left + width, size.height, CornerRadius(corner)))
    }
}

internal val cardGround = Color(0xFF1B1B1E)
private val cardShade = Brush.verticalGradient(0.28f to Color.Transparent, 0.62f to Color.Black.copy(alpha = 0.5f), 1f to Color.Black.copy(alpha = 0.9f))

/** Home as a wall of posters for the remote. */
@Composable
internal fun WallHome(rows: List<Shelf>, actions: Actions, onHold: (Item) -> Unit) {
    val places = rememberPlaces()
    val wall = remember { FocusRequester() }
    val menu = LocalNavigation.current
    val row = rememberWallRow(rows, places)
    WideFrame { height ->
        BoxWithConstraints { WallRows(rows, places, row, wall, 0f, maxWidth, height, actions::openSlot, onHold, actions::start, menu = menu) }
    }
}

/** The current row as a number that moves while the wall does. */
@Composable
internal fun rememberWallRow(rows: List<Shelf>, places: Places): Animatable<Float, AnimationVector1D> {
    val index = rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0)
    val row = remember { Animatable(index.toFloat()) }
    LaunchedEffect(index) { row.animateTo(index.toFloat(), tween(420, easing = Settle)) }
    return row
}

/**
 * Rows of posters side by side. The whole wall holds the focus: arrows move it from poster to poster, and only the rows on
 * screen, with one more waiting below, exist. Movement changes transforms and clips, never the layout.
 */
@Composable
internal fun WallRows(
    rows: List<Shelf>, places: Places, row: Animatable<Float, AnimationVector1D>, focus: FocusRequester, first: Float, width: Dp, height: Dp, onOpen: (Slot) -> Unit,
    onHold: ((Item) -> Unit)? = null, onPlay: ((Item) -> Unit)? = null, menu: TvMenu? = null, onUp: (() -> Unit)? = null, modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    val stage = LocalLook.current.ground
    val words = timeWords()
    var focused by remember { mutableStateOf(false) }
    val index = rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0)
    val shelf = rows[index]
    val slots = shelf.slots()
    val ids = slots.map { it.id }
    val at = places.index(shelf.key, ids)
    val slot = slots.getOrNull(at)
    val title = (slot as? Slot.Title)?.item
    Prefetch(listOf(at + 1, at - 1).mapNotNull { (slots.getOrNull(it) as? Slot.Title)?.item }, width = CARD_PIXELS)
    fun walk(by: Int): Boolean {
        if (slots.isNotEmpty()) places.put(shelf.key, ids, (at + by).coerceIn(0, slots.lastIndex))
        return true
    }
    fun turn(by: Int): Boolean {
        val next = rows.getOrNull(index + by) ?: return false
        places.row = next.key
        return true
    }
    fun open() {
        val chosen = slot ?: return
        onOpen(chosen)
    }
    val name = when (slot) {
        is Slot.All -> stringResource(R.string.library_all, slot.library.name)
        is Slot.Who -> listOfNotNull(slot.person.name, slot.person.role).joinToString(", ")
        is Slot.Title -> listOfNotNull(slot.item.seriesName ?: slot.item.name, facts(slot.item, words)).joinToString(", ")
        null -> ""
    }
    val ahead = rememberSettled(index, 260)
    val sight by remember(rows.size, first, height) {
        derivedStateOf {
            val top = Wall.scroll(row.value, rows.size, first, height.value) - first
            Wall.rowAt(top - BEHIND)..Wall.rowAt(top + height.value).coerceAtMost(rows.lastIndex)
        }
    }
    Box(
        modifier.fillMaxSize().testTag("rows").focusRequester(focus).tvFocus(initial = true, ring = false).onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = "${shelf.name}, $name"; role = Role.Button }
            .remote(
                onMove = { move ->
                    if (menu != null && menu.atEdge(move, at == 0, index == 0, index >= rows.lastIndex)) menu.enter.requestFocus()
                    else when (move) {
                        Move.NEXT -> walk(1)
                        Move.BACK -> walk(-1)
                        Move.DOWN -> { turn(1); true }
                        Move.UP -> turn(-1) || run { onUp?.invoke(); true }
                    }
                },
                onOk = { open() },
                onHold = onHold?.let { hold -> { title?.let(hold) } },
                onPlay = onPlay?.let { play -> { title?.let(play) } },
            ).focusable().drawWithContent {
                // Posters that went up pass under the places at the top and are dark by then; beside the places they stop.
                val rtl = layoutDirection == LayoutDirection.Rtl
                if (menu?.direction == Move.BACK) clipRect(if (rtl) -size.width else 0f, -size.height, if (rtl) size.width else 2 * size.width, 2 * size.height) { this@drawWithContent.drawContent() }
                else drawContent()
                val gone = (Wall.scroll(row.value, rows.size, first, height.value) / 40f).coerceIn(0f, 1f)
                if (menu?.direction == Move.UP && gone > 0f) {
                    val up = BEHIND.dp.toPx()
                    val reach = 28.dp.toPx()
                    drawRect(Brush.verticalGradient(0.55f to stage, 1f to stage.copy(alpha = 0f), startY = -up, endY = reach), Offset(0f, -up), Size(size.width, up + reach), alpha = gone)
                }
                // Nor do the posters below run through the words at the foot.
                if (menu?.direction == Move.DOWN) {
                    val reach = 26.dp.toPx()
                    val under = 80.dp.toPx()
                    drawRect(Brush.verticalGradient(0f to stage.copy(alpha = 0f), 0.3f to stage, startY = size.height - reach, endY = size.height + under), Offset(0f, size.height - reach), Size(size.width, reach + under))
                }
            },
    ) {
        val ring = animateFloatAsState(if (focused) 1f else 0f, tween(200), label = "ring")
        for (n in rows.indices) if (n in sight || n == ahead + 2 || n == ahead - 2) key(rows[n].key) {
            WallRow(
                rows[n], places, Wall.high(n), width.value, current = n == index, on = { (1f - abs(row.value - n)).coerceAtLeast(0f) }, ring = { ring.value },
                modifier = Modifier.graphicsLayer { translationY = (first + Wall.top(n) - Wall.scroll(row.value, rows.size, first, height.value)).dp.toPx() },
            ) { to ->
                val own = rows[n].slots()
                if (n == index && to == at) open() else { places.row = rows[n].key; places.put(rows[n].key, own.map { it.id }, to) }
            }
        }
    }
}

/** Width in pixels the open card's picture is fetched at; the page that grows out of it starts with the same one. */
internal const val CARD_PIXELS = 800

/** What of the wall lies behind the places at the top. */
private const val BEHIND = 48f

@Composable
private fun WallRow(shelf: Shelf, places: Places, high: Float, width: Float, current: Boolean, on: () -> Float, ring: () -> Float, modifier: Modifier, onTap: (Int) -> Unit) {
    val slots = shelf.slots()
    val ids = slots.map { it.id }
    val at = places.index(shelf.key, ids)
    val focus = remember { Animatable(at.toFloat()) }
    LaunchedEffect(at) { focus.animateTo(at.toFloat(), tween(420, easing = Settle)) }
    val rest = rememberSettled(at)
    val from by remember { derivedStateOf { Wall.from(focus.value, on(), high, slots.size, width) } }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = Wall.START.dp).height(Wall.NAME.dp).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Solid greys: the joined letters of this face overlap, and transparency would show it.
            BasicText(
                shelf.name, Modifier.weight(1f, fill = false).alignByBaseline(), style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 28.sp),
                color = { grey(0.66f + 0.34f * on()) }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (shelf.items.isNotEmpty()) BasicText(
                pluralStringResource(R.plurals.titles_count, shelf.items.size).format(Locale.ROOT, shelf.items.size), Modifier.alignByBaseline(),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 28.sp), color = { grey(0.55f + 0.13f * on()) }, maxLines = 1,
            )
        }
        Box(Modifier.fillMaxWidth().height(high.dp).graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = 0.84f + 0.16f * on() }) {
            for (n in from..(from + 10).coerceAtMost(slots.lastIndex)) key(n) {
                WallCard(slots[n], n, slots.size, high, width, { focus.value }, on, ring, open = current && n == rest, still = shelf.key == "episodes") { onTap(n) }
            }
        }
    }
}

private fun grey(light: Float) = Color(light, light, light + 0.02f * (1f - light))

/** A poster that opens into a card. What the open card says is added only once the focus rests on it. */
@Composable
private fun BoxScope.WallCard(slot: Slot, n: Int, count: Int, high: Float, width: Float, focus: () -> Float, on: () -> Float, ring: () -> Float, open: Boolean, still: Boolean, onTap: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val item = (slot as? Slot.Title)?.item
    val live by remember(n) { derivedStateOf { Wall.amount(n, focus(), on()) > 0.02f } }
    val dressed = remember { booleanArrayOf(false) }
    val dress = open || (dressed[0] && live)
    SideEffect { dressed[0] = dress }
    val corner = 0.dp
    val line = Color.White
    val poster = Wall.poster(high)
    val full = Wall.open(high)
    fun wide() = poster + (full - poster) * Wall.amount(n, focus(), on())
    Box(
        Modifier.align(Alignment.TopStart).padding(start = Wall.START.dp).size(full.dp, high.dp).graphicsLayer {
            compositingStrategy = CompositingStrategy.ModulateAlpha
            val x = Wall.x(n, focus(), on(), high, count, width).dp.toPx()
            translationX = if (rtl) -x else x
        }.drawBehind {
            val seen = Wall.amount(n, focus(), on()) * ring()
            if (seen > 0f) {
                val w = wide().dp.toPx()
                val gap = 1.5.dp.toPx()
                drawRoundRect(
                    Color.White, Offset((if (rtl) size.width - w else 0f) - gap, -gap), Size(w + 2 * gap, size.height + 2 * gap),
                    CornerRadius((corner + 1.5.dp).toPx()), Stroke(3.dp.toPx()), alpha = seen,
                )
            }
        },
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { clip = true; shape = CardShape(wide().dp.toPx(), corner.toPx(), rtl) }.background(cardGround)
                .focusProperties { canFocus = false }.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        ) {
            // The words of a card without a picture give way to the ones the open card says.
            val bare = slot.picture(still) == null
            Box(
                Modifier.size(poster.dp, high.dp).graphicsLayer {
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    if (bare) alpha = (1f - 2f * Wall.amount(n, focus(), on())).coerceIn(0f, 1f)
                },
            ) { PosterFace(slot, still) }
            if (dress) CardFace(slot, still, high) { Wall.amount(n, focus(), on()) }
            item?.progress?.let { seen ->
                Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).drawBehind {
                        val w = wide().dp.toPx()
                        drawRect(Color.Black.copy(alpha = 0.45f))
                        drawRect(line, Offset(if (rtl) size.width - w * seen else 0f, 0f), Size(w * seen, size.height))
                    },
                )
            }
        }
    }
}

private fun Slot.picture(still: Boolean): String? = when (this) {
    is Slot.Title -> if (still) item.thumbUrl ?: item.backdropUrl else item.posterUrl ?: item.thumbUrl ?: item.backdropUrl
    is Slot.Who -> person.imageUrl
    is Slot.All -> null
}

/** What a closed poster shows. An episode shows its own still and number, since its series has one poster for all of them. */
@Composable
internal fun BoxScope.PosterFace(slot: Slot, still: Boolean) {
    val url = slot.picture(still)
    if (url != null) AsyncImage(sized(url, if (still) CARD_PIXELS else 300), null, Modifier.fillMaxSize().absent((slot as? Slot.Title)?.item), contentScale = ContentScale.Crop, alignment = if (slot is Slot.Who) PhotoTop else Alignment.Center)
    when {
        still -> Text((slot as? Slot.Title)?.item?.index?.toString().orEmpty(), Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.headlineLarge, color = Color.White)
        slot is Slot.All -> Column(Modifier.align(Alignment.Center).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(PlayerIcons.Shelves, null, tint = Color.White, modifier = Modifier.size(26.dp))
            PosterName(stringResource(R.string.library_all, slot.library.name))
        }
        url == null -> PosterName((slot as? Slot.Title)?.item?.name ?: (slot as? Slot.Who)?.person?.name.orEmpty(), Modifier.align(Alignment.Center).padding(8.dp))
    }
}

/** A name on a poster without a picture. A long word gets smaller letters rather than a break in its middle. */
@Composable
private fun PosterName(name: String, modifier: Modifier = Modifier) {
    val size = if (name.split(' ').maxOf { it.length } > 8) 14.sp else 17.sp
    Text(
        name, modifier, style = MaterialTheme.typography.titleMedium.copy(fontSize = size, lineHeight = 22.sp), color = Color(0xFFE2E2E6),
        textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis,
    )
}

/** What the open card adds: the wide picture, whose it is and the facts. */
@Composable
private fun BoxScope.CardFace(slot: Slot, still: Boolean, high: Float, amount: () -> Float) {
    val words = timeWords()
    val item = (slot as? Slot.Title)?.item
    val wide = when (slot) {
        is Slot.Title -> if (still) slot.item.thumbUrl ?: slot.item.backdropUrl else slot.item.backdropUrl ?: slot.item.thumbUrl
        is Slot.All -> slot.library.imageUrl
        is Slot.Who -> null
    }
    if (wide != null) {
        AsyncImage(
            rememberPicture(wide, CARD_PIXELS), null, contentScale = ContentScale.Crop, alignment = PhotoTop,
            modifier = Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = amount() }.absent(item),
        )
        Box(Modifier.fillMaxSize().drawBehind { drawRect(cardShade, alpha = amount()) })
    }
    // Without a wide picture the poster stays, and the words stand beside it.
    val beside = if (wide == null && slot.picture(still) != null) Wall.poster(high).dp else 0.dp
    Column(
        Modifier.align(Alignment.BottomStart).padding(start = beside).width(Wall.open(high).dp - beside).padding(16.dp).graphicsLayer {
            compositingStrategy = CompositingStrategy.ModulateAlpha
            alpha = ((amount() - 0.3f) / 0.7f).coerceIn(0f, 1f)
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val name = when (slot) {
            is Slot.Title -> if (still) slot.item.name else null
            is Slot.Who -> slot.person.name
            is Slot.All -> stringResource(R.string.library_all, slot.library.name)
        }
        if (name != null) Text(name, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        else if (item != null) TitleArt(item, 184.dp, 62.dp, align = Alignment.BottomStart, style = MaterialTheme.typography.titleLarge)
        val line = when (slot) {
            is Slot.Title -> if (slot.item.missing) words.airing(slot.item) else if (still) slot.item.leftMs?.takeIf { slot.item.positionMs > 0 }?.let(words::left) ?: slot.item.runtimeMs?.takeIf { it > 0 }?.let(words::duration).orEmpty() else facts(slot.item, words)
            is Slot.Who -> slot.person.role.orEmpty()
            is Slot.All -> stringResource(R.string.library_all_hint)
        }
        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

