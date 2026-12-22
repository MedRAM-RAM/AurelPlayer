package com.medram.aurelplayer.ui.screens

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.core.Standing
import com.medram.aurelplayer.core.Wish
import com.medram.aurelplayer.core.people
import com.medram.aurelplayer.core.suggestions
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.WideCard
import com.medram.aurelplayer.ui.components.framed
import com.medram.aurelplayer.ui.components.pressable
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.LongEntry
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.TitleMenu
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemKind

/** What a search found, by kind. */
internal data class Found(val titles: List<Item> = emptyList(), val lists: List<Item> = emptyList(), val episodes: List<Item> = emptyList(), val people: List<Item> = emptyList(), val music: List<Item> = emptyList(), val songs: List<Item> = emptyList()) {
    fun of(kind: Kind): List<Item> = when (kind) {
        Kind.TITLES -> titles
        Kind.LISTS -> lists
        Kind.MUSIC -> music
        Kind.SONGS -> songs
        Kind.EPISODES -> episodes
        Kind.PEOPLE -> people
    }

    val kinds: List<Kind> get() = Kind.entries.filter { of(it).isNotEmpty() }
}

internal enum class Kind(val label: Int) {
    TITLES(R.string.search_titles), LISTS(R.string.search_lists), MUSIC(R.string.search_music), SONGS(R.string.music_songs), EPISODES(R.string.search_episodes), PEOPLE(R.string.search_people)
}

private const val HOUR = 3_600_000L

/** Letters it takes before the server is asked. */
private const val ENOUGH = 2
private const val REMEMBERED = 10

@Composable
fun SearchScreen(actions: Actions, onBack: (() -> Unit)? = null) {
    val app = LocalContext.current.app
    val client = app.client
    val scope = rememberCoroutineScope()
    val ui by app.ui.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var asked by rememberSaveable { mutableStateOf("") }
    val typed by app.receiver.typed.collectAsState()
    LaunchedEffect(typed) { typed?.let { query = it; app.receiver.typed.value = null } }
    LaunchedEffect(query) { delay(400); asked = query.trim() }
    val load = rememberLoad<Found?>(asked, cacheKey = "search:$asked") {
        if (asked.length < ENOUGH) return@rememberLoad null
        coroutineScope {
            suspend fun find(limit: Int, vararg kinds: BaseItemKind) = client.items(null, search = asked, limit = limit, kinds = kinds.toList()).items
            val lists = async { runCatching { find(20, BaseItemKind.BOX_SET, BaseItemKind.PLAYLIST) }.getOrDefault(emptyList()) }
            // Only a server with music is asked for some.
            val music = async {
                runCatching {
                    val libraries = ScreenCache.get("libraries")?.value as? List<*> ?: client.libraries().also { ScreenCache.put("libraries", it) }
                    if (libraries.none { (it as? Library)?.type == "music" }) emptyList() else find(60, BaseItemKind.MUSIC_ARTIST, BaseItemKind.MUSIC_ALBUM, BaseItemKind.AUDIO)
                }.getOrDefault(emptyList()).partition { it.kind != ItemKind.SONG }
            }
            val episodes = async { runCatching { find(40, BaseItemKind.EPISODE) }.getOrDefault(emptyList()) }
            val people = async { runCatching { client.people(asked, 24) }.getOrDefault(emptyList()) }
            Found(find(60, BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.VIDEO), lists.await(), episodes.await(), people.await(), music.await().first, music.await().second)
        }
    }
    fun keep(words: String) {
        if (words.length >= ENOUGH) scope.launch { app.settings.updateUi { it.copy(searches = (listOf(words) + (it.searches - words)).take(REMEMBERED)) } }
    }
    val asks = (rememberHost() as? Host.Aurel)?.asks == true
    val outside = if (!asks || asked.length < ENOUGH) emptyList() else (rememberLoad(asked, cacheKey = "wishes:$asked", freshMs = HOUR / 4) {
        // Somebody else's catalogue is asked, through a phone: only once the letters have come to rest.
        delay(500)
        app.aurel.find(asked)
    }.state as? Load.Ok)?.value.orEmpty()
    val opening = remember(actions, asked) { Actions({ keep(asked); actions.open(it) }, { item, start -> keep(asked); actions.play(item, start) }, actions.library, actions.go) }
    val suggested = if (query.isEmpty()) (rememberLoad(cacheKey = "suggested", freshMs = HOUR) { client.suggestions() }.state as? Load.Ok)?.value.orEmpty() else emptyList()
    SearchContent(
        query, { query = it }, onSearch = { asked = query.trim(); keep(asked) }, ready = asked == query.trim() && asked.length >= ENOUGH, load, opening, onBack,
        recent = ui.searches, onForget = { words -> scope.launch { app.settings.updateUi { it.copy(searches = it.searches - words) } } }, suggested = suggested, asks = asks, outside = outside,
    )
}

@Composable
internal fun SearchContent(
    query: String, onQuery: (String) -> Unit, onSearch: () -> Unit, ready: Boolean, load: Loaded<Found?>, actions: Actions, onBack: (() -> Unit)?,
    recent: List<String>, onForget: (String) -> Unit, suggested: List<Item>, asks: Boolean = false, outside: List<Wish> = emptyList(),
) {
    Column(Modifier.fillMaxSize().then(if (onBack == null) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)) {
        if (onBack != null) PageHeading(stringResource(R.string.tab_search), onBack)
        SearchField(query, onQuery, onSearch)
        val found = (load.state as? Load.Ok)?.value
        when {
            query.trim().length < ENOUGH -> Before(recent, suggested, actions, asks, onQuery, onForget)
            load.state is Load.Fail -> ErrorBox(load.state.message, load.reload)
            // While the letters still change, what was found last stays instead of a flash of grey.
            found == null -> LazyVerticalGrid(posterCells(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(12, contentType = { "placeholder" }) { Skeleton(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
            }
            found.kinds.isEmpty() && outside.isEmpty() -> if (ready) EmptyBox(stringResource(R.string.search_none))
            // A title the library has under another name is worth showing only where it found none itself.
            else -> Results(found, if (found.titles.isEmpty()) outside else outside.filter { it.standing != Standing.HERE }, actions)
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, onSearch: () -> Unit) {
    val ctx = LocalContext.current
    val ask = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM) }
    val hears = remember { ask.resolveActivity(ctx.packageManager) != null }
    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onQuery)
    }
    OutlinedTextField(
        value = query, onValueChange = onQuery,
        leadingIcon = { Icon(AurelIcons.Search, null) },
        trailingIcon = if (query.isEmpty() && !hears) null else {
            {
                if (query.isNotEmpty()) IconButton({ onQuery("") }, Modifier.tvFocus()) { Icon(PlayerIcons.Close, stringResource(R.string.search_clear), modifier = Modifier.size(20.dp)) }
                else IconButton({ runCatching { listen.launch(ask) } }, Modifier.tvFocus()) { Icon(LibraryIcons.Mic, stringResource(R.string.search_speak), modifier = Modifier.size(22.dp)) }
            }
        },
        placeholder = { Text(stringResource(R.string.search_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { onSearch(); defaultKeyboardAction(ImeAction.Search) },
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Aurel.card, unfocusedContainerColor = Aurel.card,
            focusedBorderColor = if (television()) Aurel.accent else Aurel.line2, unfocusedBorderColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    )
}

@Composable
internal fun posterCells() = GridCells.Adaptive(if (television()) 138.dp else 104.dp)

/** Before the first letters: what was searched for lately, and titles to try. */
@Composable
private fun Before(recent: List<String>, suggested: List<Item>, actions: Actions, asks: Boolean, onPick: (String) -> Unit, onForget: (String) -> Unit) {
    if (recent.isEmpty() && suggested.isEmpty() && !asks) {
        EmptyBox(stringResource(R.string.search_start))
        return
    }
    LazyVerticalGrid(posterCells(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (asks) item(key = "discover", span = { GridItemSpan(maxLineSpan) }) {
            LongEntry(stringResource(R.string.discover), stringResource(R.string.discover_hint), LibraryIcons.Compass, modifier = Modifier.offset(x = (-10).dp)) { actions.go(Route.Discover) }
        }
        if (recent.isNotEmpty()) item(key = "recent", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Heading(R.string.search_recent)
                recent.forEach { words ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).tvFocus().clickable(role = Role.Button) { onPick(words) }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(LibraryIcons.Clock, null, tint = Aurel.muted, modifier = Modifier.size(20.dp))
                            Text(words, style = MaterialTheme.typography.bodyLarge, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton({ onForget(words) }, Modifier.size(48.dp).tvFocus()) { Icon(PlayerIcons.Close, stringResource(R.string.search_forget, words), tint = Aurel.muted, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
        if (suggested.isNotEmpty()) {
            item(key = "suggested", span = { GridItemSpan(maxLineSpan) }) { Heading(R.string.row_suggested) }
            posters(suggested, actions)
        }
    }
}

/** What was found, all kinds under each other or one of them alone. */
@Composable
private fun Results(found: Found, outside: List<Wish>, actions: Actions) {
    var picked by rememberSaveable { mutableStateOf<Kind?>(null) }
    val kinds = found.kinds
    val only = picked?.takeIf { it in kinds } ?: kinds.singleOrNull()
    val heard = heardSong()
    var held by remember { mutableStateOf<Item?>(null) }
    held?.let { TitleMenu(it, actions, onChanged = {}) { held = null } }
    if (kinds.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Chip(stringResource(R.string.filter_all), only == null, role = Role.Tab) { picked = null } }
        items(kinds, key = { it.name }) { Chip(stringResource(it.label), only == it, role = Role.Tab) { picked = it } }
    }
    val few = if (television()) 12 else 9
    LazyVerticalGrid(
        posterCells(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (only != null) 16.dp else 0.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        (if (only != null) listOf(only) else kinds).forEach { kind ->
            // The best matches come first; the rest of a kind waits behind its name above.
            val items = found.of(kind).let { if (only != null) it else it.take(if (kind == Kind.TITLES) few else 6) }
            if (only == null) item(key = kind.name, span = { GridItemSpan(maxLineSpan) }) { Heading(kind.label) }
            when (kind) {
                Kind.TITLES, Kind.LISTS, Kind.MUSIC -> posters(items, actions)
                Kind.SONGS -> items(items, key = { it.id }, span = { GridItemSpan(maxLineSpan) }, contentType = { "song" }) {
                    SongRow(it, listOfNotNull(it.track?.artist, it.track?.album).joinToString(DOT), it.id == heard, { actions.open(it) }, { held = it }, Modifier.offset(x = (-8).dp))
                }
                Kind.EPISODES -> items(items, key = { it.id }, span = { GridItemSpan(minOf(2, maxLineSpan)) }, contentType = { "still" }) { WideCard(it, { actions.open(it) }, width = Dp.Unspecified, modifier = Modifier.fillMaxWidth()) }
                Kind.PEOPLE -> items(items, key = { it.id }, contentType = { "person" }) { Face(it) { actions.open(it) } }
            }
        }
        if (picked == null && outside.isNotEmpty()) {
            if (kinds.isEmpty()) item(key = "nothing", span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.search_none_here), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted)
            }
            item(key = "outside", span = { GridItemSpan(maxLineSpan) }) { Heading(R.string.search_outside) }
            items(outside, key = { it.imdb }, contentType = { "wish" }) { wish -> WishCard(wish, { know(wish); actions.go(Route.Wish(wish.imdb, wish.series, wish.name)) }) }
        }
    }
}

private fun LazyGridScope.posters(items: List<Item>, actions: Actions) =
    items(items, key = { it.id }, contentType = { "poster" }) { Poster(it, { actions.open(it) }, width = Dp.Unspecified, modifier = Modifier.fillMaxWidth()) }

@Composable
private fun Heading(text: Int) = SectionTitle(stringResource(text), Modifier.offset(x = (-16).dp))

@Composable
private fun Face(person: Item, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    Column(Modifier.fillMaxWidth().pressable(onClick, touches = touches), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth(0.86f).aspectRatio(1f).framed(touches, corner = 100.dp).clip(CircleShape).background(Aurel.line), contentAlignment = Alignment.Center) {
            if (person.posterUrl == null) Text(person.name.take(1), style = MaterialTheme.typography.headlineSmall, color = Aurel.muted)
            else AsyncImage(person.posterUrl, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
        Text(person.name, style = MaterialTheme.typography.bodyMedium, color = Aurel.text, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun FavoritesScreen(actions: Actions, onBack: (() -> Unit)? = null) {
    val client = LocalContext.current.app.client
    val load = rememberLoad<Page>(cacheKey = "favorites", freshMs = 0) { client.items(null, filter = ItemFilter.FAVORITES, limit = 200) }
    Column(Modifier.fillMaxSize()) {
        PageHeading(stringResource(R.string.tab_favorites), onBack)
        when (val s = load.state) {
            is Load.Fail -> ErrorBox(s.message, load.reload)
            Load.Loading -> LazyVerticalGrid(posterCells(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(12, contentType = { "placeholder" }) { Skeleton(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
            }
            is Load.Ok -> if (s.value.items.isEmpty()) EmptyBox(stringResource(R.string.favorites_empty))
            else LazyVerticalGrid(posterCells(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { posters(s.value.items, actions) }
        }
    }
}
