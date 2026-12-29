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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.launch

/** The release the bar is about, if it has one to show. A running download always shows. */
private fun UpdateState.barRelease(closed: String?): Release? = when (this) {
    is UpdateState.Downloading -> release
    is UpdateState.Verifying -> release
    is UpdateState.Available -> release.takeIf { it.key != closed }
    is UpdateState.Ready -> release.takeIf { it.key != closed }
    is UpdateState.Failed -> release.takeIf { it.key != closed }
    else -> null
}

/** What there is to say about an update: in a line of its own, and in the few words of a button. */
internal class UpdateNotice(val release: Release, val text: String, val short: String, val step: Step?, val progress: Float?) {
    enum class Step { DOWNLOAD, CANCEL, INSTALL }
}

/** Null while there is nothing to say, or it was hidden for this version. */
@Composable
internal fun rememberUpdate(updater: Updater): UpdateNotice? {
    if (!com.medram.aurelplayer.LocalUpdatesAllowed.current) return null
    val state by updater.state.collectAsState()
    val s = state
    val r = (if (updater.stopped) null else s.barRelease(updater.barClosedFor)) ?: return null
    fun saved(a: UpdateState.Available) = if (a.saved > 0 && r.size > 0) (a.saved * 100 / r.size).toInt().coerceIn(0, 99) else null
    return when (s) {
        is UpdateState.Downloading -> UpdateNotice(r, stringResource(R.string.update_downloading, r.name, s.percent), stringResource(R.string.update_short_downloading, s.percent), UpdateNotice.Step.CANCEL, s.percent / 100f)
        is UpdateState.Verifying -> UpdateNotice(r, stringResource(R.string.update_verifying, r.name), stringResource(R.string.update_short_verifying), null, 1f)
        is UpdateState.Ready -> UpdateNotice(r, stringResource(R.string.update_ready, r.name), stringResource(R.string.update_short_ready), UpdateNotice.Step.INSTALL, null)
        is UpdateState.Failed -> UpdateNotice(r, stringResource(R.string.update_failed, r.name), stringResource(R.string.update_short_available), UpdateNotice.Step.DOWNLOAD, null)
        is UpdateState.Available -> UpdateNotice(
            r, saved(s)?.let { stringResource(R.string.update_paused, r.name, it) } ?: stringResource(R.string.update_available, r.name),
            stringResource(R.string.update_short_available), UpdateNotice.Step.DOWNLOAD, saved(s)?.div(100f),
        )
        else -> null
    }
}

/** How much of the update is here, moving on without steps. */
@Composable
internal fun UpdateNotice.moving(): Float = animateFloatAsState(progress ?: 0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow), label = "update progress").value

/** Whether something of the app stands above the page already, so that the page itself begins below the status bar. */
internal val LocalTopTaken = compositionLocalOf { false }

/**
 * The page with what there is to say about an update above it, on the page's own colour and in the same line as its top:
 * a part of the page rather than a bar over it. The download fills its lower edge.
 */
@Composable
internal fun UpdateTop(updater: Updater, shown: Boolean, ground: () -> Color, modifier: Modifier = Modifier, page: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val now = rememberUpdate(updater).takeIf { shown }
    // While it folds away it still says what it said.
    val last = remember { arrayOfNulls<UpdateNotice>(1) }
    if (now != null) last[0] = now
    var details by remember { mutableStateOf<Release?>(null) }
    Column(modifier) {
        if (now != null) Spacer(Modifier.fillMaxWidth().drawBehind { drawRect(ground()) }.windowInsetsTopHeight(WindowInsets.statusBars))
        AnimatedVisibility(now != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            last[0]?.let { UpdateLine(updater, it, Modifier.drawBehind { drawRect(ground()) }) { details = it.release } }
        }
        Box(Modifier.weight(1f).fillMaxWidth().then(if (now != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) {
            CompositionLocalProvider(LocalTopTaken provides (now != null)) { page() }
        }
    }
    details?.let { r -> NotesDialog(updater, r, onDismiss = { details = null }) }
}

@Composable
private fun UpdateLine(updater: Updater, notice: UpdateNotice, modifier: Modifier, onDetails: () -> Unit) {
    val activity = LocalContext.current as? Activity
    val step = rememberStep(updater, notice, activity)
    val progress = notice.moving()
    Box(modifier.fillMaxWidth().testTag("update")) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = stringResource(R.string.update_details), onClick = onDetails), contentAlignment = Alignment.CenterStart) {
                Text(notice.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Aurel.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (step != null) TextButton(onClick = step.second) { Text(step.first, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Aurel.text) }
            // Nothing hides a download that is running.
            if (notice.step == UpdateNotice.Step.CANCEL || notice.step == null) Spacer(Modifier.width(8.dp))
            else IconButton(onClick = { updater.closeBar(notice.release) }) { Icon(PlayerIcons.Close, stringResource(R.string.update_close_bar), tint = Aurel.muted, modifier = Modifier.size(18.dp)) }
        }
        if (notice.progress != null) Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp).fillMaxWidth().height(2.dp).clip(CircleShape).background(Aurel.line2)) {
            Box(Modifier.fillMaxWidth(progress).height(2.dp).background(Aurel.text))
        }
    }
}

/** The one thing to do next, by its name. */
@Composable
private fun rememberStep(updater: Updater, notice: UpdateNotice, activity: Activity?): Pair<String, () -> Unit>? {
    val ctx = LocalContext.current
    return when (notice.step) {
        UpdateNotice.Step.CANCEL -> stringResource(R.string.cancel) to {
            updater.cancel()
            Toast.makeText(ctx, R.string.update_cancelled, Toast.LENGTH_SHORT).show()
        }
        UpdateNotice.Step.INSTALL -> stringResource(if (updater.needsInstallPermission(ctx)) R.string.update_allow else R.string.update_install) to { activity?.let(updater::install); Unit }
        UpdateNotice.Step.DOWNLOAD -> stringResource(R.string.update_download) to { updater.download(notice.release) }
        null -> null
    }
}

/** The update as one of the places of a wide screen, drawn by [entry]. Choosing it shows what is new and what can be done. */
@Composable
internal fun UpdateEntry(updater: Updater, entry: @Composable (UpdateNotice, open: () -> Unit) -> Unit) = WithUpdate(updater) { notice, open -> if (notice != null) entry(notice, open) }

/** [content] stays where it is, with the focus in it, when an update turns up; its notice is null until then. */
@Composable
internal fun WithUpdate(updater: Updater, content: @Composable (UpdateNotice?, open: () -> Unit) -> Unit) {
    if (LocalSample.current) return content(null) {}
    val notice = rememberUpdate(updater)
    var details by remember { mutableStateOf<Release?>(null) }
    content(notice) { details = notice?.release }
    details?.let { r -> NotesDialog(updater, r, onDismiss = { details = null }) }
}

/** The release notes of [r], with the next step (download or install) as the main button. */
@Composable
private fun NotesDialog(updater: Updater, r: Release, onDismiss: () -> Unit) {
    val state by updater.state.collectAsState()
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val ready = state is UpdateState.Ready
    val busy = state is UpdateState.Downloading || state is UpdateState.Verifying
    NotesAlert(
        title = stringResource(R.string.update_whats_new_in, r.name),
        notes = r.notes,
        confirm = stringResource(if (state is UpdateState.Downloading) R.string.update_go_on else if (busy) android.R.string.ok else if (!ready) R.string.update_download else if (updater.needsInstallPermission(ctx)) R.string.update_allow else R.string.update_install),
        onConfirm = { onDismiss(); if (ready) activity?.let(updater::install) else if (!busy) updater.download(r) },
        dismiss = if (state is UpdateState.Downloading) stringResource(R.string.update_stop_download) else if (busy) null else stringResource(R.string.update_later),
        onDismiss = onDismiss,
        onSecond = { if (state is UpdateState.Downloading) updater.cancel(); onDismiss() },
    )
}

@Composable
private fun NotesAlert(title: String, notes: String, confirm: String, onConfirm: () -> Unit, dismiss: String?, onDismiss: () -> Unit, onSecond: () -> Unit = onDismiss) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 160.dp.toPx() }
    // The remote stays on the buttons; up and down move the notes above them.
    val turning = Modifier.onPreviewKeyEvent {
        val way = when (it.key) { Key.DirectionDown -> step; Key.DirectionUp -> -step; else -> return@onPreviewKeyEvent false }
        if (it.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(way) }
        true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Aurel.card,
        shape = RoundedCornerShape(12.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Text(
                notes.ifBlank { stringResource(R.string.update_no_notes) }.replace(Regex("(?m)^#+\\s*"), ""),
                style = MaterialTheme.typography.bodyMedium, color = Aurel.muted,
                modifier = Modifier.heightIn(max = if (television()) 250.dp else 360.dp).verticalScroll(scroll),
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm, shape = RoundedCornerShape(8.dp), modifier = turning.tvFocus(initial = true, frame = true),
                colors = ButtonDefaults.buttonColors(containerColor = Aurel.text, contentColor = Color.Black),
            ) { Text(confirm) }
        },
        dismissButton = dismiss?.let { { TextButton(onClick = onSecond, modifier = turning.tvFocus()) { Text(it, color = Aurel.text) } } },
    )
}

/** "What's new" after an update, in this build's own language block of the bundled notes. */
@Composable
fun WhatsNewDialog(updater: Updater, onDismiss: () -> Unit) {
    val arabic = LocalContext.current.resources.configuration.locales[0].language == "ar"
    val notes = remember { notesFor(updater.bundledNotes(), arabic) }
    NotesAlert(
        title = stringResource(R.string.update_whats_new_in, updater.currentName),
        notes = notes, confirm = stringResource(android.R.string.ok), onConfirm = onDismiss, dismiss = null, onDismiss = onDismiss,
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
    if (!com.medram.aurelplayer.LocalUpdatesAllowed.current) return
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
