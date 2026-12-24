package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.OtherPicture
import com.medram.aurelplayer.core.OwnPicture
import com.medram.aurelplayer.core.PictureKind
import com.medram.aurelplayer.core.delete
import com.medram.aurelplayer.core.offers
import com.medram.aurelplayer.core.pictures
import com.medram.aurelplayer.core.put
import com.medram.aurelplayer.core.remove
import com.medram.aurelplayer.core.take
import com.medram.aurelplayer.player.Crop
import com.medram.aurelplayer.player.Languages
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.components.framed
import com.medram.aurelplayer.ui.components.pressable
import com.medram.aurelplayer.ui.components.rememberLanding
import com.medram.aurelplayer.ui.looks.Confirm
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.cancel

/** What the page asks the server for. Tests answer in its place. */
internal class PictureDesk(
    val offers: suspend (PictureKind, everyLanguage: Boolean) -> List<OtherPicture>,
    val take: suspend (PictureKind, OtherPicture) -> Unit,
    val put: suspend (PictureKind, Picked) -> Unit,
    /** Null where the way to the server lets nothing be deleted. */
    val remove: (suspend (OwnPicture) -> Unit)?,
)

/** A photo of a phone's camera fits; the server makes smaller ones of it by itself. */
private const val MOST = 25_000_000L

/** The pictures of a title: those it has, those the server's sources offer, and files of this device. */
@Composable
fun PicturesScreen(id: String, name: String, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val item = remember(id) { UUID.fromString(id) }
    val desk = remember(item) {
        PictureDesk(
            offers = { kind, every -> client.offers(item, kind, every) }, take = { kind, one -> client.take(item, kind, one) },
            put = { kind, file -> client.put(item, kind, file.bytes, file.type) }, remove = if (client.session?.isAurelLink == false) ({ client.remove(item, it) }) else null,
        )
    }
    PicturesContent(name, rememberLoad(item) { client.pictures(item) }, desk, onBack)
}

@Composable
internal fun PicturesContent(name: String, own: Loaded<List<OwnPicture>>, desk: PictureDesk, onBack: () -> Unit) {
    val words = timeWords()
    val doing = rememberDoing()
    val window = remember { SettingsWindow() }
    var kind by rememberSaveable { mutableStateOf(PictureKind.POSTER) }
    var every by rememberSaveable { mutableStateOf(false) }
    var again by remember { mutableIntStateOf(0) }
    val offers = key(kind, every, again) { rememberLoad { desk.offers(kind, every) } }
    val changed = stringResource(R.string.pictures_changed)
    val gone = stringResource(R.string.pictures_deleted)
    val wrong = stringResource(R.string.pictures_wrong_file)
    // Every page may show the old one.
    fun done() { ScreenCache.clear(); own.reload() }
    val pick = rememberPicker("image/*", most = MOST, onTooLarge = { doing.note = wrong }) { file ->
        if (!file.type.startsWith("image/")) doing.note = wrong else doing.run(changed, ::done) { desk.put(kind, file) }
    }
    val tv = television()
    val wide = if (kind.ratio < 0.9f) (if (tv) 138.dp else 104.dp) else if (kind.ratio < 3f) (if (tv) 210.dp else 158.dp) else 280.dp
    val landing = rememberLanding(true)
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.pictures_title), onBack)
        LazyVerticalGrid(
            GridCells.Adaptive(wide), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp + LocalFoot.current),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text(words.name(name), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PictureKind.entries.forEach { Chip(stringResource(it.text), it == kind, if (it == kind) Modifier.focusRequester(landing) else Modifier, role = Role.RadioButton) { kind = it } }
                    }
                    Text(stringResource(kind.use), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp), color = Aurel.muted)
                    DoingNote(doing)
                    val mine = (own.state as? Load.Ok)?.value?.filter { it.kind == kind }.orEmpty()
                    if (own.state is Load.Ok && mine.isEmpty()) Text(stringResource(R.string.pictures_none), Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.text)
                    if (own.state is Load.Fail) ErrorBox(own.state.message, own.reload)
                    mine.forEach { one ->
                        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            // Large enough to judge, however long or tall it is.
                            Shown(one.url, kind, Modifier.then(if (kind.ratio < 0.9f) Modifier.width(120.dp) else Modifier.weight(1f, fill = false).widthIn(max = 320.dp)))
                            Column(if (kind.ratio < 0.9f) Modifier.weight(1f) else Modifier) {
                                if ((one.width ?: 0) > 0) Text("\u2066${one.width}×${one.height}\u2069", style = MaterialTheme.typography.bodySmall, color = Aurel.muted)
                                if (desk.remove != null) TextAction(stringResource(R.string.delete), { window.open { RemoveWindow(window::close) { window.close(); doing.run(gone, ::done) { desk.remove.invoke(one) } } } }, icon = LibraryIcons.Trash, height = 44.dp, padding = 10.dp)
                            }
                        }
                    }
                    if (pick != null) SetGroup { SetRow(stringResource(R.string.pictures_from_device), stringResource(if (kind == PictureKind.BACKDROP) R.string.pictures_added_hint else R.string.pictures_replace_hint), icon = PlayerIcons.AddFile) { if (!doing.busy) pick() } }
                    SetGroup(stringResource(R.string.pictures_offers)) { SetSwitch(stringResource(R.string.pictures_every), stringResource(R.string.pictures_every_hint), every) { every = it } }
                }
            }
            when (val state = offers.state) {
                Load.Loading -> items(6, key = { "wait$it" }) { Skeleton(Modifier.fillMaxWidth().aspectRatio(kind.ratio)) }
                is Load.Fail -> item(key = "lost", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text(stringResource(R.string.pictures_failed), style = MaterialTheme.typography.bodyMedium, color = Aurel.danger)
                        TextAction(stringResource(R.string.retry), { again++ })
                    }
                }
                is Load.Ok -> {
                    if (state.value.isEmpty()) item(key = "nothing", span = { GridItemSpan(maxLineSpan) }) { Text(stringResource(R.string.pictures_nothing), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted) }
                    items(state.value, key = { it.url }, contentType = { "offer" }) { one ->
                        val touches = remember { MutableInteractionSource() }
                        val facts = listOfNotNull(if ((one.width ?: 0) > 0) "${one.width}×${one.height}" else null, one.language?.let { Languages.displayName(it) ?: it })
                        Column(Modifier.pressable({ if (!doing.busy) window.open { OfferWindow(one, kind, window::close) { window.close(); doing.run(changed, ::done) { desk.take(kind, one) } } } }, touches = touches)) {
                            Shown(one.preview, kind, Modifier.framed(touches))
                            Text(facts.joinToString(DOT, transform = words::name).ifEmpty { one.source.orEmpty() }, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    window.Show()
}

/** A picture in the shape its kind has. A logo is mostly white and stands on the card's own ground. */
@Composable
private fun Shown(url: String, kind: PictureKind, modifier: Modifier) {
    val fits = kind == PictureKind.LOGO || kind == PictureKind.ART || kind == PictureKind.DISC
    Box(modifier.fillMaxWidth().aspectRatio(kind.ratio).clip(artworkShape).background(if (fits) Aurel.card2 else Aurel.card)) {
        AsyncImage(url, stringResource(kind.text), Modifier.fillMaxSize().padding(if (fits) 8.dp else 0.dp), contentScale = if (fits) ContentScale.Fit else ContentScale.Crop)
    }
}

@Composable
private fun OfferWindow(one: OtherPicture, kind: PictureKind, onDismiss: () -> Unit, onTake: () -> Unit) = PlateDialog(onDismiss) {
    Plate(
        stringResource(kind.text), one.source,
        foot = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextAction(stringResource(R.string.cancel), onDismiss, Modifier.weight(1f))
                TextAction(stringResource(R.string.pictures_use), onTake, Modifier.weight(1f), initial = true, solid = true)
            }
        },
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Shown(one.preview, kind, if (kind.ratio < 0.9f) Modifier.width(180.dp) else Modifier) }
    }
}

@Composable
private fun RemoveWindow(onDismiss: () -> Unit, onDelete: () -> Unit) = PlateDialog(onDismiss) {
    Confirm(stringResource(R.string.pictures_delete), stringResource(R.string.pictures_delete_text), null, stringResource(R.string.delete), ready = true, onCancel = onDismiss, onConfirm = onDelete)
}

private val PictureKind.text: Int
    get() = when (this) {
        PictureKind.POSTER -> R.string.picture_poster
        PictureKind.BACKDROP -> R.string.picture_backdrop
        PictureKind.LOGO -> R.string.picture_logo
        PictureKind.THUMB -> R.string.picture_thumb
        PictureKind.BANNER -> R.string.picture_banner
        PictureKind.ART -> R.string.picture_art
        PictureKind.DISC -> R.string.picture_disc
    }

/** Where a kind of picture is seen, which its name alone does not say. */
private val PictureKind.use: Int
    get() = when (this) {
        PictureKind.POSTER -> R.string.picture_poster_use
        PictureKind.BACKDROP -> R.string.picture_backdrop_use
        PictureKind.LOGO -> R.string.picture_logo_use
        PictureKind.THUMB -> R.string.picture_thumb_use
        else -> R.string.picture_other_use
    }
