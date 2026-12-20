package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.CardRow
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.MediaMeta
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.PosterBackdrop
import com.medram.aurelplayer.ui.components.PosterLight
import com.medram.aurelplayer.ui.components.ProgressLine
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.components.glass
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(id: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val itemId = remember(id) { UUID.fromString(id) }
    val load = rememberLoad(itemId) { client.item(itemId) }
    DetailContent(load, actions, onBack)
}

@Composable
internal fun DetailContent(load: Loaded<Item>, actions: Actions, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        when (val s = load.state) {
            Load.Loading -> Column(Modifier.padding(20.dp).windowInsetsPadding(WindowInsets.statusBars)) {
                Skeleton(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                Skeleton(Modifier.padding(top = 20.dp).width(220.dp).height(28.dp))
                Skeleton(Modifier.padding(top = 12.dp).fillMaxWidth().height(80.dp))
            }
            is Load.Fail -> ErrorBox(s.message, load.reload, Modifier.windowInsetsPadding(WindowInsets.statusBars))
            is Load.Ok -> Detail(s.value, actions, load.reload)
        }
        IconButton(
            onClick = onBack,
            colors = IconButtonDefaults.iconButtonColors(containerColor = Aurel.bg.copy(alpha = 0.6f)),
            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(12.dp).size(48.dp).glass(artworkShape),
            shape = artworkShape,
        ) { Icon(AurelIcons.Back, stringResource(R.string.back), tint = Aurel.text) }
    }
}

private val stillMask = Brush.verticalGradient(0.25f to Color.Black, 1f to Color.Transparent)

@Composable
private fun BoxScope.Detail(item: Item, actions: Actions, reload: () -> Unit) {
    val light = remember(item.id) { PosterLight() }
    PosterBackdrop(light, Modifier.matchParentSize())
    val poster = item.posterUrl
    val client = LocalContext.current.app.client
    val scope = rememberCoroutineScope()
    var favorite by remember(item) { mutableStateOf(item.favorite) }
    var played by remember(item) { mutableStateOf(item.played) }
    val isSeries = item.kind == ItemKind.SERIES
    val seasons = if (isSeries) rememberLoad(item.id) { client.seasons(item.id) } else null
    var seasonIndex by rememberSaveable(item.id) { mutableStateOf(0) }
    val seasonList = (seasons?.state as? Load.Ok)?.value.orEmpty()
    val season = seasonList.getOrNull(seasonIndex)
    val episodes = if (isSeries) rememberLoad(item.id, season?.id) { if (season == null) emptyList() else client.episodes(item.id, season.id) } else null
    val similar = rememberLoad(item.id) { if (item.kind == ItemKind.EPISODE) emptyList() else client.similar(item.id) }
    // For a series, "play" starts the first unwatched episode.
    val target: Item? = when {
        item.isPlayable -> item
        isSeries -> (episodes?.state as? Load.Ok)?.value?.let { eps -> eps.firstOrNull { !it.played } ?: eps.firstOrNull() }
        else -> null
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            val still = item.backdropUrl ?: item.thumbUrl
            if (still != null) {
                Artwork(
                    still, light = if (poster == null) light else null,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(stillMask, blendMode = BlendMode.DstIn)
                        },
                )
            } else {
                Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).height(132.dp))
            }
        }
        item {
            Row(
                Modifier.padding(horizontal = 20.dp).offset(y = (-56).dp)
                    .fillMaxWidth().glass(RoundedCornerShape(16.dp))
                    .background(Aurel.bg.copy(alpha = 0.32f)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (poster != null) {
                    Artwork(
                        poster, light = light,
                        modifier = Modifier.width(98.dp).aspectRatio(2f / 3f).clip(artworkShape)
                            .border(1.dp, Aurel.line2, artworkShape).background(Aurel.card),
                    )
                    Spacer(Modifier.width(16.dp))
                }
                Column(Modifier.weight(1f).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item.seriesName?.let { s ->
                        Text(s, style = MaterialTheme.typography.titleSmall, color = Aurel.accent, modifier = Modifier.clickable(enabled = item.seriesId != null) { item.seriesId?.let { actions.open(item.copy(id = it)) } })
                    }
                    Text(item.name, style = MaterialTheme.typography.headlineSmall, color = Aurel.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val info = listOfNotNull(
                        item.year.takeIf { item.episodeLabel != null }?.toString(),
                        item.runtimeMs?.let { PlaybackRules.formatTime(it) },
                        item.officialRating,
                    )
                    MediaMeta(item, extra = info.joinToString(" · "))
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp).offset(y = (-40).dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val resume = target != null && target.positionMs > 0 && !target.played
                    Button(onClick = { target?.let { actions.play(it, false) } }, enabled = target != null, shape = artworkShape, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Icon(AurelIcons.Play, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                resume -> stringResource(R.string.resume_at, PlaybackRules.formatTime(target.positionMs))
                                isSeries && target != null -> listOfNotNull(stringResource(R.string.play), target.episodeLabel).joinToString(" ")
                                else -> stringResource(R.string.play)
                            },
                            maxLines = 1,
                        )
                    }
                    IconButton(onClick = {
                        favorite = !favorite
                        scope.launch { runCatching { client.setFavorite(item.id, favorite) }.onFailure { favorite = !favorite } }
                    }, shape = artworkShape, modifier = Modifier.size(52.dp).glass(artworkShape)) {
                        Icon(if (favorite) AurelIcons.Favorite else AurelIcons.FavoriteBorder, stringResource(R.string.favorite), tint = if (favorite) Aurel.accent else Aurel.text)
                    }
                    IconButton(onClick = {
                        played = !played
                        scope.launch { runCatching { client.setPlayed(item.id, played) }.onSuccess { reload() }.onFailure { played = !played } }
                    }, shape = artworkShape, modifier = Modifier.size(52.dp).glass(artworkShape)) {
                        Icon(AurelIcons.Watched, stringResource(R.string.watched), tint = if (played) Aurel.accent else Aurel.text)
                    }
                }
                if (target != null && target.positionMs > 0 && !target.played) {
                    target.progress?.let { ProgressLine(it, Modifier.padding(top = 10.dp).clip(CircleShape)) }
                    OutlinedButton(onClick = { actions.play(target, true) }, shape = artworkShape, modifier = Modifier.padding(top = 10.dp).fillMaxWidth()) { Text(stringResource(R.string.play_from_start)) }
                }
                if (item.genres.isNotEmpty()) Text(item.genres.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Aurel.text, modifier = Modifier.padding(top = 16.dp))
                item.overview?.let { Overview(it) }
            }
        }
        if (isSeries) {
            if (seasonList.size > 1) item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.offset(y = (-24).dp)) {
                    items(seasonList.size) { i -> FilterChip(selected = i == seasonIndex, onClick = { seasonIndex = i }, label = { Text(seasonList[i].name) }) }
                }
            }
            when (val e = episodes?.state) {
                is Load.Ok -> items(e.value, key = { it.id }) { ep -> EpisodeRow(ep) { actions.open(ep) } }
                is Load.Fail -> item { ErrorBox(e.message, episodes.reload) }
                else -> items(3) { Skeleton(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().height(84.dp)) }
            }
        }
        if (item.people.isNotEmpty()) item {
            SectionTitle(stringResource(R.string.cast))
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(item.people) { p ->
                    Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(p.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(72.dp).clip(CircleShape).background(Aurel.card2))
                        Text(p.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        p.role?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
        (similar.state as? Load.Ok)?.value?.let { list -> item { CardRow(stringResource(R.string.similar), list) { Poster(it, { actions.open(it) }) } } }
    }
}

@Composable
private fun Overview(text: String) {
    var open by remember { mutableStateOf(false) }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = Aurel.text.copy(alpha = 0.86f),
        maxLines = if (open) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 12.dp).animateContentSize().clickable { open = !open },
    )
}

@Composable
private fun EpisodeRow(ep: Item, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp)) {
        Box(Modifier.width(150.dp).aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small).background(Aurel.card)) {
            AsyncImage(ep.thumbUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            ep.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
            if (ep.played) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp).clip(CircleShape).background(Aurel.accent), contentAlignment = Alignment.Center) {
                Icon(AurelIcons.Check, null, tint = Aurel.accentInk, modifier = Modifier.size(14.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(listOfNotNull(ep.index?.let { "$it." }, ep.name).joinToString(" "), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            ep.runtimeMs?.let { Text(PlaybackRules.formatTime(it), style = MaterialTheme.typography.bodySmall, color = Aurel.muted) }
            ep.overview?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}
