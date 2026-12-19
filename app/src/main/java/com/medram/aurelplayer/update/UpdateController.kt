package com.medram.aurelplayer.update

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.medram.aurelplayer.update.UpdateManager.State

/** A message the update screens show on top of the app. */
class UpdateDialog(val kind: Kind, val version: String, val notes: String, val code: Int = 0) {
    enum class Kind { WHATS_NEW, AVAILABLE, READY, DETAILS }
}

/**
 * What the user sees of app updates, kept as Compose state: the bar pinned at the top while an update downloads or waits
 * to be installed, the notices, the startup check and the Settings section. The download itself is [UpdateManager]'s.
 */
class UpdateController(private val act: Activity) : UpdateManager.UpdateListener {
    val mgr: UpdateManager get() = UpdateManager.getInstance(act)
    val activity: Activity get() = act
    fun mgrContext(): android.content.Context = act
    private val handler = Handler(Looper.getMainLooper())

    /** Bumped on every change of the manager; screens read it so they redraw. */
    var revision by mutableIntStateOf(0)
        private set
    var dialog by mutableStateOf<UpdateDialog?>(null)
    var latestLine by mutableStateOf<String?>(null)

    private var autoDownload = false
    private var startupDone = false
    private var installPromptHandled = false

    init { mgr.addListener(this) }

    fun dispose() {
        mgr.removeListener(this)
        handler.removeCallbacksAndMessages(null)
    }

    override fun onUpdateStateChanged(state: State) {
        revision++
        if (!autoDownload) return
        when (state) {
            State.UPDATE_AVAILABLE -> mgr.startDownload(act)
            State.VERIFICATION_SUCCESSFUL, State.UP_TO_DATE, State.DOWNLOAD_FAILED, State.VERIFICATION_FAILED,
            State.PERMISSION_REQUIRED, State.NETWORK_UNAVAILABLE, State.RELEASE_UNAVAILABLE -> autoDownload = false
            else -> {}
        }
    }

    override fun onDownloadProgress(bytesDownloaded: Long, totalBytes: Long) {
        revision++
    }

    // ---- the bar ----------------------------------------------------------------------------------

    /** True while the bar is pinned for a version that is not installed yet. */
    val bannerShown: Boolean
        get() {
            revision
            val pinned = mgr.bannerCode
            return !mgr.isUpdatesStopped && pinned > 0 && pinned > mgr.getCurrentVersionCode(act)
        }

    val installPermissionMissing: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !act.packageManager.canRequestPackageInstalls()

    fun install() = if (installPermissionMissing) mgr.openInstallPermissionSettings(act) else mgr.installUpdate(act)

    fun cancelDownload() = mgr.cancelDownload()

    fun showDetails() {
        val code = if (mgr.bannerCode > 0) mgr.bannerCode else mgr.latestVersionCode
        dialog = UpdateDialog(UpdateDialog.Kind.DETAILS, mgr.latestVersionName, mgr.latestReleaseNotes, code)
    }

    // ---- notices ----------------------------------------------------------------------------------

    private fun bundledNotes(): String = try {
        act.assets.open("release_notes.txt").use { it.readBytes().toString(Charsets.UTF_8).trim() }
    } catch (_: Throwable) {
        ""
    }

    fun showWhatsNew() {
        dialog = UpdateDialog(UpdateDialog.Kind.WHATS_NEW, mgr.getCurrentVersionName(act).orEmpty(), bundledNotes())
    }

    /** Once after each update the summary of the new version; on the first start nothing (it describes nothing new). */
    fun maybeShowWhatsNew() {
        try {
            val cur = mgr.getCurrentVersionCode(act)
            val seen = UpdateNotifier.lastSeenVersion(act)
            UpdateNotifier.setLastSeenVersion(act, cur)
            if (seen == 0 || seen == cur) return
            handler.postDelayed({ if (!act.isFinishing) showWhatsNew() }, 600)
        } catch (_: Throwable) {
        }
    }

    private fun showNotice(l: UpdateNotifier.Latest) {
        dialog = UpdateDialog(UpdateDialog.Kind.AVAILABLE, l.name, l.notes, l.code)
    }

    /** Asks to install a finished download, but only while the bar is closed (an open bar already has the button). */
    fun scheduleInstallPrompt() {
        handler.postDelayed({ maybeShowInstallPrompt() }, 1800)
    }

    private fun maybeShowInstallPrompt() {
        if (installPromptHandled || act.isFinishing) return
        val ready = mgr.readyCode
        if (ready <= mgr.getCurrentVersionCode(act) || !mgr.isReadyToInstall(ready)) return
        if (mgr.bannerCode == ready) return
        installPromptHandled = true
        dialog = UpdateDialog(UpdateDialog.Kind.READY, mgr.latestVersionName, mgr.latestReleaseNotes, ready)
    }

    /** Download, verify and open the installer from inside the app. */
    fun beginInAppUpdate(code: Int) {
        if (mgr.isReadyToInstall(code)) {
            mgr.restoreSavedState(act)
            install()
            return
        }
        autoDownload = true // download once the check finds the update (installing is a separate tap)
        mgr.checkForUpdates(act, true)
    }

    // ---- checks -----------------------------------------------------------------------------------

    private fun fetchAndDownload(sel: UpdateNotifier.Latest, cur: Int) {
        if (sel.found() && sel.code > cur && sel.apkUrl.isNotEmpty() && !mgr.isReadyToInstall(sel.code) && mgr.isNetworkAllowedForAuto(act)) {
            mgr.downloadBlocking(act, sel.code, sel.name, sel.apkUrl, sel.shaUrl)
        }
    }

    /** Background lookup on app start; the newer version downloads by itself and shows in the bar. */
    fun startupCheck() {
        if (startupDone || mgr.isUpdatesStopped) return
        startupDone = true
        Thread({
            try {
                val r = UpdateNotifier.fetchLatest()
                val cur = mgr.getCurrentVersionCode(act)
                val latest = UpdateNotifier.pick(act, r)
                act.runOnUiThread { latestLine = if (latest.found()) latest.name + (if (latest.code > cur) " ↑" else " ✓") else "" }
                fetchAndDownload(latest, cur)
            } catch (_: Throwable) {
            }
        }, "aurel-update-startup").start()
    }

    /** The update notification was tapped. */
    fun handleIntent(intent: Intent?) {
        if (intent == null || !intent.getBooleanExtra(UpdateNotifier.EXTRA_OPEN_UPDATE, false)) return
        intent.removeExtra(UpdateNotifier.EXTRA_OPEN_UPDATE)
        if (mgr.isUpdatesStopped) return
        Thread({
            try {
                val l = UpdateNotifier.pick(act, UpdateNotifier.fetchLatest())
                val cur = mgr.getCurrentVersionCode(act)
                act.runOnUiThread { if (l.found() && l.code > cur && !act.isFinishing) showNotice(l) }
            } catch (_: Throwable) {
            }
        }, "aurel-update-intent").start()
    }

    fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && act.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            act.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }
    }

    // ---- Settings actions -------------------------------------------------------------------------

    fun check() = mgr.checkForUpdates(act, true)

    fun setStopped(stopped: Boolean) {
        mgr.isUpdatesStopped = stopped
        UpdateNotifier.schedule(act)
        if (!stopped) {
            askNotificationPermission()
            mgr.checkForUpdates(act, true)
        }
        revision++
    }

    fun setBeta(on: Boolean) {
        mgr.isBetaEnabled = on
        UpdateNotifier.schedule(act)
        mgr.checkForUpdates(act, true)
        if (on) {
            // fetch the newest beta right away instead of waiting for the next background check
            Thread({
                try {
                    fetchAndDownload(UpdateNotifier.pick(act, UpdateNotifier.fetchLatest()), mgr.getCurrentVersionCode(act))
                } catch (_: Throwable) {
                }
            }, "aurel-beta-dl").start()
            askNotificationPermission()
        }
        revision++
    }

    fun setWifiOnly(on: Boolean) {
        mgr.isAutoDownloadWifiOnly = on
        revision++
    }

    fun setInterval(hours: Int) {
        UpdateNotifier.setIntervalHours(act, hours)
        revision++
    }
}
