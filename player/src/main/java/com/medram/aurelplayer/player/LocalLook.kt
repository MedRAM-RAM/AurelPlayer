package com.medram.aurelplayer.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.UiSettings

/** The design in use. Screens drawn outside the app's theme keep the classic one. */
val LocalLook = staticCompositionLocalOf { Look.CLASSIC }

/** The pieces chosen for the player; null as long as they are those of the design. */
val LocalPlayerParts = staticCompositionLocalOf<PlayerParts?> { null }

@Composable
internal fun playerParts(): PlayerParts = LocalPlayerParts.current ?: PlayerParts.of(LocalLook.current)

internal val LocalPlayerGlass = staticCompositionLocalOf { false }

/** Keep the editor preview and playback in sync, including a separately selected player. */
@Composable
fun PlayerAppearance(ui: UiSettings, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalPlayerParts provides ui.player,
        LocalPlayerGlass provides (ui.look == Look.CLASSIC && ui.inPlayer == Look.CLASSIC && ui.app.living),
        content = content,
    )
}

/** Whether the controls are only shown as they would be, in the settings: nothing there takes the remote. */
val LocalSample = staticCompositionLocalOf { false }
