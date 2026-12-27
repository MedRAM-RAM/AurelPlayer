package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.looks.Confirm
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel

/** Asks who is watching. [entering] is the account that is being opened. */
@Composable
internal fun WhoContent(accounts: List<Session>, entering: Session?, note: String?, onPick: (Session) -> Unit, onAdd: () -> Unit, onRemove: (Session) -> Unit) {
    val tv = television()
    val words = timeWords()
    var removing by remember { mutableStateOf(false) }
    var leaves by remember { mutableStateOf<Session?>(null) }
    val severalServers = accounts.distinctBy { it.serverId.lowercase() }.size > 1
    Column(
        Modifier.fillMaxSize().background(Aurel.bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(bottom = com.medram.aurelplayer.ui.LocalFoot.current).padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(if (removing) R.string.who_which else R.string.who_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Aurel.text, textAlign = TextAlign.Center)
        FlowRow(
            Modifier.padding(top = 32.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(if (tv) 32.dp else 20.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            accounts.forEachIndexed { i, it ->
                Face(
                    it.userName, it.serverName.takeIf { severalServers }?.let(words::name), it.picture, if (removing) PlayerIcons.Close else null, initial = tv && i == 0,
                    quiet = entering != null && entering !== it,
                ) { if (entering != null) Unit else if (removing) leaves = it else onPick(it) }
            }
            if (!removing) Face(stringResource(R.string.who_add), null, null, PlayerIcons.Plus, quiet = entering != null) { if (entering == null) onAdd() }
        }
        Text(note.orEmpty(), Modifier.fillMaxWidth().heightIn(min = 24.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.danger, textAlign = TextAlign.Center)
        TextAction(stringResource(if (removing) R.string.cancel else R.string.who_remove), { removing = !removing }, Modifier.padding(top = 8.dp), ready = entering == null)
    }
    leaves?.let { who ->
        PlateDialog({ leaves = null }) {
            Confirm(
                stringResource(R.string.who_remove_title, words.name(who.userName)), stringResource(R.string.who_remove_text), null, stringResource(R.string.who_remove_do), ready = true,
                onCancel = { leaves = null },
            ) { leaves = null; removing = false; onRemove(who) }
        }
    }
}

/** A person: the picture, or the first letter of the name where there is none. */
@Composable
private fun Face(name: String, detail: String?, picture: String?, icon: ImageVector?, initial: Boolean = false, quiet: Boolean = false, onClick: () -> Unit) {
    val tv = television()
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    val size = if (tv) 128.dp else 96.dp
    Column(
        Modifier.width(size + 16.dp).tvFocus(initial = initial, ring = false).clickable(touches, indication = null, role = Role.Button, onClick = onClick)
            .graphicsLayer { alpha = if (quiet) 0.4f else if (pressed) 0.7f else 1f },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(size).border(3.dp, if (focused) Color.White else Color.Transparent, CircleShape).padding(6.dp).clip(CircleShape).background(Aurel.card2), contentAlignment = Alignment.Center) {
            if (picture == null) Icon(icon ?: PlayerIcons.Plus, null, tint = Aurel.text, modifier = Modifier.size(32.dp))
            else {
                Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.headlineLarge, color = Aurel.text)
                AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (icon != null) Box(Modifier.fillMaxSize().background(Color(0xA6000000)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
            }
        }
        Text(
            name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            color = if (focused || !tv) Aurel.text else Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
