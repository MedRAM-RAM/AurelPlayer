package com.medram.aurelplayer.player

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.core.Look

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

/** The colour that marks where the remote is. */
@Composable
fun focusTint(): Color = if (LocalLook.current == Look.CLASSIC) Color(0xFFB9A9FF) else Color.White

/** Attach before the clickable/selectable node. A separate ring keeps selected and focused distinct. */
fun Modifier.tvFocus(initial: Boolean = false, ring: Boolean = true): Modifier = composed {
    if (!television() || LocalSample.current) return@composed this
    val tint = focusTint()
    var focused by remember { mutableStateOf(false) }
    val target = if (initial) {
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
    then(target).focusProperties { canFocus = true }.onFocusChanged { focused = it.isFocused }
        .then(if (ring && focused) Modifier.border(3.dp, tint, RoundedCornerShape(10.dp)) else Modifier)
}
