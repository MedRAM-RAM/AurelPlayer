package com.medram.aurelplayer.player

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val overrideMode = mutableStateOf<String?>(null)

fun Context.displayMode(): String = overrideMode.value ?: getSharedPreferences("display", Context.MODE_PRIVATE)
    .getString("mode", "auto") ?: "auto"

fun Context.setDisplayMode(mode: String) {
    getSharedPreferences("display", Context.MODE_PRIVATE).edit().putString("mode", mode).apply()
    overrideMode.value = mode
}

fun Context.isTelevision(): Boolean = when (displayMode()) {
    "tv" -> true
    "phone" -> false
    else -> (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
        (!packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) &&
            resources.configuration.touchscreen == Configuration.TOUCHSCREEN_NOTOUCH &&
            resources.configuration.navigation == Configuration.NAVIGATION_DPAD)
}

@Composable
fun television(): Boolean {
    val ctx = LocalContext.current
    val mode = LocalConfiguration.current.uiMode
    return remember(ctx, mode, overrideMode.value) { ctx.isTelevision() }
}

/** True while a page is opened again that was left before: the remote goes back to where it was, not to the page's start. */
val LocalReturning = staticCompositionLocalOf { false }

/** Where the remote stood on a page when another one was opened over it. While [left], what is marked stays marked. */
class RemotePlace(var left: Boolean) {
    var back: (() -> Boolean)? = null
}

val LocalRemotePlace = staticCompositionLocalOf<RemotePlace?> { null }

/**
 * Marks where the remote is with light: a round one behind a button, one with soft corners behind a line of text. A [frame]
 * lies around pictures and white buttons, which would hide a light behind them. Attach before the clickable/selectable node.
 */
fun Modifier.tvFocus(initial: Boolean = false, ring: Boolean = true, frame: Boolean = false, corner: Dp = 8.dp): Modifier = composed {
    if (!television() || LocalSample.current) return@composed this
    var focused by remember { mutableStateOf(false) }
    val returning = LocalReturning.current
    val elsewhere = remember { returning }
    val target = if (initial && !elsewhere) {
        val focus = remember { FocusRequester() }
        val input = LocalInputModeManager.current
        LaunchedEffect(focus) {
            // Some boxes start in touch mode even though a remote is their only input.
            input.requestInputMode(InputMode.Keyboard)
            androidx.compose.runtime.withFrameNanos { }
            focus.requestFocus()
        }
        Modifier.focusRequester(focus)
    } else Modifier
    val place = LocalRemotePlace.current
    val here = remember { FocusRequester() }
    var marked by rememberSaveable { mutableStateOf(false) }
    if (place != null && place.left && marked) SideEffect { place.back = here::requestFocus }
    then(target).focusRequester(here).focusProperties { canFocus = true }
        .onFocusChanged {
            focused = it.isFocused
            if (place != null && !place.left) {
                marked = it.isFocused
                if (it.isFocused) place.back = here::requestFocus
            }
        }
        .then(if (!ring || !focused) Modifier else if (frame) Modifier.focusFrame(corner) else Modifier.drawBehind { focusLight() })
}

private fun DrawScope.focusLight() {
    // Nearly as wide as high: a button with an icon.
    val round = size.maxDimension < size.minDimension * 1.3f && size.maxDimension < 110.dp.toPx()
    if (round) drawCircle(Color.White.copy(alpha = 0.28f), size.minDimension / 2)
    else drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = CornerRadius(12.dp.toPx()))
}

/** The remote's frame, a little outside a picture so that it stays whole. */
fun Modifier.focusFrame(corner: Dp): Modifier = drawBehind {
    val out = 4.5.dp.toPx()
    drawRoundRect(Color.White, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(corner.toPx() + out), Stroke(3.dp.toPx()))
}

fun seekMultiplier(repeats: Int) = when {
    repeats > 24 -> 4
    repeats > 10 -> 2
    else -> 1
}
