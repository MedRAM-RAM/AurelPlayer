package com.medram.aurelplayer.ui.looks

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.clock
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.TitlePage
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.figures
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Geometry of the wide guide in dp. Time runs from the start edge in the reading direction, and the start edge is now. */
internal object Guide {
    const val START = 48f
    const val MINUTE = 5.6f
    const val HOURS = 132f
    const val LANES = 166f
    const val PITCH = 62f
    const val HIGH = 54f

    /** What the lane with the focus is higher than the others; those after it move down by as much. */
    const val GROW = 46f
    private const val FIRST = 8f
    private const val FOOT = 18f

    fun x(ms: Long): Float = START + ms / 60_000f * MINUTE

    fun open(n: Float, focus: Float): Float = (1f - abs(n - focus)).coerceAtLeast(0f)

    fun y(n: Float, focus: Float): Float = FIRST + n * PITCH + GROW * (n - focus).coerceIn(0f, 1f)

    /** How far the lanes have moved up in a window [room] high: one lane stays in sight above the focus, and the top one is always whole. */
    fun scroll(focus: Float, count: Int, room: Float): Float {
        val end = ceil((FIRST + (count - 1) * PITCH + HIGH + GROW + FOOT - room) / PITCH - 0.01f).coerceAtLeast(0f) * PITCH
        return ((focus - 1f) * PITCH).coerceIn(0f, end)
    }
}

internal val quietText = Color(0xFFB4B4BE)
internal val barGround = Color(0xFF20222A)
private val stepperPlate = Color(0xFF1C1E26)
private val pastBed = Color(0xFF0C0D11).copy(alpha = 0.78f)

/** Width in pixels the lanes' pictures are fetched at; a title's page starts with the same one. */
private const val LANE_PIXELS = 960
private const val KEY = "tonight"

/** Home as an evening: every title is a bar from now to the moment it ends, and the bedtime is a line across them. */
@Composable
internal fun TonightHome(lanes: List<Lane>, first: String, bed: Bed, actions: Actions, onHold: (Item) -> Unit) {
    val guide = remember { FocusRequester() }
    val sleep = remember { FocusRequester() }
    val top = remember { FocusRequester() }
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) BedPicker(bed) { picking = false }
    WideFrame { height ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth.value
            // Past the edge there is no line to draw; the time stays in sight at the end.
            val far = width - 96f
            val at = bed.at
            val x = animateFloatAsState((at?.let { Guide.x(it - bed.minute) } ?: far).coerceAtMost(far), tween(300, easing = Settle), label = "bed")
            Hours(bed.minute, at?.let { Guide.x(it - bed.minute).coerceAtMost(far) }, width)
            if (at != null) BedLine(bed, at, { x.value }, line = Guide.x(at - bed.minute) <= far) { picking = true }
            Lanes(lanes, first, bed, { if (at == null) Float.MAX_VALUE else if (Guide.x(at - bed.minute) > width) width else x.value }, width, height.value - Guide.LANES, guide, sleep, actions, onHold)
        }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 69.dp).height(44.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Text(
                eveningHeading(lanes, bed), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, lineHeight = 44.sp),
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            BedStepper(bed, sleep, up = top, down = guide)
        }
        TopBar(actions, below = sleep, enter = top, modifier = Modifier.align(Alignment.TopCenter))
    }
}

/** The half hours as faint lines with their time, except where the bedtime's [pill] stands. */
@Composable
private fun Hours(now: Long, pill: Float?, width: Float) {
    val ctx = LocalContext.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val hours = remember(now, width) { halfHours(now, ((width - Guide.START) / Guide.MINUTE).toInt()) }
    Box(
        Modifier.fillMaxSize().drawBehind {
            for (t in hours) {
                val x = Guide.x(t - now).dp.toPx()
                drawRect(Color.White.copy(alpha = 0.1f), Offset(if (rtl) size.width - x else x, Guide.HOURS.dp.toPx()), Size(1.dp.toPx(), size.height))
            }
        },
    ) {
        for (t in hours) if (pill == null || Guide.x(t - now) - pill !in -44f..102f) key(t) {
            Text(
                clock(ctx, t), style = figures.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium), color = Color(0xFFA9A9B4), textAlign = TextAlign.End,
                modifier = Modifier.offset(x = (Guide.x(t - now) - 68f).dp, y = Guide.HOURS.dp).width(60.dp),
            )
        }
    }
}

/** The clock's half hours from [now] on, for [minutes] minutes. */
internal fun halfHours(now: Long, minutes: Int, zone: TimeZone = TimeZone.getDefault()): List<Long> {
    val half = 30 * 60_000L
    val shift = zone.getOffset(now)
    val next = ((now + shift) / half + 1) * half - shift
    return (next..now + minutes * 60_000L step half).filter { it - now >= 6 * 60_000 }
}

@Composable
private fun BedLine(bed: Bed, at: Long, x: () -> Float, line: Boolean, onPick: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val seen = animateFloatAsState(if (line) 1f else 0f, tween(200), label = "line")
    val density = LocalDensity.current
    Box(
        Modifier.fillMaxSize().drawBehind {
            val at = x().dp.toPx()
            val top = (Guide.HOURS + 10f).dp.toPx()
            drawRect(Aurel.accent, Offset((if (rtl) size.width - at else at) - 1.5.dp.toPx(), top), Size(3.dp.toPx(), size.height - top), alpha = seen.value)
        },
    )
    val pull = rememberDraggableState { by ->
        val later = by / density.density / Guide.MINUTE * if (rtl) -1 else 1
        bed.drag(at + (later * 60_000).toLong())
    }
    val place = Modifier.offset { IntOffset((x() - 60f).dp.roundToPx(), (Guide.HOURS - 14f).dp.roundToPx()) }.width(120.dp).height(48.dp)
    if (television()) BedPill(at, place)
    else BedHandle(bed, at, place.draggable(pull, Orientation.Horizontal, onDragStopped = { bed.keep() }), onPick = onPick)
}

/** The bedtime on the line it belongs to. */
@Composable
internal fun BedPill(at: Long, modifier: Modifier, height: Dp = 32.dp) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(height).background(Aurel.accent, RoundedCornerShape(height / 2)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(PlayerIcons.Moon, null, tint = Aurel.accentInk, modifier = Modifier.size(17.dp))
            Text(clock(LocalContext.current, at), style = figures.copy(fontSize = 16.sp), color = Aurel.accentInk, maxLines = 1)
        }
    }
}

/** Sets the bedtime in quarters of an hour: with the arrows while the remote is on it, or with a finger. */
@Composable
private fun BedStepper(bed: Bed, focus: FocusRequester, up: FocusRequester, down: FocusRequester) {
    val ctx = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val plate by animateColorAsState(if (focused) Color.White else stepperPlate, tween(200), label = "plate")
    val ink by animateColorAsState(if (focused) Ink else Color.White, tween(200), label = "ink")
    val at = bed.at
    val time = at?.let { clock(ctx, it) }
    val text = time?.let { stringResource(R.string.tonight_bed, it) } ?: stringResource(R.string.tonight_bed_unset)
    val sooner = stringResource(R.string.tonight_sooner)
    val later = stringResource(R.string.tonight_later)
    Row(
        Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(plate).testTag("bed").focusRequester(focus).tvFocus(ring = false).onFocusChanged { focused = it.isFocused }
            .focusProperties { this.up = up; this.down = down }
            .semantics {
                contentDescription = text
                customActions = listOf(CustomAccessibilityAction(sooner) { bed.step(-1); true }, CustomAccessibilityAction(later) { bed.step(1); true })
            }
            .remote(
                onMove = { move ->
                    when (move) {
                        Move.NEXT -> { bed.step(1); true }
                        Move.BACK -> { bed.step(-1); true }
                        else -> false
                    }
                },
                onOk = { down.requestFocus() },
            ).focusable(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Quarter(PlayerIcons.Minus, sooner, ink) { bed.step(-1) }
        Text(
            text.withFigures(time), Modifier.widthIn(min = 140.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
            color = ink, textAlign = TextAlign.Center, maxLines = 1,
        )
        Quarter(PlayerIcons.Plus, later, ink) { bed.step(1) }
    }
}

@Composable
internal fun Quarter(icon: ImageVector, label: String, ink: Color, size: Dp = 48.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).focusProperties { canFocus = false }.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = ink, modifier = Modifier.size(21.dp)) }
}

/**
 * The bars. The whole list holds the focus: Up and Down go from title to title, sideways changes the number of episodes.
 * Movement changes transforms and clips; only a bar whose episodes change is laid out again.
 */
@Composable
private fun Lanes(
    lanes: List<Lane>, first: String, bed: Bed, line: () -> Float, width: Float, room: Float, focus: FocusRequester, up: FocusRequester, actions: Actions, onHold: (Item) -> Unit,
) {
    val ctx = LocalContext.current
    val tv = television()
    val scope = rememberCoroutineScope()
    val plans = LocalScene.current.plans
    val words = timeWords()
    val places = rememberPlaces()
    if (KEY !in places) places.start(KEY, first)
    val ids = lanes.map { it.id }
    val index = places.index(KEY, ids)
    val lane = lanes[index]
    var focused by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    val at = remember { Animatable(index.toFloat()) }
    LaunchedEffect(index, held) { if (!held) at.animateTo(index.toFloat(), tween(420, easing = Settle)) }
    LearnFollowing(rememberSettled(lane.item), plans)
    val hint = stringResource(R.string.tonight_episode_hint).takeIf { tv && lane.parts.size == 1 && plans.hasMore(lane.item) }
    val facts = laneFacts(lane, words, hint)
    val end = bed.minute + lane.ms
    val said = listOfNotNull(lane.item.seriesName ?: lane.item.name, facts, stringResource(R.string.tonight_ends) + " " + clock(ctx, end), gap(end, bed.at, words)).joinToString(", ")
    fun walk(by: Int): Boolean {
        val to = index + by
        if (to in lanes.indices) places.put(KEY, ids, to)
        return to in lanes.indices
    }
    val pitch = with(LocalDensity.current) { Guide.PITCH.dp.toPx() }
    val pull = rememberDraggableState { by ->
        scope.launch(start = CoroutineStart.UNDISPATCHED) { at.snapTo((at.value - by / pitch).coerceIn(0f, lanes.lastIndex.toFloat())) }
        places.put(KEY, ids, at.value.roundToInt().coerceIn(lanes.indices))
    }
    val sight by remember(lanes.size, room) {
        derivedStateOf {
            val top = Guide.scroll(at.value, lanes.size, room)
            floor((top - Guide.GROW - 12f) / Guide.PITCH).toInt().coerceAtLeast(0)..((top + room) / Guide.PITCH).toInt().coerceAtMost(lanes.lastIndex)
        }
    }
    Box(
        Modifier.fillMaxSize().padding(top = Guide.LANES.dp).clipToBounds().testTag("rows").focusRequester(focus).tvFocus(initial = true, ring = false).onFocusChanged { focused = it.isFocused }
            .focusProperties { this.up = up }
            .semantics { contentDescription = said; role = Role.Button }
            .remote(
                onMove = { move ->
                    when (move) {
                        Move.DOWN -> { walk(1); true }
                        Move.UP -> walk(-1)
                        Move.NEXT -> { plans.change(lane.item, 1); true }
                        Move.BACK -> { plans.change(lane.item, -1); true }
                    }
                },
                onOk = { actions.open(lane.item) }, onHold = { onHold(lane.item) }, onPlay = { actions.play(lane.item, false) },
            )
            .then(
                if (tv) Modifier else Modifier.draggable(
                    pull, Orientation.Vertical, onDragStarted = { held = true },
                    onDragStopped = { speed ->
                        places.put(KEY, ids, (at.value - speed * 0.12f / pitch).roundToInt().coerceIn(lanes.indices))
                        held = false
                    },
                ),
            ).focusable(),
    ) {
        val ring = animateFloatAsState(if (focused) 1f else 0f, tween(200), label = "ring")
        lanes.forEachIndexed { n, one ->
            if (n in sight || n == sight.last + 1) key(one.id) {
                LaneBar(
                    one, n, chosen = n == index, facts = if (n == index) facts else null, now = bed.minute, bed = bed.at, focus = { at.value }, ring = { if (n == index) ring.value else 0f }, line = line, width = width,
                    modifier = Modifier.graphicsLayer { translationY = -Guide.scroll(at.value, lanes.size, room).dp.toPx() },
                    steps = if (!tv && n == index && one.item.kind == ItemKind.EPISODE) { by -> plans.change(one.item, by) } else null,
                    onHold = { onHold(one.item) },
                ) { if (n == index) actions.open(one.item) else places.put(KEY, ids, n) }
            }
        }
    }
}

private const val FULL = Guide.HIGH + Guide.GROW
private const val CORNER = 6f

/** One title: its picture from now to its end, the name at the start of it and the time at the end. A short bar has both beside it. */
@Composable
private fun LaneBar(
    lane: Lane, n: Int, chosen: Boolean, facts: String?, now: Long, bed: Long?, focus: () -> Float, ring: () -> Float, line: () -> Float, width: Float,
    modifier: Modifier, steps: ((Int) -> Unit)?, onHold: () -> Unit, onTap: () -> Unit,
) {
    val ctx = LocalContext.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val words = timeWords()
    val place = animateFloatAsState(n.toFloat(), tween(420, easing = Settle), label = "lane")
    fun open() = Guide.open(place.value, focus())
    val live by remember { derivedStateOf { Guide.open(place.value, focus()) > 0.02f } }
    // The line under the name leaves with the opening, so it is kept until the lane has closed.
    val last = remember { arrayOfNulls<String>(1) }
    SideEffect { last[0] = if (chosen) facts else if (live) last[0] else null }
    val under = if (chosen) facts else last[0].takeIf { live }

    val end = now + lane.ms
    val late = bed != null && end > bed
    val length = (lane.minutes * Guide.MINUTE).coerceAtMost(width - Guide.START + CORNER)
    val long = animateFloatAsState(length, tween(420, easing = Settle), label = "length")
    // The end of a bar that leaves the screen is written at its edge.
    val room = min(length, width - Guide.START - 30f)
    val inside = length >= if (!chosen) 200f else if (steps != null || lane.item.kind == ItemKind.EPISODE) 440f else 270f
    val within = animateFloatAsState(if (inside) 1f else 0f, tween(220), label = "inside")
    /** How far the end time steps back when the bedtime line would run through it. */
    fun clear(): Float {
        val behind = room - 18f + 10f - (line() - Guide.START)
        return if (behind > 0f && behind < lerp(54f, 82f, open()) + 18f) behind else 0f
    }
    val spare = width - Guide.START - length - 40f
    val gap = if (chosen && late) gap(end, bed, words) else null
    val line2 = if (gap != null && inside && spare < 190f) listOfNotNull(under, gap).joinToString(DOT) else under
    val name = lane.item.seriesName ?: lane.item.name

    Box(
        modifier.fillMaxWidth().height(FULL.dp).graphicsLayer { translationY = Guide.y(place.value, focus()).dp.toPx() },
    ) {
        Box(
            Modifier.padding(start = Guide.START.dp).layout { measurable, _ ->
                val w = long.value.dp.roundToPx()
                val bar = measurable.measure(Constraints.fixed(w, FULL.dp.roundToPx()))
                layout(w, bar.height) { bar.place(0, 0) }
            }.drawBehind {
                val seen = open() * ring()
                if (seen <= 0f) return@drawBehind
                val out = 1.5.dp.toPx()
                val round = CornerRadius((CORNER + 1.5f).dp.toPx())
                val box = Rect(-out, -out, size.width + out, (Guide.HIGH + Guide.GROW * open()).dp.toPx() + out)
                val shape = Path().apply {
                    addRoundRect(if (rtl) RoundRect(box, topRight = round, bottomRight = round) else RoundRect(box, topLeft = round, bottomLeft = round))
                }
                drawPath(shape, Color.White, seen, Stroke(3.dp.toPx()))
            },
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { clip = true; shape = BarShape((Guide.HIGH + Guide.GROW * open()).dp.toPx(), CORNER.dp.toPx(), rtl) }.background(barGround)
                    .focusProperties { canFocus = false }.combined(onTap, onHold),
            ) {
                val middle = Modifier.graphicsLayer { translationY = -(Guide.GROW * (1f - open()) / 2f).dp.toPx() }
                AsyncImage(rememberPicture(lane.item.picture, LANE_PIXELS), null, Modifier.fillMaxSize().then(middle), contentScale = ContentScale.Crop, alignment = laneCrop)
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        drawRect(shade(size.width, rtl, lerp(330f, 500f, open()).dp.toPx(), startShade), alpha = within.value)
                        drawRect(shade(size.width, !rtl, (170f + clear()).dp.toPx(), endShade), alpha = within.value)
                        fun fill(from: Float, to: Float, color: Color) {
                            val a = from.dp.toPx(); val b = to.dp.toPx()
                            if (b > a) drawRect(color, Offset(if (rtl) size.width - b else a, 0f), Size(b - a, size.height))
                        }
                        val sleep = line() - Guide.START
                        if (sleep < size.width / density) { fill(sleep, size.width / density, pastBed); fill(sleep - 1.5f, sleep + 1.5f, Aurel.accent) }
                        var cut = 0f
                        for (part in lane.parts.dropLast(1)) {
                            cut += (part.leftMs ?: 0) / 60_000f * Guide.MINUTE
                            fill(cut - 2f, cut + 2f, guideGround)
                        }
                    },
                )
                if (within.value > 0f || inside) Box(Modifier.fillMaxSize().then(middle).graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = within.value }) {
                    LaneWords(name, line2, { open() }, Modifier.align(Alignment.CenterStart).padding(start = 18.dp).widthIn(max = ((room - 130f) / if (chosen) 1f else SMALL).coerceAtLeast(40f).dp), steps, lane)
                    // Counted from the start, so it stays on screen when the bar does not.
                    LaneEnd(
                        clock(ctx, end), late, { open() },
                        Modifier.align(Alignment.CenterStart).graphicsLayer { translationX = clear().dp.toPx() * if (rtl) 1 else -1 }.width(room.dp).padding(end = 18.dp),
                    )
                }
            }
        }
        if (within.value < 1f || !inside || gap != null) Row(
            Modifier.height(FULL.dp).offset { IntOffset((Guide.START + long.value + 16f).dp.roundToPx(), 0) }.graphicsLayer { translationY = -(Guide.GROW * (1f - open()) / 2f).dp.toPx() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!inside || within.value < 1f) {
                val beside = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = 1f - within.value }.drawBehind {
                    // The lines of the hours and the bedtime stop short of the words.
                    val half = lerp(16f, 32f, open()).dp.toPx()
                    drawRect(guideGround, Offset(-4.dp.toPx(), size.height / 2 - half), Size(size.width + 8.dp.toPx(), half * 2))
                }
                var wide by remember { mutableIntStateOf(0) }
                LaneEnd(clock(ctx, end), late, { open() }, beside.onSizeChanged { wide = it.width }, start = true)
                LaneWords(
                    name, line2, { open() },
                    beside.graphicsLayer { translationX = (if (rtl) 1 else -1) * wide * (1f - lerp(END_SMALL, 1f, open())) }.padding(start = 16.dp).widthIn(max = (spare - 80f).coerceIn(80f, 420f).dp), steps, lane,
                )
            }
            if (gap != null && (!inside || spare >= 190f)) Text(
                gap, Modifier.padding(start = if (inside) 0.dp else 24.dp).graphicsLayer { alpha = open() }, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), color = quietText, maxLines = 1,
            )
        }
    }
}

/** Sizes of a closed lane's texts, as parts of the open ones: movement scales them instead of setting them again. */
private const val SMALL = 17f / 22f
private const val END_SMALL = 18f / 28f

@Composable
private fun LaneWords(name: String, facts: String?, open: () -> Float, modifier: Modifier, steps: ((Int) -> Unit)?, lane: Lane) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val edge = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Text(
            name, style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 31.sp, fontWeight = FontWeight.Medium), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer {
                val scale = lerp(SMALL, 1f, open())
                scaleX = scale; scaleY = scale; transformOrigin = edge
                translationY = if (facts != null) -14.dp.toPx() * open() else 0f
            },
        )
        val below = Modifier.graphicsLayer { translationY = 16.dp.toPx(); alpha = ((open() - 0.3f) / 0.7f).coerceIn(0f, 1f) }
        if (steps != null) Row(below.offset(x = (-13).dp), verticalAlignment = Alignment.CenterVertically) {
            Quarter(PlayerIcons.Minus, stringResource(R.string.tonight_fewer), Color.White, 44.dp) { steps(-1) }
            Text(episodesCount(lane.parts.size), Modifier.widthIn(min = 84.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), color = Color.White, textAlign = TextAlign.Center, maxLines = 1)
            Quarter(PlayerIcons.Plus, stringResource(R.string.tonight_more), Color.White, 44.dp) { steps(1) }
        }
        else if (facts != null) Text(facts, below, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp), color = Color.White.copy(alpha = 0.88f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LaneEnd(time: String, late: Boolean, open: () -> Float, modifier: Modifier, start: Boolean = false) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val edge = TransformOrigin(if (rtl == start) 1f else 0f, 0.5f)
    Text(
        time, style = figures.copy(fontSize = 28.sp, lineHeight = 36.sp), color = if (late) quietText else Color.White, maxLines = 1, textAlign = if (start) TextAlign.Start else TextAlign.End,
        modifier = modifier.graphicsLayer { val scale = lerp(END_SMALL, 1f, open()); scaleX = scale; scaleY = scale; transformOrigin = edge },
    )
}

private val laneCrop: Alignment = BiasAlignment(0f, -0.36f)
private val guideGround = Color(0xFF0C0D11)
private val startShade = arrayOf(0f to 0.8f, 0.52f to 0.46f, 1f to 0f)
private val endShade = arrayOf(0f to 0.76f, 0.47f to 0.5f, 1f to 0f)

/** Darkens [reach] pixels from one side of a bar, the right one when [right] is true. */
private fun shade(width: Float, right: Boolean, reach: Float, steps: Array<Pair<Float, Float>>): Brush {
    val from = if (right) width else 0f
    return Brush.horizontalGradient(*Array(steps.size) { steps[it].first to Color.Black.copy(alpha = steps[it].second) }, startX = from, endX = if (right) width - reach else reach)
}

/** The upper [height] of a bar, rounded where it starts. The rounding of the other side lies outside the bar, so its end is sharp. */
private class BarShape(private val height: Float, private val corner: Float, private val rtl: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(if (rtl) -corner else 0f, 0f, if (rtl) size.width else size.width + corner, height, CornerRadius(corner)))
}

private val tonightFoot = Brush.verticalGradient(0.18f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.72f), 1f to Color.Black.copy(alpha = 0.95f))

/** A title for the remote: what it is at the start side, and at the end side the time it would be over. */
@Composable
internal fun TonightTitle(page: TitlePage, actions: Actions, onHold: (Item) -> Unit) {
    val scene = LocalScene.current
    val shown = pageShown()
    val rows = page.rows()
    val places = rememberPlaces()
    page.startAtNext(places)
    var below by rememberSaveable { mutableStateOf(false) }
    val under = below && rows.isNotEmpty()
    BackHandler(enabled = under && shown) { below = false }
    val strip = remember { FocusRequester() }
    WideFrame {
        Backdrop(page.item.picture, Modifier.fillMaxSize(), first = sized(page.item.picture, LANE_PIXELS))
        Box(Modifier.fillMaxSize().drawBehind { drawRect(tonightFoot) })
        AnimatedVisibility(
            !under, Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(300, 60)) + slideInVertically(tween(500, easing = Settle)) { -it / 8 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(420, easing = Settle)) { -it / 8 },
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, bottom = 72.dp)) { Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    TitleArt(page.item, 300.dp, 100.dp, align = Alignment.BottomStart, style = MaterialTheme.typography.displaySmall)
                    Text(
                        facts(page.item, timeWords()).wholeFacts(), Modifier.padding(top = 18.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
                        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Synopsis(page.item.overview, Modifier.padding(top = 4.dp).offset(x = (-8).dp).width(536.dp), TextAlign.Start, size = 17, inset = 8.dp)
                    val file = fileFacts(page.item, page.item.tech ?: page.target?.tech)
                    if (file.isNotEmpty()) Text(
                        file, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 22.sp), color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                page.target?.let { EndTime(it, 72) }
            }
            TitleButtons(page, actions, Modifier.padding(top = 16.dp).offset(x = (-20).dp), onDown = { if (rows.isNotEmpty()) { below = true; true } else false }) }
        }
        if (!under && rows.isNotEmpty()) BelowHint(rows.first().name, Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 26.dp)) { below = true }
        AnimatedVisibility(under, Modifier.fillMaxSize(), enter = fadeIn(tween(300)), exit = fadeOut(tween(220))) {
            Box(Modifier.fillMaxSize()) {
                StageScene(scene)
                StageRows(rows, places, strip, onUp = { below = false }, behind = page.item, onHold = onHold, onOpen = actions::openListed, onPlay = actions::start)
            }
        }
    }
}
