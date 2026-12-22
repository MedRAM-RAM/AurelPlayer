package com.medram.aurelplayer.player

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.ui.platform.LocalDensity

/** What the controls show and do, worked out once in [Controls] and laid out by the design in use. */
internal class Transport(
    val state: PlayerUiState,
    val playing: Boolean,
    val shown: Long,
    val duration: Long,
    val fraction: Float,
    val speed: Float,
    val chapter: String?,
    /** How the picture is shown: beside the title on touch screens, among the other tools on a TV. */
    val top: List<Ctl>,
    val actions: List<Ctl>,
    val info: InfoTab?,
    val frame: Bitmap?,
    val onBack: () -> Unit,
    val onPlayPause: () -> Unit,
    val onSeekBack: () -> Unit,
    val onSeekForward: () -> Unit,
    /** The timeline itself: how it is drawn, whether it has the remote, and where it goes. */
    val bar: @Composable (BarStyle, Boolean, Modifier) -> Unit,
)

/** How a design draws the timeline. */
internal class BarStyle(val height: Dp, val corner: Dp = height / 2, val gap: Dp = 3.dp, val knob: Dp = 12.dp, val quiet: Boolean = true)

/** Darkens the picture where the controls are. It lies below the subtitles, or they would go dim with it. */
@Composable
internal fun ControlsShade(open: Boolean) {
    val classic = LocalLook.current == Look.CLASSIC
    val brush = remember(open, classic) { Brush.verticalGradient(*(if (classic) (if (open) ClassicDeep else ClassicShade) else if (open) ShadeDeep else Shade).toTypedArray()) }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(brush) })
}

private val ClassicShade = listOf(0f to Color(0xA6000000), 0.28f to Color(0x33000000), 0.5f to Color(0x1A000000), 1f to Color(0xD9000000))
private val ClassicDeep = listOf(0f to Color(0xA6000000), 0.28f to Color(0x33000000), 0.5f to Color(0xB3000000), 1f to Color(0xF2000000))
private val Shade = listOf(0f to Color(0x99000000), 0.26f to Color.Transparent, 0.56f to Color.Transparent, 1f to Color(0xE0000000))
private val ShadeDeep = listOf(0f to Color(0x99000000), 0.18f to Color(0x4D000000), 0.5f to Color(0xB3000000), 1f to Color(0xF2000000))
private val Soft = Color(0xDBFFFFFF)
private val Plate = Color(0xFF111113)

/**
 * The controls of the new designs. The picture stays free: the title, the time and one timeline, with the end time beside
 * it. A remote starts on the timeline (left and right seek, OK pauses) and finds everything else one step below.
 */
@Composable
internal fun LookControls(t: Transport, insets: WindowInsets) {
    val look = LocalLook.current
    val tv = television()
    // A camera on one side moves both, so the button stays in the middle of the picture and above its subtitles.
    val side = with(LocalDensity.current) { LocalLayoutDirection.current.let { maxOf(insets.getLeft(this, it), insets.getRight(this, it)) }.toDp() }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(insets.only(WindowInsetsSides.Vertical)).padding(horizontal = side)) {
        val tall = maxHeight > maxWidth
        val lift = buttonLift(tv, maxWidth, maxHeight, t.state)
        // Designs that keep the title at the foot take it to the top where subtitles need that room.
        val foot = (look == Look.WALL || look == Look.INDEX) && lift == 0.dp
        val edge = if (tv) 48.dp else if (tall) 20.dp else (maxWidth * 0.04f).coerceIn(20.dp, 44.dp)
        Header(t, if (look == Look.WALL || look == Look.INDEX) Look.TONIGHT.takeIf { !foot } else look, tall, edge, Modifier.align(Alignment.TopCenter))
        if (!tv) TouchTransport(t, Modifier.align(Alignment.Center).offset(y = -lift))
        else AnimatedVisibility(!t.playing && !t.state.loading && t.info == null, Modifier.align(Alignment.Center), enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            Icon(PlayerIcons.Play, null, tint = Color.White, modifier = Modifier.size(76.dp).aboveSubtitles())
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = edge).padding(bottom = if (tv) 26.dp else if (tall) 24.dp else 10.dp).belowSubtitles()) {
            if (foot) Title(t, look, tall, Modifier.padding(bottom = if (look == Look.INDEX) 6.dp else 10.dp))
            AnimatedVisibility(t.info != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
                Box(Modifier.fillMaxWidth().height(176.dp).padding(bottom = 8.dp)) {
                    t.state.stream?.item?.let { InfoPane(it, t.info) }
                }
            }
            if (look != Look.INDEX) Times(t, look, tall, low = lift > 0.dp)
            Timeline(t, look, tall)
            if (look == Look.INDEX) Times(t, look, tall, low = false)
            Actions(t, tall)
        }
    }
}

@Composable
private fun InfoPane(item: Item, tab: InfoTab?) = if (tab == InfoTab.CAST) CastPane(item) else DetailsPane(item)

/** Back on touch screens, and the title where the design keeps it at the top; a null [look] has it elsewhere. */
@Composable
private fun Header(t: Transport, look: Look?, tall: Boolean, edge: Dp, modifier: Modifier) {
    val tv = television()
    Box(modifier.fillMaxWidth().padding(top = if (tv) 30.dp else if (tall) 16.dp else 8.dp)) {
        if (!tv) IconButton(onClick = t.onBack, modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp).size(48.dp)) {
            Icon(PlayerIcons.Back, stringResource(R.string.player_back), tint = Color.White, modifier = Modifier.size(25.dp))
        }
        if (!tv) Row(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)) { t.top.forEach { c -> Tool(c, words = false) {} } }
        val side = if (tv) edge else 60.dp
        val end = if (tv) edge else 12.dp + 48.dp * t.top.size
        when (look) {
            null -> Unit
            Look.TONIGHT -> Title(t, look, tall, Modifier.align(Alignment.CenterStart).padding(start = side, end = end))
            else -> if (tall) Title(t, look, tall, Modifier.align(Alignment.CenterStart).padding(start = side, end = end)) else {
                Column(Modifier.align(Alignment.Center).padding(horizontal = 112.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val logo = t.state.logoUrl
                    if (logo != null) AsyncImage(logo, t.state.title, Modifier.height(if (tv) 62.dp else 46.dp).widthIn(max = 300.dp), contentScale = ContentScale.Fit)
                    else Text(t.state.title, style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Episode(t, Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun Title(t: Transport, look: Look, tall: Boolean, modifier: Modifier) {
    val face = MaterialTheme.typography.headlineMedium
    val style = when (look) {
        Look.INDEX -> if (tall) face.copy(fontSize = 34.sp, lineHeight = 42.sp) else face.copy(fontSize = 44.sp, lineHeight = 52.sp)
        Look.WALL -> face.copy(fontSize = 30.sp, lineHeight = 36.sp)
        else -> MaterialTheme.typography.titleMedium.copy(fontSize = if (tall) 17.sp else 19.sp, fontWeight = FontWeight.Medium)
    }
    Column(modifier) {
        Text(t.state.title, style = style, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Episode(t, Modifier)
    }
}

/** The episode's name and who watches along; a film's year says nothing here. */
@Composable
private fun Episode(t: Transport, modifier: Modifier) {
    val line = listOfNotNull(t.state.subtitle.takeIf { t.state.stream?.item?.seriesId != null }, t.state.company?.line()).joinToString(" · ")
    if (line.isEmpty()) return
    Text(line, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp), color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
private fun TouchTransport(t: Transport, modifier: Modifier) {
    // Fades with the details, which need the room on a phone held sideways.
    AnimatedVisibility(t.info == null, modifier, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.widthIn(max = 380.dp).fillMaxWidth(0.86f), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SeekButton(false, t.state.settings.seekStepSec, t.onSeekBack)
                IconButton(onClick = t.onPlayPause, modifier = Modifier.size(100.dp)) {
                    if (!t.state.loading) Icon(
                        if (t.playing) PlayerIcons.Pause else PlayerIcons.Play,
                        stringResource(if (t.playing) R.string.player_pause else R.string.player_play), tint = Color.White, modifier = Modifier.size(68.dp).aboveSubtitles(),
                    )
                }
                SeekButton(true, t.state.settings.seekStepSec, t.onSeekForward)
            }
        }
    }
}

/** Where we are on the left, when it ends on the right: the same sides as the timeline they belong to. low: subtitles stand right above it. */
@Composable
private fun Times(t: Transport, look: Look, tall: Boolean, low: Boolean) {
    val figures = MaterialTheme.typography.bodyLarge.copy(fontSize = if (tall) 14.sp else 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum", textDirection = androidx.compose.ui.text.style.TextDirection.Content)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().padding(bottom = if (look == Look.INDEX) 0.dp else 2.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(PlaybackRules.formatTime(t.shown) + " / " + PlaybackRules.formatTime(t.duration), style = figures, color = Color.White, maxLines = 1)
            if (t.duration > t.shown && t.speed > 0) {
                val at = clock(LocalContext.current, System.currentTimeMillis() + ((t.duration - t.shown) / t.speed).toLong())
                if (look == Look.TONIGHT) Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Arabic reads "ends" first, from the right.
                    val word = @Composable { Text(stringResource(R.string.player_ends), style = figures.copy(fontSize = 16.sp), color = Soft) }
                    val time = @Composable { Text(at, style = figures.copy(fontSize = if (low) 21.sp else if (tall) 28.sp else 34.sp, lineHeight = if (low) 24.sp else if (tall) 32.sp else 38.sp, fontWeight = FontWeight.SemiBold), color = Color.White) }
                    if (rtlWords()) { time(); word() } else { word(); time() }
                } else Text(stringResource(R.string.player_ends_at, "\u2068$at\u2069"), style = figures, color = Color.White, maxLines = 1)
            }
        }
    }
}

@Composable
private fun rtlWords(): Boolean = androidx.compose.ui.platform.LocalConfiguration.current.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL

@Composable
private fun Timeline(t: Transport, look: Look, tall: Boolean) {
    val tv = television()
    var on by remember { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(0) }
    val style = remember(look, tall) {
        when (look) {
            Look.INDEX -> BarStyle(if (tall) 7.dp else 8.dp, corner = 0.dp, gap = 2.dp)
            Look.STAGE -> BarStyle(if (tall) 5.dp else 6.dp, gap = 4.dp)
            else -> BarStyle(if (tall) 5.dp else 6.dp, gap = 2.dp)
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width }) {
            t.frame?.let { bitmap ->
                Image(
                    bitmap.asImageBitmap(), null, contentScale = ContentScale.Crop,
                    modifier = Modifier.offset {
                        val w = 168.dp.toPx()
                        IntOffset((t.fraction * width - w / 2).coerceIn(0f, (width - w).coerceAtLeast(0f)).roundToInt(), -(94.dp + 34.dp).roundToPx())
                    }.size(168.dp, 94.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black).border(2.dp, Color.White, RoundedCornerShape(8.dp)),
                )
            }
            t.bar(
                style, on,
                Modifier.fillMaxWidth().then(
                    if (tv) Modifier.onFocusChanged { on = it.isFocused }.tvFocus(initial = true, ring = false).onPreviewKeyEvent {
                        val key = it.nativeKeyEvent
                        if (key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                        when (key.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> t.onSeekBack()
                            KeyEvent.KEYCODE_DPAD_RIGHT -> t.onSeekForward()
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

/** Subtitles and sound say which track is on; the other tools name themselves at the far end while the remote is on them. */
@Composable
private fun Actions(t: Transport, tall: Boolean) {
    val tv = television()
    val tools = if (tv) t.actions + t.top else t.actions
    val first = remember { FocusRequester() }
    var named by remember { mutableStateOf<String?>(null) }
    // Tools line up with the timeline by their icons, not by the edge of their plates.
    val out = if (tall) 0.dp else (-12).dp
    Row(Modifier.fillMaxWidth().padding(top = if (tv) 6.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        val spread = tall && tools.size <= 7
        Row(
            // The scroll goes outside the group, or the remote comes back to the first tool and not to the one it left.
            Modifier.weight(1f).then(if (spread) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                .then(if (tv) Modifier.focusRestorer(first).focusGroup() else Modifier).offset(x = out),
            horizontalArrangement = if (spread) Arrangement.SpaceBetween else Arrangement.spacedBy(if (tv) 2.dp else 0.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            tools.forEachIndexed { i, c ->
                Tool(c, words = !tall, if (i == 0) Modifier.focusRequester(first) else Modifier) { on ->
                    if (on) named = c.label.takeIf { c.value == null } else if (named == c.label) named = null
                }
            }
        }
        val line = named ?: t.chapter
        if (!tall && line != null) Text(
            line, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End, modifier = Modifier.padding(start = 16.dp).widthIn(max = 260.dp),
        )
    }
}

@Composable
private fun Tool(c: Ctl, words: Boolean, modifier: Modifier = Modifier, onFocus: (Boolean) -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val on by touches.collectIsFocusedAsState()
    LaunchedEffect(on) { onFocus(on) }
    val plate by animateColorAsState(if (on) Color.White else if (c.open) Color(0x29FFFFFF) else Color.Transparent, tween(200), label = "plate")
    val ink by animateColorAsState(if (on) Plate else Color.White, tween(200), label = "ink")
    val value = c.value.takeIf { words }
    val spoken = listOfNotNull(c.label, c.value).joinToString(": ")
    Row(
        modifier.height(if (television()) 44.dp else 48.dp).clip(RoundedCornerShape(10.dp)).background(plate).tvFocus(ring = false)
            .clickable(touches, indication = null, role = Role.Button, onClick = c.onClick).semantics { contentDescription = spoken }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(c.icon, null, tint = ink, modifier = Modifier.size(if (television()) 22.dp else 24.dp))
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = ink, maxLines = 1)
    }
}
