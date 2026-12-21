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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

fun Context.isTelevision(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

@Composable
fun television(): Boolean {
    val ctx = LocalContext.current
    val mode = LocalConfiguration.current.uiMode
    return remember(ctx, mode) { ctx.isTelevision() }
}

/** Attach before the clickable/selectable node. A separate ring keeps selected and focused distinct. */
fun Modifier.tvFocus(initial: Boolean = false, ring: Boolean = true): Modifier = composed {
    if (!television()) return@composed this
    var focused by remember { mutableStateOf(false) }
    val target = if (initial) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(focus) { focus.requestFocus() }
        Modifier.focusRequester(focus)
    } else Modifier
    then(target).onFocusChanged { focused = it.isFocused }
        .then(if (ring && focused) Modifier.border(3.dp, Color(0xFFB9A9FF), RoundedCornerShape(10.dp)) else Modifier)
}
