package com.medram.aurelplayer.player

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.medram.aurelplayer.core.PlayerParts.Knob
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Draws the head of the timeline around [at]. All shapes look about as large as a dot [size] wide. */
internal fun DrawScope.drawKnob(knob: Knob, color: Color, at: Offset, size: Float) {
    fun box(width: Float, height: Float, corner: Float) = drawRoundRect(color, Offset(at.x - width / 2, at.y - height / 2), Size(width, height), CornerRadius(corner))
    when (knob) {
        // Without a head there is a dot under the finger.
        Knob.DOT, Knob.NONE -> drawCircle(color, size / 2, at)
        Knob.RING -> {
            // Filled, or the bar would run through it.
            drawCircle(Color(0xFF111113), size * 0.55f, at)
            drawCircle(color, size * 0.48f, at, style = Stroke(size * 0.2f))
        }
        Knob.PILL -> box(size * 1.7f, size, size / 2)
        Knob.LINE -> box(size / 3, size * 1.7f, size / 6)
        Knob.SQUARE -> box(size * 0.92f, size * 0.92f, size * 0.12f)
        Knob.DIAMOND -> drawPath(around(at, List(4) { size * 0.68f }), color)
        Knob.STAR -> drawPath(around(at, List(10) { size * if (it % 2 == 0) 0.8f else 0.38f }), color)
        Knob.HEART -> drawPath(heart(at, size * 1.25f), color)
    }
}

/** A shape with its corners at these distances from the middle, clockwise from the top. */
private fun around(at: Offset, corners: List<Float>) = Path().apply {
    corners.forEachIndexed { i, far ->
        val turn = 2 * PI * i / corners.size - PI / 2
        val x = at.x + far * cos(turn).toFloat()
        val y = at.y + far * sin(turn).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun heart(at: Offset, size: Float) = Path().apply {
    fun x(part: Float) = at.x + part * size
    fun y(part: Float) = at.y + part * size
    moveTo(x(0f), y(0.46f))
    cubicTo(x(-0.75f), y(-0.05f), x(-0.42f), y(-0.62f), x(0f), y(-0.24f))
    cubicTo(x(0.42f), y(-0.62f), x(0.75f), y(-0.05f), x(0f), y(0.46f))
    close()
}
