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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.medram.aurelplayer.ui.theme.LocalAppParts

internal val LocalBackdrop = compositionLocalOf<HazeState?> { null }

@Composable
internal fun livingPhone() = LocalAppParts.current.living && !television()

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

