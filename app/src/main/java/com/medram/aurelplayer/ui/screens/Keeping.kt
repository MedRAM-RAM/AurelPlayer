package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Coming
import com.medram.aurelplayer.core.Download
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Places
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.files
import com.medram.aurelplayer.core.isHere
import com.medram.aurelplayer.core.rights
import com.medram.aurelplayer.core.titlesOf
import com.medram.aurelplayer.downloads.text
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.Entry
import com.medram.aurelplayer.ui.looks.LongEntry
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.looks.bytes
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.looks.versionFacts
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HOUR = 3_600_000L

/** Why titles are not coming although they wait. */
internal enum class Hold(val text: Int) { NONE(R.string.download_waiting), WIFI(R.string.download_wifi), SERVER(R.string.download_server) }

@Composable
internal fun rememberHold(): Hold {
    val app = LocalContext.current.app
    val online by app.client.online.collectAsState()
    val hold by produceState(Hold.NONE, online) {
        while (true) {
            value = withContext(Dispatchers.Default) { if (!app.keeper.allowed()) Hold.WIFI else if (!online) Hold.SERVER else Hold.NONE }
            delay(4_000)
        }
    }
    return hold
}

/** What of a title, or of the series and lists it stands for, is on this device or on its way. */
@Composable
internal fun rememberKept(item: Item): List<Download> {
    val list = LocalContext.current.app.client.downloads.list
    fun mine(all: List<Download>) = all.filter { it.item.id == item.id || it.item.seriesId == item.id || it.item.seasonId == item.id }
    val flow = remember(list, item.id) { list.map(::mine).distinctUntilChanged() }
    return flow.collectAsState(remember(list, item.id) { mine(list.value) }).value
}

/** Whether keeping a title makes sense: not when the server is on this very device, or does not let this user take files. */
@Composable
internal fun mayKeep(item: Item, kept: List<Download>): Boolean {
    val client = LocalContext.current.app.client
    val kind = item.kind == ItemKind.SERIES || item.kind == ItemKind.SEASON || item.kind == ItemKind.COLLECTION || item.kind == ItemKind.PLAYLIST || item.isPlayable && item.kind != ItemKind.SONG
    val rights = rememberLoad(cacheKey = "rights", freshMs = HOUR) { client.rights() }.state
    return kept.isNotEmpty() || kind && !client.isHere && (rights !is Load.Ok || rights.value.download)
}

/** Where titles stand, in a word or two: "42%", "Waiting", "On device". Null when none of them is kept. */
@Composable
internal fun keepLabel(item: Item, kept: List<Download>, hold: Hold): String? {
    val onWay = kept.filter { it.step != Step.READY }
    val moving = onWay.filter { it.step == Step.WAITING }
    return when {
        kept.isEmpty() -> null
        onWay.isEmpty() -> if (item.isPlayable) stringResource(R.string.download_here) else pluralStringResource(R.plurals.episodes_count, kept.size, kept.size)
        moving.isEmpty() -> stringResource(if (onWay.any { it.step == Step.FAILED }) R.string.download_stuck else R.string.download_paused)
        hold != Hold.NONE || moving.all { it.done == 0L } -> stringResource(hold.text)
        else -> {
            val all = moving.sumOf { it.bytes }
            "${if (all > 0) moving.sumOf { it.done } * 100 / all else 0}%"
        }
    }
}

/** What there is to say of one title on its way: how much of it is here and how long it still takes, or why it stands still. */
@Composable
internal fun standing(d: Download, coming: Coming?, hold: Hold): String {
    val words = timeWords()
    val amount = if (d.bytes > 0) stringResource(R.string.download_amount, words.name(bytes(d.done)), words.name(bytes(d.bytes))) else words.name(bytes(d.done))
    val trouble = d.trouble
    return when {
        d.step == Step.READY -> words.name(bytes(d.bytes))
        d.step == Step.FAILED && trouble != null -> stringResource(trouble.text)
        d.step == Step.PAUSED -> listOfNotNull(stringResource(R.string.download_paused), amount.takeIf { d.done > 0 }).joinToString(DOT)
        coming?.id != d.item.id -> listOfNotNull(stringResource(hold.text), amount.takeIf { d.done > 0 } ?: d.bytes.takeIf { it > 0 }?.let { words.name(bytes(it)) }).joinToString(DOT)
        coming.speed > 0 && d.bytes > d.done -> listOf(amount, words.left((d.bytes - d.done) * 1000 / coming.speed)).joinToString(DOT)
        else -> amount
    }
}

/** What can be done with titles on this device. A stand-in answers in tests. */
internal class KeepEdits(
    val keep: suspend (List<UUID>, String?) -> Unit,
    val pause: suspend (List<UUID>) -> Unit,
    val resume: suspend (List<UUID>) -> Unit,
    val remove: suspend (List<UUID>) -> Unit,
    /** The titles behind a series or a list, with their files. */
    val titles: suspend (Item) -> List<Item>,
    /** The room on the storage new titles go to, null when that cannot be told. */
    val free: suspend () -> Long?,
)

@Composable
internal fun rememberKeepEdits(): KeepEdits {
    val app = LocalContext.current.app
    return remember(app) {
        KeepEdits(
            keep = app.keeper::keep, pause = app.keeper::pause, resume = app.keeper::resume, remove = app.keeper::remove, titles = { app.client.behind(it) },
            free = { withContext(Dispatchers.IO) { app.keeper.place(Places.all(app))?.free } },
        )
    }
}

private suspend fun JellyfinClient.behind(item: Item): List<Item> = when (item.kind) {
    ItemKind.SERIES -> files(item.id)
    ItemKind.SEASON -> item.seriesId?.let { files(it) }.orEmpty().filter { it.seasonId == item.id }
    else -> titlesOf(item)
}

internal enum class Which { NEXT, SEASON, ALL }

/** Some titles to bring at once. */
internal data class Offer(val which: Which, val titles: List<Item>) {
    val bytes: Long get() = titles.sumOf { it.versions.firstOrNull()?.bytes ?: 0 }
}

/** What makes sense to take along of a series: some episodes from where the viewer is, the open season, or all that is not [here]. */
internal fun offers(titles: List<Item>, season: Item?, here: Set<UUID>): List<Offer> {
    val missing = titles.filter { it.isPlayable && it.kind != ItemKind.SONG && it.id !in here }
    val ahead = titles.drop(titles.indexOfLast { it.played } + 1).filter { it in missing && it.parentIndex != 0 }
    val unseen = ahead.ifEmpty { missing.filter { !it.played && it.parentIndex != 0 } }
    val ofSeason = missing.filter { season != null && it.seasonId == season.id }
    return buildList {
        if (missing.any { it.kind == ItemKind.EPISODE }) listOf(3, 5, 10).filter { it < unseen.size }.forEach { add(Offer(Which.NEXT, unseen.take(it))) }
        if (ofSeason.isNotEmpty() && ofSeason.size < missing.size) add(Offer(Which.SEASON, ofSeason))
        if (missing.isNotEmpty()) add(Offer(Which.ALL, missing))
    }
}

/** The choice beside the play button that takes a title along, and shows how far it is. */
@Composable
internal fun KeepChoice(page: TitlePage, edits: KeepEdits = rememberKeepEdits(), button: @Composable (icon: ImageVector, name: String, onClick: () -> Unit) -> Unit) {
    val item = page.item
    val kept = rememberKept(item)
    if (!mayKeep(item, kept)) return
    val scope = rememberCoroutineScope()
    var open by remember(item.id) { mutableStateOf(false) }
    var asking by remember(item.id) { mutableStateOf(false) }
    var failed by remember(item.id) { mutableStateOf(false) }
    val here = kept.isNotEmpty() && kept.all { it.step == Step.READY }
    button(if (here) LibraryIcons.Kept else PlayerIcons.Download, keepLabel(item, kept, rememberHold()) ?: stringResource(R.string.download)) {
        failed = false
        // There is nothing to choose for a film with one file.
        if (!item.isPlayable || kept.isNotEmpty() || item.versions.size > 1) open = true else if (!asking) {
            asking = true
            scope.launch {
                failed = !attempt { edits.keep(listOf(item.id), null) }
                open = failed
                asking = false
            }
        }
    }
    if (open) PlateDialog({ open = false }) { KeepPlate(item, page.season, kept, edits, failed) { open = false } }
}

/** All about keeping [item] on this device: what there is to bring, how far it is, and how to be rid of it. */
@Composable
internal fun KeepPlate(item: Item, season: Item?, kept: List<Download>, edits: KeepEdits = rememberKeepEdits(), refused: Boolean = false, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val words = timeWords()
    val hold = rememberHold()
    val coming by LocalContext.current.app.client.downloads.active.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(refused) }
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            failed = !attempt(block)
            busy = false
            if (!failed) onDone()
        }
    }
    val single = kept.singleOrNull()?.takeIf { item.isPlayable }
    val free by produceState<Long?>(null) { value = edits.free() }
    val space = free?.let { stringResource(R.string.downloads_free, words.name(bytes(it))) }
    val note = if (failed) stringResource(R.string.download_refused) else null
    val titles = if (item.isPlayable) null else rememberLoad(item.id) { edits.titles(item) }
    var first = television()
    fun initial() = first.also { first = false }

    Plate(item.seriesName ?: item.name, listOfNotNull(if (single != null) standing(single, coming, hold) else space, note).joinToString("\n")) {
        if (item.isPlayable && kept.isEmpty()) item.versions.ifEmpty { listOf(null) }.forEach { version ->
            val fits = fits(version?.bytes ?: 0, free)
            val facts = version?.let { versionFacts(it) }
            LongEntry(
                if (item.versions.size > 1 && version != null) version.name else stringResource(R.string.download),
                listOfNotNull(facts, if (fits) null else stringResource(R.string.offer_too_big)).joinToString(DOT), PlayerIcons.Download, initial = initial(), ready = fits && !busy,
            ) { run { edits.keep(listOf(item.id), version?.id) } }
        }
        when (val state = titles?.state) {
            // The rest follows once these are here, or the remote would begin at what takes titles away.
            Load.Loading -> repeat(2) { Skeleton(Modifier.padding(14.dp).fillMaxWidth(0.6f).height(28.dp)) }
            is Load.Fail -> ErrorBox(state.message, titles.reload)
            is Load.Ok -> Offers(item, season, state.value, kept, free, busy, ::initial) { run { edits.keep(it.titles.map { title -> title.id }, null) } }
            null -> Unit
        }
        if (titles?.state is Load.Loading) return@Plate
        val waiting = kept.filter { it.step == Step.WAITING }.map { it.item.id }
        val standing = kept.filter { it.step == Step.PAUSED || it.step == Step.FAILED }
        val ready = kept.filter { it.step == Step.READY }
        val onWay = kept.filter { it.step != Step.READY }.map { it.item.id }
        if (waiting.isNotEmpty()) Entry(stringResource(R.string.download_pause), PlayerIcons.Pause, initial = initial()) { run { edits.pause(waiting) } }
        if (standing.isNotEmpty()) {
            val again = standing.all { it.step == Step.FAILED }
            Entry(stringResource(if (again) R.string.download_again else R.string.download_resume), if (again) LibraryIcons.Refresh else PlayerIcons.Download, initial = initial()) { run { edits.resume(standing.map { it.item.id }) } }
        }
        if (onWay.isNotEmpty()) Entry(stringResource(R.string.download_cancel), PlayerIcons.Close, initial = initial()) { run { edits.remove(onWay) } }
        if (ready.isNotEmpty()) LongEntry(
            stringResource(R.string.download_delete), if (item.isPlayable) null else "${titlesCount(ready.map { it.item })}$DOT${words.name(bytes(ready.sumOf { it.bytes }))}",
            LibraryIcons.Trash, initial = initial(),
        ) { run { edits.remove(ready.map { it.item.id }) } }
    }
}

/** What there is to take along of a series or a list. */
@Composable
private fun Offers(item: Item, season: Item?, titles: List<Item>, kept: List<Download>, free: Long?, busy: Boolean, initial: () -> Boolean, onPick: (Offer) -> Unit) {
    val words = timeWords()
    val here = kept.map { it.item.id }.toSet()
    val all = remember(titles, season, here) { offers(titles, season.takeIf { item.kind == ItemKind.SERIES }, here) }
    all.forEach { offer ->
        val count = titlesCount(offer.titles)
        val name = when (offer.which) {
            Which.NEXT -> stringResource(R.string.offer_next, count)
            Which.SEASON -> stringResource(R.string.offer_season, words.name(season?.name.orEmpty()), count)
            Which.ALL -> if (all.size == 1) count else stringResource(R.string.offer_all, count)
        }
        val fits = fits(offer.bytes, free)
        val size = offer.bytes.takeIf { it > 0 }?.let { words.name(bytes(it)) }
        LongEntry(name, listOfNotNull(size, if (fits) null else stringResource(R.string.offer_too_big)).joinToString(DOT), PlayerIcons.Download, initial = initial(), ready = fits && !busy) { onPick(offer) }
    }
}

/** "3 episodes", or "3 titles" when there are films among them. */
@Composable
private fun titlesCount(all: List<Item>): String =
    pluralStringResource(if (all.all { it.kind == ItemKind.EPISODE }) R.plurals.episodes_count else R.plurals.titles_count, all.size, all.size)

/** What Android and the other apps are left with, as in the transfer itself. */
private const val SPARE = 200L * 1024 * 1024

private fun fits(bytes: Long, free: Long?) = free == null || bytes <= free - SPARE
