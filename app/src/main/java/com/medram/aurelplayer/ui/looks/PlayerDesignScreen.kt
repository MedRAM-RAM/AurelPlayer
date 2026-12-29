package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.player.PlayerPartsEditor
import com.medram.aurelplayer.player.PlayerAppearance
import com.medram.aurelplayer.player.PlayerSample
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.screens.SetGroup
import com.medram.aurelplayer.ui.theme.AurelTheme

/** The player's own look: the player itself in small, and every piece of it to choose. */
@Composable
internal fun PlayerDesignScreen(onBack: (() -> Unit)?, stack: com.medram.aurelplayer.ui.BackStack? = null) {
    val app = LocalContext.current.app
    val settings by app.player.collectAsState()
    val home = remember { ScreenCache.get("home")?.value as? Home }
    val film = remember(home) { home?.run { pictures().ifEmpty { resume + featured } }?.let { all -> all.firstOrNull { it.logoUrl != null } ?: all.firstOrNull() } }
    val next = remember(home) { home?.run { pictures().ifEmpty { resume + featured } }.orEmpty().filter { it.posterUrl != null }.take(4) }
    DesignDraft(R.string.set_player_look, onBack, stack) { ui, edit ->
        PlayerDesign(
            ui, settings, film, next = next,
            onChange = { change -> edit { it.copy(player = change(it.parts)) } },
            onReset = { edit { it.copy(player = null) } },
        )
    }
}

@Composable
internal fun PlayerDesign(ui: UiSettings, settings: PlayerSettings, film: Item?, onChange: ((PlayerParts) -> PlayerParts) -> Unit, onReset: () -> Unit, next: List<Item> = emptyList()) {
    // The player brings its own fonts, as it does when it plays.
    val sample = @Composable { modifier: Modifier ->
        AurelTheme(ui.look) {
            PlayerAppearance(ui) { PlayerSample(film, settings, ui.parts, modifier.clip(RoundedCornerShape(14.dp)), next) }
        }
    }
    Designing(onReset.takeIf { ui.ownPlayer }, sample) { PlayerPartsEditor(ui.parts, onChange) { title, content -> SetGroup(title) { content() } } }
}
