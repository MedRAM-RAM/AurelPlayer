package com.medram.aurelplayer.player

import androidx.annotation.OptIn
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
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.medram.aurelplayer.core.ControlsMode

private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
/** Bitrate limit in Mbps (0 = original file) and its label. */
private val qualities = listOf(0 to null, 20 to "1080p", 8 to "720p", 3 to "480p")
private val subtitleColors = listOf(0xFFFFFFFF, 0xFFFFEB3B, 0xFF9D88FF, 0xFF34D399, 0xFF5DD8FF)

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PlayerSheet(
    sheet: String,
    vm: PlayerViewModel,
    resize: Int,
    showStats: Boolean,
    externalUrl: String?,
    onResize: (Int) -> Unit,
    onStats: (Boolean) -> Unit,
    onAddSubtitle: () -> Unit,
    onExternal: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val player = vm.player ?: return
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            if (sheet == "TRACKS") {
                var tick by remember { mutableStateOf(0) }
                val tracks = remember(tick) { player.currentTracks }
                Section(stringResource(R.string.player_audio))
                TrackList(tracks, C.TRACK_TYPE_AUDIO, allowOff = false) { group, index ->
                    select(player, C.TRACK_TYPE_AUDIO, group, index); tick++
                }
                Section(stringResource(R.string.player_subtitles))
                TrackList(tracks, C.TRACK_TYPE_TEXT, allowOff = true) { group, index ->
                    select(player, C.TRACK_TYPE_TEXT, group, index); tick++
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
                Section(stringResource(R.string.player_interface))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ControlsMode.SIMPLE to R.string.player_mode_simple,
                        ControlsMode.BALANCED to R.string.player_mode_balanced,
                        ControlsMode.ADVANCED to R.string.player_mode_advanced,
                    ).forEach { (m, label) ->
                        FilterChip(selected = s.controlsMode == m, onClick = { vm.savePlayer { it.copy(controlsMode = m) } }, label = { Text(stringResource(label)) })
                    }
                }
                Text(
                    stringResource(
                        when (s.controlsMode) {
                            ControlsMode.SIMPLE -> R.string.player_mode_simple_note
                            ControlsMode.BALANCED -> R.string.player_mode_balanced_note
                            ControlsMode.ADVANCED -> R.string.player_mode_advanced_note
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Section(stringResource(R.string.player_speed))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    var speed by remember { mutableStateOf(player.playbackParameters.speed) }
                    speeds.forEach { v ->
                        FilterChip(selected = speed == v, onClick = { player.setPlaybackSpeed(v); speed = v }, label = { Text("${v}×") })
                    }
                }
                Section(stringResource(R.string.player_quality))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    qualities.forEach { (mbps, label) ->
                        FilterChip(
                            selected = s.maxBitrateMbps == mbps,
                            onClick = { vm.setQuality(mbps) },
                            label = { Text(label ?: stringResource(R.string.player_quality_original)) },
                        )
                    }
                }
                Section(stringResource(R.string.player_display))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = resize == AspectRatioFrameLayout.RESIZE_MODE_FIT, onClick = { onResize(AspectRatioFrameLayout.RESIZE_MODE_FIT) }, label = { Text(stringResource(R.string.player_fit)) })
                    FilterChip(selected = resize == AspectRatioFrameLayout.RESIZE_MODE_ZOOM, onClick = { onResize(AspectRatioFrameLayout.RESIZE_MODE_ZOOM) }, label = { Text(stringResource(R.string.player_fill)) })
                    FilterChip(selected = resize == AspectRatioFrameLayout.RESIZE_MODE_FILL, onClick = { onResize(AspectRatioFrameLayout.RESIZE_MODE_FILL) }, label = { Text(stringResource(R.string.player_stretch)) })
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

@OptIn(UnstableApi::class)
@Composable
private fun TrackList(tracks: Tracks, type: Int, allowOff: Boolean, onSelect: (Tracks.Group?, Int) -> Unit) {
    val groups = tracks.groups.filter { it.type == type }
    val anySelected = groups.any { it.isSelected }
    if (allowOff) TrackRow(stringResource(R.string.player_off), emptyList(), selected = !anySelected) { onSelect(null, -1) }
    if (groups.isEmpty() && !allowOff) Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
    groups.forEach { g ->
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            TrackRow(label(f, i), tags(f), selected = g.isTrackSelected(i)) { onSelect(g, i) }
        }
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

@OptIn(UnstableApi::class)
private fun label(f: Format, i: Int): String {
    val lang = f.language?.takeIf { it != "und" && it != C.LANGUAGE_UNDETERMINED }?.let { java.util.Locale.forLanguageTag(it).displayLanguage }
    val ch = f.channelCount.takeIf { it > 0 }?.let { "${it}ch" }
    val codec = f.codecs ?: f.sampleMimeType?.substringAfter('/')
    return listOfNotNull(f.label ?: lang ?: "#${i + 1}", ch, codec?.uppercase()).joinToString(" · ")
}

/** Subtitle kinds: forced, SDH (hearing impaired), signs & songs, default. */
@OptIn(UnstableApi::class)
private fun tags(f: Format): List<Int> = buildList {
    if (f.selectionFlags and C.SELECTION_FLAG_FORCED != 0) add(R.string.tag_forced)
    if (f.roleFlags and (C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND or C.ROLE_FLAG_TRANSCRIBES_DIALOG) != 0 || f.label?.contains("SDH", true) == true) add(R.string.tag_sdh)
    if (f.label?.let { it.contains("sign", true) || it.contains("song", true) } == true) add(R.string.tag_signs)
    if (f.selectionFlags and C.SELECTION_FLAG_DEFAULT != 0) add(R.string.tag_default)
}

@OptIn(UnstableApi::class)
private fun select(player: androidx.media3.common.Player, type: Int, group: Tracks.Group?, index: Int) {
    val b = player.trackSelectionParameters.buildUpon()
    if (group == null) {
        b.setTrackTypeDisabled(type, true)
    } else {
        b.setTrackTypeDisabled(type, false).setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
    }
    player.trackSelectionParameters = b.build()
}
