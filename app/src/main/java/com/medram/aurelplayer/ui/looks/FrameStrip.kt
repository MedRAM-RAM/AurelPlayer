package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.ui.theme.LocalAppParts
import com.medram.aurelplayer.ui.components.artworkShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * A row of frames that slides under a focus fixed in the middle. Only the frames near the middle exist, and moving
 * changes nothing but their transforms. [at] counts on without end (see [Strip]); [onAt] reports a swipe or a tap.
 */
@Composable
internal fun FrameStrip(
    size: Int, at: Int, onAt: (Int) -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier,
    strip: Strip = remember { Strip() }, frame: DpSize = DpSize(150.dp, 84.dp), focused: Boolean = false,
    label: (Int) -> String = { "" }, content: @Composable (Int) -> Unit,
) {
    if (size <= 0) return
    val scope = rememberCoroutineScope()
    val position = remember { Animatable(at.toFloat()) }
    LaunchedEffect(at) { position.animateTo(at.toFloat(), tween(420, easing = Settle)) }
    val middle by remember { derivedStateOf { position.value.roundToInt() } }
    val side = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val pitch = with(LocalDensity.current) { strip.pitch.dp.toPx() }
    val drag = rememberDraggableState { delta ->
        val next = position.value - side * delta / pitch
        scope.launch { position.snapTo(if (size > Strip.LOOP) next else next.coerceIn(-0.4f, size - 0.6f)) }
    }
    Box(
        modifier.fillMaxWidth().height(frame.height * strip.zoom + 12.dp).draggable(
            drag, Orientation.Horizontal,
            onDragStopped = { velocity ->
                val target = (position.value - side * velocity * 0.12f / pitch).roundToInt().let { if (size > Strip.LOOP) it else it.coerceIn(0, size - 1) }
                if (target == at) scope.launch { position.animateTo(at.toFloat(), tween(300, easing = Settle)) } else onAt(target)
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        val ring by animateFloatAsState(if (focused) 1f else 0f, tween(200), label = "ring")
        for (n in Strip.window(middle, size)) key(n) {
            Box(
                Modifier.zIndex(if (n == middle) 1f else 0f).requiredSize(frame).graphicsLayer {
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    val d = n - position.value
                    translationX = side * strip.x(d).dp.toPx()
                    val z = strip.scale(d)
                    scaleX = z; scaleY = z
                    alpha = strip.alpha(d, size)
                }.clip(artworkShape).focusProperties { canFocus = false }.clickable(
                    remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = label(n.mod(size)),
                ) { if (n == at) onOpen() else onAt(n) },
            ) { content(n.mod(size)) }
        }
        // The ring belongs to the middle, not to a frame: it stays while the frames pass under it.
        Box(
            Modifier.zIndex(2f).size(frame.width * strip.zoom + 10.dp, frame.height * strip.zoom + 10.dp)
                .graphicsLayer { alpha = ring }.border(2.5.dp, Color.White, RoundedCornerShape(com.medram.aurelplayer.ui.components.artworkCorner + 6.dp)),
        )
    }
}
