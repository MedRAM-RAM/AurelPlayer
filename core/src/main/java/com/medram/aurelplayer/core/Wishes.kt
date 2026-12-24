package com.medram.aurelplayer.core

import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.json.JSONArray
import org.json.JSONObject

/** Where a title stands: nobody waits for it, somebody does (for all of it or for a part), or it is in the library. */
enum class Standing { NONE, WANTED, HERE }

/** A film or series of the world outside the library, known by its IMDb id. */
data class Wish(
    val imdb: String,
    val series: Boolean,
    val name: String,
    /** "2019", or "2019–2023" for a series. */
    val year: String = "",
    val rating: Float? = null,
    /** English names, as the lists have them. */
    val genres: List<String> = emptyList(),
    val overview: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val standing: Standing = Standing.NONE,
)

/** A page of a list. [next] is where the following one starts, null at the end. */
data class Wishes(val items: List<Wish>, val next: Int? = null)

/** The lists to discover titles in. */
enum class Catalog(internal val api: String) { POPULAR("top"), RATED("imdbRating"), NEW("latest"), YEAR("year") }

data class WishSeason(val number: Int, val total: Int, val aired: Int, val have: Int, val wanted: Boolean, val year: String = "") {
    /** All that was shown of it so far is in the library. */
    val here: Boolean get() = aired in 1..have
}

/** What there is to know of a title before asking for it. */
data class WishDetails(
    val wish: Wish,
    /** The server has it on its lists, whether or not it looks for it. */
    val added: Boolean = false,
    val minutes: Int = 0,
    val certification: String = "",
    val cast: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    /** The YouTube id of its trailer. */
    val trailer: String? = null,
    val logoUrl: String? = null,
    /** Its id in the library. */
    val item: UUID? = null,
    /** False while a film is not out for homes. */
    val ready: Boolean = true,
    /** The days it comes to cinemas and to homes, in days since 1970. */
    val cinema: Long? = null,
    val home: Long? = null,
    /** When the next episode is shown, in milliseconds since 1970. */
    val next: Long? = null,
    val ended: Boolean = false,
    val seasons: List<WishSeason> = emptyList(),
)

/** Which part of a series to ask for. */
enum class Part(internal val api: String) { ALL("all"), LATEST("latest"), FIRST("first"), FUTURE("future") }

/** How a download stands. STUCK needs somebody to look after it, SORTING is done and being put into the library. */
enum class Stage { WAITING, MOVING, PAUSED, STUCK, SORTING }

/** Something on its way into the library. The episodes of one download, a whole season for one, are one arrival. */
data class Arrival(
    val id: Int,
    val service: String,
    val series: Boolean,
    val imdb: String,
    val name: String,
    val year: String = "",
    val season: Int = 0,
    val episodes: List<Int> = emptyList(),
    /** The name of the episode when it is a single one. */
    val episode: String? = null,
    val posterUrl: String? = null,
    /** From 0 to 1. */
    val progress: Float = 0f,
    val bytes: Long = 0,
    /** What it still takes, in milliseconds. */
    val leftMs: Long? = null,
    val stage: Stage = Stage.WAITING,
)

/** What is on its way. [whole] is false when a part of the server did not answer. */
data class Arrivals(val items: List<Arrival> = emptyList(), val whole: Boolean = true)

/** A title somebody waits for of which nothing, or not everything, is in the library. */
data class Awaited(
    val series: Boolean,
    val imdb: String,
    val name: String,
    val year: String = "",
    val posterUrl: String? = null,
    /** False while a film is not out for homes; [home] is the day it will be, in days since 1970. */
    val ready: Boolean = true,
    val home: Long? = null,
    /** The day it came or comes to cinemas. Older servers do not tell. */
    val cinema: Long? = null,
    val have: Int = 0,
    val aired: Int = 0,
    /** When the next episode is shown, in milliseconds since 1970. */
    val next: Long? = null,
)

data class AwaitedList(val items: List<Awaited> = emptyList(), val whole: Boolean = true)

enum class Running { ON, STARTING, OFF }

/** A part of the server: "radarr", "sonarr", "prowlarr" or "transmission", which stands for any download client. */
data class ServerPart(val id: String, val running: Running)

/** How the server is doing. The room is that of the disk its library is on, in bytes. */
data class ServerStatus(val version: String, val parts: List<ServerPart>, val free: Long? = null, val total: Long? = null)

/** The answers of Aurel Server's gateway, `/aurel/api` level 2, as this app keeps them. */
internal object WishAnswers {
    fun wishes(o: JSONObject) = Wishes(o.optJSONArray("items").objects().mapNotNull(::wish), o.optInt("next", -1).takeIf { it > 0 })

    /** Null without an IMDb id or a name: nothing could be done with it. */
    fun wish(o: JSONObject): Wish? {
        val imdb = o.text("imdb")?.takeIf { it.startsWith("tt") } ?: return null
        return Wish(
            imdb, o.optString("type") == "series", o.text("name") ?: return null, o.text("year").orEmpty(), o.text("rating")?.toFloatOrNull()?.takeIf { it > 0 },
            o.optJSONArray("genres").texts(), o.text("description").orEmpty(), o.web("poster"), o.web("background"),
            when (o.optString("state")) {
                "available" -> Standing.HERE
                "wanted" -> Standing.WANTED
                else -> Standing.NONE
            },
        )
    }

    fun details(o: JSONObject): WishDetails? = WishDetails(
        wish(o) ?: return null, o.optBoolean("added"), o.optInt("minutes"), o.text("certification").orEmpty(), o.optJSONArray("cast").texts(), o.optJSONArray("directors").texts(),
        o.text("trailer")?.takeIf { it.matches(youtube) }, o.web("logo"), o.text("item")?.toUUIDOrNull(), o.optBoolean("ready", true), day(o.text("cinema")), day(o.text("home")),
        time(o.text("next")), o.optString("status") == "ended",
        o.optJSONArray("seasons").objects().map { WishSeason(it.optInt("number"), it.optInt("total"), it.optInt("aired"), it.optInt("have"), it.optBoolean("wanted"), it.text("year").orEmpty()) },
    )

    fun arrivals(o: JSONObject) = Arrivals(o.optJSONArray("items").objects().map(::arrival), o.whole())

    private fun arrival(o: JSONObject): Arrival {
        val series = o.optString("type") == "series"
        val episodes = o.optJSONArray("episodes").let { a -> (0 until (a?.length() ?: 0)).map { a!!.optInt(it) } }
        val sub = o.text("sub").orEmpty()
        return Arrival(
            o.optInt("id"), o.optString("service"), series, o.text("imdb").orEmpty(), o.text("title").orEmpty(), if (series) "" else sub, o.optInt("season"), episodes,
            // "S01E02 The name": the number is said in the viewer's own words.
            if (series && episodes.size == 1) sub.substringAfter(' ', "").ifBlank { null } else null,
            o.web("poster"), (o.optDouble("progress", 0.0) / 100).toFloat().coerceIn(0f, 1f), o.optLong("size"), length(o.text("timeleft")),
            stage(o.optString("status"), o.optString("state"), o.optBoolean("warning")),
        )
    }

    /** Radarr and Sonarr tell the client's side of a download ([status]), their own ([state]), and whether something is wrong. */
    fun stage(status: String, state: String, warning: Boolean): Stage = when {
        warning || status in listOf("failed", "warning", "downloadClientUnavailable") || state in listOf("importBlocked", "failed", "failedPending") -> Stage.STUCK
        status == "completed" || state in listOf("importPending", "importing", "imported") -> Stage.SORTING
        status == "paused" -> Stage.PAUSED
        status == "downloading" -> Stage.MOVING
        else -> Stage.WAITING
    }

    fun awaited(o: JSONObject) = AwaitedList(
        o.optJSONArray("items").objects().mapNotNull {
            Awaited(
                it.optString("type") == "series", it.text("imdb") ?: return@mapNotNull null, it.text("title").orEmpty(), it.text("year").orEmpty(), it.web("poster"),
                it.optBoolean("ready", true), day(it.text("home")), day(it.text("cinema")), it.optInt("have"), it.optInt("aired"), time(it.text("next")),
            )
        },
        o.whole(),
    )

    fun releases(o: JSONObject): List<Release> = o.optJSONArray("items").objects().mapNotNull {
        fun count(key: String) = it.optInt(key, -1).takeIf { n -> n >= 0 }
        Release(
            it.text("guid") ?: return@mapNotNull null, it.optInt("indexerId"), it.text("title") ?: return@mapNotNull null, it.text("site").orEmpty(), it.text("quality").orEmpty(), it.optInt("lines"), it.text("source").orEmpty(),
            it.optLong("size"), it.optLong("hours"), count("seeders"), count("leechers"), it.optString("protocol") != "usenet", it.optInt("score"), it.optJSONArray("languages").texts(),
            it.optBoolean("whole"), it.optJSONArray("episodes").let { a -> (0 until (a?.length() ?: 0)).map { n -> a!!.optInt(n) } }, it.optBoolean("fits", true), it.optJSONArray("why").texts(),
        )
    }.distinctBy { it.indexerId to it.guid }

    fun status(o: JSONObject) = ServerStatus(
        o.optString("version"),
        o.optJSONArray("services").objects().map {
            ServerPart(it.optString("id"), when (it.optString("state")) { "on" -> Running.ON; "starting" -> Running.STARTING; else -> Running.OFF })
        },
        o.optLong("free", -1).takeIf { it >= 0 }, o.optLong("total", -1).takeIf { it > 0 },
    )

    /** "2027-01-05" in days since 1970. */
    fun day(text: String?): Long? = text?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() }

    /** "2026-12-28T02:00:00Z" in milliseconds since 1970. */
    fun time(text: String?): Long? = text?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    /** "01:02:03", or "2.01:02:03" with days, in milliseconds. */
    fun length(text: String?): Long? {
        val parts = lengths.matchEntire(text ?: return null)?.groupValues?.drop(1) ?: return null
        val (d, h, m, s) = parts.map { it.toLongOrNull() ?: 0 }
        return (((d * 24 + h) * 60 + m) * 60 + s) * 1000
    }

    private val lengths = Regex("(?:(\\d+)\\.)?(\\d{1,2}):(\\d{2}):(\\d{2})(?:\\.\\d+)?")
    private val youtube = Regex("[A-Za-z0-9_-]{6,16}")

    private fun JSONObject.whole() = (optJSONArray("unavailable")?.length() ?: 0) == 0

    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).trim().ifEmpty { null }

    /** Pictures come from other sites, whatever the server says. */
    private fun JSONObject.web(key: String): String? = text(key)?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

    private fun JSONArray?.objects(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this?.optJSONObject(it) }

    private fun JSONArray?.texts(): List<String> = (0 until (this?.length() ?: 0)).mapNotNull { this?.optString(it)?.trim()?.ifEmpty { null } }
}
