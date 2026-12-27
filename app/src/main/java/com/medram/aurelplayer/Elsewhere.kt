package com.medram.aurelplayer

import android.os.SystemClock
import com.medram.aurelplayer.core.Device
import com.medram.aurelplayer.core.DeviceKind
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.NowPlaying
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.cast.Casting
import com.medram.aurelplayer.core.cast.Screen
import com.medram.aurelplayer.core.cast.Screens
import com.medram.aurelplayer.core.device
import com.medram.aurelplayer.core.devices
import com.medram.aurelplayer.core.send
import com.medram.aurelplayer.ui.looks.attempt
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** What is known of the device that is steered: nothing yet, what it told, or that it has left. */
enum class Contact { WAITING, HERE, GONE }

/** [device] as it was at [at], on the clock that runs while this device sleeps too. */
class Seen(val device: Device, val contact: Contact = Contact.HERE, private val at: Long = SystemClock.elapsedRealtime()) {
    /** Where it is by now: a film goes on between two answers. */
    fun positionMs(now: Long = SystemClock.elapsedRealtime()): Long {
        val playing = device.playing ?: return 0
        val end = playing.item.runtimeMs?.takeIf { it > 0 } ?: Long.MAX_VALUE
        return (playing.positionMs + if (playing.paused) 0 else now - at).coerceIn(0, end)
    }

    /** As it will be once it has done [order]. */
    fun after(order: Order, now: Long = SystemClock.elapsedRealtime()): Seen {
        val playing = device.playing?.copy(positionMs = positionMs(now)) ?: return this
        val next = when (order) {
            Order.Pause -> playing.copy(paused = true)
            Order.Resume -> playing.copy(paused = false)
            Order.Toggle -> playing.copy(paused = !playing.paused)
            Order.Stop -> null
            is Order.Seek -> playing.copy(positionMs = order.positionMs, segment = null)
            is Order.Volume -> playing.copy(volume = order.percent, muted = order.percent == 0)
            is Order.Mute -> playing.copy(muted = order.on ?: !playing.muted)
            is Order.Audio -> playing.copy(audio = order.index)
            is Order.Subtitle -> playing.copy(subtitle = order.index.takeIf { it >= 0 })
            is Order.Burn -> playing.copy(burned = order.on)
            else -> playing
        }
        return Seen(device.copy(playing = next), contact, now)
    }
}

/** After an order the server still tells the old state for a moment. */
private const val HOLD_MS = 1_500L
private const val OPENING_MS = 8_000L

/** How often a phone in use asks whether something has begun elsewhere. */
private const val LOOK_MS = 8_000L

/** The device that plays for this one, asked again and again while the app is on screen. */
class Elsewhere(
    private val client: JellyfinClient, private val shown: StateFlow<Boolean>, private val scope: CoroutineScope, private val television: Boolean,
    /** The screens without the app, which this device itself has to look after. */
    private val screens: Screens? = null, private val casting: Casting? = null,
) {
    private val chosen = MutableStateFlow<String?>(null)
    private val _target = MutableStateFlow<Device?>(null)
    val target: StateFlow<Device?> = _target.asStateFlow()

    internal val link = TvLink(client, scope, television).also { it.lost = { disconnect() } }
    private val switching = kotlinx.coroutines.sync.Mutex()
    private var startedHere: String? = null
    private var destinationGeneration = 0L

    private suspend fun releasePrevious(next: String?) {
        if (_target.value?.id == next && next != null) return
        destinationGeneration++
        val old = startedHere
        val active = casting?.now?.value?.device?.id
        if (active != null && active != next) casting?.end()
        if (old != null && old != next && active != old && _seen.value?.device?.id == old &&
            _seen.value?.device?.playing != null && !old.startsWith("cast:") && !old.startsWith("dlna:")) {
            client.send(old, Order.Stop)
        }
        startedHere = null
        link.detach()
        _target.value = null
        if (chosen.value != null && chosen.value != next) leave()
    }

    suspend fun connect(device: Device) = switching.withLock {
        releasePrevious(device.id)
        check(device)
        if (!television && device.linkable()) link.attach(device)
        _target.value = device
    }

    suspend fun check(device: Device) {
        if (casting?.now?.value?.device?.id == device.id) return
        val screen = screens?.find(device.id)
        if (screen != null) {
            (casting ?: throw java.io.IOException("Casting unavailable")).connect(screen)
        } else {
            if (client.device(device.id) == null) throw java.io.IOException("Device is no longer available")
        }
    }

    fun disconnect() {
        val old = _target.value
        scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            switching.withLock {
                if (_target.value != old) return@withLock
                try { releasePrevious(null) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    link.detach()
                    startedHere = null
                    _target.value = null
                    leave()
                    _refused.value = true
                }
            }
        }
    }

    private val _seen = MutableStateFlow<Seen?>(null)
    val seen: StateFlow<Seen?> = _seen.asStateFlow()

    /** How many pages show the device: they want to know more often. */
    private var pages = 0
    private val hurry = Channel<Unit>(Channel.CONFLATED)
    private var holdUntil = 0L

    private class Asked(val device: String, val order: Order, val before: Seen, val generation: Long)

    /** Orders leave one after the other, or two quick presses could arrive the wrong way round. */
    private val outbox = Channel<Asked>(Channel.UNLIMITED)
    private val _refused = MutableStateFlow(false)

    /** The last order did not reach the device. */
    val refused: StateFlow<Boolean> = _refused.asStateFlow()

    /** The title a device was told to open, until it says so itself. */
    private var opening: UUID? = null
    private var dismissed: Pair<String, UUID?>? = null

    fun start() {
        scope.launch { for (asked in outbox) switching.withLock { if (asked.generation == destinationGeneration) deliver(asked) } }
        scope.launch { combine(chosen, shown) { id, on -> id.takeIf { on } }.distinctUntilChanged().collectLatest { if (it != null) watch(it) } }
        // What the television plays shows up on the phone, whichever of the two was picked up first.
        if (!television) scope.launch {
            shown.collectLatest { on ->
                if (!on) return@collectLatest
                delay(1_200)
                while (true) {
                    val own = casting?.now?.value?.device?.takeIf { it.id to it.playing?.item?.id != dismissed }
                    if (chosen.value == null && own != null) follow(own)
                    else if (chosen.value == null && client.session != null && client.online.value) attempt {
                        client.devices().firstOrNull { it.playing != null && it.user == client.session?.userName && it.id to it.playing?.item?.id != dismissed }?.let(::follow)
                    }
                    delay(LOOK_MS)
                }
            }
        }
    }

    /** How a device is now; null when it has left. */
    private suspend fun look(id: String): Seen? {
        casting?.now?.value?.takeIf { it.device.id == id }?.let { return Seen(it.device, if (it.opening) Contact.WAITING else Contact.HERE) }
        return (screens?.find(id)?.device ?: client.device(id))?.let { Seen(it) }
    }

    private suspend fun watch(id: String) {
        var idle = 0
        while (true) {
            var now: Seen? = null
            val answered = attempt { now = look(id) }
            val device = now?.device
            val held = SystemClock.elapsedRealtime() < holdUntil && (opening == null || device?.playing?.item?.id != opening)
            if (answered && !held) {
                opening = null
                val last = _seen.value
                _seen.value = now ?: last?.let { Seen(it.device.copy(playing = null), Contact.GONE) }
                idle = if (device?.playing == null) idle + 1 else 0
            }
            if (pages == 0 && idle >= 4) return leave()
            withTimeoutOrNull(if (pages > 0) 2_000 else 5_000) { hurry.receive() }
        }
    }

    fun follow(device: Device) {
        if (chosen.value == device.id) return
        _refused.value = false
        _seen.value = Seen(device)
        chosen.value = device.id
    }

    /** Follows the device a page was opened for; the page knows it by name only. */
    fun follow(id: String, name: String) {
        if (chosen.value == id) return
        _refused.value = false
        _seen.value = Seen(Device(id, name, "", DeviceKind.PHONE), Contact.WAITING)
        chosen.value = id
    }

    /** Lets go of the device, which plays on. */
    fun leave() {
        _seen.value?.device?.let { dismissed = it.id to it.playing?.item?.id }
        _seen.value = null
        chosen.value = null
    }

    fun open() { pages++; hurry.trySend(Unit) }

    fun close() { pages-- }

    /** Plays [item], or what [order] names for it, on [device] and stays with it. */
    suspend fun play(device: Device, item: Item, order: Order.Play, compatible: Boolean = false) = switching.withLock {
        releasePrevious(device.id)
        val screen = screens?.find(device.id)
        if (screen != null && casting != null) {
            show(casting, screen, item, order, compatible)
            _target.value = device
            return@withLock
        }
        if (!television && device.linkable()) link.attach(device)
        val track = order.picks.subtitle
        val clock = order.picks.timing
        if (!link.controls(device.id) && com.medram.aurelplayer.core.Ability.CAPTION_CLOCK in device.can && track != null && track >= 0 && clock != null) {
            // Older clients only understand the standard Play message.
            try {
                withTimeoutOrNull(2000) { client.send(device.id, Order.Subtitle(track, item.id, clock)) }
            } catch (_: java.io.IOException) { /* The receiver can still play without a timing correction. */ }
        }
        if (link.controls(device.id)) link.command(device.id, order) else client.send(device.id, order)
        startedHere = device.id
        _target.value = device
        opening = item.id
        holdUntil = SystemClock.elapsedRealtime() + OPENING_MS
        _seen.value = Seen(device.copy(playing = NowPlaying(item, order.positionMs ?: 0, paused = true)), Contact.WAITING)
        chosen.value = device.id
    }

    /** Comes back once the film runs. Whoever does not wait for that may go: the screen opens all the same. */
    private suspend fun show(casting: Casting, screen: Screen, item: Item, order: Order.Play, compatible: Boolean) = scope.async {
        runCatching {
            opening = null
            holdUntil = 0
            _refused.value = false
            _seen.value = Seen(screen.device.copy(playing = NowPlaying(item, order.positionMs ?: 0, paused = true)), Contact.WAITING)
            chosen.value = screen.id
            casting.play(screen, item, order, compatible)
            hurry.trySend(Unit)
            Unit
        }.onFailure { if (it !is CancellationException && chosen.value == screen.id) leave() }
    }.await().getOrThrow()

    /** Asks the device for [order] and shows the outcome before it tells. */
    fun send(order: Order) {
        val last = _seen.value ?: return
        if (order !is Order.Key) {
            _seen.value = last.after(order)
            holdUntil = SystemClock.elapsedRealtime() + HOLD_MS
        }
        outbox.trySend(Asked(last.device.id, order, last, destinationGeneration))
    }

    private suspend fun deliver(asked: Asked) {
        val done = try {
            if (casting?.now?.value?.device?.id == asked.device) casting.send(asked.order) else if (link.controls(asked.device)) link.command(asked.device, asked.order)
            else client.send(asked.device, asked.order)
            true
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { e.castReason(); false }
        _refused.value = !done
        if (!done) {
            holdUntil = 0
            if (_seen.value?.device?.id == asked.device) _seen.value = asked.before
        }
        scope.launch { delay(HOLD_MS); hurry.trySend(Unit) }
    }

    /** One step louder or quieter. */
    fun step(up: Boolean) {
        val volume = _seen.value?.device?.playing?.volume
        send(if (volume == null) Order.VolumeStep(up) else Order.Volume((volume + if (up) 5 else -5).coerceIn(0, 100)))
    }
}

internal fun Throwable.castReason(): Int {
    android.util.Log.w("AurelCast", "Playback failed: ${javaClass.simpleName}")
    return when (this) {
        is com.medram.aurelplayer.core.cast.CannotShow -> R.string.cast_refused
        is com.medram.aurelplayer.core.cast.ServerUnreachable -> R.string.cast_server
        else -> R.string.cast_unreachable
    }
}
