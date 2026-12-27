package com.medram.aurelplayer

import android.os.SystemClock
import com.medram.aurelplayer.core.*
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

internal fun Device.linkable() = kind == DeviceKind.TV && Ability.TV_LINK in can

/** Messages travel through the existing authenticated Jellyfin session, never a public LAN listener. */
internal class TvLink(private val client: JellyfinClient, private val scope: CoroutineScope, private val tv: Boolean) {
    private val subscribers = mutableMapOf<String, Pair<String, Long>>()
    fun resetPeers() { subscribers.clear(); received.clear() }
    private fun prune() { subscribers.entries.removeAll { it.value.second < SystemClock.elapsedRealtime() } }
    private var field = ""
    private var editor: ((String) -> Unit)? = null
    private var nonce = ""
    private var target = ""
    private var ready = CompletableDeferred<Boolean>()
    private var heartbeat: Job? = null
    private var answered = 0L
    private val serial = Mutex()
    val keyboard = MutableStateFlow("")
    var lost: () -> Unit = {}
    fun controls(id: String) = target == id && nonce.isNotEmpty() && ready.isCompleted

    private suspend fun emit(id: String, key: String, type: String, data: JSONObject = JSONObject()) {
        client.send(id, Order.Text(data.put("key", key).put("type", type).toString(), remote = true))
    }

    private fun notify(id: String, key: String, type: String, data: JSONObject = JSONObject()) {
        scope.launch {
            try { withTimeoutOrNull(4000) { emit(id, key, type, data) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* A missed heartbeat expires the lease. */ }
        }
    }

    suspend fun attach(device: Device) = serial.withLock {
        if (controls(device.id)) return@withLock
        check(target.isEmpty())
        val source = client.localSessionId() ?: throw IOException("Session unavailable")
        val key = UUID.randomUUID().toString()
        nonce = key
        target = device.id
        ready = CompletableDeferred()
        try {
            emit(target, key, "claim", JSONObject().put("reply", source))
            if (!(withTimeoutOrNull(6000) { ready.await() } ?: throw IOException("TV unreachable"))) throw IOException("TV unavailable")
            heartbeat = scope.launch {
                while (isActive && nonce == key) {
                    delay(8000)
                    if (nonce != key) break
                    if (SystemClock.elapsedRealtime() - answered > 24000) { lost(); break }
                    notify(target, key, "ping")
                }
            }
        } catch (e: Exception) { detach(); throw e }
    }

    fun detach() {
        heartbeat?.cancel()
        if (nonce.isNotEmpty()) notify(target, nonce, "release")
        ready.cancel()
        nonce = ""
        target = ""
        keyboard.value = ""
    }

    fun focus(id: String, edit: (String) -> Unit) {
        field = id
        editor = edit
        announceField()
    }
    fun blur(id: String) {
        if (id.isEmpty() || field != id) return
        field = ""
        editor = null
        announceField()
    }

    private var revision = 0L
    private var latest = -1L
    private var sequence = 0L
    private val received = mutableMapOf<String, Long>()
    private fun announceField() {
        revision++
        received.clear()
        prune()
        subscribers.forEach { (key, peer) -> notify(peer.first, key, "field", JSONObject().put("id", field).put("rev", revision)) }
    }

    suspend fun write(id: String, value: String) {
        if (id.isNotEmpty() && id == keyboard.value && nonce.isNotEmpty())
            emit(target, nonce, "write", JSONObject().put("id", id).put("seq", ++sequence).put("text", value.take(4000)))
    }

    suspend fun command(id: String, order: Order) {
        if (!controls(id)) throw IOException("Remote disconnected")
        emit(id, nonce, "order", RemoteWire.encode(order))
    }

    fun receive(raw: String): Order? {
        if (raw.length > 32768) return null
        val msg = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val key = msg.optString("key")
        if (key.length != 36) return null
        val type = msg.optString("type")
        if (!tv) {
            if (key != nonce) return null
            when (type) {
                "ok", "field" -> {
                    answered = SystemClock.elapsedRealtime()
                    if (type == "ok" && ready.complete(true)) latest = -1
                    if (msg.optLong("rev", -1) > latest) {
                        latest = msg.optLong("rev")
                        keyboard.value = msg.optString("id")
                    }
                }
            }
        } else if (type == "claim") {
            val reply = msg.optString("reply")
            if (!reply.matches(Regex("[A-Za-z0-9_-]{1,128}"))) return null
            prune()
            if (subscribers.size >= 16) return null
            subscribers[key] = reply to (SystemClock.elapsedRealtime() + 30000)
            notify(reply, key, "ok", JSONObject().put("id", field).put("rev", revision))
        } else {
            prune()
            val phone = subscribers[key]?.first ?: return null
            when (type) {
                "ping" -> {
                    subscribers[key] = phone to (SystemClock.elapsedRealtime() + 30000)
                    notify(phone, key, "ok", JSONObject().put("id", field).put("rev", revision))
                }
                "release" -> subscribers.remove(key)
                "write" -> if (field.isNotEmpty() && msg.optString("id") == field) {
                    val seq = msg.optLong("seq", 0)
                    if (seq > (received[key] ?: -1L)) {
                        received[key] = seq
                        editor?.invoke(msg.optString("text").take(4000))
                    }
                }
                "order" -> return runCatching { RemoteWire.decode(msg) }.getOrNull()
            }
        }
        return null
    }
}
