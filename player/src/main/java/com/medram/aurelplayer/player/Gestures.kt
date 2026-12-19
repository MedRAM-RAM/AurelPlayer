package com.medram.aurelplayer.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

@Composable
internal fun GestureLayer(
    enabled: Boolean,
    locked: Boolean,
    onTap: () -> Unit,
    onDoubleTap: (zone: Int) -> Unit,
    onHorizontal: (fraction: Float, done: Boolean) -> Unit,
    onVertical: (rightSide: Boolean, delta: Float) -> Unit,
    onPinch: (zoomIn: Boolean) -> Unit,
    onLongPress: (down: Boolean) -> Unit,
) {
    val gestures = enabled && !locked
    // Player gestures are physical (left = brightness, right = volume) in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(gestures) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = if (gestures) { o ->
                            val third = size.width / 3f
                            onDoubleTap(if (o.x < third) -1 else if (o.x > 2 * third) 1 else 0)
                        } else null,
                        onLongPress = if (gestures) { _ -> onLongPress(true) } else null,
                        onPress = {
                            if (gestures) {
                                tryAwaitRelease()
                                onLongPress(false)
                            }
                        },
                    )
                }
                .pointerInput(gestures) {
                    if (!gestures) return@pointerInput
                    var axis = 0 // 1 horizontal, 2 vertical
                    var total = 0f
                    var startX = 0f
                    detectDragGestures(
                        onDragStart = { o -> axis = 0; total = 0f; startX = o.x },
                        onDragEnd = { if (axis == 1) onHorizontal(total / size.width, true) },
                        onDragCancel = { if (axis == 1) onHorizontal(0f, true) },
                    ) { change, drag ->
                        if (axis == 0) axis = if (abs(drag.x) > abs(drag.y)) 1 else 2
                        change.consume()
                        if (axis == 1) {
                            total += drag.x
                            onHorizontal(total / size.width, false)
                        } else {
                            onVertical(startX > size.width / 2f, -drag.y / size.height)
                        }
                    }
                }
                .pointerInput(gestures) {
                    if (!gestures) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var zoom = 1f
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2) {
                                val a = event.changes[0]
                                val b = event.changes[1]
                                val now = (a.position - b.position).getDistance()
                                val before = (a.previousPosition - b.previousPosition).getDistance()
                                if (before > 0f) zoom *= now / before
                            }
                        } while (event.changes.any { it.pressed })
                        if (zoom > 1.15f) onPinch(true) else if (zoom < 0.87f) onPinch(false)
                    }
                },
        )
    }
}

