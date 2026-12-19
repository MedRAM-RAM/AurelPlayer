package com.medram.aurelplayer.player

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** What the controls show, sampled by the screen a few times a second. */
internal data class Playhead(
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val bufferedMs: Long,
    val speed: Float,
)

internal class ControlCallbacks(
    val onBack: () -> Unit,
    val onPlayPause: () -> Unit,
    val onSeekBack: () -> Unit,
    val onSeekForward: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onPreviousChapter: () -> Unit,
    val onNext: () -> Unit,
    val onAction: (PlayerAction) -> Unit,
)

@Composable
internal fun Controls(
    state: PlayerUiState,
    head: Playhead,
    actions: List<PlayerAction>,
    preview: suspend (Long) -> Bitmap?,
    cb: ControlCallbacks,
) {
    val chapters = state.stream?.item?.chapters.orEmpty().map { it.startMs }
    Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
        TopBar(state, cb.onBack, Modifier.align(Alignment.TopCenter))

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                CtlButton(AurelIcons.SkipPrevious, stringResource(R.string.player_prev_chapter), cb.onPreviousChapter, enabled = chapters.size > 1)
                CtlButton(AurelIcons.Rewind, stringResource(R.string.player_seek_back), cb.onSeekBack, big = true)
                IconButton(
                    onClick = cb.onPlayPause,
                    modifier = Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        if (head.playing) AurelIcons.Pause else AurelIcons.Play,
                        stringResource(if (head.playing) R.string.player_pause else R.string.player_play),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(40.dp),
                    )
                }
                CtlButton(AurelIcons.Forward, stringResource(R.string.player_seek_forward), cb.onSeekForward, big = true)
                CtlButton(
                    AurelIcons.SkipNext,
                    stringResource(if (state.nextEpisode != null) R.string.player_next else R.string.player_next_chapter),
                    cb.onNext,
                    enabled = state.nextEpisode != null || chapters.size > 1,
                )
            }

            Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(PlaybackRules.formatTime(head.positionMs), color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
                    SeekBar(
                        position = head.positionMs,
                        duration = head.durationMs,
                        buffered = head.bufferedMs,
                        chapters = chapters,
                        segments = state.stream?.segments.orEmpty(),
                        abA = state.ab.a,
                        abB = state.ab.b,
                        preview = preview,
                        onSeek = cb.onSeek,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 4.dp)) {
                        Text(PlaybackRules.formatTime(head.durationMs), color = Color.White, fontSize = 13.sp)
                        EndsAt(head)
                    }
                }
                ButtonRow(state, head, actions, cb.onAction)
            }
        }
    }
}

@Composable
private fun EndsAt(head: Playhead) {
    if (head.durationMs <= 0) return
    val left = ((head.durationMs - head.positionMs) / head.speed.coerceAtLeast(0.1f)).toLong()
    val ends = remember(left / 60_000) { java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(System.currentTimeMillis() + left)) }
    Text(stringResource(R.string.player_ends_at, ends), color = Color(0xB3FFFFFF), fontSize = 11.sp)
}

@Composable
private fun TopBar(state: PlayerUiState, onBack: () -> Unit, modifier: Modifier) {
    val clock by produceState("") {
        while (true) {
            value = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date())
            delay(15_000)
        }
    }
    Row(
        modifier.fillMaxWidth().safeDrawingPadding().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CtlButton(AurelIcons.Back, stringResource(R.string.player_back), onBack)
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(state.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            state.subtitle?.let { Text(it, color = Color(0xCCFFFFFF), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Badges(state)
        Spacer(Modifier.width(12.dp))
        Text(clock, color = Color.White, fontSize = 13.sp)
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
private fun Badges(state: PlayerUiState) {
    val s = state.stats
    val height = s.resolution?.substringAfter('×')?.toIntOrNull() ?: 0
    val width = s.resolution?.substringBefore('×')?.toIntOrNull() ?: 0
    val res = when {
        width >= 3200 || height >= 2000 -> "4K"
        width >= 1900 || height >= 1000 -> "1080p"
        width >= 1200 || height >= 700 -> "720p"
        height > 0 -> "${height}p"
        else -> null
    }
    val method = when (s.method) {
        com.medram.aurelplayer.core.PlayMethod.DIRECT_PLAY -> stringResource(R.string.player_method_direct)
        com.medram.aurelplayer.core.PlayMethod.DIRECT_STREAM -> stringResource(R.string.player_method_remux)
        com.medram.aurelplayer.core.PlayMethod.TRANSCODE -> stringResource(R.string.player_method_transcode)
        null -> null
    }
    val engine = when (state.engineKind) {
        EngineKind.EXO -> "Exo"
        EngineKind.MPV -> "mpv"
        null -> null
    }
    val hdr = s.range?.takeIf { it.isNotBlank() && !it.equals("SDR", true) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOfNotNull(res, hdr, method, engine).forEach { Badge(it) }
        }
    }
}

@Composable
private fun Badge(text: String) {
    Text(
        text, color = Color.White, fontSize = 11.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x33FFFFFF)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun ButtonRow(state: PlayerUiState, head: Playhead, actions: List<PlayerAction>, onAction: (PlayerAction) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { a ->
            val active = when (a) {
                PlayerAction.REPEAT -> state.repeat == Repeat.ONE
                PlayerAction.SLEEP -> state.sleepSec != null || state.sleepAtEnd
                PlayerAction.AB -> state.ab.a != null
                PlayerAction.SUB_DELAY -> state.subtitleDelayMs != 0L
                PlayerAction.AUDIO_DELAY -> state.audioDelayMs != 0L
                PlayerAction.BOOST -> state.boost != 100
                PlayerAction.EQUALIZER -> state.eq != null
                PlayerAction.CROP -> state.crop != null
                PlayerAction.SHADERS -> state.shader != Shader.NONE
                PlayerAction.PICTURE -> state.adjust != VideoAdjust()
                PlayerAction.ASPECT -> state.aspect != null
                else -> false
            }
            val icon = if (a == PlayerAction.REPEAT && state.repeat == Repeat.ONE) AurelIcons.RepeatOne else a.icon
            val detail = when (a) {
                PlayerAction.SPEED -> "${head.speed.toString().removeSuffix(".0")}×"
                PlayerAction.SLEEP -> state.sleepSec?.let { PlaybackRules.formatTime(it * 1000L) }
                PlayerAction.AB -> when {
                    state.ab.b != null -> "A–B"
                    state.ab.a != null -> "A"
                    else -> null
                }
                else -> null
            }
            ActionChip(icon, stringResource(a.label), detail, active) { onAction(a) }
        }
    }
}

@Composable
private fun ActionChip(icon: ImageVector, label: String, detail: String?, active: Boolean, onClick: () -> Unit) {
    val bg = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color(0x33FFFFFF)
    Row(
        Modifier.defaultMinSize(minHeight = 40.dp).clip(RoundedCornerShape(20.dp)).background(bg).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(detail?.let { "$label · $it" } ?: label, color = Color.White, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
internal fun CtlButton(icon: ImageVector, label: String, onClick: () -> Unit, big: Boolean = false, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(if (big) 56.dp else 48.dp)) {
        Icon(icon, label, tint = Color.White.copy(alpha = if (enabled) 1f else 0.3f), modifier = Modifier.size(if (big) 34.dp else 24.dp))
    }
}
