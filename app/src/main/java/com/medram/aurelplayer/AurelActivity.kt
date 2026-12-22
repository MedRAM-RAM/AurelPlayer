package com.medram.aurelplayer

import android.content.Context
import androidx.activity.ComponentActivity
import com.medram.aurelplayer.core.Language

/** A window in the language picked for the app. */
abstract class AurelActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Added on top of the device's configuration, so turning the screen or a larger font still arrives.
        Language.override(base)?.let(::applyOverrideConfiguration)
    }
}
