package com.medram.aurelplayer.update

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.update.UpdateManager.State

val LocalUpdates = compositionLocalOf<UpdateController?> { null }

/**
 * The bar pinned at the top while an update downloads or waits to be installed. It survives leaving and re-opening the
 * app and goes away when updates are stopped or the version is installed.
 */
@Composable
fun UpdateBanner(ctl: UpdateController) {
    if (!ctl.bannerShown) return
    val mgr = ctl.mgr
    val st = mgr.currentState
    val pinned = mgr.bannerCode
    val verifying = st == State.VERIFYING
    val downloading = !verifying && (st == State.DOWNLOADING || mgr.isDownloadInProgress)
    val ready = mgr.isReadyToInstall(pinned) || st == State.DOWNLOAD_COMPLETE || st == State.VERIFICATION_SUCCESSFUL
    val ver = mgr.latestVersionName.let { if (it.isEmpty()) "" else " v$it" }
    val total = mgr.totalApkSize
    val pct = if (total > 0) minOf(100L, mgr.downloadedBytes * 100 / total).toInt() else 0
    val text = when {
        downloading -> stringResource(R.string.upd_bar_downloading, ver, pct)
        verifying -> stringResource(R.string.upd_bar_verifying, ver)
        ready -> stringResource(R.string.upd_bar_ready, ver)
        mgr.getPartialBytes(ctl.mgrContext()) > 0 -> stringResource(R.string.upd_bar_paused, ver)
        else -> stringResource(R.string.upd_bar_available, ver)
    }
    Column(Modifier.fillMaxWidth().background(Aurel.card).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = Aurel.text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            when {
                downloading -> TextButton(onClick = ctl::cancelDownload) { Text(stringResource(R.string.upd_cancel)) }
                !verifying && ready -> Button(onClick = ctl::install) {
                    Text(stringResource(if (ctl.installPermissionMissing) R.string.upd_open_settings else R.string.upd_install))
                }
            }
            Box(
                Modifier.padding(start = 8.dp).size(28.dp).clip(CircleShape).background(Aurel.accent.copy(alpha = 0.2f)).clickable(onClick = ctl::showDetails),
                contentAlignment = Alignment.Center,
            ) { Text("!", color = Aurel.accent, fontWeight = FontWeight.Bold) }
        }
        if (downloading) LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth().heightIn(max = 3.dp))
    }
}

/** The notices: what's new, update available, ready to install, details. */
@Composable
fun UpdateDialogs(ctl: UpdateController) {
    val d = ctl.dialog ?: return
    val notes = d.notes.ifBlank { stringResource(R.string.upd_no_notes) }
    val title = stringResource(
        when (d.kind) {
            UpdateDialog.Kind.WHATS_NEW -> R.string.upd_whats_new
            UpdateDialog.Kind.AVAILABLE, UpdateDialog.Kind.DETAILS -> R.string.upd_available
            UpdateDialog.Kind.READY -> R.string.upd_ready
        },
    )
    val ready = d.code > 0 && ctl.mgr.isReadyToInstall(d.code)
    AlertDialog(
        onDismissRequest = { ctl.dialog = null },
        title = { Column { Text(title); Text("Aurel Player v${d.version}", style = MaterialTheme.typography.bodySmall, color = Aurel.muted) } },
        text = { Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) { Text(notes, style = MaterialTheme.typography.bodySmall) } },
        confirmButton = {
            when (d.kind) {
                UpdateDialog.Kind.WHATS_NEW -> TextButton(onClick = { ctl.dialog = null }) { Text(stringResource(R.string.upd_ok)) }
                UpdateDialog.Kind.AVAILABLE -> TextButton(onClick = { ctl.dialog = null; ctl.beginInAppUpdate(d.code) }) {
                    Text(stringResource(if (ready) R.string.upd_install else R.string.upd_download))
                }
                UpdateDialog.Kind.READY -> TextButton(onClick = { ctl.dialog = null; ctl.install() }) { Text(stringResource(R.string.upd_install)) }
                UpdateDialog.Kind.DETAILS -> if (ready) TextButton(onClick = { ctl.dialog = null; ctl.install() }) { Text(stringResource(R.string.upd_install)) }
            }
        },
        dismissButton = {
            if (d.kind != UpdateDialog.Kind.WHATS_NEW) TextButton(onClick = { ctl.dialog = null }) { Text(stringResource(R.string.upd_close)) }
        },
    )
}

/** The text under "Software update" in Settings. */
@Composable
fun updateStatus(ctl: UpdateController): String {
    ctl.revision
    val mgr = ctl.mgr
    val ctx = ctl.mgrContext()
    val cur = mgr.getCurrentVersionCode(ctx)
    if (mgr.isUpdatesStopped) return stringResource(R.string.upd_status_stopped)
    val partial = mgr.getPartialBytes(ctx)
    return when (mgr.currentState) {
        State.IDLE -> stringResource(R.string.upd_status_idle)
        State.CHECKING -> stringResource(R.string.upd_status_checking)
        State.UP_TO_DATE -> {
            val latest = mgr.latestVersionCode
            stringResource(if (latest in 1 until cur) R.string.upd_status_newer else R.string.upd_status_uptodate)
        }
        State.UPDATE_AVAILABLE -> stringResource(R.string.upd_status_available, mgr.latestVersionName) +
            (if (partial > 0) "\n" + stringResource(R.string.upd_status_saved, partial / (1024 * 1024)) else "")
        State.DOWNLOADING -> {
            val total = mgr.totalApkSize
            stringResource(R.string.upd_status_downloading, mgr.latestVersionName, if (total > 0) (mgr.downloadedBytes * 100 / total).toInt() else 0, mgr.downloadedBytes / (1024 * 1024), total / (1024 * 1024))
        }
        State.DOWNLOAD_COMPLETE, State.VERIFICATION_SUCCESSFUL -> stringResource(R.string.upd_status_verified)
        State.VERIFYING -> stringResource(R.string.upd_status_verifying)
        State.VERIFICATION_FAILED -> stringResource(R.string.upd_status_verify_failed)
        State.PERMISSION_REQUIRED -> stringResource(R.string.upd_status_permission)
        State.DOWNLOAD_FAILED -> stringResource(R.string.upd_status_download_failed)
        State.NETWORK_UNAVAILABLE -> stringResource(R.string.upd_status_network)
        State.RELEASE_UNAVAILABLE -> stringResource(R.string.upd_status_none)
    }
}

/** The label and action of the button next to the status, or null when there is nothing to press. */
@Composable
fun updateAction(ctl: UpdateController): Pair<String, () -> Unit>? {
    ctl.revision
    val mgr = ctl.mgr
    if (mgr.isUpdatesStopped) return null
    val check = stringResource(R.string.upd_check) to { ctl.check() }
    return when (mgr.currentState) {
        State.IDLE, State.UP_TO_DATE, State.NETWORK_UNAVAILABLE, State.RELEASE_UNAVAILABLE -> check
        State.UPDATE_AVAILABLE, State.VERIFICATION_FAILED, State.DOWNLOAD_FAILED -> stringResource(R.string.upd_download) to { mgr.startDownload(ctl.mgrContext()) }
        State.DOWNLOADING -> stringResource(R.string.upd_cancel) to { mgr.cancelDownload() }
        State.DOWNLOAD_COMPLETE, State.VERIFICATION_SUCCESSFUL -> stringResource(R.string.upd_install) to { ctl.install() }
        State.PERMISSION_REQUIRED -> stringResource(R.string.upd_open_settings) to { mgr.openInstallPermissionSettings(ctl.activity) }
        State.CHECKING, State.VERIFYING -> null
    }
}
