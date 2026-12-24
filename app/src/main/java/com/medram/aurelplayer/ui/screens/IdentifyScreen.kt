package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Match
import com.medram.aurelplayer.core.matches
import com.medram.aurelplayer.core.put
import com.medram.aurelplayer.core.take
import com.medram.aurelplayer.player.Crop
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.looks.ChoiceRow
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.cancel

/** What the server is to look for. */
internal data class Clue(val name: String, val year: Int?, val ids: Map<String, String> = emptyMap())

/** Says which title a file really is, when the server took it for another one. */
@Composable
fun IdentifyScreen(id: String, name: String, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val item = remember(id) { UUID.fromString(id) }
    val load = rememberLoad(item, cacheKey = "item:$item") { client.item(item) }
    val known = (load.state as? Load.Ok)?.value
    if (known == null) Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.identify_title), onBack)
        (load.state as? Load.Fail)?.let { ErrorBox(it.message, load.reload) }
    } else IdentifyContent(
        known, search = { client.matches(item, known.kind, it.name.ifBlank { null }, it.year, it.ids) },
        take = { match, pictures -> client.take(item, match, pictures) }, onBack,
    )
}

@Composable
internal fun IdentifyContent(item: Item, search: suspend (Clue) -> List<Match>, take: suspend (Match, pictures: Boolean) -> Unit, onBack: () -> Unit) {
    val window = remember { SettingsWindow() }
    val doing = rememberDoing()
    val words = timeWords()
    var name by rememberSaveable { mutableStateOf(item.name) }
    var year by rememberSaveable { mutableStateOf(item.year) }
    var imdb by rememberSaveable { mutableStateOf("") }
    var tmdb by rememberSaveable { mutableStateOf("") }
    // The ids it has now belong to the title it was taken for, so they are not looked for.
    val clue = Clue(name, year, buildMap { if (imdb.isNotEmpty()) put("Imdb", imdb); if (tmdb.isNotEmpty()) put("Tmdb", tmdb) })
    var again by remember { mutableIntStateOf(0) }
    val found = key(clue, again) { rememberLoad { search(clue) } }
    val none = stringResource(R.string.edit_empty)

    @Composable
    fun Field(title: Int, value: String, keys: KeyboardType, fits: (String) -> Boolean = { true }, onDone: (String) -> Unit) {
        val label = stringResource(title)
        SetRow(label, value.ifEmpty { null }?.let(words::name) ?: none) { window.open { WordsWindow(label, value, keys = keys, fits = fits, confirm = stringResource(R.string.identify_search), onDismiss = window::close) { window.close(); onDone(it) } } }
    }
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.identify_title), onBack)
        LazyColumn(Modifier.widthIn(max = 720.dp), contentPadding = PaddingValues(bottom = 32.dp + LocalFoot.current)) {
            item(key = "clue") {
                Column(Modifier.padding(horizontal = 12.dp)) {
                    Note(stringResource(R.string.identify_text))
                    DoingNote(doing, stringResource(R.string.identify_busy))
                    SetGroup {
                        Field(R.string.edit_name, name, KeyboardType.Text) { name = it }
                        if (item.kind != ItemKind.PERSON) Field(R.string.edit_year, year?.toString().orEmpty(), KeyboardType.Number, { it.isEmpty() || western(it).toIntOrNull() != null }) { year = western(it).toIntOrNull() }
                        if (item.kind != ItemKind.COLLECTION) Field(R.string.identify_imdb, imdb, KeyboardType.Ascii) { imdb = it }
                        Field(R.string.identify_tmdb, tmdb, KeyboardType.Ascii) { tmdb = it }
                    }
                }
                SectionTitle(stringResource(R.string.identify_results))
            }
            when (val state = found.state) {
                Load.Loading -> items(3, key = { "wait$it" }) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(96.dp)) }
                is Load.Fail -> item(key = "lost") {
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        Note(stringResource(R.string.identify_failed), danger = true)
                        TextAction(stringResource(R.string.retry), { again++ })
                    }
                }
                is Load.Ok -> {
                    if (state.value.isEmpty()) item(key = "nothing") { Column(Modifier.padding(horizontal = 12.dp)) { Note(stringResource(R.string.identify_nothing)) } }
                    itemsIndexed(state.value, contentType = { _, _ -> "match" }) { _, match ->
                        val open = { if (!doing.busy) window.open { TakeWindow(match, window::close) { pictures -> window.close(); doing.run(after = { ScreenCache.clear(); onBack() }) { take(match, pictures) } } } }
                        PictureRow(
                            picture = { Box(Modifier.width(56.dp).aspectRatio(2f / 3f).clip(artworkShape).background(Aurel.card)) { AsyncImage(match.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } },
                            name = match.name, detail = listOfNotNull(match.year?.toString(), match.overview?.ifBlank { null }?.let(words::name)).joinToString(DOT), onClick = open, onMenu = open, end = {},
                        )
                    }
                }
            }
        }
    }
    window.Show()
}

/** Asks before everything the server knows of the title is replaced. */
@Composable
private fun TakeWindow(match: Match, onDismiss: () -> Unit, onTake: (Boolean) -> Unit) = PlateDialog(onDismiss) {
    var pictures by remember { mutableStateOf(true) }
    Plate(
        listOfNotNull(match.name, match.year?.toString()).joinToString(DOT), stringResource(R.string.identify_take_text),
        foot = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextAction(stringResource(R.string.cancel), onDismiss, Modifier.weight(1f))
                TextAction(stringResource(R.string.identify_take), { onTake(pictures) }, Modifier.weight(1f), initial = true, solid = true)
            }
        },
    ) { ChoiceRow(stringResource(R.string.identify_pictures), pictures, many = true) { pictures = !pictures } }
}
