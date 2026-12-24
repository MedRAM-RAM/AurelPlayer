package com.medram.aurelplayer.player

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.core.Trickplay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A place on the timeline that a finger or the remote points at. [film] is null where the server has no pictures of the title.
 * [onJump] goes there, once the finger has been lifted, and [onAim] points at another place instead.
 */
internal class Aim(val at: Long, val film: Trickplay?, val picture: suspend (Long) -> Bitmap?, val onJump: (() -> Unit)?, val onAim: ((Long) -> Unit)?)

/** One moment of the film; [picture] is the last one it had until its own has come. */
private class Cell(index: Int) {
    var index by mutableIntStateOf(index)
    var picture by mutableStateOf<Bitmap?>(null)
    var shown = -1
}

/** The moments around the one that is aimed at, each in a place of its own along the strip, and how far the strip has rolled. */
private class Strip(private val film: Trickplay, private val load: suspend (Long) -> Bitmap?) {
    val cells = mutableStateMapOf<Int, Cell>()
    val rolled = Animatable(0f)
    private var middle = 0

    /**
     * Rolls by one place for each new moment, however far away it is: a quick finger sees a strip that runs, never one that flies
     * past or jumps. While a step is under way the finger moves on, and the next one goes to where it is by then.
     */
    suspend fun follow(moments: Flow<Int>) = coroutineScope {
        var beside: Job? = null
        moments.conflate().collect { index ->
            beside?.cancel()
            cells[middle]?.let { middle += (index - it.index).sign }
            for (side in -1..1) {
                val here = index + side
                if (here !in 0 until film.count) cells.remove(middle + side) else cells[middle + side]?.let { it.index = here } ?: cells.put(middle + side, Cell(here))
            }
            cells.keys.filter { abs(it - middle) > 2 }.forEach(cells::remove)
            val goal = middle.toFloat()
            launch { rolled.animateTo(goal, spring(Spring.DampingRatioNoBouncy, 420f)) }
            fill(middle)
            val at = middle
            beside = launch { fill(at + 1); fill(at - 1) }
            snapshotFlow { abs(rolled.value - goal) }.first { it < 0.5f }
        }
    }

    private suspend fun fill(place: Int) {
        val cell = cells[place] ?: return
        val index = cell.index
        if (cell.shown == index) return
        val picture = load(index * film.intervalMs) ?: return
        if (cell.index == index) { cell.picture = picture; cell.shown = index }
    }
}

private const val SIDE = 0.74f
private val shape = RoundedCornerShape(12.dp)

/** What is to be seen where [aim] points, above the timeline: the moment itself in the middle, the one before it and the one after it. */
@Composable
internal fun AimView(aim: Aim?, wide: Dp, fraction: Float, width: Int) {
    // What was last shown stays while it fades away.
    var last by remember { mutableStateOf(aim) }
    if (aim != null) last = aim
    val shown = last ?: return
    AnimatedVisibility(
        aim != null, Modifier.above(if (shown.film != null) 0.5f else fraction, width),
        enter = fadeIn(tween(160)) + scaleIn(tween(220), 0.92f, TransformOrigin(0.5f, 1f)), exit = fadeOut(tween(140)) + scaleOut(tween(140), 0.96f, TransformOrigin(0.5f, 1f)),
    ) {
        val live = aim != null
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (shown.film != null) Moments(shown, shown.film, live, wide)
            Time(shown, live)
        }
    }
}

@Composable
private fun Moments(aim: Aim, film: Trickplay, live: Boolean, wide: Dp) {
    val now by rememberUpdatedState(aim)
    val strip = remember(film) { Strip(film) { now.picture(it) } }
    LaunchedEffect(strip) { strip.follow(snapshotFlow { film.index(now.at) }) }
    val held = live && aim.onJump != null
    val gap = 10.dp
    Box(Modifier.padding(bottom = 8.dp).width(wide).aspectRatio(film.width.toFloat() / film.height), contentAlignment = Alignment.Center) {
        strip.cells.forEach { (place, cell) ->
            key(place) {
                val step = film.intervalMs * cell.index
                val time = "\u2066${PlaybackRules.formatTime(step)}\u2069"
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        // Read while drawing: the roll never composes anything again.
                        val off = place - strip.rolled.value
                        val near = abs(off).coerceAtMost(1f)
                        val scale = 1f - (1f - SIDE) * near
                        val first = size.width * (1f + SIDE) / 2 + gap.toPx()
                        translationX = off.sign * (near * first + (abs(off) - near) * (size.width * SIDE + gap.toPx()))
                        scaleX = scale
                        scaleY = scale
                        alpha = (2f - abs(off)).coerceIn(0f, 1f)
                    }.clip(shape).background(Color.Black).drawWithContent {
                        drawContent()
                        drawRect(Color.Black, alpha = 0.45f * abs(place - strip.rolled.value).coerceAtMost(1f))
                    }
                        .then(if (held && film.index(aim.at) != cell.index && aim.onAim != null) Modifier.clickable(role = Role.Button) { aim.onAim.invoke(step) }.semantics { contentDescription = time } else Modifier),
                ) {
                    Crossfade(cell.picture, animationSpec = tween(120), label = "moment") { picture ->
                        if (picture != null) Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
        // The frame stands still, and the moments roll through it.
        Box(Modifier.fillMaxSize().clip(shape).border(if (held) 3.dp else 2.dp, Color.White, shape).jump(aim, held).testTag("moment"))
    }
}

/** When that is. Once the finger is gone it says what a tap does. */
@Composable
private fun Time(aim: Aim, live: Boolean) {
    val held = live && aim.onJump != null
    val time = "\u2066${PlaybackRules.formatTime(aim.at)}\u2069"
    val ground by animateColorAsState(if (held) Color.White else Color(0xE6111113), tween(200), label = "aim")
    Text(
        if (held) stringResource(R.string.player_jump, time) else time,
        Modifier.clip(shape).background(ground).jump(aim, held).testTag("aim").heightIn(min = if (held) 48.dp else 34.dp).wrapContentHeight().padding(horizontal = 16.dp),
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp, fontFeatureSettings = "tnum", textDirection = TextDirection.Content),
        fontWeight = FontWeight.SemiBold, color = if (held) Color(0xFF111113) else Color.White, maxLines = 1,
    )
}

private fun Modifier.jump(aim: Aim, held: Boolean) = if (held && aim.onJump != null) clickable(role = Role.Button, onClick = aim.onJump) else this

/** Puts it right above the timeline, centred on [fraction] of its [width] as far as the edges let it. */
private fun Modifier.above(fraction: Float, width: Int) = layout { measurable, _ ->
    val it = measurable.measure(Constraints())
    layout(0, 0) { it.place((fraction * width - it.width / 2).coerceIn(0f, (width - it.width).coerceAtLeast(0).toFloat()).roundToInt(), -it.height - 10.dp.roundToPx()) }
}
