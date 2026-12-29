package com.medram.aurelplayer.ui.looks

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.medram.aurelplayer.R
import com.medram.aurelplayer.TrailerActivity
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.Refresh
import com.medram.aurelplayer.core.Rights
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.Trailer
import com.medram.aurelplayer.core.Version
import com.medram.aurelplayer.core.addToCollection
import com.medram.aurelplayer.core.addToPlaylist
import com.medram.aurelplayer.core.collections
import com.medram.aurelplayer.core.createCollection
import com.medram.aurelplayer.core.createPlaylist
import com.medram.aurelplayer.core.delete
import com.medram.aurelplayer.core.forget
import com.medram.aurelplayer.castReason
import com.medram.aurelplayer.core.isKnownElsewhere
import com.medram.aurelplayer.core.join
import com.medram.aurelplayer.core.playlists
import com.medram.aurelplayer.core.refresh
import com.medram.aurelplayer.core.rights
import com.medram.aurelplayer.core.split
import com.medram.aurelplayer.core.titlesOf
import com.medram.aurelplayer.core.trailers
import com.medram.aurelplayer.core.twins
import com.medram.aurelplayer.core.unfold
import com.medram.aurelplayer.core.youtubeId
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.screens.DevicePlate
import com.medram.aurelplayer.ui.screens.KeepPlate
import com.medram.aurelplayer.ui.screens.LibraryIcons
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.screens.SetRow
import com.medram.aurelplayer.ui.screens.TitlePage
import com.medram.aurelplayer.ui.screens.keepLabel
import com.medram.aurelplayer.ui.screens.mayKeep
import com.medram.aurelplayer.ui.screens.rememberHold
import com.medram.aurelplayer.ui.screens.rememberHost
import com.medram.aurelplayer.ui.screens.rememberKept
import com.medram.aurelplayer.ui.screens.rememberLoad
import com.medram.aurelplayer.ui.screens.rememberTitleToggle
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.LocalAppParts
import kotlinx.coroutines.launch

/** The menu's own pages; Back leads from each to the first. */
private enum class Sheet { MAIN, SEASONS, KEEP, DEVICES, TRACKS, TRAILERS, PLAYLIST, COLLECTION, BROWSE, FILE, CHAPTERS, LINKS, EDIT, DELETE }

/** One more thing to do with a title because of where it is listed, such as moving it within a playlist. */
internal class Extra(val name: String, val icon: ImageVector, val run: suspend () -> Unit)

private const val HOUR = 3_600_000L

/** What can be done with a title without opening it: shown by holding OK or a finger on it. */
@Composable
internal fun TitleMenu(item: Item, actions: Actions, onChanged: () -> Unit, extras: List<Extra> = emptyList(), onDismiss: () -> Unit) {
    val client = LocalContext.current.app.client
    // A row knows little of its titles; the files, trailers and rights come with the whole one.
    val load = rememberLoad(item.id, cacheKey = "item:${item.id}") { client.item(item.id) }
    Menu((load.state as? Load.Ok)?.value ?: item, null, actions, onChanged, onGone = onChanged, extras, onDismiss)
}

/** Everything else to do with the title whose page is open. */
@Composable
internal fun TitleMenu(page: TitlePage, actions: Actions, onGone: () -> Unit) =
    Menu(page.item, page, actions, page.reload, onGone, emptyList(), { page.menu.value = false })

@Composable
internal fun TrailerChoices(page: TitlePage, actions: Actions, close: () -> Unit) =
    Menu(page.item, page, actions, page.reload, close, emptyList(), close, trailersOnly = true)

@Composable
private fun Menu(item: Item, page: TitlePage?, actions: Actions, onChanged: () -> Unit, onGone: () -> Unit, extras: List<Extra>, onDismiss: () -> Unit, trailersOnly: Boolean = false) {
    val client = LocalContext.current.app.client
    val elsewhere = LocalContext.current.app.elsewhere
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf(if (trailersOnly) Sheet.TRAILERS else Sheet.MAIN) }
    var left by remember { mutableStateOf<Sheet?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val refused = stringResource(R.string.menu_failed)
    val nothing = stringResource(R.string.menu_nothing)
    val noApp = stringResource(R.string.menu_no_app)
    val asked = stringResource(R.string.menu_refreshing)
    val added = stringResource(R.string.menu_added)
    fun back() {
        left = sheet
        sheet = Sheet.MAIN
    }
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        note = null
        scope.launch {
            if (!attempt(block)) note = refused
            busy = false
        }
    }
    val context = LocalContext.current
    fun trailer(it: Trailer) {
        note = if (TrailerActivity.open(context, it.url, item.seriesName ?: item.name)) null else noApp
    }

    val choices: @Composable () -> Unit = {
        val rights = (rememberLoad(cacheKey = "rights", freshMs = HOUR) { client.rights() }.state as? Load.Ok)?.value ?: Rights()
        Main(
            item, page, rights, extras, actions, left, client, onChanged, onDismiss, run = ::run, open = { note = null; sheet = it },
            onTrailer = { trailer(it) },
            onShuffle = {
                run {
                    val titles = client.titlesOf(item).shuffled()
                    if (titles.isEmpty()) note = nothing else { onDismiss(); actions.playAll(titles, titles.first()) }
                }
            },
        )
    }
    val useSheet = if (LocalLook.current == Look.CLASSIC) livingPhone() else !wideLook() && !television()
    if (sheet == Sheet.MAIN && useSheet) {
        TitleSheet(item, note, onDismiss, choices)
        return
    }

    PlateDialog(onDismiss, onBack = { if (trailersOnly || sheet == Sheet.MAIN) onDismiss() else back() }) {
        when (sheet) {
            Sheet.MAIN -> Plate(item.seriesName ?: item.name, listOfNotNull(facts(item, timeWords()).ifEmpty { null }, note).joinToString("\n")) {
                choices()
            }
            Sheet.SEASONS -> if (page != null) Plate(stringResource(R.string.wish_seasons)) {
                page.seasonList.forEach { season ->
                    val selected = page.browsingSeason?.id == season.id
                    ChoiceRow(season.name, selected, initial = selected) {
                        page.pickSeason(season.id)
                        onDismiss()
                    }
                }
            }
            Sheet.KEEP -> KeepPlate(item, page?.season, rememberKept(item), onDone = onDismiss)
            Sheet.DEVICES -> DevicePlate(note, busy) { device, compatible ->
                run {
                    val titles = client.unfold(item)
                    val first = titles.firstOrNull()
                    if (first == null) note = nothing else {
                        try {
                            elsewhere.play(device, first, Order.Play(titles.map { it.id }, positionMs = if (first.played) 0 else first.positionMs), compatible)
                            onDismiss()
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            note = context.getString(e.castReason())
                        }
                    }
                }
            }
            Sheet.TRACKS -> Tracks(item) { onDismiss(); actions.playPicked(item, it) }
            Sheet.TRAILERS -> Plate(stringResource(R.string.menu_trailer), note) {
                val load = if (item.localTrailers > 0) rememberLoad(item.id) { client.trailers(item.id) } else null
                val own = (load?.state as? Load.Ok)?.value.orEmpty()
                when (val state = load?.state) {
                    Load.Loading -> Skeleton(Modifier.padding(14.dp).fillMaxWidth(0.6f).height(24.dp))
                    is Load.Fail -> ErrorBox(state.message, load.reload)
                    is Load.Ok -> if (own.isEmpty() && item.trailers.isEmpty()) {
                        Entry(nothing, initial = true, onClick = onDismiss)
                    }
                    null -> Unit
                }
                own.forEachIndexed { i, it -> Entry(it.name, PlayerIcons.Play, initial = i == 0) { onDismiss(); actions.play(it, true) } }
                item.trailers.forEachIndexed { i, it -> Entry(it.name.ifBlank { stringResource(R.string.menu_trailer) }, if (youtubeId(it.url) != null) PlayerIcons.Play else PlayerIcons.External, initial = i == 0 && own.isEmpty()) { trailer(it) } }
            }
            Sheet.PLAYLIST -> Lists(
                R.string.menu_playlist, R.string.menu_new_playlist, note, busy, load = { client.playlists() },
                onNew = { name -> run { client.createPlaylist(name, listOf(item.id)); back(); note = added.format(name) } },
            ) { to -> run { client.addToPlaylist(to.id, listOf(item.id)); back(); note = added.format(to.name) } }
            Sheet.COLLECTION -> Lists(
                R.string.menu_collection, R.string.menu_new_collection, note, busy, load = { client.collections() },
                onNew = { name -> run { client.createCollection(name, listOf(item.id)); back(); note = added.format(name) } },
            ) { to -> run { client.addToCollection(to.id, listOf(item.id)); back(); note = added.format(to.name) } }
            Sheet.BROWSE -> Plate(stringResource(R.string.menu_browse)) {
                item.genres.forEachIndexed { i, it -> Entry(it, LibraryIcons.Tag, initial = i == 0) { onDismiss(); actions.go(Route.Listing(it, studio = false)) } }
                item.studios.take(6).forEachIndexed { i, it -> Entry(it, LibraryIcons.Film, initial = i == 0 && item.genres.isEmpty()) { onDismiss(); actions.go(Route.Listing(it, studio = true)) } }
            }
            Sheet.FILE -> FileSheet(item)
            Sheet.CHAPTERS -> Plate(stringResource(R.string.menu_chapters)) {
                // The remote starts at the one the title was left in.
                val at = item.chapters.indexOfLast { it.startMs <= item.positionMs }.coerceAtLeast(0)
                val words = timeWords()
                item.chapters.forEachIndexed { i, it ->
                    LongEntry(it.name.ifBlank { stringResource(R.string.menu_chapter, (i + 1).toString()) }.let(words::name), PlaybackRules.formatTime(it.startMs), initial = i == at) { onDismiss(); actions.playFrom(item, it.startMs, Picks()) }
                }
            }
            Sheet.LINKS -> Plate(stringResource(R.string.menu_links), note) {
                item.links.forEach { Entry(it.name, PlayerIcons.External) { note = if (runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, it.url.toUri())) }.isSuccess) null else noApp } }
            }
            Sheet.EDIT -> Edits(item, page?.season, note, !busy, client, go = { onDismiss(); actions.go(it) }, onRefresh = { what -> run { client.refresh(item.id, what); note = asked } }) { act ->
                run {
                    act()
                    ScreenCache.clear()
                    onDismiss()
                    onChanged()
                }
            }
            Sheet.DELETE -> Confirm(
                stringResource(R.string.menu_delete), stringResource(R.string.menu_delete_text, item.name), note, stringResource(R.string.delete), !busy, onCancel = ::back,
            ) {
                run {
                    client.delete(item.id)
                    // Any page may still list it.
                    ScreenCache.clear()
                    onDismiss()
                    onGone()
                }
            }
        }
    }
}

@Composable
private fun Main(
    item: Item, page: TitlePage?, rights: Rights, extras: List<Extra>, actions: Actions, left: Sheet?, client: JellyfinClient, onChanged: () -> Unit, onDismiss: () -> Unit,
    run: (suspend () -> Unit) -> Unit, open: (Sheet) -> Unit, onTrailer: (Trailer) -> Unit, onShuffle: () -> Unit,
) {
    val tv = television()
    val kind = item.kind
    val title = kind == ItemKind.MOVIE || kind == ItemKind.SERIES || kind == ItemKind.EPISODE || kind == ItemKind.VIDEO || kind == ItemKind.SEASON || kind == ItemKind.COLLECTION
    val version = item.versions.firstOrNull()
    val choosable = item.isPlayable && (item.versions.size > 1 || version != null && (version.audio.size > 1 || version.subtitles.isNotEmpty()))
    val trailers = item.localTrailers + item.trailers.size
    fun then(act: () -> Unit): () -> Unit = { onDismiss(); act() }
    val opened = page == null
    // The remote lands on the choice it came back from, or on the first one.
    var first = tv && left == null
    @Composable
    fun Do(text: Int, icon: ImageVector, to: Sheet? = null, onClick: () -> Unit) {
        Entry(stringResource(text), icon, initial = first || tv && to != null && to == left, onClick = onClick)
        first = false
    }
    if (opened && item.isPlayable) {
        val resume = item.positionMs > 0 && !item.played
        TextAction(
            if (resume) stringResource(R.string.resume_at, PlaybackRules.formatTime(item.positionMs)) else stringResource(R.string.play),
            then { actions.play(item, false) }, Modifier.fillMaxWidth(), icon = PlayerIcons.Play, initial = first, solid = true,
        )
        first = false
        if (resume) Do(R.string.from_start, PlayerIcons.Reset, onClick = then { actions.play(item, true) })
    }
    if (opened) {
        if (kind != ItemKind.PERSON) Do(R.string.details, PlayerIcons.Details, onClick = then { actions.open(item) })
        val favorite = rememberTitleToggle(item.id, item.favorite) { client.setFavorite(item.id, it); onChanged() }
        Do(if (favorite.checked) R.string.favorite_in else R.string.favorite_add, if (favorite.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart) { favorite.change(!favorite.checked) }
        if (title) {
            val watched = rememberTitleToggle(item.id, item.played) { client.setPlayed(item.id, it); onChanged() }
            Do(if (watched.checked) R.string.watched else R.string.watched_mark, if (watched.checked) PlayerIcons.Check else PlayerIcons.Eye) { watched.change(!watched.checked) }
        }
        if (title) MenuDivider()
    }
    // Wide Index and TV Wall have shelves instead of the inline season tabs.
    val beside = page != null && (LocalAppParts.current.details != null || touchTitle() || LocalLook.current == Look.CLASSIC)
    if (!beside && page != null && page.seasonList.size > 1) {
        Do(R.string.wish_seasons, LibraryIcons.Layers, Sheet.SEASONS) { open(Sheet.SEASONS) }
    }
    if (kind == ItemKind.SERIES || kind == ItemKind.COLLECTION || kind == ItemKind.PLAYLIST) Do(R.string.shuffle, LibraryIcons.Shuffle, onClick = onShuffle)
    if (item.isPlayable || kind == ItemKind.SERIES || kind == ItemKind.SEASON || kind == ItemKind.COLLECTION || kind == ItemKind.PLAYLIST) {
        Do(R.string.menu_elsewhere, PlayerIcons.Cast, Sheet.DEVICES) { open(Sheet.DEVICES) }
    }
    val group by LocalContext.current.app.together.party.collectAsState()
    if (rights.openGroups && item.isPlayable && group == null) {
        val app = LocalContext.current.app
        val name = stringResource(R.string.together_name, client.session?.userName.orEmpty())
        Do(R.string.together, PlayerIcons.People, onClick = { run { app.gathering.open(name, item, if (item.played) 0 else item.positionMs, emptyList()); onDismiss() } })
    }
    val kept = rememberKept(item)
    if (!beside && mayKeep(item, kept)) {
        val here = kept.isNotEmpty() && kept.all { it.step == Step.READY }
        val name = listOfNotNull(stringResource(R.string.download), keepLabel(item, kept, rememberHold())).joinToString(DOT)
        Entry(name, if (here) LibraryIcons.Kept else PlayerIcons.Download, initial = first || tv && left == Sheet.KEEP) { open(Sheet.KEEP) }
        first = false
    }
    if (choosable) Do(R.string.menu_tracks, PlayerIcons.Audio, Sheet.TRACKS) { open(Sheet.TRACKS) }
    if (rights.subtitles && item.isPlayable) Do(R.string.menu_find_subtitles, PlayerIcons.Captions, onClick = then { actions.go(Route.Subtitles(item.id.toString(), item.name)) })
    if (item.isPlayable && item.chapters.size > 1) Do(R.string.menu_chapters, LibraryIcons.List, Sheet.CHAPTERS) { open(Sheet.CHAPTERS) }
    if (trailers > 0 && (page == null || LocalAppParts.current.details?.layout != TitleLayout.PANORAMA)) Do(R.string.menu_trailer, LibraryIcons.Film, Sheet.TRAILERS) {
        val only = item.trailers.singleOrNull().takeIf { trailers == 1 }
        if (only != null) onTrailer(only) else open(Sheet.TRAILERS)
    }
    val asks = (rememberHost() as? Host.Aurel)?.asks == true
    if (asks && kind == ItemKind.SERIES) item.imdb?.let { imdb -> Do(R.string.menu_more_seasons, LibraryIcons.Inbox, onClick = then { actions.go(Route.Wish(imdb, series = true, item.name, stay = true)) }) }
    if ((rememberHost() as? Host.Aurel)?.picks == true && (kind == ItemKind.MOVIE || kind == ItemKind.SERIES)) item.imdb?.let { imdb ->
        Do(R.string.releases, PlayerIcons.Search, onClick = then { actions.go(Route.Releases(imdb, kind == ItemKind.SERIES, item.name, page?.season?.index)) })
    }
    if (kind == ItemKind.EPISODE) item.seriesId?.let { series -> Do(R.string.menu_series, LibraryIcons.TV, onClick = then { actions.go(Route.Detail(series.toString(), item.seasonId?.toString())) }) }
    page?.season?.let { season ->
        Entry(stringResource(if (season.played) R.string.season_unwatched else R.string.season_watched, season.name), if (season.played) PlayerIcons.Eye else PlayerIcons.Check) {
            run { client.setPlayed(season.id, !season.played); onChanged() }
        }
    }
    if (item.positionMs > 0 && !item.played) Do(R.string.menu_forget, PlayerIcons.Close, onClick = { run { client.forget(item.id); onChanged(); onDismiss() } })
    extras.forEach { extra -> Entry(extra.name, extra.icon) { run { extra.run(); onDismiss() } } }
    if (title) Do(R.string.menu_playlist, LibraryIcons.ListAdd, Sheet.PLAYLIST) { open(Sheet.PLAYLIST) }
    if (rights.collections && (kind == ItemKind.MOVIE || kind == ItemKind.SERIES)) Do(R.string.menu_collection, LibraryIcons.Layers, Sheet.COLLECTION) { open(Sheet.COLLECTION) }
    if (item.genres.isNotEmpty() || item.studios.isNotEmpty()) Do(R.string.menu_browse, LibraryIcons.Tag, Sheet.BROWSE) { open(Sheet.BROWSE) }
    if (version != null) Do(R.string.menu_file, LibraryIcons.File, Sheet.FILE) { open(Sheet.FILE) }
    // A television has no browser to speak of.
    if (!tv && item.links.isNotEmpty()) Do(R.string.menu_links, LibraryIcons.Globe, Sheet.LINKS) { open(Sheet.LINKS) }
    if (rights.admin || rights.delete && item.canDelete) MenuDivider()
    if (rights.admin) Do(R.string.menu_edit, LibraryIcons.Pencil, Sheet.EDIT) { open(Sheet.EDIT) }
    if (rights.delete && item.canDelete) {
        SetRow(stringResource(R.string.menu_delete), icon = LibraryIcons.Trash, danger = true,
            initial = first || tv && left == Sheet.DELETE) { open(Sheet.DELETE) }
    }
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), color = Aurel.line2)
}

/** What an administrator can change about a title. [act] does something to its files, after which every page has to look again. */
@Composable
private fun Edits(item: Item, season: Item?, note: String?, ready: Boolean, client: JellyfinClient, go: (Route) -> Unit, onRefresh: (Refresh) -> Unit, act: (suspend () -> Unit) -> Unit) {
    val id = item.id.toString()
    val twins = if (item.kind == ItemKind.MOVIE) (rememberLoad(item.id) { client.twins(item) }.state as? Load.Ok)?.value.orEmpty() else emptyList()
    val words = timeWords()
    Plate(stringResource(R.string.menu_edit), note) {
        if (item.kind != ItemKind.PLAYLIST) Entry(stringResource(R.string.menu_edit_details), LibraryIcons.Pencil, initial = true) { go(Route.Edit(id, item.name)) }
        Entry(stringResource(R.string.menu_edit_pictures), LibraryIcons.Picture, initial = item.kind == ItemKind.PLAYLIST) { go(Route.Pictures(id, item.name)) }
        if (item.kind.isKnownElsewhere) LongEntry(stringResource(R.string.menu_identify), stringResource(R.string.menu_identify_hint), PlayerIcons.Search) { go(Route.Identify(id, item.name)) }
        if (season != null && season.id != item.id) {
            GroupName(words.name(season.name))
            Entry(stringResource(R.string.menu_edit_details), LibraryIcons.Pencil) { go(Route.Edit(season.id.toString(), season.name)) }
            Entry(stringResource(R.string.menu_edit_pictures), LibraryIcons.Picture) { go(Route.Pictures(season.id.toString(), season.name)) }
        }
        GroupName(stringResource(R.string.menu_refresh))
        LongEntry(stringResource(R.string.refresh_missing), stringResource(R.string.refresh_missing_hint), ready = ready) { onRefresh(Refresh.MISSING) }
        LongEntry(stringResource(R.string.refresh_details), stringResource(R.string.refresh_details_hint), ready = ready) { onRefresh(Refresh.DETAILS) }
        LongEntry(stringResource(R.string.refresh_all), stringResource(R.string.refresh_all_hint), ready = ready) { onRefresh(Refresh.ALL) }
        val several = item.kind == ItemKind.MOVIE && item.versions.size > 1
        if (several || twins.isNotEmpty()) GroupName(stringResource(R.string.menu_versions))
        if (twins.isNotEmpty()) LongEntry(stringResource(R.string.menu_join), stringResource(R.string.menu_join_hint), LibraryIcons.Layers, ready = ready) { act { client.join(listOf(item.id) + twins.map { it.id }) } }
        if (several) LongEntry(stringResource(R.string.menu_split), stringResource(R.string.menu_split_hint), LibraryIcons.File, ready = ready) { act { client.split(item.id) } }
    }
}

/** Which file, which sound and which subtitles to play. */
@Composable
private fun Tracks(item: Item, onPlay: (Picks) -> Unit) {
    val versions = item.versions
    var version by remember { mutableStateOf(versions.first()) }
    var audio by remember(version) { mutableStateOf<Int?>(null) }
    var subtitle by remember(version) { mutableStateOf<Int?>(null) }
    val tv = television()
    Plate(
        stringResource(R.string.menu_tracks),
        foot = { TextAction(stringResource(R.string.play), { onPlay(Picks(version.id.takeIf { versions.size > 1 }, audio, subtitle)) }, Modifier.fillMaxWidth(), icon = PlayerIcons.Play, solid = true) },
    ) {
        if (versions.size > 1) {
            GroupName(stringResource(R.string.file_version))
            versions.forEach { ChoiceRow(it.name, it == version, versionFacts(it), initial = tv && it == version) { version = it } }
        }
        if (version.audio.size > 1) {
            GroupName(stringResource(R.string.file_audio))
            ChoiceRow(stringResource(R.string.auto), audio == null, initial = tv && versions.size == 1) { audio = null }
            version.audio.forEach { ChoiceRow(it.title, audio == it.index) { audio = it.index } }
        }
        if (version.subtitles.isNotEmpty()) {
            GroupName(stringResource(R.string.file_subtitles))
            ChoiceRow(stringResource(R.string.auto), subtitle == null, initial = tv && versions.size == 1 && version.audio.size <= 1) { subtitle = null }
            ChoiceRow(stringResource(R.string.no_subtitles), subtitle == Picks.NO_SUBTITLE) { subtitle = Picks.NO_SUBTITLE }
            version.subtitles.forEach { ChoiceRow(it.title, subtitle == it.index) { subtitle = it.index } }
        }
    }
}

/** Playlists or collections to put a title into, or a new one. */
@Composable
private fun Lists(title: Int, new: Int, note: String?, busy: Boolean, load: suspend () -> List<Item>, onNew: (String) -> Unit, onPick: (Item) -> Unit) {
    var naming by remember { mutableStateOf(false) }
    val lists = rememberLoad { load() }
    Plate(stringResource(if (naming) new else title), note) {
        if (naming) {
            NameField(stringResource(R.string.name), stringResource(R.string.create), ready = !busy, onDone = onNew)
            return@Plate
        }
        Entry(stringResource(new), PlayerIcons.Plus, initial = true) { naming = true }
        when (val state = lists.state) {
            Load.Loading -> repeat(3) { Skeleton(Modifier.padding(horizontal = 14.dp, vertical = 13.dp).fillMaxWidth(0.6f).height(24.dp)) }
            is Load.Fail -> ErrorBox(state.message, lists.reload)
            is Load.Ok -> state.value.forEach { Entry(it.name, ready = !busy) { onPick(it) } }
        }
    }
}

/** What the server knows of the title's files. */
@Composable
private fun FileSheet(item: Item) {
    Plate(stringResource(R.string.menu_file)) {
        item.versions.forEach { version ->
            if (item.versions.size > 1) GroupName(version.name)
            FileLines(version)
        }
    }
}

@Composable
private fun FileLines(version: Version) {
    Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        fileLines(version).forEach { (name, value) ->
            Column {
                Text(stringResource(name), style = MaterialTheme.typography.labelMedium, color = Aurel.muted)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = Aurel.text)
            }
        }
    }
}
