package com.medram.aurelplayer.core.cast

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.medram.aurelplayer.core.Ability
import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.core.Device
import com.medram.aurelplayer.core.DeviceKind
import com.medram.aurelplayer.core.LocalNetworks
import com.medram.aurelplayer.core.announced
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.xmlpull.v1.XmlPullParser

/** What a screen on the network understands. */
enum class Tongue(val title: String) { CAST("Chromecast"), DLNA("DLNA") }

/** Where a DLNA screen takes its orders, and what it says it can show. [sinks] is empty when it does not say. */
data class Renderer(val transport: String, val sound: String?, val sinks: List<String> = emptyList())

/** A screen on the home network that fetches a title from the server by itself once this device tells it to. */
data class Screen(val id: String, val name: String, val tongue: Tongue, val host: String, val port: Int, val model: String = "", val renderer: Renderer? = null) {
    val device: Device
        get() = Device(id, name, tongue.title, DeviceKind.TV, can = setOfNotNull(Ability.VOLUME.takeIf { tongue == Tongue.CAST || renderer?.sound != null }, Ability.AUDIO, Ability.SUBTITLES, Ability.BURN.takeIf { tongue == Tongue.DLNA }))
}

/** Finds the screens that speak Chromecast or DLNA. They answer on the home network only. */
class Screens(context: Context, private val nets: LocalNetworks) {
    private val app = context.applicationContext
    private val http = Soap(nets)
    private val known = ConcurrentHashMap<String, Screen>()

    /** A screen that was found since the app started. */
    fun find(id: String): Screen? = known[id]

    fun learn(screen: Screen) { known[screen.id] = screen }

    /** The screens found so far, for as long as someone listens. */
    fun look(): Flow<List<Screen>> = channelFlow {
        val own = nets.ownAddresses()
        val seen = ConcurrentHashMap<String, Screen>()
        fun add(screen: Screen) {
            // This device itself may be one, when it stands on a television.
            if (screen.host in own) return
            learn(screen)
            if (seen.put(screen.id, screen) != screen) trySend(seen.values.sortedBy { it.name.lowercase() })
        }
        launch {
            val nsd = app.getSystemService(NsdManager::class.java) ?: return@launch
            nsd.announced(CAST_TYPE).collect { chromecast(it)?.let(::add) }
        }
        launch {
            val read = HashSet<String>()
            while (isActive) {
                own.forEach { from ->
                    launch {
                        search(from) { place -> if (synchronized(read) { read.add(place) }) launch { renderer(place)?.let(::add) ?: synchronized(read) { read.remove(place) } } }
                    }
                }
                delay(AGAIN_MS)
            }
        }
    }.flowOn(Dispatchers.IO)

    /** Asks everyone on the network who can show a film. Only an address of the one that answers itself is followed. */
    private fun search(from: String, answer: (String) -> Unit) {
        try {
            DatagramSocket(null).use { socket ->
                nets.networkFor(from)?.bindSocket(socket)
                socket.bind(InetSocketAddress(from, 0))
                socket.soTimeout = 500
                val ask = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $RENDERER\r\n\r\n".toByteArray()
                val all = InetAddress.getByName("239.255.255.250")
                // Such a packet gets lost easily.
                repeat(2) { socket.send(DatagramPacket(ask, ask.size, all, 1900)) }
                val end = System.nanoTime() + 3_500_000_000L
                val bytes = ByteArray(4096)
                while (System.nanoTime() < end) {
                    val reply = DatagramPacket(bytes, bytes.size)
                    try { socket.receive(reply) } catch (_: SocketTimeoutException) { continue }
                    val place = location(String(bytes, 0, reply.length, Charsets.ISO_8859_1)) ?: continue
                    val host = reply.address.hostAddress ?: continue
                    if (Addresses.isLocal(host) && Addresses.host(place) == host) answer(place)
                }
            }
        } catch (_: IOException) {
            // Another network, or none any more.
        } catch (_: SecurityException) {
            // The system may keep the app away from the home network.
        }
    }

    internal suspend fun renderer(place: String): Screen? = try {
        val found = describe(http.get(place), place)
        // A loudspeaker says that it knows no film.
        val sinks = found?.second?.let { runCatching { sinks(http.ask(it, MANAGER, "GetProtocolInfo")["Sink"].orEmpty()) }.getOrNull() }.orEmpty()
        found?.first?.takeIf { sinks.isEmpty() || sinks.any { it.startsWith("video/") || it == "*" } }?.let { it.copy(renderer = it.renderer?.copy(sinks = sinks)) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val CAST_TYPE = "_googlecast._tcp."
        private const val AGAIN_MS = 8_000L
        internal const val RENDERER = "urn:schemas-upnp-org:device:MediaRenderer:1"
        internal const val TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1"
        internal const val SOUND = "urn:schemas-upnp-org:service:RenderingControl:1"
        internal const val MANAGER = "urn:schemas-upnp-org:service:ConnectionManager:1"

        /** Null for one without a picture: a loudspeaker, or a group of them. */
        internal fun chromecast(info: NsdServiceInfo): Screen? {
            fun said(name: String) = info.attributes[name]?.toString(Charsets.UTF_8)?.ifBlank { null }
            if (said("ca")?.toIntOrNull()?.let { it and 1 == 0 } == true) return null
            @Suppress("DEPRECATION")
            val all = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
            val host = all.firstNotNullOfOrNull { (it as? Inet4Address)?.hostAddress } ?: return null
            return Screen("cast:" + (said("id") ?: "$host:${info.port}"), said("fn") ?: said("md") ?: return null, Tongue.CAST, host, info.port, said("md").orEmpty())
        }

        internal fun location(answer: String): String? =
            answer.lineSequence().firstOrNull { it.startsWith("location:", ignoreCase = true) }?.substringAfter(':')?.trim()?.takeIf { it.startsWith("http://") }

        /** The kinds of files in a list such as `http-get:*:video/mp4:DLNA.ORG_PN=AVC_MP4,...`. */
        internal fun sinks(list: String): List<String> = list.split(',').mapNotNull { it.trim().split(':').getOrNull(2)?.lowercase()?.substringBefore(';')?.ifBlank { null } }.distinct()

        /** A screen from its description at [place], and where it tells what it can show. */
        internal fun describe(xml: String, place: String): Pair<Screen, String?>? {
            val p = Soap.parser(xml)
            var base = place
            var name: String? = null
            var model = ""
            var id: String? = null
            val services = HashMap<String, String>()
            var type = ""
            var tag = ""
            // The first of each belongs to the screen itself, those after it to what it is made of.
            while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
                XmlPullParser.START_TAG -> tag = p.name.substringAfter(':')
                XmlPullParser.END_TAG -> tag = ""
                XmlPullParser.TEXT -> p.text.trim().takeIf { it.isNotEmpty() }?.let { text ->
                    when (tag) {
                        "URLBase" -> base = text
                        "friendlyName" -> if (name == null) name = text
                        "modelName" -> if (model.isEmpty()) model = text
                        "UDN" -> if (id == null) id = text
                        "serviceType" -> type = text.substringBeforeLast(':')
                        "controlURL" -> services.putIfAbsent(type, text)
                    }
                }
            }
            val host = Addresses.host(place)
            // Orders go to the one that was found and to no other.
            fun at(service: String): String? = services[service.substringBeforeLast(':')]?.let { runCatching { URI(base).resolve(it.replace(" ", "%20")).toString() }.getOrNull() }?.takeIf { Addresses.host(it) == host }
            val screen = Screen("dlna:" + (id ?: return null), name ?: model.ifEmpty { host }, Tongue.DLNA, host, Addresses.port(place, 80), model, Renderer(at(TRANSPORT) ?: return null, at(SOUND)))
            return screen to at(MANAGER)
        }
    }
}
