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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.BuildConfig
import com.medram.aurelplayer.PlayerActivity
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.KeepSettings
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Passthrough
import com.medram.aurelplayer.core.Place
import com.medram.aurelplayer.core.Places
import com.medram.aurelplayer.core.PlaybackMode
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.isHere
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.R as PlayerR
import com.medram.aurelplayer.player.displayMode
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.player.setDisplayMode
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.bytes
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.looks.title
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.update.UpdateState
import com.medram.aurelplayer.update.WhatsNewDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Choice<T>(val value: T, val label: String)

/** ISO 639-2/B codes, as Jellyfin stores them. */
private val languages = listOf("", "ara", "eng", "fre", "spa", "ger", "ita", "por", "tur", "rus", "jpn", "kor", "chi", "hin", "per", "urd")

@Composable
fun SettingsScreen(actions: Actions, onBack: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val settings = ctx.app.settings
    val client = ctx.app.client
    val scope = rememberCoroutineScope()
    val p by settings.player.collectAsState(initial = PlayerSettings())
    val session by settings.session.collectAsState(initial = client.session)
    val update by ctx.app.updater.state.collectAsState()
    val kept by client.downloads.list.collectAsState()
    val keep by settings.keep.collectAsState(initial = KeepSettings())
    val places by produceState(emptyList<Place>()) { value = withContext(Dispatchers.IO) { Places.all(ctx) } }
    val host = rememberHost()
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
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tvFocus().clickable { onPick(c.value); dialog = null }, verticalAlignment = Alignment.CenterVertically) {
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
        val still = stringResource(R.string.set_still_watching)
    }

    val look = LocalLook.current
    val accounts by ctx.app.accounts.all.collectAsState()
    val asksWho by ctx.app.accounts.asksWho.collectAsState()
    var admitting by remember { mutableStateOf(false) }
    if (admitting) AdmitDialog({ client.admit(it) }) { admitting = false }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { PageHeading(stringResource(R.string.tab_settings), onBack) }

        item { Clickable(stringResource(R.string.set_look), stringResource(look.title)) { actions.go(Route.Looks) } }
        // Tonight lays its titles out by the hour, and the classic home page keeps its own order.
        if (look in listOf(Look.STAGE, Look.WALL, Look.INDEX)) item { Clickable(stringResource(R.string.set_home_rows), stringResource(R.string.set_home_rows_hint)) { actions.go(Route.HomeRows) } }

        item { Clickable(stringResource(R.string.devices), stringResource(R.string.devices_hint)) { actions.go(Route.Devices) } }
        item { Clickable(stringResource(R.string.together), stringResource(R.string.together_short)) { actions.go(Route.Together) } }

        when (val it = host) {
            is Host.Aurel -> item { Clickable("Aurel Server", stringResource(R.string.server_version, timeWords().name(it.version))) { actions.go(Route.Server) } }
            is Host.Old -> item { Clickable("Aurel Server", stringResource(R.string.server_old, timeWords().name(it.version))) { actions.go(Route.Server) } }
            Host.Jellyfin, Host.Unknown -> Unit
        }

        item { Header(stringResource(R.string.set_account)) }
        item { Info(stringResource(R.string.set_server), listOfNotNull(session?.serverName, session?.displayAddress).joinToString(" · ")) }
        item { Clickable(stringResource(R.string.who_switch), session?.userName.orEmpty()) { ctx.app.accounts.choosing.value = true } }
        if (accounts.size > 1) item { Toggle(stringResource(R.string.who_ask), null, asksWho ?: ctx.isTelevision()) { v -> scope.launch { settings.setAsksWho(v) } } }
        // A link stands for one person and cannot let anyone else in.
        if (session?.isAurelLink == false) item { Clickable(stringResource(R.string.admit), stringResource(R.string.admit_hint)) { admitting = true } }
        item {
            Clickable(stringResource(R.string.set_sign_out), null, danger = true) {
                scope.launch { ctx.app.accounts.signOut() }
            }
        }

        item { Header(stringResource(R.string.set_playback)) }
        item {
            val title = stringResource(PlayerR.string.tools_television)
            val modes = listOf(Choice("auto", stringResource(PlayerR.string.tools_system)),
                Choice("tv", stringResource(PlayerR.string.tools_box)), Choice("phone", stringResource(PlayerR.string.tools_phone)))
            Clickable(title, modes.firstOrNull { it.value == ctx.displayMode() }?.label) {
                pick(title, modes, ctx.displayMode()) { ctx.setDisplayMode(it) }
            }
        }
        item { Toggle(stringResource(PlayerR.string.tools_background), null, p.backgroundPlayback) { v -> save { it.copy(backgroundPlayback = v) } } }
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
        item { Clickable(t.pass, passLabels[p.passthrough]) { pick(t.pass, Passthrough.entries.map { Choice(it, passLabels.getValue(it)) }, p.passthrough) { v -> save { it.copy(passthrough = v) } } } }
        item { Toggle(stringResource(R.string.set_dovi_fallback), stringResource(R.string.set_dovi_fallback_hint), p.doviFallback) { v -> save { it.copy(doviFallback = v) } } }

        item { Header(stringResource(R.string.set_controls)) }
        item { Toggle(stringResource(R.string.set_gestures), stringResource(R.string.set_gestures_hint), p.gestures) { v -> save { it.copy(gestures = v) } } }
        item { Clickable(t.seek, "${p.seekStepSec}s") { pick(t.seek, listOf(5, 10, 15, 30).map { Choice(it, "${it}s") }, p.seekStepSec) { v -> save { it.copy(seekStepSec = v) } } } }
        item { Clickable(t.speed, "${p.longPressSpeed}×") { pick(t.speed, listOf(1.5f, 2f, 2.5f, 3f).map { Choice(it, "${it}×") }, p.longPressSpeed) { v -> save { it.copy(longPressSpeed = v) } } } }

        // With the server on this very device there is nothing to download.
        if (!client.isHere || kept.isNotEmpty()) {
            item { Header(stringResource(R.string.downloads)) }
            item {
                val here = kept.filter { it.step == Step.READY }
                val words = timeWords()
                Clickable(
                    stringResource(R.string.downloads_here),
                    if (here.isEmpty()) stringResource(R.string.downloads_none) else pluralStringResource(R.plurals.titles_count, here.size, here.size) + DOT + words.name(bytes(here.sumOf { it.bytes })),
                ) { actions.go(Route.Downloads) }
            }
            item { Toggle(stringResource(R.string.keep_wifi), stringResource(R.string.keep_wifi_hint), keep.wifiOnly) { v -> scope.launch { settings.updateKeep { it.copy(wifiOnly = v) } } } }
            item { Toggle(stringResource(R.string.keep_tidy), stringResource(R.string.keep_tidy_hint), keep.tidy) { v -> scope.launch { settings.updateKeep { it.copy(tidy = v) } } } }
            // A choice only for a device with a card or a drive.
            if (places.size > 1) item {
                val title = stringResource(R.string.keep_place)
                val own = stringResource(R.string.keep_place_own)
                val words = timeWords()
                val free = places.map { stringResource(R.string.downloads_free, words.name(bytes(it.free))) }
                val names = places.mapIndexed { i, it -> it.root.path to (if (i == 0) own else it.name?.let(words::name) ?: it.root.path) + DOT + free[i] }
                val chosen = ctx.app.keeper.place(places)?.root?.path.orEmpty()
                Clickable(title, names.toMap()[chosen]) {
                    pick(title, names.map { (path, name) -> Choice(path, name) }, chosen) { v -> scope.launch { settings.updateKeep { it.copy(place = v) } } }
                }
            }
        }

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
        item { Toggle(stringResource(R.string.set_intros), stringResource(R.string.set_intros_hint), p.cinemaIntros) { v -> save { it.copy(cinemaIntros = v) } } }
        item { Toggle(stringResource(R.string.set_auto_next), null, p.autoNextEpisode) { v -> save { it.copy(autoNextEpisode = v) } } }
        item {
            Clickable(t.still, if (p.stillWatchingAfter == 0) never else stringResource(R.string.after_episodes, p.stillWatchingAfter)) {
                pick(t.still, listOf(0, 2, 3, 5).map { Choice(it, if (it == 0) never else ctx.getString(R.string.after_episodes, it)) }, p.stillWatchingAfter) { v -> save { it.copy(stillWatchingAfter = v) } }
            }
        }

        item { Header(stringResource(R.string.update_section)) }
        item {
            val updater = ctx.app.updater
            val activity = ctx as? android.app.Activity
            val status = when (val u = update) {
                UpdateState.Checking -> stringResource(R.string.update_checking)
                UpdateState.UpToDate -> stringResource(R.string.update_latest)
                UpdateState.Offline -> stringResource(R.string.update_offline)
                is UpdateState.Available -> stringResource(R.string.update_available, u.release.name)
                is UpdateState.Downloading -> stringResource(R.string.update_downloading, u.release.name, u.percent)
                is UpdateState.Verifying -> stringResource(R.string.update_verifying, u.release.name)
                is UpdateState.Ready -> stringResource(R.string.update_ready, u.release.name)
                is UpdateState.Failed -> stringResource(R.string.update_failed, u.release.name)
                UpdateState.Idle -> stringResource(R.string.update_installed, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
            }
            val (label, action) = when (val u = update) {
                is UpdateState.Available -> stringResource(R.string.update_download) to { updater.download(u.release) }
                is UpdateState.Failed -> stringResource(R.string.update_retry) to { updater.download(u.release) }
                is UpdateState.Downloading -> stringResource(R.string.cancel) to { updater.cancel() }
                is UpdateState.Ready -> stringResource(R.string.update_install) to { activity?.let(updater::install); Unit }
                else -> stringResource(R.string.update_check) to { updater.check() }
            }
            Clickable(label, if (updater.stopped) stringResource(R.string.update_stop_hint) else status, onClick = { if (!updater.stopped) action() })
        }
        item { Info(stringResource(R.string.update_section), stringResource(R.string.update_auto_hint)) }
        item {
            val updater = ctx.app.updater
            Toggle(stringResource(R.string.update_beta), stringResource(R.string.update_beta_hint), updater.beta) { updater.beta = it }
        }
        item {
            val updater = ctx.app.updater
            Toggle(stringResource(R.string.update_wifi), stringResource(R.string.update_wifi_hint), updater.wifiOnly) { updater.wifiOnly = it }
        }
        item {
            val updater = ctx.app.updater
            val title = stringResource(R.string.update_interval)
            Clickable(title, stringResource(R.string.update_interval_value, updater.intervalHours)) {
                pick(title, listOf(6, 12, 24).map { Choice(it, ctx.getString(R.string.update_interval_value, it)) }, updater.intervalHours) { updater.intervalHours = it }
            }
        }
        item {
            val updater = ctx.app.updater
            Toggle(stringResource(R.string.update_stop), stringResource(R.string.update_stop_hint), updater.stopped) { updater.stopped = it }
        }
        item {
            Clickable(stringResource(R.string.update_whats_new_this), null) {
                dialog = { WhatsNewDialog(ctx.app.updater) { dialog = null } }
            }
        }

        item { Header(stringResource(R.string.set_about)) }
        item { Info(stringResource(R.string.set_version), BuildConfig.VERSION_NAME) }
        item {
            val usage = ctx.app.usage
            Toggle(stringResource(R.string.set_usage), stringResource(R.string.set_usage_hint), usage.on) { usage.on = it }
        }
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
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = Aurel.text, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp))
}

@Composable
private fun Info(title: String, value: String) {
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodySmall, color = Aurel.muted)
    }
}

@Composable
private fun Clickable(title: String, value: String?, danger: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).tvFocus().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (danger) MaterialTheme.colorScheme.error else Aurel.text)
        value?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurel.muted) }
    }
}

@Composable
private fun Toggle(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).tvFocus().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurel.muted) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
