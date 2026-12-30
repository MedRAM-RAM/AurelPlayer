package com.medram.aurelplayer.core

import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.json.JSONArray
import org.json.JSONObject

/** What runs the signed-in library. */
sealed interface Host {
    /** Not known yet, or nobody is signed in. */
    data object Unknown : Host

    /** Jellyfin alone. */
    data object Jellyfin : Host

    /** An Aurel Server from before it answered what this app asks. */
    data class Old(val version: String) : Host

    /**
     * Aurel Server. Whoever [asks] may ask for titles, whoever [rules] may also stop what others asked for.
     * [people]: whoever came in as somebody else may go on as a person of their own; a [guest] has done so.
     * [picks]: may look through what the search sites have, and choose a copy by hand.
     */
    data class Aurel(val version: String, val asks: Boolean, val rules: Boolean, val people: Boolean = false, val guest: Boolean = false, val picks: Boolean = false) : Host
}

/** Why Aurel Server did not do what it was asked. */
enum class Refusal(internal val api: String) {
    NOT_ALLOWED("not_allowed"), NOT_ADMIN("not_admin"), GONE("gone"), OFF("off"), NO_FOLDER("no_folder"), UNKNOWN_TITLE("unknown_title"), NO_INTERNET("no_internet"),
    SIGNED_OUT("signed_out"), BAD_NAME("bad_name"), TOO_MANY("too_many"), FAILED("failed"),
}

class Refused(val why: Refusal) : Exception(why.name)

/**
 * Aurel Server's own side of the signed-in library: titles to ask for, what is on its way, and how the server is doing. Its
 * gateway answers beside Jellyfin on [port]. A link leads there anyway; an account shows it its Jellyfin token, and only once
 * the gateway has named the very server the account is on.
 */
class AurelServer(private val client: JellyfinClient, private val port: Int = AurelLink.GATEWAY_PORT) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        // Adding a series makes the server ask others first, one after the other.
        .readTimeout(75, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    /** For a question the server itself has to ask many sites for. */
    private val patient = http.newBuilder().readTimeout(200, TimeUnit.SECONDS).build()

    private val _host = MutableStateFlow<Host>(Host.Unknown)
    val host: StateFlow<Host> = _host.asStateFlow()

    private val looking = Mutex()
    /** The server and the user [host] is about. */
    private var about: Pair<String, UUID>? = null

    /** Finds out what runs the library. What was known of it stays while the server is away. */
    suspend fun look() = looking.withLock {
        val s = client.session?.takeIf { it.serverId.isNotEmpty() }
        val now = s?.let { it.serverId to it.userId }
        if (now != about) {
            about = now
            _host.value = Host.Unknown
        }
        if (s == null) return@withLock
        val base = root(s)
        val hello = base?.let { client.locator.check(it, s.serverId, gateway = true) }
        val found = when {
            hello != null && hello.api < LEVEL -> Host.Old(hello.version)
            hello != null -> try {
                val o = call(s, "info")
                Host.Aurel(o.optString("version"), o.optBoolean("request"), o.optBoolean("manage"), o.optBoolean("people"), o.optBoolean("guest"), picks = hello.api >= PICKS && o.optBoolean("manage"))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            // A link is the gateway, so without its answer the server is away. An account may stand on any Jellyfin.
            s.isAurelLink || base != null && client.locator.check(s.serverUrl, s.serverId) == null -> null
            else -> Host.Jellyfin
        }
        if (found != null && client.session?.let { it.serverId to it.userId } == now) _host.value = found
    }

    /**
     * Makes a person called [name] on the server, who may watch what the signed-in one may and has a history of their own.
     * The answer is that person's link.
     */
    suspend fun person(name: String): String {
        val s = client.session ?: throw Refused(Refusal.SIGNED_OUT)
        val base = root(s) ?: throw IOException("No gateway")
        val key = ask("person", emptyList(), JSONObject().put("name", name)).optString("key")
        return "$base/k/$key".takeIf(AurelLink::isAurelLink) ?: throw Refused(Refusal.FAILED)
    }

    // ---- To ask for ----

    /** A page of a list, beginning at [from]. In [Catalog.YEAR] the [genre] is the year. */
    suspend fun discover(series: Boolean, catalog: Catalog, genre: String? = null, from: Int = 0): Wishes =
        WishAnswers.wishes(get("discover", "type" to type(series), "list" to catalog.api, "genre" to genre, "skip" to from.takeIf { it > 0 }?.toString(), "page" to "1"))

    /** Films and series called [words], the best matches of both first. */
    suspend fun find(words: String): List<Wish> = coroutineScope {
        val both = listOf(false, true).map { series -> async { runCatching { WishAnswers.wishes(get("discover", "type" to type(series), "search" to words)).items } } }.map { it.await() }
        if (both.all { it.isFailure }) throw both.first().exceptionOrNull()!!
        both.flatMap { it.getOrDefault(emptyList()).withIndex() }.sortedBy { it.index }.map { it.value }.distinctBy { it.imdb }
    }

    suspend fun title(imdb: String, series: Boolean): WishDetails = WishAnswers.details(get("title", "type" to type(series), "imdb" to imdb)) ?: throw Refused(Refusal.UNKNOWN_TITLE)

    /** The library's id of a title, null when it is not there. */
    suspend fun item(imdb: String): UUID? = get("item", "imdb" to imdb).optString("item").toUUIDOrNull()

    /** Asks for a film, or for [part] of a series or the [seasons] picked from it. When it is [quiet] the server does not search: a copy is about to be picked by hand. */
    suspend fun ask(wish: Wish, part: Part = Part.ALL, seasons: List<Int> = emptyList(), quiet: Boolean = false) {
        val body = JSONObject().put("imdb", wish.imdb).put("type", type(wish.series)).put("name", wish.name).put("year", wish.year)
        if (wish.series) if (seasons.isEmpty()) body.put("what", part.api) else body.put("seasons", JSONArray(seasons))
        if (quiet) body.put("quiet", true)
        post("request", body)
    }

    /** All that the search sites have of a film, a [season] or one [episode] of it. They are asked now, which may take minutes. */
    suspend fun releases(imdb: String, season: Int? = null, episode: Int? = null): List<Release> {
        val query = listOf("imdb" to imdb, "season" to season?.toString(), "episode" to episode?.toString())
        return WishAnswers.releases(client.io(retry = false) { call(client.session ?: throw Refused(Refusal.SIGNED_OUT), "releases", query, on = patient) })
    }

    /** Downloads this copy, whatever the server would choose itself. */
    suspend fun grab(imdb: String, release: Release) = post("grab", JSONObject().put("imdb", imdb).put("guid", release.guid).put("indexerId", release.indexerId))

    // ---- What is coming ----

    suspend fun arrivals(): Arrivals = WishAnswers.arrivals(get("downloads"))

    suspend fun awaited(): AwaitedList = WishAnswers.awaited(get("wanted"))

    /** Looks for a title again that was not found so far. */
    suspend fun searchAgain(imdb: String) = post("search", JSONObject().put("imdb", imdb))

    /** Gives this download up and looks for another copy. */
    suspend fun another(arrival: Arrival) = post("another", arrival.body())

    /** Ends a download; nobody waits for it any more. */
    suspend fun cancel(arrival: Arrival) = post("cancel", arrival.body())

    /** Takes a request back. What is in the library of it stays. */
    suspend fun takeBack(imdb: String) = post("forget", JSONObject().put("imdb", imdb))

    // ---- The server ----

    suspend fun status(): ServerStatus = WishAnswers.status(get("status"))

    suspend fun start(part: String) = post("start", JSONObject().put("service", part))

    /**
     * Tells the owner's phone that this device waits at [server] to be let in with [code]. True when the owner sees it there.
     * No credential is involved: the owner compares the number and allows it.
     */
    suspend fun announce(server: ServerLocator.Found, code: String): Boolean = withContext(Dispatchers.IO) {
        // YtsTor shows the number by itself.
        if (Yts.isRoot(server.base)) return@withContext true
        try {
            val gate = beside(server.origin) ?: return@withContext false
            if ((client.locator.check(gate, server.serverId, gateway = true)?.api ?: 0) < LEVEL) return@withContext false
            val body = JSONObject().put("code", code).put("device", client.api.deviceInfo.name).toString().toRequestBody(json)
            http.newCall(Request.Builder().url("$gate/aurel/pair").post(body).build()).await().use { it.isSuccessful && JSONObject(it.body.string()).optBoolean("shown") }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun Arrival.body() = JSONObject().put("service", service).put("id", id)

    private fun type(series: Boolean) = if (series) "series" else "movie"

    /** The gateway beside a Jellyfin server. Behind an encrypted address there is somebody's own proxy, and nothing may be sent past it in the clear. */
    private fun beside(origin: String): String? {
        if (origin.startsWith("https://")) return null
        val host = Addresses.host(origin)
        return "http://${if (host.contains(':')) "[$host]" else host}:$port"
    }

    private fun root(s: Session): String? = if (s.isAurelLink) s.serverUrl.substringBeforeLast("/k/") else beside(s.origin)

    private suspend fun get(name: String, vararg query: Pair<String, String?>): JSONObject = ask(name, query.toList(), null)

    private suspend fun post(name: String, body: JSONObject) {
        ask(name, emptyList(), body)
    }

    private suspend fun ask(name: String, query: List<Pair<String, String?>>, body: JSONObject?): JSONObject {
        fun session() = client.session ?: throw Refused(Refusal.SIGNED_OUT)
        // Only a link's gateway is the server itself, whose silence means that it is away. What changes something is not said twice.
        return if (session().isAurelLink) client.io(retry = body == null) { call(session(), name, query, body) } else call(session(), name, query, body)
    }

    private suspend fun call(s: Session, name: String, query: List<Pair<String, String?>> = emptyList(), body: JSONObject? = null, on: OkHttpClient = http): JSONObject = withContext(Dispatchers.IO) {
        val base = (if (s.isAurelLink) s.serverUrl else beside(s.origin)) ?: throw IOException("No gateway")
        val url = "$base/aurel/api/$name".toHttpUrl().newBuilder().apply { query.forEach { (key, value) -> if (value != null) addQueryParameter(key, value) } }.build()
        val request = Request.Builder().url(url).header(AuthHeader.NAME, client.authHeader())
        if (body != null) request.post(body.toString().toRequestBody(json))
        on.newCall(request.build()).await().use { r ->
            val o = runCatching { JSONObject(r.body.string()) }.getOrNull()
            if (r.isSuccessful && o != null) return@withContext o
            val reason = o?.optString("reason")
            throw Refused(Refusal.entries.find { it.api == reason } ?: Refusal.FAILED)
        }
    }

    private companion object {
        /** The level of the gateway's calls this app speaks (Aurel Server 5.3.02). */
        const val LEVEL = 2
        /** The level that lists releases and takes the one that is picked (Aurel Server 5.6.11). */
        const val PICKS = 4
        val json = "application/json".toMediaType()
    }
}
