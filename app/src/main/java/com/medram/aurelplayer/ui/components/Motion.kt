package com.medram.aurelplayer.ui.components

import com.medram.aurelplayer.player.tvFocus
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Posters and stills: small radius, no frame. */
internal val artworkShape = RoundedCornerShape(8.dp)

/** Bottom scrim for text over artwork; fades into the canvas colour. */
internal val photoShade = Brush.verticalGradient(
    0f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color(0xD909090B),
)

internal val calmSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** A tap target that sinks slightly while pressed, instead of a ripple over the artwork. */
@Composable
internal fun Modifier.pressable(onClick: () -> Unit, scaleTo: Float = 0.97f): Modifier {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) scaleTo else 1f, calmSpring, label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
        .tvFocus().clickable(interactionSource = touches, indication = null, role = Role.Button, onClick = onClick)
}
