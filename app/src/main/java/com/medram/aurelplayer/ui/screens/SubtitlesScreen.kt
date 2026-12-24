package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Download
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.RemoteSubtitle
import com.medram.aurelplayer.core.TrackInfo
import com.medram.aurelplayer.core.addSubtitle
import com.medram.aurelplayer.core.deleteSubtitle
import com.medram.aurelplayer.core.idOf
import com.medram.aurelplayer.core.languages
import com.medram.aurelplayer.player.Languages
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.rememberLanding
import com.medram.aurelplayer.ui.looks.ChoiceRow
import com.medram.aurelplayer.ui.looks.Confirm
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.GroupName
import com.medram.aurelplayer.ui.looks.LongEntry
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/** What the page asks the server for. Tests answer in its place. */
internal class SubtitleDesk(
    val search: suspend (UUID, String) -> List<RemoteSubtitle>,
    val take: suspend (UUID, RemoteSubtitle) -> Unit,
    val add: suspend (UUID, Picked, language: String, forced: Boolean, hearingImpaired: Boolean) -> Unit,
    val delete: suspend (UUID, TrackInfo) -> Unit,
    val languages: suspend () -> List<Pair<String, String>>,
)

/** A subtitle file is text; anything of this size is something else. */
private const val MOST = 8_000_000L

/** The endings of the subtitle files Jellyfin takes. */
private val endings = setOf("srt", "ass", "ssa", "vtt", "sub", "smi")

/** The subtitles of a title: those it has, those the server's sources find, and files of this device. */
@Composable
fun SubtitlesScreen(id: String, name: String, onBack: () -> Unit) {
    val app = LocalContext.current.app
    val client = app.client
    val item = remember(id) { UUID.fromString(id) }
    val load = rememberLoad(item, cacheKey = "item:$item", freshMs = 0) { client.item(item) }
    val own by app.player.collectAsState()
    val desk = remember {
        SubtitleDesk(
            search = client::searchSubtitles, take = { to, found -> client.downloadSubtitle(to, found.id) },
            add = { to, file, language, forced, impaired -> client.addSubtitle(to, file.bytes, file.ending, language, forced, impaired) },
            delete = { from, track -> client.deleteSubtitle(from, track.index) }, languages = client::languages,
        )
    }
    SubtitlesContent(name, load, desk, listOf(own.subtitleLanguage, client.lastHabits?.subtitle), onBack)
}

@Composable
internal fun SubtitlesContent(name: String, load: Loaded<Item>, desk: SubtitleDesk, wanted: List<String?>, onBack: () -> Unit) {
    val item = (load.state as? Load.Ok)?.value
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.subs_title), onBack)
        when (val state = load.state) {
            is Load.Fail -> ErrorBox(state.message, load.reload)
            // A row that led here knows the title without its files.
            else -> if (item == null || item.versions.isEmpty() && item.isPlayable) Skeleton(Modifier.padding(16.dp).fillMaxWidth().height(120.dp)) else Found(name, item, load.reload, desk, wanted)
        }
    }
}

@Composable
private fun Found(name: String, item: Item, reload: () -> Unit, desk: SubtitleDesk, wanted: List<String?>) {
    val scope = rememberCoroutineScope()
    val doing = rememberDoing()
    val window = remember { SettingsWindow() }
    val words = timeWords()
    var at by rememberSaveable { mutableIntStateOf(0) }
    val version = item.versions.getOrNull(at) ?: item.versions.firstOrNull()
    // Each file is a title of its own to the server.
    val file = version?.id?.let { runCatching { idOf(it) }.getOrNull() } ?: item.id
    val own = version?.subtitles.orEmpty()
    val usual = remember(own) { (wanted + Locale.getDefault().language + "ara" + "eng" + own.map { it.language }).mapNotNull { Languages.searchCode(it) }.distinct().take(5) }
    var other by rememberSaveable { mutableStateOf<String?>(null) }
    var language by rememberSaveable { mutableStateOf(usual.first()) }
    var again by remember { mutableIntStateOf(0) }
    val found = key(file, language, again) { rememberLoad { desk.search(file, language) } }
    var taken by remember(file) { mutableStateOf(emptySet<String>()) }
    var taking by remember { mutableStateOf<String?>(null) }
    val added = stringResource(R.string.subs_added)
    val gone = stringResource(R.string.subs_deleted)
    val wrong = stringResource(R.string.subs_wrong_file)

    /** The server reads the folder again in its own time. */
    fun look() { scope.launch { repeat(3) { delay(1_500); reload() } } }

    val pick = rememberPicker("*/*", most = MOST, onTooLarge = { doing.note = wrong }) { picked ->
        if (picked.ending !in endings) doing.note = wrong
        else window.open { AddWindow(picked, usual, language, desk, window::close) { to, forced, impaired -> window.close(); doing.run(added, ::look) { desk.add(file, picked, to, forced, impaired) } } }
    }
    val landing = rememberLanding(true)
    LazyColumn(Modifier.fillMaxSize().widthIn(max = 720.dp), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp + LocalFoot.current)) {
        item(key = "about") {
            Note(listOfNotNull(item.seriesName, item.episodeLabel?.let(words::name), item.name.ifBlank { name }).joinToString(DOT))
            if (item.versions.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { item.versions.forEachIndexed { i, v -> Chip(v.name, i == at, role = Role.RadioButton) { at = i } } }
            DoingNote(doing)
        }
        item(key = "own") {
            SetGroup(stringResource(R.string.subs_own)) {
                if (own.isEmpty()) Note(stringResource(R.string.subs_none))
                own.forEach { track ->
                    // Only a file beside the video can be deleted; one inside it is a part of it.
                    if (!track.external) SetFact(words.name(track.title), stringResource(R.string.subs_inside))
                    else SetRow(words.name(track.title), stringResource(R.string.subs_beside)) {
                        window.open { DeleteWindow(track.title, window::close) { window.close(); doing.run(gone, ::look) { desk.delete(file, track) } } }
                    }
                }
                if (pick != null) SetRow(stringResource(R.string.subs_from_device), stringResource(R.string.subs_from_device_hint), icon = PlayerIcons.AddFile, onClick = pick)
            }
        }
        item(key = "search") {
            val more = stringResource(R.string.subs_other_language)
            val rest = rememberLoad(cacheKey = "languages", freshMs = 86_400_000) { desk.languages() }
            Column(Modifier.padding(top = 22.dp)) {
                Text(stringResource(R.string.subs_search), Modifier.padding(horizontal = 14.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Aurel.muted)
                FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (usual + listOfNotNull(other)).distinct().forEachIndexed { i, code ->
                        Chip(Languages.displayName(code) ?: code, code == language, if (i == 0) Modifier.focusRequester(landing) else Modifier, role = Role.RadioButton) { if (code == language) again++ else language = code }
                    }
                    val all = (rest.state as? Load.Ok)?.value.orEmpty()
                    if (all.isNotEmpty()) Chip(more, false, end = PlayerIcons.Chevron) {
                        window.pick(more, all.map { (code, name) -> code to (Languages.displayName(code) ?: name) }.sortedBy { it.second }, language) { other = it; language = it }
                    }
                }
            }
        }
        when (val state = found.state) {
            Load.Loading -> items(4, key = { "wait$it" }) { Skeleton(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().height(44.dp)) }
            is Load.Fail -> item(key = "lost") {
                Note(stringResource(R.string.subs_failed), danger = true)
                TextAction(stringResource(R.string.retry), { again++ }, Modifier.padding(horizontal = 6.dp))
            }
            is Load.Ok -> {
                if (state.value.isEmpty()) item(key = "nothing") { Note(stringResource(R.string.subs_nothing)) }
                items(state.value, key = { it.id }, contentType = { "found" }) { sub ->
                    val here = sub.id in taken
                    val facts = listOfNotNull(
                        stringResource(R.string.subs_exact).takeIf { sub.exact }, sub.provider?.let(words::name), sub.format?.uppercase(), sub.downloads?.let { stringResource(R.string.subs_downloads, it) },
                        stringResource(R.string.subs_forced).takeIf { sub.forced }, stringResource(R.string.subs_impaired).takeIf { sub.hearingImpaired }, stringResource(R.string.subs_machine).takeIf { sub.machine },
                    )
                    LongEntry(
                        words.name(sub.name), if (taking == sub.id) stringResource(R.string.subs_taking) else if (here) added else facts.joinToString(DOT),
                        if (here) PlayerIcons.Check else PlayerIcons.Download, ready = taking == null,
                    ) {
                        if (here || doing.busy) return@LongEntry
                        taking = sub.id
                        doing.run(added, ::look) { try { desk.take(file, sub); taken = taken + sub.id } finally { taking = null } }
                    }
                }
            }
        }
    }
    window.Show()
}

@Composable
private fun DeleteWindow(name: String, onDismiss: () -> Unit, onDelete: () -> Unit) = PlateDialog(onDismiss) {
    Confirm(stringResource(R.string.subs_delete), stringResource(R.string.subs_delete_text, name), null, stringResource(R.string.delete), ready = true, onCancel = onDismiss, onConfirm = onDelete)
}

/** Asks which language a file of this device is in, and what kind of subtitle it is. */
@Composable
private fun AddWindow(file: Picked, usual: List<String>, start: String, desk: SubtitleDesk, onDismiss: () -> Unit, onAdd: (String, Boolean, Boolean) -> Unit) {
    var language by remember { mutableStateOf(start) }
    var forced by remember { mutableStateOf(false) }
    var impaired by remember { mutableStateOf(false) }
    val rest = rememberLoad(cacheKey = "languages", freshMs = 86_400_000) { desk.languages() }
    val all = (usual + start + (rest.state as? Load.Ok)?.value.orEmpty().map { it.first }).distinct()
    PlateDialog(onDismiss) {
        Plate(stringResource(R.string.subs_from_device), file.name, foot = { TextAction(stringResource(R.string.subs_send), { onAdd(language, forced, impaired) }, Modifier.fillMaxWidth(), solid = true) }) {
            ChoiceRow(stringResource(R.string.subs_forced), forced, stringResource(R.string.subs_forced_hint), many = true) { forced = !forced }
            ChoiceRow(stringResource(R.string.subs_impaired), impaired, many = true) { impaired = !impaired }
            GroupName(stringResource(R.string.subs_language))
            all.forEach { code -> ChoiceRow(Languages.displayName(code) ?: code, code == language) { language = code } }
        }
    }
}
