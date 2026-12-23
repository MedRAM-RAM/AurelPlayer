package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.ui.theme.LocalAppParts
import androidx.compose.runtime.ReadOnlyComposable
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Because
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Reason
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.More
import com.medram.aurelplayer.ui.screens.TitlePage
import com.medram.aurelplayer.ui.screens.arrange
import com.medram.aurelplayer.ui.screens.rememberMore

/** The colour a look's pages stand on. */
internal val Look.ground: Color
    @Composable @ReadOnlyComposable get() = LocalAppParts.current.ground?.let(::Color) ?: own

private val Look.own: Color
    get() = when (this) {
        Look.STAGE -> Color.Black
        Look.WALL -> Color(0xFF0E0E10)
        Look.INDEX -> Color(0xFF101012)
        Look.TONIGHT -> Color(0xFF0C0D11)
        Look.CLASSIC -> Color(0xFF09090B)
    }

/** The home of the chosen look, with its waiting, failed and empty states. */
@Composable
internal fun LookHome(load: Loaded<Home>, go: Actions) {
    val look = LocalLook.current
    val actions = if (look == Look.TONIGHT) go.planned(LocalScene.current.plans) else go
    val tv = television()
    val wide = wideLook()
    var held by remember { mutableStateOf<Item?>(null) }
    when (val state = load.state) {
        Load.Loading -> Waiting(wide)
        is Load.Fail -> Notice(wide, actions, stringResource(R.string.error_load), state.message, stringResource(R.string.retry), load.reload)
        is Load.Ok -> {
            // Where the rows' names stand side by side they are the short ones on every screen.
            val long = wide && look != Look.INDEX && (tv || look != Look.WALL)
            val names = ShelfNames(
                resume = stringResource(if (long) R.string.home_continue else R.string.shelf_resume_short),
                recent = stringResource(if (long) R.string.home_recent else R.string.shelf_recent_short),
                favorites = stringResource(R.string.tab_favorites), suggested = stringResource(R.string.row_suggested), upcoming = stringResource(R.string.row_upcoming),
                because = because(),
            )
            val ui by LocalContext.current.app.ui.collectAsState()
            val more = if (look == Look.TONIGHT) More() else rememberMore(ui.rows)
            val rows = remember(state.value, more, ui.rows, names.resume) { arrange(shelves(state.value, names, more), ui.rows) { it.key } }
            when {
                rows.isEmpty() -> Notice(wide, actions, stringResource(R.string.home_empty), null, stringResource(R.string.retry), load.reload)
                look == Look.WALL && tv -> WallHome(rows, actions, onHold = { held = it })
                look == Look.WALL -> WallTouch(rows, actions, onHold = { held = it }, onRefresh = load.reload)
                look == Look.INDEX && wide -> IndexHome(rows, actions, onHold = { held = it })
                look == Look.INDEX -> IndexPhone(rows, actions, onHold = { held = it }, onRefresh = load.reload)
                look == Look.TONIGHT -> Tonight(state.value, wide, actions, onHold = { held = it }, onRefresh = load.reload)
                wide -> StageHome(rows, actions, onHold = { held = it })
                else -> StagePhone(rows, actions, onHold = { held = it }, onRefresh = load.reload)
            }
        }
    }
    held?.let { TitleMenu(it, actions, onChanged = load.reload) { held = null } }
}

/** Says why titles are recommended: "Because you watched Dune". */
@Composable
private fun because(): (Because) -> String {
    val words = Reason.entries.associateWith {
        stringResource(
            when (it) {
                Reason.WATCHED -> R.string.because_watched
                Reason.LIKED -> R.string.because_liked
                Reason.DIRECTOR -> R.string.because_director
                Reason.ACTOR -> R.string.because_actor
            },
        )
    }
    val names = timeWords()
    return { words.getValue(it.reason).format(names.name(it.name)) }
}

/** The evening's titles against the clock, on any screen. */
@Composable
private fun Tonight(home: Home, wide: Boolean, actions: Actions, onHold: (Item) -> Unit, onRefresh: () -> Unit) {
    val bed = rememberBed()
    val plans = LocalScene.current.plans
    val firsts = rememberFirsts(home)
    val pool = remember(home, firsts) { evening(home, firsts) }
    if (pool.isEmpty()) {
        Notice(wide, actions, stringResource(R.string.tonight_empty), null, stringResource(R.string.tab_library)) { actions.go(Route.Libraries) }
        return
    }
    val lanes = inOrder(pool.map { Lane(it, plans.of(it)) }, bed.minute, bed.at)
    if (wide) TonightHome(lanes, first = pool.first().id.toString(), bed, actions, onHold) else TonightPhone(lanes, bed, actions, onHold, onRefresh)
}

/** True where a title page has its choices as icons beside each other, made for fingers. */
@Composable
internal fun touchTitle(): Boolean = !television() && LocalLook.current.let { it == Look.WALL || it == Look.TONIGHT || it != Look.CLASSIC && !wideLook() }

/** A title page in the chosen look. [page] is asked for only once the title itself is known. */
@Composable
internal fun LookTitle(load: Loaded<Item>, go: Actions, onBack: () -> Unit, page: @Composable (Item) -> TitlePage) {
    val look = LocalLook.current
    val actions = if (look == Look.TONIGHT) go.planned(LocalScene.current.plans) else go
    val tv = television()
    val wide = wideLook()
    var held by remember { mutableStateOf<Item?>(null) }
    when (val state = load.state) {
        Load.Loading -> Waiting(wide)
        is Load.Fail -> Notice(wide, null, stringResource(R.string.error_load), state.message, stringResource(R.string.retry), load.reload)
        is Load.Ok -> {
            val title = page(state.value)
            when {
                look == Look.WALL && tv -> WallTitle(title, actions, onHold = { held = it })
                look == Look.WALL -> TouchTitle(title, actions, onBack, TitleStyle(look.ground, cover = 0.5f, start = true))
                look == Look.INDEX && wide -> IndexTitle(title, actions, onHold = { held = it })
                look == Look.INDEX -> {
                    val scene = LocalScene.current
                    if (pageShown()) SideEffect { scene.show(title.item, "") }
                    TouchTitle(title, actions, onBack, TitleStyle(if (blurred()) BlurInk else groundOf(title.item), cover = 0.51f, start = true, written = true, from = INDEX_COVER.takeIf { LocalGrown.current }, blur = blurred()))
                }
                look == Look.TONIGHT && tv -> TonightTitle(title, actions, onHold = { held = it })
                look == Look.TONIGHT -> TouchTitle(title, actions, onBack, TitleStyle(look.ground, cover = 0.54f, start = true, ends = true))
                wide -> StageTitle(title, actions, onHold = { held = it })
                else -> TouchTitle(title, actions, onBack, TitleStyle(look.ground))
            }
            if (title.menu.value) TitleMenu(title, actions, onGone = onBack)
            held?.let { TitleMenu(it, actions, onChanged = title.reload) { held = null } }
        }
    }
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
