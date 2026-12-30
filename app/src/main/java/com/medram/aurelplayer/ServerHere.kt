package com.medram.aurelplayer

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import com.medram.aurelplayer.core.AurelLink
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.Yts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.json.JSONArray

/**
 * Aurel Server on this very device. It says who has an account there and hands over that person's link without either app
 * leaving the screen, and starts the library when it does not run. The link leads through 127.0.0.1, which needs neither
 * Wi-Fi nor internet.
 */
class ServerHere(private val ctx: Context, private val client: JellyfinClient) {
    data class Person(val id: String, val name: String)

    enum class Why { OFF, GATEWAY, NO_USER, CALLER, SLOW, FAILED }

    class Refused(val why: Why) : Exception(why.name)

    /** The server app here that can be asked this way. Only each server's own package counts under its name. */
    private val server: Pair<String, String>?
        get() = SERVERS.firstOrNull { (authority, pkg) -> runCatching { ctx.packageManager.resolveContentProvider(authority, 0)?.packageName == pkg }.getOrDefault(false) }

    /** Whether one is there and new enough to be asked this way. */
    val answers: Boolean get() = server != null

    /** The app of that server, to open it. */
    val appPackage: String? get() = server?.second

    /** Everyone with an account there. [onStarting] is called when the library has to be started first. */
    suspend fun people(onStarting: () -> Unit = {}): List<Person> = ask("people", null, onStarting) { b ->
        val all = JSONArray(b.getString("people") ?: "[]")
        List(all.length()) { all.getJSONObject(it) }.map { Person(it.getString("id"), it.getString("name")) }.ifEmpty { null }
    }

    /** Signs [person] in on this device. */
    suspend fun enter(person: Person, onStarting: () -> Unit = {}): Session {
        val answer = ask("link", person.id, onStarting) { b -> b.takeIf { it.getString("key") != null } }
        val port = answer.getInt("port", AurelLink.GATEWAY_PORT)
        if (port !in 1..65535) throw Refused(Why.FAILED)
        val local = AurelLink.local(answer.getString("key")!!, port)
        val link = if (appPackage == Yts.PACKAGE) local.replace("/k/", "${Yts.ROOT}/k/") else local
        // The first request signs this app in on the server, which a slow phone may not finish in time; the next one finds it done.
        repeat(TRIES - 1) {
            try {
                return client.linkLogin(link, answer.getString("serverId").orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is InvalidStatusException && e.status in listOf(401, 403, 404)) throw e
                delay(1_500)
            }
        }
        return client.linkLogin(link, answer.getString("serverId").orEmpty())
    }

    /** Asks until there is something to [read]: the library can take a minute to start. */
    private suspend fun <T : Any> ask(method: String, arg: String?, onStarting: () -> Unit, read: (Bundle) -> T?): T {
        val end = SystemClock.elapsedRealtime() + PATIENCE_MS
        var silent = 0
        while (true) {
            val b = withContext(Dispatchers.IO) { call(method, arg) }
            if (b == null) {
                // It is being updated, or its first start went wrong: Android has it back in a moment.
                if (++silent == TRIES) throw Refused(Why.FAILED)
            } else {
                silent = 0
                read(b)?.let { return it }
                when (b.getString("error")) {
                    "starting" -> onStarting()
                    "off" -> throw Refused(Why.OFF)
                    "gateway" -> throw Refused(Why.GATEWAY)
                    "no_user" -> throw Refused(Why.NO_USER)
                    "caller" -> throw Refused(Why.CALLER)
                    else -> throw Refused(Why.FAILED)
                }
            }
            if (SystemClock.elapsedRealtime() > end) throw Refused(Why.SLOW)
            delay(1_500)
        }
    }

    /** One question. "Unstable" is Android's word for: when the other app dies meanwhile, this one lives on and gets no answer. */
    private fun call(method: String, arg: String?): Bundle? = runCatching {
        ctx.contentResolver.acquireUnstableContentProviderClient(server?.first ?: AUTHORITY)?.let { server ->
            try { server.call(method, arg, null) } finally { server.close() }
        }
    }.getOrNull()

    companion object {
        const val AUTHORITY = "com.medram.aurelserver.player"
        /** Provider and package of Aurel Server, then of YtsTor, which answers the same questions. */
        private val SERVERS = listOf(AUTHORITY to AurelLink.SERVER_PACKAGE, Yts.AUTHORITY to Yts.PACKAGE)
        private const val PATIENCE_MS = 90_000L
        private const val TRIES = 4
    }
}
