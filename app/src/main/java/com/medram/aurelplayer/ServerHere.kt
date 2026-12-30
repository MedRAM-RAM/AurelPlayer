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
 * Aurel Server and YtsTor on this very device. Each says who has an account there and hands over that person's link without either app
 * leaving the screen, and starts the library when it does not run. The link leads through 127.0.0.1, which needs neither
 * Wi-Fi nor internet.
 */
class ServerHere(private val ctx: Context, private val client: JellyfinClient) {
    /** A server app that can be asked, by its content provider and package. */
    enum class Server(val title: String, val authority: String, val pkg: String) {
        AUREL("Aurel Server", ServerHere.AUTHORITY, AurelLink.SERVER_PACKAGE),
        YTSTOR("YtsTor", Yts.AUTHORITY, Yts.PACKAGE),
    }

    data class Person(val id: String, val name: String, val server: Server = Server.AUREL)

    enum class Why { OFF, GATEWAY, NO_USER, CALLER, SLOW, FAILED }

    class Refused(val why: Why, val server: Server = Server.AUREL) : Exception(why.name)

    /** The servers here that can be asked this way. Only each server's own package counts under its name. */
    val servers: List<Server>
        get() = Server.entries.filter { s -> runCatching { ctx.packageManager.resolveContentProvider(s.authority, 0)?.packageName == s.pkg }.getOrDefault(false) }

    /** Everyone with an account on [server]. [onStarting] is called when the library has to be started first. */
    suspend fun people(server: Server = Server.AUREL, onStarting: () -> Unit = {}): List<Person> = ask(server, "people", null, onStarting) { b ->
        val all = JSONArray(b.getString("people") ?: "[]")
        List(all.length()) { all.getJSONObject(it) }.map { Person(it.getString("id"), it.getString("name"), server) }.ifEmpty { null }
    }

    /** Signs [person] in on this device. */
    suspend fun enter(person: Person, onStarting: () -> Unit = {}): Session {
        val answer = ask(person.server, "link", person.id, onStarting) { b -> b.takeIf { it.getString("key") != null } }
        val port = answer.getInt("port", AurelLink.GATEWAY_PORT)
        if (port !in 1..65535) throw Refused(Why.FAILED, person.server)
        val local = AurelLink.local(answer.getString("key")!!, port)
        val link = if (person.server == Server.YTSTOR) local.replace("/k/", "${Yts.ROOT}/k/") else local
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
    private suspend fun <T : Any> ask(server: Server, method: String, arg: String?, onStarting: () -> Unit, read: (Bundle) -> T?): T {
        val end = SystemClock.elapsedRealtime() + PATIENCE_MS
        var silent = 0
        while (true) {
            val b = withContext(Dispatchers.IO) { call(server, method, arg) }
            if (b == null) {
                // It is being updated, or its first start went wrong: Android has it back in a moment.
                if (++silent == TRIES) throw Refused(Why.FAILED, server)
            } else {
                silent = 0
                read(b)?.let { return it }
                when (b.getString("error")) {
                    "starting" -> onStarting()
                    "off" -> throw Refused(Why.OFF, server)
                    "gateway" -> throw Refused(Why.GATEWAY, server)
                    "no_user" -> throw Refused(Why.NO_USER, server)
                    "caller" -> throw Refused(Why.CALLER, server)
                    else -> throw Refused(Why.FAILED, server)
                }
            }
            if (SystemClock.elapsedRealtime() > end) throw Refused(Why.SLOW, server)
            delay(1_500)
        }
    }

    /** One question. "Unstable" is Android's word for: when the other app dies meanwhile, this one lives on and gets no answer. */
    private fun call(server: Server, method: String, arg: String?): Bundle? = runCatching {
        ctx.contentResolver.acquireUnstableContentProviderClient(server.authority)?.let { c ->
            try { c.call(method, arg, null) } finally { c.close() }
        }
    }.getOrNull()

    companion object {
        const val AUTHORITY = "com.medram.aurelserver.player"
        private const val PATIENCE_MS = 90_000L
        private const val TRIES = 4
    }
}
