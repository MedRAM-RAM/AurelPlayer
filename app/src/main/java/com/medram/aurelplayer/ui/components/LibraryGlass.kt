package com.medram.aurelplayer.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.ui.theme.Aurel

// Keep the light behind the scrolling content. Shaders are recreated only when the bounds change.
internal fun Modifier.libraryLight(focus: () -> Float = { 0f }) = drawWithCache {
    val start = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width
    val radius = minOf(size.width * 1.1f, 560.dp.toPx())
    val origin = Offset(start, 0f)
    val violet = Brush.radialGradient(
        listOf(Color(0xC97146CE), Color(0x5A583E9D), Color(0x00583E9D)),
        center = origin, radius = radius,
    )
    val blue = Brush.radialGradient(
        listOf(Color(0xA1147394), Color(0x00147394)),
        center = Offset(size.width - start, 168.dp.toPx()), radius = radius * 0.85f,
    )
    onDrawBehind {
        drawRect(Aurel.bg)
        drawRect(blue)
        // Moving the cached highlight needs no layout pass or shader allocation.
        translate(left = (size.width - 2f * start) * focus()) {
            drawCircle(violet, radius, origin)
        }
    }
}

private val rim = Brush.linearGradient(
    0f to Color(0x73FFFFFF), 0.32f to Color(0x24E4E8FF),
    0.68f to Color(0x13BBC1FF), 1f to Color(0x45B4CCFF),
)
private val frost = Brush.linearGradient(listOf(Color(0x24FFFFFF), Color(0x0EBDCEFF), Color(0x1E9984F5)))
internal val photoShade = Brush.verticalGradient(
    0f to Color(0x33050818), 0.32f to Color.Transparent, 0.77f to Color(0xAA050717), 1f to Color(0xF707081A),
)

internal val artworkShape = RoundedCornerShape(11.dp)

internal fun Modifier.glass(shape: Shape): Modifier =
    clip(shape).background(frost).border(1.dp, rim, shape)

@Composable
internal fun Modifier.glassCard(onClick: () -> Unit, shape: Shape = artworkShape): Modifier {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 680f),
        label = "card press",
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
        .glass(shape)
        .clickable(interactionSource = touches, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
}
