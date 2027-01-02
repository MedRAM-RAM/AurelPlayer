package com.medram.aurelplayer.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.PlayerFeatures
import com.medram.aurelplayer.core.Source
import com.medram.aurelplayer.core.UiSettings

/** The design in use. Screens drawn outside the app's theme keep the classic one. */
val LocalLook = staticCompositionLocalOf { Look.CLASSIC }

/** The pieces of the player; null where nobody has set them, so that they are those of the design. */
val LocalPlayerParts = staticCompositionLocalOf<PlayerParts?> { null }

@Composable
internal fun playerParts(): PlayerParts = LocalPlayerParts.current ?: PlayerParts.of(LocalLook.current)

/** Keep the editor preview and playback in sync. */
@Composable
fun PlayerAppearance(ui: UiSettings, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPlayerParts provides ui.parts, content = content)
}

/** What the panels stand on: the colour of the title that plays, or graphite. */
val LocalPanelGround = staticCompositionLocalOf { Color(0xFF1B1B1E) }

/** Whether the controls are only shown as they would be, in the settings: nothing there takes the remote. */
val LocalSample = staticCompositionLocalOf { false }

/** Whether the screen is held upright. A sample always shows it held sideways. */
@Composable
internal fun upright(): Boolean = !LocalSample.current && LocalConfiguration.current.let { it.screenHeightDp > it.screenWidthDp }

internal val LocalPlayerFeatures = staticCompositionLocalOf<PlayerFeatures?> { null }

@Composable
internal fun playerFeatures(): PlayerFeatures =
    LocalPlayerFeatures.current ?: PlayerFeatures(television(), Source.JELLYFIN, local = false)
