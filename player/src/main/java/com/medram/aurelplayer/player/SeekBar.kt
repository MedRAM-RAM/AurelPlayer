package com.medram.aurelplayer.player

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.core.Segment
import kotlin.math.roundToInt

/**
 * The seek bar: played and buffered parts, chapter ticks, skippable segments, and a preview picture
 * with the time while the finger is down.
 */
@Composable
fun SeekBar(
    position: Long,
    duration: Long,
    buffered: Long,
    chapters: List<Long>,
    segments: List<Segment>,
    abA: Long?,
    abB: Long?,
    preview: suspend (Long) -> Bitmap?,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var width by remember { mutableStateOf(0) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    val accent = MaterialTheme.colorScheme.primary
    val shownMs = drag?.let { (it * duration).toLong() } ?: position

    // Previews are cut at the server's interval, so ask for a new one only when the second changes.
    val key = drag?.let { (it * duration / 1000).toLong() }
    LaunchedEffect(key) {
        if (key == null) picture = null else preview(key * 1000)?.let { picture = it }
    }

    fun frac(x: Float) = if (width > 0) (x / width).coerceIn(0f, 1f) else 0f

    Box(modifier.fillMaxWidth().height(72.dp)) {
        drag?.let { f ->
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset((f * width - if (picture != null) 80.dp.toPx() else 28.dp.toPx()).roundToInt().coerceIn(0, (width - (if (picture != null) 160.dp.toPx() else 56.dp.toPx()).toInt()).coerceAtLeast(0)), 0) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                picture?.let {
                    Image(
                        it.asImageBitmap(), null,
                        Modifier.size(160.dp, (160f * it.height / it.width).dp).clip(RoundedCornerShape(8.dp)),
                    )
                }
                Text(
                    PlaybackRules.formatTime(shownMs), color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xB3000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Canvas(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(40.dp)
                .onSizeChanged { width = it.width }
                .pointerInput(duration) {
                    detectTapGestures { o -> if (duration > 0) onSeek((frac(o.x) * duration).toLong()) }
                }
                .pointerInput(duration) {
                    detectDragGestures(
                        onDragStart = { o -> drag = frac(o.x) },
                        onDragEnd = { drag?.let { onSeek((it * duration).toLong()) }; drag = null },
                        onDragCancel = { drag = null },
                    ) { change, _ -> change.consume(); drag = frac(change.position.x) }
                },
        ) {
            val h = 4.dp.toPx()
            val y = size.height / 2
            val w = size.width
            fun x(ms: Long) = if (duration > 0) (ms.toFloat() / duration).coerceIn(0f, 1f) * w else 0f
            drawRoundTrack(Color(0x55FFFFFF), 0f, w, y, h)
            drawRoundTrack(Color(0x88FFFFFF), 0f, x(position + buffered), y, h)
            segments.forEach { drawRoundTrack(Color(0xCCFFC857), x(it.startMs), x(it.endMs), y, h) }
            if (abA != null) drawRoundTrack(Color(0x66FFFFFF), x(abA), if (abB != null) x(abB) else x(abA) + 2f, y, h * 2)
            drawRoundTrack(accent, 0f, if (drag != null) drag!! * w else x(position), y, h)
            chapters.forEach { if (it > 0) drawRect(Color(0xFF07081A), Offset(x(it) - 1f, y - h / 2), Size(2f, h)) }
            drawCircle(Color.White, if (drag != null) 9.dp.toPx() else 7.dp.toPx(), Offset(if (drag != null) drag!! * w else x(position), y))
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRoundTrack(color: Color, from: Float, to: Float, y: Float, h: Float) {
    if (to <= from) return
    drawRoundRect(color, Offset(from, y - h / 2), Size(to - from, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
}
