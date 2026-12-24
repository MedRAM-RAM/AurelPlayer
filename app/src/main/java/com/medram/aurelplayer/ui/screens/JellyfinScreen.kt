package com.medram.aurelplayer.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Chore
import com.medram.aurelplayer.core.Happening
import com.medram.aurelplayer.core.Office
import com.medram.aurelplayer.core.Watcher
import com.medram.aurelplayer.core.chores
import com.medram.aurelplayer.core.happenings
import com.medram.aurelplayer.core.office
import com.medram.aurelplayer.core.restart
import com.medram.aurelplayer.core.scan
import com.medram.aurelplayer.core.start
import com.medram.aurelplayer.core.stop
import com.medram.aurelplayer.core.watchers
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.looks.Confirm
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.looks.rememberNow
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.delay

/** What goes on in the server right now. */
internal data class Bustle(val watchers: List<Watcher>, val chores: List<Chore>)

/** What an administrator can tell the server to do. Tests answer in its place. */
internal class OfficeDesk(val scan: suspend () -> Unit, val restart: suspend () -> Unit, val start: suspend (Chore) -> Unit, val stop: suspend (Chore) -> Unit)

/** The Jellyfin server itself, for its administrator: who watches, what it is busy with, and what happened. */
@Composable
fun JellyfinScreen(actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val lifecycle = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    val office = rememberLoad(cacheKey = "office") { client.office() }
    val events = rememberLoad(cacheKey = "happenings") { client.happenings() }
    val bustle by produceState<Bustle?>(null, tick) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                attempt { value = Bustle(client.watchers(), client.chores()) }
                delay(if (value?.chores?.any { it.running } == true) 3_000 else 10_000)
            }
        }
    }
    val desk = remember { OfficeDesk(client::scan, client::restart, client::start, client::stop) }
    JellyfinContent(office, bustle, (events.state as? Load.Ok)?.value.orEmpty(), desk, actions, onDone = { tick++; office.reload() }, onBack)
}

@Composable
internal fun JellyfinContent(load: Loaded<Office>, bustle: Bustle?, happenings: List<Happening>, desk: OfficeDesk, actions: Actions, onDone: () -> Unit, onBack: () -> Unit) {
    val words = timeWords()
    val doing = rememberDoing()
    val window = remember { SettingsWindow() }
    val now by rememberNow()
    val office = (load.state as? Load.Ok)?.value
    val scanning = stringResource(R.string.jellyfin_scanning)
    val restarting = stringResource(R.string.jellyfin_restarting)
    @Composable
    fun ago(at: Long): String = western(DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString())
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.jellyfin_title), onBack)
        Column(Modifier.widthIn(max = 720.dp).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 32.dp + LocalFoot.current)) {
            if (load.state is Load.Fail) ErrorBox(load.state.message, load.reload)
            if (office != null) {
                Note(listOf(words.name(office.name), words.name("Jellyfin ${office.version}")).joinToString(DOT))
                Note(stringResource(R.string.jellyfin_holds, office.films.toString(), office.series.toString(), office.episodes.toString()))
                if (office.waitsForRestart) Note(stringResource(R.string.jellyfin_waits))
            }
            DoingNote(doing)
            SetGroup {
                SetRow(stringResource(R.string.jellyfin_scan), stringResource(R.string.jellyfin_scan_hint), LibraryIcons.Refresh, initial = television()) { doing.run(scanning, onDone) { desk.scan() } }
                if (office?.mayRestart == true) SetRow(stringResource(R.string.jellyfin_restart), stringResource(R.string.jellyfin_restart_hint), PlayerIcons.Reset) {
                    window.open { RestartWindow(bustle?.watchers.orEmpty().size, window::close) { window.close(); doing.run(restarting) { desk.restart() } } }
                }
            }
            val watchers = bustle?.watchers
            if (watchers != null) SetGroup(stringResource(R.string.jellyfin_watchers)) {
                if (watchers.isEmpty()) Note(stringResource(R.string.jellyfin_no_watchers))
                watchers.forEach { one ->
                    val title = listOfNotNull(one.item.seriesName, one.item.episodeLabel, one.item.name).joinToString(DOT, transform = words::name)
                    val at = one.item.runtimeMs?.takeIf { it > 0 }?.let { "\u2066${PlaybackRules.formatTime(one.positionMs)} / ${PlaybackRules.formatTime(it)}\u2069" }
                    val how = if (one.paused) stringResource(R.string.jellyfin_paused) else if (one.converted) stringResource(R.string.jellyfin_converted) else null
                    SetRow(stringResource(R.string.jellyfin_watches, words.name(one.user), words.name(one.device)), listOfNotNull(title, at, how).joinToString(DOT), PlayerIcons.Play) { actions.go(Route.Remote(one.id, one.device)) }
                }
            }
            if (bustle != null) SetGroup(stringResource(R.string.jellyfin_chores), stringResource(R.string.jellyfin_chores_note)) {
                bustle.chores.forEach { chore ->
                    val state = when {
                        chore.running -> chore.percent?.let { stringResource(R.string.jellyfin_running_at, "\u2066$it%\u2069") } ?: stringResource(R.string.jellyfin_running)
                        chore.last == null -> stringResource(R.string.jellyfin_never)
                        chore.failed -> stringResource(R.string.jellyfin_failed, ago(chore.last!!))
                        else -> ago(chore.last!!)
                    }
                    SetRow(words.name(chore.name), state, icon = if (chore.running) PlayerIcons.Pause else null, lit = chore.running) { window.open { ChoreWindow(chore, window::close) { window.close(); doing.run(after = onDone) { if (chore.running) desk.stop(chore) else desk.start(chore) } } } }
                }
            }
            if (happenings.isNotEmpty()) SetGroup(stringResource(R.string.jellyfin_happenings)) { happenings.forEach { SetFact(words.name(it.name), listOfNotNull(ago(it.at), it.detail?.let(words::name)).joinToString(DOT)) } }
        }
    }
    window.Show()
}

@Composable
private fun RestartWindow(watching: Int, onDismiss: () -> Unit, onRestart: () -> Unit) = PlateDialog(onDismiss) {
    val warning = if (watching > 0) stringResource(R.string.jellyfin_restart_watched) else null
    Confirm(stringResource(R.string.jellyfin_restart), stringResource(R.string.jellyfin_restart_text), warning, stringResource(R.string.jellyfin_restart_yes), ready = true, onCancel = onDismiss, onConfirm = onRestart)
}

/** What a task of the server does, in the server's own words, and the way to run or stop it. */
@Composable
private fun ChoreWindow(chore: Chore, onDismiss: () -> Unit, onTurn: () -> Unit) = PlateDialog(onDismiss) {
    Plate(chore.name, chore.detail, foot = { TextAction(stringResource(if (chore.running) R.string.jellyfin_stop else R.string.jellyfin_run), onTurn, Modifier.fillMaxWidth(), initial = true, solid = true) }) {}
}
