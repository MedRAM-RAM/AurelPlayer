package com.medram.aurelplayer.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind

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
