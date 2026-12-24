package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.theme.LocalAppParts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Bedtime
import com.medram.aurelplayer.core.Ground
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.clock
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.rememberTitleToggle
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.figures
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Width of the column with the hours, at the start side. */
private const val AXIS = 104f
private const val BANNER = 98f

/** A banner shorter than this has its name and time below it. */
private const val ROOMY = 130f
private val sheetGround = Color(0xFF16181F)
private val sheetShade = Brush.verticalGradient(0.24f to Color.Transparent, 0.56f to sheetGround.copy(alpha = 0.4f), 1f to sheetGround)

/** The evening on a phone: titles hang from now, as long as they last, and the bedtime is a line to drag. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TonightPhone(lanes: List<Lane>, bed: Bed, actions: Actions, onHold: (Item) -> Unit, onRefresh: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    // It stays for the visit: gone at the first touch, it would move the line away from the finger.
    val hint = rememberSaveable { bed.untouched && bed.at != null }
    TallFrame(Modifier.background(Look.TONIGHT.ground)) { height ->
        PullToRefreshBox(isRefreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
            // Nothing scrolls here; the column only hands a pull from the top to the box around it.
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Column(Modifier.fillMaxWidth().height(height).padding(bottom = LocalFoot.current).windowInsetsPadding(WindowInsets.statusBars)) {
                    Text(
                        eveningHeading(lanes, bed), Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp),
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 38.sp, lineBreak = LineBreak.Heading), color = Color.White,
                    )
                    if (hint) Text(
                        stringResource(R.string.tonight_drag), Modifier.padding(start = 24.dp, end = 24.dp, top = 2.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = quietText,
                    )
                    Hanging(lanes, bed, Modifier.padding(top = 20.dp).weight(1f), onOpen = { chosen = it.id }, onHold = { onHold(it.item) }) { picking = true }
                }
            }
        }
    }
    lanes.find { it.id == chosen }?.let { TonightSheet(it, bed, actions) { chosen = null } }
    if (picking) BedPicker(bed) { picking = false }
}

@Composable
private fun Hanging(lanes: List<Lane>, bed: Bed, modifier: Modifier, onOpen: (Lane) -> Unit, onHold: (Lane) -> Unit, onPick: () -> Unit) {
    val ctx = LocalContext.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth().clipToBounds()) {
        val room = maxHeight.value
        val scale = (room / 162f).coerceIn(3f, 4.2f)
        val now = bed.minute
        val at = bed.at
        fun y(t: Long) = (t - now) / 60_000f * scale
        val foot = room - 30f
        // Below the foot there is no line to draw; the time stays in sight there.
        val beyond = at == null || y(at) > foot
        val target = if (at == null) foot else y(at).coerceAtMost(foot)
        val line = remember { Animatable(target) }
        var held by remember { mutableStateOf(false) }
        LaunchedEffect(target, held) { if (!held) line.animateTo(target, tween(300, easing = Settle)) }
        val hours = remember(now, room) { halfHours(now, (room / scale).toInt()) }
        Box(
            Modifier.fillMaxSize().drawBehind {
                val from = AXIS.dp.toPx()
                for (t in hours) drawRect(Color.White.copy(alpha = 0.1f), Offset(if (rtl) 0f else from, y(t).dp.toPx()), Size(size.width - from, 1.dp.toPx()))
                if (!beyond || held) drawRect(Aurel.accent, Offset(0f, line.value.dp.toPx() - 1.5.dp.toPx()), Size(size.width, 3.dp.toPx()))
            },
        ) {
            val time = figures.copy(fontSize = 14.sp, lineHeight = 20.sp)
            Text(clock(ctx, now), Modifier.padding(start = 20.dp, top = 2.dp), style = time, color = Color.White)
            for (t in hours) if (at == null || abs(t - at) >= 9 * 60_000) key(t) {
                Text(clock(ctx, t), Modifier.offset(x = 20.dp, y = (y(t) - 10f).dp), style = time.copy(fontWeight = FontWeight.Medium), color = Color(0xFFA9A9B4))
            }
        }
        val list = rememberLazyListState()
        val order = lanes.map { it.id }
        val before = remember { arrayOf(order) }
        // The row stays where it is when the order changes, instead of following the title that stood first.
        SideEffect {
            if (before[0] != order) {
                before[0] = order
                list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
            }
        }
        LazyRow(
            Modifier.padding(start = AXIS.dp).fillMaxSize(), state = list, contentPadding = PaddingValues(start = 4.dp, end = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(lanes, key = { it.id }, contentType = { "banner" }) { lane ->
                Banner(
                    lane, now, at, scale, room, { if (at == null || beyond && !held) Float.MAX_VALUE else line.value },
                    Modifier.animateItem(placementSpec = tween(420, easing = Settle)), { onOpen(lane) }, { onHold(lane) },
                )
            }
        }
        if (at != null) {
            val pull = rememberDraggableState { by ->
                val to = (line.value + by / density.density).coerceIn(0f, foot)
                scope.launch(start = CoroutineStart.UNDISPATCHED) { line.snapTo(to) }
                bed.drag(now + (to / scale * 60_000).toLong())
            }
            BedHandle(
                bed, at, Modifier.offset { IntOffset(8.dp.roundToPx(), (line.value - 24f).dp.roundToPx()) }.height(48.dp)
                    .draggable(pull, Orientation.Vertical, onDragStarted = { held = true }, onDragStopped = { held = false; bed.keep() }),
                height = 34.dp, onPick = onPick,
            )
        } else TextAction(
            stringResource(R.string.tonight_bed_unset), onPick, Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 10.dp).background(Look.TONIGHT.ground, RoundedCornerShape(12.dp)),
            icon = PlayerIcons.Moon, height = 48.dp, padding = 12.dp,
        )
    }
}

/** The bedtime for fingers: drag it along, or tap it for the exact time. */
@Composable
internal fun BedHandle(bed: Bed, at: Long, modifier: Modifier, height: Dp = 32.dp, onPick: () -> Unit) {
    val name = stringResource(R.string.tonight_bed, clock(LocalContext.current, at))
    val sooner = stringResource(R.string.tonight_sooner)
    val later = stringResource(R.string.tonight_later)
    BedPill(
        at,
        modifier.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onPick).clearAndSetSemantics {
            contentDescription = name
            role = Role.Button
            onClick { onPick(); true }
            customActions = listOf(CustomAccessibilityAction(sooner) { bed.step(-1); true }, CustomAccessibilityAction(later) { bed.step(1); true })
        },
        height,
    )
}

private val bannerShade = Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color.Black.copy(alpha = 0.6f), 1f to Color.Black.copy(alpha = 0.9f))

/** One title, hanging from now down to its end. */
@Composable
private fun Banner(lane: Lane, now: Long, bed: Long?, scale: Float, room: Float, line: () -> Float, modifier: Modifier, onOpen: () -> Unit, onHold: () -> Unit) {
    val ctx = LocalContext.current
    val words = timeWords()
    val end = now + lane.ms
    val late = bed != null && end > bed
    val length = lane.minutes * scale
    val round = (LocalAppParts.current.corner ?: 8).dp
    val ground = Look.TONIGHT.ground
    val long = animateFloatAsState(length.coerceAtMost(room), tween(420, easing = Settle), label = "length")
    val roomy = length >= ROOMY
    val name = lane.item.seriesName ?: lane.item.name
    val time = clock(ctx, end)
    val said = listOfNotNull(name, stringResource(R.string.tonight_ends) + " " + time, gap(end, bed, words)).joinToString(", ")
    Box(modifier.width(BANNER.dp).fillMaxHeight().combined(onOpen, onHold).semantics { contentDescription = said }) {
        Box(
            Modifier.layout { measurable, limits ->
                val h = long.value.dp.roundToPx()
                val banner = measurable.measure(Constraints.fixed(limits.maxWidth, h))
                layout(banner.width, h) { banner.place(0, 0) }
            }.clip(RoundedCornerShape(bottomStart = round, bottomEnd = round)).background(barGround),
        ) {
            // The wide picture: a poster has its own large letters, which would run into the name and time.
            val crop = remember(lane.item.hash) { BiasAbsoluteAlignment(Ground.slice(lane.item.hash), 0f) }
            AsyncImage(sized(lane.item.picture, 1280), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = crop)
            Box(
                Modifier.fillMaxSize().drawBehind {
                    if (roomy) inset(0f, size.height - ROOMY.dp.toPx(), 0f, 0f) { drawRect(bannerShade) }
                    val sleep = line().dp.toPx()
                    if (sleep < size.height) {
                        drawRect(ground, Offset(0f, sleep), Size(size.width, size.height - sleep), alpha = 0.7f)
                        drawRect(Aurel.accent, Offset(0f, sleep - 1.5.dp.toPx()), Size(size.width, 3.dp.toPx()))
                    }
                    var cut = 0f
                    for (part in lane.parts.dropLast(1)) {
                        cut += (part.leftMs ?: 0) / 60_000f * scale
                        drawRect(ground, Offset(0f, cut.dp.toPx() - 2.dp.toPx()), Size(size.width, 4.dp.toPx()))
                    }
                },
            )
            if (roomy) BannerWords(name, time, late, Modifier.align(Alignment.BottomCenter).padding(bottom = if (length > room) 18.dp else 12.dp))
        }
        if (!roomy) BannerWords(name, time, late, Modifier.offset { IntOffset(0, (long.value + 8f).dp.roundToPx()) })
    }
}

@Composable
private fun BannerWords(name: String, time: String, late: Boolean, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 4.dp).clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(name, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium), color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(time, Modifier.padding(top = 2.dp), style = figures.copy(fontSize = 20.sp, lineHeight = 26.sp), color = if (late) quietText else Color.White, maxLines = 1)
    }
}

/** What a banner opens: when it would end, what it is, and the way to start it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TonightSheet(lane: Lane, bed: Bed, actions: Actions, onDismiss: () -> Unit) {
    val item = lane.item
    val client = LocalContext.current.app.client
    val plans = LocalScene.current.plans
    val words = timeWords()
    val favorite = rememberTitleToggle(item.id, item.favorite) { client.setFavorite(item.id, it) }
    LearnFollowing(item, plans)
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = sheetGround,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), dragHandle = null,
    ) {
        Box(Modifier.fillMaxWidth()) {
            AsyncImage(sized(item.picture, 1280), null, Modifier.fillMaxWidth().height(250.dp), contentScale = ContentScale.Crop, alignment = PhotoTop)
            Box(Modifier.fillMaxWidth().height(251.dp).background(sheetShade))
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 148.dp, bottom = 20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.weight(1f)) { TitleArt(item, 190.dp, 80.dp, align = Alignment.BottomStart) }
                    EndTime(item, 42, gap = false)
                }
                Text(
                    listOfNotNull(laneFacts(lane, words), gap(bed.minute + lane.ms, bed.at, words)).joinToString(" · ").wholeFacts(), Modifier.padding(top = 14.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = Color.White,
                )
                item.overview?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 26.sp, textDirection = TextDirection.Content),
                        color = Color(0xFFC4C4CC), maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.kind == ItemKind.EPISODE && (plans.hasMore(item) || lane.parts.size > 1)) Row(Modifier.padding(top = 8.dp).offset(x = (-13).dp), verticalAlignment = Alignment.CenterVertically) {
                    Quarter(PlayerIcons.Minus, stringResource(R.string.tonight_fewer), Color.White) { plans.change(item, -1) }
                    Text(episodesCount(lane.parts.size), Modifier.widthIn(min = 92.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium), color = Color.White, textAlign = TextAlign.Center)
                    Quarter(PlayerIcons.Plus, stringResource(R.string.tonight_more), Color.White) { plans.change(item, 1) }
                }
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextAction(
                        playLabel(item, item), { onDismiss(); actions.play(item, false) }, Modifier.weight(1f), icon = PlayerIcons.Play, height = 54.dp, solid = true, style = MaterialTheme.typography.titleMedium,
                    )
                    HeartToggle(favorite)
                    IconAction(PlayerIcons.Details, stringResource(R.string.details)) { onDismiss(); actions.open(item) }
                }
            }
        }
    }
}

private val WHEEL = 52.dp

/** The bedtime as a wheel of quarters, for the hours a line on this screen does not reach. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BedPicker(bed: Bed, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val times = remember { Bedtime.quarters(bed.minute) }
    val list = rememberLazyListState(remember { times.indices.minBy { abs(times[it] - (bed.at ?: times[0])) } })
    val step = with(LocalDensity.current) { WHEEL.toPx() }
    /** Where the wheel stands, counted in its rows. */
    fun turned() = list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset / step
    val chosen by remember { derivedStateOf { turned().roundToInt().coerceIn(times.indices) } }
    val beside = if (LocalConfiguration.current.screenHeightDp < 480) 1 else 2
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = sheetGround,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 20.dp)) {
            Text(stringResource(R.string.tonight_bedtime), style = MaterialTheme.typography.titleLarge, color = Color.White)
            LazyColumn(
                Modifier.padding(vertical = 12.dp).fillMaxWidth().height(WHEEL * (2 * beside + 1)), list, contentPadding = PaddingValues(vertical = WHEEL * beside), flingBehavior = rememberSnapFlingBehavior(list),
            ) {
                items(times.size, key = { times[it] }) { n ->
                    Box(
                        Modifier.fillMaxWidth().height(WHEEL).selectable(n == chosen, remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton) { scope.launch { list.animateScrollToItem(n) } }
                            .graphicsLayer { alpha = 1f - (abs(n - turned()) * 0.4f).coerceAtMost(0.6f) },
                        contentAlignment = Alignment.Center,
                    ) { Text(clock(ctx, times[n]), style = figures.copy(fontSize = 28.sp, lineHeight = 36.sp), color = Color.White) }
                }
            }
            TextAction(stringResource(R.string.save), { bed.set(times[chosen]); onDismiss() }, Modifier.fillMaxWidth(), height = 54.dp, solid = true, style = MaterialTheme.typography.titleMedium)
        }
    }
}
