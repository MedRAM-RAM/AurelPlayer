package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.TitlePage

/** The colour a look's pages stand on. */
internal val Look.ground: Color
    get() = when (this) {
        Look.STAGE -> Color.Black
        Look.WALL -> Color(0xFF0E0E10)
        Look.INDEX -> Color(0xFF101012)
        Look.TONIGHT -> Color(0xFF0C0D11)
        Look.CLASSIC -> Color(0xFF09090B)
    }

/** The home of the chosen look, with its waiting, failed and empty states. */
@Composable
internal fun LookHome(load: Loaded<Home>, actions: Actions) {
    val wide = wideLook()
    var held by remember { mutableStateOf<Item?>(null) }
    when (val state = load.state) {
        Load.Loading -> Waiting(wide)
        is Load.Fail -> Notice(wide, actions, stringResource(R.string.error_load), state.message, stringResource(R.string.retry), load.reload)
        is Load.Ok -> {
            val names = ShelfNames(
                resume = stringResource(if (wide) R.string.home_continue else R.string.shelf_resume_short),
                recent = stringResource(if (wide) R.string.home_recent else R.string.shelf_recent_short),
                favorites = stringResource(R.string.tab_favorites),
            )
            val rows = remember(state.value, names.resume) { shelves(state.value, names) }
            when {
                rows.isEmpty() -> Notice(wide, actions, stringResource(R.string.home_empty), null, stringResource(R.string.retry), load.reload)
                wide -> StageHome(rows, actions, onHold = { held = it })
                else -> StagePhone(rows, actions, onHold = { held = it }, onRefresh = load.reload)
            }
        }
    }
    held?.let { TitleMenu(it, actions, onChanged = load.reload) { held = null } }
}

/** A title page in the chosen look. [page] is asked for only once the title itself is known. */
@Composable
internal fun LookTitle(load: Loaded<Item>, actions: Actions, onBack: () -> Unit, page: @Composable (Item) -> TitlePage) {
    val wide = wideLook()
    var held by remember { mutableStateOf<Item?>(null) }
    when (val state = load.state) {
        Load.Loading -> Waiting(wide)
        is Load.Fail -> Notice(wide, null, stringResource(R.string.error_load), state.message, stringResource(R.string.retry), load.reload)
        is Load.Ok -> {
            val title = page(state.value)
            if (wide) StageTitle(title, actions, onHold = { held = it })
            else StagePhoneTitle(title, actions, onBack)
        }
    }
    held?.let { TitleMenu(it, actions, onChanged = load.reload) { held = null } }
}

/** Nothing to show yet: the bare stage, so the first picture fades in from dark instead of replacing a grey mock-up. */
@Composable
private fun Waiting(wide: Boolean) {
    Box(if (wide) Modifier.fillMaxSize() else Modifier.fillMaxSize().background(LocalLook.current.ground))
}

@Composable
private fun Notice(wide: Boolean, actions: Actions?, title: String, detail: String?, action: String, onAction: () -> Unit) {
    val button = remember { FocusRequester() }
    val scene = LocalScene.current
    if (pageShown()) SideEffect { scene.show(null, "") }
    Box(Modifier.fillMaxSize().background(LocalLook.current.ground)) {
        if (wide && actions != null) WideFrame { TopBar(actions, below = button, modifier = Modifier.align(Alignment.TopCenter)) }
        Column(
            Modifier.align(Alignment.Center).padding(32.dp).widthIn(max = 460.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White, textAlign = TextAlign.Center)
            if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
            TextAction(action, onAction, Modifier.padding(top = 12.dp).focusRequester(button), solid = true, initial = true)
        }
    }
}
