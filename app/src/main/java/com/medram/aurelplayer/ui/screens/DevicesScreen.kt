package com.medram.aurelplayer.ui.screens

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Device
import com.medram.aurelplayer.core.DeviceKind
import com.medram.aurelplayer.core.appsShareOneDevice
import com.medram.aurelplayer.core.devices
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.looks.Ink
import com.medram.aurelplayer.ui.looks.LongEntry
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The other devices that are open right now; each leads to its remote control. */
@Composable
fun DevicesScreen(actions: Actions, onBack: () -> Unit) = DevicesContent(rememberDevices(), { actions.go(Route.Remote(it.id, it.name)) }, onBack)

/** The other devices, asked again every few seconds while someone looks, and the screens on the network behind them. */
@Composable
internal fun rememberDevices(): Loaded<List<Device>> {
    val app = LocalContext.current.app
    val client = app.client
    val lifecycle = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    val state by produceState<Load<List<Device>>>(Load.Loading, tick) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    // What somebody else watches is theirs: their device shows once it is free.
                    value = Load.Ok(client.devices().filter { it.playing == null || it.user == null || it.user == client.session?.userName })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One answer that got lost is no reason to take the list away.
                    if (value !is Load.Ok) value = Load.Fail(app.getString(R.string.cast_server))
                }
                delay(4_000)
            }
        }
    }
    // The question whether the app may use the network lies over the page: once it is answered the search begins anew.
    val screens by produceState(emptyList<Device>()) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { app.screens.look().collect { all -> value = all.map { it.device } } }
    }
    val searched by produceState(false) {
        delay(SEARCH_MS)
        value = true
    }
    val showing by app.casting.now.collectAsState()
    val places = remember { ArrayList<String>() }
    val near = (listOfNotNull(showing?.device) + screens).distinctBy { it.id }
    return Loaded(gather(state, near, searched, places)) { tick++ }
}

/** Until then an empty list says nothing yet. */
private const val SEARCH_MS = 4_000L

/** One list of all of them. Whatever comes later stands further down, so that nothing moves away under a finger. */
internal fun gather(server: Load<List<Device>>, near: List<Device>, searched: Boolean, places: MutableList<String>): Load<List<Device>> {
    val all = (server as? Load.Ok)?.value.orEmpty().sortedBy { if (it.kind == DeviceKind.TV && it.app.contains("Aurel", ignoreCase = true)) 0 else 1 } + near
    if (all.isEmpty()) return if (server is Load.Ok && !searched) Load.Loading else server
    all.forEach { if (it.id !in places) places += it.id }
    return Load.Ok(all.sortedWith(compareBy({ if (it.kind == DeviceKind.TV && it.app.contains("Aurel", ignoreCase = true)) 0 else 1 }, { places.indexOf(it.id) })))
}

private const val LAN_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

/** Newer systems ask before an app may look for screens in the home network. */
@Composable
private fun AllowNetwork() {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(Build.VERSION.SDK_INT < 37 || ctx.checkSelfPermission(LAN_PERMISSION) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    if (!allowed) LongEntry(stringResource(R.string.login_allow_lan), stringResource(R.string.devices_allow_hint), LibraryIcons.TV) { ask.launch(LAN_PERMISSION) }
}

@Composable
internal fun DevicesContent(devices: Loaded<List<Device>>, onOpen: (Device) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.devices), onBack)
        when (val state = devices.state) {
            Load.Loading -> Waiting()
            is Load.Fail -> ErrorBox(state.message, devices.reload)
            is Load.Ok -> if (state.value.isEmpty()) Column {
                NoDevices(Modifier.padding(horizontal = 16.dp, vertical = 24.dp))
                AllowNetwork()
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp + com.medram.aurelplayer.ui.LocalFoot.current)) {
                    itemsIndexed(state.value, key = { _, it -> it.id }) { i, it -> DeviceRow(it, initial = i == 0) { onOpen(it) } }
                    item(key = "allow") { AllowNetwork() }
                }
            }
        }
    }
}

@Composable
private fun Waiting() = Column(Modifier.padding(vertical = 8.dp)) {
    repeat(2) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth(0.7f).heightIn(min = 44.dp)) }
}

@Composable
private fun NoDevices(modifier: Modifier = Modifier) {
    val client = LocalContext.current.app.client
    val shared by produceState(false) { value = client.appsShareOneDevice() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.devices_none), style = MaterialTheme.typography.titleMedium, color = Aurel.text)
        Text(stringResource(if (shared) R.string.devices_old_server else R.string.devices_none_hint), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp), color = Aurel.muted)
    }
}

internal val DeviceKind.icon: ImageVector get() = when (this) {
    DeviceKind.TV -> LibraryIcons.TV
    DeviceKind.PHONE -> LibraryIcons.Phone
    DeviceKind.BROWSER -> LibraryIcons.Globe
    DeviceKind.COMPUTER -> LibraryIcons.Computer
}

@Composable
private fun DeviceRow(device: Device, initial: Boolean = false, ready: Boolean = true, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    val ink = if (focused) Ink else Color.White
    val quiet = if (focused) Ink.copy(alpha = 0.74f) else Aurel.muted
    val words = timeWords()
    val me = LocalContext.current.app.client.session?.userName
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (focused) 1f else if (pressed) 0.14f else 0f))
            .tvFocus(initial = initial && television(), ring = false).clickable(touches, indication = null, role = Role.Button) { if (ready) onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val app = LocalContext.current.app
        val selected by app.elsewhere.target.collectAsState()
        val showing by app.casting.now.collectAsState()
        Icon(if (selected?.id == device.id || showing?.device?.id == device.id) PlayerIcons.CastConnected else PlayerIcons.Cast, null, tint = ink, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name, style = MaterialTheme.typography.bodyLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val plays = device.playing?.item?.let { stringResource(R.string.device_plays, words.name(it.seriesName ?: it.name)) }
            Text(
                listOfNotNull(plays, device.user?.takeIf { it != me }?.let(words::name), device.app.takeIf { plays == null && it != device.name }?.let(words::name)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The devices as a choice in a small window. While it is [busy] the one that was picked opens. */
@Composable
internal fun DevicePlate(note: String?, busy: Boolean, devices: Loaded<List<Device>> = rememberDevices(), initial: Device? = null, recovery: Boolean = note != null, onPick: (Device, Boolean) -> Unit) {
    var picked by remember { mutableStateOf(initial) }
    val words = timeWords()
    Plate(stringResource(R.string.menu_elsewhere), if (busy) picked?.let { stringResource(R.string.elsewhere_opening, words.name(it.name)) } else note) {
        if (!busy && recovery) picked?.let { last ->
            val compatible = note == stringResource(R.string.cast_refused)
            LongEntry(stringResource(if (compatible) R.string.cast_try else R.string.retry), null, PlayerIcons.Cast) { onPick(last, compatible) }
            Text(stringResource(R.string.cast_pick), Modifier.padding(horizontal = 14.dp))
        }
        when (val state = devices.state) {
            Load.Loading -> Waiting()
            is Load.Fail -> ErrorBox(state.message, devices.reload)
            is Load.Ok -> if (state.value.isEmpty()) NoDevices(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) else {
                state.value.forEachIndexed { i, it -> key(it.id) { DeviceRow(it, initial = i == 0, ready = !busy) { picked = it; onPick(it, false) } } }
            }
        }
        AllowNetwork()
    }
}

/** Selects a playback destination independently of the title currently open. */
@Composable
internal fun CastChoice(onDismiss: () -> Unit) {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    val target by app.elsewhere.target.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val connected = stringResource(R.string.cast_connected, target?.name.orEmpty())
    val failed = stringResource(R.string.cast_failed)
    val timeout = stringResource(R.string.cast_timeout)
    val network = stringResource(R.string.cast_network)
    fun reason(e: Exception): String {
        android.util.Log.w("AurelCast", "Device probe failed: ${e.javaClass.simpleName}")
        return if (e is java.net.SocketTimeoutException) timeout else network
    }
    LaunchedEffect(target?.id) {
        val device = target ?: return@LaunchedEffect
        var misses = 0
        while (true) {
            delay(10_000)
            try { app.elsewhere.check(device); misses = 0 }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (++misses < 3) continue
                if (app.elsewhere.target.value?.id == device.id) {
                    app.elsewhere.disconnect()
                    error = "$failed: ${reason(e)}"
                }
                break
            }
        }
    }
    PlateDialog(onDismiss) {
        Column {
            DevicePlate(error ?: connected.takeIf { target != null }, busy, recovery = error != null) { device, _ ->
                busy = true
                error = null
                scope.launch {
                    try { app.elsewhere.connect(device); onDismiss() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { error = "$failed: ${reason(e)}" }
                    finally { busy = false }
                }
            }
            if (target != null) LongEntry(stringResource(R.string.cast_disconnect), null, PlayerIcons.Close) { app.elsewhere.disconnect() }
        }
    }
}
