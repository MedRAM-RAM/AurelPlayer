package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.ProgressLine
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.looks.combined
import com.medram.aurelplayer.ui.theme.Aurel

/** A title in a list: its picture, its name and what there is to say about it. Holding it opens the rest, as does the button at its [end]. */
@Composable
internal fun TitleRow(
    item: Item, name: String, detail: String, onClick: () -> Unit, onMenu: () -> Unit, modifier: Modifier = Modifier, focus: Modifier = Modifier,
    end: @Composable () -> Unit = { RowButton(LibraryIcons.More, stringResource(R.string.more), onMenu) }, below: (@Composable () -> Unit)? = null,
) = PictureRow(
    {
        Box(Modifier.width(118.dp).aspectRatio(16f / 9f).clip(artworkShape)) {
            Artwork(item.thumbUrl ?: item.backdropUrl ?: item.posterUrl, Modifier.matchParentSize())
            item.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
        }
    },
    name, detail, onClick, onMenu, modifier, focus, end, below,
)

/** The same with any [picture]. */
@Composable
internal fun PictureRow(
    picture: @Composable () -> Unit, name: String, detail: String, onClick: () -> Unit, onMenu: () -> Unit, modifier: Modifier = Modifier, focus: Modifier = Modifier,
    end: @Composable () -> Unit = { RowButton(LibraryIcons.More, stringResource(R.string.more), onMenu) }, below: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).then(focus).clip(RoundedCornerShape(10.dp)).tvFocus().combined(onClick, onMenu).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            picture()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = Aurel.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                below?.invoke()
            }
        }
        end()
    }
}

@Composable
internal fun RowButton(icon: ImageVector, name: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).tvFocus().combined(onClick), contentAlignment = Alignment.Center) {
        Icon(icon, name, tint = Aurel.text, modifier = Modifier.size(22.dp))
    }
}
