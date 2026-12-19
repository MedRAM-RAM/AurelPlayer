package com.medram.aurelplayer.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun NextCard(title: String, seconds: Int, onPlay: () -> Unit, onCancel: () -> Unit, modifier: Modifier) {
    Column(
        modifier.width(280.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp),
    ) {
        Text(stringResource(R.string.player_next_in, seconds), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlay) { Text(stringResource(R.string.player_play_now)) }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.player_cancel)) }
        }
    }
}

@Composable
internal fun StatsPanel(state: PlayerUiState, modifier: Modifier) {
    val s = state.stats
    val method = when (s.method) {
        com.medram.aurelplayer.core.PlayMethod.DIRECT_PLAY -> stringResource(R.string.player_method_direct)
        com.medram.aurelplayer.core.PlayMethod.DIRECT_STREAM -> stringResource(R.string.player_method_remux)
        com.medram.aurelplayer.core.PlayMethod.TRANSCODE -> stringResource(R.string.player_method_transcode)
        null -> "—"
    }
    val lines = listOf(
        stringResource(R.string.stats_method) to method,
        stringResource(R.string.stats_video) to listOfNotNull(s.videoCodec, s.range).joinToString(" · ").ifEmpty { "—" },
        stringResource(R.string.stats_resolution) to listOfNotNull(s.resolution, s.frameRate?.let { "%.3g fps".format(java.util.Locale.ROOT, it) }).joinToString(" · ").ifEmpty { "—" },
        stringResource(R.string.stats_bitrate) to (s.bitrateKbps?.let { "$it kbps" } ?: "—"),
        stringResource(R.string.stats_audio) to listOfNotNull(s.audioCodec, s.audioChannels?.let { "${it}ch" }).joinToString(" · ").ifEmpty { "—" },
        stringResource(R.string.stats_container) to (s.container ?: "—"),
        stringResource(R.string.stats_dropped) to s.droppedFrames.toString(),
        stringResource(R.string.stats_buffer) to "${s.bufferedSec}s",
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xB3000000)).padding(12.dp)) {
            lines.forEach { (k, v) ->
                Row { Text("$k  ", color = Color(0xFF9CA1CF), fontSize = 12.sp); Text(v, color = Color.White, fontSize = 12.sp) }
            }
        }
    }
}
