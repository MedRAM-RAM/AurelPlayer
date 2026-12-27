package com.medram.aurelplayer.core.cast

import android.annotation.SuppressLint
import com.medram.aurelplayer.core.ItemKind
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/** One message of Chromecast's own protocol: who says what to whom, about what. */
internal data class CastMessage(val from: String, val to: String, val about: String, val text: String) {
    /** As a protocol buffer: version 0, the three names, "it is text", the text. */
    fun encode(): ByteArray = ByteArrayOutputStream().apply {
        write(0x08); write(0)
        listOf(0x12 to from, 0x1a to to, 0x22 to about).forEach { (tag, value) -> field(tag, value) }
        write(0x28); write(0)
        field(0x32, text)
    }.toByteArray()

    private fun ByteArrayOutputStream.field(tag: Int, value: String) {
        val bytes = value.toByteArray()
        write(tag)
        var n = bytes.size
        while (n > 0x7f) { write(n and 0x7f or 0x80); n = n ushr 7 }
        write(n)
        write(bytes)
    }

    companion object {
        fun decode(bytes: ByteArray): CastMessage {
            var at = 0
            fun number(): Long {
                var out = 0L
                var shift = 0
                while (true) {
                    if (at >= bytes.size || shift > 63) throw IOException("Broken message")
                    val b = bytes[at++].toInt()
                    out = out or ((b and 0x7f).toLong() shl shift)
                    if (b and 0x80 == 0) return out
                    shift += 7
                }
            }
            val texts = arrayOfNulls<String>(8)
            while (at < bytes.size) {
                val tag = number().toInt()
                when (tag and 7) {
                    0 -> number()
                    2 -> {
                        val size = number()
                        if (size < 0 || size > bytes.size - at) throw IOException("Broken message")
                        if (tag ushr 3 in 2..6) texts[tag ushr 3] = String(bytes, at, size.toInt())
                        at += size.toInt()
                    }
                    else -> throw IOException("Broken message")
                }
            }
            return CastMessage(texts[2].orEmpty(), texts[3].orEmpty(), texts[4].orEmpty(), texts[6].orEmpty())
        }
    }
}

/** The open line to a Chromecast. It has to say something every few seconds, or it counts as cut. */
private class CastLine(private val socket: Socket, scope: CoroutineScope, private val hear: (about: String, JSONObject) -> Unit) {
    private val numbers = AtomicInteger(1)
    private val waiting = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
    @Volatile var open = true
        private set
    private val work: List<Job>

    init {
        socket.soTimeout = SILENCE_MS
        val input = DataInputStream(socket.getInputStream().buffered())
        work = listOf(
            scope.launch(Dispatchers.IO) {
                try {
                    while (true) {
                        val size = input.readInt()
                        if (size !in 0..MOST) throw IOException("Broken message")
                        val m = CastMessage.decode(ByteArray(size).also(input::readFully))
                        take(m)
                    }
                } catch (_: Exception) {
                    close()
                }
            },
            scope.launch(Dispatchers.IO) {
                while (open) {
                    delay(BEAT_MS)
                    runCatching { say(RECEIVER, BEAT, JSONObject().put("type", "PING")) }.onFailure { close() }
                }
            },
        )
    }

    private fun take(m: CastMessage) {
        val o = runCatching { JSONObject(m.text) }.getOrNull() ?: return
        if (o.optString("type") == "PING") return say(m.from, BEAT, JSONObject().put("type", "PONG"))
        hear(m.about, if (o.optString("type") == "CLOSE") o.put("from", m.from) else o)
        waiting.remove(o.optInt("requestId"))?.complete(o)
    }

    fun say(to: String, about: String, what: JSONObject) {
        val bytes = CastMessage(ME, to, about, what.toString()).encode()
        val head = byteArrayOf((bytes.size ushr 24).toByte(), (bytes.size ushr 16).toByte(), (bytes.size ushr 8).toByte(), bytes.size.toByte())
        synchronized(socket) { socket.getOutputStream().apply { write(head + bytes); flush() } }
    }

    /** Asks for something and waits for the answer to it. */
    suspend fun ask(to: String, about: String, what: JSONObject, patienceMs: Long = 8_000): JSONObject {
        val number = numbers.getAndIncrement()
        val answer = CompletableDeferred<JSONObject>()
        waiting[number] = answer
        try {
            withContext(Dispatchers.IO) { say(to, about, what.put("requestId", number)) }
            if (!open) throw IOException("The line was cut")
            return withTimeoutOrNull(patienceMs) { answer.await() } ?: throw java.net.SocketTimeoutException("No answer")
        } finally {
            waiting.remove(number)
        }
    }

    fun close() {
        open = false
        // Saying goodbye goes over the network as well, which no screen of this device may wait for.
        thread(name = "cast goodbye") { runCatching { socket.close() } }
        waiting.values.forEach { it.completeExceptionally(IOException("The line was cut")) }
        work.forEach { it.cancel() }
    }

    private companion object {
        const val BEAT_MS = 5_000L
        const val SILENCE_MS = 20_000
        const val MOST = 1 shl 20
    }
}

private const val ME = "sender-0"
private const val RECEIVER = "receiver-0"
private const val CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
private const val BEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
private const val CONTROL = "urn:x-cast:com.google.cast.receiver"
private const val MEDIA = "urn:x-cast:com.google.cast.media"

/** Google's own player, which every Chromecast has. */
internal const val DEFAULT_RECEIVER = "CC1AD845"

/** Speaks to a Chromecast directly, without Google's services on this device. */
internal class Chromecast(private val connect: () -> Socket) : Beam {
    private val scope = CoroutineScope(Dispatchers.Default + Job())
    @Volatile private var line: CastLine? = null

    /** The player on the screen: its name on the line, and the number its app has. */
    private class Player(val at: String, val session: String)

    @Volatile private var player: Player? = null
    @Volatile private var volume: Int? = null
    @Volatile private var muted = false
    /** The number of the title that was sent, null while a new one is on its way. */
    @Volatile private var title: Int? = null
    @Volatile private var last = Told(Stage.WAITING)

    private suspend fun line(): CastLine = line?.takeIf { it.open } ?: withContext(Dispatchers.IO) {
        CastLine(connect(), scope, ::hear).also {
            line = it
            it.say(RECEIVER, CONNECTION, hello())
        }
    }

    private fun hello() = JSONObject().put("type", "CONNECT").put("origin", JSONObject())

    @Volatile private var recheck = false

    private fun hear(about: String, o: JSONObject) {
        when {
            about == CONTROL && o.optString("type") == "RECEIVER_STATUS" -> receiver(o)
            about == MEDIA && o.optString("type") == "MEDIA_STATUS" -> media(o)
            about == CONNECTION && o.optString("type") == "CLOSE" && o.optString("from") == player?.at -> recheck = true
        }
    }

    private fun receiver(o: JSONObject) {
        val status = o.optJSONObject("status") ?: return
        status.optJSONObject("volume")?.let {
            volume = if (it.has("level") && it.optString("controlType") != "fixed") Math.round(it.optDouble("level") * 100).toInt() else null
            muted = it.optBoolean("muted")
        }
        val mine = player ?: return
        if (running(o)?.session != mine.session) recheck = true
    }

    private fun running(o: JSONObject): Player? {
        val apps = o.optJSONObject("status")?.optJSONArray("applications") ?: return null
        return (0 until apps.length()).map(apps::getJSONObject).firstOrNull { it.optString("appId") == DEFAULT_RECEIVER }?.let { Player(it.getString("transportId"), it.getString("sessionId")) }
    }

    @Volatile private var replacedAt: Long? = null

    private fun media(o: JSONObject) {
        val all = o.optJSONArray("status") ?: return
        val mine = title ?: return
        val s = (0 until all.length()).map(all::getJSONObject).firstOrNull { it.optInt("mediaSessionId") == mine }
        // Once a title is over the screen has nothing more to say of it, and what it said last stands.
        if (s == null) {
            // During startup some receivers briefly have no media status while the first bytes arrive.
            if (all.length() == 0) return
            val now = System.nanoTime()
            val since = replacedAt ?: now.also { replacedAt = it }
            if (last.stage != Stage.ENDED && last.stage != Stage.FAILED) {
                last = last.copy(stage = if (now - since >= 10_000_000_000L) Stage.GONE else Stage.WAITING)
            }
            return
        }
        replacedAt = null
        val stage = when (s.optString("playerState")) {
            "PLAYING" -> Stage.PLAYING
            "PAUSED" -> Stage.PAUSED
            "IDLE" -> when (s.optString("idleReason")) {
                "FINISHED" -> Stage.ENDED
                "ERROR" -> Stage.FAILED
                "" -> Stage.WAITING
                else -> Stage.GONE
            }
            else -> Stage.WAITING
        }
        last = Told(stage, if (s.has("currentTime") && stage != Stage.ENDED) (s.optDouble("currentTime") * 1000).toLong() else last.positionMs)
    }

    /** Starts Google's player on the screen, unless it runs there. */
    private suspend fun open(): Player {
        val line = line()
        val now = player?.let { mine -> running(line.ask(RECEIVER, CONTROL, JSONObject().put("type", "GET_STATUS")))?.takeIf { it.session == mine.session } }
        if (now != null) return now
        val answer = line.ask(RECEIVER, CONTROL, JSONObject().put("type", "LAUNCH").put("appId", DEFAULT_RECEIVER), patienceMs = 20_000)
        if (answer.optString("type") == "LAUNCH_ERROR") throw CannotShow()
        // The first answer may come before the player does.
        val found = running(answer) ?: withTimeoutOrNull(15_000) {
            var it: Player? = null
            while (it == null) {
                delay(500)
                it = running(line.ask(RECEIVER, CONTROL, JSONObject().put("type", "GET_STATUS")))
            }
            it
        } ?: throw IOException("The screen did not open")
        withContext(Dispatchers.IO) { line.say(found.at, CONNECTION, hello()) }
        recheck = false
        player = found
        return found
    }

    override suspend fun probe() { line().ask(RECEIVER, CONTROL, JSONObject().put("type", "GET_STATUS")) }

    override suspend fun load(reel: Reel) {
        title = null
        replacedAt = null
        last = Told(Stage.WAITING, reel.startMs)
        val to = open()
        val answer = line().ask(to.at, MEDIA, order(reel).put("sessionId", to.session), patienceMs = 40_000)
        val s = answer.optJSONArray("status")?.optJSONObject(0)
        if (answer.optString("type") != "MEDIA_STATUS" || s == null) {
            last = Told(Stage.FAILED)
            return
        }
        title = s.getInt("mediaSessionId")
        media(answer)
    }

    override suspend fun told(): Told {
        if (last.stage != Stage.ENDED && last.stage != Stage.FAILED) {
            val was = player ?: return last.copy(stage = Stage.GONE)
            if (recheck || line?.open != true) {
                // The line was cut. The film goes on without it, so it is picked up where it is.
                val now = running(line().ask(RECEIVER, CONTROL, JSONObject().put("type", "GET_STATUS")))
                if (now?.session != was.session) {
                    recheck = true
                    val at = System.nanoTime()
                    val since = replacedAt ?: at.also { replacedAt = it }
                    return last.copy(stage = if (at - since >= 10_000_000_000L) Stage.GONE else Stage.WAITING)
                }
                recheck = false
                replacedAt = null
                withContext(Dispatchers.IO) { line().say(was.at, CONNECTION, hello()) }
            }
            line().ask(was.at, MEDIA, JSONObject().put("type", "GET_STATUS"))
        }
        return last.copy(volume = volume, muted = muted)
    }

    private suspend fun order(type: String, more: JSONObject.() -> Unit = {}) {
        val answer = line().ask((player ?: return).at, MEDIA, JSONObject().put("type", type).put("mediaSessionId", title ?: return).apply(more))
        if (answer.optString("type") != "MEDIA_STATUS") throw IOException("The screen refused")
    }

    override suspend fun play() = order("PLAY")
    override suspend fun pause() = order("PAUSE")
    override suspend fun seek(positionMs: Long) = order("SEEK") { put("currentTime", positionMs / 1000.0) }

    /** Leaves the screen as it was before, with Google's player closed. */
    override suspend fun stop() {
        val mine = player ?: return
        line().ask(RECEIVER, CONTROL, JSONObject().put("type", "STOP").put("sessionId", mine.session))
    }

    private suspend fun sound(what: JSONObject) {
        line().ask(RECEIVER, CONTROL, JSONObject().put("type", "SET_VOLUME").put("volume", what))
    }

    override suspend fun volume(percent: Int) = sound(JSONObject().put("level", percent.coerceIn(0, 100) / 100.0))
    override suspend fun mute(on: Boolean) = sound(JSONObject().put("muted", on))

    override suspend fun lines(index: Int?): Boolean {
        if (title == null || player == null) throw IOException("No active media session")
        order("EDIT_TRACKS_INFO") { put("activeTrackIds", JSONArray(listOfNotNull(index?.let(::track)))) }
        return true
    }

    override fun close() {
        line?.close()
        scope.cancel()
    }

    companion object {
        /** The numbers of tracks begin at one there. */
        internal fun track(index: Int) = index + 1

        internal fun order(reel: Reel): JSONObject {
            val item = reel.item
            val about = JSONObject().put("title", reel.title)
            if (item.kind == ItemKind.EPISODE) {
                about.put("metadataType", 2).put("seriesTitle", item.seriesName ?: reel.title).put("title", item.name)
                item.parentIndex?.let { about.put("season", it) }
                item.index?.let { about.put("episode", it) }
            } else about.put("metadataType", 1).putOpt("subtitle", reel.detail)
            reel.picture?.let { about.put("images", JSONArray().put(JSONObject().put("url", it))) }
            val media = JSONObject().put("contentId", reel.url).put("contentType", reel.mime).put("streamType", "BUFFERED").put("metadata", about)
            if (reel.durationMs > 0) media.put("duration", reel.durationMs / 1000.0)
            when (reel.pieces) {
                Pieces.TS -> media.put("hlsSegmentFormat", "ts").put("hlsVideoSegmentFormat", "mpeg2_ts")
                Pieces.MP4 -> media.put("hlsSegmentFormat", "fmp4").put("hlsVideoSegmentFormat", "fmp4")
                null -> Unit
            }
            if (reel.lines.isNotEmpty()) media.put("tracks", JSONArray(reel.lines.map {
                JSONObject().put("trackId", track(it.index)).put("type", "TEXT").put("subtype", "SUBTITLES").put("trackContentId", it.url).put("trackContentType", "text/vtt")
                    .put("name", it.title).put("language", it.language ?: "und")
            })).put("textTrackStyle", JSONObject().put("backgroundColor", "#00000000").put("foregroundColor", "#FFFFFFFF").put("edgeType", "OUTLINE").put("edgeColor", "#000000FF").put("fontScale", 1.1))
            return JSONObject().put("type", "LOAD").put("autoplay", true).put("currentTime", reel.startMs / 1000.0).put("media", media)
                .put("activeTrackIds", JSONArray(listOfNotNull(reel.shown?.let(::track))))
        }

        /**
         * A Chromecast shows a certificate it made itself, so there is nobody to ask whether it is the right one. The line stays in
         * the home network and carries no more than the server's own address there does.
         */
        @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
        private val anyone = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        fun socket(host: String, port: Int, plain: Socket = Socket()): Socket {
            plain.connect(InetSocketAddress(host, port), 5_000)
            val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(anyone), SecureRandom()) }
            return (tls.socketFactory.createSocket(plain, host, port, true) as SSLSocket).apply { soTimeout = 8_000; startHandshake() }
        }
    }
}
