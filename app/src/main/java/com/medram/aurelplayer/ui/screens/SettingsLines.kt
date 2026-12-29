package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.looks.ChoiceRow
import com.medram.aurelplayer.ui.looks.Ink
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.theme.Aurel

/** Lines that belong together, on one ground. */
@Composable
internal fun SetGroup(title: String? = null, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = if (title != null) 22.dp else 14.dp)) {
        if (title != null) Text(title, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Aurel.muted)
        val shape = RoundedCornerShape(18.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(Aurel.card).border(1.dp, Aurel.line, shape).padding(4.dp), content = content)
        if (note != null) Text(note, Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp), style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp), color = Aurel.muted)
    }
}

/** One line: what it is and how it stands. White with dark words under the remote, like every other choice. */
@Composable
internal fun SetRow(
    title: String, value: String? = null, icon: ImageVector? = null, danger: Boolean = false, leads: Boolean = false, initial: Boolean = false, lit: Boolean = false,
    modifier: Modifier = Modifier, lines: Int = 3, onClick: () -> Unit,
) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    val ink = if (focused) Ink else if (danger) MaterialTheme.colorScheme.error else Color.White
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (focused) 1f else if (pressed) 0.14f else if (lit) 0.1f else 0f))
            .tvFocus(initial = initial, ring = false).clickable(touches, indication = null, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) {
            Box(
                Modifier.size(34.dp).background(if (focused) Ink.copy(alpha = 0.08f) else Aurel.line, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp)) }
        }
        Words(title, value, ink, focused, lines, Modifier.weight(1f))
        if (leads) Icon(PlayerIcons.Back, null, tint = if (focused) Ink else Aurel.dim, modifier = Modifier.size(18.dp).graphicsLayer { scaleX = -1f })
    }
}

@Composable
internal fun SetSwitch(title: String, hint: String? = null, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (focused) 1f else if (pressed) 0.14f else 0f))
            .tvFocus(ring = false).toggleable(checked, touches, indication = null, role = Role.Switch, onValueChange = onChange).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = if (focused) Ink else Color.White, modifier = Modifier.size(24.dp))
        // What a switch does is said in full, however large the letters are.
        Words(title, hint, if (focused) Ink else Color.White, focused, 9, Modifier.weight(1f))
        // On the white line of the remote a white switch would not show.
        val colors = if (focused) SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Color.White, uncheckedTrackColor = Color(0xFFD4D4D8), uncheckedThumbColor = Color(0xFF71717A), uncheckedBorderColor = Color(0xFF71717A)) else SwitchDefaults.colors()
        Switch(checked, onCheckedChange = null, colors = colors)
    }
}

/** Something to know, with nothing to do about it here. */
@Composable
internal fun SetFact(title: String, value: String) = Words(title, value, Color.White, false, 3, Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp))

@Composable
private fun Words(title: String, detail: String?, ink: Color, focused: Boolean, lines: Int, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.Center) {
    Text(title, style = MaterialTheme.typography.bodyLarge, color = ink)
    if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp), color = if (focused) Ink.copy(alpha = 0.74f) else Aurel.muted, maxLines = lines, overflow = TextOverflow.Ellipsis)
}

/** The window that a line opens. */
@Stable
internal class SettingsWindow {
    private var content by mutableStateOf<(@Composable () -> Unit)?>(null)

    fun open(window: @Composable () -> Unit) { content = window }

    fun close() { content = null }

    /** Asks for one of [choices], each with its name. */
    fun <T> pick(title: String, choices: List<Pair<T, String>>, current: T, font: (T) -> FontFamily? = { null }, onPick: (T) -> Unit) = open {
        PlateDialog(::close) {
            Plate(title) {
                val at = choices.indexOfFirst { it.first == current }.coerceAtLeast(0)
                choices.forEachIndexed { i, (value, name) -> ChoiceRow(name, value == current, initial = television() && i == at, font = font(value)) { close(); onPick(value) } }
            }
        }
    }

    @Composable fun Show() { content?.invoke() }
}
