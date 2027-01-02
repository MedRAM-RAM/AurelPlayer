package com.medram.aurelplayer.player

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the viewer sets while a film runs: four pages of one panel, and the rest behind its icon. */
internal val MENU = listOf(Panel.SUBTITLES to R.string.player_subtitles, Panel.AUDIO to R.string.player_audio, Panel.QUALITY to R.string.player_quality, Panel.SPEED to R.string.player_speed)

/** The pages a panel is one of, and the way to the others. Null where a panel stands alone and has a title instead. */
internal class Tabs(val now: Panel, val shown: List<Panel>, val onOpen: (Panel) -> Unit)

internal val LocalTabs = staticCompositionLocalOf<Tabs?> { null }

@Composable
internal fun speedName(speed: Float): String = if (speed == 1f) stringResource(R.string.player_speed_normal) else "\u2066${if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()}×\u2069"

@Composable
internal fun RowScope.TabRow(tabs: Tabs) {
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        MENU.filter { it.first in tabs.shown }.forEach { (panel, name) ->
            val on = panel == tabs.now
            Box(
                Modifier.heightIn(min = 48.dp).tvFocus().selectable(on, role = Role.Tab) { tabs.onOpen(panel) }.padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(name), color = if (on) Color.White else Muted, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
    IconButton(onClick = { tabs.onOpen(Panel.OPTIONS) }, modifier = Modifier.tvFocus().semantics { selected = tabs.now == Panel.OPTIONS }) {
        Icon(PlayerIcons.Options, stringResource(R.string.player_options), tint = if (tabs.now == Panel.OPTIONS) Color.White else Muted, modifier = Modifier.size(20.dp))
    }
}

/** One choice in the look's own large letters. The one in use grows; what it is stands at the other end. */
@Composable
internal fun BigRow(title: String, detail: String?, selected: Boolean, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val grown by animateFloatAsState(if (selected) 1f else 0f, spring(Spring.DampingRatioNoBouncy, 400f), label = "choice")
    val right = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        Modifier.padding(vertical = 2.dp).fillMaxWidth().heightIn(min = 48.dp).tvFocus(initial = selected).clickable(role = Role.RadioButton, onClick = onClick).semantics { this.selected = selected }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            title,
            Modifier.weight(1f).graphicsLayer {
                scaleX = 0.76f + 0.24f * grown; scaleY = scaleX
                alpha = 0.7f + 0.3f * grown
                transformOrigin = TransformOrigin(if (right) 1f else 0f, 0.5f)
            },
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp, lineHeight = 42.sp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (!detail.isNullOrBlank()) Text(detail, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing?.invoke()
    }
}

/** One thing that can be chosen from a wheel. */
internal class Choice(val name: String, val pick: () -> Unit)

internal class Wheel(val title: String, val choices: List<Choice>, val at: Int)

/** Everything a film is played with at once, over its foot: a wheel for each. [tools] are what subtitles can be helped with. */
@Composable
internal fun Wheels(wheels: List<Wheel>, first: Int, tools: List<Triple<ImageVector, String, () -> Unit>>, onClose: () -> Unit) {
    val dismiss = if (playerFeatures().tv) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = onClose)
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x66000000), 0.35f to Color(0x99000000), 1f to Color(0xF2000000))).then(dismiss)) {
        val tall = maxHeight > maxWidth
        val high = if (maxHeight < 420.dp) 250.dp else 310.dp
        Row(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(6.dp).horizontalScroll(rememberScrollState())) {
            tools.forEach { (icon, name, onClick) -> IconButton(onClick = onClick, modifier = Modifier.size(48.dp).tvFocus()) { Icon(icon, name, tint = Color.White, modifier = Modifier.size(22.dp)) } }
            if (playerFeatures().closeButton) IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) { Icon(PlayerIcons.Close, stringResource(R.string.player_close), tint = Color.White, modifier = Modifier.size(20.dp)) }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal = if (tall) 14.dp else 48.dp).padding(bottom = if (tall) 32.dp else 8.dp).fillMaxWidth().height(high),
            horizontalArrangement = Arrangement.spacedBy(if (tall) 8.dp else 20.dp),
        ) { wheels.forEachIndexed { n, wheel -> key(wheel.title) { WheelColumn(wheel, n == first, if (tall) 17 else 32, Modifier.weight(1f)) } } }
    }
}

private const val STEP = 46

@Composable
private fun WheelColumn(wheel: Wheel, initial: Boolean, letters: Int, modifier: Modifier) {
    val tv = television()
    val scope = rememberCoroutineScope()
    val turn = remember { Animatable(wheel.at.toFloat()) }
    // Where the wheel is meant to rest. Only what it still rests on a moment later is chosen: a turn past others leaves them alone.
    var goal by remember(wheel.at) { mutableIntStateOf(wheel.at) }
    val now by rememberUpdatedState(wheel)
    LaunchedEffect(goal, wheel.at) {
        turn.animateTo(goal.toFloat(), spring(Spring.DampingRatioNoBouncy, 260f, 0.001f))
        if (goal != now.at) { delay(180); now.choices.getOrNull(goal)?.pick?.invoke() }
    }
    val pitch = with(LocalDensity.current) { STEP.dp.toPx() }
    val near by remember { derivedStateOf { turn.value.roundToInt() } }
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "wheel")
    val right = LocalLayoutDirection.current == LayoutDirection.Rtl
    val named = now.choices.getOrNull(goal)?.name.orEmpty()
    Column(
        modifier.tvFocus(initial = initial, ring = false).then(
            if (!tv) Modifier else Modifier.onKeyEvent {
                val key = it.nativeKeyEvent
                val by = when (key.keyCode) { KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> return@onKeyEvent false }
                val to = goal + by
                // Past its ends the remote goes on to what stands above.
                if (to !in now.choices.indices) return@onKeyEvent false
                if (key.action == KeyEvent.ACTION_DOWN) goal = to
                true
            }.semantics(mergeDescendants = true) { contentDescription = wheel.title; stateDescription = named }.focusable(interactionSource = touches),
        ),
    ) {
        Text(wheel.title, Modifier.padding(bottom = 4.dp).graphicsLayer { alpha = 0.72f + 0.28f * lit }, color = Color.White, fontSize = 14.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        Box(Modifier.size(width = 28.dp, height = 3.dp).graphicsLayer { alpha = lit }.background(Color.White))
        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().draggable(
                rememberDraggableState { by -> scope.launch { turn.snapTo((turn.value - by / pitch).coerceIn(0f, now.choices.lastIndex.coerceAtLeast(0).toFloat())) } }, Orientation.Vertical,
                onDragStopped = { speed ->
                    val to = (turn.value - speed / pitch * 0.14f).roundToInt().coerceIn(0, now.choices.lastIndex.coerceAtLeast(0))
                    if (to == goal) turn.animateTo(to.toFloat(), spring(Spring.DampingRatioNoBouncy, 260f, 0.001f)) else goal = to
                },
            ),
            contentAlignment = Alignment.CenterStart,
        ) {
            for (n in (near - 2).coerceAtLeast(0)..(near + 2).coerceAtMost(wheel.choices.lastIndex)) key(n) {
                Text(
                    wheel.choices[n].name,
                    Modifier.fillMaxWidth().graphicsLayer {
                        val off = n - turn.value
                        val far = abs(off)
                        translationY = off * pitch
                        val scale = 1f - 0.34f * far.coerceAtMost(1f)
                        scaleX = scale; scaleY = scale
                        transformOrigin = TransformOrigin(if (right) 1f else 0f, 0.5f)
                        alpha = (if (far <= 1f) 1f - 0.34f * far else 0.66f * (2.6f - far) / 1.6f).coerceIn(0f, 1f)
                    }.then(if (tv) Modifier else Modifier.selectable(n == goal, role = Role.RadioButton) { goal = n }),
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = letters.sp, lineHeight = STEP.sp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The subtitles as a wheel has them: off, then every one under its language. A language with several of them numbers them. */
@Composable
internal fun subtitleWheel(state: PlayerUiState, onSelect: (String?) -> Unit): Wheel {
    val groups = remember(state.subtitles, state.subtitleLanguage) { SubtitleChoice.groups(state.subtitles, state.subtitleLanguage) }
    val unknown = stringResource(R.string.player_unknown_language)
    val all = groups.flatMap { (language, list) -> list.mapIndexed { n, o -> o to (Languages.displayName(language) ?: unknown) + if (list.size > 1) " ${n + 1}" else "" } }
    return Wheel(
        stringResource(R.string.player_subtitles), listOf(Choice(stringResource(R.string.player_off)) { onSelect(null) }) + all.map { (o, name) -> Choice(name) { onSelect(o.key) } },
        all.indexOfFirst { it.first.key == state.subtitleKey } + 1,
    )
}
