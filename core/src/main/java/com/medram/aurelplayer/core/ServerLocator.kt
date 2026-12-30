package com.medram.aurelplayer.core

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/**
 * Finds the signed-in server wherever it is now: on this phone (127.0.0.1, which needs no Wi-Fi and no internet),
 * at an address that answered before, announced on the network by Aurel Server (`_aurel._tcp`), or by a quick scan
 * of the Wi-Fi's /24. A server counts only when its Jellyfin id is the one the session was made with.
 */
class ServerLocator(context: Context, private val nets: LocalNetworks) {
    private val app = context.applicationContext

    /**
     * A server that answered: [origin] is `http://host:port`. Of a gateway: [apart] tells the apps on a link apart, [api] is
     * the level of its own calls and [version] that of Aurel Server.
     */
    data class Found(
        val origin: String, val serverId: String, val name: String, val aurel: Boolean = false, val base: String = origin, val apart: Boolean = false,
        val api: Int = 0, val version: String = "",
    )

    private val http = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .addInterceptor(YtsBridge())
        .build()

    private fun clientFor(host: String): OkHttpClient =
        nets.networkFor(host)?.let { http.newBuilder().socketFactory(it.socketFactory).build() } ?: http

    /** Jellyfin's public info at [base] (origin plus `/k/<key>` for a link); null when it is not [serverId]'s server. */
    suspend fun check(base: String, serverId: String = "", reportFailure: Boolean = false, gateway: Boolean = false): Found? {
        // YtsTor says who it is in one way only.
        val url = base.trimEnd('/') + if (gateway || Yts.isRoot(base)) "/aurel/hello" else "/System/Info/Public"
        return try {
            clientFor(Addresses.host(base)).newCall(Request.Builder().url(url).build()).await().use { r ->
                if (!r.isSuccessful) {
                    if (reportFailure) throw IOException("Watch link HTTP ${r.code}")
                    return null
                }
                val o = JSONObject(r.body.string())
                val id = o.optString("Id")
                if (gateway && o.optString("Service").let { it != "Aurel Server" && it != Yts.SERVICE }) return null
                if (!AurelLink.matchesServer(serverId, id)) return null
                Found(Addresses.origin(base), id, o.optString("ServerName"), base = base.trimEnd('/'), apart = o.optBoolean("Devices"), api = o.optInt("Api"), version = o.optString("Version"))
            }
        } catch (e: Exception) {
            if (reportFailure || e is kotlinx.coroutines.CancellationException) throw e
            null
        }
    }

    /** The link's key for a name and password on a YtsTor. */
    suspend fun signIn(base: String, name: String, password: String): String {
        val body = JSONObject().put("name", name).put("password", password).toString().toRequestBody("application/json".toMediaType())
        return clientFor(Addresses.host(base)).newCall(Request.Builder().url("$base/v1/signin").post(body).build()).await().use { r ->
            if (!r.isSuccessful) throw IOException("YtsTor HTTP ${r.code}")
            JSONObject(r.body.string()).getString("key")
        }
    }

    /** The link's key once the owner of a YtsTor allowed the number that belongs to [secret]. */
    suspend fun allowedKey(base: String, secret: String): String =
        clientFor(Addresses.host(base)).newCall(Request.Builder().url("$base/v1/pair/$secret").build()).await().use { r ->
            if (!r.isSuccessful) throw IOException("YtsTor HTTP ${r.code}")
            JSONObject(r.body.string()).getString("key")
        }

    // Never include a watch key in discovery. A public ID filters candidates, it is not authentication.
    suspend fun candidate(s: Session, origin: String): Found? {
        if (s.serverId.isBlank()) return null
        if (s.serverUrl.startsWith("https://") && !origin.startsWith("https://")) return null
        if (s.isAurelLink) {
            val prefix = s.path.substringBeforeLast("/k/")
            check(origin + prefix, s.serverId, gateway = true) ?: return null
        }
        return check(origin + s.path, s.serverId)
    }

    suspend fun locate(s: Session): Found? {
        if (s.serverId.isBlank()) return null
        val port = Addresses.port(s.serverUrl, if (s.isAurelLink) AurelLink.GATEWAY_PORT else AurelLink.JELLYFIN_PORT)
        // YtsTor takes another port when Aurel Server comes to live beside it.
        val ports = if (Yts.isLink(s.serverUrl)) (listOf(port) + Yts.PORTS).distinct() else listOf(port)
        val saved = (ports.map { "http://127.0.0.1:$it" } + s.origin + s.addresses).distinct()
        race(saved) { candidate(s, it) }?.let { return it }
        // Without a local network there are no neighbours to ask.
        if (s.serverUrl.startsWith("https://") || nets.ownAddresses().isEmpty()) return null
        val others = (if (Yts.isLink(s.serverUrl)) nearbyYts(ports) else nearbyHosts(port).map { "http://$it:$port" }).filter { it !in saved }
        return race(others) { candidate(s, it) }
    }

    /** Emit each reachable library immediately. Only public Jellyfin info is sent during discovery. */
    fun discover(): Flow<Found> = channelFlow {
        val own = nets.ownAddresses()
        val seen = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        suspend fun verify(host: String) {
            if (host in own || !seen.add(host)) return
            val origin = "http://${bracket(host)}:${AurelLink.JELLYFIN_PORT}"
            check(origin)?.let { send(it) }
        }
        launch { verify("127.0.0.1") }
        launch { nsdHosts(3000).forEach { host -> launch { verify(host) } } }
        // YtsTor: on this device, as it announces itself, and at its usual ports where a router keeps announcements back.
        val asked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        suspend fun yts(host: String, port: Int) {
            val origin = "http://${if (host in own) "127.0.0.1" else bracket(host)}:$port"
            if (asked.add(origin)) check(origin + Yts.ROOT)?.let { send(it) }
        }
        Yts.PORTS.forEach { port ->
            launch { yts("127.0.0.1", port) }
            launch { scan(port) { yts(it, port) } }
        }
        launch { ytsAnnounced(5000) { host, port -> launch { yts(host, port) } } }
        own.forEach { local ->
            launch { jellyfinBroadcast(local) { host -> launch { verify(host) } } }
        }
        // Jellyfin still answers on 8096 when the owner's watch-link gateway is disabled.
        scan(AurelLink.JELLYFIN_PORT) { verify(it) }
    }.flowOn(Dispatchers.IO)

    /** Jellyfin's LAN discovery also covers hosts beyond the fallback /24. Trust only the packet source. */
    private fun jellyfinBroadcast(local: String, answer: (String) -> Unit) {
        try {
            DatagramSocket(null).use { socket ->
                nets.networkFor(local)?.bindSocket(socket)
                socket.bind(InetSocketAddress(local, 0))
                socket.broadcast = true
                socket.soTimeout = 1100
                val query = "Who is JellyfinServer?".toByteArray()
                socket.send(DatagramPacket(query, query.size, InetAddress.getByName("255.255.255.255"), 7359))
                val end = System.nanoTime() + 1_100_000_000L
                val bytes = ByteArray(2048)
                while (System.nanoTime() < end) {
                    val reply = DatagramPacket(bytes, bytes.size)
                    socket.receive(reply)
                    val host = reply.address.hostAddress ?: continue
                    if (Addresses.isLocal(host) && reply.length > 0 && bytes[0] == '{'.code.toByte()) answer(host)
                }
            }
        } catch (_: SocketTimeoutException) {
            // The reply window ended.
        } catch (_: IOException) {
            // Broadcast may be disabled on a hotspot.
        } catch (_: SecurityException) {
            // Access to the LAN can be revoked while the screen is open.
        }
    }

    data class Profile(val name: String, val image: String?)

    /** Respect Jellyfin's hidden-user setting. Private profiles can still sign in by name. */
    suspend fun profiles(server: Found): List<Profile> = withContext(Dispatchers.IO) {
        val url = server.base + "/Users/Public"
        try {
            clientFor(Addresses.host(url)).newCall(Request.Builder().url(url).build()).await().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val users = JSONArray(response.body.string())
                (0 until users.length()).mapNotNull { index ->
                    val u = users.optJSONObject(index) ?: return@mapNotNull null
                    val name = u.optString("Name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val id = u.optString("Id")
                    val image = if (id.matches(Regex("[0-9a-fA-F-]{32,36}")) && !u.isNull("PrimaryImageTag"))
                        "${server.base}/Users/$id/Images/Primary?maxWidth=180" else null
                    Profile(name, image)
                }.distinctBy { it.name }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            emptyList()
        }
    }

    /** Hosts that announce Aurel Server or have [port] open on this phone's local networks. */
    suspend fun nearbyHosts(port: Int): List<String> = coroutineScope {
        val announced = async { nsdHosts(2500) }
        val scanned = async { scan(port) }
        (announced.await() + scanned.await()).distinct()
    }

    /** Origins where a YtsTor may answer on this device's local networks. */
    private suspend fun nearbyYts(ports: List<Int>): List<String> = coroutineScope {
        val origins = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        launch { ytsAnnounced(2500) { host, port -> origins += "http://${bracket(host)}:$port" } }
        ports.forEach { port -> launch { scan(port).forEach { origins += "http://$it:$port" } } }
        coroutineContext[kotlinx.coroutines.Job]!!.children.toList().joinAll()
        origins.toList()
    }

    /** Each YtsTor that announces itself within [timeoutMs], as soon as it is heard, with the port it says. */
    @Suppress("DEPRECATION")
    private suspend fun ytsAnnounced(timeoutMs: Long, heard: (String, Int) -> Unit) {
        val nsd = app.getSystemService(NsdManager::class.java) ?: return
        withTimeoutOrNull(timeoutMs) {
            nsd.announced(Yts.SERVICE_TYPE).collect { info ->
                info.host?.hostAddress?.takeIf { Addresses.v4(it) != null && info.port in 1..65535 }?.let { heard(it, info.port) }
            }
        }
    }

    private suspend fun scan(port: Int, onFound: suspend (String) -> Unit = {}): List<String> = withContext(Dispatchers.IO) {
        val own = nets.ownAddresses()
        val targets = own.flatMap { Addresses.neighbours(it) }.distinct().filter { it !in own }
        val gate = Semaphore(64)
        coroutineScope {
            targets.map { ip ->
                async {
                    if (gate.withPermit { open(ip, port) }) {
                        onFound(ip)
                        ip
                    } else null
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun open(ip: String, port: Int): Boolean = try {
        val factory = nets.networkFor(ip)?.socketFactory
        (factory?.createSocket() ?: Socket()).use { it.connect(InetSocketAddress(ip, port), 350) }
        true
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }

    /** Hosts that announce `_aurel._tcp` (Aurel Server 5.1.70 and later) within [timeoutMs]. */
    @Suppress("DEPRECATION")
    private suspend fun nsdHosts(timeoutMs: Long, type: String = SERVICE_TYPE): List<String> {
        val nsd = app.getSystemService(NsdManager::class.java) ?: return emptyList()
        val out = ArrayList<String>()
        withTimeoutOrNull(timeoutMs) {
            nsd.announced(type).collect { info -> info.host?.hostAddress?.let { if (Addresses.v4(it) != null) out += it } }
        }
        return out.distinct()
    }

    private fun bracket(host: String) = if (host.contains(':')) "[$host]" else host

    companion object {
        const val SERVICE_TYPE = "_aurel._tcp."

        /** Runs [block] on every item at once and returns the first non-null answer, cancelling the rest. */
        suspend fun <T, R : Any> race(items: List<T>, block: suspend (T) -> R?): R? {
            if (items.isEmpty()) return null
            return coroutineScope {
                val winner = CompletableDeferred<R?>()
                val jobs = items.map { launch { block(it)?.let { r -> winner.complete(r) } } }
                launch { jobs.joinAll(); winner.complete(null) }
                val r = winner.await()
                coroutineContext.cancelChildren()
                r
            }
        }
    }
}

/** Runs the call without blocking a thread; cancelling the coroutine cancels the request. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { c ->
    c.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (c.isActive) c.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) {
            if (c.isActive) c.resume(response) else response.close()
        }
    })
}

/** Everything that announces itself as [type] on the network, with its address, for as long as someone listens. */
internal fun NsdManager.announced(type: String, lost: (NsdServiceInfo) -> Unit = {}): Flow<NsdServiceInfo> = flow {
    val seen = Channel<NsdServiceInfo>(Channel.UNLIMITED)
    val listener = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) { seen.trySend(info) }
        override fun onStartDiscoveryFailed(type: String, error: Int) {
            android.util.Log.w("AurelDiscovery", "NSD discovery failed ($error)")
            seen.close()
        }
        override fun onStopDiscoveryFailed(type: String, error: Int) {}
        override fun onDiscoveryStarted(type: String) {}
        override fun onDiscoveryStopped(type: String) {}
        override fun onServiceLost(info: NsdServiceInfo) { lost(info) }
    }
    try {
        discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
    } catch (e: Exception) {
        android.util.Log.w("AurelDiscovery", "NSD unavailable: ${e.javaClass.simpleName}")
        return@flow
    }
    try {
        for (info in seen) resolved(info)?.let { emit(it) }
    } finally {
        runCatching { stopServiceDiscovery(listener) }
    }
}

/** Android looks up one address at a time and refuses a second question meanwhile, so a refused one is asked again. */
private suspend fun NsdManager.resolved(info: NsdServiceInfo): NsdServiceInfo? {
    repeat(3) {
        resolve(info)?.let { return it }
        delay(300)
    }
    return null
}

@Suppress("DEPRECATION")
private suspend fun NsdManager.resolve(info: NsdServiceInfo): NsdServiceInfo? = withTimeoutOrNull(1500) {
    suspendCancellableCoroutine { c ->
        try {
            resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo, error: Int) { if (c.isActive) c.resume(null) }
                override fun onServiceResolved(i: NsdServiceInfo) { if (c.isActive) c.resume(i) }
            })
        } catch (_: Exception) {
            if (c.isActive) c.resume(null)
        }
    }
}
