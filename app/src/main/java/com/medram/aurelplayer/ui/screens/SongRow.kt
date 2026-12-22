package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.looks.combined
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID

/** The song that is heard now, if any. */
@Composable
internal fun heardSong(): UUID? {
    val tune by LocalContext.current.app.jukebox.now.collectAsState()
    return tune?.song?.id
}

/** A song in a list, with its cover or, inside its album, with its [number]. The one that is [heard] wears a sign. */
@Composable
internal fun SongRow(
    song: Item, detail: String?, heard: Boolean, onClick: () -> Unit, onMenu: () -> Unit, modifier: Modifier = Modifier, focus: Modifier = Modifier, number: Int? = null,
    end: @Composable () -> Unit = { RowButton(LibraryIcons.More, stringResource(R.string.more), onMenu) },
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).then(focus).clip(RoundedCornerShape(10.dp)).tvFocus().combined(onClick, onMenu).heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (number != null) Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
                if (heard) Heard() else Text(number.toString(), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted, textAlign = TextAlign.Center)
            } else Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                Artwork(song.posterUrl, Modifier.matchParentSize(), LibraryIcons.Note)
                if (heard) Box(Modifier.matchParentSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) { Heard() }
            }
            Column(Modifier.weight(1f)) {
                Text(song.name, style = MaterialTheme.typography.bodyLarge, fontWeight = if (heard) FontWeight.SemiBold else FontWeight.Medium, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            song.runtimeMs?.takeIf { it > 0 }?.let { Text(PlaybackRules.formatTime(it), style = MaterialTheme.typography.labelMedium, color = Aurel.muted) }
        }
        end()
    }
}

@Composable
private fun Heard() = Icon(PlayerIcons.Volume, stringResource(R.string.music_heard), tint = Color.White, modifier = Modifier.size(20.dp))
