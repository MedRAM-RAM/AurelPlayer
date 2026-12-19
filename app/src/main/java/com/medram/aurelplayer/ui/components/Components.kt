package com.medram.aurelplayer.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.ui.theme.Aurel

/** Calm pulsing placeholder used while content loads. */
@Composable
fun Skeleton(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "skeleton")
    val a by t.animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
    Box(modifier.alpha(a).background(Aurel.card2, MaterialTheme.shapes.medium))
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp))
}

@Composable
fun Poster(item: Item, onClick: () -> Unit, width: Dp = 120.dp, modifier: Modifier = Modifier) {
    Column(modifier.width(width).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.medium).background(Aurel.card).border(1.dp, Aurel.line, MaterialTheme.shapes.medium)) {
            AsyncImage(item.posterUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Badges(item, Modifier.align(Alignment.TopEnd).padding(6.dp))
            item.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
        }
        Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp))
        item.year?.let { Text(it.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 2.dp)) }
    }
}

/** 16:9 card for continue watching and episodes. */
@Composable
fun WideCard(item: Item, onClick: () -> Unit, width: Dp = 260.dp, modifier: Modifier = Modifier) {
    Column(modifier.width(width).clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.medium).background(Aurel.card).border(1.dp, Aurel.line, MaterialTheme.shapes.medium)) {
            AsyncImage(item.thumbUrl ?: item.backdropUrl ?: item.posterUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Badges(item, Modifier.align(Alignment.TopEnd).padding(6.dp))
            item.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
        }
        val title = if (item.seriesName != null) item.seriesName!! else item.name
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp))
        if (item.seriesName != null) {
            Text(listOfNotNull(item.episodeLabel, item.name).joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

@Composable
private fun Badges(item: Item, modifier: Modifier) {
    when {
        item.played -> Box(modifier.size(24.dp).clip(CircleShape).background(Aurel.accent), contentAlignment = Alignment.Center) {
            Icon(AurelIcons.Check, stringResource(R.string.watched), tint = Aurel.accentInk, modifier = Modifier.size(16.dp))
        }
        (item.unplayedCount ?: 0) > 0 -> Text(
            item.unplayedCount.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = Aurel.accentInk,
            modifier = modifier.clip(RoundedCornerShape(999.dp)).background(Aurel.accent).padding(horizontal = 7.dp, vertical = 2.dp),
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

/** Fades a backdrop into the page colour. */
val BackdropFade = Brush.verticalGradient(0f to Color.Transparent, 0.55f to Aurel.bg.copy(alpha = 0.55f), 1f to Aurel.bg)
