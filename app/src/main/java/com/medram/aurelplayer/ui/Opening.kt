package com.medram.aurelplayer.ui

import android.graphics.Matrix
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.medram.aurelplayer.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/** How far the opening has come. A new one that does not [play] is over before it began. */
@Stable
class OpeningState(play: Boolean) {
    /** Milliseconds of the unfolding, up to [Film.STANDS]. */
    var at by mutableFloatStateOf(0f)
        private set

    /** The way through the play button into the app, from 0 to 1. */
    var into by mutableFloatStateOf(0f)
        private set

    /** The app lies behind the picture. */
    var ready by mutableStateOf(!play)
        private set

    var over by mutableStateOf(!play)
        private set
    private var hurried = false

    /** A tap or a key: the viewer wants to go in now. */
    fun hurry() { hurried = true }

    suspend fun run() {
        if (over) return
        move(Film.STANDS, { hurried }) { at = it }
        // The app is put together while nothing moves, and nothing moves again before that is done.
        ready = true
        calm()
        val way = if (hurried) Film.THROUGH / 2 else Film.THROUGH
        move(way, { false }) { into = it / way }
        over = true
    }

    /** A frame that comes late holds the film up instead of tearing a piece out of it. */
    private suspend fun move(length: Float, enough: () -> Boolean, show: (Float) -> Unit) {
        var last = withFrameNanos { it }
        var done = 0f
        while (done < length && !enough()) withFrameNanos {
            done = (done + ((it - last) / 1e6f).coerceAtMost(40f)).coerceAtMost(length)
            last = it
            show(done)
        }
    }

    private suspend fun calm() {
        val first = withFrameNanos { it }
        var last = first
        var quiet = 0
        while (quiet < 4 && last - first < 1_500_000_000) withFrameNanos {
            quiet = if (it - last < 34_000_000) quiet + 1 else 0
            last = it
        }
    }

    companion object {
        /** The app as it lies behind the button: far off and dark at first. */
        fun GraphicsLayerScope.behind(into: Float) {
            scaleX = lerp(0.84f, 1f, 1 - (1 - into).pow(3))
            scaleY = scaleX
            alpha = (into / 0.3f).coerceAtMost(1f)
        }
    }
}

/**
 * The opening of the app: the play button of the logo unfolds into its house, the name arrives, and the way in leads
 * through the play button. [content] is the app.
 */
@Composable
fun Opening(state: OpeningState, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        if (state.ready) Box(if (state.over) Modifier else Modifier.graphicsLayer { with(OpeningState.Companion) { behind(state.into) } }) { content() }
        if (!state.over) {
            val film = rememberFilm()
            Canvas(Modifier.fillMaxSize().pointerInput(state) { detectTapGestures(onPress = { state.hurry() }) }) { with(film) { picture(state.at, state.into) } }
            LaunchedEffect(state) { state.run() }
        }
    }
}

@Composable
internal fun rememberFilm(): Film {
    val name = LocalContext.current.resources.getStringArray(R.array.opening_name)
    return remember { Film(name.map { PathParser().parsePathString(it).toPath() }) }
}

/** The pictures of the opening. Everything is measured in the grid of the logo, from the middle of the house. */
internal class Film(private val name: List<Path>) {
    /** One side of the house. It hangs on a side of the play button: [on] is a point of it, [out] points away from the button. */
    private class Flap(val shape: Path, val on: Offset, val out: Offset, val from: Float, val until: Float, val face: Brush, val shadow: (Float) -> Brush)

    private val top = Offset(MIDDLE.x - R / 2, MIDDLE.y - R * SIN60)
    private val bottom = Offset(MIDDLE.x - R / 2, MIDDLE.y + R * SIN60)
    private val tip = Offset(MIDDLE.x + R, MIDDLE.y)
    private val play = Path().apply { moveTo(top.x, top.y); lineTo(tip.x, tip.y); lineTo(bottom.x, bottom.y); close() }
    private val up = Offset(0f, -1f)
    private val right = Offset(SIN60, 0.5f)
    private val left = Offset(-SIN60, 0.5f)

    private val flaps: List<Flap> = run {
        val house = house()
        fun side(a: Offset, along: Offset, beside: Offset) = Path().apply {
            val far = 120f
            moveTo(a.x, a.y)
            (a + along * far).let { lineTo(it.x, it.y) }
            (a + along * far + beside * far).let { lineTo(it.x, it.y) }
            (a + beside * far).let { lineTo(it.x, it.y) }
            close()
        }.let { Path.combine(PathOperation.Intersect, house, it) }
        fun shade(ink: Color, a: Offset, towards: Offset): (Float) -> Brush = { Brush.linearGradient(listOf(ink.copy(alpha = 0.5f * it), ink.copy(alpha = 0f)), a, a + towards * 8.5f) }
        listOf(
            Flap(side(bottom, up, left), bottom, Offset(-1f, 0f), 150f, 580f, Brush.linearGradient(listOf(Color(0xFFE9563F), Color(0xFFFF7F50), Color(0xFFFF9A55)), Offset(-20f, -16f), Offset(-20f, 20f)), shade(Color(0xFF6E1E1E), bottom, Offset(-0.5f, -SIN60))),
            Flap(side(tip, left, right).let { low -> Path.combine(PathOperation.Union, low, Path.combine(PathOperation.Intersect, house, Path().apply { moveTo(tip.x, tip.y); (tip + left * 60f).let { lineTo(it.x, it.y) }; lineTo(tip.x, 90f); (tip + right * 60f).let { lineTo(it.x, it.y) }; close() })) }, tip, Offset(0.5f, SIN60), 270f, 700f, Brush.linearGradient(listOf(Color(0xFFFFBE4F), Color(0xFFFFD267), Color(0xFFFFEDB5)), Offset(-16f, 22f), Offset(24f, 10f)), shade(Color(0xFF7A3410), tip, Offset(-0.5f, SIN60))),
            Flap(side(top, right, up), top, Offset(0.5f, -SIN60), 390f, 860f, Brush.linearGradient(listOf(Color(0xFFFFDB7A), Color(0xFFFFC457), Color(0xFFFF8F4F)), Offset(-8f, -14f), Offset(24f, 6f)), shade(Color(0xFF7A2E10), top, Offset(1f, 0f))),
        )
    }

    private val matrix = Matrix()
    private val ground = Path().apply { fillType = PathFillType.EvenOdd }

    fun DrawScope.picture(at: Float, into: Float) {
        val small = 3.dp.toPx()
        val large = (minOf(size.width, size.height) * 0.0082f).coerceAtMost(4.8.dp.toPx())
        // The button starts where the system has put it before the app could draw, and as large.
        val grown = soft(at, 160f, 980f)
        val u = lerp(small, large, grown)
        val home = lerp(center - MIDDLE * u, center - Offset(0f, 9.5f * u), grown)
        // Going in, the middle of the button comes to the middle of the screen while it grows past its edges.
        val reach = hypot(size.width, size.height) / 2 / (R / 2 * u) * 1.05f
        val way = into.pow(1.7f)
        val scale = exp(ln(reach) * way)
        val button = lerp(home + MIDDLE * u, center, (into * 1.6f).coerceAtMost(1f))
        val s = u * scale
        val origin = button - MIDDLE * s

        val lit = soft(at, 80f, 760f)
        night(origin, s, lit, into)
        withTransform({ translate(origin.x, origin.y); scale(s, s, Offset.Zero) }) {
            glow(at, into)
            // Where the button was, no light stays behind.
            val gone = soft(at, 380f, 640f) * (1 - (into / 0.3f).coerceAtMost(1f))
            if (gone > 0f) drawPath(play, DUSK.copy(alpha = gone))
            button(at, into)
            flaps.forEachIndexed { i, f -> flap(f, at, flaps[(i + 1) % 3]) }
            letters(at, into)
        }
    }

    /** The dark around the house, open where the button is. */
    private fun DrawScope.night(origin: Offset, s: Float, lit: Float, into: Float) {
        ground.rewind()
        ground.fillType = PathFillType.EvenOdd
        ground.addRect(Rect(Offset.Zero, size))
        if (into > 0f) {
            fun put(p: Offset) = origin + p * s
            put(top).let { ground.moveTo(it.x, it.y) }
            put(tip).let { ground.lineTo(it.x, it.y) }
            put(bottom).let { ground.lineTo(it.x, it.y) }
            ground.close()
        }
        val middle = origin + MIDDLE * s
        val brush = Brush.radialGradient(listOf(androidx.compose.ui.graphics.lerp(NIGHT, DUSK, lit), NIGHT), middle, hypot(size.width, size.height) * 0.62f)
        drawPath(ground, brush)
    }

    private fun DrawScope.glow(at: Float, into: Float) {
        val warm = (soft(at, 140f, 620f) * 0.34f - soft(at, 620f, 1240f) * 0.14f) * (1 - (into / 0.5f).coerceAtMost(1f))
        if (warm <= 0f) return
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFF9A4C).copy(alpha = warm), Color(0xFFFF7A4C).copy(alpha = warm * 0.35f), Color.Transparent), MIDDLE, 64f), 64f, MIDDLE)
    }

    /** One side swings out on its edge, towards the viewer and down onto the ground. */
    private fun DrawScope.flap(f: Flap, at: Float, over: Flap) {
        if (at <= f.from) return
        val open = UNFOLD.transform(((at - f.from) / (f.until - f.from)).coerceAtMost(1f))
        val angle = (1 - open) * (PI / 2).toFloat()
        val canvas = drawContext.canvas.nativeCanvas
        val saved = canvas.save()
        if (angle != 0f) canvas.concat(fold(f.on, f.out, angle))
        val seen = ((at - f.from) / 60f).coerceAtMost(1f)
        drawPath(f.shape, f.face, alpha = seen)
        // Steep to the light it is dark; the side that lies over it throws a shadow once it is down.
        val dark = sin(abs(angle)).pow(1.3f) * 0.62f
        if (dark > 0f) drawPath(f.shape, Color(0xFF2A0E14).copy(alpha = dark * seen))
        val covered = soft(at, over.until - 220f, over.until)
        if (covered > 0f) drawPath(f.shape, f.shadow(covered))
        canvas.restoreToCount(saved)
    }

    /** A turn by [angle] about the line through [on] that stands square to [out], seen from in front of the button. */
    private fun fold(on: Offset, out: Offset, angle: Float): Matrix {
        val k = sin(angle) / EYE
        val m = 1 - cos(angle)
        val x = m * out.x + MIDDLE.x * k
        val y = m * out.y + MIDDLE.y * k
        val d = out.x * on.x + out.y * on.y
        matrix.setValues(
            floatArrayOf(
                1 - out.x * x, -out.y * x, d * x,
                -out.x * y, 1 - out.y * y, d * y,
                -out.x * k, -out.y * k, 1 + d * k,
            ),
        )
        return matrix
    }

    /** The button itself: it draws breath, lets its sides go and falls away into the depth, which leaves the way in. */
    private fun DrawScope.button(at: Float, into: Float) {
        val far = FALL.transform(((at - 330f) / 330f).coerceIn(0f, 1f))
        if (far >= 1f || into > 0f) return
        val held = (1 - 0.08f * sin((at / 240f).coerceAtMost(1f) * PI.toFloat())) * (1 - far)
        withTransform({ scale(held, held, MIDDLE) }) {
            drawPath(play, Brush.linearGradient(listOf(Color(0xFFFFE9B0), Color(0xFFFFC457), Color(0xFFFF9A4C)), top, Offset(tip.x, bottom.y)))
            if (far > 0f) drawPath(play, Color(0xFF8E2F2A).copy(alpha = far * 0.8f))
        }
    }

    private fun DrawScope.letters(at: Float, into: Float) {
        val left = 1 - (into / 0.25f).coerceAtMost(1f)
        if (left <= 0f) return
        name.forEachIndexed { i, letter ->
            val come = RISE.transform(((at - NAME - i * 26f) / 320f).coerceIn(0f, 1f))
            if (come > 0f) withTransform({ translate(-WIDTH * LETTERS / 2, 42f + (1 - come) * 7f); scale(LETTERS, LETTERS, Offset.Zero) }) {
                drawPath(letter, if (i < 5) Color.White else Color(0xFFFFC457), alpha = come.coerceIn(0f, 1f) * left)
            }
        }
    }

    /** Eased from 0 at [from] to 1 at [until]. */
    private fun soft(at: Float, from: Float, until: Float) = GLIDE.transform(((at - from) / (until - from)).coerceIn(0f, 1f))

    companion object {
        /** The house and the name stand from here on. */
        const val STANDS = 1240f
        const val THROUGH = 620f
        private const val NAME = 620f

        val NIGHT = Color(0xFF110C20)
        private val DUSK = Color(0xFF2A1C46)

        private const val SIN60 = 0.8660254f
        /** The play button: its middle and how far its corners are from that. */
        private val MIDDLE = Offset(-1.2f, 4.2f)
        private const val R = 13.6f
        /** How far the viewer is from the paper. */
        private const val EYE = 105f

        /** The name is drawn at 20 units to the letter; this makes it as wide as the house and a little more. */
        private const val LETTERS = 0.56f
        private const val WIDTH = 121.44f

        private val GLIDE = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
        private val UNFOLD: Easing = CubicBezierEasing(0.32f, 0.5f, 0.28f, 1.05f)
        private val RISE = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
        private val FALL = CubicBezierEasing(0.5f, 0f, 0.7f, 0.6f)

        /** The outline of the house with its corners rounded, the two at the floor more than the others. */
        private fun house(): Path {
            val corners = listOf(Offset(0f, -25f) to 3.6f, Offset(24.2f, -3.5f) to 3.6f, Offset(24.2f, 23.7f) to 7.4f, Offset(-24.2f, 23.7f) to 7.4f, Offset(-24.2f, -3.5f) to 3.6f)
            return Path().apply {
                corners.forEachIndexed { i, (c, r) ->
                    val a = (corners[(i + 4) % 5].first - c).let { it / it.getDistance() }
                    val b = (corners[(i + 1) % 5].first - c).let { it / it.getDistance() }
                    val angle = kotlin.math.acos((a.x * b.x + a.y * b.y).coerceIn(-1f, 1f))
                    val t = r / tan(angle / 2)
                    val hold = 4f / 3 * tan((PI.toFloat() - angle) / 4) * r
                    val from = c + a * t
                    val to = c + b * t
                    if (i == 0) moveTo(from.x, from.y) else lineTo(from.x, from.y)
                    (from - a * hold).let { p -> (to - b * hold).let { q -> cubicTo(p.x, p.y, q.x, q.y, to.x, to.y) } }
                }
                close()
            }
        }
    }
}
