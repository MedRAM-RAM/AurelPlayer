package com.medram.aurelplayer.ui.components

import com.medram.aurelplayer.ui.theme.LocalAppParts
import androidx.compose.ui.graphics.Shape
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalViewConfiguration
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.ui.LocalCardMenu
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.player.focusFrame
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus

/** Posters and stills: small corners unless others are chosen, no frame. */
internal val artworkShape: Shape @Composable get() = RoundedCornerShape(artworkCorner)

internal val artworkCorner: Dp @Composable get() = LocalAppParts.current.cornerFor(com.medram.aurelplayer.player.LocalLook.current).dp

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
internal fun Modifier.pressable(onClick: () -> Unit, scaleTo: Float = 0.97f, touches: MutableInteractionSource? = null, onHold: (() -> Unit)? = null): Modifier {
    val ring = touches == null
    @Suppress("NAME_SHADOWING") val touches = touches ?: remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) scaleTo else 1f, calmSpring, label = "press")
    val target = graphicsLayer { scaleX = scale; scaleY = scale }
    // combinedClickable cancels on scrolling and supplies the platform long-press haptic.
    if (onHold != null) return target.combinedClickable(touches, indication = null, role = Role.Button,
        onLongClick = onHold, onClick = onClick)
    return target
        .tvFocus(ring = ring, frame = true).clickable(interactionSource = touches, indication = null, role = Role.Button, onClick = onClick)
}

/** The remote's ring, drawn a little outside a card's picture so that the picture and the words under it stay whole. */
@Composable
internal fun Modifier.framed(touches: MutableInteractionSource, corner: Dp = artworkCorner): Modifier {
    if (!television()) return this
    val focused by touches.collectIsFocusedAsState()
    return if (focused) focusFrame(corner) else this
}

@Composable
internal fun Modifier.cardPress(item: Item, click: () -> Unit, touches: MutableInteractionSource): Modifier {
    val menu = LocalCardMenu.current
    return pressable(click, touches = touches, onHold = menu?.let { { it.held = item } })
}

@Composable
internal fun Modifier.holdFrame(touches: MutableInteractionSource): Modifier {
    if (LocalCardMenu.current == null) return this
    val pressed by touches.collectIsPressedAsState()
    val timeout = LocalViewConfiguration.current.longPressTimeoutMillis
    val progress by animateFloatAsState(if (pressed) 1f else 0f,
        if (pressed) tween((timeout.toInt() - android.view.ViewConfiguration.getTapTimeout()).coerceAtLeast(1))
        else calmSpring, label = "hold")
    val corner = artworkCorner
    return drawWithContent {
        drawContent()
        if (progress > 0f) drawRoundRect(Color.White.copy(alpha = progress.coerceIn(0f, 1f)),
            cornerRadius = CornerRadius(corner.toPx()), style = Stroke(5.dp.toPx() * progress))
    }
}
