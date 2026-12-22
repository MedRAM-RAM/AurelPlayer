package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Coming
import com.medram.aurelplayer.core.Download
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.settle
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.rememberLanding
import com.medram.aurelplayer.ui.looks.Confirm
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.Entry
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.bytes
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the page tells. */
internal class Keeps(val all: List<Download>, val coming: Coming? = null, val hold: Hold = Hold.NONE, val free: Long? = null, val others: Long = 0)

/** The titles on this device, and those on their way to it. */
@Composable
fun DownloadsScreen(actions: Actions, onBack: () -> Unit) {
    val app = LocalContext.current.app
    val client = app.client
    val kept = client.downloads
    val scope = rememberCoroutineScope()
    val all by kept.list.collectAsState()
    val coming by kept.active.collectAsState()
    val edits = rememberKeepEdits()
    // What was watched on another device counts here too.
    LaunchedEffect(Unit) { runCatching { client.settle() } }
    val free by produceState<Long?>(null, all.count { it.step == Step.READY }) { value = edits.free() }
    var cleared by remember { mutableStateOf(false) }
    val others by produceState(0L, cleared, client.session?.userId) { value = kept.others() }
    DownloadsContent(Keeps(all, coming, rememberHold(), free, others), actions, edits, onBack) { scope.launch { app.keeper.removeOthers(); cleared = !cleared } }
}

@Composable
internal fun DownloadsContent(keeps: Keeps, actions: Actions, edits: KeepEdits, onBack: () -> Unit, onRemoveOthers: () -> Unit) {
    val scope = rememberCoroutineScope()
    val words = timeWords()
    var held by remember { mutableStateOf<UUID?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val coming = keeps.all.filter { it.step != Step.READY }
    val here = keeps.all.filter { it.step == Step.READY }.asReversed()
    val films = here.filter { it.item.kind != ItemKind.EPISODE }
    val series = here.filter { it.item.kind == ItemKind.EPISODE }.groupBy { it.item.seriesId }
        .mapValues { (_, all) -> all.sortedWith(compareBy({ it.item.parentIndex ?: Int.MAX_VALUE }, { it.item.index ?: Int.MAX_VALUE })) }
    val landing = rememberLanding(keeps.all.isNotEmpty())
    val first = (coming.firstOrNull() ?: films.firstOrNull() ?: series.values.firstOrNull()?.firstOrNull())?.item?.id
    fun focus(d: Download) = if (d.item.id == first) Modifier.focusRequester(landing) else Modifier

    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.downloads), onBack)
        if (keeps.all.isEmpty()) Column(Modifier.padding(horizontal = 16.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.downloads_none), style = MaterialTheme.typography.titleMedium, color = Aurel.text)
            Text(stringResource(R.string.downloads_none_hint), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp), color = Aurel.muted)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
            if (keeps.all.isNotEmpty()) item(key = "head") {
                Text(
                    listOfNotNull(
                        if (here.isEmpty()) null else pluralStringResource(R.plurals.titles_count, here.size, here.size),
                        if (here.isEmpty()) null else words.name(bytes(here.sumOf { it.bytes })), keeps.free?.let { stringResource(R.string.downloads_free, words.name(bytes(it))) },
                    ).joinToString(DOT),
                    Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted,
                )
            }
            if (coming.isNotEmpty()) {
                item(key = "coming") {
                    val moving = coming.filter { it.step == Step.WAITING }.map { it.item.id }
                    Group(stringResource(R.string.downloads_coming)) {
                        if (coming.size > 1) TextAction(
                            stringResource(if (moving.isNotEmpty()) R.string.downloads_stop_all else R.string.downloads_go_all),
                            { scope.launch { if (moving.isNotEmpty()) edits.pause(moving) else edits.resume(coming.map { it.item.id }) } },
                            height = 44.dp, padding = 12.dp, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                items(coming, key = { it.item.id }, contentType = { "coming" }) { d ->
                    ComingRow(d, keeps, Modifier.animateItem(), focus(d), onMenu = { held = d.item.id }) { scope.launch { if (d.step == Step.WAITING) edits.pause(listOf(d.item.id)) else edits.resume(listOf(d.item.id)) } }
                }
            }
            fun rows(all: List<Download>) = items(all, key = { it.item.id }, contentType = { "title" }) { d ->
                val item = d.item
                val time = item.runtimeMs?.takeIf { it > 0 }?.let { if (item.positionMs > 0 && !item.played) words.left(it - item.positionMs) else words.duration(it) }
                TitleRow(
                    item, item.name, listOfNotNull(item.episodeLabel?.let(words::name), words.name(bytes(d.bytes)), time).joinToString(DOT),
                    onClick = { actions.play(item, false) }, onMenu = { held = item.id }, Modifier.animateItem(), focus(d),
                )
            }
            if (films.isNotEmpty()) {
                item(key = "films") { Group(stringResource(R.string.downloads_films)) }
                rows(films)
            }
            series.forEach { (id, all) ->
                item(key = "series:$id") {
                    val name = all.first().item.seriesName.orEmpty()
                    Group(name, "${pluralStringResource(R.plurals.episodes_count, all.size, all.size)}$DOT${words.name(bytes(all.sumOf { it.bytes }))}")
                }
                rows(all)
            }
            if (keeps.others > 0) item(key = "others") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 24.dp)) {
                    Text(stringResource(R.string.downloads_others, words.name(bytes(keeps.others))), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted)
                    TextAction(stringResource(R.string.downloads_others_delete), { clearing = true }, Modifier.padding(top = 4.dp), height = 48.dp, padding = 0.dp, start = true, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    keeps.all.find { it.item.id == held }?.let { d -> HeldPlate(d, keeps, actions, edits, scope) { held = null } }
    if (clearing) PlateDialog({ clearing = false }) {
        Confirm(
            stringResource(R.string.downloads_others_delete), stringResource(R.string.downloads_others_text, words.name(bytes(keeps.others))), null,
            stringResource(R.string.delete), ready = true, onCancel = { clearing = false },
        ) { clearing = false; onRemoveOthers() }
    }
}

/** The name of a part of the page, a line about it, and what can be done with all of it. */
@Composable
private fun Group(name: String, detail: String? = null, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 22.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = Aurel.muted)
        }
        action()
    }
}

@Composable
private fun ComingRow(d: Download, keeps: Keeps, modifier: Modifier, focus: Modifier, onMenu: () -> Unit, onToggle: () -> Unit) {
    val item = d.item
    val words = timeWords()
    val moving = d.step == Step.WAITING
    val episode = if (item.kind == ItemKind.EPISODE) listOfNotNull(item.episodeLabel?.let(words::name), words.name(item.name)).joinToString(DOT) else null
    TitleRow(
        // How far it was watched says nothing yet of a file that is not here.
        item.copy(positionMs = 0), item.seriesName ?: item.name, listOfNotNull(episode, standing(d, keeps.coming, keeps.hold)).joinToString("\n"), onClick = onMenu, onMenu = onMenu, modifier, focus,
        end = {
            RowButton(if (moving) PlayerIcons.Pause else if (d.step == Step.FAILED) LibraryIcons.Refresh else PlayerIcons.Download, stringResource(if (moving) R.string.download_pause else if (d.step == Step.FAILED) R.string.download_again else R.string.download_resume), onToggle)
        },
        below = {
            val lit = keeps.coming?.id == item.id
            Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.16f))) {
                Box(Modifier.fillMaxWidth(d.progress).fillMaxHeight().background(Color.White.copy(alpha = if (lit) 1f else 0.5f)))
            }
        },
    )
}

/** What can be done with one title of the page. */
@Composable
private fun HeldPlate(d: Download, keeps: Keeps, actions: Actions, edits: KeepEdits, scope: CoroutineScope, onDismiss: () -> Unit) {
    val item = d.item
    val words = timeWords()
    fun then(act: suspend () -> Unit): () -> Unit = {
        onDismiss()
        scope.launch { act() }
    }
    PlateDialog(onDismiss) {
        val name = if (item.kind == ItemKind.EPISODE) listOfNotNull(item.episodeLabel?.let(words::name), words.name(item.name)).joinToString(DOT) else null
        Plate(item.seriesName ?: item.name, listOfNotNull(name, standing(d, keeps.coming, keeps.hold)).joinToString("\n")) {
            val tv = television()
            val resume = item.positionMs > 0 && !item.played
            when (d.step) {
                Step.READY -> {
                    Entry(if (resume) stringResource(R.string.resume_at, PlaybackRules.formatTime(item.positionMs)) else stringResource(R.string.play), PlayerIcons.Play, initial = tv, onClick = then { actions.play(item, false) })
                    if (resume) Entry(stringResource(R.string.from_start), PlayerIcons.Reset, onClick = then { actions.play(item, true) })
                }
                Step.WAITING -> Entry(stringResource(R.string.download_pause), PlayerIcons.Pause, initial = tv, onClick = then { edits.pause(listOf(item.id)) })
                Step.PAUSED -> Entry(stringResource(R.string.download_resume), PlayerIcons.Download, initial = tv, onClick = then { edits.resume(listOf(item.id)) })
                Step.FAILED -> Entry(stringResource(R.string.download_again), LibraryIcons.Refresh, initial = tv, onClick = then { edits.resume(listOf(item.id)) })
            }
            Entry(stringResource(R.string.details), PlayerIcons.Details, onClick = then { actions.open(item) })
            Entry(
                stringResource(if (d.step == Step.READY) R.string.download_delete else R.string.download_cancel), if (d.step == Step.READY) LibraryIcons.Trash else PlayerIcons.Close,
                onClick = then { edits.remove(listOf(item.id)) },
            )
        }
    }
}
