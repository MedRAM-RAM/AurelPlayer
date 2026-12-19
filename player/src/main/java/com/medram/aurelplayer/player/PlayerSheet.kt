package com.medram.aurelplayer.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private val subtitleColors = listOf(0xFFFFFFFF, 0xFFFFEB3B, 0xFF9D88FF, 0xFF34D399, 0xFF5DD8FF)

@kotlin.OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PlayerSheet(
    sheet: String,
    vm: PlayerViewModel,
    resize: ResizeMode,
    showStats: Boolean,
    externalUrl: String?,
    onResize: (ResizeMode) -> Unit,
    onStats: (Boolean) -> Unit,
    onAddSubtitle: () -> Unit,
    onExternal: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val engine = vm.engine ?: return
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            if (sheet == "TRACKS") {
                var tick by remember { mutableStateOf(0) }
                val tracks = remember(tick) { engine.tracks() }
                Section(stringResource(R.string.player_audio))
                TrackList(tracks, TrackType.AUDIO, allowOff = false) { id ->
                    engine.selectTrack(TrackType.AUDIO, id); tick++
                }
                Section(stringResource(R.string.player_subtitles))
                TrackList(tracks, TrackType.SUBTITLE, allowOff = true) { id ->
                    engine.selectTrack(TrackType.SUBTITLE, id); tick++
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onAddSubtitle).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AurelIcons.Add, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.player_add_subtitle_file), color = MaterialTheme.colorScheme.primary)
                }
            } else {
                Section(stringResource(R.string.player_speed))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    var speed by remember { mutableStateOf(engine.snapshot().speed) }
                    speeds.forEach { v ->
                        FilterChip(selected = speed == v, onClick = { engine.setSpeed(v); speed = v }, label = { Text("${v}×") })
                    }
                }
                Section(stringResource(R.string.player_display))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = resize == ResizeMode.FIT, onClick = { onResize(ResizeMode.FIT) }, label = { Text(stringResource(R.string.player_fit)) })
                    FilterChip(selected = resize == ResizeMode.FILL, onClick = { onResize(ResizeMode.FILL) }, label = { Text(stringResource(R.string.player_fill)) })
                    FilterChip(selected = resize == ResizeMode.STRETCH, onClick = { onResize(ResizeMode.STRETCH) }, label = { Text(stringResource(R.string.player_stretch)) })
                }
                SwitchRow(stringResource(R.string.player_stats), showStats, onStats)
                Section(stringResource(R.string.player_subtitle_style))
                Text(stringResource(R.string.player_subtitle_size), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(value = s.subtitleSize, onValueChange = { v -> vm.savePlayer { it.copy(subtitleSize = v) } }, valueRange = 0.6f..2f)
                Text(stringResource(R.string.player_subtitle_position), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(value = s.subtitleBottomPercent.toFloat(), onValueChange = { v -> vm.savePlayer { it.copy(subtitleBottomPercent = v.toInt()) } }, valueRange = 0f..40f)
                Text(stringResource(R.string.player_subtitle_color), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    subtitleColors.forEach { c ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(Color(c)).clickable { vm.savePlayer { it.copy(subtitleColor = c) } },
                            contentAlignment = Alignment.Center,
                        ) { if (s.subtitleColor == c) Icon(AurelIcons.Check, null, tint = Color.Black) }
                    }
                }
                SwitchRow(stringResource(R.string.player_subtitle_background), s.subtitleBackground) { v -> vm.savePlayer { it.copy(subtitleBackground = v) } }
                if (externalUrl != null) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onExternal(externalUrl) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AurelIcons.External, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.player_external), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TrackList(tracks: List<TrackInfo>, type: TrackType, allowOff: Boolean, onSelect: (String?) -> Unit) {
    val list = tracks.filter { it.type == type }
    if (allowOff) TrackRow(stringResource(R.string.player_off), emptyList(), selected = list.none { it.selected }) { onSelect(null) }
    if (list.isEmpty() && !allowOff) Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
    list.forEach { t ->
        val title = listOfNotNull(t.title, t.channels?.let { "${it}ch" }, t.codec).joinToString(" · ")
        val tags = buildList {
            if (t.forced) add(R.string.tag_forced)
            if (t.sdh) add(R.string.tag_sdh)
            if (t.signs) add(R.string.tag_signs)
            if (t.default) add(R.string.tag_default)
        }
        TrackRow(title, tags, selected = t.selected) { onSelect(t.id) }
    }
}

@Composable
private fun TrackRow(title: String, tags: List<Int>, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(AurelIcons.Check, null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            if (tags.isNotEmpty()) {
                Text(tags.map { stringResource(it) }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
