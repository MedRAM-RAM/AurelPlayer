package com.medram.aurelplayer.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import kotlin.math.abs
import kotlin.math.roundToInt

/** A chapter by its name, and where it starts. */
internal class Mark(val name: String, val startMs: Long)

/** What follows the title that plays, as far as it is known: the rest of the series or of the queue. */
internal fun PlayerUiState.upcoming(count: Int = 3): List<Item> {
    val here = stream?.item?.id ?: return emptyList()
    val at = episodes?.indexOfFirst { it.id == here } ?: -1
    val rest = if (at >= 0) episodes.orEmpty().drop(at + 1).filter { !it.missing } else emptyList()
    return rest.ifEmpty { listOfNotNull(nextEpisode) }.take(count)
}

private fun Item.said() = listOfNotNull(episodeLabel, name).joinToString(" · ")

/** What plays next, at the far end of the title's own line: its logo in one quiet colour, or its name. */
@Composable
internal fun NextTitle(item: Item, own: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val next = stringResource(R.string.player_next_title)
    Row(
        modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = next + ": " + item.said() }.graphicsLayer { alpha = 0.72f },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(next, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp), color = Color.White, maxLines = 1)
        val logo = item.logoUrl.takeIf { item.kind != ItemKind.EPISODE && it != own }
        if (logo != null) AsyncImage(logo, null, Modifier.height(30.dp).widthIn(max = 150.dp), contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color.White))
        else Text(item.name, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 20.sp, lineHeight = 30.sp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The pictures of what follows, one above the other along the edge of the screen. A tap plays one. */
@Composable
internal fun NextPictures(items: List<Item>, onTitle: (Item) -> Unit, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.width(SHELF).fillMaxHeight()) {
    val high = (maxHeight - 8.dp) / 3
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        items.forEach { item ->
            key(item.id) {
                val name = item.said()
                Box(
                    Modifier.fillMaxWidth().height(high).background(Color(0xFF1B1B1E)).clipToBounds().clickable(role = Role.Button) { onTitle(item) }.semantics { contentDescription = name },
                ) {
                    val episode = item.kind == ItemKind.EPISODE
                    AsyncImage(if (episode) item.thumbUrl else item.posterUrl ?: item.thumbUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    item.episodeLabel?.takeIf { episode }?.let {
                        Text(it, Modifier.align(Alignment.BottomStart).background(Color(0xB3000000)).padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** How much of a side the pictures of what follows take. */
internal val SHELF = 124.dp

/** The names of the chapters on a roll that turns with the film. A tap goes to one. */
@Composable
internal fun ChapterRoll(marks: List<Mark>, at: Int, onPick: (Long) -> Unit, modifier: Modifier = Modifier) {
    val turn by animateFloatAsState(at.toFloat(), spring(Spring.DampingRatioNoBouncy, 120f, 0.001f), label = "chapter")
    val near by remember(marks) { derivedStateOf { turn.roundToInt() } }
    val right = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        for (n in (near - 2).coerceAtLeast(0)..(near + 2).coerceAtMost(marks.lastIndex)) key(n) {
            Text(
                marks[n].name,
                Modifier.graphicsLayer {
                    val off = n - turn
                    val far = abs(off)
                    translationY = off * 54.dp.toPx()
                    val scale = 1f - 0.36f * far.coerceAtMost(1f)
                    scaleX = scale; scaleY = scale
                    transformOrigin = TransformOrigin(if (right) 1f else 0f, 0.5f)
                    alpha = (if (far <= 1f) 1f - 0.4f * far else 0.6f * (2f - far)).coerceIn(0f, 1f)
                }.clickable(enabled = abs(n - at) <= 1, role = Role.Button) { onPick(marks[n].startMs) },
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 42.sp, lineHeight = 54.sp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Puts the time right above the place on the strip it belongs to. The strip runs [past] the edges of this row. */
internal fun Modifier.over(fraction: Float, past: Dp): Modifier = layout { measurable, room ->
    val text = measurable.measure(Constraints(maxWidth = room.maxWidth))
    val strip = room.maxWidth + 2 * past.roundToPx()
    layout(room.maxWidth, text.height) { text.place((strip * fraction - past.roundToPx() - text.width / 2).roundToInt().coerceIn(0, (room.maxWidth - text.width).coerceAtLeast(0)), 0) }
}
