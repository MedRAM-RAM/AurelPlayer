package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.BuildConfig
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Passthrough
import com.medram.aurelplayer.core.EngineChoice
import com.medram.aurelplayer.core.PlaybackMode
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.update.LocalUpdates
import com.medram.aurelplayer.update.UpdateNotifier
import com.medram.aurelplayer.update.updateAction
import com.medram.aurelplayer.update.updateStatus
import androidx.compose.material3.Button
import kotlinx.coroutines.launch

private class Choice<T>(val value: T, val label: String)

/** ISO 639-2/B codes, as Jellyfin stores them. */
private val languages = listOf("", "ara", "eng", "fre", "spa", "ger", "ita", "por", "tur", "rus", "jpn", "kor", "chi", "hin", "per", "urd")

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val settings = ctx.app.settings
    val client = ctx.app.client
    val scope = rememberCoroutineScope()
    val p by settings.player.collectAsState(initial = PlayerSettings())
    val session by settings.session.collectAsState(initial = client.session)
    var dialog by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    fun save(change: (PlayerSettings) -> PlayerSettings) = scope.launch { settings.updatePlayer(change) }
    val auto = stringResource(R.string.auto)
    val noLimit = stringResource(R.string.no_limit)
    val never = stringResource(R.string.never)
    fun langName(code: String) = if (code.isEmpty()) auto else java.util.Locale.forLanguageTag(iso1(code)).displayLanguage.ifEmpty { code }

    fun <T> pick(title: String, choices: List<Choice<T>>, current: T, onPick: (T) -> Unit) {
        dialog = {
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(title) },
                text = {
                    LazyColumn {
                        items(choices) { c ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(c.value); dialog = null }, verticalAlignment = Alignment.CenterVertically) {
                                Text(c.label, Modifier.weight(1f), color = if (c.value == current) Aurel.accent else Aurel.text)
                                if (c.value == current) Icon(AurelIcons.Check, null, tint = Aurel.accent)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }

    val modeLabels = mapOf(PlaybackMode.AUTO to stringResource(R.string.mode_auto), PlaybackMode.DIRECT to stringResource(R.string.mode_direct), PlaybackMode.TRANSCODE to stringResource(R.string.mode_transcode))
    val engineLabels = mapOf(EngineChoice.AUTO to stringResource(R.string.engine_auto), EngineChoice.EXO to "ExoPlayer", EngineChoice.MPV to "mpv")
    val passLabels = mapOf(Passthrough.DEFAULT to stringResource(R.string.passthrough_default), Passthrough.OFF to stringResource(R.string.passthrough_off))
    val t = object {
        val mode = stringResource(R.string.set_playback_mode)
        val quality = stringResource(R.string.set_max_quality)
        val cache = stringResource(R.string.set_cache)
        val seek = stringResource(R.string.set_seek_step)
        val speed = stringResource(R.string.set_long_press_speed)
        val audio = stringResource(R.string.set_audio_language)
        val subs = stringResource(R.string.set_subtitle_language)
        val pass = stringResource(R.string.set_passthrough)
        val engine = stringResource(R.string.set_engine)
        val still = stringResource(R.string.set_still_watching)
    }

    LazyColumn(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(20.dp)) }

        item { Header(stringResource(R.string.set_account)) }
        item { Info(stringResource(R.string.set_server), listOfNotNull(session?.serverName, session?.displayAddress).joinToString(" · ")) }
        item { Info(stringResource(R.string.set_user), session?.userName.orEmpty()) }
        item {
            Clickable(stringResource(R.string.set_sign_out), null, danger = true) {
                scope.launch { client.logout(); settings.clearSession() }
            }
        }

        item { Header(stringResource(R.string.set_playback)) }
        item { Clickable(t.mode, modeLabels[p.playbackMode]) { pick(t.mode, PlaybackMode.entries.map { Choice(it, modeLabels.getValue(it)) }, p.playbackMode) { v -> save { it.copy(playbackMode = v) } } } }
        item {
            Clickable(t.quality, if (p.maxBitrateMbps == 0) noLimit else "${p.maxBitrateMbps} Mbps") {
                pick(t.quality, listOf(0, 60, 40, 20, 12, 8, 4, 2).map { Choice(it, if (it == 0) noLimit else "$it Mbps") }, p.maxBitrateMbps) { v -> save { it.copy(maxBitrateMbps = v) } }
            }
        }
        item {
            Clickable(t.cache, if (p.cacheMb == 0) auto else "${p.cacheMb} MB") {
                pick(t.cache, listOf(0, 64, 128, 256, 512).map { Choice(it, if (it == 0) auto else "$it MB") }, p.cacheMb) { v -> save { it.copy(cacheMb = v) } }
            }
        }
        item {
            val choices = if (android.os.Build.VERSION.SDK_INT >= 26) EngineChoice.entries else listOf(EngineChoice.EXO)
            Clickable(t.engine, engineLabels[p.engine]) { pick(t.engine, choices.map { Choice(it, engineLabels.getValue(it)) }, p.engine) { v -> save { it.copy(engine = v) } } }
        }
        item { Clickable(t.pass, passLabels[p.passthrough]) { pick(t.pass, Passthrough.entries.map { Choice(it, passLabels.getValue(it)) }, p.passthrough) { v -> save { it.copy(passthrough = v) } } } }
        item { Toggle(stringResource(R.string.set_background), stringResource(R.string.set_background_hint), p.backgroundPlayback) { v -> save { it.copy(backgroundPlayback = v) } } }
        item { Toggle(stringResource(R.string.set_dovi_fallback), stringResource(R.string.set_dovi_fallback_hint), p.doviFallback) { v -> save { it.copy(doviFallback = v) } } }

        item { Header(stringResource(R.string.set_controls)) }
        item { Toggle(stringResource(R.string.set_gestures), stringResource(R.string.set_gestures_hint), p.gestures) { v -> save { it.copy(gestures = v) } } }
        item { Clickable(t.seek, "${p.seekStepSec}s") { pick(t.seek, listOf(5, 10, 15, 30).map { Choice(it, "${it}s") }, p.seekStepSec) { v -> save { it.copy(seekStepSec = v) } } } }
        item { Clickable(t.speed, "${p.longPressSpeed}×") { pick(t.speed, listOf(1.5f, 2f, 2.5f, 3f).map { Choice(it, "${it}×") }, p.longPressSpeed) { v -> save { it.copy(longPressSpeed = v) } } } }

        item { Header(stringResource(R.string.set_languages)) }
        item {
            Clickable(t.audio, langName(p.audioLanguage)) {
                pick(t.audio, languages.map { Choice(it, langName(it)) }, p.audioLanguage) { v -> save { it.copy(audioLanguage = v) }; scope.launch { client.saveLanguages(v, p.subtitleLanguage) } }
            }
        }
        item {
            Clickable(t.subs, langName(p.subtitleLanguage)) {
                pick(t.subs, languages.map { Choice(it, langName(it)) }, p.subtitleLanguage) { v -> save { it.copy(subtitleLanguage = v) }; scope.launch { client.saveLanguages(p.audioLanguage, v) } }
            }
        }

        item { Header(stringResource(R.string.set_episodes)) }
        item { Toggle(stringResource(R.string.set_auto_skip), stringResource(R.string.set_auto_skip_hint), p.autoSkipSegments) { v -> save { it.copy(autoSkipSegments = v) } } }
        item { Toggle(stringResource(R.string.set_auto_next), null, p.autoNextEpisode) { v -> save { it.copy(autoNextEpisode = v) } } }
        item {
            Clickable(t.still, if (p.stillWatchingAfter == 0) never else stringResource(R.string.after_episodes, p.stillWatchingAfter)) {
                pick(t.still, listOf(0, 2, 3, 5).map { Choice(it, if (it == 0) never else ctx.getString(R.string.after_episodes, it)) }, p.stillWatchingAfter) { v -> save { it.copy(stillWatchingAfter = v) } }
            }
        }

        item {
            val upd = LocalUpdates.current
            if (upd != null) {
                Header(stringResource(R.string.upd_section))
                val status = updateStatus(upd)
                val act = updateAction(upd)
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(status, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Aurel.text)
                    act?.let { (label, run) -> Button(onClick = run) { Text(label) } }
                }
                upd.revision
                Clickable(stringResource(R.string.upd_whats_new), null) { upd.showWhatsNew() }
                Toggle(stringResource(R.string.upd_stop), stringResource(R.string.upd_stop_hint), upd.mgr.isUpdatesStopped) { upd.setStopped(it) }
                if (!upd.mgr.isUpdatesStopped) {
                    val h = UpdateNotifier.intervalHours(ctx)
                    Clickable(stringResource(R.string.upd_interval), stringResource(R.string.upd_every_hours, h)) {
                        pick(ctx.getString(R.string.upd_interval), listOf(6, 12, 24).map { Choice(it, ctx.getString(R.string.upd_every_hours, it)) }, h) { v -> upd.setInterval(v) }
                    }
                    Toggle(stringResource(R.string.upd_beta), stringResource(R.string.upd_beta_hint), upd.mgr.isBetaEnabled) { upd.setBeta(it) }
                    Toggle(stringResource(R.string.upd_wifi), null, upd.mgr.isAutoDownloadWifiOnly) { upd.setWifiOnly(it) }
                }
            }
        }

        item { Header(stringResource(R.string.set_about)) }
        item { Info(stringResource(R.string.set_version), BuildConfig.VERSION_NAME) }
        item { Info(stringResource(R.string.set_license), "GPL-3.0 · MedRAM") }
    }
    dialog?.invoke()
}

/** ISO 639-2/B to a tag Locale understands, for the display name. */
private fun iso1(code: String) = when (code) {
    "ara" -> "ar"; "eng" -> "en"; "fre" -> "fr"; "spa" -> "es"; "ger" -> "de"; "ita" -> "it"; "por" -> "pt"; "tur" -> "tr"
    "rus" -> "ru"; "jpn" -> "ja"; "kor" -> "ko"; "chi" -> "zh"; "hin" -> "hi"; "per" -> "fa"; "urd" -> "ur"; else -> code
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Aurel.accent, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 6.dp))
}

@Composable
private fun Info(title: String, value: String) {
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodySmall, color = Aurel.muted)
    }
}

@Composable
private fun Clickable(title: String, value: String?, danger: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (danger) MaterialTheme.colorScheme.error else Aurel.text)
        value?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurel.muted) }
    }
}

@Composable
private fun Toggle(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurel.muted) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
