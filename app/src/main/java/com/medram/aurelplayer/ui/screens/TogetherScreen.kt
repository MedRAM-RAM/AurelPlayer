package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.medram.aurelplayer.PlayerActivity
import com.medram.aurelplayer.R
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Party
import com.medram.aurelplayer.core.PartyState
import com.medram.aurelplayer.core.Rights
import com.medram.aurelplayer.core.appsShareOneDevice
import com.medram.aurelplayer.core.rights
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.R as PlayerR
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.looks.LongEntry
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What can be done about groups from where one stands: a page of the app, or the player. */
internal class TogetherState(
    /** The group this device is in. */
    val party: Party?,
    /** Whether that group watches something this device could go back to. */
    val underWay: Boolean,
    /** The groups that are open, with what this account may do. */
    val groups: Loaded<Pair<List<Party>, Rights>>,
    val busy: Boolean,
    val note: String?,
    /** The server takes all apps for one device, so none can be in a group. */
    val shared: Boolean = false,
    val onOpen: () -> Unit,
    val onJoin: (Party) -> Unit,
    val onLeave: () -> Unit,
    val onReturn: (() -> Unit)?,
)

/** The state of the groups, asked again every few seconds while someone looks. [open] starts a group under a name. */
@Composable
internal fun rememberTogether(onReturn: (() -> Unit)?, onDone: () -> Unit = {}, open: suspend (String) -> Unit): TogetherState {
    val app = LocalContext.current.app
    val together = app.together
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current
    val party by together.party.collectAsState()
    val programme by together.programme.collectAsState()
    val aside by together.aside.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val refused = stringResource(R.string.menu_failed)
    val name = stringResource(R.string.together_name, app.client.session?.userName.orEmpty())
    val shared by produceState(false) { value = app.client.appsShareOneDevice() }
    val inside = party != null
    val groups by produceState<Load<Pair<List<Party>, Rights>>>(Load.Loading, tick, inside) {
        if (inside) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var rights: Rights? = null
            while (true) {
                try {
                    val may = rights ?: app.client.rights().also { rights = it }
                    value = Load.Ok((if (may.joinGroups) together.groups() else emptyList()) to may)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One answer that got lost is no reason to take the list away.
                    if (value !is Load.Ok) value = Load.Fail(e.message ?: e.javaClass.simpleName)
                }
                delay(4_000)
            }
        }
    }
    fun run(done: () -> Unit = {}, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        note = null
        scope.launch {
            if (attempt(block)) done() else note = refused
            busy = false
        }
    }
    return TogetherState(
        party, programme?.now != null, Loaded(groups) { tick++ }, busy, note, shared,
        onOpen = { run(onDone) { open(name) } },
        onJoin = { run(onDone) { together.join(it.id) } },
        onLeave = { run(onDone) { together.leave() } },
        onReturn = onReturn?.takeIf { programme?.now != null && (aside || PlayerActivity.live != null) },
    )
}

/** Watching the same title at the same moment, each on a device of their own. */
@Composable
fun TogetherScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val together = ctx.app.together
    val now = rememberTogether(onReturn = { if (!PlayerActivity.raise(ctx)) together.comeBack() }) { together.open(it) }
    TogetherContent(now, onBack)
}

@Composable
internal fun TogetherContent(now: TogetherState, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(now.party?.name?.let { timeWords().name(it) } ?: stringResource(R.string.together), onBack)
        Column(Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 4.dp).padding(bottom = LocalFoot.current)) {
            Text(
                describe(now), Modifier.padding(horizontal = 14.dp).padding(bottom = 14.dp),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp), color = Aurel.muted,
            )
            Groups(now)
        }
    }
}

/** The same as a small window over the player. */
@Composable
internal fun TogetherPlate(now: TogetherState) = Plate(now.party?.name?.let { timeWords().name(it) } ?: stringResource(R.string.together), describe(now)) { Groups(now) }

@Composable
private fun describe(now: TogetherState): String {
    val party = now.party
    val may = (now.groups.state as? Load.Ok)?.value?.second
    return listOfNotNull(
        when {
            party != null -> listOfNotNull(names(party), if (now.underWay) null else stringResource(R.string.together_choose)).joinToString("\n")
            now.shared -> stringResource(R.string.together_old_server)
            may != null && !may.joinGroups -> stringResource(R.string.together_forbidden)
            else -> stringResource(R.string.together_hint)
        },
        now.note,
    ).joinToString("\n")
}

@Composable
private fun names(party: Party): String {
    val words = timeWords()
    return party.people.map(words::name).joinToString(stringResource(PlayerR.string.player_names))
}

@Composable
private fun Groups(now: TogetherState) {
    val tv = television()
    val ready = !now.busy
    if (now.party != null) {
        val back = now.onReturn
        if (back != null) LongEntry(stringResource(R.string.together_return), null, PlayerIcons.Play, initial = tv, ready = ready, onClick = back)
        LongEntry(stringResource(R.string.together_leave), stringResource(R.string.together_leave_hint), PlayerIcons.Close, initial = tv && back == null, ready = ready, onClick = now.onLeave)
        return
    }
    if (now.shared) return
    when (val state = now.groups.state) {
        Load.Loading -> repeat(2) { Skeleton(Modifier.padding(horizontal = 14.dp, vertical = 12.dp).fillMaxWidth(0.6f).height(32.dp)) }
        is Load.Fail -> ErrorBox(state.message, now.groups.reload)
        is Load.Ok -> {
            val (groups, may) = state.value
            val words = timeWords()
            groups.forEachIndexed { i, it ->
                val watching = stringResource(R.string.together_watching).takeIf { _ -> it.state == PartyState.PLAYING }
                LongEntry(words.name(it.name), listOfNotNull(names(it), watching).joinToString(" · "), PlayerIcons.People, initial = tv && i == 0, ready = ready) { now.onJoin(it) }
            }
            if (may.openGroups) LongEntry(stringResource(R.string.together_new), stringResource(R.string.together_new_hint), PlayerIcons.Plus, initial = tv && groups.isEmpty(), ready = ready, onClick = now.onOpen)
        }
    }
}
