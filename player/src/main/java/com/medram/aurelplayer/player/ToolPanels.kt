@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.media3.common.util.UnstableApi::class)
package com.medram.aurelplayer.player

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.core.EngineChoice
import com.medram.aurelplayer.core.ItemKind
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
private fun Choices(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable
private fun Adjust(title: String, value: Int, range: IntRange, step: Int, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        PanelChip("−", false, { change((value - step).coerceIn(range)) })
        PanelChip(value.toString(), true, { change(0.coerceIn(range)) })
        PanelChip("+", false, { change((value + step).coerceIn(range)) })
    }
}

@Composable
internal fun ToolPanel(
    panel: Panel, vm: PlayerViewModel, state: PlayerUiState, host: PlayerHost,
    open: (Panel?) -> Unit, fit: () -> Unit,
) {
    val player = vm.player ?: return
    val item = state.stream?.item ?: return
    val t = state.tools
    val tv = television()
    val title = when (panel) {
        Panel.CHAPTERS -> R.string.player_chapters
        Panel.EPISODES -> if (state.queue.ids.isEmpty()) R.string.player_episodes else R.string.player_queue
        Panel.SOUND -> R.string.tools_sound
        Panel.PICTURE -> R.string.player_picture
        Panel.BUTTONS -> R.string.player_customize
        Panel.SLEEP -> R.string.player_sleep
        else -> R.string.tools_tools
    }
    val list = panel == Panel.EPISODES || panel == Panel.CHAPTERS
    GlassPanel(stringResource(title), PlayerIcons.Options, { open(null) }, scroll = !list) {
        when (panel) {
            Panel.TOOLS -> {
                if (state.queue.ids.isNotEmpty()) PanelRow(stringResource(R.string.player_queue), "${state.queue.at + 1} / ${state.queue.ids.size}", false, { open(Panel.EPISODES) })
                else if (item.seriesId != null) PanelRow(stringResource(R.string.player_episodes), item.episodeLabel, false, { open(Panel.EPISODES) })
                if (item.chapters.isNotEmpty()) PanelRow(stringResource(R.string.player_chapters), null, false, { open(Panel.CHAPTERS) })
                PanelRow(stringResource(R.string.player_sleep), null, t.episodes > 0 || t.deadline != null, { open(Panel.SLEEP) })
                val loop = when {
                    t.b != null && t.a != null -> PlaybackRules.formatTime(t.a) + " – " + PlaybackRules.formatTime(t.b)
                    t.a != null -> stringResource(R.string.player_ab_a)
                    else -> null
                }
                // A group watches from one end to the other.
                if (state.company == null) {
                    PanelRow(stringResource(R.string.player_repeat_one), null, t.repeat, { vm.updateTools(t.toggledRepeat()) })
                    PanelRow(stringResource(R.string.player_ab), loop, t.a != null, { vm.updateTools(t.mark(player.currentPosition)); open(null) })
                    PanelRow(stringResource(R.string.player_frame_step), null, false, vm::step)
                }
                PanelRow(stringResource(R.string.tools_sound), null, false, { open(Panel.SOUND) })
                PanelRow(stringResource(R.string.player_picture), null, false, { open(Panel.PICTURE) })
                PanelRow(stringResource(R.string.player_audio_only), null, state.audioOnly, { vm.audioOnly(!state.audioOnly) })
                PanelRow(stringResource(R.string.player_minimize), null, false, { open(null); host.minimize() })
                PanelRow(stringResource(R.string.tools_background), null, state.settings.backgroundPlayback,
                    { vm.savePlayer { it.copy(backgroundPlayback = !it.backgroundPlayback) } })
                if (!tv) PanelRow(stringResource(R.string.player_rotate), null, false, { open(null); host.rotate() })
                PanelRow(stringResource(R.string.player_customize), null, false, { open(Panel.BUTTONS) })
                PanelSection(stringResource(R.string.player_engine))
                if (vm.mpvAvailable) {
                    Choices {
                        EngineChoice.entries.forEach { choice ->
                            val label = when (choice) {
                                EngineChoice.EXO -> R.string.player_engine_exo
                                EngineChoice.MPV -> R.string.player_engine_mpv
                                EngineChoice.AUTO -> R.string.player_engine_auto
                            }
                            PanelChip(stringResource(label), state.settings.engine == choice, { vm.switchEngine(choice) })
                        }
                    }
                    Text(stringResource(R.string.player_engine_active, if (state.mpv) "MPV" else "ExoPlayer"), color = Color.White)
                    if (state.mpvFailed) Text("MPV · " + stringResource(R.string.tools_unavailable), color = Color.White)
                } else Text(stringResource(R.string.tools_mpv_note), color = Color.White)
            }
            Panel.SLEEP -> {
                var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
                LaunchedEffect(t.deadline) {
                    while (t.deadline != null) { now = SystemClock.elapsedRealtime(); delay(1000) }
                }
                t.deadline?.let { PanelSection(PlaybackRules.formatTime(it - now)) }
                val counted = if (item.kind == ItemKind.EPISODE) listOf(-1, -2, -3) else listOf(-1)
                (listOf(0, 10, 15, 30, 45, 60, 90) + counted).forEach { minutes ->
                    val label = when {
                        minutes == 0 -> stringResource(R.string.player_sleep_off)
                        minutes == -1 -> stringResource(R.string.tools_sleep_end)
                        minutes < 0 -> pluralStringResource(R.plurals.tools_sleep_episodes, -minutes).format(Locale.ROOT, -minutes)
                        else -> stringResource(R.string.player_sleep_min, minutes)
                    }
                    PanelRow(label, null, if (minutes < 0) t.episodes == -minutes else minutes == 0 && t.episodes == 0 && t.deadline == null,
                        { vm.updateTools(t.sleep(minutes, SystemClock.elapsedRealtime())); open(null) })
                }
            }
            Panel.CHAPTERS -> {
                Choices {
                    PanelChip(stringResource(R.string.player_prev_chapter), false, vm::previousChapter)
                    PanelChip(stringResource(R.string.player_next_chapter), false, vm::nextChapter)
                }
                val active = item.chapters.indexOfLast { it.startMs <= player.currentPosition }
                LazyColumn {
                    items(item.chapters.size) { i ->
                        val chapter = item.chapters[i]
                        PanelRow(chapter.name.ifBlank { stringResource(R.string.player_chapter_n, i + 1) },
                            PlaybackRules.formatTime(chapter.startMs), i == active, { player.seekTo(chapter.startMs); open(null) })
                    }
                }
            }
            Panel.EPISODES -> {
                LaunchedEffect(item.id) { vm.loadEpisodes() }
                when {
                    state.episodeError || state.episodes?.isEmpty() == true ->
                        PanelRow(stringResource(R.string.tools_retry), null, false, vm::loadEpisodes)
                    state.episodes == null -> CircularProgressIndicator()
                    else -> LazyColumn(state = rememberLazyListState((state.episodes.indexOfFirst { it.id == item.id } - 1).coerceAtLeast(0))) {
                        // A queue can hold a title twice, so its places are told apart by number.
                        itemsIndexed(state.episodes) { i, episode ->
                            val here = if (state.queue.ids.isEmpty()) episode.id == item.id else i == state.queue.at
                            PanelRow(episode.name, listOfNotNull(episode.seriesName.takeIf { state.queue.ids.isNotEmpty() }, episode.episodeLabel).joinToString(" · ").ifEmpty { null }, here, {
                                if (episode.id != item.id) vm.playNext(item = episode)
                                open(null)
                            })
                        }
                    }
                }
            }
            Panel.SOUND -> {
                Adjust(stringResource(R.string.player_boost) + " %", state.boost, 100..300, 10, vm::boost)
                if (state.mpv) Adjust(stringResource(R.string.player_audio_delay) + " ms", state.audioDelay.toInt(), -5000..5000, 50) { vm.audioDelay(it.toLong()) }
                PanelSection(stringResource(R.string.player_equalizer))
                val gains = Eq.parse(state.settings.equalizer) ?: Eq.presets.first().second
                val labels = listOf(R.string.eq_flat, R.string.eq_bass, R.string.eq_treble, R.string.eq_voice, R.string.eq_movie, R.string.eq_night)
                Choices {
                    Eq.presets.forEachIndexed { i, preset ->
                        PanelChip(stringResource(labels[i]), gains == preset.second, { vm.equalizer(preset.second) })
                    }
                }
                Eq.freqs.forEachIndexed { i, hz ->
                    Adjust("$hz Hz", gains[i], -Eq.RANGE_DB..Eq.RANGE_DB, 1) { v ->
                        vm.equalizer(gains.toMutableList().apply { set(i, v) })
                    }
                }
            }
            Panel.PICTURE -> {
                val pic = state.picture
                PanelSection(stringResource(R.string.player_crop))
                Choices {
                    PanelChip(stringResource(R.string.crop_none), pic.cropLabel == null, { vm.setCrop(null) })
                    if (state.stream.trickplay != null)
                        PanelChip(stringResource(R.string.crop_auto), pic.cropLabel == "auto", { fit(); vm.detectBars() })
                    Crop.presets.forEach { (label, ratio) ->
                        PanelChip(label, pic.cropLabel == label, { fit(); vm.cropToRatio(label, ratio) })
                    }
                }
                if (state.detecting) CircularProgressIndicator()
                if (state.detectFailed) Text(stringResource(R.string.crop_auto_failed), color = Color.White)
                if (state.mpv) {
                    PanelSection(stringResource(R.string.player_display))
                    Choices {
                        PanelChip(stringResource(R.string.player_aspect_auto), pic.aspect == null, { vm.applyPicture(pic.copy(aspect = null)) })
                        Crop.presets.forEach { (label, _) ->
                            PanelChip(label, pic.aspect == label, { vm.applyPicture(pic.copy(aspect = label)) })
                        }
                    }
                    PanelSection(stringResource(R.string.player_shaders))
                    Choices {
                        listOf(R.string.player_shader_none, R.string.player_shader_anime, R.string.player_shader_sharp).forEachIndexed { i, res ->
                            PanelChip(stringResource(res), pic.shader.ordinal == i, { vm.applyPicture(pic.copy(shader = Shader.entries[i])) })
                        }
                    }
                    val color = pic.adjust
                    fun adjust(value: VideoAdjust) = vm.applyPicture(pic.copy(adjust = value))
                    Adjust(stringResource(R.string.player_brightness), color.brightness, -100..100, 5) { adjust(color.copy(brightness = it)) }
                    Adjust(stringResource(R.string.player_contrast), color.contrast, -100..100, 5) { adjust(color.copy(contrast = it)) }
                    Adjust(stringResource(R.string.player_saturation), color.saturation, -100..100, 5) { adjust(color.copy(saturation = it)) }
                    Adjust(stringResource(R.string.player_gamma), color.gamma, -100..100, 5) { adjust(color.copy(gamma = it)) }
                    Adjust(stringResource(R.string.player_hue), color.hue, -100..100, 5) { adjust(color.copy(hue = it)) }
                    PanelRow(stringResource(R.string.player_deinterlace), null, pic.deinterlace, { vm.applyPicture(pic.copy(deinterlace = !pic.deinterlace)) })
                    PanelRow(stringResource(R.string.player_screenshot), null, false, host::screenshot)
                } else if (vm.mpvAvailable) {
                    PanelRow(stringResource(R.string.player_engine_mpv), stringResource(R.string.player_engine), false, { vm.switchEngine(EngineChoice.MPV) })
                }
                PanelRow(stringResource(R.string.player_reset), null, false, { vm.setCrop(null); vm.applyPicture(PictureOptions()) })
            }
            Panel.BUTTONS -> {
                val saved = Shortcut.resolve(state.settings.buttons)
                fun save(list: List<Shortcut>) = vm.savePlayer { it.copy(buttons = Shortcut.encode(list)) }
                Choices {
                    PanelChip(stringResource(R.string.tools_simple), saved == listOf(Shortcut.OPTIONS), { save(listOf(Shortcut.OPTIONS)) })
                    PanelChip(stringResource(R.string.tools_balanced), saved == Shortcut.standard, { save(Shortcut.standard) })
                    PanelChip(stringResource(R.string.tools_advanced), saved == Shortcut.entries, { save(Shortcut.entries) })
                }
                (saved + (Shortcut.entries - saved.toSet())).forEach { key ->
                    if (tv && (key == Shortcut.LOCK || key == Shortcut.ROTATE)) return@forEach
                    val active = key in saved
                    PanelRow(stringResource(key.label), null, active, {
                        if (key != Shortcut.OPTIONS) save(if (active) saved - key else saved + key)
                    }, trailing = {
                        if (active && key != saved.first()) PanelChip(stringResource(R.string.tools_move), false,
                            { save(listOf(key) + (saved - key)) })
                    })
                }
            }
            else -> Unit
        }
    }
}
