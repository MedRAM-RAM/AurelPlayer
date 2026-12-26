package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.screens.TitleToggleState

@Composable
internal fun Line(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center) {
    if (text.isNotEmpty()) Text(
        text, modifier, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = Color.White.copy(alpha = 0.86f),
        textAlign = align, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun HeartToggle(state: TitleToggleState) {
    Box(
        Modifier.size(52.dp).toggleable(state.checked, remember { MutableInteractionSource() }, indication = null, role = Role.Checkbox, onValueChange = state.change),
        contentAlignment = Alignment.Center,
    ) { Icon(if (state.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, stringResource(R.string.favorite), tint = Color.White, modifier = Modifier.size(25.dp)) }
}

@Composable
internal fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(24.dp)) }
}
