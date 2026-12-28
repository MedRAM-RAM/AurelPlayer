package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.util.UUID
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

internal fun canAdvance(resumed: Boolean, visible: Boolean, touching: Boolean, moving: Boolean, scale: Float) =
    resumed && visible && !touching && !moving && scale > 0f

// Observe before the pager consumes anything, including touches on the logo and dots.
internal fun Modifier.heroTouch(touch: (Boolean) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        touch(true)
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
        } finally {
            touch(false)
        }
    }
}

@Composable
internal fun heroClock(pager: PagerState, list: LazyListState, id: UUID, touching: () -> Boolean): State<Float> {
    val window = LocalWindowInfo.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val progress = rememberSaveable(id) { mutableFloatStateOf(0f) }
    val backwards = rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(pager, list, id, lifecycle) {
        val motion = coroutineContext[MotionDurationScale]
        snapshotFlow {
            val scale = motion?.scaleFactor ?: 1f
            canAdvance(window.isWindowFocused && lifecycle.value == Lifecycle.State.RESUMED, list.firstVisibleItemIndex == 0,
                touching(), list.isScrollInProgress, scale) to (scale == 0f)
        }.collectLatest { (running, disabled) ->
            if (disabled) progress.floatValue = 0f
            if (!running) return@collectLatest
            snapshotFlow { pager.isScrollInProgress }.first { !it }
            var previous = withFrameNanos { it }
            while (progress.floatValue < 1f) {
                val now = withFrameNanos { it }
                progress.floatValue = (progress.floatValue + (now - previous) / 7_000_000_000f).coerceAtMost(1f)
                previous = now
            }
            // Reverse at the ends so the transition always crosses just one page.
            val page = pager.settledPage
            if (page == 0 || page == pager.pageCount - 1) backwards.value = page != 0
            pager.animateScrollToPage(page + if (backwards.value) -1 else 1, animationSpec = tween(550))
        }
    }
    return progress
}
