package com.medram.aurelplayer.update

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.ui.theme.Aurel

/** A card above the tab bar while an update is offered, downloading ("downloading" with a bar) or ready. */
@Composable
fun UpdateBar(updater: Updater, modifier: Modifier = Modifier) {
    val state by updater.state.collectAsState()
    val activity = LocalContext.current as? Activity
    var notes by remember { mutableStateOf<Release?>(null) }
    val shown = state is UpdateState.Available || state is UpdateState.Downloading || state is UpdateState.Ready ||
        (state as? UpdateState.Failed)?.release != null
    AnimatedVisibility(shown, modifier = modifier, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp))
                .background(Aurel.card2).border(1.dp, Aurel.accent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            when (val s = state) {
                is UpdateState.Available -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.update_available, s.release.version), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { updater.dismiss(s.release.version) }) { Text(stringResource(R.string.update_later), color = Aurel.muted) }
                        Button(onClick = { updater.download(s.release) }) { Text(stringResource(R.string.update_now)) }
                    }
                    if (s.release.notes.isNotBlank()) {
                        Text(
                            stringResource(R.string.update_whats_new), color = Aurel.accent,
                            modifier = Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(8.dp)).clickable { notes = s.release }.padding(vertical = 6.dp),
                        )
                    }
                }
                is UpdateState.Downloading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.update_downloading, s.release.version, (s.progress * 100).toInt()), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = updater::cancel) { Text(stringResource(R.string.cancel)) }
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), color = Aurel.accent)
                }
                is UpdateState.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.update_ready, s.release.version), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Button(onClick = { activity?.let { updater.install(it, s.file) } }) { Text(stringResource(R.string.update_install)) }
                }
                is UpdateState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.update_failed), modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    s.release?.let { r -> Button(onClick = { updater.download(r) }) { Text(stringResource(R.string.update_retry)) } }
                }
                else -> Unit
            }
        }
    }
    notes?.let { r ->
        AlertDialog(
            onDismissRequest = { notes = null },
            title = { Text(stringResource(R.string.update_available, r.version)) },
            text = { Text(r.notes, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { Button(onClick = { notes = null; updater.download(r) }) { Text(stringResource(R.string.update_now)) } },
            dismissButton = { TextButton(onClick = { notes = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
