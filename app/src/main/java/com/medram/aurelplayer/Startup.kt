package com.medram.aurelplayer

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.medram.aurelplayer.ui.looks.Entry
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.screens.FeedbackDialog

internal val LocalUpdatesAllowed = compositionLocalOf { true }

// The release note applies to new installations and upgrades alike, once per designated version.
internal fun needsIntroduction(version: String, seen: String?) =
    version in setOf("2.14.25", "2.14.3") && version != seen

@Composable
internal fun Startup(over: Boolean, launcher: Boolean, content: @Composable () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("updates", Context.MODE_PRIVATE)
    val version = BuildConfig.VERSION_NAME
    var intro by rememberSaveable { mutableStateOf(launcher && needsIntroduction(version, prefs.getString("intro_version", null))) }
    var feedback by rememberSaveable { mutableStateOf(false) }
    CompositionLocalProvider(LocalUpdatesAllowed provides (over && !intro && !feedback), content = content)
    if (!over) return
    fun finish() {
        prefs.edit().putString("intro_version", version).apply()
        intro = false
    }
    if (intro) PlateDialog(::finish) {
        Plate("Aurel Player", stringResource(R.string.experimental_intro, stringResource(R.string.feedback_title)), lines = 8) {
            Entry(stringResource(R.string.feedback_title), initial = true) { finish(); feedback = true }
            Entry(stringResource(R.string.key_ok)) { finish() }
        }
    }
    if (feedback) FeedbackDialog { feedback = false }
}
