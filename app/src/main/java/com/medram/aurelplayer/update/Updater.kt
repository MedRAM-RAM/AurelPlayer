package com.medram.aurelplayer.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** A published version of the app, with the APK for this phone's processor. */
data class Release(val version: String, val notes: String, val apkUrl: String, val shaUrl: String?, val size: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Failed(val release: Release?) : UpdateState
}

object Versions {
    /** True when [remote] ("v1.7.0", "1.10") is a later version than [local] ("1.6.0"). */
    fun newer(remote: String, local: String): Boolean {
        val r = parts(remote)
        val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").substringBefore('-').split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    /** The APK in [names] built for the first of [abis] it has one for. */
    fun pickApk(names: List<String>, abis: List<String>): String? =
        abis.firstNotNullOfOrNull { abi -> names.firstOrNull { it.endsWith("-$abi.apk") } }
}

/**
 * Checks the app's GitHub releases (the latest stable one), downloads the APK for this phone, checks its SHA-256 and
 * hands it to the system installer. Checks on its own at most every six hours.
 */
class Updater(private val context: Context, private val http: OkHttpClient, private val currentVersion: String) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null

    /** The version the user closed the bar for; it is not offered again on its own. */
    val dismissed: String? get() = prefs.getString("dismissed", null)

    fun dismiss(version: String) {
        prefs.edit().putString("dismissed", version).apply()
        _state.value = UpdateState.Idle
    }

    fun checkIfDue() {
        if (System.currentTimeMillis() - prefs.getLong("checked", 0) < CHECK_EVERY_MS) return
        check(manual = false)
    }

    fun check(manual: Boolean = true) {
        if (_state.value is UpdateState.Downloading || _state.value is UpdateState.Checking) return
        _state.value = UpdateState.Checking
        job = scope.launch {
            val release = runCatching { withContext(Dispatchers.IO) { latest() } }
            prefs.edit().putLong("checked", System.currentTimeMillis()).apply()
            val r = release.getOrNull()
            _state.value = when {
                release.isFailure -> if (manual) UpdateState.Failed(null) else UpdateState.Idle
                r == null || !Versions.newer(r.version, currentVersion) -> if (manual) UpdateState.UpToDate else UpdateState.Idle
                !manual && r.version == dismissed -> UpdateState.Idle
                else -> UpdateState.Available(r)
            }
        }
    }

    private fun latest(): Release? {
        val body = http.newCall(
            Request.Builder().url(API).header("Accept", "application/vnd.github+json").build(),
        ).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            r.body.string()
        }
        val json = JSONObject(body)
        val assets = json.getJSONArray("assets")
        val byName = (0 until assets.length()).associate { i ->
            val a = assets.getJSONObject(i)
            a.getString("name") to (a.getString("browser_download_url") to a.optLong("size"))
        }
        val apk = Versions.pickApk(byName.keys.toList(), Build.SUPPORTED_ABIS.toList()) ?: return null
        val (url, size) = byName.getValue(apk)
        return Release(
            version = json.getString("tag_name").removePrefix("v"),
            notes = json.optString("body").trim(),
            apkUrl = url,
            shaUrl = byName["$apk.sha256"]?.first,
            size = size,
        )
    }

    fun download(release: Release) {
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(release, 0f)
        job = scope.launch {
            val file = runCatching { withContext(Dispatchers.IO) { fetch(release) } }.getOrNull()
            _state.value = if (file != null) UpdateState.Ready(release, file) else UpdateState.Failed(release)
        }
    }

    fun cancel() {
        val s = _state.value
        job?.cancel()
        _state.value = if (s is UpdateState.Downloading) UpdateState.Available(s.release) else UpdateState.Idle
    }

    private suspend fun fetch(release: Release): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "AurelPlayer-${release.version}.apk")
        val expected = release.shaUrl?.let { url ->
            http.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }.trim().substringBefore(' ').lowercase()
        }
        val digest = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val total = r.body.contentLength().takeIf { it > 0 } ?: release.size
            r.body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        kotlin.coroutines.coroutineContext.ensureActive()
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != shown) {
                            shown = pct
                            _state.value = UpdateState.Downloading(release, pct / 100f)
                        }
                    }
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (expected != null && expected != actual) {
            file.delete()
            error("Checksum mismatch")
        }
        return file
    }

    /** Opens the system installer, or first the setting that lets this app install updates. */
    fun install(activity: Activity, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            runCatching {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
            }
            return
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { activity.startActivity(intent) }
    }

    private companion object {
        const val API = "https://api.github.com/repos/MedRAM-RAM/AurelPlayer/releases/latest"
        const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L
    }
}
