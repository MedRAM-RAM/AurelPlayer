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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.focus.focusProperties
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.PlayerParts.Form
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
    /** How the picture is shown: beside the title on touch screens, among the other tools on a TV. */
    val top: List<Ctl>,
    val actions: List<Ctl>,
    val info: InfoTab?,
    val aim: Aim?,
    val onBack: () -> Unit,
    val onPlayPause: () -> Unit,
    val onSeekBack: () -> Unit,
    val onSeekForward: () -> Unit,
    /** The timeline itself: how it is drawn, whether it has the remote, and where it goes. */
    val bar: @Composable (BarStyle, Boolean, Modifier) -> Unit,
    /** The film as a strip, where the timeline is one and the server has its pictures. */
    val film: FilmLine? = null,
    val chapters: List<Mark> = emptyList(),
    val next: List<Item> = emptyList(),
    val onTitle: (Item) -> Unit = {},
    val onSeek: (Long) -> Unit = {},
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
 * timeline. A remote starts on the timeline (left and right seek, OK pauses) unless the buttons in the middle are wanted there.
 */
@Composable
internal fun LookControls(t: Transport, insets: WindowInsets) {
    val chosen = playerParts()
    val tv = television()
    // A camera on one side moves both, so the button stays in the middle of the picture and above its subtitles.
    val side = with(LocalDensity.current) { LocalLayoutDirection.current.let { maxOf(insets.getLeft(this, it), insets.getRight(this, it)) }.toDp() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tall = maxHeight > maxWidth
        // A remote has the timeline here, and nothing beside it.
        val shelf = chosen.form == Form.POSTERS && !tv && !tall && t.next.isNotEmpty() && t.info == null
        if (shelf) NextPictures(t.next, t.onTitle, Modifier.align(Alignment.CenterEnd))
        Laid(t, chosen, insets, side, tall, if (shelf) SHELF else 0.dp)
    }
}

@Composable
private fun Laid(t: Transport, chosen: PlayerParts, insets: WindowInsets, side: Dp, tall: Boolean, shelf: Dp) {
    val tv = television()
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(insets.only(WindowInsetsSides.Vertical))) {
        // The strip and the large logo are high; on a phone held sideways the buttons go up from them.
        val high = if ((t.film != null || chosen.form == Form.LOGOS) && !tv && !tall && maxHeight < 480.dp) 34.dp else 0.dp
        val roll = chosen.form == Form.CHAPTERS && !tall && t.chapters.isNotEmpty()
        // Without names to turn through, the title's own takes their place.
        val parts = if (chosen.form == Form.CHAPTERS && !tall && !roll && chosen.title == PlayerParts.Title.SIDE) chosen.copy(title = PlayerParts.Title.FOOT, titleSize = PlayerParts.Size.LARGE) else chosen
        val wideness = maxWidth
        val height = maxHeight
        val lift = buttonLift(tv, maxWidth, maxHeight, t.state)
        // What was chosen for above the timeline makes way where subtitles need that room.
        val room = lift == 0.dp
        val signs = signs(t, parts, tall, room)
        val edge = maxOf(48.dp, maxWidth * 0.05f)
        val cast = remember { FocusRequester() }
        val back = remember { FocusRequester() }
        val track = remember { FocusRequester() }
        val play = remember { FocusRequester() }
        val hasCast = t.top.any { it.casting }
        val toolsAbove = parts.toolsAbove && room
        val firstRow = if (toolsAbove) back else track
        val center = tv && parts.tvButtons && t.info == null && t.aim == null
        val above = if (center) play else if (hasCast) cast else FocusRequester.Default
        Header(t, parts, cast, if (center) play else firstRow, signs, tall, edge, Modifier.align(Alignment.TopCenter).padding(horizontal = side).padding(end = shelf))
        // The next title's card comes up where the buttons would be then.
        val rolling = roll && t.info == null && t.aim == null && t.state.countdown == null
        if (rolling) ChapterRoll(
            t.chapters, t.chapters.indexOfLast { it.startMs <= t.shown }.coerceAtLeast(0), t.onSeek,
            Modifier.align(Alignment.CenterStart).offset(y = -lift).padding(start = if (tv) edge else maxOf(84.dp, side)).fillMaxWidth(0.5f),
        )
        if (!tv || parts.tvButtons) TouchTransport(t, parts.largeButtons, play, firstRow, cast.takeIf { hasCast }, Modifier.align(if (rolling) Alignment.CenterEnd else Alignment.Center).then(if (rolling) Modifier.padding(end = maxOf(edge, side)).width(250.dp) else Modifier).offset(y = -maxOf(lift, high)))
        else AnimatedVisibility(!t.playing && !t.state.loading && t.info == null, Modifier.align(Alignment.Center), enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            Icon(PlayerIcons.Play, null, tint = Color.White, modifier = Modifier.size(76.dp).aboveSubtitles())
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = maxOf(edge, side)).padding(end = shelf).padding(bottom = if (tv) 26.dp else if (tall) 24.dp else 10.dp)) {
            // The pictures of a place need the room of what stands above the timeline.
            val hush = Modifier.hushed(t.aim != null)
            signs[PlayerParts.Title.FOOT]?.let { sign ->
                val gap = if (parts.timeAbove || parts.toolsAbove) 10.dp else 6.dp
                if (parts.form == Form.PLAIN) Title(t, parts, sign, tall, foot = true, hush.align(Alignment.End).padding(bottom = gap), Alignment.End)
                else Row(hush.fillMaxWidth().padding(bottom = gap), verticalAlignment = Alignment.Bottom) {
                    Title(t, parts, sign, tall, foot = true, Modifier.weight(1f))
                    val next = t.next.firstOrNull().takeIf { parts.form == Form.LOGOS && !tall }
                    if (next != null) NextTitle(next, t.state.logoUrl, { t.onTitle(next) }, Modifier.padding(start = 24.dp).widthIn(max = 260.dp).then(if (tv) Modifier.focusProperties { canFocus = false } else Modifier))
                }
            }
            AnimatedVisibility(t.info != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
                Box(Modifier.fillMaxWidth().height(176.dp).padding(bottom = 8.dp)) {
                    t.state.stream?.item?.let { InfoPane(it, t.info) }
                }
            }
            if (toolsAbove) Box(hush) { Actions(t, parts.words, tall, above, track, back) }
            val strip = t.film != null
            // The time stands among the tools where neither needs a row of its own.
            val merged = !tall && !toolsAbove && (strip || !parts.timeAbove && (parts.form == Form.POSTERS || parts.form == Form.CHAPTERS))
            if (strip && !tall) Box(hush) {
                Text(PlaybackRules.formatTime(t.shown), Modifier.over(t.fraction, maxOf(edge, side)).padding(bottom = 4.dp), style = figures(tall), color = Color.White, maxLines = 1)
            } else if (parts.timeAbove) Box(hush) { Times(t, parts, tall) }
            // As large as three of them can be side by side; upright the outer two reach past the edges.
            val wide = if (tall) minOf(wideness * 0.62f, 360.dp) else minOf(wideness * 0.36f, (height - 170.dp).coerceAtLeast(90.dp) * 1.6f, 380.dp)
            Timeline(t, parts, tall, wide, maxOf(edge, side), track, if (toolsAbove) back else above, if (toolsAbove) FocusRequester.Default else back)
            if (!parts.timeAbove && !merged) Times(t, parts, tall)
            if (!toolsAbove) Actions(t, parts.words, tall, above, track, back, merged)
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
private fun InfoPane(item: Item, tab: InfoTab?) = if (tab == InfoTab.CAST) CastPane(item) else DetailsPane(item)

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

private val Ctl.casting get() = icon == PlayerIcons.Cast || icon == PlayerIcons.CastConnected

/** Back on touch screens, and the title unless it stands at the foot. Upright there is no room for it in the middle. */
@Composable
private fun Header(t: Transport, parts: PlayerParts, cast: FocusRequester, back: FocusRequester, signs: Map<PlayerParts.Title, Sign>, tall: Boolean, edge: Dp, modifier: Modifier) {
    val tv = television()
    Box(modifier.fillMaxWidth().padding(top = if (tv) 30.dp else if (tall) 16.dp else 8.dp)) {
        if (!tv) IconButton(onClick = t.onBack, modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp).size(48.dp)) {
            Icon(PlayerIcons.Back, stringResource(R.string.player_back), tint = Color.White, modifier = Modifier.size(25.dp))
        }
        val buttons = t.top.filter { !tv || it.casting }.sortedBy { it.casting }
        Row(Modifier.align(Alignment.CenterEnd).padding(end = if (tv) edge else 6.dp)) {
            buttons.forEach { c ->
                Tool(c, false, if (tv) Modifier.focusRequester(cast).focusProperties { down = back } else Modifier) {}
            }
        }
        val side = if (tv) edge else 60.dp
        val end = if (tv) edge + 48.dp * buttons.size else 12.dp + 48.dp * t.top.size
        val middle = signs[PlayerParts.Title.MIDDLE]
        val beside = signs[PlayerParts.Title.SIDE]
        // Two of them share the width.
        val share = if (middle != null && beside != null) 0.34f else 1f
        middle?.let { Title(t, parts, it, tall, foot = false, Modifier.align(Alignment.Center).then(if (share < 1f) Modifier.fillMaxWidth(0.3f) else Modifier.padding(horizontal = 112.dp)), Alignment.CenterHorizontally) }
        beside?.let { Title(t, parts, it, tall, foot = false, Modifier.align(Alignment.CenterStart).fillMaxWidth(share).padding(start = side, end = if (middle != null) 0.dp else end)) }
    }
}

/** The logo, the name, and the episode below whichever says the name. */
@Composable
private fun Title(t: Transport, parts: PlayerParts, sign: Sign, tall: Boolean, foot: Boolean, modifier: Modifier, side: Alignment.Horizontal = Alignment.Start) {
    val both = parts.sign == PlayerParts.Sign.BOTH && t.state.logoUrl != null
    val size = (if (both) parts.nameSize else parts.titleSize).ordinal
    val face = MaterialTheme.typography.headlineMedium
    // At the top it stands between buttons, at the foot it has the whole width.
    val (letters, line) = when {
        foot -> if (tall) listOf(20 to 28, 30 to 36, 34 to 42)[size] else listOf(20 to 28, 30 to 36, 44 to 52)[size]
        else -> if (tall) listOf(17 to 24, 20 to 28, 24 to 32)[size] else listOf(19 to 26, 24 to 32, 32 to 42)[size]
    }
    val style = (if (size == 0 && parts.titleFace == null) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium) else face)
        .copy(fontSize = letters.sp, lineHeight = line.sp).let { s -> parts.titleFace?.let { s.copy(fontFamily = it.family, fontWeight = FontWeight.Bold) } ?: s }
    val large = parts.titleSize.ordinal
    Column(if (foot) modifier.clearSpeech() else modifier, horizontalAlignment = side) {
        if (sign.logo) AsyncImage(
            t.state.logoUrl, t.state.title.takeIf { !both }, Modifier.then(if (foot) Modifier else Modifier.logoBoundary()).testTag("logo").height((if (television() || foot) listOf(44, 62, 88) else if (tall) listOf(28, 36, 46) else listOf(34, 46, 62))[large].dp).widthIn(max = if (foot && parts.form != Form.PLAIN) 290.dp else if (large == 2) 380.dp else 300.dp),
            contentScale = ContentScale.Fit, alignment = if (side != Alignment.Start) Alignment.Center else if (foot) Alignment.BottomStart else Alignment.CenterStart,
        )
        if (sign.name) Text(t.state.title, Modifier.padding(top = if (sign.logo) 4.dp else 0.dp), style = style, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sign.name || !both) Episode(t, parts.episode, Modifier.padding(top = if (sign.logo && !sign.name) 6.dp else 0.dp))
    }
}

/** The episode's name and who watches along; a film's year says nothing here. */
@Composable
private fun Episode(t: Transport, named: Boolean, modifier: Modifier) {
    val line = listOfNotNull(t.state.subtitle.takeIf { named && t.state.stream?.item?.seriesId != null }, t.state.company?.line()).joinToString(" · ")
    if (line.isEmpty()) return
    Text(line, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp), color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
private fun TouchTransport(t: Transport, large: Boolean, play: FocusRequester, below: FocusRequester, cast: FocusRequester?, modifier: Modifier) {
    // Fades with the details, which need the room on a phone held sideways.
    AnimatedVisibility(t.info == null && t.aim == null, modifier, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.then(if (television()) Modifier.focusProperties {
                up = cast ?: FocusRequester.Default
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
    val letters = if (tall) 14 else 16
    return MaterialTheme.typography.bodyLarge.copy(
        fontSize = letters.sp, lineHeight = maxOf(24, letters + 8).sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum", textDirection = TextDirection.Content,
    )
}

/** The time in short, at the far end of the tools. Over a strip of the film the moment itself is told there already. */
@Composable
private fun TimeBeside(t: Transport, parts: PlayerParts) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    val now = PlaybackRules.formatTime(t.shown)
    val length = PlaybackRules.formatTime(t.duration)
    val left = "−" + PlaybackRules.formatTime((t.duration - t.shown).coerceAtLeast(0))
    val strip = t.film != null
    Row(Modifier.padding(start = 16.dp), Arrangement.spacedBy(14.dp)) {
        val style = figures(false)
        if (!strip) Text(if (parts.time == PlayerParts.Time.TOTAL) "$now / $length" else now, style = style, color = Color.White, maxLines = 1)
        else if (parts.time == PlayerParts.Time.TOTAL) Text(length, style = style, color = Color.White, maxLines = 1)
        if (parts.time == PlayerParts.Time.LEFT) Text(left, style = style, color = Color.White, maxLines = 1)
        if (parts.ends != PlayerParts.Ends.NONE && t.duration > t.shown && t.speed > 0) Text(endsAt(t), style = style, color = Soft, maxLines = 1)
    }
}

@Composable
private fun endsAt(t: Transport): String {
    val at = clock(LocalContext.current, System.currentTimeMillis() + ((t.duration - t.shown) / t.speed).toLong())
    return stringResource(R.string.player_ends_at, "\u2068$at\u2069")
}

/** Where we are on the left, what is left and when it ends on the right: the same sides as the timeline they belong to. low: subtitles stand right above it. */
@Composable
private fun Times(t: Transport, parts: PlayerParts, tall: Boolean) {
    val figures = figures(tall)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().padding(bottom = if (parts.timeAbove) 2.dp else 0.dp), verticalAlignment = Alignment.Bottom) {
            val now = PlaybackRules.formatTime(t.shown)
            Text(if (parts.time == PlayerParts.Time.TOTAL) now + " / " + PlaybackRules.formatTime(t.duration) else now, Modifier.weight(1f), style = figures, color = Color.White, maxLines = 1)
            if (parts.ends != PlayerParts.Ends.NONE && t.duration > t.shown && t.speed > 0) Text(endsAt(t), style = figures, color = Color.White, maxLines = 1)
            if (parts.time == PlayerParts.Time.LEFT) Text("−" + PlaybackRules.formatTime((t.duration - t.shown).coerceAtLeast(0)), Modifier.padding(start = 18.dp), style = figures, color = Color.White, maxLines = 1)
        }
    }
}


@Composable
private fun Timeline(t: Transport, parts: PlayerParts, tall: Boolean, wide: Dp, past: Dp, track: FocusRequester, above: FocusRequester, below: FocusRequester) {
    val tv = television()
    // A sample shows the timeline as the remote finds it.
    val sample = LocalSample.current
    var on by remember { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(0) }
    val style = BarStyle((if (tall) (parts.bar - 1).coerceAtLeast(PlayerParts.BAR.first) else parts.bar).dp, parts.round, Color(parts.barColor), parts.knob, parts.knobSize)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        // The strip runs on to both edges of the screen, and shows by itself what is aimed at.
        val strip = t.film != null
        Box(Modifier.then(if (strip) Modifier.toTheEdges(past) else Modifier).fillMaxWidth().onSizeChanged { width = it.width }) {
            AimView(if (strip) t.aim?.let { Aim(it.at, null, it.picture, it.onJump, it.onAim) } else t.aim, wide, t.fraction, width)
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

/** Subtitles and sound say which track is on; the other tools name themselves at the far end while the remote is on them. */
@Composable
private fun Actions(t: Transport, words: Boolean, tall: Boolean, above: FocusRequester, track: FocusRequester, back: FocusRequester, timed: Boolean = false) {
    val tv = television()
    val playerToolsAbove = tv && playerParts().toolsAbove
    val tools = if (tv) t.actions + t.top.filterNot { it.casting } else t.actions
    val first = remember { FocusRequester() }
    var named by remember { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().padding(top = if (tv) 6.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        val spread = tall && tools.size * 48 <= (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 96)
        Row(
            // The scroll goes outside the group, or the remote comes back to the first tool and not to the one it left.
            Modifier.weight(1f).then(if (spread) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                .then(if (tv) Modifier.focusRequester(back).focusRestorer(first).focusGroup() else Modifier),
            horizontalArrangement = if (spread) Arrangement.SpaceBetween else Arrangement.spacedBy(if (tv) 2.dp else 0.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            tools.forEachIndexed { i, c ->
                Tool(c, words = words && !tall, Modifier.focusProperties { if (tv) { up = if (playerToolsAbove) above else track; if (playerToolsAbove) down = track } }.then(if (i == 0) Modifier.focusRequester(first) else Modifier)) { on ->
                    if (on) named = c.label.takeIf { c.value == null } else if (named == c.label) named = null
                }
            }
        }
        val line = named ?: t.chapter.takeIf { !timed }
        if (!tall && line != null) Text(
            line, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End, modifier = Modifier.padding(start = 16.dp).widthIn(max = 260.dp),
        )
        if (timed) TimeBeside(t, playerParts())
    }
}

@Composable
private fun Tool(c: Ctl, words: Boolean, modifier: Modifier = Modifier, onFocus: (Boolean) -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val on by touches.collectIsFocusedAsState()
    LaunchedEffect(on) { onFocus(on) }
    val plate by animateColorAsState(if (on || c.open) Color(0x29FFFFFF) else Color.Transparent, tween(200), label = "plate")
    val ink by animateColorAsState(if (on) Color(0xFF48E4D6) else Color.White, tween(200), label = "ink")
    val value = c.value.takeIf { words }
    val spoken = listOfNotNull(c.label, c.value).joinToString(": ")
    Row(
        modifier.height(if (television()) 44.dp else 48.dp).clip(RoundedCornerShape(10.dp))
            .background(plate).tvFocus(ring = false)
            .clickable(touches, indication = null, role = Role.Button, onClick = c.onClick).semantics { contentDescription = spoken }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Among logos the tools are written out: what it is, and what it is set to.
        if (value != null && playerParts().form == Form.LOGOS) Text(c.label, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = ink.copy(alpha = 0.74f), maxLines = 1)
        else Icon(c.icon, null, tint = ink, modifier = Modifier.size(if (television()) 22.dp else 24.dp))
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
