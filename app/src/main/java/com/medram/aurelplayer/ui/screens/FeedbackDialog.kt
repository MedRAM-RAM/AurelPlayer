package com.medram.aurelplayer.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.BuildConfig
import com.medram.aurelplayer.R
import com.medram.aurelplayer.UserFeedback
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.looks.ChoiceRow
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.launch

@Composable
internal fun FeedbackDialog(close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val draft = remember(ctx) { UserFeedback(ctx) }
    var text by remember { mutableStateOf(draft.body) }
    var bug by remember { mutableStateOf(draft.bug) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    fun edit(body: String, problem: Boolean) {
        if (busy || body.length > UserFeedback.MAX) return
        text = body
        bug = problem
        error = null
        draft.save(body, problem)
    }

    fun send() {
        if (busy) return
        if (!UserFeedback.valid(text)) {
            error = R.string.feedback_length
            return
        }
        busy = true
        error = null
        scope.launch {
            when (draft.send()) {
                UserFeedback.Result.SENT -> {
                    Toast.makeText(ctx, R.string.feedback_sent, Toast.LENGTH_LONG).show()
                    close()
                }
                UserFeedback.Result.RATE_LIMITED -> error = R.string.feedback_limit
                UserFeedback.Result.FAILED -> error = R.string.feedback_failed
            }
            busy = false
        }
    }

    PlateDialog({ if (!busy) close() }) {
        Plate(stringResource(R.string.feedback_title), foot = {
            Column {
                error?.let {
                    Text(stringResource(it), Modifier.padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row {
                    TextAction(stringResource(R.string.cancel), close, Modifier.weight(1f), ready = !busy, padding = 4.dp)
                    TextAction(stringResource(if (busy) R.string.feedback_sending else R.string.remote_send),
                        ::send, Modifier.weight(1f), solid = true, ready = !busy, padding = 4.dp)
                }
            }
        }) {
            ChoiceRow(stringResource(R.string.feedback_suggestion), !bug, initial = !bug, ready = !busy) { edit(text, false) }
            ChoiceRow(stringResource(R.string.feedback_bug), bug, initial = bug, ready = !busy) { edit(text, true) }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                OutlinedTextField(
                    text, { edit(it, bug) }, Modifier.fillMaxWidth().phoneInput(!busy) { edit(it, bug) }.tvFocus(ring = false), enabled = !busy,
                    label = { Text(stringResource(R.string.feedback_details)) },
                    placeholder = { Text(stringResource(R.string.feedback_hint)) },
                    supportingText = { Text("${text.length} / ${UserFeedback.MAX}") },
                    minLines = 4, maxLines = 8, isError = error == R.string.feedback_length,
                )
                Text(stringResource(R.string.feedback_privacy), style = MaterialTheme.typography.bodySmall, color = Aurel.muted)
                val device = draft.device
                Text(
                    "${device.getString("name")} · Android ${device.getString("android")} · SDK ${device.getString("sdk")}\n" +
                        "Aurel Player ${BuildConfig.VERSION_NAME} · ${device.getString("abi")} · ${device.getString("language")}",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    color = Aurel.muted,
                )
            }
        }
    }
}
