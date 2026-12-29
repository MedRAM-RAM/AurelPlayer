package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.ui.LocalFootBack
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import com.medram.aurelplayer.update.moving
import com.medram.aurelplayer.update.UpdateEntry
import com.medram.aurelplayer.app
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.clock
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import com.medram.aurelplayer.core.AppParts.TvBar
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.theme.figures

internal class TvMenu(val enter: FocusRequester, style: TvBar, rtl: Boolean) {
    /** The way out of the page to the places. The edges are the screen's own, so the way to them turns with the language. */
    val direction = when (style) {
        TvBar.TOP -> Move.UP
        TvBar.RIGHT -> if (rtl) Move.BACK else Move.NEXT
        TvBar.LEFT -> if (rtl) Move.NEXT else Move.BACK
    }
    fun atEdge(move: Move, firstColumn: Boolean, firstRow: Boolean, lastRow: Boolean, lastColumn: Boolean = false): Boolean {
        if (move != direction) return false
        return when (move) {
            Move.UP -> firstRow
            Move.BACK -> firstColumn
            Move.DOWN -> lastRow
            Move.NEXT -> lastColumn
        }
    }
    val below = FocusRequester()
    var open by mutableStateOf(false)
}

internal val LocalNavigation = androidx.compose.runtime.compositionLocalOf<TvMenu?> { null }


@Composable
internal fun NavigationBar(stack: BackStack, menu: TvMenu, style: TvBar, modifier: Modifier, onOpen: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val classic = LocalLook.current == Look.CLASSIC
    val side = style != TvBar.TOP
    val extent = 34.dp
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val start = remember { classic && !stack.returning && stack.entries.size == 1 }
    val here = if (classic) stack.tab else stack.top
    val routes = listOf(Route.Home, Route.Search, Route.Libraries) + listOfNotNull(Route.Favorites.takeIf { stack.tab == Route.Favorites }) + Route.Settings
    // Inside a title or a list none of them is open; the first one then takes the focus.
    val entry = routes.find { it == here } ?: Route.Home
    val group = modifier.testTag(if (classic) "rail" else "top-bar")
        .onFocusChanged { menu.open = it.hasFocus; onOpen(it.hasFocus) }
        // However the places are reached, the remote lands on the open one.
        .focusProperties { onEnter = { menu.enter.requestFocus() } }
        .focusGroup()

    @Composable
    fun places(item: Modifier) {
        val target = item.focusProperties {
            when (style) {
                TvBar.TOP -> down = menu.below
                TvBar.RIGHT -> left = menu.below
                TvBar.LEFT -> right = menu.below
            }
        }
        UpdateEntry(ctx.app.updater) { notice, open ->
            val progress = notice.moving()
            val update = target.testTag("update").clip(RoundedCornerShape(10.dp)).drawBehind {
                drawRect(Color.White.copy(alpha = 0.12f))
                val wide = size.width * progress
                if (notice.progress != null) drawRect(Color.White.copy(alpha = 0.24f), Offset(if (rtl) size.width - wide else 0f, 0f), Size(wide, size.height))
            }
            NavButton(notice.short, PlayerIcons.Download, update, false, false, style, menu.open, open)
        }
        @Composable
        fun place(route: Route, label: Int, icon: ImageVector) {
            val active = here == route
            NavButton(stringResource(label), icon, if (route == entry) target.focusRequester(menu.enter) else target,
                active, start && route == entry, style, menu.open) {
                when {
                    active -> menu.below.requestFocus()
                    classic || route == Route.Home -> stack.selectTab(route)
                    else -> {
                        val open = { stack.push(route) }
                        stack.beforeTab?.invoke(open) ?: open()
                    }
                }
            }
        }
        place(Route.Home, R.string.tab_home, PlayerIcons.Home)
        place(Route.Search, R.string.tab_search, PlayerIcons.Search)
        place(Route.Libraries, R.string.tab_library, PlayerIcons.Shelves)
        if (stack.tab == Route.Favorites)
            place(Route.Favorites, R.string.tab_favorites, PlayerIcons.Heart)
        place(Route.Settings, R.string.tab_settings, PlayerIcons.Options)
    }
    if (side) {
        Column(group.width(if (menu.open) 160.dp else extent), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            places(Modifier.fillMaxWidth().weight(1f, fill = false).height(extent))
        }
    } else {
        Row(group, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Aurel", Modifier.weight(1f), style = figures.copy(fontSize = 17.sp, fontFeatureSettings = null), color = Color.White, maxLines = 1)
            places(Modifier.height(extent).widthIn(max = 126.dp))
            val now by rememberNow()
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(clock(ctx, now), style = figures.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium), color = Color.White, maxLines = 1)
            }
        }
    }
}

@Composable
private fun NavButton(
    name: String, icon: ImageVector, modifier: Modifier, active: Boolean, initial: Boolean,
    style: TvBar, expanded: Boolean, onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val side = style != TvBar.TOP
    val label = !side || expanded
    val ink = if (focused) Ink else Color.White.copy(alpha = if (active) 1f else 0.7f)
    Row(
        modifier.clip(RoundedCornerShape(17.dp))
            .background(if (focused) Color.White else Color.Transparent)
            // The open place has a short line under it; the one under the remote is white all over.
            .drawBehind {
                if (!active || focused) return@drawBehind
                val long = 16.dp.toPx()
                val x = if (side) (if (layoutDirection == LayoutDirection.Rtl) size.width - 8.dp.toPx() - long else 8.dp.toPx()) else (size.width - long) / 2
                drawRect(Color.White, Offset(x, size.height - 3.dp.toPx()), Size(long, 3.dp.toPx()))
            }
            .tvFocus(initial = initial, ring = false)
            .selectable(active, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = (if (label) 12.dp else 7.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (side && expanded) Alignment.Start else Alignment.CenterHorizontally),
    ) {
        if (side) Icon(icon, if (label) null else name, Modifier.size(20.dp), tint = ink)
        if (label) Text(name, color = ink, fontSize = 15.sp, lineHeight = 20.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The heading of a page that was opened from another: its name, the way back when there is one, and at its [end] what turns the whole page. */
@Composable
internal fun PageHeading(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, end: (@Composable () -> Unit)? = null) {
    val back = onBack?.takeUnless { LocalFootBack.current || television() }
    Row(
        modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = if (back != null) 6.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The remote has its own Back key; an arrow on screen would only be one more stop.
        if (back != null) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).tvFocus().clickable(role = Role.Button, onClick = back), contentAlignment = Alignment.Center) {
                Icon(PlayerIcons.Back, stringResource(R.string.back), tint = Color.White, modifier = Modifier.size(25.dp))
            }
        }
        Text(title, if (end != null) Modifier.weight(1f) else Modifier, style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        end?.invoke()
    }
}
