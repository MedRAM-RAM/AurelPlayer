package com.medram.aurelplayer.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.Locale

/** Calm pulsing placeholder used while content loads. */
@Composable
fun Skeleton(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "skeleton")
    val a by t.animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
    Box(modifier.graphicsLayer { alpha = a }.background(Aurel.line2, artworkShape))
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp))
}

@Composable
fun Poster(item: Item, onClick: () -> Unit, width: Dp = 120.dp, modifier: Modifier = Modifier) {
    ArtworkCard(item, onClick, modifier.width(width).aspectRatio(2f / 3f), landscape = false)
}

@Composable
fun WideCard(item: Item, onClick: () -> Unit, width: Dp = 260.dp, modifier: Modifier = Modifier) {
    ArtworkCard(item, onClick, modifier.width(width).aspectRatio(16f / 9f), landscape = true)
}

@Composable
internal fun LibraryCard(item: Item, onClick: () -> Unit, modifier: Modifier, list: Boolean, light: PosterLight?) {
    ArtworkCard(item, onClick, modifier, landscape = list, showGenres = list, light = light)
}

// The fade follows the caption height so the rest of the artwork keeps its original colours.
private val captionFade = Brush.verticalGradient(
    0f to Color(0x00040712), 0.24f to Color(0x28040712),
    0.58f to Color(0x93040712), 1f to Color(0xC9040712),
)
private val captionShadow = Shadow(color = Color(0xBD000000), blurRadius = 5f)

@Composable
private fun ArtworkCard(
    item: Item, onClick: () -> Unit, modifier: Modifier, landscape: Boolean, showGenres: Boolean = false, light: PosterLight? = null,
) {
    val url = if (landscape) {
        item.thumbUrl ?: item.backdropUrl ?: item.posterUrl
    } else {
        item.posterUrl ?: item.thumbUrl ?: item.backdropUrl
    }
    val inset = if (landscape) 14.dp else 9.dp
    Box(modifier.glassCard(onClick)) {
        Artwork(url, Modifier.matchParentSize(), light)
        Badges(item, Modifier.align(Alignment.TopEnd).padding(6.dp))
        if (item.favorite) {
            Icon(
                AurelIcons.Favorite, stringResource(R.string.favorite), tint = Color(0xFFFF95AD),
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(24.dp)
                    .background(Aurel.bg.copy(alpha = 0.78f), CircleShape).padding(5.dp),
            )
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().background(captionFade)
                .padding(start = inset, end = inset, top = 36.dp, bottom = if (item.progress == null) inset else 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val title = if (landscape) listOfNotNull(item.seriesName, item.name).joinToString(" · ") else item.name
            val style = if (landscape) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
            Text(
                title, color = Color.White, style = style.copy(fontWeight = FontWeight.SemiBold, shadow = captionShadow),
                maxLines = if (landscape) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            MediaMeta(item, extra = if (showGenres) item.genres.take(2).joinToString(" · ") else "")
        }
        item.progress?.let {
            ProgressLine(it, Modifier.align(Alignment.BottomCenter).padding(horizontal = inset, vertical = 6.dp))
        }
    }
}

@Composable
internal fun MediaMeta(item: Item, extra: String = "") {
    val label = item.episodeLabel ?: item.year?.toString()
    val rating = item.rating
    if (label == null && rating == null && extra.isBlank()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label != null) {
            Text(label, style = MaterialTheme.typography.bodySmall.copy(shadow = captionShadow), color = Color(0xFFE9ECFF), maxLines = 1)
        }
        if (rating != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Icon(PlayerIcons.Star, stringResource(R.string.sort_rating), tint = Color(0xFFFFD680), modifier = Modifier.size(14.dp))
                Text(remember(rating) { "%.1f".format(Locale.ROOT, rating) }, style = MaterialTheme.typography.labelMedium.copy(shadow = captionShadow), color = Color.White, maxLines = 1)
            }
        }
        if (extra.isNotBlank()) {
            Text(extra, style = MaterialTheme.typography.bodySmall, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Badges(item: Item, modifier: Modifier) {
    when {
        item.played -> Box(modifier.size(24.dp).background(Aurel.accent, CircleShape), contentAlignment = Alignment.Center) {
            Icon(PlayerIcons.Check, stringResource(R.string.watched), tint = Aurel.accentInk, modifier = Modifier.size(16.dp))
        }
        (item.unplayedCount ?: 0) > 0 -> Text(
            item.unplayedCount.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = Aurel.accentInk,
            modifier = modifier.background(Aurel.accent, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { progress },
        modifier = modifier.fillMaxWidth().height(4.dp),
        color = Aurel.accent,
        trackColor = Color(0x66000000),
        drawStopIndicator = {},
    )
}

@Composable
fun <T> CardRow(title: String, items: List<T>, card: @Composable (T) -> Unit) {
    if (items.isEmpty()) return
    SectionTitle(title)
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(items) { card(it) }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
fun SkeletonRow(wide: Boolean) {
    Skeleton(Modifier.padding(horizontal = 20.dp, vertical = 12.dp).width(140.dp).height(18.dp))
    Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(4) { Skeleton(if (wide) Modifier.width(260.dp).aspectRatio(16f / 9f) else Modifier.width(120.dp).aspectRatio(2f / 3f)) }
    }
}

@Composable
fun ErrorBox(message: String?, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.error_load), style = MaterialTheme.typography.titleMedium)
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
        Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.retry)) }
    }
}

@Composable
fun EmptyBox(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
