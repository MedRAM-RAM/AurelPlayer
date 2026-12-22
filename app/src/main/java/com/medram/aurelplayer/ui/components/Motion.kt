package com.medram.aurelplayer.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.player.focusTint
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus

/** Posters and stills: small radius, no frame. */
internal val artworkShape = RoundedCornerShape(8.dp)

/** Bottom scrim for text over artwork; fades into the canvas colour. */
internal val photoShade = Brush.verticalGradient(
    0f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color(0xD909090B),
)

internal val calmSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/**
 * A tap target that sinks slightly while pressed, instead of a ripple over the artwork. With [touches] the remote's ring
 * is left to the part that is [framed] with the same.
 */
@Composable
internal fun Modifier.pressable(onClick: () -> Unit, scaleTo: Float = 0.97f, touches: MutableInteractionSource? = null): Modifier {
    val ring = touches == null
    @Suppress("NAME_SHADOWING") val touches = touches ?: remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) scaleTo else 1f, calmSpring, label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
        .tvFocus(ring = ring).clickable(interactionSource = touches, indication = null, role = Role.Button, onClick = onClick)
}

/** The remote's ring, drawn a little outside a card's picture so that the picture and the words under it stay whole. */
@Composable
internal fun Modifier.framed(touches: MutableInteractionSource, corner: Dp = 8.dp): Modifier {
    if (!television()) return this
    val focused by touches.collectIsFocusedAsState()
    val tint = focusTint()
    return if (!focused) this else drawBehind {
        val out = 4.5.dp.toPx()
        val radius = corner.toPx() + out
        drawRoundRect(tint, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(radius, radius), Stroke(3.dp.toPx()))
    }
}
