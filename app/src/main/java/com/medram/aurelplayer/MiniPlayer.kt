package com.medram.aurelplayer

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.R as PlayerR
import androidx.compose.ui.res.stringResource
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.delay

private class MiniState(val title: String, val playing: Boolean, val progress: Float)

/**
 * The strip shown above the tab bar while a title plays and the player screen is behind the app: sound goes on,
 * tapping brings the player back, the cross stops it.
 */
@Composable
fun MiniPlayer() {
    val ctx = LocalContext.current
    var st by remember { mutableStateOf<MiniState?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            val live = PlayerActivity.live?.get()
            val p = live?.takeIf { it.minimized && !it.isFinishing }?.miniPlayer
            st = if (p == null) null else {
                val d = p.duration
                MiniState(p.mediaMetadata.title?.toString().orEmpty(), p.isPlaying, if (d > 0) (p.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f)
            }
            delay(500)
        }
    }
    val s = st ?: return
    Column(Modifier.fillMaxWidth().background(Aurel.card2).padding(if (television()) 16.dp else 0.dp).tvFocus().clickable { ctx.startActivity(Intent(ctx, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(s.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = Aurel.text)
            IconButton(modifier = Modifier.tvFocus(), onClick = { PlayerActivity.live?.get()?.miniPlayer?.let { if (it.isPlaying) it.pause() else it.play() } }) {
                Icon(if (s.playing) AurelIcons.Pause else AurelIcons.Play, stringResource(if (s.playing) PlayerR.string.player_pause else PlayerR.string.player_play), Modifier.size(26.dp), tint = Aurel.text)
            }
            IconButton(modifier = Modifier.tvFocus(), onClick = { PlayerActivity.live?.get()?.finish() }) {
                Icon(AurelIcons.Close, stringResource(PlayerR.string.tools_stopped), Modifier.size(22.dp), tint = Aurel.muted)
            }
        }
        LinearProgressIndicator(progress = { s.progress }, Modifier.fillMaxWidth(), color = Aurel.accent, trackColor = Aurel.line)
    }
}
