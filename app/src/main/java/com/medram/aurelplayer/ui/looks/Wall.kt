package com.medram.aurelplayer.ui.looks

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
 * Geometry of the stage's rows in dp, counted from the start edge. The current row stands at the upper edge of its box with
 * its name above it; the rows it has passed fade, the next one waits below. The focus is a fraction while it moves on.
 */
internal object Wall {
    const val START = 48f
    const val NAME = 40f
    const val HIGH = 176f
    private const val GAP = 12f
    private const val BETWEEN = 4f

    /** Posters that stay whole before the focused one. */
    private const val BEFORE = 1

    fun poster(high: Float = HIGH): Float = high * 2 / 3

    private fun step() = poster() + GAP

    /** How far a row of [count] has moved on in a box as wide as [width]: never past its end, so no row leaves an empty place behind it. */
    fun shift(focus: Float, count: Int, width: Float): Float {
        val long = count * step() - GAP
        return ((focus - BEFORE) * step()).coerceAtMost(long - (width - 2 * START)).coerceAtLeast(0f)
    }

    fun x(n: Int, focus: Float, count: Int, width: Float): Float = n * step() - shift(focus, count, width)

    /** The first poster of which something is in sight. */
    fun from(focus: Float, count: Int, width: Float): Int = ((shift(focus, count, width) - START) / step()).toInt().coerceAtLeast(0)

    /** The top of a row, its name, counted from the top of the first one. */
    fun top(row: Int): Float = row * (NAME + HIGH + BETWEEN)

    /** How far the rows have moved up when [row] is current. */
    fun scroll(row: Float): Float = lerp(top(floor(row).toInt()), top(floor(row).toInt() + 1), row - floor(row))
}

internal val cardGround = Color(0xFF1B1B1E)

/** The current row as a number that moves while the rows do. */
@Composable
internal fun rememberWallRow(rows: List<Shelf>, places: Places): Animatable<Float, AnimationVector1D> {
    val index = rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0)
    val row = remember { Animatable(index.toFloat()) }
    LaunchedEffect(index) { row.animateTo(index.toFloat(), tween(420, easing = Settle)) }
    return row
}

/**
 * Rows of posters side by side. All of them hold the focus together: arrows move it from poster to poster, and only the
 * current row, the one it left and the next two exist. Movement changes transforms only, never the layout.
 */
@Composable
internal fun WallRows(
    rows: List<Shelf>, places: Places, row: Animatable<Float, AnimationVector1D>, focus: FocusRequester, width: Dp, onOpen: (Slot) -> Unit,
    onHold: ((Item) -> Unit)? = null, onPlay: ((Item) -> Unit)? = null, menu: TvMenu? = null, modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    val words = timeWords()
    var focused by remember { mutableStateOf(false) }
    val index = rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0)
    val shelf = rows[index]
    val slots = shelf.slots()
    val ids = slots.map { it.id }
    val at = places.index(shelf.key, ids)
    val slot = slots.getOrNull(at)
    val title = (slot as? Slot.Title)?.item
    fun walk(by: Int): Boolean {
        if (slots.isNotEmpty()) places.put(shelf.key, ids, (at + by).coerceIn(0, slots.lastIndex))
        return true
    }
    fun turn(by: Int): Boolean {
        val next = rows.getOrNull(index + by) ?: return false
        places.row = next.key
        return true
    }
    val name = when (slot) {
        is Slot.All -> stringResource(R.string.library_all, slot.library.name)
        is Slot.Who -> listOfNotNull(slot.person.name, slot.person.role).joinToString(", ")
        is Slot.Title -> listOfNotNull(slot.item.seriesName ?: slot.item.name, facts(slot.item, words)).joinToString(", ")
        null -> ""
    }
    val ahead = rememberSettled(index, 260)
    val sight by remember(rows.size) { derivedStateOf { floor(row.value).toInt() - 1..floor(row.value).toInt() + 2 } }
    Box(
        modifier.fillMaxSize().testTag("rows").focusRequester(focus).tvFocus(initial = true, ring = false).onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = "${shelf.name}, $name"; role = Role.Button }
            .remote(
                onMove = { move ->
                    if (menu != null && menu.atEdge(move, at == 0, index == 0, index >= rows.lastIndex, at >= slots.lastIndex)) menu.enter.requestFocus()
                    else when (move) {
                        Move.NEXT -> walk(1)
                        Move.BACK -> walk(-1)
                        Move.DOWN -> { turn(1); true }
                        Move.UP -> { turn(-1); true }
                    }
                },
                onOk = { slot?.let(onOpen) },
                onHold = onHold?.let { hold -> { title?.let(hold) } },
                onPlay = onPlay?.let { play -> { title?.let(play) } },
            ).focusable(),
    ) {
        val ring = animateFloatAsState(if (focused) 1f else 0f, tween(200), label = "ring")
        for (n in rows.indices) if (n in sight || n == ahead + 2 || n == ahead - 2) key(rows[n].key) {
            WallRow(
                rows[n], places, width.value, current = n == index, on = { (1f - abs(row.value - n)).coerceAtLeast(0f) },
                passed = { (row.value - n).coerceIn(0f, 1f) }, ring = { ring.value },
                modifier = Modifier.graphicsLayer { translationY = (Wall.top(n) - Wall.scroll(row.value)).dp.toPx() },
            ) { to ->
                val own = rows[n].slots()
                if (n == index && to == at) slot?.let(onOpen) else { places.row = rows[n].key; places.put(rows[n].key, own.map { it.id }, to) }
            }
        }
    }
}

/** Width in pixels the large pictures of the stage are fetched at. */
internal const val CARD_PIXELS = 800

@Composable
private fun WallRow(shelf: Shelf, places: Places, width: Float, current: Boolean, on: () -> Float, passed: () -> Float, ring: () -> Float, modifier: Modifier, onTap: (Int) -> Unit) {
    val slots = shelf.slots()
    val ids = slots.map { it.id }
    val at = places.index(shelf.key, ids)
    val focus = remember { Animatable(at.toFloat()) }
    LaunchedEffect(at) { focus.animateTo(at.toFloat(), tween(420, easing = Settle)) }
    val from by remember { derivedStateOf { Wall.from(focus.value, slots.size, width) } }
    Column(modifier.fillMaxWidth().graphicsLayer { alpha = 1f - passed() }) {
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
        Box(Modifier.fillMaxWidth().height(Wall.HIGH.dp).graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = 0.72f + 0.28f * on() }) {
            for (n in from..(from + 10).coerceAtMost(slots.lastIndex)) key(n) {
                WallCard(slots[n], n, slots.size, width, { focus.value }, on, ring, chosen = current && n == at, still = shelf.key == "episodes") { onTap(n) }
            }
        }
    }
}

private fun grey(light: Float) = Color(light, light, light + 0.02f * (1f - light))

/** A poster that lifts and gets a white frame when it is the focused one; the large picture behind is its own. */
@Composable
private fun BoxScope.WallCard(slot: Slot, n: Int, count: Int, width: Float, focus: () -> Float, on: () -> Float, ring: () -> Float, chosen: Boolean, still: Boolean, onTap: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val item = (slot as? Slot.Title)?.item
    val poster = Wall.poster()
    val grown by animateFloatAsState(if (chosen) 1f else 0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "grown")
    Box(
        Modifier.align(Alignment.TopStart).padding(start = Wall.START.dp).size(poster.dp, Wall.HIGH.dp).graphicsLayer {
            val x = Wall.x(n, focus(), count, width).dp.toPx()
            translationX = if (rtl) -x else x
            val grow = 1f + 0.06f * grown * ring()
            scaleX = grow; scaleY = grow
        }.drawBehind {
            val seen = grown * ring() * on()
            if (seen > 0f) {
                val gap = 2.dp.toPx()
                drawRoundRect(Color.White, Offset(-gap, -gap), Size(size.width + 2 * gap, size.height + 2 * gap), CornerRadius(3.dp.toPx()), Stroke(3.dp.toPx()), alpha = seen)
            }
        },
    ) {
        Box(
            Modifier.fillMaxSize().background(cardGround).focusProperties { canFocus = false }.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        ) {
            PosterFace(slot, still)
            item?.progress?.let { seen -> Watched(seen, Modifier.align(Alignment.BottomStart), height = 5.dp) }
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
