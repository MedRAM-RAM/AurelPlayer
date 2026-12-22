package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.albumsOf
import com.medram.aurelplayer.core.favoritesOf
import com.medram.aurelplayer.core.mix
import com.medram.aurelplayer.core.songsOf
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.rememberLanding
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.TitleMenu
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.launch

private const val HOUR = 3_600_000L

/** An album: its cover, who made it, and its songs in their order. */
@Composable
fun AlbumScreen(id: String, name: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val album = remember(id) { UUID.fromString(id) }
    val item = rememberLoad(album, cacheKey = "item:$album") { client.item(album) }
    val songs = rememberLoad(album, cacheKey = "songs:$album", freshMs = HOUR) { client.songsOf(Item(album, name, ItemKind.ALBUM)) }
    AlbumContent((item.state as? Load.Ok)?.value ?: Item(album, name, ItemKind.ALBUM), songs, heardSong(), actions, item.reload, onBack) { client.setFavorite(album, it) }
}

@Composable
internal fun AlbumContent(album: Item, songs: Loaded<List<Item>>, heard: UUID?, actions: Actions, onChanged: () -> Unit, onBack: () -> Unit, onFavorite: suspend (Boolean) -> Unit) {
    val all = (songs.state as? Load.Ok)?.value.orEmpty()
    val words = timeWords()
    val length = all.sumOf { it.runtimeMs ?: 0 }
    val facts = listOfNotNull(
        album.year?.toString(), if (all.isEmpty()) null else pluralStringResource(R.plurals.music_songs_count, all.size, all.size), if (length > 0) words.duration(length) else null,
    ).joinToString(DOT)
    var held by remember { mutableStateOf<Item?>(null) }
    MusicPage(
        album, album.track?.artist, album.track?.artistId?.let { by -> { actions.go(Route.Artist(by.toString(), album.track?.artist.orEmpty())) } }, facts, ready = all.isNotEmpty(),
        onPlay = { actions.playAll(all, all.first()) }, onShuffle = { actions.playMixed(all) }, actions, onChanged, onBack, onFavorite,
    ) {
        when (val state = songs.state) {
            Load.Loading -> items(8, contentType = { "placeholder" }) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(44.dp)) }
            is Load.Fail -> item(key = "error") { ErrorBox(state.message, songs.reload) }
            is Load.Ok -> {
                val discs = all.map { it.parentIndex ?: 1 }.distinct().size > 1
                itemsIndexed(all, key = { _, it -> it.id }, contentType = { _, _ -> "song" }) { i, song ->
                    if (discs && (i == 0 || all[i - 1].parentIndex != song.parentIndex)) SectionTitle(stringResource(R.string.music_disc, song.parentIndex ?: 1))
                    SongRow(
                        song, song.track?.artist?.takeIf { it != album.track?.artist }, song.id == heard, { actions.playAll(all, song) }, { held = song }, number = song.index ?: (i + 1),
                    )
                }
            }
        }
    }
    held?.let { TitleMenu(it, actions, onChanged = songs.reload) { held = null } }
}

/** An artist: what this user plays most of them, their albums, and who sounds alike. */
@Composable
fun ArtistScreen(id: String, name: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val artist = remember(id) { UUID.fromString(id) }
    val item = rememberLoad(artist, cacheKey = "item:$artist") { client.item(artist) }
    val albums = rememberLoad(artist, cacheKey = "albums:$artist", freshMs = HOUR) { client.albumsOf(artist) }
    val most = rememberLoad(artist, cacheKey = "most:$artist") { client.favoritesOf(artist) }
    val alike = rememberLoad(artist, cacheKey = "similar:$artist", freshMs = HOUR) { client.similar(artist) }
    val who = (item.state as? Load.Ok)?.value ?: Item(artist, name, ItemKind.ARTIST)
    ArtistContent(who, albums, most, alike, heardSong(), actions, item.reload, onBack, songs = { client.songsOf(who) }, mix = { client.mix(artist) }) { client.setFavorite(artist, it) }
}

@Composable
internal fun ArtistContent(
    artist: Item, albums: Loaded<List<Item>>, most: Loaded<List<Item>>, alike: Loaded<List<Item>>, heard: UUID?, actions: Actions, onChanged: () -> Unit, onBack: () -> Unit,
    songs: suspend () -> List<Item>, mix: suspend () -> List<Item>, onFavorite: suspend (Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<Item?>(null) }
    fun fetch(from: suspend () -> List<Item>, then: (List<Item>) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            attempt { from().takeIf { it.isNotEmpty() }?.let(then) }
            busy = false
        }
    }
    val made = (albums.state as? Load.Ok)?.value.orEmpty()
    val played = (most.state as? Load.Ok)?.value.orEmpty()
    val others = (alike.state as? Load.Ok)?.value.orEmpty().filter { it.kind == ItemKind.ARTIST }
    MusicPage(
        // Few servers have pictures of artists; the newest cover says more than a sign.
        artist.copy(posterUrl = artist.posterUrl ?: made.firstNotNullOfOrNull { it.posterUrl }), null, null, if (made.isEmpty()) artist.genres.take(2).joinToString(DOT) else pluralStringResource(R.plurals.music_albums_count, made.size, made.size), ready = !busy,
        onPlay = { fetch(songs) { actions.playAll(it, it.first()) } }, onShuffle = { fetch(songs, actions.playMixed) }, actions, onChanged, onBack, onFavorite,
        onMix = { fetch(mix) { actions.playAll(it, it.first()) } },
    ) {
        if (played.isNotEmpty()) {
            item(key = "most") { SectionTitle(stringResource(R.string.music_most)) }
            items(played, key = { it.id }, contentType = { "song" }) { SongRow(it, it.track?.album, it.id == heard, { actions.playAll(played, it) }, { held = it }) }
        }
        when (val state = albums.state) {
            Load.Loading -> item(key = "loading") { Skeleton(Modifier.padding(16.dp).size(150.dp)) }
            is Load.Fail -> item(key = "error") { ErrorBox(state.message, albums.reload) }
            is Load.Ok -> if (made.isNotEmpty()) covers("albums", R.string.music_albums, made, actions)
        }
        if (others.isNotEmpty()) covers("alike", R.string.music_alike, others, actions)
        artist.overview?.takeIf { it.isNotBlank() }?.let { about ->
            item(key = "about") {
                Text(about, Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted, maxLines = 8, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    held?.let { TitleMenu(it, actions, onChanged = most.reload) { held = null } }
}

private fun LazyListScope.covers(key: String, title: Int, all: List<Item>, actions: Actions) {
    item(key = "$key:title") { SectionTitle(stringResource(title)) }
    item(key = key) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(all, key = { it.id }) { Poster(it, { actions.open(it) }, width = if (television()) 170.dp else 144.dp) }
        }
    }
}

/**
 * The frame of an album's or an artist's page. On an upright screen the cover reaches from edge to edge and the [rows]
 * follow it, on a wide one it stands beside them.
 */
@Composable
private fun MusicPage(
    item: Item, by: String?, onBy: (() -> Unit)?, facts: String, ready: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit, actions: Actions, onChanged: () -> Unit, onBack: () -> Unit,
    onFavorite: suspend (Boolean) -> Unit, onMix: (() -> Unit)? = null, rows: LazyListScope.() -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val landing = rememberLanding(ready)
    val favorite = rememberTitleToggle(item.id, item.favorite) { onFavorite(it); onChanged() }
    val icon = if (item.kind == ItemKind.ARTIST) LibraryIcons.Person else LibraryIcons.Note
    val names: @Composable () -> Unit = {
        Text(item.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (!by.isNullOrBlank()) Text(
            by, Modifier.offset(x = (-8).dp).clip(RoundedCornerShape(8.dp)).then(if (onBy != null) Modifier.tvFocus().clickable(role = Role.Button, onClick = onBy) else Modifier).heightIn(min = 40.dp).padding(horizontal = 8.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (facts.isNotEmpty()) Text(facts, Modifier.padding(top = if (by.isNullOrBlank()) 6.dp else 0.dp), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val buttons: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextAction(stringResource(R.string.play), onPlay, Modifier.focusRequester(landing), icon = PlayerIcons.Play, solid = true, ready = ready, height = 48.dp)
            Spacer(Modifier.width(4.dp))
            RowButton(LibraryIcons.Shuffle, stringResource(R.string.shuffle)) { if (ready) onShuffle() }
            if (onMix != null) RowButton(LibraryIcons.Compass, stringResource(R.string.music_mix)) { if (ready) onMix() }
            RowButton(if (favorite.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, stringResource(if (favorite.checked) R.string.favorite_in else R.string.favorite_add)) { favorite.change(!favorite.checked) }
            RowButton(LibraryIcons.More, stringResource(R.string.more)) { menu = true }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Aurel.bg)) {
        if (maxWidth > maxHeight && maxWidth >= 560.dp) {
            val side = minOf(maxHeight * 0.5f, 300.dp)
            // Televisions may cut off the edge of the picture, and nothing stands above the page there.
            val top = if (television()) 28.dp else 8.dp
            Column(Modifier.fillMaxSize()) {
                PageBack(onBack)
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = top, bottom = 16.dp)) {
                        Box(Modifier.size(side).clip(RoundedCornerShape(12.dp)).background(Aurel.card), contentAlignment = Alignment.Center) { Cover(item, icon) }
                        Spacer(Modifier.height(18.dp))
                        names()
                        Spacer(Modifier.height(14.dp))
                        buttons()
                    }
                    LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(top = top, bottom = 28.dp), content = rows)
                }
            }
        } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
            item(key = "cover") {
                Box(Modifier.fillMaxWidth().aspectRatio(if (item.posterUrl == null) 1.5f else 1f).background(Aurel.card), contentAlignment = Alignment.Center) {
                    Cover(item, icon)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color(0x66000000), 0.22f to Color.Transparent, 0.45f to Color.Transparent, 1f to Aurel.bg)))
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 16.dp)) { names() }
                }
            }
            item(key = "buttons") { Box(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 10.dp)) { buttons() } }
            rows()
        }
        if (maxWidth <= maxHeight || maxWidth < 560.dp) PageBack(onBack)
    }
    if (menu) TitleMenu(item, actions, onChanged = onChanged) { menu = false }
}

@Composable
private fun Cover(item: Item, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    if (item.posterUrl == null) Icon(icon, null, tint = Aurel.dim, modifier = Modifier.size(56.dp))
    else AsyncImage(item.posterUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

/** The way back over a cover. A remote has its own key for it. */
@Composable
private fun PageBack(onBack: () -> Unit) {
    if (television()) return
    Box(
        Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(start = 6.dp, top = 6.dp).size(48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onBack),
        contentAlignment = Alignment.Center,
    ) { Icon(PlayerIcons.Back, stringResource(R.string.back), tint = Color.White, modifier = Modifier.size(25.dp)) }
}
