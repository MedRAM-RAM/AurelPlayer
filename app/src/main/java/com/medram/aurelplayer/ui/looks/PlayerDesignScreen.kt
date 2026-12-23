package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.player.PlayerPartsEditor
import com.medram.aurelplayer.player.PlayerSample
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.screens.SetGroup
import com.medram.aurelplayer.ui.theme.AurelTheme
import kotlinx.coroutines.launch

/** The player's own look: the player itself in small, and every piece of it to choose. A choice applies at once. */
@Composable
internal fun PlayerDesignScreen(onBack: (() -> Unit)?) {
    val app = LocalContext.current.app
    val ui by app.ui.collectAsState()
    val settings by app.player.collectAsState()
    val scope = rememberCoroutineScope()
    val home = remember { ScreenCache.get("home")?.value as? Home }
    val film = remember(home) { home?.run { pictures().ifEmpty { resume + featured } }?.let { all -> all.firstOrNull { it.logoUrl != null } ?: all.firstOrNull() } }
    Column(Modifier.fillMaxSize()) {
        PageHeading(stringResource(R.string.set_player_look), onBack)
        PlayerDesign(
            ui, settings, film,
            onChange = { change -> scope.launch { app.settings.updateUi { it.copy(player = change(it.parts)) } } },
            onReset = { scope.launch { app.settings.updateUi { it.copy(player = null, playerLook = null) } } },
        )
    }
}

@Composable
internal fun PlayerDesign(ui: UiSettings, settings: PlayerSettings, film: Item?, onChange: ((PlayerParts) -> PlayerParts) -> Unit, onReset: () -> Unit) {
    // The player brings its own fonts, as it does when it plays.
    val sample = @Composable { modifier: Modifier -> AurelTheme(ui.inPlayer, ui.face) { PlayerSample(film, settings, ui.parts, modifier.clip(RoundedCornerShape(14.dp))) } }
    Designing(onReset.takeIf { ui.ownPlayer }, sample) { PlayerPartsEditor(ui.parts, onChange) { title, content -> SetGroup(title) { content() } } }
}
