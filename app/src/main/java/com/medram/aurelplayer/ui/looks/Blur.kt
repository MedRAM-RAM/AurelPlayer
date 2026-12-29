package com.medram.aurelplayer.ui.looks

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.television
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.Color
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.ui.theme.LocalAppParts
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val LocalBackdrop = compositionLocalOf<HazeState?> { null }

@Composable
internal fun livingPhone() = LocalLook.current == Look.CLASSIC && LocalAppParts.current.living && !television()

@Composable
internal fun rememberBackdrop(enabled: Boolean = livingPhone()): HazeState? =
    if (enabled && !television() && Build.VERSION.SDK_INT >= 31 && !LocalSample.current && LocalView.current.isHardwareAccelerated)
        rememberHazeState()
    else null

private val frost = HazeBlurStyle {
    blurRadius(22.dp)
    noiseFactor(0.025f)
}

/** Only the rounded surface samples the page. Text and icons are drawn afterwards. */
@Composable
internal fun Modifier.glass(shape: Shape, tint: Color, opacity: Float = 0.76f): Modifier {
    val source = LocalBackdrop.current
    val surface = clip(shape)
    val blurred = if (source == null) surface else surface.hazeBlur(HazeInput.Sources(source), frost)
    return blurred.background(tint.copy(alpha = if (source == null) 0.91f else opacity))
        .border(1.dp, Color.White.copy(alpha = 0.20f), shape)
}

/** Whether the index stands on the blurred picture of its title instead of on one colour. */
@Composable
internal fun blurred(): Boolean = LocalLook.current == Look.INDEX && LocalAppParts.current.run { blur && ground == null }

/**
 * The picture of the title the page stands on, out of focus and dark enough for the words on it. It is blurred while it is
 * a few dozen pixels wide and only then drawn large, which every device can do. Without a picture the colour below shows.
 */
@Composable
internal fun BlurGround(scene: Scene, modifier: Modifier = Modifier, of: String? = scene.picture) {
    val ctx = LocalContext.current
    val picture = rememberSettled(of)
    val amount = LocalAppParts.current.blurAmount
    val key = "$picture#$amount"
    var soft by remember { mutableStateOf(scene.soft?.takeIf { it.first == key }?.second) }
    LaunchedEffect(picture, amount) {
        val url = picture ?: run { soft = null; return@LaunchedEffect }
        scene.soft?.takeIf { it.first == key }?.let { soft = it.second; return@LaunchedEffect }
        val address = sized(url, 320)
        val request = ImageRequest.Builder(ctx).data(address).size(Blur.WIDE * 2).allowHardware(false).build()
        val image = (SingletonImageLoader.get(ctx).execute(request) as? SuccessResult)?.image
        soft = image?.let { withContext(Dispatchers.Default) { Blur.of(it.toBitmap(), amount).asImageBitmap() } }?.also { scene.soft = key to it }
    }
    Crossfade(soft, modifier.fillMaxSize(), tween(450, easing = Settle), label = "blur") { shown ->
        if (shown != null) Image(remember(shown) { BitmapPainter(shown, filterQuality = FilterQuality.High) }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize())
    }
}

/** What stands in for the blurred picture where one colour is needed: the shade under the back arrow, the quiet letters. */
internal val BlurInk = Color(0xFF1C1E21)

/** As large as the window, wherever the page ends: behind a title it meets the picture that goes on below the bar. */
@Composable
internal fun Modifier.windowSized(): Modifier {
    val window = LocalWindowInfo.current.containerSize
    val size = with(LocalDensity.current) { DpSize(window.width.toDp(), window.height.toDp()) }
    return wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(size)
}

internal object Blur {
    const val WIDE = 48

    /** No part of the ground is lighter than this, of 255: white words stand on it, and quiet ones too. */
    const val LIGHT = 74f

    fun of(picture: Bitmap, amount: Int = 50): Bitmap {
        val width = (WIDE * (1.5f - amount / 100f)).roundToInt()
        val high = (width.toFloat() * picture.height / picture.width).roundToInt().coerceIn(1, width * 3)
        val small = Bitmap.createScaledBitmap(picture, width, high, true)
        val points = IntArray(width * high)
        small.getPixels(points, 0, width, 0, 0, width, high)
        val out = soften(points, width, high, (amount * 0.08f).roundToInt())
        return Bitmap.createBitmap(out, width, high, Bitmap.Config.ARGB_8888)
    }

    /** Three passes of the mean of the neighbours, across and down, are nearly a true blur. Then darkened as far as its lightest point needs. */
    fun soften(points: IntArray, wide: Int, high: Int, reach: Int = 4): IntArray {
        val parts = listOf(16, 8, 0).map { shift ->
            var now = FloatArray(points.size) { (points[it] shr shift and 0xFF).toFloat() }
            repeat(3) { now = mean(mean(now, wide, high, reach, 1), wide, high, reach, wide) }
            now
        }
        fun light(n: Int) = 0.299f * parts[0][n] + 0.587f * parts[1][n] + 0.114f * parts[2][n]
        val most = points.indices.maxOfOrNull(::light) ?: 0f
        val by = min(0.7f, LIGHT / max(most, 1f))
        return IntArray(points.size) { n -> parts.fold(0xFF) { sum, part -> (sum shl 8) or (part[n] * by).roundToInt().coerceIn(0, 255) } }
    }

    private fun mean(from: FloatArray, wide: Int, high: Int, reach: Int, step: Int): FloatArray = FloatArray(from.size) { n ->
        val at = if (step == 1) n % wide else n / wide
        val last = (if (step == 1) wide else high) - 1
        var sum = 0f
        for (d in -reach..reach) sum += from[n + ((at + d).coerceIn(0, last) - at) * step]
        sum / (2 * reach + 1)
    }
}
