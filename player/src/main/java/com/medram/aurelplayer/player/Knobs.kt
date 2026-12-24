package com.medram.aurelplayer.player

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.medram.aurelplayer.core.PlayerParts.Knob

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
        Knob.DIAMOND -> drawPath(diamond(at, size * 0.68f), color)
    }
}

/** A square standing on its corner, each one [far] from the middle. */
private fun diamond(at: Offset, far: Float) = Path().apply {
    moveTo(at.x, at.y - far)
    lineTo(at.x + far, at.y)
    lineTo(at.x, at.y + far)
    lineTo(at.x - far, at.y)
    close()
}
