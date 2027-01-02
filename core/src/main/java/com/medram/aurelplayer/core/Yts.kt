package com.medram.aurelplayer.core

import java.security.MessageDigest
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject

/**
 * YtsTor, a server with a protocol of its own under `/yts`. Its links look like Aurel links
 * (`http://<ip>:8097/yts/k/<key>`), so signing in, finding the server again and the Aurel calls work as for
 * any link; what the app asks about the library is answered here, from YtsTor's list of it.
 */
object Yts {
    const val ROOT = "/yts"
    const val SERVICE = "YtsTor"
    const val SERVICE_TYPE = "_ytstor._tcp."
    const val PACKAGE = "com.medram.ytstor"
    const val AUTHORITY = "com.medram.ytstor.player"

    /** Where it is looked for without being announced: beside Aurel Server on one phone it takes the second. */
    val PORTS = listOf(8097, 8098)

    /** A sign-in link to a YtsTor, or an address under one. */
    fun isLink(url: String): Boolean = "$ROOT/k/" in url

    fun isRoot(base: String): Boolean = base.trimEnd('/').endsWith(ROOT)

    /** A video or picture address as YtsTor has it; any other address as it is. */
    fun media(url: String): String {
        if ("$ROOT/k/" !in url) return url
        val path = url.substringBefore('?')
        // Subtitles are asked for by their place beside the video.
        LINES.find(path)?.let { m ->
            val (id, index, format) = m.destructured
            return path.substring(0, m.range.first) + "/v1/sub/" + plain(id) + "/" + (index.toInt() - 100) + "." + format
        }
        VIDEO.find(path)?.let { return path.substring(0, it.range.first) + "/v1/file/" + plain(it.groupValues[1]) }
        SHEET.find(path)?.let { return path.substring(0, it.range.first) + "/v1/trickplay/" + plain(it.groupValues[1]) + "/" + it.groupValues[2] }
        PICTURE.find(path)?.let { return path.substring(0, it.range.first) + "/v1/picture/" + plain(it.groupValues[1]) + "/" + it.groupValues[2].lowercase() }
        return url
    }

    private fun plain(id: String) = id.replace("-", "").lowercase()

    private val LINES = Regex("/Videos/([0-9a-fA-F-]+)/[0-9a-fA-F-]+/Subtitles/(\\d+)/\\d+/Stream\\.(\\w+)$")
    private val VIDEO = Regex("/(?:Videos(?=/[^/]+/stream)|Items(?=/[^/]+/Download))/([0-9a-fA-F-]+)/(?:stream(?:\\.\\w+)?|Download)$")
    private val SHEET = Regex("/Videos/([0-9a-fA-F-]+)/Trickplay/\\d+/(\\d+)\\.jpg$")
    private val PICTURE = Regex("/Items/([0-9a-fA-F-]+)/Images/(Primary|Backdrop)(?:/\\d+)?$")
}

/** Answers, for a YtsTor link, what the app asks about a library. Requests to any other server pass untouched. */
class YtsBridge : Interceptor {
    /** The list of one link, kept for a moment: a screen asks several things at once. The time is that of its arrival. */
    @Volatile private var held: Triple<String, Long, Shelf>? = null
    /** One list is fetched at a time: the others wait for it instead of asking the phone for the same. */
    private val fetching = Any()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val seg = url.pathSegments
        val at = seg.indexOf("yts")
        if (at < 0) return chain.proceed(request)
        // Asked before there is a link. The owner lets a player in by its number, as with Quick Connect.
        when (seg.drop(at + 1).joinToString("/").lowercase()) {
            "quickconnect/enabled" -> return chain.proceed(Request.Builder().url(root(url, at, "aurel/hello")).build()).use { r ->
                reply(request, (r.isSuccessful && JSONObject(r.body.string()).optInt("Protocol") >= 2).toString())
            }
            "quickconnect/initiate" -> {
                val device = DEVICE.find(request.header("Authorization").orEmpty())?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") }.orEmpty()
                val body = JSONObject().put("device", device).toString().toRequestBody("application/json".toMediaType())
                return chain.proceed(Request.Builder().url(root(url, at, "v1/pair")).post(body).build()).use { r ->
                    if (!r.isSuccessful) reply(request, "", r.code)
                    else JSONObject(r.body.string()).let { reply(request, code(it.getString("code"), it.getString("secret"), false)) }
                }
            }
            "quickconnect/connect" -> {
                val secret = url.queryParameterNames.firstOrNull { it.equals("secret", true) }?.let(url::queryParameter).orEmpty()
                return chain.proceed(Request.Builder().url(root(url, at, "v1/pair/$secret")).build()).use { r ->
                    if (!r.isSuccessful) reply(request, "", r.code)
                    else reply(request, code("", secret, JSONObject(r.body.string()).optBoolean("approved")))
                }
            }
        }
        if (seg.getOrNull(at + 1) != "k" || seg.size <= at + 3) return chain.proceed(request)
        val rest = seg.drop(at + 3).filter { it.isNotEmpty() }
        if (rest.first() == "v1" || rest.first() == "aurel") return chain.proceed(request)

        val base = url.newBuilder().query(null).encodedPath("/" + url.encodedPathSegments.take(at + 3).joinToString("/")).build()
        val media = Yts.media(url.toString())
        if (media != url.toString()) {
            // The file is there or it is not: silence means that the connection is dead, and a new one brings the rest.
            val patient = if ("/v1/file/" in media) chain.withReadTimeout(10, java.util.concurrent.TimeUnit.SECONDS) else chain
            return patient.proceed(request.newBuilder().url(media).build())
        }
        return Answer(chain, base, request, rest.map { it.lowercase() }).answer()
    }

    private fun root(url: HttpUrl, at: Int, path: String): HttpUrl =
        url.newBuilder().query(null).encodedPath("/" + (url.encodedPathSegments.take(at + 1) + path).joinToString("/")).build()

    private fun code(code: String, secret: String, approved: Boolean) = JSONObject().put("Authenticated", approved).put("Secret", secret).put("Code", code)
        .put("DeviceId", "").put("DeviceName", "").put("AppName", "").put("AppVersion", "").put("DateAdded", "2020-01-01T00:00:00Z").toString()

    private class Failed(val response: Response) : Exception()

    private fun reply(to: Request, body: String, code: Int = 200): Response = Response.Builder().request(to).protocol(Protocol.HTTP_1_1)
        .code(code).message(if (code < 300) "OK" else "Error")
        .body((if (code == 204) "" else body).toResponseBody("application/json".toMediaType())).build()

    private class Node(val j: JSONObject) {
        val id: String = j.getString("id")
        val kind: String = j.getString("kind")
        var parent: Node? = null
        var series: Node? = null
        val children = ArrayList<Node>()
        val playable get() = kind == "movie" || kind == "episode"
        val name: String get() = j.optString("name")
        val season: Int? get() = if (j.has("season")) j.getInt("season") else null
        val episode: Int? get() = if (j.has("episode")) j.getInt("episode") else null
        val media: JSONObject? get() = j.optJSONObject("media")
        val position get() = j.optLong("position")
        val played get() = j.optBoolean("played")
        val favorite get() = j.optBoolean("favorite")
        val last get() = j.optLong("last")
        /** The entry that knows the title's year, genres and people. */
        val title: Node get() = series ?: this
        val genres: List<String> get() = strings(title.j.optJSONArray("genres"))
        fun leaves(): List<Node> = if (playable) listOf(this) else children.flatMap { it.leaves() }
        val added: Long get() = leaves().maxOfOrNull { it.j.optLong("added") } ?: 0
        val type get() = when (kind) { "movie" -> "Movie"; "series" -> "Series"; "season" -> "Season"; "episode" -> "Episode"; else -> "CollectionFolder" }
    }

    private class Shelf(list: List<JSONObject>) {
        val byId = LinkedHashMap<String, Node>()

        init {
            for (j in list) Node(j).let { byId[it.id] = it }
            for (n in byId.values) {
                n.parent = byId[n.j.optString("parent")]?.also { it.children += n }
                n.series = byId[n.j.optString("series")]
            }
        }

        val folders get() = byId.values.filter { it.kind == "folder" }
        val movies get() = folders.firstOrNull()?.children.orEmpty()
        val shows get() = folders.getOrNull(1)?.children.orEmpty()
        fun titles() = movies + shows
        fun genres() = titles().flatMap { it.genres }.distinct().sorted()
    }

    private inner class Answer(val chain: Interceptor.Chain, val base: HttpUrl, val request: Request, val p: List<String>) {
        private val query = request.url.queryParameterNames.associate { it.lowercase() to request.url.queryParameterValues(it).filterNotNull().joinToString(",") }
        private val method = request.method
        private fun q(name: String) = query[name.lowercase()]?.takeIf { it.isNotEmpty() }
        private fun list(name: String) = q(name)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        private fun limit(fallback: Int) = q("limit")?.toIntOrNull()?.coerceAtLeast(0) ?: fallback
        private val body: JSONObject by lazy {
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            runCatching { JSONObject(buffer.readUtf8()) }.getOrDefault(JSONObject())
        }

        fun answer(): Response = try {
            route() ?: reply(request, "", 404)
        } catch (e: Failed) {
            e.response
        }

        private fun ask(path: String, verb: String = "GET", send: JSONObject? = null): String {
            val url = base.newBuilder().addPathSegments(path).build()
            val made = Request.Builder().url(url).method(verb, send?.toString()?.toRequestBody("application/json".toMediaType()))
                .apply { request.header("Authorization")?.let { header("Authorization", it) } }.build()
            chain.proceed(made).use { r ->
                if (!r.isSuccessful) throw Failed(reply(request, "", r.code))
                return r.body.string()
            }
        }

        private val shelf: Shelf by lazy {
            fun kept() = held?.takeIf { it.first == base.toString() && System.nanoTime() - it.second < KEPT_NS }?.third
            kept() ?: synchronized(fetching) {
                kept() ?: Shelf(JSONObject(ask("v1/library")).getJSONArray("nodes").objects()).also { held = Triple(base.toString(), System.nanoTime(), it) }
            }
        }

        private val me: JSONObject by lazy { JSONObject(ask("v1/me")) }
        private val serverId get() = me.getString("serverId")

        private fun node(i: Int = 1): Node? = p.getOrNull(i)?.let { shelf.byId[it.replace("-", "")] }
        /** One entry with its file opened, which the list does not do. */
        private fun opened(x: Node): Node = Node(JSONObject(ask("v1/node/${x.id}"))).also { it.parent = x.parent; it.series = x.series; it.children += x.children }

        private fun ok(o: Any) = reply(request, o.toString())
        private fun done() = reply(request, "", 204)

        private fun page(all: List<Node>, total: Int = all.size, start: Int = 0, sources: Boolean = false) =
            ok(JSONObject().put("Items", JSONArray(all.map { dto(it, sources = sources) })).put("TotalRecordCount", total).put("StartIndex", start))
        private fun none() = page(emptyList())

        private fun change(x: Node, send: JSONObject) {
            ask("v1/state/${x.id}", "POST", send)
            held = null
        }

        /** What the server has of [id] after a change. */
        private fun fresh(id: String): Node {
            held = null
            return Shelf(JSONObject(ask("v1/library")).getJSONArray("nodes").objects()).byId.getValue(id)
        }

        private fun route(): Response? {
            val n = p.size
            val path = p.joinToString("/")
            return when {
                path == "system/info/public" || path == "system/info" -> info()
                path == "system/ping" || path == "branding/configuration" -> ok(JSONObject())
                path == "system/endpoint" -> ok(JSONObject().put("IsLocal", true).put("IsInNetwork", true))
                path == "users/public" -> ok(JSONArray())
                path == "quickconnect/enabled" -> ok(false)
                path == "users/me" || n == 2 && p[0] == "users" -> ok(user())
                path == "users/configuration" || path == "videos/activeencodings" -> done()
                path == "sessions" -> ok(JSONArray())
                p[0] == "sessions" -> {
                    if (method == "POST" && p.getOrNull(1) == "playing" && body.has("PositionTicks") && !body.isNull("PositionTicks")) {
                        // Said every ten seconds of a film, so the list is not fetched for it.
                        val stopped = p.getOrNull(2) == "stopped"
                        ask("v1/state/" + body.optString("ItemId").replace("-", "").lowercase(), "POST",
                            JSONObject().put("position", body.getLong("PositionTicks")).put("stopped", stopped))
                        if (stopped) held = null
                    }
                    done()
                }
                path == "userviews" -> page(shelf.folders)
                path == "items/latest" -> {
                    val list = q("parentId")?.let { shelf.byId[it.replace("-", "")]?.children } ?: shelf.titles()
                    ok(JSONArray(list.sortedByDescending { it.added }.take(limit(20)).map { dto(it) }))
                }
                path == "useritems/resume" -> page(shelf.byId.values.filter { it.playable && it.position > 0 }.sortedByDescending { it.last }.take(limit(20)))
                path == "items" -> items()
                path == "items/counts" -> ok(JSONObject().put("MovieCount", shelf.movies.size).put("SeriesCount", shelf.shows.size)
                    .put("EpisodeCount", shelf.shows.sumOf { it.leaves().size }).put("ItemCount", shelf.byId.size - 2).apply {
                        for (k in listOf("Artist", "Program", "Trailer", "Song", "Album", "MusicVideo", "BoxSet", "Book")) put("${k}Count", 0)
                    })
                path == "items/filters" -> ok(JSONObject().put("Genres", JSONArray(shelf.genres())).put("Tags", JSONArray()).put("OfficialRatings", JSONArray())
                    .put("Years", JSONArray(shelf.titles().mapNotNull { it.j.optInt("year").takeIf { y -> y > 0 } }.distinct().sorted())))
                path == "items/filters2" -> ok(JSONObject().put("Genres", JSONArray(shelf.genres().map { JSONObject().put("Name", it).put("Id", id("genre:$it")) })).put("Tags", JSONArray()))
                path == "items/suggestions" -> page(shelf.titles().shuffled().take(limit(12)))
                n == 2 && p[0] == "items" -> node()?.let { x ->
                    if (method == "DELETE") {
                        ask("v1/node/${x.id}", "DELETE")
                        held = null
                        done()
                    } else ok(dto(if (x.playable) opened(x) else x, full = true))
                }
                n == 3 && p[0] == "items" && p[2] == "playbackinfo" -> node()?.takeIf { it.playable }?.let { x ->
                    ok(JSONObject().put("MediaSources", JSONArray().put(source(opened(x)))).put("PlaySessionId", id("play:${x.id}:${System.nanoTime()}")))
                }
                // The subtitle search of the player: the phone asks its sources, and saves the one that is picked.
                n == 5 && p[0] == "items" && p[2] == "remotesearch" && p[3] == "subtitles" -> node()?.let { x ->
                    if (method == "POST") {
                        ask("v1/subadd/${x.id}", "POST", JSONObject().put("id", p[4]))
                        held = null
                        done()
                    } else ok(JSONArray(JSONObject(ask("v1/subsearch/${x.id}/${p[4]}")).getJSONArray("subtitles").objects().map { s ->
                        JSONObject().put("Id", s.getString("id")).put("Name", s.optString("name")).put("ProviderName", s.optString("provider"))
                            .put("ThreeLetterISOLanguageName", s.optString("language")).apply {
                                // What else Aurelio knows of it, under the names Jellyfin has for the same.
                                for ((from, to) in SUBTITLE_FACTS) if (s.has(from)) put(to, s.get(from))
                            }
                    }))
                }
                n == 3 && p[0] == "items" && p[2] == "similar" -> node()?.let { x ->
                    val mine = x.genres.toSet()
                    page(shelf.titles().filter { it.id != x.id && it.kind == x.kind && it.genres.any(mine::contains) }.take(limit(12)))
                } ?: none()
                n == 3 && p[0] == "items" && p[2] in setOf("intros", "collections", "themesongs", "themevideos") -> none()
                n == 3 && p[0] == "items" && p[2] in setOf("specialfeatures", "localtrailers") -> ok(JSONArray())
                path == "genres" -> shelf.genres().let { all ->
                    ok(JSONObject().put("Items", JSONArray(all.map { JSONObject().put("Name", it).put("Id", id("genre:$it")).put("Type", "Genre").put("ServerId", serverId) }))
                        .put("TotalRecordCount", all.size).put("StartIndex", 0))
                }
                path == "shows/nextup" -> {
                    val series = q("seriesId")?.let { shelf.byId[it.replace("-", "")] }
                    val resume = q("enableResumable") != "false"
                    page((series?.let { listOf(it) } ?: shelf.shows).mapNotNull { nextUp(it, resume, always = series != null) }.take(limit(20)))
                }
                n == 3 && p[0] == "shows" && p[2] == "seasons" -> node()?.let { page(it.children) }
                n == 3 && p[0] == "shows" && p[2] == "episodes" -> node()?.let { series ->
                    var list = series.leaves()
                    fun plain(s: String) = s.replace("-", "").lowercase()
                    q("seasonId")?.let { s -> list = list.filter { it.parent?.id == plain(s) } }
                    q("startItemId")?.let { s -> list = list.dropWhile { it.id != plain(s) } }
                    q("adjacentTo")?.let { a ->
                        val i = list.indexOfFirst { it.id == plain(a) }
                        list = if (i < 0) emptyList() else list.subList(maxOf(0, i - 1), minOf(list.size, i + 2))
                    }
                    page(list.take(limit(list.size)))
                }
                n == 2 && p[0] == "userplayeditems" -> node()?.let { x ->
                    change(x, JSONObject().put("played", method != "DELETE"))
                    ok(userData(fresh(x.id)))
                }
                n == 2 && p[0] == "userfavoriteitems" -> node()?.let { x ->
                    change(x, JSONObject().put("favorite", method != "DELETE"))
                    ok(userData(fresh(x.id)))
                }
                n == 3 && p[0] == "useritems" && p[2] == "userdata" -> node()?.let { x ->
                    if (method == "POST") {
                        val send = JSONObject()
                        if (body.has("PlaybackPositionTicks") && !body.isNull("PlaybackPositionTicks")) send.put("resume", body.getLong("PlaybackPositionTicks"))
                        if (body.has("Played") && !body.isNull("Played")) send.put("played", body.getBoolean("Played"))
                        change(x, send)
                    }
                    ok(userData(fresh(x.id)))
                }
                n == 2 && p[0] == "mediasegments" -> node()?.takeIf { it.playable }?.let { segments(opened(it)) } ?: none()
                path == "studios" || path == "shows/upcoming" || p[0] == "persons" || p[0] == "playlists" -> none()
                path == "movies/recommendations" || path == "syncplay/list" -> ok(JSONArray())
                p[0] == "displaypreferences" -> ok(JSONObject().put("Id", p.getOrElse(1) { "usersettings" }).put("CustomPrefs", JSONObject())
                    .put("SortBy", "SortName").put("SortOrder", "Ascending").put("RememberIndexing", false).put("RememberSorting", false)
                    .put("PrimaryImageHeight", 250).put("PrimaryImageWidth", 250).put("ScrollDirection", "Horizontal").put("ShowBackdrop", true)
                    .put("ShowSidebar", false))
                else -> null
            }
        }

        /** The intro, recap and credits the phone knows of; none from one before 1.1.66. */
        private fun segments(x: Node): Response {
            val all = x.j.optJSONArray("segments")?.objects().orEmpty().mapIndexed { i, s ->
                JSONObject().put("Id", id("segment:${x.id}:$i")).put("ItemId", x.id).put("Type", s.getString("type"))
                    .put("StartTicks", s.getLong("start") * 10_000).put("EndTicks", s.getLong("end") * 10_000)
            }
            return ok(JSONObject().put("Items", JSONArray(all)).put("TotalRecordCount", all.size).put("StartIndex", 0))
        }

        private fun info(): Response {
            val url = base.newBuilder().encodedPath("/" + base.encodedPathSegments.dropLast(2).joinToString("/") + "/aurel/hello").build()
            val hello = chain.proceed(Request.Builder().url(url).build()).use { r ->
                if (!r.isSuccessful) throw Failed(reply(request, "", r.code))
                JSONObject(r.body.string())
            }
            // The version is what the app's library code expects of a server, not YtsTor's own.
            return ok(JSONObject().put("Id", hello.getString("Id")).put("ServerName", hello.optString("ServerName")).put("Version", "10.11.0")
                .put("ProductName", Yts.SERVICE).put("OperatingSystem", "Android").put("StartupWizardCompleted", true))
        }

        private fun nextUp(series: Node, resume: Boolean, always: Boolean): Node? {
            val episodes = series.leaves().filter { it.season != 0 }
            val last = episodes.indices.filter { episodes[it].played || episodes[it].position > 0 }.maxByOrNull { episodes[it].last }
            // A show nobody started is not "next".
            if (last == null) return episodes.firstOrNull().takeIf { always }
            val here = episodes[last]
            if (resume && here.position > 0) return here
            return episodes.drop(last + 1).firstOrNull { !it.played }
        }

        private fun items(): Response {
            val ids = list("ids")
            if (ids.isNotEmpty()) return page(ids.mapNotNull { shelf.byId[it.replace("-", "")] })
            val parent = q("parentId")?.let { shelf.byId[it.replace("-", "")] ?: return none() }
            val without = list("excludeItemTypes").map { it.lowercase() }.toSet()
            val types = list("includeItemTypes").map { it.lowercase() }.toSet()
            val search = q("searchTerm")?.let(::words)
            val deep = q("recursive") == "true" || search != null || types.isNotEmpty()
            fun under(x: Node): List<Node> = x.children + x.children.flatMap(::under)
            var found: List<Node> = when {
                parent != null -> if (deep) under(parent) else parent.children
                deep -> shelf.folders.flatMap(::under)
                else -> shelf.folders
            }
            if (types.isNotEmpty()) found = found.filter { it.type.lowercase() in types }
            else if (deep) found = found.filter { it.kind == "movie" || it.kind == "series" }
            if (without.isNotEmpty()) found = found.filter { it.type.lowercase() !in without }
            q("nameStartsWith")?.let { s -> found = found.filter { it.name.startsWith(s, true) } }
            val people = list("personIds").map { it.replace("-", "").lowercase() }.toSet()
            if (people.isNotEmpty()) found = found.filter { x -> (strings(x.title.j.optJSONArray("cast")) + strings(x.title.j.optJSONArray("directors"))).any { id("person:$it") in people } }
            if (search != null) found = found.filter { words(it.name).contains(search) }
            val filters = list("filters").map { it.lowercase() }.toMutableSet()
            if (q("isFavorite") == "true") filters += "isfavorite"
            if (q("isPlayed") == "true") filters += "isplayed"
            if (q("isPlayed") == "false") filters += "isunplayed"
            for (f in filters) found = found.filter { x ->
                when (f) {
                    "isplayed" -> x.leaves().all { it.played }
                    "isunplayed" -> !x.leaves().all { it.played }
                    "isfavorite", "isfavoriteorlikes" -> x.favorite
                    "isresumable" -> x.leaves().any { it.position > 0 }
                    else -> true
                }
            }
            val genres = list("genres").flatMap { it.split('|') }.toSet() + list("genreIds").mapNotNull { g -> shelf.genres().firstOrNull { id("genre:$it") == g.replace("-", "").lowercase() } }
            if (genres.isNotEmpty()) found = found.filter { x -> x.genres.any(genres::contains) }
            val years = list("years").mapNotNull { it.toIntOrNull() }.toSet()
            if (years.isNotEmpty()) found = found.filter { it.title.j.optInt("year") in years }
            list("sortBy").firstOrNull()?.lowercase()?.let { by ->
                val order: Comparator<Node> = when (by) {
                    "datecreated", "datelastcontentadded" -> compareBy { it.added }
                    "premieredate", "productionyear" -> compareBy { it.title.j.optInt("year") }
                    "communityrating" -> compareBy { it.title.j.optDouble("rating", 0.0) }
                    "dateplayed" -> compareBy { x -> x.leaves().maxOfOrNull { it.last } ?: 0 }
                    "runtime" -> compareBy { it.media?.optLong("ms") ?: 0 }
                    // Episodes by their numbers: "Episode 10" does not come before "Episode 2".
                    else -> compareBy({ it.title.name.lowercase() }, { it.season ?: -1 }, { it.episode ?: -1 })
                }
                found = if (by == "random") found.shuffled() else found.sortedWith(order)
                if (list("sortOrder").firstOrNull().equals("Descending", true)) found = found.reversed()
            }
            val start = q("startIndex")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            // A player that saves a season for later asks for the files along with the list.
            val sources = list("fields").any { it.equals("MediaSources", true) }
            val shown = found.drop(start).take(limit(found.size)).map { if (sources && it.playable) opened(it) else it }
            return page(shown, found.size, start, sources)
        }

        private fun userData(x: Node): JSONObject {
            val leaves = x.leaves()
            val unplayed = leaves.count { !it.played }
            return JSONObject().put("Key", x.id).put("ItemId", x.id).put("PlaybackPositionTicks", x.position).put("PlayCount", x.j.optInt("playCount"))
                .put("IsFavorite", x.favorite).put("Played", if (x.playable) x.played else leaves.isNotEmpty() && unplayed == 0)
                .apply { if (!x.playable) put("UnplayedItemCount", unplayed) }
        }

        private fun dto(x: Node, full: Boolean = false, sources: Boolean = full): JSONObject {
            val o = JSONObject().put("Id", x.id).put("Name", x.name).put("Type", x.type).put("ServerId", serverId)
                .put("IsFolder", !x.playable).put("MediaType", if (x.playable) "Video" else "Unknown").put("LocationType", "FileSystem")
                .put("UserData", userData(x))
            x.parent?.let { o.put("ParentId", it.id) }
            if (x.kind == "folder") return o.put("CollectionType", if (x.id == shelf.folders.first().id) "movies" else "tvshows").put("ChildCount", x.children.size)
            val top = x.title
            val info = top.j
            val pictured = info.optBoolean("pictured")
            val tags = JSONObject()
            if (x.kind == "movie" || x.kind == "series") {
                if (pictured) { tags.put("Primary", x.id); o.put("BackdropImageTags", JSONArray().put(x.id)) }
                if (info.has("year")) o.put("ProductionYear", info.getInt("year"))
                if (info.has("rating")) o.put("CommunityRating", info.getDouble("rating"))
                o.put("Genres", JSONArray(x.genres)).put("Overview", info.opt("overview") ?: JSONObject.NULL)
                info.optString("imdb").takeIf { it.isNotEmpty() }?.let { o.put("ProviderIds", JSONObject().put("Imdb", it)) }
            }
            o.put("ImageTags", tags)
            if (x.series != null) {
                o.put("SeriesId", top.id).put("SeriesName", top.name)
                if (pictured) o.put("SeriesPrimaryImageTag", top.id).put("ParentBackdropItemId", top.id).put("ParentBackdropImageTags", JSONArray().put(top.id))
            }
            if (x.kind == "season") o.put("IndexNumber", x.season).put("ChildCount", x.children.size)
            if (x.kind == "series") o.put("ChildCount", x.children.size)
            if (x.kind == "episode") o.put("IndexNumber", x.episode).put("ParentIndexNumber", x.season).put("SeasonId", x.parent?.id).put("SeasonName", x.parent?.name)
            x.media?.let { media ->
                o.put("Container", media.optString("name").substringAfterLast('.').lowercase())
                if (!media.has("tracks")) return@let
                if (media.optLong("ms") > 0) o.put("RunTimeTicks", media.getLong("ms") * 10_000)
                val source = source(x)
                o.put("MediaStreams", source.getJSONArray("MediaStreams"))
                if (sources) o.put("MediaSources", JSONArray().put(source))
            }
            if (full) {
                x.j.optJSONArray("chapters")?.let { all ->
                    o.put("Chapters", JSONArray(all.objects().map { JSONObject().put("Name", it.optString("name")).put("StartPositionTicks", it.getLong("ms") * 10_000)
                        .put("ImageDateModified", "1970-01-01T00:00:00Z") }))
                }
                x.j.optJSONObject("trickplay")?.let { t ->
                    val sheets = JSONObject().put("Width", t.getInt("width")).put("Height", t.getInt("height")).put("TileWidth", t.getInt("tileW"))
                        .put("TileHeight", t.getInt("tileH")).put("ThumbnailCount", t.getInt("count")).put("Interval", t.getInt("interval")).put("Bandwidth", 0)
                    o.put("Trickplay", JSONObject().put(x.id, JSONObject().put(t.getInt("width").toString(), sheets)))
                }
                fun people(key: String, kind: String) = strings(info.optJSONArray(key)).map { JSONObject().put("Name", it).put("Id", id("person:$it")).put("Type", kind) }
                o.put("People", JSONArray(people("directors", "Director") + people("cast", "Actor")))
                o.put("CanDelete", me.optBoolean("admin") && (x.kind == "movie" || x.kind == "series"))
            }
            return o
        }

        private fun source(x: Node): JSONObject {
            val media = x.media ?: JSONObject()
            val file = media.optString("name")
            val tracks = media.optJSONArray("tracks")?.objects().orEmpty()
            val streams = JSONArray()
            tracks.forEachIndexed { index, t ->
                val kind = t.getString("k")
                streams.put(stream(index, kind, t.getString("c"), t.opt("l") as? String, tracks.indexOfFirst { it.getString("k") == kind } == index).apply {
                    if (kind == "Video") put("Width", t.optInt("w")).put("Height", t.optInt("h"))
                    if (kind == "Audio") put("Channels", t.optInt("n"))
                })
            }
            media.optJSONArray("subs")?.objects().orEmpty().forEachIndexed { i, sub ->
                val number = SUBTITLES + i
                val format = sub.getString("format")
                streams.put(stream(number, "Subtitle", if (format == "srt") "subrip" else format, sub.opt("language") as? String, false)
                    .put("IsExternal", true).put("IsTextSubtitleStream", true).put("SupportsExternalStream", true).put("DeliveryMethod", "External")
                    .put("DeliveryUrl", "/v1/sub/${x.id}/$i.$format").put("IsExternalUrl", false))
            }
            val size = media.optLong("size")
            val ms = media.optLong("ms")
            return JSONObject().put("Id", x.id).put("Name", file.substringBeforeLast('.')).put("Path", file).put("Protocol", "File").put("Type", "Default")
                .put("Container", file.substringAfterLast('.').lowercase()).put("Size", size).put("IsRemote", false).put("RunTimeTicks", ms * 10_000)
                .put("Bitrate", if (ms > 0) (size * 8000 / ms).coerceAtMost(Int.MAX_VALUE.toLong()) else 0)
                .put("SupportsDirectPlay", true).put("SupportsDirectStream", true).put("SupportsTranscoding", false).put("SupportsProbing", false)
                .put("ReadAtNativeFramerate", false).put("IgnoreDts", false).put("IgnoreIndex", false).put("GenPtsInput", false).put("IsInfiniteStream", false)
                .put("RequiresOpening", false).put("RequiresClosing", false).put("RequiresLooping", false).put("HasSegments", false)
                .put("UseMostCompatibleTranscodingProfile", false).put("TranscodingSubProtocol", "http").put("MediaStreams", streams)
        }

        private fun stream(index: Int, kind: String, codec: String, language: String?, isDefault: Boolean) = JSONObject()
            .put("Index", index).put("Type", kind).put("Codec", codec).put("Language", language ?: JSONObject.NULL)
            .put("DisplayTitle", listOfNotNull(language, codec.uppercase()).joinToString(" · "))
            .put("IsDefault", isDefault).put("IsForced", false).put("IsExternal", false).put("IsInterlaced", false).put("IsHearingImpaired", false)
            .put("IsOriginal", false).put("IsTextSubtitleStream", kind == "Subtitle").put("SupportsExternalStream", false)
            .put("VideoRange", "Unknown").put("VideoRangeType", "Unknown").put("AudioSpatialFormat", "None")

        private fun user(): JSONObject {
            val admin = me.optBoolean("admin")
            val policy = JSONObject().put("IsAdministrator", admin).put("EnableContentDeletion", admin).put("IsHidden", false).put("IsDisabled", false)
            for (name in listOf("EnableCollectionManagement", "EnableSubtitleManagement", "EnableLyricManagement", "EnableRemoteControlOfOtherUsers",
                "EnableSharedDeviceControl", "EnableLiveTvManagement", "EnableLiveTvAccess", "EnableSyncTranscoding", "EnableMediaConversion", "EnablePublicSharing",
                "EnableAudioPlaybackTranscoding", "EnableVideoPlaybackTranscoding", "ForceRemoteSourceTranscoding", "EnablePlaybackRemuxing")) policy.put(name, false)
            for (name in listOf("EnableUserPreferenceAccess", "EnableRemoteAccess", "EnableMediaPlayback", "EnableContentDownloading", "EnableAllDevices",
                "EnableAllChannels", "EnableAllFolders")) policy.put(name, true)
            for (name in listOf("BlockedTags", "AllowedTags", "AccessSchedules", "BlockUnratedItems", "EnableContentDeletionFromFolders", "EnabledDevices",
                "EnabledChannels", "EnabledFolders", "BlockedMediaFolders", "BlockedChannels")) policy.put(name, JSONArray())
            for (name in listOf("InvalidLoginAttemptCount", "LoginAttemptsBeforeLockout", "MaxActiveSessions", "RemoteClientBitrateLimit")) policy.put(name, 0)
            policy.put("AuthenticationProviderId", "YtsTor").put("PasswordResetProviderId", "YtsTor").put("SyncPlayAccess", "None")
            val has = me.optBoolean("hasPassword")
            return JSONObject().put("Id", me.getString("id")).put("Name", me.getString("name")).put("ServerId", serverId)
                .put("HasPassword", has).put("HasConfiguredPassword", has).put("HasConfiguredEasyPassword", false)
                .put("Configuration", JSONObject().put("PlayDefaultAudioTrack", true).put("SubtitleMode", "Default").put("DisplayMissingEpisodes", false)
                    .put("GroupedFolders", JSONArray()).put("DisplayCollectionsView", false).put("EnableLocalPassword", false).put("OrderedViews", JSONArray())
                    .put("LatestItemsExcludes", JSONArray()).put("MyMediaExcludes", JSONArray()).put("HidePlayedInLatest", false)
                    .put("RememberAudioSelections", true).put("RememberSubtitleSelections", true).put("EnableNextEpisodeAutoPlay", true))
                .put("Policy", policy)
        }
    }

    private companion object {
        const val KEPT_NS = 10_000_000_000L
        const val SUBTITLES = 100
        val SUBTITLE_FACTS = listOf(
            "hearingImpaired" to "HearingImpaired", "forced" to "Forced", "exact" to "IsHashMatch", "format" to "Format",
            "downloads" to "DownloadCount", "rating" to "CommunityRating", "fps" to "FrameRate", "author" to "Author",
        )
        val DEVICE = Regex("""\bDevice="([^"]*)"""")

        /** The ids YtsTor gives its titles are made the same way; genres and people get theirs here. */
        fun id(of: String): String = MessageDigest.getInstance("MD5").digest("aurel:$of".toByteArray()).joinToString("") { "%02x".format(it) }

        fun words(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

        fun strings(a: JSONArray?): List<String> = if (a == null) emptyList() else List(a.length()) { a.getString(it) }

        fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
    }
}
