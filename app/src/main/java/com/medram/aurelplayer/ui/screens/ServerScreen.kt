package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.ServerHere
import com.medram.aurelplayer.core.Yts
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Running
import com.medram.aurelplayer.core.ServerPart
import com.medram.aurelplayer.core.ServerStatus
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.looks.LongEntry
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.bytes
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The Aurel Server behind this library: its room, its services, and what it can do for this app. */
@Composable
fun ServerScreen(actions: Actions, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val aurel = ctx.app.aurel
    val lifecycle = LocalLifecycleOwner.current
    val host = rememberHost()
    val rules = (host as? Host.Aurel)?.rules == true
    var tick by remember { mutableIntStateOf(0) }
    val status by produceState<ServerStatus?>(null, rules, tick) {
        if (rules) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    value = aurel.status()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                delay(if (value?.parts?.any { it.running == Running.STARTING } == true) 3_000 else 15_000)
            }
        }
    }
    val server = if (Yts.isLink(ctx.app.client.session?.serverUrl.orEmpty())) ServerHere.Server.YTSTOR else ServerHere.Server.AUREL
    val app = remember { ctx.packageManager.getLaunchIntentForPackage(server.pkg) }
    ServerContent(host, status, actions, onOpen = app?.let { { runCatching { ctx.startActivity(it) }; Unit } }, onBack, server.title) { part -> aurel.start(part); tick++ }
}

/** [onOpen] opens Aurel Server itself where it is on this device. */
@Composable
internal fun ServerContent(host: Host, status: ServerStatus?, actions: Actions, onOpen: (() -> Unit)?, onBack: () -> Unit, title: String = "Aurel Server", onStart: suspend (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val words = timeWords()
    var starting by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val version = (host as? Host.Aurel)?.version ?: (host as? Host.Old)?.version
    // The remote lands on the first line there is.
    val tv = television()
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(title, onBack)
        Column(Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(bottom = 28.dp + LocalFoot.current)) {
            if (host is Host.Old) Quiet(stringResource(R.string.server_old_hint, words.name(host.version)))
            else if (version != null) Quiet(stringResource(R.string.server_version, words.name(version)))
            val asks = !tv && (host as? Host.Aurel)?.asks == true
            Column(Modifier.padding(horizontal = 2.dp, vertical = 8.dp)) {
                if (asks) LongEntry(stringResource(R.string.discover), stringResource(R.string.discover_hint), LibraryIcons.Compass) { actions.go(Route.Discover) }
                if (!tv && host is Host.Aurel) LongEntry(stringResource(R.string.requests), stringResource(R.string.requests_hint), LibraryIcons.Inbox) { actions.go(Route.Requests) }
                if (onOpen != null) LongEntry(stringResource(R.string.server_open), null, PlayerIcons.External, initial = tv, onClick = onOpen)
            }
            if (status == null) return@Column
            val free = status.free
            val total = status.total
            if (free != null && total != null && total > 0) {
                Quiet(stringResource(R.string.server_free, words.name(bytes(free)), words.name(bytes(total))))
                Way(1f - free.toFloat() / total, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            if (status.parts.isNotEmpty()) SectionTitle(stringResource(R.string.server_parts))
            Column(Modifier.padding(horizontal = 2.dp)) {
                status.parts.forEachIndexed { i, part ->
                    val wakes = part.running == Running.STARTING || starting == part.id
                    LongEntry(
                        stringResource(part.name), stringResource(if (wakes) R.string.server_starting else if (part.running == Running.ON) R.string.server_on else R.string.server_off), part.icon, initial = tv && onOpen == null && i == 0,
                    ) {
                        if (part.running != Running.OFF || starting != null) return@LongEntry
                        starting = part.id
                        note = null
                        scope.launch {
                            try {
                                onStart(part.id)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                note = ctx.getString(e.reason)
                            }
                            starting = null
                        }
                    }
                }
            }
            note?.let { Quiet(it) }
        }
    }
}

@Composable
private fun Quiet(text: String) = Text(text, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp), color = Aurel.muted)

private val ServerPart.name: Int
    get() = when (id) {
        "radarr" -> R.string.server_part_films
        "sonarr" -> R.string.server_part_series
        "prowlarr" -> R.string.server_part_sites
        else -> R.string.server_part_downloads
    }

private val ServerPart.icon: ImageVector
    get() = when (id) {
        "radarr" -> LibraryIcons.Film
        "sonarr" -> LibraryIcons.TV
        "prowlarr" -> PlayerIcons.Search
        else -> PlayerIcons.Download
    }
