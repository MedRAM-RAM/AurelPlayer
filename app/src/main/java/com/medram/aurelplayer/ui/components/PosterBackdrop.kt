package com.medram.aurelplayer.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.BitmapImage
import coil3.compose.AsyncImage
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Only the focused artwork publishes its decoded image. No second request or full-size blur. */
internal class PosterLight {
    var source by mutableStateOf<Bitmap?>(null)
}

@Composable
internal fun Artwork(url: String?, modifier: Modifier, light: PosterLight? = null) {
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    if (light != null) {
        LaunchedEffect(light, bitmap, failed) {
            if (bitmap != null || failed || url == null) light.source = bitmap
        }
    }
    if (url == null || failed) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Icon(AurelIcons.Library, null, tint = Aurel.muted, modifier = Modifier.size(32.dp))
        }
    } else {
        AsyncImage(
            url, null, modifier = modifier, contentScale = ContentScale.Crop,
            onSuccess = { bitmap = (it.result.image as? BitmapImage)?.bitmap },
            onError = { failed = true },
        )
    }
}

private val colorBloom = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.65f) })
private val shade = Brush.verticalGradient(
    0f to Color(0x8906091A), 0.5f to Color(0x9706091A), 1f to Color(0xC206091A),
)

@Composable
internal fun PosterBackdrop(light: PosterLight, modifier: Modifier = Modifier) {
    val source = light.source
    var blurred by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(source) {
        blurred = if (source == null) null else withContext(Dispatchers.Default) {
            blurPoster(source).asImageBitmap()
        }
    }
    Crossfade(blurred, modifier, animationSpec = tween(480), label = "poster colours") { image ->
        if (image != null) {
            Box(Modifier.fillMaxSize()) {
                Image(
                    image, null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds,
                    colorFilter = colorBloom, alpha = 0.9f,
                )
                Box(Modifier.matchParentSize().background(shade))
            }
        }
    }
}

/** Repeated bilinear downsampling and upsampling blends artwork into soft fields even on API 24. */
internal fun blurPoster(source: Bitmap): Bitmap {
    var sample = Bitmap.createScaledBitmap(source, 48, 64, true)
    if (Build.VERSION.SDK_INT >= 26 && sample.config == Bitmap.Config.HARDWARE) {
        // Keep the remaining tiny passes in software, avoiding repeated GPU readbacks.
        sample = sample.copy(Bitmap.Config.ARGB_8888, false)
    }
    for (scale in intArrayOf(8, 4, 2, 1, 2, 4, 8)) {
        sample = Bitmap.createScaledBitmap(sample, 3 * scale, 4 * scale, true)
    }
    return sample
}
