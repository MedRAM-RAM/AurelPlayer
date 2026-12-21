package com.medram.aurelplayer.core

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.io.IOException
import java.net.InetSocketAddress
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
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

/**
 * Finds the signed-in server wherever it is now: on this phone (127.0.0.1, which needs no Wi-Fi and no internet),
 * at an address that answered before, announced on the network by Aurel Server (`_aurel._tcp`), or by a quick scan
 * of the Wi-Fi's /24. A server counts only when its Jellyfin id is the one the session was made with.
 */
class ServerLocator(context: Context, private val nets: LocalNetworks) {
    private val app = context.applicationContext

    /** A server that answered: [origin] is `http://host:port`. */
    data class Found(val origin: String, val serverId: String, val name: String, val aurel: Boolean = false, val base: String = origin)

    private val http = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    private fun clientFor(host: String): OkHttpClient =
        nets.networkFor(host)?.let { http.newBuilder().socketFactory(it.socketFactory).build() } ?: http

    /** Jellyfin's public info at [base] (origin plus `/k/<key>` for a link); null when it is not [serverId]'s server. */
    suspend fun check(base: String, serverId: String = "", reportFailure: Boolean = false, gateway: Boolean = false): Found? {
        val url = base.trimEnd('/') + if (gateway) "/aurel/hello" else "/System/Info/Public"
        return try {
            clientFor(Addresses.host(base)).newCall(Request.Builder().url(url).build()).await().use { r ->
                if (!r.isSuccessful) {
                    if (reportFailure) throw IOException("Watch link HTTP ${r.code}")
                    return null
                }
                val o = JSONObject(r.body.string())
                val id = o.optString("Id")
                if (gateway && o.optString("Service") != "Aurel Server") return null
                if (!AurelLink.matchesServer(serverId, id)) return null
                Found(Addresses.origin(base), id, o.optString("ServerName"), base = base.trimEnd('/'))
            }
        } catch (e: Exception) {
            if (reportFailure || e is kotlinx.coroutines.CancellationException) throw e
            null
        }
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
        val loopback = "http://127.0.0.1:$port"
        val saved = (listOf(loopback, s.origin) + s.addresses).distinct()
        race(saved) { candidate(s, it) }?.let { return it }
        if (s.serverUrl.startsWith("https://")) return null
        val others = nearbyHosts(port).map { "http://$it:$port" }.filter { it !in saved }
        return race(others) { candidate(s, it) }
    }

    /**
     * Aurel servers this phone can reach, for the sign-in screen: [Found.origin] is the Jellyfin address
     * (sign in with a user name, or Quick Connect). The one on this phone comes first.
     */
    suspend fun discover(): List<Found> = coroutineScope {
        val local = async { hello("127.0.0.1") }
        val hosts = nearbyHosts(AurelLink.GATEWAY_PORT).filter { it !in nets.ownAddresses() }
        val remote = hosts.map { h -> async { hello(h) } }.awaitAll().filterNotNull()
        (listOfNotNull(local.await()) + remote).distinctBy { it.serverId.ifEmpty { it.origin } }
    }

    /** Aurel Server's `/aurel/hello` on [host]; older servers without it are checked through Jellyfin itself. */
    private suspend fun hello(host: String): Found? {
        val gw = "http://${bracket(host)}:${AurelLink.GATEWAY_PORT}"
        try {
            clientFor(host).newCall(Request.Builder().url("$gw/aurel/hello").build()).await().use { r ->
                if (r.isSuccessful) {
                    val o = JSONObject(r.body.string())
                    val jf = o.optInt("JellyfinPort", AurelLink.JELLYFIN_PORT)
                    return Found("http://${bracket(host)}:$jf", o.optString("Id"), o.optString("Name"), aurel = true)
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
        return check("http://${bracket(host)}:${AurelLink.JELLYFIN_PORT}")?.copy(aurel = true)
    }

    /** Hosts that announce Aurel Server or have [port] open on this phone's local networks. */
    suspend fun nearbyHosts(port: Int): List<String> = coroutineScope {
        val announced = async { nsdHosts(2500) }
        val scanned = async { scan(port) }
        (announced.await() + scanned.await()).distinct()
    }

    private suspend fun scan(port: Int): List<String> = withContext(Dispatchers.IO) {
        val own = nets.ownAddresses()
        val targets = own.take(3).flatMap { Addresses.neighbours(it) }.distinct().filter { it !in own }
        val gate = Semaphore(64)
        coroutineScope {
            targets.map { ip -> async { gate.withPermit { if (open(ip, port)) ip else null } } }.awaitAll().filterNotNull()
        }
    }

    private fun open(ip: String, port: Int): Boolean {
        val factory = nets.networkFor(ip)?.socketFactory
        val socket = factory?.createSocket() ?: Socket()
        return try {
            socket.connect(InetSocketAddress(ip, port), 350)
            true
        } catch (_: IOException) {
            false
        } finally {
            runCatching { socket.close() }
        }
    }

    /** Hosts that announce `_aurel._tcp` (Aurel Server 5.1.70 and later) within [timeoutMs]. */
    @Suppress("DEPRECATION")
    private suspend fun nsdHosts(timeoutMs: Long): List<String> {
        val nsd = app.getSystemService(NsdManager::class.java) ?: return emptyList()
        val seen = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) { seen.trySend(info) }
            override fun onStartDiscoveryFailed(type: String, error: Int) { seen.close() }
            override fun onStopDiscoveryFailed(type: String, error: Int) {}
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onServiceLost(info: NsdServiceInfo) {}
        }
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
            return emptyList()
        }
        val out = ArrayList<String>()
        try {
            withTimeoutOrNull(timeoutMs) {
                for (info in seen) resolve(nsd, info)?.host?.hostAddress?.let { if (Addresses.v4(it) != null) out += it }
            }
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        return out.distinct()
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, info: NsdServiceInfo): NsdServiceInfo? = withTimeoutOrNull(1500) {
        suspendCancellableCoroutine { c ->
            try {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, error: Int) { if (c.isActive) c.resume(null) }
                    override fun onServiceResolved(i: NsdServiceInfo) { if (c.isActive) c.resume(i) }
                })
            } catch (_: Exception) {
                if (c.isActive) c.resume(null)
            }
        }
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
