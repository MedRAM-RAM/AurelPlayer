package com.medram.aurelplayer.ui.screens

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.heightIn
import com.medram.aurelplayer.ui.LocalFootBack
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.CardRow
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.ProgressLine
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.WideCard
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.components.cardScale
import com.medram.aurelplayer.ui.components.framed
import com.medram.aurelplayer.ui.components.photoShade
import com.medram.aurelplayer.ui.components.pressable
import com.medram.aurelplayer.ui.looks.TitleMenu
import com.medram.aurelplayer.ui.looks.absent
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.LocalAppParts
import java.util.UUID

@Composable
fun DetailScreen(id: String, season: String?, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val itemId = remember(id) { UUID.fromString(id) }
    val load = rememberLoad(itemId, cacheKey = "item:$itemId", freshMs = 0) { client.item(itemId) }
    ReloadOnReturn(load.reload)
    ReloadOnChange(load.reload)
    DetailContent(load, actions, onBack, season = remember(season) { season?.let(UUID::fromString) })
}

@Composable
internal fun DetailContent(
    load: Loaded<Item>,
    actions: Actions,
    onBack: () -> Unit,
    from: Sources = LocalContext.current.app.client.let { remember(it) { Sources(it) } },
    season: UUID? = null,
) {
    val layout = LocalAppParts.current.layout
    when (val state = load.state) {
        Load.Loading -> BoxWithConstraints(Modifier.fillMaxSize().background(detailBackground)) {
            TitleSkeleton(layout.coverHeight(maxWidth, maxHeight - LocalFoot.current))
            DetailBack(onBack)
        }
        is Load.Fail -> Box(Modifier.fillMaxSize().background(detailBackground)) {
            ErrorBox(state.message, load.reload, Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 60.dp))
            DetailBack(onBack)
        }
        is Load.Ok -> {
            val page = rememberTitlePage(state.value, load.reload, from, season)
            DesignedTitle(page, layout, actions, onBack)
            if (page.menu.value) TitleMenu(page, actions, onBack)
        }
    }
}

/** Takes over from the title once that has left: its name on a strip across the page, so no row shows beside or through it. */
@Composable
internal fun FloatingTitle(item: Item, list: LazyListState, ground: Color, onBack: () -> Unit, modifier: Modifier) {
    val line = Aurel.line
    val visible by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    AnimatedVisibility(visible, modifier, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxWidth().background(ground).drawBehind { drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .pointerInput(Unit) { detectTapGestures { } }.windowInsetsPadding(WindowInsets.statusBars).heightIn(min = 52.dp),
            contentAlignment = Alignment.Center) {
            Text(
                item.name, color = Aurel.text, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 60.dp).testTag("floating-title"),
            )
            if (!LocalFootBack.current) Box(
                Modifier.align(Alignment.CenterStart).padding(start = 8.dp).size(48.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onBack), contentAlignment = Alignment.Center,
            ) { Icon(PlayerIcons.Back, stringResource(R.string.back), tint = Aurel.text, modifier = Modifier.size(25.dp)) }
        }
    }
}

/** What follows the header of a title page, down to the people and similar titles. On a [wide] page the episodes stand side by side. */
internal fun LazyListScope.titleSections(page: TitlePage, actions: Actions, wide: Boolean = false, castFirst: Boolean = false) {
    val item = page.item
    val siblings = item.kind == ItemKind.EPISODE && page.seasons != null
    val episodesToShow = page.episodeList
    val showPicker = page.seasonList.size > 1
    val showSiblings = siblings && (showPicker || episodesToShow.isNotEmpty() || page.episodes?.state !is Load.Ok)
    if (item.kind == ItemKind.SERIES || showSiblings) {
        item(key = "seasons") {
            SectionTitle(stringResource(R.string.set_episodes))
            if (showPicker) SeasonPicker(page.seasonList, page.browsingSeason?.id, page.pickSeason)
        }
        val seasons = page.seasons
        val episodes = page.episodes
        val failure = seasons?.state as? Load.Fail
        val episodeFailure = episodes?.state as? Load.Fail
        when {
            failure != null -> item { ErrorBox(failure.message, seasons.reload) }
            episodeFailure != null -> item { ErrorBox(episodeFailure.message, episodes.reload) }
            episodes?.state !is Load.Ok -> items(3, contentType = { "loading" }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Skeleton(Modifier.fillMaxWidth(0.4f).aspectRatio(16f / 9f).clip(artworkShape))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Skeleton(Modifier.fillMaxWidth(0.58f).height(14.dp))
                        Skeleton(Modifier.fillMaxWidth().height(10.dp))
                        Skeleton(Modifier.fillMaxWidth(0.8f).height(10.dp))
                    }
                }
            }
            episodesToShow.isEmpty() -> item { EmptyBox(stringResource(R.string.empty)) }
            wide -> item(key = "episodes:${page.browsingSeason?.id}") { EpisodeCards(episodesToShow, page.target) { if (!it.missing) actions.open(it) } }
            else -> items(episodesToShow, key = { it.id }, contentType = { "episode" }) { ep ->
                EpisodeRow(ep, next = ep.id == page.target?.id) { actions.open(ep) }
            }
        }
    }
    fun cast() {
        if (page.people.isNotEmpty()) item(key = "cast") {
            CastRow(page.people) { actions.go(Route.Person(it.id.toString(), it.name)) }
        }
    }
    if (castFirst) cast()
    page.inside?.let { inside ->
        when (val state = inside.state) {
            is Load.Fail -> item { ErrorBox(state.message, inside.reload) }
            else -> item(key = "inside") { TitleRow(stringResource(R.string.collection_titles), page.insideList, actions) }
        }
    }
    items(page.sets, key = { "set:${it.first.id}" }, contentType = { "row" }) { (set, titles) -> TitleRow(set.name, titles, actions, at = item) }
    if (page.extras.isNotEmpty()) item(key = "extras") {
        CardRow(stringResource(R.string.extras), page.extras, key = { it.id }) { WideCard(it, { actions.play(it, false) }) }
    }
    if (!castFirst) cast()
    if (page.similar.isNotEmpty()) item(key = "similar") {
        CardRow(stringResource(R.string.similar), page.similar, key = { it.id }) { Poster(it, { actions.open(it) }) }
    }
}

/** Posters that open at the title [at] when it is among them. */
@Composable
private fun TitleRow(name: String, titles: List<Item>, actions: Actions, at: Item? = null) {
    val row = rememberLazyListState(titles.indexOfFirst { it.id == at?.id }.coerceAtLeast(0))
    CardRow(name, titles, key = { it.id }, state = row) { Poster(it, { if (it.id != at?.id) actions.open(it) }) }
}

@Composable
internal fun Synopsis(item: Item, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
        item.overview?.takeIf { it.isNotBlank() }?.let { text ->
            var open by rememberSaveable(item.id) { mutableStateOf(false) }
            Text(
                text, style = MaterialTheme.typography.bodyMedium, color = Aurel.text.copy(alpha = 0.88f),
                maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp).animateContentSize().clip(RoundedCornerShape(12.dp)).tvFocus().clickable { open = !open },
            )
        }
    }
}

@Composable
private fun SeasonPicker(seasons: List<Item>, selectedId: UUID?, onSelect: (UUID) -> Unit) {
    val start = seasons.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    LazyRow(state = rememberLazyListState(start), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(seasons, key = { it.id }) { season ->
            Chip(season.name, season.id == selectedId, role = Role.Tab) { onSelect(season.id) }
        }
    }
}

@Composable
private fun EpisodeRow(ep: Item, next: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(14.dp))
            .background(if (next) Aurel.line else Color.Transparent).tvFocus()
            .clickable(enabled = !ep.missing, role = Role.Button, onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        EpisodeStill(ep, next, Modifier.fillMaxWidth(0.4f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            EpisodeName(ep)
            ep.overview?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun EpisodeStill(ep: Item, next: Boolean, modifier: Modifier) {
    Box(modifier.aspectRatio(16f / 9f).clip(artworkShape)) {
        val still = ep.thumbUrl ?: ep.backdropUrl
        if (next && still == null) Box(Modifier.matchParentSize().background(Aurel.card))
        else Artwork(still, Modifier.matchParentSize().absent(ep))
        Box(Modifier.matchParentSize().background(photoShade))
        if (next) Box(
            Modifier.align(Alignment.Center).size(32.dp).background(Color.Black.copy(alpha = 0.62f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(PlayerIcons.Play, stringResource(R.string.home_next_up), tint = Color.White, modifier = Modifier.size(17.dp)) }
        Row(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (ep.played) Icon(PlayerIcons.Check, stringResource(R.string.watched), tint = Aurel.text, modifier = Modifier.size(16.dp))
            ep.runtimeMs?.let {
                Text(remember(it) { PlaybackRules.formatTime(it) }, style = MaterialTheme.typography.labelMedium, color = Aurel.text)
            }
        }
        ep.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
    }
}

@Composable
private fun EpisodeName(ep: Item) {
    Text(listOfNotNull(ep.index?.let { "$it." }, ep.name).joinToString(" "), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (ep.missing) Text(timeWords().airing(ep), style = MaterialTheme.typography.bodySmall, color = Aurel.text)
}

@Composable
private fun EpisodeCards(episodes: List<Item>, next: Item?, onOpen: (Item) -> Unit) {
    val row = rememberLazyListState(episodes.indexOfFirst { it.id == next?.id }.coerceAtLeast(0))
    val width = (if (television()) 242.dp else 204.dp) * cardScale()
    LazyRow(Modifier.padding(top = 8.dp), state = row, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(episodes, key = { it.id }, contentType = { "episode" }) { ep ->
            val current = ep.id == next?.id
            Column(Modifier.width(width).clip(RoundedCornerShape(14.dp))
                .background(if (current) Aurel.line else Color.Transparent).tvFocus()
                // The remote may stand on a missing one, to read when it comes.
                .clickable(role = Role.Button) { onOpen(ep) }.semantics { if (ep.missing) disabled() }.padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EpisodeStill(ep, current, Modifier.fillMaxWidth())
                EpisodeName(ep)
            }
        }
    }
}

@Composable
internal fun CastRow(people: List<Person>, onOpen: (Person) -> Unit) {
    val tv = television()
    var focused by remember(people) { mutableStateOf<Person?>(null) }
    SectionTitle(stringResource(R.string.cast))
    LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(people, contentType = { "person" }) { person ->
            val touches = remember { MutableInteractionSource() }
            Column(Modifier.width(if (tv) 86.dp else 80.dp).onFocusChanged { if (it.isFocused) focused = person }.pressable({ onOpen(person) }, touches = touches), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(72.dp).framed(touches, corner = 36.dp).clip(CircleShape).background(Aurel.line), contentAlignment = Alignment.Center) {
                    if (person.imageUrl == null) {
                        Text(person.name.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }, style = MaterialTheme.typography.headlineSmall, color = Aurel.muted)
                    } else {
                        AsyncImage(person.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Text(person.name, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                person.role?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
    if (tv) focused?.let { actor -> androidx.compose.runtime.key(actor.id) {
        val client = LocalContext.current.app.client
        val person = rememberLoad(actor.id, cacheKey = "item:${actor.id}") { client.item(actor.id) }
        (person.state as? Load.Ok)?.value?.overview?.takeIf { it.isNotBlank() }?.let {
            val view = remember { BringIntoViewRequester() }
            LaunchedEffect(it) { withFrameNanos { }; view.bringIntoView() }
            Text(it, Modifier.bringIntoViewRequester(view).padding(horizontal = 16.dp).padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
    }
}
