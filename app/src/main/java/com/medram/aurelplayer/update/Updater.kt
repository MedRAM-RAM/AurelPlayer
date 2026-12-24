package com.medram.aurelplayer.update

import androidx.annotation.VisibleForTesting
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.CancellationException as JavaCancellation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState

    /** GitHub could not be reached. */
    data object Offline : UpdateState

    /** [saved] bytes of an earlier download are kept; the next download resumes from there. */
    data class Available(val release: Release, val saved: Long) : UpdateState
    data class Downloading(val release: Release, val done: Long, val total: Long) : UpdateState {
        val percent: Int get() = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
    }
    data class Verifying(val release: Release) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Failed(val release: Release) : UpdateState
}

/**
 * App updates, the same way Aurel Server does them: the newest stable release (or beta build, when switched on) is
 * looked up on GitHub, downloaded by itself in the background with several connections, resumed after an interruption,
 * checked against its SHA-256 and kept until the user installs it. A periodic job ([UpdateJob]) does the same while
 * the app is closed and posts a notification.
 */
class Updater(
    private val context: Context,
    private val http: OkHttpClient,
    val currentCode: Int,
    val currentName: String,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Lets a test show the app at any point of an update. */
    @VisibleForTesting internal fun pretend(state: UpdateState) { _state.value = state }

    private var job: Job? = null
    @Volatile private var cancelled = false

    // Settings, as Compose state so the Settings screen redraws on change.
    private var stoppedState by mutableStateOf(prefs.getBoolean(KEY_STOPPED, false))
    private var betaState by mutableStateOf(prefs.getBoolean(KEY_BETA, false))
    private var wifiOnlyState by mutableStateOf(prefs.getBoolean(KEY_WIFI_ONLY, false))
    private var intervalState by mutableIntStateOf(prefs.getInt(KEY_INTERVAL, 12))
    private var closedCodeState by mutableStateOf(prefs.getString(KEY_BAR_CLOSED, null))

    /** Turns off checks, downloads, notifications and the update bar. */
    var stopped: Boolean
        get() = stoppedState
        set(v) {
            stoppedState = v
            prefs.edit().putBoolean(KEY_STOPPED, v).apply()
            UpdateJob.schedule(context)
            if (v) cancel(keepState = false) else check(manual = true)
        }

    var beta: Boolean
        get() = betaState
        set(v) {
            betaState = v
            prefs.edit().putBoolean(KEY_BETA, v).apply()
            check(manual = true)
        }

    var wifiOnly: Boolean
        get() = wifiOnlyState
        set(v) {
            wifiOnlyState = v
            prefs.edit().putBoolean(KEY_WIFI_ONLY, v).apply()
        }

    /** Hours between background checks: 6, 12 or 24. */
    var intervalHours: Int
        get() = intervalState
        set(v) {
            intervalState = v
            prefs.edit().putInt(KEY_INTERVAL, v).apply()
            UpdateJob.schedule(context)
        }

    /** The version whose bar the user closed; a download in progress always shows. */
    val barClosedFor: String? get() = closedCodeState

    fun closeBar(r: Release) {
        closedCodeState = r.key
        prefs.edit().putString(KEY_BAR_CLOSED, r.key).apply()
    }

    private val dir get() = File(context.filesDir, "updates").apply { mkdirs() }
    private fun apkFile(r: Release) = File(dir, "AurelPlayer-${r.key}.apk")
    private fun partFile(r: Release) = File(dir, "AurelPlayer-${r.key}.apk.part")

    /** At start: drops installed downloads and shows a finished or interrupted one again. */
    fun restore() {
        val pending = prefs.getString(KEY_PENDING, null)?.let(::decode)
        if (pending == null || stopped || !Versions.isUpdate(pending, currentCode, currentName)) {
            clean(keep = null)
            if (pending != null) prefs.edit().remove(KEY_PENDING).apply()
            return
        }
        clean(keep = pending)
        val apk = apkFile(pending)
        _state.value = if (apk.exists() && prefs.getString(KEY_READY, null) == pending.key) {
            UpdateState.Ready(pending, apk)
        } else {
            UpdateState.Available(pending, partFile(pending).takeIf { it.exists() }?.let { savedBytes(it) } ?: 0)
        }
    }

    /** A check on app start, at most once an hour; the job covers the rest. */
    fun checkIfDue() {
        if (stopped) return
        if (System.currentTimeMillis() - prefs.getLong(KEY_CHECKED, 0) < 60 * 60 * 1000L) {
            autoDownloadIfAllowed()
            return
        }
        check(manual = false)
    }

    fun check(manual: Boolean = true) {
        if (stopped) return
        val s = _state.value
        if (s is UpdateState.Downloading || s is UpdateState.Verifying || s is UpdateState.Checking) return
        _state.value = UpdateState.Checking
        scope.launch {
            val found = runCatching { withContext(Dispatchers.IO) { latest() } }
            prefs.edit().putLong(KEY_CHECKED, System.currentTimeMillis()).apply()
            val r = found.getOrNull()
            when {
                found.isFailure -> _state.value = if (manual) UpdateState.Offline else s.takeIf { it !is UpdateState.Checking } ?: UpdateState.Idle
                r == null -> _state.value = if (manual) UpdateState.UpToDate else UpdateState.Idle
                else -> {
                    offer(r)
                    autoDownloadIfAllowed()
                }
            }
        }
    }

    /** Blocking: the release the app should move to, or null when it is up to date. */
    fun latest(): Release? {
        val body = http.newCall(
            Request.Builder().url(RELEASES).header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AurelPlayer-Updater").build(),
        ).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body.string()
        }
        val pick = Releases.parse(body, Build.SUPPORTED_ABIS.toList()).pick(beta)
        return pick?.takeIf { Versions.isUpdate(it, currentCode, currentName) }
    }

    /** Remembers [r] and shows it as ready (if already downloaded) or available. */
    fun offer(r: Release) {
        prefs.edit().putString(KEY_PENDING, encode(r)).apply()
        clean(keep = r)
        val apk = apkFile(r)
        _state.value = if (apk.exists() && prefs.getString(KEY_READY, null) == r.key) {
            UpdateState.Ready(r, apk)
        } else {
            UpdateState.Available(r, partFile(r).takeIf { it.exists() }?.let { savedBytes(it) } ?: 0)
        }
    }

    /** Stable and beta builds download by themselves (on Wi-Fi only, when that switch is on). */
    fun autoDownloadIfAllowed() {
        val s = _state.value
        if (s is UpdateState.Available && !stopped && networkAllowed()) download(s.release)
    }

    fun networkAllowed(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return !wifiOnly || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun download(r: Release) {
        val s = _state.value
        if (s is UpdateState.Downloading || s is UpdateState.Verifying) return
        cancelled = false
        _state.value = UpdateState.Downloading(r, 0, r.size)
        job = scope.launch {
            val ok = runCatching { withContext(Dispatchers.IO) { fetch(r) } }
            val e = ok.exceptionOrNull()
            _state.value = when {
                e is CancellationException || e is JavaCancellation || cancelled -> UpdateState.Available(r, savedBytes(partFile(r)))
                ok.isSuccess -> UpdateState.Ready(r, apkFile(r))
                else -> UpdateState.Failed(r)
            }
        }
    }

    /** Blocking download, used by the background job. True when the update is ready to install. */
    fun downloadBlocking(r: Release): Boolean {
        if (_state.value is UpdateState.Downloading || _state.value is UpdateState.Verifying) return false
        cancelled = false
        return try {
            fetch(r)
            _state.value = UpdateState.Ready(r, apkFile(r))
            true
        } catch (_: Throwable) {
            _state.value = UpdateState.Available(r, savedBytes(partFile(r)))
            false
        }
    }

    /** Stops the download; what is saved stays, and the next download resumes from there. */
    fun cancel(keepState: Boolean = true) {
        cancelled = true
        job?.cancel()
        val s = _state.value
        _state.value = when {
            !keepState -> UpdateState.Idle
            s is UpdateState.Downloading -> UpdateState.Available(s.release, savedBytes(partFile(s.release)))
            else -> s
        }
    }

    private fun fetch(r: Release): File {
        val apk = apkFile(r)
        if (apk.exists() && prefs.getString(KEY_READY, null) == r.key) return apk
        val part = partFile(r)
        val progress = ParallelDownloader.Progress { done, total -> _state.value = UpdateState.Downloading(r, done, total) }
        val probe = ParallelDownloader.probe(r.apkUrl)
        if (probe != null) {
            ParallelDownloader.download(probe.url, part, probe.total, { cancelled }, progress)
        } else {
            ParallelDownloader.segFile(part).delete()
            single(r, part, progress)
        }
        _state.value = UpdateState.Verifying(r)
        val expected = r.shaUrl?.let { url ->
            http.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }.trim().substringBefore(' ').lowercase()
        }
        if (expected != null && expected != sha256(part)) {
            part.delete()
            ParallelDownloader.segFile(part).delete()
            throw IOException("Checksum mismatch")
        }
        apk.delete()
        if (!part.renameTo(apk)) throw IOException("Could not save the update")
        prefs.edit().putString(KEY_READY, r.key).apply()
        return apk
    }

    /** One connection, resumed from the end of [part] with a Range request. */
    private fun single(r: Release, part: File, progress: ParallelDownloader.Progress) {
        val from = if (part.exists()) part.length() else 0L
        val req = Request.Builder().url(r.apkUrl).apply { if (from > 0) header("Range", "bytes=$from-") }.build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val resumed = resp.code == 206
            var done = if (resumed) from else 0L
            val total = if (resumed) from + resp.body.contentLength() else resp.body.contentLength().takeIf { it > 0 } ?: r.size
            RandomAccessFile(part, "rw").use { out ->
                if (!resumed) out.setLength(0)
                out.seek(done)
                resp.body.byteStream().use { input ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        if (cancelled) throw JavaCancellation()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        progress.onProgress(done, total)
                    }
                }
            }
        }
    }

    private fun savedBytes(part: File): Long {
        if (!part.exists()) return 0
        val seg = ParallelDownloader.segFile(part)
        if (!seg.exists()) return part.length()
        return runCatching { seg.readText().lines()[1].trim().split(' ').sumOf { it.toLong() } }.getOrDefault(0)
    }

    /** Removes every download except the one for [keep]. */
    private fun clean(keep: Release?) {
        val prefix = keep?.let { "AurelPlayer-${it.key}.apk" }
        dir.listFiles()?.forEach { f -> if (prefix == null || !f.name.startsWith(prefix)) f.delete() }
        File(context.cacheDir, "updates").deleteRecursively()
        if (keep == null) prefs.edit().remove(KEY_READY).apply()
    }

    /** Opens the system installer, or first the setting that lets this app install updates. */
    fun install(activity: Activity) {
        val s = _state.value as? UpdateState.Ready ?: return
        if (needsInstallPermission(activity)) {
            openInstallPermission(activity)
            return
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", s.file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { activity.startActivity(intent) }
    }

    fun needsInstallPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(activity: Activity) {
        runCatching {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
        }
    }

    // "What's new" once after each update; never on the first start after installing.
    fun takeWhatsNew(): Boolean {
        val seen = prefs.getInt(KEY_SEEN, 0)
        if (seen == currentCode) return false
        prefs.edit().putInt(KEY_SEEN, currentCode).apply()
        return seen != 0
    }

    fun bundledNotes(): String =
        runCatching { context.assets.open("release_notes.txt").use { it.readBytes().toString(Charsets.UTF_8).trim() } }.getOrDefault("")

    /** The job notifies once per version. */
    fun shouldNotify(r: Release, what: String): Boolean {
        val key = "$what:${r.key}"
        if (prefs.getString(KEY_NOTIFIED, null) == key) return false
        prefs.edit().putString(KEY_NOTIFIED, key).apply()
        return true
    }

    private companion object {
        const val RELEASES = "https://api.github.com/repos/MedRAM-RAM/AurelPlayer/releases?per_page=20"
        const val KEY_STOPPED = "stopped"
        const val KEY_BETA = "beta"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_INTERVAL = "interval_h"
        const val KEY_CHECKED = "checked"
        const val KEY_PENDING = "pending"
        const val KEY_READY = "ready"
        const val KEY_BAR_CLOSED = "bar_closed"
        const val KEY_SEEN = "seen_code"
        const val KEY_NOTIFIED = "notified"

        fun encode(r: Release): String = JSONObject()
            .put("code", r.code).put("name", r.name).put("notes", r.notes).put("apk", r.apkUrl)
            .put("sha", r.shaUrl).put("size", r.size).put("beta", r.beta).put("published", r.published).toString()

        fun decode(s: String): Release? = runCatching {
            val o = JSONObject(s)
            Release(
                o.getInt("code"), o.getString("name"), o.optString("notes"), o.getString("apk"),
                o.optString("sha").takeIf { it.isNotEmpty() && it != "null" }, o.optLong("size"), o.optBoolean("beta"), o.optString("published"),
            )
        }.getOrNull()

        fun sha256(f: File): String {
            val d = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { input ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    d.update(buf, 0, n)
                }
            }
            return d.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/** One name per build: the build number when the release has one, else the version name. */
val Release.key: String get() = if (code > 0) "$code" else name
