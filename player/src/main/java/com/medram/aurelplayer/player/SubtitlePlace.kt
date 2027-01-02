package com.medram.aurelplayer.player

import android.content.Context
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.OptIn
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import com.medram.aurelplayer.core.PlayerSettings

/** What the controls leave free for subtitles, in pixels from the top of the screen: from under the button in the middle down to the first row. */
@Stable
internal class FreeBand {
    /** 0 while there is no button in the middle. */
    var logoBottom by mutableFloatStateOf(0f)
    var top by mutableFloatStateOf(0f)
    var speech by mutableStateOf(emptyList<Rect>())
    /** NaN before the controls were laid out for the first time. */
    var bottom by mutableFloatStateOf(Float.NaN)
    var foot by mutableFloatStateOf(Float.POSITIVE_INFINITY)

    val range: ClosedFloatingPointRange<Float>? get() = if (bottom.isNaN()) null else top..minOf(bottom, foot)
}

internal val LocalFreeBand = staticCompositionLocalOf { FreeBand() }

/** The button in the middle: subtitles stay below it. */
@Composable
internal fun Modifier.aboveSubtitles(): Modifier {
    val band = LocalFreeBand.current
    DisposableEffect(band) { onDispose { band.top = 0f } }
    return onGloballyPositioned { band.top = it.boundsInRoot().bottom }
}

/** Clear the chapter above the track, or the entire foot when subtitles sit below a portrait video. */
@Composable
internal fun Modifier.speechBoundary(): Modifier {
    val band = LocalFreeBand.current
    DisposableEffect(band) { onDispose { band.foot = Float.POSITIVE_INFINITY } }
    return onGloballyPositioned { band.foot = it.boundsInRoot().top }
}

/** Use the painted track, centered inside its larger touch target. */
@Composable
internal fun Modifier.trackBoundary(height: Dp): Modifier {
    val band = LocalFreeBand.current
    val pixels = with(LocalDensity.current) { height.toPx() }
    return onGloballyPositioned {
        val bounds = it.boundsInRoot()
        if (!bounds.isEmpty && bounds.center.y > pixels / 2) band.bottom = bounds.center.y - pixels / 2
    }
}

@Composable
internal fun Modifier.logoBoundary(): Modifier {
    val band = LocalFreeBand.current
    DisposableEffect(band) { onDispose { band.logoBottom = 0f } }
    return onGloballyPositioned { band.logoBottom = it.boundsInRoot().bottom }
}

/**
 * Where the lines of a subtitle stand, in pixels.
 *
 * Held upright, the black below the picture is theirs and they stand in the middle of it. Sideways they stand near the lower edge.
 * While the controls are up, they keep between the button in the middle and the first row at the foot.
 */
internal class SubtitlePlace(
    /** The height of their middle, null as long as they stand on their margin at the lower edge. */
    val middle: Float?,
    /** How far they move for the controls, up being below zero. */
    val shift: Float,
    /** How large they are left when two lines have no room there. */
    val scale: Float,
) {
    companion object {
        /** The usual margin at the lower edge in percent of the height. Upright, the viewer's own counts from this one. */
        const val USUAL = 8

        /** The height of a line, in sizes of its letters; all fonts of the app share it. */
        const val LINE = 1.39f

        /**
         * [ratio] is the shape of the picture (0: not known yet), [cut] whether it fills the screen, [line] the height of one line,
         * [percent] the margin the viewer has chosen, [band] what the controls leave free, null while they are away.
         */
        fun of(width: Int, height: Int, ratio: Float, cut: Boolean, line: Float, percent: Int, band: ClosedFloatingPointRange<Float>?, gap: Float): SubtitlePlace {
            val two = line * 2
            val edge = if (height > width && !cut && ratio > 0) (height + width / ratio) / 2 else height.toFloat()
            val black = height - edge
            val middle = if (black < two * 1.6f) null else (edge + black / 2 - height * (percent - USUAL) / 100f).coerceIn(two / 2, height - two / 2)
            if (band == null) return SubtitlePlace(middle, 0f, 1f)
            val high = band.start + gap
            val low = band.endInclusive - gap
            val scale = ((low - high) / two).coerceIn(0.5f, 1f)
            if (middle != null) {
                val half = two * scale / 2
                val to = if (low - high <= half * 2) (low + high) / 2 else middle.coerceIn(high + half, low - half)
                return SubtitlePlace(middle, to - middle, scale)
            }
            val bottom = height * (1 - percent / 100f)
            // Without a button in the middle nothing is in the way of lines that stand higher anyway.
            return SubtitlePlace(null, (if (band.start > 0) low else minOf(low, bottom)) - bottom, scale)
        }

        /** How far the button in the middle makes way for two lines below it, as a share of the height, on a screen held sideways. */
        const val WAY = 0.075f
    }
}

/** The view that draws the subtitles, gliding to where [place] has them. end and under: what a panel takes of the width or, upright, of the height; the lines stand in the rest. */
@OptIn(UnstableApi::class)
@Composable
internal fun SubtitleLayer(s: PlayerSettings, place: SubtitlePlace, end: Dp, band: FreeBand? = null, speech: List<Cue> = emptyList(), under: Dp = 0.dp, onView: (SubtitleView) -> Unit) {
    val calm = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    val shift by animateFloatAsState(place.shift, calm, label = "subtitle shift")
    val scale by animateFloatAsState(place.scale, calm, label = "subtitle size")
    // Follow the same pivot and animation as the text, including while the controls slide in.
    var bounds by remember { mutableStateOf(Rect.Zero) }
    if (band != null) {
        val context = LocalContext.current
        val lines = remember(speech, bounds, s, place.middle) {
            speechLines(context, speech, s, bounds, place.middle)
        }
        val pivot = bounds.top + bounds.height * (place.middle ?: (1 - s.subtitleBottomPercent / 100f))
        SideEffect {
            band.speech = lines.map { line ->
                val center = bounds.center.x
                Rect(center + (line.left - center) * scale, pivot + (line.top - pivot) * scale + shift,
                    center + (line.right - center) * scale, pivot + (line.bottom - pivot) * scale + shift)
            }
        }
    }
    AndroidView(
        factory = { c -> SubtitleView(c).also(onView) },
        update = { v -> applySubtitleStyle(v, s) },
        modifier = Modifier.fillMaxSize().zIndex(1f).padding(end = end, bottom = under).onGloballyPositioned { bounds = it.boundsInRoot() }.graphicsLayer {
            transformOrigin = TransformOrigin(0.5f, place.middle?.div(size.height) ?: (1 - s.subtitleBottomPercent / 100f))
            translationY = shift
            scaleX = scale
            scaleY = scale
        },
    )
}

@OptIn(UnstableApi::class)
internal object Standing {
    fun atTop(cue: Cue): Boolean = cue.verticalType == Cue.TYPE_UNSET && when (cue.lineType) {
        Cue.LINE_TYPE_FRACTION -> cue.line in 0f..0.35f
        Cue.LINE_TYPE_NUMBER -> cue.line in 0f..2f
        else -> false
    }

    fun clearLogo(cue: Cue, edge: Float, line: Float): Cue {
        if (edge <= 0 || !atTop(cue)) return cue
        val height = cue.bitmapHeight.takeIf { it > 0 } ?: line * (1 + (cue.text?.count { it == '\n' } ?: 0))
        val anchor = when (cue.lineAnchor) {
            Cue.ANCHOR_TYPE_END -> height
            Cue.ANCHOR_TYPE_MIDDLE -> height / 2
            else -> 0f
        }
        val top = if (cue.lineType == Cue.LINE_TYPE_NUMBER) cue.line * line else cue.line - anchor
        if (top >= edge) return cue
        return cue.buildUpon().setLine(edge, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START).build()
    }

    /** Files name the usual place at the lower edge in their own ways. Here it has no place of its own, so the viewer's choice counts. */
    fun plain(cue: Cue): Cue {
        val usual = cue.lineType == Cue.LINE_TYPE_NUMBER && cue.line < 0 ||
            cue.lineType == Cue.LINE_TYPE_FRACTION && cue.lineAnchor == Cue.ANCHOR_TYPE_END && cue.line in 0.9f..1f
        return if (usual && cue.verticalType == Cue.TYPE_UNSET) cue.buildUpon().setLine(Cue.DIMEN_UNSET, Cue.TYPE_UNSET).setLineAnchor(Cue.TYPE_UNSET).build() else cue
    }

    fun stands(cue: Cue): Boolean = cue.line == Cue.DIMEN_UNSET && cue.text != null && cue.verticalType == Cue.TYPE_UNSET

    /** What is said at the same time goes one below the other instead of on top of each other, around [middle] (a share of the height) if there is one. */
    fun place(cues: List<Cue>, middle: Float?): List<Cue> {
        val (standing, own) = cues.partition(::stands)
        if (standing.isEmpty()) return cues
        val text = if (standing.size == 1) standing.single().text else android.text.SpannableStringBuilder().also { all ->
            standing.forEach { if (all.isNotEmpty()) all.append('\n'); all.append(it.text) }
        }
        val one = standing.first().buildUpon().setText(checkNotNull(text))
        if (middle != null) one.setLine(middle, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_MIDDLE)
        return own + one.build()
    }
}

/** Measure the dialogue separately from signs with their own position. */
@OptIn(UnstableApi::class)
private fun speechLines(context: Context, cues: List<Cue>, s: PlayerSettings, bounds: Rect, middle: Float?): List<Rect> {
    if (bounds.isEmpty || cues.isEmpty()) return emptyList()
    val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = subtitleLine(context, s) / SubtitlePlace.LINE
        val face = s.subtitleFace.typeface(context)
        typeface = if (s.subtitleBold) Typeface.create(face, Typeface.BOLD) else face
    }
    return cues.flatMap { cue ->
        val text = cue.text ?: return@flatMap emptyList()
        val width = (bounds.width * (cue.size.takeIf { it > 0f } ?: 1f) - paint.textSize / 4).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true).build()
        val center = bounds.left + bounds.width * (cue.position.takeIf { it in 0f..1f } ?: 0.5f)
        val top = if (middle != null) bounds.top + bounds.height * middle - layout.height / 2f
            else bounds.bottom - bounds.height * s.subtitleBottomPercent / 100f - layout.height
        List(layout.lineCount) { i ->
            val half = layout.getLineWidth(i) / 2
            Rect(center - half, top + layout.getLineTop(i), center + half, top + layout.getLineBottom(i))
        }
    }
}

/** The outside edge stays anchored when the title is ellipsized. */
internal fun titleRoom(lines: List<Rect>, edge: Float, top: Float, bottom: Float, left: Boolean, gap: Float): Float? =
    lines.filter { it.top < bottom && it.bottom > top && (if (left) it.right > edge else it.left < edge) }
        .minOfOrNull { ((if (left) it.left - edge else edge - it.right) - gap).coerceAtLeast(0f) }

@Composable
internal fun Modifier.clearSpeech(): Modifier {
    val left = LocalLayoutDirection.current == LayoutDirection.Rtl
    val band = LocalFreeBand.current
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val room = with(LocalDensity.current) {
        titleRoom(band.speech, if (left) bounds.left else bounds.right, bounds.top, bounds.bottom, left, 10.dp.toPx())?.toDp()
    }
    return onGloballyPositioned {
        val origin = it.positionInRoot()
        bounds = Rect(origin.x, origin.y, origin.x + it.size.width, origin.y + it.size.height)
    }.then(if (room == null) Modifier else Modifier.widthIn(max = room))
}
