package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.delete
import com.medram.aurelplayer.core.moveInPlaylist
import com.medram.aurelplayer.core.playlist
import com.medram.aurelplayer.core.removeFromPlaylist
import com.medram.aurelplayer.core.renamePlaylist
import com.medram.aurelplayer.core.rights
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.ProgressLine
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.components.rememberLanding
import com.medram.aurelplayer.ui.looks.Confirm
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.Entry
import com.medram.aurelplayer.ui.looks.Extra
import com.medram.aurelplayer.ui.looks.NameField
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.TitleMenu
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.looks.combined
import com.medram.aurelplayer.ui.looks.facts
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.launch

private const val HOUR = 3_600_000L

/** What a playlist page does on the server. */
internal class PlaylistEdits(
    /** Moves the title with this entry id to a place counted from 0. */
    val move: suspend (String, Int) -> Unit,
    val remove: suspend (String) -> Unit,
    val rename: suspend (String) -> Unit,
    /** Null when this user may not delete the list. */
    val delete: (suspend () -> Unit)?,
)

/** A playlist in its own order. A tap plays from there on through the rest. */
@Composable
fun PlaylistScreen(id: String, name: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val list = remember(id) { UUID.fromString(id) }
    val load = rememberLoad(list, cacheKey = "playlist:$list", freshMs = 0) { client.playlist(list) }
    ReloadOnReturn(load.reload)
    val whole = rememberLoad(list, cacheKey = "item:$list", freshMs = 0) { client.item(list) }
    val rights = rememberLoad(cacheKey = "rights", freshMs = HOUR) { client.rights() }
    val own = (whole.state as? Load.Ok)?.value
    val mayDelete = own?.canDelete == true && (rights.state as? Load.Ok)?.value?.delete == true
    val edits = remember(list, mayDelete) {
        PlaylistEdits(
            move = { entry, to -> client.moveInPlaylist(list, entry, to) },
            remove = { client.removeFromPlaylist(list, listOf(it)) },
            rename = { client.renamePlaylist(list, it); whole.reload() },
            delete = if (mayDelete) suspend { client.delete(list); ScreenCache.clear() } else null,
        )
    }
    PlaylistContent(own?.name ?: name, load, actions, onBack, edits)
}

@Composable
internal fun PlaylistContent(name: String, load: Loaded<List<Item>>, actions: Actions, onBack: () -> Unit, edits: PlaylistEdits) {
    val titles = (load.state as? Load.Ok)?.value.orEmpty()
    val playable = remember(titles) { titles.filter { it.isPlayable } }
    var menu by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<Item?>(null) }
    val landing = rememberLanding(playable.isNotEmpty())
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(name, onBack)
        when (val state = load.state) {
            Load.Loading -> repeat(4) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(72.dp)) }
            is Load.Fail -> ErrorBox(state.message, load.reload)
            is Load.Ok -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
                item(key = "head") {
                    val length = titles.sumOf { it.runtimeMs ?: 0 }
                    Text(
                        listOfNotNull(pluralStringResource(R.plurals.titles_count, titles.size, titles.size), if (length > 0) timeWords().duration(length) else null).joinToString(DOT),
                        Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted,
                    )
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (playable.isNotEmpty()) {
                            TextAction(stringResource(R.string.play), { actions.playAll(playable, playable.first()) }, Modifier.focusRequester(landing), icon = PlayerIcons.Play, solid = true, height = 48.dp)
                            TextAction(stringResource(R.string.shuffle), { playable.shuffled().let { actions.playAll(it, it.first()) } }, icon = LibraryIcons.Shuffle, height = 48.dp)
                        }
                        Spacer(Modifier.weight(1f))
                        MoreButton { menu = true }
                    }
                }
                if (titles.isEmpty()) item(key = "empty") { EmptyBox(stringResource(R.string.playlist_empty)) }
                items(titles, key = { it.entryId ?: it.id }, contentType = { "title" }) { item ->
                    PlaylistRow(item, Modifier.animateItem(), onPlay = { if (item.isPlayable) actions.playAll(playable, item) else actions.open(item) }) { held = item }
                }
            }
        }
    }
    held?.let { item ->
        val at = titles.indexOfFirst { it.entryId == item.entryId }
        fun edit(block: suspend (String) -> Unit): suspend () -> Unit = { item.entryId?.let { block(it) }; load.reload() }
        val more = if (item.entryId == null || at < 0) emptyList() else listOfNotNull(
            if (at > 0) Extra(stringResource(R.string.playlist_up), PlayerIcons.Up, edit { edits.move(it, at - 1) }) else null,
            if (at < titles.lastIndex) Extra(stringResource(R.string.playlist_down), PlayerIcons.Chevron, edit { edits.move(it, at + 1) }) else null,
            Extra(stringResource(R.string.playlist_remove), PlayerIcons.Close, edit(edits.remove)),
        )
        TitleMenu(item, actions, onChanged = load.reload, extras = more) { held = null }
    }
    if (menu) ListMenu(name, edits, onGone = onBack) { menu = false }
}

@Composable
private fun PlaylistRow(item: Item, modifier: Modifier, onPlay: () -> Unit, onMenu: () -> Unit) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).tvFocus().combined(onPlay, onMenu).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.width(118.dp).aspectRatio(16f / 9f).clip(artworkShape)) {
                Artwork(item.thumbUrl ?: item.backdropUrl ?: item.posterUrl, Modifier.matchParentSize())
                item.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.seriesName ?: item.name, style = MaterialTheme.typography.titleSmall, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(facts(item, timeWords()), style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        MoreButton(onMenu)
    }
}

@Composable
private fun MoreButton(onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).tvFocus().combined(onClick), contentAlignment = Alignment.Center) {
        Icon(LibraryIcons.More, stringResource(R.string.more), tint = Aurel.text, modifier = Modifier.size(22.dp))
    }
}

private enum class ListSheet { MAIN, RENAME, DELETE }

/** What can be done with the list itself. */
@Composable
private fun ListMenu(name: String, edits: PlaylistEdits, onGone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf(ListSheet.MAIN) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            failed = !attempt(block)
            busy = false
            if (!failed) onDismiss()
        }
    }
    val note = if (failed) stringResource(R.string.menu_failed) else null
    PlateDialog(onDismiss, onBack = { if (sheet == ListSheet.MAIN) onDismiss() else sheet = ListSheet.MAIN }) {
        when (sheet) {
            ListSheet.MAIN -> Plate(name, note) {
                Entry(stringResource(R.string.playlist_rename), LibraryIcons.Pencil, initial = true) { sheet = ListSheet.RENAME }
                if (edits.delete != null) Entry(stringResource(R.string.delete), LibraryIcons.Trash) { sheet = ListSheet.DELETE }
            }
            ListSheet.RENAME -> Plate(stringResource(R.string.playlist_rename), note) {
                NameField(stringResource(R.string.name), stringResource(R.string.save), start = name, ready = !busy) { run { edits.rename(it) } }
            }
            ListSheet.DELETE -> Confirm(stringResource(R.string.delete), stringResource(R.string.playlist_delete_text, name), note, stringResource(R.string.delete), !busy, onCancel = { sheet = ListSheet.MAIN }) {
                run { edits.delete?.invoke(); onGone() }
            }
        }
    }
}
