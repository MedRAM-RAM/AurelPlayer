package com.medram.aurelplayer.update

import android.app.Activity
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.theme.Aurel

/** The release the bar is about, if it has one to show. A running download always shows. */
private fun UpdateState.barRelease(closed: String?): Release? = when (this) {
    is UpdateState.Downloading -> release
    is UpdateState.Verifying -> release
    is UpdateState.Available -> release.takeIf { it.key != closed }
    is UpdateState.Ready -> release.takeIf { it.key != closed }
    is UpdateState.Failed -> release.takeIf { it.key != closed }
    else -> null
}

/**
 * A slim strip above the tab bar while an update is available, downloading ("Downloading update 2.0.1 · 42%" with a
 * thin progress line), being verified or ready to install. "i" shows the release notes, × hides it for this version.
 */
@Composable
fun UpdateBar(updater: Updater, modifier: Modifier = Modifier) {
    val state by updater.state.collectAsState()
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    var details by remember { mutableStateOf<Release?>(null) }
    val release = if (updater.stopped) null else state.barRelease(updater.barClosedFor)
    AnimatedVisibility(release != null, modifier = modifier, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        val r = release ?: return@AnimatedVisibility
        val s = state
        Column(Modifier.fillMaxWidth().background(Aurel.card)) {
            val progress by animateFloatAsState(
                (s as? UpdateState.Downloading)?.percent?.div(100f) ?: if (s is UpdateState.Verifying || s is UpdateState.Ready) 1f else 0f,
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "update progress",
            )
            if (s is UpdateState.Downloading || s is UpdateState.Verifying) {
                Box(Modifier.fillMaxWidth().height(2.dp).background(Aurel.line)) {
                    Box(Modifier.fillMaxWidth(progress).height(2.dp).background(Aurel.text))
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val text = when (s) {
                    is UpdateState.Downloading -> stringResource(R.string.update_downloading, r.name, s.percent)
                    is UpdateState.Verifying -> stringResource(R.string.update_verifying, r.name)
                    is UpdateState.Ready -> stringResource(R.string.update_ready, r.name)
                    is UpdateState.Failed -> stringResource(R.string.update_failed, r.name)
                    is UpdateState.Available -> if (s.saved > 0 && r.size > 0) {
                        stringResource(R.string.update_paused, r.name, (s.saved * 100 / r.size).toInt().coerceIn(0, 99))
                    } else {
                        stringResource(R.string.update_available, r.name)
                    }
                    else -> ""
                }
                Text(
                    text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Aurel.text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                when (s) {
                    is UpdateState.Downloading -> TextButton(onClick = {
                        updater.cancel()
                        Toast.makeText(ctx, R.string.update_cancelled, Toast.LENGTH_SHORT).show()
                    }) { Text(stringResource(R.string.cancel), color = Aurel.muted) }
                    is UpdateState.Ready -> BarButton(stringResource(if (updater.needsInstallPermission(ctx)) R.string.update_allow else R.string.update_install)) {
                        activity?.let(updater::install)
                    }
                    is UpdateState.Available -> BarButton(stringResource(R.string.update_download)) { updater.download(r) }
                    is UpdateState.Failed -> BarButton(stringResource(R.string.update_retry)) { updater.download(r) }
                    else -> Unit
                }
                IconButton(onClick = { details = r }) {
                    Icon(PlayerIcons.Details, stringResource(R.string.update_details), tint = Aurel.muted, modifier = Modifier.size(20.dp))
                }
                if (s !is UpdateState.Downloading && s !is UpdateState.Verifying) {
                    IconButton(onClick = { updater.closeBar(r) }) {
                        Icon(PlayerIcons.Close, stringResource(R.string.update_close_bar), tint = Aurel.muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
    details?.let { r -> NotesDialog(updater, r, onDismiss = { details = null }) }
}

@Composable
private fun BarButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick, shape = RoundedCornerShape(8.dp),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Aurel.text, contentColor = Aurel.bg),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        modifier = Modifier.heightIn(min = 36.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** The release notes of [r], with the next step (download or install) as the main button. */
@Composable
private fun NotesDialog(updater: Updater, r: Release, onDismiss: () -> Unit) {
    val state by updater.state.collectAsState()
    val activity = LocalContext.current as? Activity
    val ready = state is UpdateState.Ready
    val busy = state is UpdateState.Downloading || state is UpdateState.Verifying
    NotesAlert(
        title = stringResource(R.string.update_whats_new_in, r.name),
        notes = r.notes,
        confirm = when {
            ready -> stringResource(R.string.update_install)
            busy -> null
            else -> stringResource(R.string.update_download)
        },
        onConfirm = { onDismiss(); if (ready) activity?.let(updater::install) else updater.download(r) },
        dismiss = stringResource(R.string.update_later),
        onDismiss = onDismiss,
    )
}

@Composable
private fun NotesAlert(title: String, notes: String, confirm: String?, onConfirm: () -> Unit, dismiss: String?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Aurel.card,
        shape = RoundedCornerShape(12.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Text(
                notes.ifBlank { stringResource(R.string.update_no_notes) }.replace(Regex("(?m)^#+\\s*"), ""),
                style = MaterialTheme.typography.bodyMedium, color = Aurel.muted,
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            if (confirm != null) {
                Button(
                    onClick = onConfirm, shape = RoundedCornerShape(8.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Aurel.text, contentColor = Aurel.bg),
                ) { Text(confirm) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok), color = Aurel.text) }
            }
        },
        dismissButton = dismiss?.takeIf { confirm != null }?.let { { TextButton(onClick = onDismiss) { Text(it, color = Aurel.muted) } } },
    )
}

/** "What's new" after an update, in this build's own language block of the bundled notes. */
@Composable
fun WhatsNewDialog(updater: Updater, onDismiss: () -> Unit) {
    val arabic = LocalContext.current.resources.configuration.locales[0].language == "ar"
    val notes = remember { notesFor(updater.bundledNotes(), arabic) }
    NotesAlert(
        title = stringResource(R.string.update_whats_new_in, updater.currentName),
        notes = notes, confirm = null, onConfirm = onDismiss, dismiss = null, onDismiss = onDismiss,
    )
}

/** The notes file holds an Arabic and an English block, each under its own "## " heading. */
internal fun notesFor(all: String, arabic: Boolean): String {
    val blocks = all.split(Regex("(?m)^(?=## )")).map { it.trim() }.filter { it.isNotEmpty() }
    if (blocks.size < 2) return all
    val isArabic = { b: String -> b.any { it in '\u0600'..'\u06FF' } }
    return (blocks.firstOrNull { isArabic(it) == arabic } ?: blocks.first()).lines().drop(1).joinToString("\n").trim()
}

/**
 * Dialogs that come with the update bar: "what's new" once after an update, the install question on start when a
 * download is ready but its bar was hidden, and the details when the update notification is tapped.
 */
@Composable
fun UpdatePrompts(updater: Updater, openFromNotification: Boolean, onNotificationHandled: () -> Unit) {
    val state by updater.state.collectAsState()
    var whatsNew by rememberSaveable { mutableStateOf(false) }
    var askedInstall by rememberSaveable { mutableStateOf(false) }
    var detailsFor by remember { mutableStateOf<Release?>(null) }
    LaunchedEffect(Unit) { if (updater.takeWhatsNew()) whatsNew = true }
    LaunchedEffect(openFromNotification, state) {
        if (!openFromNotification) return@LaunchedEffect
        val r = when (val s = state) {
            is UpdateState.Ready -> s.release
            is UpdateState.Available -> s.release
            is UpdateState.Failed -> s.release
            else -> null
        } ?: return@LaunchedEffect
        detailsFor = r
        onNotificationHandled()
    }
    val ready = state as? UpdateState.Ready
    if (!askedInstall && ready != null && updater.barClosedFor == ready.release.key && detailsFor == null && !whatsNew) {
        askedInstall = true
        detailsFor = ready.release
    }
    when {
        whatsNew -> WhatsNewDialog(updater) { whatsNew = false }
        detailsFor != null -> NotesDialog(updater, detailsFor!!) { detailsFor = null }
    }
}
