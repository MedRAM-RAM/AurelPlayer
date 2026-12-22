package com.medram.aurelplayer.stats

import android.content.SharedPreferences
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** How much was watched on each of the last days (UTC), and never what. The numbers of a day only grow. */
class WatchLog(private val prefs: SharedPreferences, private val now: () -> Long = System::currentTimeMillis) {
    @Synchronized
    fun add(ms: Long = 0, plays: Int = 0, fails: Int = 0, converted: Int = 0) {
        val today = LocalDate.ofEpochDay(now() / DAY_MS)
        val days = read().filter { it.optString("d") > today.minusDays(KEEP).toString() }.toMutableList()
        val day = days.find { it.optString("d") == today.toString() } ?: JSONObject().put("d", today.toString()).also(days::add)
        day.put("ms", day.optLong("ms") + ms).put("p", day.optInt("p") + plays).put("f", day.optInt("f") + fails).put("c", day.optInt("c") + converted)
        prefs.edit().putString(KEY, JSONArray(days).toString()).apply()
    }

    /** As the statistics take it: `[{d: day, m: minutes, p: started, f: failed, c: converted by the server}]`. */
    @Synchronized
    fun days(): JSONArray = JSONArray(read().map {
        JSONObject().put("d", it.optString("d")).put("m", (it.optLong("ms") + 30_000) / 60_000).put("p", it.optInt("p")).put("f", it.optInt("f")).put("c", it.optInt("c"))
    })

    @Synchronized
    fun clear() = prefs.edit().remove(KEY).apply()

    private fun read(): List<JSONObject> = runCatching {
        JSONArray(prefs.getString(KEY, null) ?: "[]").let { a -> List(a.length()) { a.getJSONObject(it) } }
    }.getOrDefault(emptyList())

    private companion object {
        const val KEY = "days"
        const val KEEP = 8L
        const val DAY_MS = 86_400_000L
    }
}

/** Counts for one player: told every few seconds what it shows, it adds a title once, however often that title is loaded again. */
class WatchCounter(private val log: WatchLog) {
    private var title: Any? = null
    private var failed = false
    private var ms = 0L

    fun tick(passedMs: Long, title: Any?, running: Boolean, converted: Boolean, error: Boolean) {
        if (title == null || !running && !error) return
        if (title != this.title) {
            this.title = title
            failed = false
            log.add(plays = 1, converted = if (converted) 1 else 0)
        }
        if (error && !failed) {
            failed = true
            log.add(fails = 1)
        }
        if (running) {
            ms += passedMs
            if (ms >= 60_000) flush()
        }
    }

    fun flush() {
        if (ms > 0) log.add(ms = ms)
        ms = 0
    }
}
