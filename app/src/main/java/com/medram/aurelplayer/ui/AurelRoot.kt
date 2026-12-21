package com.medram.aurelplayer.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.medram.aurelplayer.PlayerActivity
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.ui.screens.DetailScreen
import com.medram.aurelplayer.ui.screens.FavoritesScreen
import com.medram.aurelplayer.ui.screens.HomeScreen
import com.medram.aurelplayer.ui.screens.LibraryScreen
import com.medram.aurelplayer.ui.screens.LoginScreen
import com.medram.aurelplayer.ui.screens.SearchScreen
import com.medram.aurelplayer.ui.screens.SettingsScreen
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.update.UpdateBar
import com.medram.aurelplayer.update.UpdatePrompts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

/** Opens an item: playable ones go to its page too, playback starts from the page's button. */
class Actions(val open: (Item) -> Unit, val play: (Item, Boolean) -> Unit, val library: (String, String) -> Unit)

@Composable
fun AurelRoot(openUpdate: Boolean = false, onUpdateOpened: () -> Unit = {}) {
    val ctx = LocalContext.current
    val session by ctx.app.settings.session.collectAsState(initial = ctx.app.client.session)
    if (session == null) {
        LoginScreen()
        return
    }
    val stack = rememberBackStack()
    // Every page on the stack keeps its scroll positions and choices while a page above it is open.
    val saved = rememberSaveableStateHolder()
    val keys = remember { mutableSetOf<String>() }
    val live = stack.entries.mapIndexed { i, r -> "$i:$r" }
    LaunchedEffect(live) {
        (keys - live.toSet()).forEach(saved::removeState)
        keys.retainAll(live.toSet())
        keys.addAll(live)
    }
    BackHandler(enabled = stack.entries.size > 1) { stack.pop() }
    val actions = remember(stack) {
        Actions(
            open = { stack.push(Route.Detail(it.id.toString())) },
            play = { item, fromStart ->
                ctx.startActivity(Intent(ctx, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_ID, item.id.toString()).putExtra(PlayerActivity.EXTRA_FROM_START, fromStart))
            },
            library = { id, name -> stack.push(Route.Library(id, name)) },
        )
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = Aurel.bg2, tonalElevation = androidx.compose.ui.unit.Dp(0f)) {
                Tab(stack, Route.Home, AurelIcons.Home, R.string.tab_home)
                Tab(stack, Route.Search, AurelIcons.Search, R.string.tab_search)
                Tab(stack, Route.Favorites, AurelIcons.Favorite, R.string.tab_favorites)
                Tab(stack, Route.Settings, AurelIcons.Settings, R.string.tab_settings)
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())) {
            LaunchedEffect(Unit) { ctx.app.updater.checkIfDue() }
            val depth = stack.entries.size
            AnimatedContent(
                targetState = depth to stack.top,
                transitionSpec = {
                    val forward = targetState.first > initialState.first
                    val shift = if (forward) 0.06f else -0.06f
                    (fadeIn(tween(200, delayMillis = 40)) + slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { (it * shift).toInt() }) togetherWith
                        (fadeOut(tween(140)) + slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -(it * shift).toInt() })
                },
                contentKey = { (d, r) -> "${d - 1}:$r" },
                label = "nav",
            ) { (d, route) ->
                saved.SaveableStateProvider("${d - 1}:$route") {
                when (route) {
                    Route.Home -> HomeScreen(actions)
                    Route.Search -> SearchScreen(actions)
                    Route.Favorites -> FavoritesScreen(actions)
                    Route.Settings -> SettingsScreen()
                    is Route.Library -> LibraryScreen(route.id, route.name, actions, onBack = { stack.pop() })
                    is Route.Detail -> DetailScreen(route.id, actions, onBack = { stack.pop() })
                }
                }
            }
            UpdateBar(ctx.app.updater, Modifier.align(Alignment.BottomCenter))
            UpdatePrompts(ctx.app.updater, openUpdate, onUpdateOpened)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Tab(stack: BackStack, route: Route, icon: ImageVector, label: Int) {
    NavigationBarItem(
        selected = stack.tab == route,
        onClick = { if (stack.tab == route) { while (stack.pop()) Unit } else stack.selectTab(route) },
        icon = { Icon(icon, null) },
        label = { Text(stringResource(label)) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = Aurel.text,
            indicatorColor = Aurel.card2,
            selectedTextColor = Aurel.text,
            unselectedIconColor = Aurel.muted,
            unselectedTextColor = Aurel.muted,
        ),
    )
}
