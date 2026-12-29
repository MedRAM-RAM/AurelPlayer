package com.medram.aurelplayer.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import java.util.UUID

/** One clock for the whole page, including rows which are composed while it opens. */
internal enum class TitleStage(private val start: Float) {
    Artwork(0f), Logo(0.15f), Actions(0.30f), Details(0.45f);

    fun opacity(time: Float) = FastOutSlowInEasing.transform(((time - start) / 0.55f).coerceIn(0f, 1f))
}

@Composable
internal fun rememberTitleEntrance(id: UUID): State<Float> {
    val shown = rememberSaveable(id) { mutableStateOf(false) }
    val clock = remember(id) { Animatable(if (shown.value) 1f else 0f) }
    LaunchedEffect(clock) {
        if (!shown.value) {
            clock.animateTo(1f, tween(440, easing = LinearEasing))
            shown.value = true
        }
    }
    return clock.asState()
}

internal fun Modifier.reveal(clock: State<Float>?, stage: TitleStage): Modifier {
    if (clock == null) return this
    return graphicsLayer {
        alpha = stage.opacity(clock.value)
        if (stage != TitleStage.Artwork) translationY = (1f - alpha) * 8.dp.toPx()
    }
}

/** Fade the rows together without adding a layer or an animation to each lazy item. */
@Composable
internal fun Modifier.revealSections(list: LazyListState, clock: State<Float>?, ground: Color): Modifier {
    if (clock == null) return this
    return drawWithContent {
        drawContent()
        val opacity = TitleStage.Details.opacity(clock.value)
        if (opacity < 1f) {
            val header = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "title" }
            val edge = header?.let { it.offset + it.size } ?: 0
            if (edge < size.height) drawRect(ground, topLeft = Offset(0f, edge.toFloat()), alpha = 1f - opacity)
        }
    }
}
