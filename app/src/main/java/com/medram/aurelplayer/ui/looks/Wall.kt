package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.ui.theme.LocalAppParts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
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
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.TitlePage
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/**
 * Geometry of the wall in dp, counted from the start edge. The focused poster opens to the width of a still and pushes the
 * ones after it aside. The focus is a fraction while it moves on, and `on` says how far its row is the current one.
 */
internal object Wall {
    const val START = 192f
    const val POSTER = 114f
    const val OPEN = 304f
    const val HIGH = 171f
    const val PITCH = 181f
    private const val STEP = 124f

    /** Posters that stay in sight before the focused one. */
    private const val BEFORE = 2

    /** Where the current row rests once the wall has left its first row. */
    private const val REST = 209f

    fun shift(focus: Float): Float = (focus - BEFORE).coerceAtLeast(0f)

    fun x(n: Int, focus: Float, on: Float): Float = (n - shift(focus)) * STEP + (OPEN - POSTER) * on * (n - focus).coerceIn(0f, 1f)

    fun open(n: Int, focus: Float, on: Float): Float = on * (1f - abs(n - focus)).coerceAtLeast(0f)

    /** How far the wall has moved up when [row] is current. */
    fun scroll(row: Float, rows: Int, first: Float, height: Float): Float {
        val end = (first + rows * PITCH + 38f - height).coerceAtLeast(0f)
        fun rest(r: Int) = (first + r * PITCH - REST).coerceIn(0f, end)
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

/** Home as a wall of posters for the remote. The bar with the other pages is its top and leaves with it. */
@Composable
internal fun WallHome(rows: List<Shelf>, actions: Actions, onHold: (Item) -> Unit) {
    val places = rememberPlaces()
    val wall = remember { FocusRequester() }
    val top = rememberTopMenu { rows.firstOrNull()?.let { places.row = it.key } }
    val row = rememberWallRow(rows, places)
    WideFrame { height ->
        WallRows(rows, places, row, wall, FIRST, height, actions::openSlot, onHold, actions::start, up = top.enter)
        TopBar(actions, below = wall, menu = top, modifier = Modifier.align(Alignment.TopCenter).graphicsLayer { translationY = -Wall.scroll(row.value, rows.size, FIRST, height.value).dp.toPx() })
    }
}

private const val FIRST = 88f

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
    rows: List<Shelf>, places: Places, row: Animatable<Float, AnimationVector1D>, focus: FocusRequester, first: Float, height: Dp, onOpen: (Slot) -> Unit,
    onHold: ((Item) -> Unit)? = null, onPlay: ((Item) -> Unit)? = null, up: FocusRequester? = null, onUp: (() -> Unit)? = null, modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    val scene = LocalScene.current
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
        val y = first + index * Wall.PITCH - Wall.scroll(index.toFloat(), rows.size, first, height.value)
        if (chosen is Slot.Title) scene.openFrom(Wall.START + Wall.x(at, at.toFloat(), 1f), y, Wall.OPEN, Wall.HIGH)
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
            floor(top / Wall.PITCH).toInt().coerceAtLeast(0)..((top + height.value) / Wall.PITCH).toInt().coerceAtMost(rows.lastIndex)
        }
    }
    Box(
        modifier.fillMaxSize().testTag("rows").focusRequester(focus).tvFocus(initial = true, ring = false).onFocusChanged { focused = it.isFocused }
            .focusProperties { if (up != null) this.up = up }
            .semantics { contentDescription = "${shelf.name}, $name"; role = Role.Button }
            .remote(
                onMove = { move ->
                    when (move) {
                        Move.NEXT -> walk(1)
                        Move.BACK -> walk(-1)
                        Move.DOWN -> { turn(1); true }
                        Move.UP -> turn(-1) || (onUp?.let { it(); true } ?: (up == null))
                    }
                },
                onOk = { open() },
                onHold = onHold?.let { hold -> { title?.let(hold) } },
                onPlay = onPlay?.let { play -> { title?.let(play) } },
            ).focusable(),
    ) {
        val ring = animateFloatAsState(if (focused) 1f else 0f, tween(200), label = "ring")
        for (n in rows.indices) if (n in sight || n == ahead + 2 || n == ahead - 2) key(rows[n].key) {
            WallRow(
                rows[n], places, current = n == index, on = { (1f - abs(row.value - n)).coerceAtLeast(0f) }, ring = { ring.value },
                modifier = Modifier.graphicsLayer { translationY = (first + n * Wall.PITCH - Wall.scroll(row.value, rows.size, first, height.value)).dp.toPx() },
            ) { to ->
                val own = rows[n].slots()
                if (n == index && to == at) open() else { places.row = rows[n].key; places.put(rows[n].key, own.map { it.id }, to) }
            }
        }
    }
}

/** Width in pixels the open card's picture is fetched at; the page that grows out of it starts with the same one. */
internal const val CARD_PIXELS = 640

@Composable
private fun WallRow(shelf: Shelf, places: Places, current: Boolean, on: () -> Float, ring: () -> Float, modifier: Modifier, onTap: (Int) -> Unit) {
    val slots = shelf.slots()
    val ids = slots.map { it.id }
    val at = places.index(shelf.key, ids)
    val focus = remember { Animatable(at.toFloat()) }
    LaunchedEffect(at) { focus.animateTo(at.toFloat(), tween(420, easing = Settle)) }
    val rest = rememberSettled(at)
    val from by remember { derivedStateOf { (Wall.shift(focus.value).toInt() - 1).coerceAtLeast(0) } }
    Box(modifier.fillMaxWidth().height(Wall.HIGH.dp)) {
        Column(Modifier.padding(start = 48.dp).width(132.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            // Solid greys: the joined letters of this face overlap, and transparency would show it.
            BasicText(
                shelf.name, style = MaterialTheme.typography.titleLarge.copy(fontSize = 25.sp, lineHeight = 30.sp), color = { grey(0.63f + 0.37f * on()) },
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            if (shelf.items.isNotEmpty()) BasicText(
                pluralStringResource(R.plurals.titles_count, shelf.items.size).format(Locale.ROOT, shelf.items.size),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = { grey(0.5f + 0.18f * on()) },
            )
        }
        Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = 0.78f + 0.22f * on() }) {
            for (n in from..(from + 8).coerceAtMost(slots.lastIndex)) key(n) {
                WallCard(slots[n], n, { focus.value }, on, ring, open = current && n == rest, still = shelf.key == "episodes") { onTap(n) }
            }
        }
    }
}

private fun grey(light: Float) = Color(light, light, light + 0.02f * (1f - light))

/** A poster that opens into a card. What the open card says is added only once the focus rests on it. */
@Composable
private fun BoxScope.WallCard(slot: Slot, n: Int, focus: () -> Float, on: () -> Float, ring: () -> Float, open: Boolean, still: Boolean, onTap: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val item = (slot as? Slot.Title)?.item
    val live by remember(n) { derivedStateOf { Wall.open(n, focus(), on()) > 0.02f } }
    val dressed = remember { booleanArrayOf(false) }
    val dress = open || (dressed[0] && live)
    SideEffect { dressed[0] = dress }
    val corner = (LocalAppParts.current.corner ?: 6).dp
    val line = Color(LocalAppParts.current.progress)
    fun wide() = Wall.POSTER + (Wall.OPEN - Wall.POSTER) * Wall.open(n, focus(), on())
    Box(
        Modifier.align(Alignment.TopStart).padding(start = Wall.START.dp).size(Wall.OPEN.dp, Wall.HIGH.dp).graphicsLayer {
            compositingStrategy = CompositingStrategy.ModulateAlpha
            val x = Wall.x(n, focus(), on()).dp.toPx()
            translationX = if (rtl) -x else x
            // A poster that passes under the row's name is gone before it gets there.
            alpha = (1f + 2f * (n - Wall.shift(focus()))).coerceIn(0f, 1f)
        }.drawBehind {
            val seen = Wall.open(n, focus(), on()) * ring()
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
                Modifier.size(Wall.POSTER.dp, Wall.HIGH.dp).graphicsLayer {
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    if (bare) alpha = (1f - 2f * Wall.open(n, focus(), on())).coerceIn(0f, 1f)
                },
            ) { PosterFace(slot, still) }
            if (dress) CardFace(slot, still) { Wall.open(n, focus(), on()) }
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
private fun BoxScope.CardFace(slot: Slot, still: Boolean, amount: () -> Float) {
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
    val beside = if (wide == null && slot.picture(still) != null) Wall.POSTER.dp else 0.dp
    Column(
        Modifier.align(Alignment.BottomStart).padding(start = beside).width(Wall.OPEN.dp - beside).padding(16.dp).graphicsLayer {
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
        else if (item != null) TitleArt(item, if (beside > 0.dp) 158.dp else 150.dp, 54.dp, align = Alignment.BottomStart, style = MaterialTheme.typography.titleLarge)
        val line = when (slot) {
            is Slot.Title -> if (slot.item.missing) words.airing(slot.item) else if (still) slot.item.leftMs?.takeIf { slot.item.positionMs > 0 }?.let(words::left) ?: slot.item.runtimeMs?.takeIf { it > 0 }?.let(words::duration).orEmpty() else facts(slot.item, words)
            is Slot.Who -> slot.person.role.orEmpty()
            is Slot.All -> stringResource(R.string.library_all_hint)
        }
        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val titleBottom = Brush.verticalGradient(0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))

/** 0 while a page is folded into the card it opened from, 1 once it fills the screen. It folds only when it is left with Back. */
@Composable
internal fun pageOpening(): State<Float> {
    val scope = LocalPageScope.current ?: return remember { mutableFloatStateOf(1f) }
    val popped = LocalPopped.current
    // A page that was open before comes back open; only its first visit starts from the card.
    val seen = rememberSaveable { booleanArrayOf(false) }
    val start = remember { if (seen[0]) 1f else 0f }
    SideEffect { seen[0] = true }
    return scope.transition.animateFloat({ tween(500, easing = Settle) }, label = "opening") { state ->
        when (state) {
            EnterExitState.PreEnter -> start
            EnterExitState.Visible -> 1f
            EnterExitState.PostExit -> if (popped) 0f else 1f
        }
    }
}

/** A title for the remote: its card of the wall grown to the whole screen, the words and choices on the start side. */
@Composable
internal fun WallTitle(page: TitlePage, actions: Actions, onHold: (Item) -> Unit) {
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
    val wall = remember { FocusRequester() }
    val opening = pageOpening()
    val card = rememberSaveable { scene.takeCard() ?: FloatArray(0) }
    val dim = animateFloatAsState(if (under) 0.86f else 0f, tween(420, easing = Settle), label = "dim")
    WideFrame { height ->
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val v = opening.value
                // The last bit is a fade, so the words on the card come back softly.
                alpha = (v / if (card.isEmpty()) 1f else 0.06f).coerceIn(0f, 1f)
                if (card.isNotEmpty() && v < 1f) {
                    val (start, top, wide) = card
                    val scale = lerp(wide.dp.toPx() / size.width, 1f, v)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale; scaleY = scale
                    translationX = lerp(if (rtl) size.width - (start + wide).dp.toPx() else start.dp.toPx(), 0f, v)
                    translationY = lerp(top.dp.toPx(), 0f, v)
                    shape = RoundedCornerShape(6.dp * (1f - v) / scale)
                    clip = true
                }
            }.background(Color.Black),
        ) {
            Backdrop(page.item.picture, Modifier.fillMaxSize(), still = true, first = sized(page.item.picture, CARD_PIXELS))
            Box(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(sideShade(Color.Black, size.width, rtl), alpha = opening.value)
                    drawRect(titleBottom, alpha = opening.value)
                    if (dim.value > 0f) drawRect(Color.Black, alpha = dim.value)
                },
            )
        }
        val side = with(LocalDensity.current) { 24.dp.roundToPx() } * if (rtl) 1 else -1
        AnimatedVisibility(
            !under, Modifier.align(Alignment.CenterStart),
            enter = fadeIn(tween(300, 60)) + slideInVertically(tween(500, easing = Settle)) { -it / 8 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(420, easing = Settle)) { -it / 8 },
        ) {
            Column(
                // The part is as wide as its margin, or the plate that reaches into it would be cut while it fades.
                Modifier.part(fadeIn(tween(300, 120)) + slideInHorizontally(tween(500, easing = Settle)) { side }, fadeOut(tween(140)))
                    .padding(start = 48.dp).width(400.dp),
            ) {
                TitleArt(page.item, 300.dp, 100.dp, align = Alignment.BottomStart, style = MaterialTheme.typography.displaySmall)
                Text(
                    facts(page.item, timeWords()).wholeFacts(), Modifier.padding(top = 20.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
                    color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val many = page.resumable
                Synopsis(page.item.overview, Modifier.padding(top = 6.dp).offset(x = (-8).dp).width(408.dp), TextAlign.Start, size = 17, inset = 8.dp, lines = if (many) 2 else 3)
                val file = fileFacts(page.item, page.item.tech ?: page.target?.tech)
                if (file.isNotEmpty()) Text(
                    file, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 22.sp), color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                TitleChoices(
                    page, actions, Modifier.focusRequester(buttons).then(if (people.isEmpty()) Modifier else Modifier.focusProperties { up = actors }).padding(top = 16.dp).offset(x = (-18).dp).width(318.dp), height = if (many) 44.dp else 48.dp,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                ) { if (rows.isNotEmpty()) { below = true; true } else false }
            }
        }
        if (!under && people.isNotEmpty()) CastShelf(page, actions, actors, buttons)
        if (!under && rows.isNotEmpty()) BelowHint(rows.first().name, Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 26.dp)) { below = true }
        AnimatedVisibility(
            under, enter = fadeIn(tween(300)) + slideInVertically(tween(500, easing = Settle)) { it / 3 }, exit = fadeOut(tween(200)) + slideOutVertically(tween(420, easing = Settle)) { it / 3 },
            modifier = Modifier.part(fadeIn(tween(200)), fadeOut(tween(140))),
        ) {
            Box(Modifier.fillMaxSize()) {
                val row = rememberWallRow(rows, places)
                WallRows(rows, places, row, wall, FIRST, height, actions::openListed, onHold, actions::start, onUp = { below = false })
                Text(
                    page.item.name, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 48.dp, end = 48.dp, top = 30.dp).graphicsLayer { translationY = -Wall.scroll(row.value, rows.size, FIRST, height.value).dp.toPx() },
                )
            }
        }
    }
}
