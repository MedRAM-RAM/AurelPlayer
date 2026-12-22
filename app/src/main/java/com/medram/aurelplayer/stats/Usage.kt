package com.medram.aurelplayer.stats

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.medram.aurelplayer.AurelApp
import com.medram.aurelplayer.BuildConfig
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.player.PlayerUiState
import com.medram.aurelplayer.player.isTelevision
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Anonymous numbers that say how many use the app, on what, and whether playback works. They go to the same place as Aurel
 * Server's, under a random id that belongs to nothing else, only while the app is on screen, and stop with the switch in
 * Settings. Never sent: titles, files, the server's address or name, accounts, tokens. The IP address is not stored there.
 */
class Usage(private val app: AurelApp, private val scope: CoroutineScope) {
    private val prefs = app.getSharedPreferences("usage", Context.MODE_PRIVATE)
    internal val log = WatchLog(prefs)
    private var enabled by mutableStateOf(prefs.getBoolean("on", true))

    var on: Boolean
        get() = enabled
        set(value) {
            enabled = value
            prefs.edit().putBoolean("on", value).apply()
            if (!value) log.clear()
        }

    private var visible = 0
    private var loop: Job? = null
    private var sentAt = 0L

    /** Reports while something of the app is visible, and once more when it goes. Builds for testing never report. */
    fun start() {
        if (BuildConfig.DEBUG) return
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (visible++ > 0) return
                loop = scope.launch {
                    delay(FIRST_MS)
                    while (true) {
                        send()
                        delay(EVERY_MS)
                    }
                }
            }

            override fun onActivityStopped(activity: Activity) {
                if (--visible > 0) return
                loop?.cancel()
                if (sentAt > 0 && SystemClock.elapsedRealtime() - sentAt > 60_000) scope.launch { send() }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    /** Counts what a player does until its page is gone. The intros a server plays before a film are not counted. */
    suspend fun follow(state: () -> PlayerUiState, running: () -> Boolean) {
        val counter = WatchCounter(log)
        var last = SystemClock.elapsedRealtime()
        try {
            while (true) {
                delay(TICK_MS)
                val now = SystemClock.elapsedRealtime()
                val s = state()
                if (on && !s.before) counter.tick(
                    passedMs = (now - last).coerceAtMost(2 * TICK_MS),
                    title = s.stream?.item?.id ?: s.error?.let { "unknown" },
                    running = running(),
                    converted = s.stream?.method == PlayMethod.TRANSCODE,
                    error = s.error != null,
                )
                last = now
            }
        } finally {
            if (on) counter.flush()
        }
    }

    private suspend fun send() {
        if (!on) return
        runCatching {
            val body = report().toString().toRequestBody("application/json".toMediaType())
            withContext(Dispatchers.IO) { app.http.newCall(Request.Builder().url(ENDPOINT).post(body).build()).execute().close() }
            sentAt = SystemClock.elapsedRealtime()
        }
    }

    internal suspend fun report(): JSONObject {
        val player = app.settings.player.first()
        val session = app.client.session
        val metrics = app.resources.displayMetrics
        val memory = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it) }
        val disk = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val features = buildList {
            if (session?.isAurelLink == true) add("link")
            if (player.backgroundPlayback) add("bg")
            if (player.autoSkipSegments) add("skip")
            if (app.client.downloads.list.value.isNotEmpty()) add("keep")
        }
        return JSONObject()
            .put("app", "player").put("id", id())
            .put("vc", BuildConfig.VERSION_CODE).put("vn", BuildConfig.VERSION_NAME)
            .put("sdk", Build.VERSION.SDK_INT).put("rel", Build.VERSION.RELEASE).put("patch", Build.VERSION.SECURITY_PATCH.orEmpty())
            .put("abi", Build.SUPPORTED_ABIS.firstOrNull().orEmpty()).put("cores", Runtime.getRuntime().availableProcessors())
            .put("model", "${Build.MANUFACTURER} ${Build.MODEL}").put("brand", Build.BRAND).put("code", Build.MODEL)
            .put("ram", memory.totalMem shr 20).put("disk", (disk?.totalBytes ?: 0) shr 30).put("dfree", (disk?.availableBytes ?: 0) shr 30)
            .put("scr", "${metrics.widthPixels}x${metrics.heightPixels}").put("dpi", metrics.densityDpi).put("tv", app.isTelevision())
            .put("lang", Locale.getDefault().language).put("theme", app.ui.value.look.name.lowercase(Locale.ROOT))
            .put("srv", if (session == null) "none" else when (app.aurel.host.value) {
                is Host.Aurel -> "aurel"
                is Host.Old -> "old"
                Host.Jellyfin -> "jellyfin"
                Host.Unknown -> null
            })
            .put("acc", app.accounts.all.value.size)
            .put("eng", player.engine.name.lowercase(Locale.ROOT)).put("mode", player.playbackMode.name.lowercase(Locale.ROOT))
            .put("feat", JSONArray(features)).put("days", log.days())
    }

    /** A random number made for these reports alone. */
    private fun id(): String = prefs.getString("id", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }

    private companion object {
        const val ENDPOINT = "https://aurel-stats.medram.win/p"
        const val FIRST_MS = 15_000L
        const val EVERY_MS = 5 * 60_000L
        const val TICK_MS = 5_000L
    }
}
