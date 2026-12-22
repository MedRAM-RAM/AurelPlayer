package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.rememberTitleToggle
import com.medram.aurelplayer.ui.theme.Aurel

/** What can be done with a title without opening it: shown by holding OK or a finger on it. */
@Composable
internal fun TitleMenu(item: Item, actions: Actions, onChanged: () -> Unit, onDismiss: () -> Unit) {
    val client = LocalContext.current.app.client
    val favorite = rememberTitleToggle(item.id, item.favorite) { client.setFavorite(item.id, it); onChanged() }
    val watched = rememberTitleToggle(item.id, item.played) { client.setPlayed(item.id, it); onChanged() }
    val words = timeWords()
    fun then(act: () -> Unit): () -> Unit = { onDismiss(); act() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 380.dp).fillMaxWidth().background(Aurel.card2, RoundedCornerShape(18.dp)).padding(10.dp).verticalScroll(rememberScrollState()),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(item.seriesName ?: item.name, style = MaterialTheme.typography.titleMedium, color = Aurel.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val line = facts(item, words)
                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp), color = Aurel.muted, modifier = Modifier.padding(top = 2.dp))
            }
            val tv = television()
            if (item.isPlayable) {
                val resume = item.positionMs > 0 && !item.played
                Entry(if (resume) stringResource(R.string.resume_at, PlaybackRules.formatTime(item.positionMs)) else stringResource(R.string.play), PlayerIcons.Play, tv, then { actions.play(item, false) })
                if (resume) Entry(stringResource(R.string.from_start), PlayerIcons.Reset, false, then { actions.play(item, true) })
            }
            Entry(stringResource(R.string.details), PlayerIcons.Details, tv && !item.isPlayable, then { actions.open(item) })
            Entry(stringResource(if (favorite.checked) R.string.favorite_in else R.string.favorite_add), if (favorite.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, false) { favorite.change(!favorite.checked) }
            Entry(stringResource(if (watched.checked) R.string.watched else R.string.watched_mark), if (watched.checked) PlayerIcons.Check else PlayerIcons.Eye, false) { watched.change(!watched.checked) }
        }
    }
}

@Composable
private fun Entry(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, initial: Boolean, onClick: () -> Unit) {
    TextAction(text, onClick, Modifier.fillMaxWidth(), icon = icon, height = 50.dp, padding = 14.dp, start = true, initial = initial, style = MaterialTheme.typography.bodyLarge)
}
