package com.medram.aurelplayer.core.cast

import com.medram.aurelplayer.core.Addresses
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okio.buffer
import okio.source
import org.xmlpull.v1.XmlPullParser

/** One callback address per playback. Accept only the renderer and its current subscription. */
internal class Events(private val url: String, private val soap: Soap, private val now: () -> Long) : AutoCloseable {
    private val path = "/${UUID.randomUUID()}"
    private val host = Addresses.host(url)
    private var listener: ServerSocket? = null
    @Volatile private var sid: String? = null
    @Volatile private var event: Change? = null
    private var renewAt = 0L
    private var retryAt = 0L

    private data class Change(val id: String, val state: String, val at: Long)

    fun invalidate() { event = null }

    suspend fun state(): String? = withContext(Dispatchers.IO) {
        if (now() < retryAt) return@withContext null
        try {
            if (now() >= renewAt) subscribe()
            event?.takeIf { it.id == sid && now() - it.at < 30_000 }?.state
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            castLog("AVTransport events unavailable, polling", e)
            close()
            retryAt = now() + 300_000
            null
        }
    }

    private fun subscribe() {
        val request = Request.Builder().url(url).method("SUBSCRIBE", null).header("TIMEOUT", "Second-300")
        val previous = sid
        if (previous != null) request.header("SID", previous) else {
            val local = soap.local(host)
            val server = ServerSocket(0, 4, InetAddress.getByName(local))
            listener = server
            thread(isDaemon = true, name = "AVTransport events") {
                while (!server.isClosed) try {
                    server.accept().use { receive(it) }
                } catch (e: Exception) {
                    if (!server.isClosed) castLog("Invalid AVTransport event", e)
                }
            }
            request.header("CALLBACK", "<http://$local:${server.localPort}$path>").header("NT", "upnp:event")
        }
        soap.event(request.build()).execute().use {
            if (!it.isSuccessful) throw IOException("Subscription rejected")
            sid = it.header("SID") ?: previous ?: throw IOException("Missing SID")
            val seconds = it.header("TIMEOUT")?.substringAfter('-')?.toLongOrNull() ?: 300
            renewAt = now() + seconds.coerceIn(1, 300) * 750
        }
    }

    private fun receive(socket: Socket) {
        if (socket.inetAddress.hostAddress != host) return
        socket.soTimeout = 2500
        val source = socket.source().buffer()
        if (source.readUtf8LineStrict(1024) != "NOTIFY $path HTTP/1.1") return
        val headers = mutableMapOf<String, String>()
        var remaining = 8192L
        while (remaining > 0) {
            val line = source.readUtf8LineStrict(remaining)
            if (line.isEmpty()) break
            remaining -= line.length + 2
            headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
        }
        val id = headers["sid"] ?: return
        if (sid != null && sid != id || remaining <= 0) return
        val size = headers["content-length"]?.toLongOrNull()?.takeIf { it in 1L..131072L } ?: return
        val body = source.readUtf8(size)
        if ("<!DOCTYPE" in body) return
        val change = Soap.read(body)["LastChange"] ?: body
        if ("<!DOCTYPE" in change) return
        val parser = Soap.parser(change)
        var main = false
        var state: String? = null
        var error = false
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            val value = parser.getAttributeValue(null, "val") ?: continue
            when (parser.name.substringAfter(':')) {
                "InstanceID" -> main = value == "0"
                "TransportState" -> if (main) state = value
                "TransportStatus" -> if (main) error = value == "ERROR_OCCURRED"
            }
        }
        if (error) state = "ERROR_OCCURRED"
        state?.let { event = Change(id, it, now()) }
        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
    }

    override fun close() {
        val id = sid
        sid = null
        event = null
        renewAt = 0
        listener?.close()
        listener = null
        if (id != null) thread(isDaemon = true, name = "AVTransport unsubscribe") {
            try {
                soap.event(Request.Builder().url(url).method("UNSUBSCRIBE", null).header("SID", id).build()).execute().close()
            } catch (e: IOException) { castLog("Unsubscribe", e) }
        }
    }
}
