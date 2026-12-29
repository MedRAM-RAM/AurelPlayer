package com.medram.aurelplayer.ui.looks

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.size.Size as ImageSize
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.runtime.collectAsState

/** Off at once and calm at the end, without a swing: everything on a reel moves by this one spring. */
private val turning = spring<Float>(Spring.DampingRatioNoBouncy, 210f, 0.001f)

/**
 * Where a list of titles stands, as one number: 2.5 is half way from the third to the fourth. Pictures, names and the colour
 * behind them all read it while drawing, so they move together and nothing is composed again on the way.
 */
@Stable
internal class Reel(start: Int) {
    var at by mutableFloatStateOf(start.toFloat())
        private set
    var last by mutableIntStateOf(Int.MAX_VALUE)
    /** The title at or right before the place; changes once per title. */
    val near by derivedStateOf { floor(at).toInt() }
    /** How far another list has come in after this one was chosen. */
    val turned = Animatable(1f)
    var onRest: (Int) -> Unit = {}
    /** How many pixels a finger moves for one title. */
    private var pitch = 1f
    private var goal = start

    private fun by(delta: Float): Float {
        val before = at
        at = (before + delta / pitch).coerceIn(0f, last.toFloat())
        return (at - before) * pitch
    }

    val scroll = ScrollableState(::by)

    suspend fun go(to: Int, living: Boolean) {
        if (goal == to && scroll.isScrollInProgress) return
        goal = to
        if (at == to.toFloat()) return
        scroll.scroll {
            // A long way back is walked only at its end.
            if (!living) at = to.toFloat() else if (abs(at - to) > 6) at = to + if (at > to) 6f else -6f
            settle(to, 0f)
        }
    }

    private suspend fun ScrollScope.settle(to: Int, speed: Float) {
        animate(at, to.toFloat(), speed, turning) { value, _ -> at = value.coerceIn(0f, last.toFloat()) }
    }

    /** A flick goes as far as its speed carries it and rests on a title. */
    val fling = object : FlingBehavior {
        override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
            val speed = initialVelocity / pitch
            val to = (at + speed * 0.16f).roundToInt().coerceIn(0, last)
            goal = to
            onRest(to)
            settle(to, speed)
            return 0f
        }
    }

    fun paced(pixels: Float) { pitch = pixels }
}

/** Lets a finger turn [reel], up and down or, where the titles stand side by side, [across]. */
@Composable
internal fun Modifier.reel(reel: Reel, across: Boolean, touch: Boolean): Modifier {
    reel.paced(with(LocalDensity.current) { (if (across) 150.dp else 96.dp).toPx() })
    // What lies ahead comes when the finger goes the other way; [scrollable] knows the reading direction.
    return if (!touch) this else scrollable(reel.scroll, if (across) Orientation.Horizontal else Orientation.Vertical, flingBehavior = reel.fling, reverseDirection = !(across && androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl))
}

/** The places of [reel] that are worth drawing now, from [before] the current one to [after] it. */
@Composable
internal fun Reel.window(count: Int, before: Int, after: Int): IntRange {
    val range by remember(this, count, before, after) { derivedStateOf { (near - before).coerceAtLeast(0)..(near + after).coerceAtMost(count - 1) } }
    return range
}

/** How much a place is the current one: 1 on it, 0 from one title away. */
internal fun Reel.nearness(n: Int): Float = 1f - min(1f, abs(n - at))

/**
 * A title's logo, as large as [width] by [height] allow, from the start edge; its name in the look's large face where the
 * library has none. At [lit] 0 a logo is a plain white shape, [quiet] strong, and at 1 it has its own colours.
 */
@Composable
internal fun Sign(slot: Slot, width: Dp, height: Dp, letters: Float, modifier: Modifier = Modifier, quiet: Float = 0.62f, lit: () -> Float = { 1f }) {
    val ctx = LocalContext.current
    val logo = slot.item?.logoUrl?.takeIf { it.isNotBlank() }
    val ground = LocalScene.current
    Box(modifier.size(width, height), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
        val painter = if (logo == null) null else rememberAsyncImagePainter(remember(logo) { ImageRequest.Builder(ctx).data(logo).size(ImageSize.ORIGINAL).build() })
        val state = painter?.state?.collectAsState()?.value
        if (painter == null || state is AsyncImagePainter.State.Error) FitTitle(slot.title(), letters, width) { Color.White.copy(alpha = quiet + (1f - quiet) * lit()).compositeOver(ground.color()) }
        else LogoShape(painter, quiet, lit)
    }
}

@Composable
private fun BoxScope.LogoShape(painter: AsyncImagePainter, quiet: Float, lit: () -> Float) {
    Box(Modifier.matchParentSize().drawBehind {
        val own = painter.intrinsicSize
        if (!own.isSpecified || own.width <= 0f || own.height <= 0f) return@drawBehind
        val fit = min(size.width / own.width, size.height / own.height)
        val drawn = Size(own.width * fit, own.height * fit)
        val on = lit()
        translate(if (layoutDirection == LayoutDirection.Rtl) size.width - drawn.width else 0f, (size.height - drawn.height) / 2) {
            with(painter) {
                if (on < 1f) draw(drawn, quiet * (1f - on), ColorFilter.tint(Color.White))
                if (on > 0f) draw(drawn, on)
            }
        }
    })
}
