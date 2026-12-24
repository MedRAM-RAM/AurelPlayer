package com.medram.aurelplayer.ui

import com.medram.aurelplayer.player.RemotePlace
import com.medram.aurelplayer.player.LocalRemotePlace
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import com.medram.aurelplayer.player.LocalReturning
import com.medram.aurelplayer.player.television

/** On a television, coming back to a page puts the remote on what was opened there, not at the page's start. */
@Composable
internal fun RemotePage(stack: BackStack, depth: Int, route: Route, content: @Composable () -> Unit) {
    if (!television()) return content()
    val page = remember { FocusRequester() }
    var left by rememberSaveable { mutableStateOf(false) }
    val returning = remember { left }
    val place = remember { RemotePlace(left) }
    val within = remember { booleanArrayOf(false) }
    val input = LocalInputModeManager.current
    val open = stack.entries.size == depth && stack.top == route
    SideEffect {
        if (open) stack.toPage = { place.back?.invoke() == true || page.requestFocus() }
        if (open) stack.onLeave = { left = within[0]; place.left = left }
    }
    LaunchedEffect(open) {
        if (!open || !left) return@LaunchedEffect
        left = false
        input.requestInputMode(InputMode.Keyboard)
        // What was opened may take a moment to be there again.
        repeat(20) {
            withFrameNanos { }
            if (place.back?.invoke() == true) {
                place.left = false
                return@LaunchedEffect
            }
        }
        place.left = false
        page.requestFocus()
    }
    Box(Modifier.fillMaxSize().focusRequester(page).onFocusChanged { within[0] = it.hasFocus }.focusGroup()) {
        CompositionLocalProvider(LocalReturning provides returning, LocalRemotePlace provides place, content = content)
    }
}
