package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.theme.Aurel

/** One choice as a small drawing of what it does; its [name] is only spoken. */
internal class Glyph<T>(val value: T, val name: Int, val draw: Sketch.() -> Unit)

/** Draws on a field of 40 by 28, from the start side of the page. */
internal class Sketch(private val on: DrawScope, private val ink: Color) {
    private val unit = on.size.width / 40f
    private val rtl = on.layoutDirection == LayoutDirection.Rtl

    fun box(x: Float, y: Float, w: Float, h: Float, round: Float = 1.5f, alpha: Float = 1f, line: Boolean = false) = on.drawRoundRect(
        ink.copy(alpha = alpha), Offset((if (rtl) 40f - x - w else x) * unit, y * unit), Size(w * unit, h * unit), CornerRadius(round * unit),
        if (line) Stroke(1.6f * unit) else androidx.compose.ui.graphics.drawscope.Fill,
    )
}

/** The choices of one kind side by side, each as wide as the others. [first]: a remote starts at the one in use. */
@Composable
internal fun <T> GlyphRow(title: Int, now: T, choices: List<Glyph<T>>, first: Boolean = false, onPick: (T) -> Unit) {
    val start = remember { now }
    val group = stringResource(title)
    Row(
        Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = group }.padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        choices.forEach { glyph ->
            val chosen = glyph.value == now
            val name = stringResource(glyph.name)
            val shape = RoundedCornerShape(12.dp)
            val ink = if (chosen) Color.Black else Color.White.copy(alpha = 0.86f)
            Box(
                Modifier.weight(1f).height(58.dp).tvFocus(initial = first && glyph.value == start, frame = true, corner = 12.dp).clip(shape)
                    .background(if (chosen) Color.White else Aurel.line)
                    .selectable(chosen, remember { MutableInteractionSource() }, LocalIndication.current, role = Role.RadioButton) { onPick(glyph.value) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(54.dp, 37.8.dp).drawBehind { glyph.draw(Sketch(this, ink)) }) }
        }
    }
}

internal val classicSketch: Sketch.() -> Unit = {
    box(0f, 0f, 40f, 15f)
    for (n in 0..2) box(n * 14f, 18f, 12f, 10f, alpha = 0.6f)
}
internal val wallSketch: Sketch.() -> Unit = {
    box(0f, 0f, 26f, 18f, 0f)
    box(27f, 0f, 13f, 8.5f, 0f, 0.6f)
    box(27f, 9.5f, 13f, 8.5f, 0f, 0.6f)
    for (n in 0..2) box(n * 13.5f, 19f, 13f, 9f, 0f, 0.6f)
}
internal val indexSketch: Sketch.() -> Unit = {
    box(0f, 0f, 40f, 9f, alpha = 0.6f)
    box(0f, 12.5f, 30f, 5f, 2.5f)
    box(0f, 20f, 21f, 3f, 1.5f, 0.6f)
    box(0f, 25f, 25f, 3f, 1.5f, 0.6f)
}
internal val postersSketch: Sketch.() -> Unit = { for (n in 0..2) box(3f + n * 12f, 5.5f, 10f, 17f) }
internal val stillsSketch: Sketch.() -> Unit = { for (n in 0..3) box(3f + n % 2 * 18f, 2.5f + n / 2 * 12f, 16f, 10f) }
internal val listSketch: Sketch.() -> Unit = {
    for (n in 0..2) {
        box(3f, 1.5f + n * 9f, 7f, 7f)
        box(13f, 3.5f + n * 9f, 24f - n * 4f, 3f, 1.5f, 0.6f)
    }
}
internal val smallSketch: Sketch.() -> Unit = { box(16.5f, 9f, 7f, 10f) }
internal val mediumSketch: Sketch.() -> Unit = { box(14.5f, 6f, 11f, 16f) }
internal val largeSketch: Sketch.() -> Unit = { box(12f, 2f, 16f, 24f) }

private fun Sketch.phone() = box(12f, 0.8f, 16f, 26.4f, 3f, 0.6f, line = true)
private fun Sketch.television() = box(1f, 0.8f, 38f, 26.4f, 3f, 0.6f, line = true)
internal val wordsSketch: Sketch.() -> Unit = { phone(); box(14f, 21.5f, 6.5f, 2.6f, 1.3f); for (n in 0..1) box(22f + n * 2.8f, 21.8f, 2f, 2f, 1f, 0.6f) }
internal val lightSketch: Sketch.() -> Unit = { phone(); box(12.8f, 19.5f, 14.4f, 0.9f, 0f, 0.6f); box(14.5f, 18.8f, 5f, 2.2f, 0f); for (n in 0..2) box(15.5f + n * 3.8f, 22.7f, 1.8f, 1.8f, 0.9f, 0.6f) }
internal val nowSketch: Sketch.() -> Unit = { phone(); for (n in 0..1) box(14f + n * 2.8f, 21.4f, 2f, 2f, 1f, 0.6f); box(20f, 19.5f, 6.6f, 5.6f, 0.6f) }
internal val tvWordsSketch: Sketch.() -> Unit = { television(); box(6f, 20f, 9f, 4.5f, 0.8f); for (n in 0..2) box(17f + n * 6f, 21.2f, 4f, 2f, 1f, 0.6f) }
internal val tvPicturesSketch: Sketch.() -> Unit = { television(); box(3f, 15.5f, 13f, 10f, 0.4f); for (n in 0..2) box(17f + n * 6.7f, 18.5f, 6f, 7f, 0.4f, 0.6f) }
internal val logosSketch: Sketch.() -> Unit = {
    box(0f, 0f, 40f, 11f, alpha = 0.6f)
    box(2f, 13f, 22f, 6f, 2f)
    box(2f, 21f, 12f, 2.6f, 1.3f, 0.6f)
    box(2f, 25.4f, 15f, 2.6f, 1.3f, 0.6f)
}
internal val slicesSketch: Sketch.() -> Unit = { box(0f, 0f, 40f, 4.5f, 0f, 0.6f); box(0f, 5.5f, 40f, 12f, 0f); for (n in 0..1) box(0f, 18.5f + n * 5.5f, 40f, 4.5f, 0f, 0.6f) }
internal val reelsSketch: Sketch.() -> Unit = {
    box(24f, 0f, 16f, 4f, 0f, 0.6f); box(24f, 5f, 16f, 18f, 0f); box(24f, 24f, 16f, 4f, 0f, 0.6f)
    box(2f, 11f, 18f, 5f, 2f); for (y in listOf(4f, 19.5f, 25f)) box(2f, y, 13f, 2.8f, 1.4f, 0.6f)
}
internal val tvTopSketch: Sketch.() -> Unit = { television(); box(4f, 4f, 32f, 4f, 2f) }
internal val tvSideSketch: Sketch.() -> Unit = { television(); box(4f, 5f, 5f, 18f, 2.5f) }
internal val tvFloatSketch: Sketch.() -> Unit = { television(); box(12f, 19.5f, 16f, 4.5f, 2.2f) }
