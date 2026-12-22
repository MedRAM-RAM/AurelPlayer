package com.medram.aurelplayer.player

import androidx.compose.runtime.staticCompositionLocalOf
import com.medram.aurelplayer.core.Look

/** The design in use. Screens drawn outside the app's theme keep the classic one. */
val LocalLook = staticCompositionLocalOf { Look.CLASSIC }
