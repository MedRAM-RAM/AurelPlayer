package com.medram.aurelplayer.core.cast

import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.core.AurelLink
import com.medram.aurelplayer.core.Urls
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.source

/**
 * One same-phone Aurel title for one receiver. A receiver cannot send the player's device header,
 * and an absolute Jellyfin playlist path would otherwise lose the /k/... gateway prefix.
 * Only opaque, already registered paths are served. No part of an HTTP request selects an upstream URL.
 */
internal class LocalMedia(
    local: String, host: String, base: String, private val auth: String,
) : AutoCloseable {
    private val gateway = base.trimEnd('/').toHttpUrl().also {
        require(Addresses.isLoopback(it.host) && AurelLink.isAurelLink(base))
    }
    @Volatile var unavailable = false
        private set
    private val peer = InetAddress.getByName(host)
    private val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false)
        .readTimeout(120, TimeUnit.SECONDS).addInterceptor(com.medram.aurelplayer.core.YtsBridge()).build()
    private val files = ConcurrentHashMap<String, HttpUrl>()
    private val paths = HashMap<HttpUrl, String>()
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val server = ServerSocket(0, 8, InetAddress.getByName(local))
    private val origin = "http://$local:${server.localPort}"

    private val clocks = HashMap<HttpUrl, CaptionTimeline>()
    private var caption: String? = null

    fun publish(reel: Reel, renderer: Renderer?): Reel {
        val video = reel.url.toHttpUrl()
        val dlna = renderer?.let {
            mapOf("Content-Type" to Dlna.mime(reel.mime, it.sinks), "contentFeatures.dlna.org" to Dlna.features(reel.direct), "transferMode.dlna.org" to "Streaming")
        }.orEmpty()
        val result = reel.copy(
            url = register(video),
            lines = reel.lines.map { line ->
                val url = line.url.toHttpUrl()
                if (line.originMs > 0 || line.correction?.let { it.offsetMs != 0L || it.stretch != 1.0 } == true)
                    clocks[url] = CaptionTimeline(line.originMs, line.correction)
                line.copy(url = register(url))
            },
            picture = reel.picture?.takeIf { it.startsWith("$gateway/") }?.let { register(it.toHttpUrl()) },
        )
        if (renderer != null) caption = result.lines.firstOrNull { it.index == reel.shown }?.url
        thread(isDaemon = true, name = "Aurel cast") {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: IOException) { break }
                if (socket.inetAddress != peer || clients.size >= 8) {
                    runCatching { socket.close() }
                    continue
                }
                clients.add(socket)
                thread(isDaemon = true, name = "Aurel media") {
                    try {
                        socket.use { if (!server.isClosed) serve(it, video, dlna) }
                    } catch (_: IOException) {
                        // A seek or a change of title usually closes the previous download.
                    } finally {
                        clients.remove(socket)
                    }
                }
            }
        }
        return result
    }

    override fun close() {
        runCatching { server.close() }
        clients.forEach { runCatching { it.close() } }
        http.dispatcher.cancelAll()
        http.connectionPool.evictAll()
    }

    // Receivers refresh playlists. Keep URLs stable and bound the number of registered resources.
    @Synchronized
    private fun register(url: HttpUrl): String {
        paths[url]?.let { return it }
        if (paths.size >= 65536 || !url.toString().startsWith("$gateway/")) throw IOException("Invalid media resource")
        val extension = url.pathSegments.last().substringAfterLast('.', "").takeIf { it.matches(EXTENSION) }
        val path = "/${UUID.randomUUID()}" + (extension?.let { ".$it" } ?: "")
        files[path] = url
        return (origin + path).also { paths[url] = it }
    }

    private fun playlist(parent: HttpUrl, body: String): ByteArray {
        // Jellyfin can return relative, root-relative, or absolute loopback URLs.
        val folder = parent.encodedPath.removePrefix(gateway.encodedPath).substringBeforeLast('/') + "/"
        fun link(value: String): String {
            val next = parent.resolve(Urls.stripCredentials(value)) ?: throw IOException("Invalid HLS address")
            val path = next.encodedPath.removePrefix(gateway.encodedPath)
            if (!Addresses.isLoopback(next.host) || !path.startsWith(folder, ignoreCase = true)) throw IOException("Unrelated HLS resource")
            return register(gateway.newBuilder().encodedPath(gateway.encodedPath + path).encodedQuery(next.encodedQuery).build())
        }
        return body.lineSequence().joinToString("\n") { line ->
            when {
                line.isBlank() -> line
                line.startsWith('#') -> URI_ATTRIBUTE.replace(line) { "URI=\"${link(it.groupValues[1])}\"" }
                else -> link(line.trim())
            }
        }.toByteArray()
    }

    private fun serve(socket: Socket, video: HttpUrl, dlna: Map<String, String>) {
        socket.soTimeout = 10_000
        val input = socket.source().buffer()
        val out = socket.getOutputStream()
        fun reply(status: String, headers: Map<String, String> = emptyMap()) {
            out.write(buildString {
                append("HTTP/1.1 $status\r\nConnection: close\r\nCache-Control: no-store\r\n")
                append("Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
                append("Access-Control-Allow-Headers: Range, Content-Type, If-Range\r\n")
                append("Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n")
                for ((name, value) in headers) append("$name: $value\r\n")
                append("\r\n")
            }.toByteArray())
        }
        val start = input.readUtf8LineStrict(4096).split(' ')
        val url = files[start.getOrNull(1).orEmpty()] ?: return reply("404 Not Found")
        val headers = mutableMapOf<String, String>()
        var remaining = 16384L
        while (remaining > 0) {
            val line = input.readUtf8LineStrict(remaining)
            if (line.isEmpty()) break
            remaining -= line.length + 2
            headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
        }
        if (remaining <= 0) return reply("431 Headers Too Large")
        val head = when (start.first()) {
            "OPTIONS" -> return reply("204 No Content")
            "HEAD" -> true
            "GET" -> false
            else -> return reply("405 Method Not Allowed")
        }
        val hls = url.encodedPath.endsWith(".m3u8", ignoreCase = true)
        val request = Request.Builder().url(url).header("Authorization", auth).header("Accept-Encoding", "identity")
            // It goes on to a screen in the house, which the server beside this app cannot see from the address.
            .header("X-Aurel-Screen", "1")
        // Some Jellyfin video endpoints only accept GET. A one-byte probe gives the full size for HEAD.
        val clock = clocks[url]
        if (!hls && clock == null) {
            if (head) request.header("Range", "bytes=0-0")
            else headers["range"]?.takeIf { RANGE.matches(it) }?.let { request.header("Range", it) }
        }
        if (server.isClosed) return
        val upstream = try { http.newCall(request.build()).execute() } catch (e: IOException) {
            if (!server.isClosed) { unavailable = true; castLog("Media server", e) }
            return reply("502 Bad Gateway")
        }
        upstream.use { response ->
            if (url == video) unavailable = !response.isSuccessful
            val fields = mutableMapOf<String, String>()
            for (key in listOf("Content-Type", "Content-Length", "Accept-Ranges", "Content-Range")) {
                response.header(key)?.let { fields[key] = it }
            }
            if (!response.isSuccessful) return reply("${response.code} Unavailable", fields.filterKeys { it == "Content-Range" })
            if (url == video) fields.putAll(dlna)
            if (url == video && headers["getcaptioninfo.sec"] == "1") caption?.let { fields["CaptionInfo.sec"] = it }
            val bytes = if (clock != null) {
                val vtt = url.encodedPath.endsWith(".vtt")
                val data = response.body.source()
                if (data.request(8L * 1024 * 1024 + 1)) return reply("413 Subtitle Too Large")
                fields.remove("Accept-Ranges")
                fields["Content-Type"] = if (vtt) "text/vtt" else "application/x-subrip"
                clock.render(data.readUtf8(), vtt).also { fields["Content-Length"] = it.size.toString() }
            } else if (hls) {
                val text = response.body.source().readUtf8AtMostPlaylistSize()
                fields["Content-Type"] = "application/vnd.apple.mpegurl"
                playlist(url, text).also { fields["Content-Length"] = it.size.toString() }
            } else null
            if (head && response.code == 206) {
                fields.remove("Content-Length")
                fields.remove("Content-Range")?.substringAfter('/')?.toLongOrNull()?.let { fields["Content-Length"] = it.toString() }
            }
            reply(if (!head && response.code == 206) "206 Partial Content" else "200 OK", fields)
            if (!head) {
                if (bytes != null) out.write(bytes) else response.body.byteStream().copyTo(out, 64 * 1024)
            }
        }
    }

    private fun okio.BufferedSource.readUtf8AtMostPlaylistSize(): String {
        if (request(4L * 1024 * 1024 + 1)) throw IOException("Playlist too large")
        return readUtf8()
    }

    private companion object {
        val URI_ATTRIBUTE = Regex("URI=\"([^\"]+)\"")
        val EXTENSION = Regex("[a-zA-Z0-9]{1,8}")
        val RANGE = Regex("bytes=[0-9]*-[0-9]*")
    }
}
