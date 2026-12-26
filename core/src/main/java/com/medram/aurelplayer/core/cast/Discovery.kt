package com.medram.aurelplayer.core.cast

import android.util.Log
import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.core.LocalNetworks
import java.net.*
import kotlinx.coroutines.*

internal fun castLog(operation: String, failure: Throwable) {
    // Messages from HTTP clients can contain signed URLs.
    Log.w("AurelCast", "$operation: ${failure.javaClass.simpleName}" + if (failure is Unwilling) " ${failure.code}" else "")
}

internal data class Notice(val id: String?, val host: String, val location: String?, val seconds: Long, val departed: Boolean)

internal object Ssdp {
    val targets = listOf("ssdp:all", "upnp:rootdevice", Screens.RENDERER, Screens.RENDERER.dropLast(1) + "2")
    private val age = Regex("""max-age\s*=\s*"?(\d+)""", RegexOption.IGNORE_CASE)

    fun parse(message: String, host: String): Notice? {
        if (!Addresses.isLocal(host)) return null
        val headers = message.lineSequence().drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':', "").trim() }
        val notify = message.startsWith("NOTIFY ", true)
        if (!notify && !message.startsWith("HTTP/1.1 200", true)) return null
        val id = headers["usn"]?.substringBefore("::")?.takeIf { it.startsWith("uuid:", true) }?.let { "dlna:$it" }
        val gone = notify && headers["nts"].equals("ssdp:byebye", true)
        val location = headers["location"]?.takeIf { it.startsWith("http://") && Addresses.host(it) == host }
        if (!gone && location == null || gone && id == null) return null
        val seconds = age.find(headers["cache-control"].orEmpty())?.groupValues?.get(1)?.toLongOrNull() ?: 1800L
        return Notice(id, host, location, seconds.coerceAtMost(Int.MAX_VALUE.toLong()), gone)
    }

    suspend fun burst(send: (String) -> Unit) {
        repeat(3) { n ->
            if (n > 0) delay(300)
            targets.forEach(send)
        }
    }

    suspend fun listen(nets: LocalNetworks, from: String, notify: Boolean, accept: (Notice) -> Unit) = coroutineScope {
        val address = InetAddress.getByName(from)
        val group = InetAddress.getByName("239.255.255.250")
        MulticastSocket(null).use { socket ->
            nets.networkFor(from)?.bindSocket(socket)
            socket.reuseAddress = true
            socket.bind(if (notify) InetSocketAddress(1900) else InetSocketAddress(address, 0))
            socket.networkInterface = NetworkInterface.getByInetAddress(address) ?: throw SocketException()
            socket.soTimeout = 400
            if (notify) socket.joinGroup(InetSocketAddress(group, 1900), socket.networkInterface)
            else launch {
                var round = 0
                while (isActive) {
                    burst { target ->
                        val bytes = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $target\r\n\r\n".toByteArray()
                        socket.send(DatagramPacket(bytes, bytes.size, group, 1900))
                    }
                    delay(when (round++) { 0 -> 2000L; 1 -> 5000L; else -> 10000L })
                }
            }
            val bytes = ByteArray(8192)
            while (isActive) {
                val packet = DatagramPacket(bytes, bytes.size)
                try { socket.receive(packet) } catch (_: SocketTimeoutException) { continue }
                val message = String(bytes, 0, packet.length, Charsets.ISO_8859_1)
                if (notify == message.startsWith("NOTIFY ", true)) parse(message, packet.address.hostAddress ?: continue)?.let(accept)
            }
        }
    }
}

/** A UDN can be reachable over several interfaces. Removing one route need not remove the TV. */
internal class Leases(private val now: () -> Long = android.os.SystemClock::elapsedRealtime) {
    private data class Route(val screen: Screen, val until: Long)
    private val routes = linkedMapOf<Pair<String, String>, Route>()
    fun add(screen: Screen, seconds: Long) {
        routes[screen.id to screen.host] = Route(screen, now() + seconds * 1000)
    }
    fun remove(id: String, host: String) = routes.remove(id to host) != null
    fun clearCast() { routes.values.removeAll { it.screen.tongue == Tongue.CAST } }
    fun all(): List<Screen> {
        val time = now()
        routes.values.removeAll { it.until <= time }
        return routes.values.map { it.screen }.distinctBy { it.id }.sortedBy { it.name.lowercase() }
    }
}
