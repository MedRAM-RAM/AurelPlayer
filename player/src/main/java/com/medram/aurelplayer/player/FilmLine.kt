package com.medram.aurelplayer.player

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.core.Trickplay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.conflate

/**
 * Where a moment of the film stands on the strip. Around the moment that plays the strip is opened wide and towards both ends
 * it gets narrower, while that moment itself stands where it would on any timeline. All values run from 0 to 1.
 */
internal object Lens {
    private const val OPEN = 1.8f

    fun place(moment: Float, now: Float): Float = side(moment, now) { it * (OPEN + 1) / (OPEN * it + 1) }

    /** The moment seen at [place]: the other way round. */
    fun moment(place: Float, now: Float): Float = side(place, now) { it / (OPEN + 1 - OPEN * it) }

    private inline fun side(at: Float, now: Float, bend: (Float) -> Float): Float = when {
        at > now && now < 1f -> now + (1f - now) * bend((at - now) / (1f - now))
        at < now && now > 0f -> now - now * bend((now - at) / now)
        else -> now
    }
}

/** The pictures of the whole film, evenly spread, and the one of the moment that is shown. */
@Stable
internal class FilmLine(val film: Trickplay, private val length: Long, private val load: suspend (Long) -> Bitmap?) {
    val pictures = mutableStateListOf<ImageBitmap?>().apply { repeat(CELLS) { add(null) } }
    var now by mutableStateOf<ImageBitmap?>(null)
        private set

    /** The nearest ones first: they are the ones that are looked at. */
    suspend fun fill(from: Float) {
        for (n in (0 until CELLS).sortedBy { abs(it + 0.5f - from * CELLS) }) load(((n + 0.5f) / CELLS * length).toLong())?.let { pictures[n] = it.asImageBitmap() }
    }

    suspend fun show(at: Long) { load(at)?.let { now = it.asImageBitmap() } }

    companion object { const val CELLS = 14 }
}

@Composable
internal fun rememberFilmLine(film: Trickplay?, duration: Long, shown: Long, load: suspend (Long) -> Bitmap?): FilmLine? {
    val picture by rememberUpdatedState(load)
    val at by rememberUpdatedState(shown)
    val line = remember(film, duration) { film?.takeIf { duration > 0 }?.let { FilmLine(it, duration) { ms -> picture(ms) } } } ?: return null
    LaunchedEffect(line) { line.fill(at.toFloat() / duration) }
    LaunchedEffect(line) { snapshotFlow { line.film.index(at) }.conflate().collect { line.show(at) } }
    return line
}

/** The strip: what was seen a little dimmed, what comes dark, the moment itself in full light behind a white line. */
internal fun DrawScope.drawFilm(line: FilmLine, now: Float, segments: List<Pair<ClosedFloatingPointRange<Float>, SegmentType>>, high: Float, head: Color) {
    val top = (size.height - high) / 2
    val gap = 1.dp.toPx()
    val count = FilmLine.CELLS
    for (n in 0 until count) {
        val left = Lens.place(n.toFloat() / count, now) * size.width + if (n == 0) 0f else gap
        val right = Lens.place((n + 1f) / count, now) * size.width - if (n == count - 1) 0f else gap
        if (right <= left) continue
        val from = now * count - (n + 1)
        val until = n - now * count
        val light = when {
            from > 0 -> 1f - 0.24f * minOf(1f, from)
            until > 0 -> 1f - 0.6f * minOf(1f, until * 1.6f)
            else -> 1f
        }
        drawRect(Color(0xFF141416), Offset(left, top), Size(right - left, high))
        val picture = (line.now.takeIf { from <= 0 && until <= 0 } ?: line.pictures[n]) ?: continue
        val scale = max(high / picture.height, (right - left) / picture.width)
        val size = IntSize((picture.width * scale).roundToInt() + 1, (picture.height * scale).roundToInt() + 1)
        clipRect(left, top, right, top + high) {
            drawImage(picture, dstOffset = IntOffset(((left + right - size.width) / 2).roundToInt(), (top + (high - size.height) / 2).roundToInt()), dstSize = size, alpha = light)
        }
    }
    val mark = 3.dp.toPx()
    segments.forEach { (range, _) ->
        val left = Lens.place(range.start, now) * size.width
        drawRect(Color.White.copy(alpha = 0.7f), Offset(left, top + high - mark), Size(Lens.place(range.endInclusive, now) * size.width - left, mark))
    }
    drawRect(head, Offset((now * size.width - mark / 2).coerceIn(0f, size.width - mark), top - 4.dp.toPx()), Size(mark, high + 8.dp.toPx()))
}
