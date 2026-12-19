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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.medram.aurelplayer.core.EngineChoice

internal enum class SheetPage { AUDIO, SUBTITLES, SUB_SEARCH, SPEED, ASPECT, SLEEP, CHAPTERS, EPISODES, SUB_DELAY, AUDIO_DELAY, BOOST, EQUALIZER, CROP, PICTURE, SHADERS, ENGINE, SETTINGS, CUSTOMIZE }

private val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f)
private val ratios = listOf("16:9", "4:3", "21:9", "2.35:1", "1:1")
private val sleepMinutes = listOf(10, 15, 30, 45, 60, 90, 120)
private val subtitleColors = listOf(0xFFFFFFFF, 0xFFFFEB3B, 0xFF9D88FF, 0xFF34D399, 0xFF5DD8FF)

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSheet(
    page: SheetPage,
    vm: PlayerViewModel,
    resize: ResizeMode,
    showStats: Boolean,
    externalUrl: String?,
    onResize: (ResizeMode) -> Unit,
    onStats: (Boolean) -> Unit,
    onAddSubtitle: () -> Unit,
    onExternal: (String) -> Unit,
    onPage: (SheetPage) -> Unit,
    onDismiss: () -> Unit,
) {
    val engine = vm.engine ?: return
    val state by vm.state.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetMaxWidth = 560.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            when (page) {
                SheetPage.AUDIO -> {
                    var tick by remember { mutableStateOf(0) }
                    val tracks = remember(tick) { engine.tracks() }
                    Section(stringResource(R.string.player_audio))
                    TrackList(tracks, TrackType.AUDIO, allowOff = false) { id -> engine.selectTrack(TrackType.AUDIO, id); tick++ }
                }
                SheetPage.SUBTITLES -> {
                    var tick by remember { mutableStateOf(0) }
                    val tracks = remember(tick) { engine.tracks() }
                    Section(stringResource(R.string.player_subtitles))
                    TrackList(tracks, TrackType.SUBTITLE, allowOff = true) { id -> engine.selectTrack(TrackType.SUBTITLE, id); tick++ }
                    LinkRow(AurelIcons.Add, stringResource(R.string.player_add_subtitle_file), onAddSubtitle)
                    LinkRow(AurelIcons.Search, stringResource(R.string.player_sub_search)) { vm.searchSubtitles(vm.subtitleLanguage); onPage(SheetPage.SUB_SEARCH) }
                    if (Cap.SUBTITLE_DELAY in state.caps) LinkRow(AurelIcons.Subtitles, stringResource(R.string.player_sub_delay)) { onPage(SheetPage.SUB_DELAY) }
                }
                SheetPage.SUB_SEARCH -> SubSearchPage(vm)
                SheetPage.SPEED -> {
                    Section(stringResource(R.string.player_speed))
                    var speed by remember { mutableStateOf(engine.snapshot().speed) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        speeds.forEach { v ->
                            FilterChip(selected = speed == v, onClick = { engine.setSpeed(v); speed = v }, label = { Text("${v}×") })
                        }
                    }
                }
                SheetPage.ASPECT -> {
                    Section(stringResource(R.string.player_display))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = resize == ResizeMode.FIT, onClick = { onResize(ResizeMode.FIT) }, label = { Text(stringResource(R.string.player_fit)) })
                        FilterChip(selected = resize == ResizeMode.FILL, onClick = { onResize(ResizeMode.FILL) }, label = { Text(stringResource(R.string.player_fill)) })
                        FilterChip(selected = resize == ResizeMode.STRETCH, onClick = { onResize(ResizeMode.STRETCH) }, label = { Text(stringResource(R.string.player_stretch)) })
                    }
                    if (Cap.ASPECT_OVERRIDE in state.caps) {
                        Section(stringResource(R.string.player_aspect_auto))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = state.aspect == null, onClick = { vm.setAspect(null) }, label = { Text(stringResource(R.string.player_aspect_auto)) })
                            ratios.forEach { r -> FilterChip(selected = state.aspect == r, onClick = { vm.setAspect(r) }, label = { Text(r) }) }
                        }
                    }
                }
                SheetPage.SLEEP -> {
                    Section(stringResource(R.string.player_sleep))
                    ChoiceRow(stringResource(R.string.player_sleep_off), state.sleepSec == null && !state.sleepAtEnd) { vm.setSleep(null) }
                    sleepMinutes.forEach { m -> ChoiceRow(stringResource(R.string.player_sleep_min, m), false) { vm.setSleep(m) } }
                    if (state.stream?.item?.kind == com.medram.aurelplayer.core.ItemKind.EPISODE || state.stream != null) {
                        ChoiceRow(stringResource(R.string.player_sleep_end), state.sleepAtEnd) { vm.setSleep(null, atEnd = true) }
                    }
                }
                SheetPage.CHAPTERS -> {
                    Section(stringResource(R.string.player_chapters))
                    val chapters = state.stream?.item?.chapters.orEmpty()
                    val pos = engine.snapshot().positionMs
                    val current = chapters.indexOfLast { it.startMs <= pos }
                    chapters.forEachIndexed { i, c ->
                        ChoiceRow(
                            title = c.name.ifBlank { stringResource(R.string.player_chapter_n, i + 1) },
                            selected = i == current,
                            trailing = PlaybackRules.formatTime(c.startMs),
                        ) { engine.seekTo(c.startMs); onDismiss() }
                    }
                }
                SheetPage.EPISODES -> {
                    Section(stringResource(R.string.player_episodes))
                    LaunchedEffect(Unit) { vm.loadEpisodes() }
                    val now = state.stream?.item?.id
                    state.episodes.forEach { e ->
                        ChoiceRow(
                            title = listOfNotNull(e.episodeLabel, e.name).joinToString(" · "),
                            selected = e.id == now,
                            trailing = if (e.played) "✓" else null,
                        ) { vm.playEpisode(e); onDismiss() }
                    }
                }
                SheetPage.SUB_DELAY -> DelayPage(stringResource(R.string.player_sub_delay), state.subtitleDelayMs) { vm.setSubtitleDelay(it) }
                SheetPage.AUDIO_DELAY -> DelayPage(stringResource(R.string.player_audio_delay), state.audioDelayMs) { vm.setAudioDelay(it) }
                SheetPage.BOOST -> {
                    Section(stringResource(R.string.player_boost))
                    Text("${state.boost}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(value = state.boost.toFloat(), onValueChange = { vm.setBoost(it.toInt() / 5 * 5) }, valueRange = 100f..300f)
                    TextButton(onClick = { vm.setBoost(100) }) { Text(stringResource(R.string.player_reset)) }
                }
                SheetPage.EQUALIZER -> EqualizerPage(vm, state.eq)
                SheetPage.CROP -> CropPage(vm, state)
                SheetPage.PICTURE -> {
                    val a = state.adjust
                    Section(stringResource(R.string.player_picture))
                    AdjustSlider(stringResource(R.string.player_brightness), a.brightness) { vm.setAdjust(a.copy(brightness = it)) }
                    AdjustSlider(stringResource(R.string.player_contrast), a.contrast) { vm.setAdjust(a.copy(contrast = it)) }
                    AdjustSlider(stringResource(R.string.player_saturation), a.saturation) { vm.setAdjust(a.copy(saturation = it)) }
                    AdjustSlider(stringResource(R.string.player_gamma), a.gamma) { vm.setAdjust(a.copy(gamma = it)) }
                    AdjustSlider(stringResource(R.string.player_hue), a.hue) { vm.setAdjust(a.copy(hue = it)) }
                    TextButton(onClick = { vm.setAdjust(VideoAdjust()) }) { Text(stringResource(R.string.player_reset)) }
                }
                SheetPage.SHADERS -> {
                    Section(stringResource(R.string.player_shaders))
                    ChoiceRow(stringResource(R.string.player_shader_none), state.shader == Shader.NONE) { vm.setShader(Shader.NONE) }
                    ChoiceRow(stringResource(R.string.player_shader_anime), state.shader == Shader.ANIME) { vm.setShader(Shader.ANIME) }
                    ChoiceRow(stringResource(R.string.player_shader_sharp), state.shader == Shader.SHARP) { vm.setShader(Shader.SHARP) }
                }
                SheetPage.ENGINE -> EnginePage(vm, state)
                SheetPage.CUSTOMIZE -> CustomizePage(state.settings.buttons) { vm.savePlayer { s -> s.copy(buttons = it) } }
                SheetPage.SETTINGS -> {
                    val s = state.settings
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
                    LinkRow(AurelIcons.More, stringResource(R.string.player_customize)) { onPage(SheetPage.CUSTOMIZE) }
                    if (externalUrl != null) LinkRow(AurelIcons.External, stringResource(R.string.player_external)) { onExternal(externalUrl) }
                }
            }
        }
    }
}

@Composable
private fun EnginePage(vm: PlayerViewModel, state: PlayerUiState) {
    Section(stringResource(R.string.player_engine))
    val active = when (state.engineKind) {
        EngineKind.EXO -> stringResource(R.string.player_engine_exo)
        EngineKind.MPV -> stringResource(R.string.player_engine_mpv)
        null -> "—"
    }
    Text(stringResource(R.string.player_engine_active, active), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Section(stringResource(R.string.player_engine_switch))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { vm.switchEngine(EngineKind.EXO) }, enabled = state.engineKind != EngineKind.EXO) { Text(stringResource(R.string.player_engine_exo)) }
        FilledTonalButton(onClick = { vm.switchEngine(EngineKind.MPV) }, enabled = state.engineKind != EngineKind.MPV && vm.mpvAvailable) { Text(stringResource(R.string.player_engine_mpv)) }
    }
    Section(stringResource(R.string.player_engine))
    ChoiceRow(stringResource(R.string.player_engine_auto), state.settings.engine == EngineChoice.AUTO) { vm.savePlayer { it.copy(engine = EngineChoice.AUTO) } }
    ChoiceRow(stringResource(R.string.player_engine_exo), state.settings.engine == EngineChoice.EXO) { vm.savePlayer { it.copy(engine = EngineChoice.EXO) } }
    if (vm.mpvAvailable) ChoiceRow(stringResource(R.string.player_engine_mpv), state.settings.engine == EngineChoice.MPV) { vm.savePlayer { it.copy(engine = EngineChoice.MPV) } }
}

@Composable
private fun CustomizePage(saved: String, onSave: (String) -> Unit) {
    val enabled = PlayerAction.resolve(saved)
    val all = enabled + PlayerAction.entries.filter { it !in enabled }
    Section(stringResource(R.string.player_customize))
    Text(stringResource(R.string.player_customize_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
    all.forEachIndexed { i, a ->
        val on = a in enabled
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = on, onCheckedChange = { v ->
                onSave(PlayerAction.serialize(if (v) enabled + a else enabled - a))
            })
            Spacer(Modifier.width(12.dp))
            Icon(a.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(a.label), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
            if (on) {
                val pos = enabled.indexOf(a)
                IconButton(onClick = { onSave(PlayerAction.serialize(enabled.toMutableList().also { it.add(pos - 1, it.removeAt(pos)) })) }, enabled = pos > 0) { Icon(AurelIcons.Up, null) }
                IconButton(onClick = { onSave(PlayerAction.serialize(enabled.toMutableList().also { it.add(pos + 1, it.removeAt(pos)) })) }, enabled = pos < enabled.lastIndex) { Icon(AurelIcons.Down, null) }
            }
        }
    }
    TextButton(onClick = { onSave("") }) { Text(stringResource(R.string.player_reset)) }
}

@Composable
private fun DelayPage(title: String, valueMs: Long, onChange: (Long) -> Unit) {
    Section(title)
    Text("${if (valueMs > 0) "+" else ""}$valueMs ms", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.size(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(-500L, -100L, -50L, 50L, 100L, 500L).forEach { d ->
            OutlinedButton(onClick = { onChange((valueMs + d).coerceIn(-30_000, 30_000)) }) { Text("${if (d > 0) "+" else ""}$d") }
        }
    }
    TextButton(onClick = { onChange(0) }) { Text(stringResource(R.string.player_reset)) }
}

@Composable
private fun AdjustSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(110.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = value.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = -100f..100f, modifier = Modifier.weight(1f))
        Text("$value", Modifier.width(40.dp), color = MaterialTheme.colorScheme.onSurface)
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
private fun LinkRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(title, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ChoiceRow(title: String, selected: Boolean, trailing: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { if (selected) Icon(AurelIcons.Check, null, tint = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f), color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        trailing?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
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

private val searchLanguages = listOf("ara", "eng", "fre", "spa", "ger", "ita", "por", "tur", "rus", "jpn", "kor", "chi", "hin", "per")

/** Subtitles the server's providers offer; one tap downloads, stores on the server and turns the file on here. */
@Composable
private fun SubSearchPage(vm: PlayerViewModel) {
    var lang by remember { mutableStateOf(vm.subtitleLanguage) }
    Section(stringResource(R.string.player_sub_search))
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        items(searchLanguages.size) { i ->
            val code = searchLanguages[i]
            androidx.compose.material3.FilterChip(
                selected = code == lang,
                onClick = { lang = code; vm.searchSubtitles(code) },
                label = { Text(java.util.Locale(when (code) { "ara" -> "ar"; "fre" -> "fr"; "ger" -> "de"; "chi" -> "zh"; "per" -> "fa"; "jpn" -> "ja"; "kor" -> "ko"; "spa" -> "es"; "ita" -> "it"; "por" -> "pt"; "tur" -> "tr"; "rus" -> "ru"; "hin" -> "hi"; else -> "en" }).displayName) },
            )
        }
    }
    if (vm.subDownloaded) Text(stringResource(R.string.player_sub_added), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 8.dp))
    when (val r = vm.subSearch) {
        PlayerViewModel.SubSearch.Idle -> {}
        PlayerViewModel.SubSearch.Loading -> androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 16.dp))
        is PlayerViewModel.SubSearch.Failed -> Text(stringResource(R.string.player_sub_failed), modifier = Modifier.padding(vertical = 12.dp))
        is PlayerViewModel.SubSearch.Done -> {
            if (r.results.isEmpty()) Text(stringResource(R.string.player_sub_none), modifier = Modifier.padding(vertical = 12.dp))
            r.results.forEach { sub ->
                val tags = listOfNotNull(sub.provider.ifBlank { null }, sub.format?.uppercase(), if (sub.hashMatch) "✓" else null, if (sub.hearingImpaired) "HI" else null,
                    sub.downloads?.let { "↓$it" }).joinToString(" · ")
                ChoiceRow(sub.name, selected = false, trailing = if (vm.subDownloading == sub.id) "…" else tags) { vm.downloadSubtitle(sub) }
            }
        }
    }
}

@Composable
private fun EqualizerPage(vm: PlayerViewModel, eq: List<Int>?) {
    val gains = eq ?: List(Eq.freqs.size) { 0 }
    Section(stringResource(R.string.player_equalizer))
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        items(Eq.presets.size) { i ->
            val (key, g) = Eq.presets[i]
            androidx.compose.material3.FilterChip(
                selected = gains == g && (eq != null || key == "flat"),
                onClick = { vm.setEqualizer(if (key == "flat") null else g) },
                label = { Text(stringResource(when (key) { "bass" -> R.string.eq_bass; "treble" -> R.string.eq_treble; "voice" -> R.string.eq_voice; "movie" -> R.string.eq_movie; "night" -> R.string.eq_night; else -> R.string.eq_flat })) },
            )
        }
    }
    Eq.freqs.forEachIndexed { i, hz ->
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(if (hz >= 1000) "${hz / 1000.0}k".replace(".0k", "k") else "$hz", Modifier.width(48.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = gains[i].toFloat(),
                onValueChange = { v -> vm.setEqualizer(gains.toMutableList().also { it[i] = v.toInt() }.takeIf { l -> l.any { it != 0 } }) },
                valueRange = -Eq.RANGE_DB.toFloat()..Eq.RANGE_DB.toFloat(),
                steps = Eq.RANGE_DB * 2 - 1,
                modifier = Modifier.weight(1f),
            )
            Text("${gains[i]} dB", Modifier.width(56.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    TextButton(onClick = { vm.setEqualizer(null) }) { Text(stringResource(R.string.player_reset)) }
}

@Composable
private fun CropPage(vm: PlayerViewModel, state: PlayerUiState) {
    Section(stringResource(R.string.player_crop))
    ChoiceRow(stringResource(R.string.crop_none), selected = state.crop == null) { vm.setCrop(null) }
    ChoiceRow(
        stringResource(R.string.crop_auto), selected = state.cropLabel == "auto",
        trailing = if (state.detecting) "…" else null,
    ) { vm.detectBars() }
    if (state.detectFailed) Text(stringResource(R.string.crop_auto_failed), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
    Crop.presets.forEach { (label, r) -> ChoiceRow(label, selected = state.cropLabel == label) { vm.cropToRatio(label, r) } }
    Text(stringResource(R.string.crop_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
}
