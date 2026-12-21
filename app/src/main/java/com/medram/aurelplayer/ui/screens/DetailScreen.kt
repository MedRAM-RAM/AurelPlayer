package com.medram.aurelplayer.ui.screens

import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.player.television
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.CardRow
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.ProgressLine
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.components.photoShade
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID

@Composable
fun DetailScreen(id: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val itemId = remember(id) { UUID.fromString(id) }
    val load = rememberLoad(itemId, cacheKey = "item:$itemId", freshMs = 0) { client.item(itemId) }
    DetailContent(load, actions, onBack)
}

@Composable
internal fun DetailContent(
    load: Loaded<Item>,
    actions: Actions,
    onBack: () -> Unit,
    seasonsFor: suspend (UUID) -> List<Item> = LocalContext.current.app.client::seasons,
    episodesFor: suspend (UUID, UUID?) -> List<Item> = LocalContext.current.app.client::episodes,
    similarFor: suspend (UUID) -> List<Item> = LocalContext.current.app.client::similar,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(detailBackground)) {
        // Keep the icon row visible even in a short landscape or multi-window viewport.
        val coverHeight = if (television()) maxHeight * 0.48f else minOf(LocalConfiguration.current.screenHeightDp.dp * (2f / 3f), (maxHeight - 52.dp).coerceAtLeast(96.dp))
        when (val state = load.state) {
            Load.Loading -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Skeleton(Modifier.fillMaxWidth().height(coverHeight))
                    Skeleton(Modifier.padding(top = 16.dp).width(156.dp).height(18.dp))
                    Skeleton(Modifier.padding(top = 14.dp).width(220.dp).height(14.dp))
                }
                DetailBack(onBack)
            }
            is Load.Fail -> {
                ErrorBox(state.message, load.reload, Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 60.dp))
                DetailBack(onBack)
            }
            is Load.Ok -> {
                val item = state.value
                val client = LocalContext.current.app.client
                // Keep pending updates alive when the lazy header scrolls out of composition.
                val favorite = rememberTitleToggle(item.id, item.favorite) { client.setFavorite(item.id, it) }
                val watched = rememberTitleToggle(item.id, item.played) {
                    client.setPlayed(item.id, it)
                    load.reload()
                }
                val series = item.kind == ItemKind.SERIES
                val seasons = if (series) rememberLoad(item.id, cacheKey = "seasons:${item.id}") { seasonsFor(item.id) } else null
                val seasonList = (seasons?.state as? Load.Ok)?.value.orEmpty()
                var selectedId by rememberSaveable(item.id) { mutableStateOf<UUID?>(null) }
                val season = seasonList.find { it.id == selectedId } ?: seasonList.firstOrNull()
                // A server may have episodes without season folders. Null requests all episodes.
                val episodes = if (seasons?.state is Load.Ok) {
                    key(item.id, season?.id, item.played) {
                        rememberLoad(cacheKey = "episodes:${item.id}:${season?.id}", freshMs = 0) { episodesFor(item.id, season?.id) }
                    }
                } else null
                val titles = (episodes?.state as? Load.Ok)?.value.orEmpty()
                val target = when {
                    item.isPlayable -> item
                    series -> titles.firstOrNull { !it.played } ?: titles.firstOrNull()
                    else -> null
                }
                val similar = if (item.kind != ItemKind.EPISODE) rememberLoad(item.id, cacheKey = "similar:${item.id}", freshMs = 600_000) { similarFor(item.id) } else null

                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
                    item(key = "title") {
                        TitleHeader(item, target, coverHeight, actions, favorite, watched, onBack)
                        Synopsis(item)
                    }
                    if (series) {
                        item(key = "seasons") {
                            SectionTitle(stringResource(R.string.set_episodes))
                            if (seasonList.size > 1) {
                                SeasonPicker(seasonList, season?.id) { selectedId = it }
                            }
                        }
                        val failure = seasons?.state as? Load.Fail
                        val episodeFailure = episodes?.state as? Load.Fail
                        when {
                            failure != null -> item { ErrorBox(failure.message, seasons.reload) }
                            episodeFailure != null -> item { ErrorBox(episodeFailure.message, episodes.reload) }
                            episodes?.state !is Load.Ok -> items(3, contentType = { "loading" }) {
                                Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(0.4f).aspectRatio(16f / 9f))
                            }
                            titles.isEmpty() -> item { EmptyBox(stringResource(R.string.empty)) }
                            else -> items(titles, key = { it.id }, contentType = { "episode" }) { ep ->
                                EpisodeRow(ep) { actions.open(ep) }
                            }
                        }
                    }
                    if (item.people.isNotEmpty()) item(key = "cast") { CastRow(item.people) }
                    val related = (similar?.state as? Load.Ok)?.value.orEmpty()
                    if (related.isNotEmpty()) item(key = "similar") {
                        CardRow(stringResource(R.string.similar), related, key = { it.id }) { Poster(it, { actions.open(it) }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Synopsis(item: Item) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
        item.overview?.takeIf { it.isNotBlank() }?.let { text ->
            var open by rememberSaveable(item.id) { mutableStateOf(false) }
            Text(
                text, style = MaterialTheme.typography.bodyMedium, color = Aurel.text.copy(alpha = 0.88f),
                maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp).animateContentSize().tvFocus().clickable { open = !open },
            )
        }
    }
}

@Composable
private fun SeasonPicker(seasons: List<Item>, selectedId: UUID?, onSelect: (UUID) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(seasons, key = { it.id }) { season ->
            val selected = season.id == selectedId
            Box(
                Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (selected) Color.White else Color.Transparent)
                    .selectable(selected, role = Role.Tab) { onSelect(season.id) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(season.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = if (selected) Color.Black else Aurel.muted)
            }
        }
    }
}

@Composable
private fun EpisodeRow(ep: Item, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tvFocus().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.fillMaxWidth(0.4f).aspectRatio(16f / 9f).clip(artworkShape)) {
            Artwork(ep.thumbUrl ?: ep.backdropUrl, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(photoShade))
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
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(listOfNotNull(ep.index?.let { "$it." }, ep.name).joinToString(" "), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            ep.overview?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun CastRow(people: List<Person>) {
    SectionTitle(stringResource(R.string.cast))
    LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(people, contentType = { "person" }) { person ->
            Column(Modifier.width(80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(Aurel.line), contentAlignment = Alignment.Center) {
                    if (person.imageUrl == null) {
                        Text(person.name.take(1), style = MaterialTheme.typography.headlineSmall, color = Aurel.muted)
                    } else {
                        AsyncImage(person.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Text(person.name, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                person.role?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
