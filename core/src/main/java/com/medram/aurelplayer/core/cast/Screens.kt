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
import java.net.Inet4Address
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.xmlpull.v1.XmlPullParser

/** What a screen on the network understands. */
enum class Tongue(val title: String) { CAST("Chromecast"), DLNA("DLNA") }

/** Where a DLNA screen takes its orders, and what it says it can show. [sinks] is empty when it does not say. */
data class Renderer(val transport: String, val sound: String?, val sinks: List<String> = emptyList(), val events: String? = null)

/** A screen on the home network that fetches a title from the server by itself once this device tells it to. */
data class Screen(val id: String, val name: String, val tongue: Tongue, val host: String, val port: Int, val model: String = "", val renderer: Renderer? = null) {
    val device: Device
        get() = Device(id, name, tongue.title, DeviceKind.TV, can = setOfNotNull(Ability.VOLUME.takeIf { tongue == Tongue.CAST || renderer?.sound != null }, Ability.AUDIO, Ability.SUBTITLES, Ability.BURN.takeIf { tongue == Tongue.DLNA }))
}

/** Finds the screens that speak Chromecast or DLNA. They answer on the home network only. */
class Screens(context: Context, private val nets: LocalNetworks) {
    private val app = context.applicationContext
    private val http = Soap(nets)
    private val leases = Leases()
    private val known = ConcurrentHashMap<String, Screen>()

    /** A screen that was found since the app started. */
    fun find(id: String): Screen? = known[id]

    fun learn(screen: Screen) { known[screen.id] = screen }

    private val departures = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 32)
    val departed = departures.asSharedFlow()
    private val nearby = discover().shareIn(CoroutineScope(SupervisorJob() + Dispatchers.IO), SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)
    fun look(): Flow<List<Screen>> = nearby

    private fun discover(): Flow<List<Screen>> = channelFlow {
        val lock = try {
            app.getSystemService(android.net.wifi.WifiManager::class.java)?.createMulticastLock("aurel:discovery")?.apply { acquire() }
        } catch (e: Exception) { castLog("Multicast lock", e); null }
        val cache = mutableMapOf<String, Screen>()
        val pending = mutableMapOf<String, Notice>()
        val slots = kotlinx.coroutines.sync.Semaphore(4)
        var previous = known.values.filter { it.tongue == Tongue.DLNA }
        trySend(leases.all())
        fun publish() {
            val list = leases.all()
            if (list == previous) return
            previous.filter { old -> list.none { it.id == old.id } }.forEach { known.remove(it.id, it) }
            list.forEach(::learn)
            previous = list
            trySend(list)
        }
        fun accept(n: Notice) = synchronized(leases) {
            if (n.departed) {
                val id = n.id ?: return@synchronized
                pending.entries.removeAll { it.value.id == id && it.value.host == n.host }
                cache.entries.removeAll { it.value.id == id && it.value.host == n.host }
                val matched = leases.remove(id, n.host) || known[id]?.host == n.host
                publish()
                if (matched && previous.none { it.id == id }) departures.tryEmit(id)
                return@synchronized
            }
            val place = n.location ?: return@synchronized
            val old = cache[place]
            if (old != null) {
                leases.add(old, n.seconds)
                publish()
            } else if (pending.size < 128 && pending.put(place, n) == null) {
                launch {
                    val found = slots.withPermit { renderer(place) }
                    synchronized(leases) {
                        val latest = pending.remove(place)
                        if (found != null && latest != null) {
                            cache[place] = found
                            leases.add(found, latest.seconds)
                            publish()
                        }
                    }
                }
            }
            Unit
        }
        try {
            coroutineScope {
                launch {
                    val nsd = app.getSystemService(NsdManager::class.java) ?: return@launch
                    val services = mutableMapOf<String, Screen>()
                    while (isActive) {
                        nsd.announced(CAST_TYPE) { info ->
                            synchronized(leases) {
                                services.remove(info.serviceName)?.let { leases.remove(it.id, it.host); publish() }
                            }
                        }.collect { info ->
                            val screen = chromecast(info) ?: return@collect
                            if (screen.host !in nets.ownAddresses()) synchronized(leases) {
                                services[info.serviceName] = screen
                                leases.add(screen, Int.MAX_VALUE.toLong())
                                publish()
                            }
                        }
                        delay(5000)
                    }
                }
                val jobs = mutableMapOf<Pair<String, Boolean>, Job>()
                while (isActive) {
                    val own = nets.ownAddresses()
                    jobs.keys.toList().filter { it.first !in own }.forEach { jobs.remove(it)?.cancel() }
                    for (from in own) for (notify in listOf(false, true)) {
                        val key = from to notify
                        if (jobs[key]?.isActive != true) jobs[key] = launch {
                            try { Ssdp.listen(nets, from, notify) { if (it.host !in own) accept(it) } }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { castLog("SSDP", e); delay(5000) }
                        }
                    }
                    synchronized(leases) {
                        publish()
                        cache.entries.removeAll { (_, screen) -> previous.none { it.id == screen.id } }
                    }
                    delay(1000)
                }
            }
        } finally {
            leases.clearCast()
            if (lock?.isHeld == true) lock.release()
        }
    }

    internal suspend fun renderer(place: String): Screen? = try {
        val found = describe(http.get(place), place)
        // A loudspeaker says that it knows no film.
        val sinks = found?.second?.let {
            try { sinks(http.ask(it, MANAGER, "GetProtocolInfo")["Sink"].orEmpty()) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { castLog("Renderer capabilities", e); null }
        }.orEmpty()
        found?.first?.takeIf { sinks.isEmpty() || sinks.any { it.startsWith("video/") || it == "*" } }?.let { it.copy(renderer = it.renderer?.copy(sinks = sinks)) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        castLog("Renderer description", e)
        null
    }

    companion object {
        private const val CAST_TYPE = "_googlecast._tcp."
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
                        "eventSubURL" -> services.putIfAbsent("event$type", text)
                    }
                }
            }
            val host = Addresses.host(place)
            // Orders go to the one that was found and to no other.
            fun at(service: String): String? = services[service.substringBeforeLast(':')]?.let { runCatching { URI(base).resolve(it.replace(" ", "%20")).toString() }.getOrNull() }?.takeIf { Addresses.host(it) == host }
            val screen = Screen("dlna:" + (id ?: return null), name ?: model.ifEmpty { host }, Tongue.DLNA, host, Addresses.port(place, 80), model, Renderer(at(TRANSPORT) ?: return null, at(SOUND), events = at("event$TRANSPORT")))
            return screen to at(MANAGER)
        }
    }
}
