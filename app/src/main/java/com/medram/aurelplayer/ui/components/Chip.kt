package com.medram.aurelplayer.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.player.LocalReturning
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.theme.Aurel

/**
 * A choice as plain text. For fingers the chosen one is a white chip. Under the remote white means "here", so there the
 * chosen one carries a tick on a grey chip. An icon at its [end] says that it opens more choices.
 */
@Composable
internal fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, role: Role = Role.Checkbox, initial: Boolean = false, end: ImageVector? = null, onClick: () -> Unit) {
    val tv = television()
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val bright = if (tv) focused else on
    val fill by animateColorAsState(Color.White.copy(alpha = if (bright) 1f else if (on) 0.16f else 0f), tween(180), label = "chip")
    val ink by animateColorAsState(if (bright) Color.Black else if (on) Color.White else Aurel.muted, tween(180), label = "chip text")
    Row(
        modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(fill).tvFocus(initial = initial, ring = false)
            .selectable(on, touches, indication = null, role = role, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        if (tv && on) Icon(PlayerIcons.Check, null, tint = ink, modifier = Modifier.size(16.dp))
        // Numeric ranges such as 2020–2029 keep their order in an RTL row.
        Text(text, style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.ContentOrLtr),
            fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
        if (end != null) Icon(end, null, tint = ink, modifier = Modifier.size(14.dp))
    }
}

/** On a television: takes the focus once, as soon as the page is [ready] to be walked through. */
@Composable
internal fun rememberLanding(ready: Boolean): FocusRequester {
    val landing = remember { FocusRequester() }
    val input = LocalInputModeManager.current
    val tv = television()
    val returning = LocalReturning.current
    // A page opened again puts the remote back by itself.
    var landed by remember { mutableStateOf(returning) }
    LaunchedEffect(ready) {
        if (!tv || !ready || landed) return@LaunchedEffect
        landed = true
        input.requestInputMode(InputMode.Keyboard)
        withFrameNanos { }
        runCatching { landing.requestFocus() }
    }
    return landing
}
