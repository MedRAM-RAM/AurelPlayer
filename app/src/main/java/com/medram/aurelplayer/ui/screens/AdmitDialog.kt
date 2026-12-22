package com.medram.aurelplayer.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.medram.aurelplayer.R
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.looks.Entry
import com.medram.aurelplayer.ui.looks.NameField
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.attempt
import kotlinx.coroutines.launch

/** Lets another device in as this account, by the number it shows. */
@Composable
internal fun AdmitDialog(admit: suspend (String) -> Boolean, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<Int?>(null) }
    PlateDialog(onDismiss) {
        Plate(stringResource(if (done) R.string.admit_done else R.string.admit), if (done) null else stringResource(note ?: R.string.admit_text)) {
            if (done) Entry(stringResource(R.string.back), PlayerIcons.Check, initial = true, onClick = onDismiss)
            else NameField(stringResource(R.string.admit_code), stringResource(R.string.admit_do), ready = !busy, digits = 6) { code ->
                busy = true
                scope.launch {
                    var known = false
                    val asked = attempt { known = admit(code) }
                    if (known) done = true else note = if (asked) R.string.admit_unknown else R.string.menu_failed
                    busy = false
                }
            }
        }
    }
}
