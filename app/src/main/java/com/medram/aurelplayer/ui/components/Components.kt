package com.medram.aurelplayer.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.AppParts.Titles
import com.medram.aurelplayer.core.AppParts.Caption
import com.medram.aurelplayer.ui.theme.LocalAppParts
import com.medram.aurelplayer.player.LocalLook
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.looks.absent
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.Locale

/** A muted shimmer in the exact shape of what is loading. */
@Composable
fun Skeleton(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "skeleton")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "shimmer")
    Box(
        modifier.clip(artworkShape).background(Aurel.card).drawWithCache {
            val w = size.width
            onDrawBehind {
                val at = x * w
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color(0x0DFFFFFF), Color.Transparent), Offset(at - w * 0.6f, 0f), Offset(at, size.height)))
            }
        },
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Aurel.text,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp),
    )
}

/** Artwork that crossfades in, over a flat surface; an icon when there is none. */
@Composable
internal fun Artwork(url: String?, modifier: Modifier) {
    Box(modifier.background(Aurel.card), contentAlignment = Alignment.Center) {
        if (url == null) {
            Icon(AurelIcons.Library, null, tint = Aurel.dim, modifier = Modifier.size(28.dp))
        } else {
            AsyncImage(url, null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** How large covers are, against the usual size. */
@Composable
internal fun cardScale(): Float = scale(LocalAppParts.current.cardsFor(LocalLook.current))

internal fun scale(size: PlayerParts.Size): Float = when (size) { PlayerParts.Size.SMALL -> 0.8f; PlayerParts.Size.MEDIUM -> 1f; PlayerParts.Size.LARGE -> 1.42f }

/** A clean 2:3 poster with its title and year underneath. */
@Composable
fun Poster(item: Item, onClick: () -> Unit, width: Dp = (if (television()) 138.dp else 112.dp) * cardScale(), modifier: Modifier = Modifier) {
    val touches = remember { MutableInteractionSource() }
    Column(modifier.width(width).cardPress(item, onClick, touches).said(item.seriesName ?: item.name)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).framed(touches).holdFrame(touches).clip(artworkShape)) {
            Artwork(item.posterUrl ?: item.thumbUrl ?: item.backdropUrl, Modifier.matchParentSize())
            Corner(item, Modifier.align(Alignment.TopEnd).padding(6.dp))
            item.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
        }
        Caption(item.name, item.year?.toString())
    }
}

/** A 16:9 still for "continue watching" and "next up", title underneath. */
@Composable
fun WideCard(item: Item, onClick: () -> Unit, width: Dp = (if (television()) 264.dp else 248.dp) * cardScale(), modifier: Modifier = Modifier) {
    val touches = remember { MutableInteractionSource() }
    Column(modifier.width(width).cardPress(item, onClick, touches).said(item.seriesName ?: item.name)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).framed(touches).holdFrame(touches).clip(artworkShape)) {
            Artwork(item.thumbUrl ?: item.backdropUrl ?: item.posterUrl, Modifier.matchParentSize().absent(item))
            Corner(item, Modifier.align(Alignment.TopEnd).padding(6.dp))
            item.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
        }
        Caption(item.seriesName ?: item.name, if (item.seriesName != null) listOfNotNull(item.episodeLabel, item.name).joinToString(" · ") else item.year?.toString())
    }
}

/** The name of a cover that has none written under it. */
@Composable
internal fun Modifier.said(name: String): Modifier = if (LocalAppParts.current.caption != Caption.NONE) this else semantics { contentDescription = name }

/** Library grid cell (poster) or list row (poster beside its details). */
@Composable
internal fun LibraryCard(item: Item, onClick: () -> Unit, modifier: Modifier, list: Boolean) {
    if (!list) {
        if (LocalAppParts.current.titles == Titles.STILLS) WideCard(item, onClick, width = Dp.Unspecified, modifier = modifier.fillMaxWidth())
        else Poster(item, onClick, width = Dp.Unspecified, modifier = modifier.fillMaxWidth())
        return
    }
    Row(modifier.fillMaxWidth().pressable(onClick, scaleTo = 0.985f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.width(84.dp).aspectRatio(2f / 3f).clip(artworkShape)) {
            Artwork(item.posterUrl ?: item.thumbUrl, Modifier.matchParentSize())
            item.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
        }
        Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, color = Aurel.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            MediaMeta(item, extra = item.genres.take(2).joinToString(" · "))
            item.overview?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun Caption(title: String, detail: String?) {
    val caption = LocalAppParts.current.caption
    if (caption == Caption.NONE) return
    Text(
        title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Aurel.text,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
    )
    if (!detail.isNullOrBlank() && caption == Caption.FULL) {
        Text(detail, style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Year, rating and an optional extra in one quiet line. */
@Composable
internal fun MediaMeta(item: Item, extra: String = "", color: Color = Aurel.muted) = MediaMeta(item.episodeLabel ?: item.year?.toString(), item.rating, extra, color)

@Composable
internal fun MediaMeta(label: String?, rating: Float?, extra: String = "", color: Color = Aurel.muted) {
    val ratingText = remember(rating) { rating?.let { "%.1f".format(Locale.ROOT, it) } }
    if (label == null && ratingText == null && extra.isBlank()) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label != null) Text(label, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1)
        if (ratingText != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(PlayerIcons.Star, stringResource(R.string.sort_rating), tint = color, modifier = Modifier.size(12.dp))
                Text(ratingText, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1)
            }
        }
        if (extra.isNotBlank()) {
            Text(extra, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One quiet corner mark at most: watched, or the number of unwatched episodes. */
@Composable
private fun Corner(item: Item, modifier: Modifier) {
    if (!LocalAppParts.current.marks) return
    when {
        item.played -> Box(modifier.size(20.dp).background(Color(0xE609090B), CircleShape), contentAlignment = Alignment.Center) {
            Icon(PlayerIcons.Check, stringResource(R.string.watched), tint = Color.White, modifier = Modifier.size(13.dp))
        }
        (item.unplayedCount ?: 0) > 0 -> Text(
            item.unplayedCount.toString(),
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = modifier.background(Color(0xE609090B), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.dp).background(Color(0x66000000))) {
        Box(Modifier.fillMaxWidth(progress).height(3.dp).background(Color(LocalAppParts.current.progress)))
    }
}

@Composable
fun <T> CardRow(title: String, items: List<T>, key: (T) -> Any, state: LazyListState = rememberLazyListState(), card: @Composable (T) -> Unit) {
    if (items.isEmpty()) return
    SectionTitle(title)
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items, key = key, contentType = { "card" }) { card(it) }
    }
}

@Composable
fun SkeletonRow(wide: Boolean) {
    Skeleton(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp).width(132.dp).height(16.dp))
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(4) { Skeleton(if (wide) Modifier.width(248.dp).aspectRatio(16f / 9f) else Modifier.width(112.dp).aspectRatio(2f / 3f)) }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Button(
        onClick = onClick, modifier = modifier.tvFocus(frame = true), shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ErrorBox(message: String?, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.error_load), style = MaterialTheme.typography.titleMedium, color = Aurel.text)
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurel.muted, modifier = Modifier.padding(top = 6.dp)) }
        PrimaryButton(stringResource(R.string.retry), onRetry, Modifier.padding(top = 16.dp))
    }
}

@Composable
fun EmptyBox(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Aurel.muted)
    }
}
