package com.medram.aurelplayer.player

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.PlayerParts
import androidx.compose.ui.text.TextStyle

/** What the controls show and do, worked out once in [Controls] and laid out by the design in use. */
internal class Transport(
    val state: PlayerUiState,
    val playing: Boolean,
    val shown: Long,
    val duration: Long,
    val fraction: Float,
    val speed: Float,
    val chapter: String?,
    /** Touch controls beside the title. */
    val top: List<Ctl>,
    val actions: List<Ctl>,
    val info: InfoTab?,
    val onInfo: (InfoTab) -> Unit,
    val aim: Aim?,
    val onBack: () -> Unit,
    val onPlayPause: () -> Unit,
    val onSeekBack: () -> Unit,
    val onSeekForward: () -> Unit,
    /** The timeline itself: how it is drawn, whether it has the remote, and where it goes. */
    val bar: @Composable (BarStyle, Boolean, Modifier) -> Unit,
    /** Swaps the time left and the time passed. */
    val onElapsed: () -> Unit = {},
)

/** How the timeline is drawn. */
internal class BarStyle(val height: Dp, val round: Boolean, val color: Color, val knob: PlayerParts.Knob, val knobSize: PlayerParts.Size)

/** Darkens the picture where the controls are. It lies below the subtitles, or they would go dim with it. */
@Composable
internal fun ControlsShade(open: Boolean) {
    val shade = playerParts().shade
    val brush = remember(open) { Brush.verticalGradient(*(if (open) ShadeDeep else Shade).toTypedArray()) }
    Box(Modifier.fillMaxSize().drawBehind {
        if (shade == PlayerParts.Shade.DARK) drawRect(Color(0x59000000))
        drawRect(brush, alpha = if (shade == PlayerParts.Shade.LIGHT) 0.55f else 1f)
    })
}

private val Shade = listOf(0f to Color(0x99000000), 0.26f to Color.Transparent, 0.56f to Color.Transparent, 1f to Color(0xE0000000))
private val ShadeDeep = listOf(0f to Color(0x99000000), 0.18f to Color(0x4D000000), 0.5f to Color(0xB3000000), 1f to Color(0xF2000000))
private val Soft = Color(0xDBFFFFFF)

/**
 * The controls, laid out as the viewer has chosen them ([PlayerParts]). The picture stays free: the title, the time and one
 * timeline. A remote starts on the timeline (left and right seek, OK pauses).
 */
@Composable
internal fun LookControls(t: Transport, insets: WindowInsets) {
    val chosen = playerParts()
    Laid(t, chosen, insets, headerInset(insets))
}

// A camera on one side moves both, so the button stays in the middle of the picture.
@Composable
private fun headerInset(insets: WindowInsets) = with(LocalDensity.current) {
    val direction = LocalLayoutDirection.current
    maxOf(insets.getLeft(this, direction), insets.getRight(this, direction)).toDp()
}

private fun headerTop(tall: Boolean) = if (tall) 16.dp else 8.dp

@Composable
internal fun UnlockPlace(content: @Composable () -> Unit) {
    val insets = WindowInsets.safeDrawing
    val side = headerInset(insets)
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(insets.only(WindowInsetsSides.Vertical))) {
        Box(Modifier.align(Alignment.TopEnd).padding(top = headerTop(maxHeight > maxWidth), end = side + 6.dp)) { content() }
    }
}

@Composable
private fun Laid(t: Transport, parts: PlayerParts, insets: WindowInsets, side: Dp) {
    val tv = playerFeatures().tv
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(insets.only(WindowInsetsSides.Vertical))) {
        val tall = maxHeight > maxWidth
        val compact = !tv && !tall && maxHeight < 480.dp
        val height = maxHeight
        val wideness = maxWidth
        val clockKey = remember { FocusRequester() }
        // A phone held sideways leaves space for subtitles between the buttons and the track.
        val room = buttonLift(tv, maxWidth, maxHeight, t.state) == 0.dp
        val signs = signs(t, parts, tall, room)
        // Leave six full 48 dp targets on narrow phones. Wider custom rows scroll.
        val edge = if (tall && !tv) ((maxWidth - 288.dp) / 2).coerceIn(12.dp, 48.dp) else maxOf(48.dp, maxWidth * 0.05f)
        val back = remember { FocusRequester() }
        val track = remember { FocusRequester() }
        val play = remember { FocusRequester() }
        val toolsAbove = parts.toolsAbove && room
        val firstRow = if (toolsAbove) back else track
        val center = tv && parts.tvButtons && t.info == null && t.aim == null
        val above = if (center) play else FocusRequester.Default
        var named by remember { mutableStateOf<String?>(null) }
        val line = named ?: t.chapter
        val sample = LocalSample.current
        var reading by remember { mutableStateOf(false) }
        LaunchedEffect(t.info) {
            if (tv && !sample && reading && t.info == null) track.requestFocus()
            reading = t.info != null
        }
        Layout(modifier = Modifier.fillMaxSize(), content = {
            Header(t, parts, signs, tall, edge, Modifier.padding(horizontal = side))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (t.info != null) {
                    t.state.stream?.item?.let { item ->
                        InfoPane(item, t.info, t.onInfo, Modifier.padding(horizontal = maxOf(edge, side)).fillMaxWidth().heightIn(max = if (tall) 360.dp else 240.dp))
                    }
                } else if (!tv || parts.tvButtons) {
                    TouchTransport(t, parts.largeButtons, play, firstRow, Modifier.padding(bottom = if (room) 0.dp else 34.dp))
                } else AnimatedVisibility(!t.playing && !t.state.loading, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
                    Icon(PlayerIcons.Play, null, tint = Color.White, modifier = Modifier.size(76.dp).aboveSubtitles())
                }
            }
            val hush = Modifier.hushed(t.aim != null)
            Column(Modifier.fillMaxWidth().then(if (tall) Modifier.speechBoundary() else Modifier).padding(horizontal = maxOf(edge, side)).padding(bottom = if (tv) 26.dp else if (tall) 24.dp else 8.dp)) {
                if (t.info == null) signs[PlayerParts.Title.FOOT]?.let { sign ->
                    Title(t, parts, sign, tall, foot = true, hush.align(Alignment.End).padding(bottom = if (compact) 2.dp else 8.dp), Alignment.End, compact)
                }
                Column(if (tall) Modifier else Modifier.speechBoundary()) {
                    if (toolsAbove) Box(hush) { Actions(t, parts.words, tall, above, clockKey, back) { named = it } }
                    if (tv || line != null) Text(
                        line.orEmpty(), hush.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = if (tv) 15.sp else 13.sp, lineHeight = if (tv) 22.sp else 18.sp,
                        ), color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    // Above the timeline: the length and the time left where reading starts, the episode at the other end.
                    Row(hush.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Lengths(t, tall, clockKey, if (toolsAbove) back else above, track)
                        Episode(t, parts.episode, Modifier.weight(1f))
                    }
                }
                val wide = if (tall) minOf(wideness * 0.62f, 360.dp) else minOf(wideness * 0.36f, (height - 170.dp).coerceAtLeast(90.dp) * 1.6f, 380.dp)
                Timeline(t, parts, tall, wide, track, clockKey, if (toolsAbove) FocusRequester.Default else back)
                // Below it: when the title ends, at the far end; the buttons take the rest of that line where there is width for both.
                if (!tall && !toolsAbove) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Actions(t, parts.words, tall, above, track, back, Modifier.weight(1f)) { named = it }
                    Box(hush) { EndsAt(t, parts, tall) }
                } else {
                    Row(hush.fillMaxWidth(), horizontalArrangement = Arrangement.End) { EndsAt(t, parts, tall) }
                    if (!toolsAbove) Actions(t, parts.words, tall, above, track, back) { named = it }
                }
            }
        }) { children, constraints ->
            // Center transport on the actual picture. Keep it inside the gap even with a tall logo or large text.
            val loose = constraints.copy(minHeight = 0)
            val head = children[0].measure(loose)
            val remaining = constraints.maxHeight - head.height
            val foot = children[2].measure(loose.copy(maxHeight = remaining))
            val gap = remaining - foot.height
            val body = children[1].measure(loose.copy(maxHeight = gap))
            val centerY = if (room && t.info == null) constraints.maxHeight / 2 else head.height + gap / 2
            val y = (centerY - body.height / 2).coerceIn(head.height, head.height + gap - body.height)
            layout(constraints.maxWidth, constraints.maxHeight) {
                head.place(0, 0)
                body.place(0, y)
                foot.place(0, constraints.maxHeight - foot.height)
            }
        }
    }
}

/** Out of sight and out of reach, in the room it has. */
@Composable
private fun Modifier.hushed(on: Boolean): Modifier {
    val seen by animateFloatAsState(if (on) 0f else 1f, tween(160), label = "hushed")
    val quiet = if (on) Modifier.clearAndSetSemantics {}.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } } else Modifier
    return graphicsLayer { alpha = seen }.then(quiet)
}

@Composable
private fun InfoPane(item: Item, tab: InfoTab, onInfo: (InfoTab) -> Unit, modifier: Modifier) {
    val selected = if (item.people.isEmpty()) InfoTab.DETAILS else tab
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column {
            InfoTab.entries.forEach { page ->
                if (page == InfoTab.CAST && item.people.isEmpty()) return@forEach
                val active = selected == page
                val (icon, label) = when (page) {
                    InfoTab.DETAILS -> PlayerIcons.Details to R.string.player_details
                    InfoTab.CAST -> PlayerIcons.People to R.string.player_cast
                }
                Box(
                    Modifier.size(48.dp).tvFocus(initial = active, frame = active, corner = 24.dp)
                        .clip(CircleShape).background(if (active) Color.White else Color.Transparent)
                        .selectable(active, role = Role.Tab) { if (!active) onInfo(page) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, stringResource(label), tint = if (active) Ink else Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
        Box(Modifier.weight(1f).padding(start = 12.dp)) {
            if (selected == InfoTab.CAST) CastPane(item) else DetailsPane(item)
        }
    }
}

/** What stands at one place: the logo, the name, or both with the logo above. */
private class Sign(val logo: Boolean, val name: Boolean)

/** Which places have what. Upright there is none in the middle, and without [room] none above the timeline: both go to the side then. */
private fun signs(t: Transport, parts: PlayerParts, tall: Boolean, room: Boolean): Map<PlayerParts.Title, Sign> {
    if (parts.title == PlayerParts.Title.NONE) return emptyMap()
    fun PlayerParts.Title.now() = if (this == PlayerParts.Title.MIDDLE && tall || this == PlayerParts.Title.FOOT && !room) PlayerParts.Title.SIDE else this
    val both = parts.sign == PlayerParts.Sign.BOTH
    val named = (parts.name.takeIf { both } ?: parts.title).now()
    val logo = t.state.logoUrl != null && parts.sign != PlayerParts.Sign.NAME
    if (!logo) return mapOf(named to Sign(logo = false, name = true))
    val at = parts.title.now()
    return if (!both) mapOf(at to Sign(logo = true, name = false)) else if (named == at) mapOf(at to Sign(logo = true, name = true))
    else mapOf(at to Sign(logo = true, name = false), named to Sign(logo = false, name = true))
}

/** On TV only the title can occupy the header. */
@Composable
private fun Header(t: Transport, parts: PlayerParts, signs: Map<PlayerParts.Title, Sign>, tall: Boolean, edge: Dp, modifier: Modifier) {
    val tv = playerFeatures().tv
    Box(modifier.fillMaxWidth().padding(top = if (tv) 30.dp else headerTop(tall))) {
        if (!tv) {
            IconButton(onClick = t.onBack, modifier = Modifier.align(Alignment.TopStart).padding(start = 6.dp).size(48.dp)) {
                Icon(PlayerIcons.Back, stringResource(R.string.player_back), tint = Color.White, modifier = Modifier.size(25.dp))
            }
            Row(Modifier.align(Alignment.TopEnd).padding(end = 6.dp)) {
                t.top.forEach { c ->
                    IconButton(onClick = c.onClick, modifier = Modifier.size(48.dp)) {
                        Icon(c.icon, c.label, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
        val side = if (tv) edge else 60.dp
        val end = if (tv) edge else 12.dp + 48.dp * t.top.size
        val middle = signs[PlayerParts.Title.MIDDLE]
        val beside = signs[PlayerParts.Title.SIDE]
        // Two of them share the width.
        val share = if (middle != null && beside != null) 0.34f else 1f
        middle?.let { Title(t, parts, it, tall, foot = false, Modifier.align(Alignment.Center).then(if (share < 1f) Modifier.fillMaxWidth(0.3f) else Modifier.padding(horizontal = 112.dp)), Alignment.CenterHorizontally) }
        beside?.let { Title(t, parts, it, tall, foot = false, Modifier.align(Alignment.CenterStart).fillMaxWidth(share).padding(start = side, end = if (middle != null) 0.dp else end)) }
    }
}

/** The logo, the name, or both. */
@Composable
private fun Title(t: Transport, parts: PlayerParts, sign: Sign, tall: Boolean, foot: Boolean, modifier: Modifier, side: Alignment.Horizontal = Alignment.Start, compact: Boolean = false) {
    val both = parts.sign == PlayerParts.Sign.BOTH && t.state.logoUrl != null
    val size = (if (both) parts.nameSize else parts.titleSize).ordinal
    val face = MaterialTheme.typography.headlineMedium
    // At the top it stands between buttons, at the foot it has the whole width.
    val (letters, line) = when {
        compact -> listOf(18 to 24, 22 to 28, 28 to 34)[size]
        foot -> if (tall) listOf(20 to 28, 30 to 36, 34 to 42)[size] else listOf(20 to 28, 30 to 36, 44 to 52)[size]
        else -> if (tall) listOf(17 to 24, 20 to 28, 24 to 32)[size] else listOf(19 to 26, 24 to 32, 32 to 42)[size]
    }
    val style = (if (size == 0 && parts.titleFace == null) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium) else face)
        .copy(fontSize = letters.sp, lineHeight = line.sp).let { s -> parts.titleFace?.let { s.copy(fontFamily = it.family, fontWeight = FontWeight.Bold) } ?: s }
    val large = parts.titleSize.ordinal
    Column(if (foot) modifier.clearSpeech() else modifier, horizontalAlignment = side) {
        if (sign.logo) AsyncImage(
            t.state.logoUrl, t.state.title.takeIf { !both }, Modifier.then(if (foot) Modifier else Modifier.logoBoundary()).testTag("logo").height((if (compact) listOf(30, 40, 52) else if (television() || foot) listOf(44, 62, 88) else if (tall) listOf(28, 36, 46) else listOf(34, 46, 62))[large].dp).widthIn(max = if (large == 2) 380.dp else 300.dp),
            contentScale = ContentScale.Fit, alignment = if (side != Alignment.Start) Alignment.Center else if (foot) Alignment.BottomStart else Alignment.CenterStart,
        )
        if (sign.name) Text(t.state.title, Modifier.padding(top = if (sign.logo) 4.dp else 0.dp), style = style, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The episode's name and who watches along; a film's year says nothing here. */
@Composable
private fun Episode(t: Transport, named: Boolean, modifier: Modifier) {
    val line = listOfNotNull(t.state.subtitle.takeIf { named && t.state.stream?.item?.seriesId != null }, t.state.company?.line()).joinToString(" · ")
    // By the page's direction, not the words': a line that starts with "S1:E2" still stands at the far end.
    Box(modifier, contentAlignment = Alignment.CenterEnd) {
        Text(line, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp), color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TouchTransport(t: Transport, large: Boolean, play: FocusRequester, below: FocusRequester, modifier: Modifier) {
    // Fades with the details, which need the room on a phone held sideways.
    AnimatedVisibility(t.info == null && t.aim == null, modifier, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.then(if (television()) Modifier.focusProperties {
                down = below
            } else Modifier).widthIn(max = if (large) 380.dp else 320.dp).fillMaxWidth(0.86f), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SeekButton(false, t.state.settings.seekStepSec, t.onSeekBack)
                IconButton(onClick = t.onPlayPause, modifier = Modifier.size(if (large) 100.dp else 80.dp).focusRequester(play).controlEmphasis().tvFocus(ring = false)) {
                    if (!t.state.loading) Icon(
                        if (t.playing) PlayerIcons.Pause else PlayerIcons.Play,
                        stringResource(if (t.playing) R.string.player_pause else R.string.player_play), tint = Color.White, modifier = Modifier.size(if (large) 68.dp else 50.dp).aboveSubtitles(),
                    )
                }
                SeekButton(true, t.state.settings.seekStepSec, t.onSeekForward)
            }
        }
    }
}

@Composable
private fun figures(tall: Boolean): TextStyle {
    val letters = if (tall || !playerFeatures().tv) 14 else 16
    return MaterialTheme.typography.bodyLarge.copy(
        fontSize = letters.sp, lineHeight = maxOf(24, letters + 8).sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr,
    )
}

/** The whole length, and beside it the time left or, after a tap, the time passed. */
@Composable
private fun Lengths(t: Transport, tall: Boolean, key: FocusRequester, above: FocusRequester, below: FocusRequester) {
    val figures = figures(tall)
    val passed = t.state.settings.showElapsed
    val time = if (passed) PlaybackRules.formatTime(t.shown) else "−" + PlaybackRules.formatTime((t.duration - t.shown).coerceAtLeast(0))
    val spoken = stringResource(if (passed) R.string.player_time_passed else R.string.player_time_left, "\u2068$time\u2069")
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val tv = playerFeatures().tv
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(PlaybackRules.formatTime(t.duration), style = figures, color = Soft, maxLines = 1)
        Box(
            Modifier.heightIn(min = 32.dp).clip(CircleShape).background(if (focused && tv) Color.White else Color.Transparent)
                .focusRequester(key).focusProperties { if (tv) { up = above; down = below } }.tvFocus(ring = false)
                .clickable(touches, indication = null, role = Role.Button, onClick = t.onElapsed)
                .semantics { contentDescription = spoken }.padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) { Text(time, Modifier.clearAndSetSemantics {}, style = figures, color = if (focused && tv) Ink else Color.White, maxLines = 1) }
    }
}

/** The time of day at which the title ends. */
@Composable
private fun EndsAt(t: Transport, parts: PlayerParts, tall: Boolean) {
    if (parts.ends == PlayerParts.Ends.NONE || t.duration <= t.shown || t.speed <= 0) return
    val at = clock(LocalContext.current, playerNow() + ((t.duration - t.shown) / t.speed).toLong())
    val ends = stringResource(R.string.player_ends_at, "\u2068$at\u2069")
    Row(Modifier.clearAndSetSemantics { contentDescription = ends }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(PlayerIcons.Clock, null, tint = Soft, modifier = Modifier.size(16.dp))
        Text(at, style = figures(tall).copy(textDirection = TextDirection.Content), color = Soft, maxLines = 1)
    }
}

@Composable
private fun Timeline(t: Transport, parts: PlayerParts, tall: Boolean, wide: Dp, track: FocusRequester, above: FocusRequester, below: FocusRequester) {
    val tv = television()
    // A sample shows the timeline as the remote finds it.
    val sample = LocalSample.current
    var on by remember { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(0) }
    val style = BarStyle((if (tall) (parts.bar - 1).coerceAtLeast(PlayerParts.BAR.first) else parts.bar).dp, parts.round, Color(parts.barColor), parts.knob, parts.knobSize)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width }) {
            AimView(t.aim, wide, t.fraction, width)
            t.bar(
                style, on || sample && tv && !parts.tvButtons,
                Modifier.fillMaxWidth().then(
                    if (tv) Modifier.focusRequester(track).focusProperties { up = above; down = below }
                        .onFocusChanged { on = it.isFocused }.tvFocus(initial = true, ring = false).onPreviewKeyEvent {
                        val key = it.nativeKeyEvent
                        if (key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                        when (key.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> repeat(seekMultiplier(key.repeatCount)) { t.onSeekBack() }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> repeat(seekMultiplier(key.repeatCount)) { t.onSeekForward() }
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (key.repeatCount == 0) t.onPlayPause()
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    // One node for the remote and for a screen reader: the bar's name and value are read when it has the focus.
                    }.semantics(mergeDescendants = true) {}.focusable() else Modifier,
                ),
            )
        }
    }
}

/** Keep the remote's last button when returning from the timeline. */
@Composable
private fun Actions(
    t: Transport, words: Boolean, tall: Boolean, above: FocusRequester, track: FocusRequester, back: FocusRequester,
    modifier: Modifier = Modifier, onName: (String?) -> Unit,
) {
    val tv = playerFeatures().tv
    val toolsAbove = tv && playerParts().toolsAbove
    val first = remember { FocusRequester() }
    val spread = tall && t.actions.size * 48 <= (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 96)
    Row(
        modifier.fillMaxWidth().then(if (spread) Modifier else Modifier.horizontalScroll(rememberScrollState()))
            .then(if (tv) Modifier.focusRequester(back).focusRestorer(first).onFocusChanged { if (!it.hasFocus) onName(null) }.focusGroup() else Modifier),
        horizontalArrangement = if (spread) Arrangement.SpaceBetween else Arrangement.spacedBy(if (tv) 6.dp else 0.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        t.actions.forEachIndexed { i, c ->
            Tool(c, words = words && !tall, Modifier.focusProperties {
                if (tv) {
                    up = if (toolsAbove) above else track
                    if (toolsAbove) down = track
                }
            }.then(if (i == 0) Modifier.focusRequester(first) else Modifier)) { on ->
                if (tv && on) onName(listOfNotNull(c.label, c.value).joinToString(": "))
            }
        }
    }
}

@Composable
private fun Tool(c: Ctl, words: Boolean, modifier: Modifier = Modifier, onFocus: (Boolean) -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val on by touches.collectIsFocusedAsState()
    LaunchedEffect(on, c.label, c.value) { onFocus(on) }
    val plate by animateColorAsState(if (on || c.open) Color.White else Color.Transparent, tween(200), label = "plate")
    val ink by animateColorAsState(if (on || c.open) Ink else Color.White, tween(200), label = "ink")
    val value = c.value.takeIf { words }
    val spoken = listOfNotNull(c.label, c.value).joinToString(": ")
    Row(
        modifier.height(48.dp).clip(CircleShape)
            .background(plate).tvFocus(ring = false)
            .clickable(touches, indication = null, role = Role.Button, onClick = c.onClick).semantics { contentDescription = spoken }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Keep the optional labels for viewers who turned them on.
        Icon(c.icon, null, tint = ink, modifier = Modifier.size(24.dp))
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = ink, maxLines = 1)
    }
}

/** Keep the focus visible without an outline over the video. */
@Composable
internal fun Modifier.controlEmphasis(): Modifier {
    if (!television()) return this
    var focused by remember { mutableStateOf(false) }
    val zoom by animateFloatAsState(if (focused) 1.14f else 1f, label = "control focus")
    return onFocusChanged { focused = it.isFocused }.graphicsLayer { scaleX = zoom; scaleY = zoom }
}
