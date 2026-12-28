package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.ui.theme.LocalAppParts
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
import androidx.compose.foundation.layout.Spacer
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
import com.medram.aurelplayer.core.AppParts.TopPlaces
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import com.medram.aurelplayer.core.AppParts.TvBar
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.theme.figures

internal class TvMenu(val enter: FocusRequester, style: TvBar) {
    val direction = when (style) {
        TvBar.TOP -> Move.UP
        TvBar.SIDE -> Move.BACK
        TvBar.FLOATING -> Move.DOWN
    }
    fun atEdge(move: Move, firstColumn: Boolean, firstRow: Boolean, lastRow: Boolean): Boolean {
        if (move != direction) return false
        return when (move) {
            Move.UP -> firstRow
            Move.BACK -> firstColumn
            Move.DOWN -> lastRow
            Move.NEXT -> false
        }
    }
    val below = FocusRequester()
    var open by mutableStateOf(false)
}

internal val LocalNavigation = androidx.compose.runtime.compositionLocalOf<TvMenu?> { null }

private val highlight = Color(0xFF48E4D6)

@Composable
internal fun NavigationBar(stack: BackStack, menu: TvMenu, style: TvBar, modifier: Modifier, onOpen: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val parts = LocalAppParts.current
    val classic = LocalLook.current == Look.CLASSIC
    val top = style == TvBar.TOP
    val side = style == TvBar.SIDE
    val scale = parts.barScale / 100f
    val extent = 34.dp * scale
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val start = remember { classic && !stack.returning && stack.entries.size == 1 }
    val shape = RoundedCornerShape(if (side) 16.dp else 32.dp)
    val group = modifier.testTag(if (classic) "rail" else "top-bar")
        .onFocusChanged { menu.open = it.hasFocus; onOpen(it.hasFocus) }
        .focusGroup()
        .then(if (top) Modifier else Modifier.background(Color(0xED101923), shape)
            .border(1.dp, Color.White.copy(alpha = 0.17f), shape).padding(5.dp))

    @Composable
    fun places(item: Modifier) {
        val target = item.focusProperties {
            when (style) {
                TvBar.TOP -> down = menu.below
                TvBar.FLOATING -> up = menu.below
                TvBar.SIDE -> if (rtl) left = menu.below else right = menu.below
            }
        }
        UpdateEntry(ctx.app.updater) { notice, open ->
            val progress = notice.moving()
            val update = target.testTag("update").clip(RoundedCornerShape(10.dp)).drawBehind {
                drawRect(Color.White.copy(alpha = 0.12f))
                val wide = size.width * progress
                if (notice.progress != null) drawRect(highlight.copy(alpha = 0.3f), Offset(if (rtl) size.width - wide else 0f, 0f), Size(wide, size.height))
            }
            NavButton(notice.short, PlayerIcons.Download, update, false, false, style, menu.open, open)
        }
        @Composable
        fun place(route: Route, label: Int, icon: ImageVector) {
            val active = (if (classic) stack.tab else stack.top) == route
            val entry = if (classic) active else route == Route.Search
            NavButton(stringResource(label), icon, if (entry) target.focusRequester(menu.enter) else target,
                active, start && entry, style, menu.open) {
                when {
                    active -> menu.below.requestFocus()
                    classic -> stack.selectTab(route)
                    else -> {
                        val open = { stack.push(route) }
                        stack.beforeTab?.invoke(open) ?: open()
                    }
                }
            }
        }
        if (classic) place(Route.Home, R.string.tab_home, AurelIcons.Home)
        place(Route.Search, R.string.tab_search, AurelIcons.Search)
        if (parts.topPlaces != TopPlaces.FAVORITES || stack.tab == Route.Libraries)
            place(Route.Libraries, R.string.tab_library, AurelIcons.Library)
        if (parts.topPlaces != TopPlaces.LIBRARY || stack.tab == Route.Favorites)
            place(Route.Favorites, R.string.tab_favorites, AurelIcons.FavoriteBorder)
        place(Route.Settings, R.string.tab_settings, AurelIcons.Settings)
    }
    if (side) {
        Column(group.width(if (menu.open) 160.dp * scale else extent), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            places(Modifier.fillMaxWidth().weight(1f, fill = false).height(extent))
        }
    } else {
        Row(group, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (top) Text("Aurel", Modifier.weight(1f), style = figures.copy(fontSize = 17.sp, fontFeatureSettings = null), color = Color.White, maxLines = 1)
            places(Modifier.height(extent).widthIn(max = 126.dp * scale))
            if (top) {
                val now by rememberNow()
                Text(clock(ctx, now), style = figures.copy(fontSize = 14.sp * scale, fontWeight = FontWeight.Medium),
                    color = Color.White, modifier = Modifier.padding(start = 10.dp), maxLines = 1)
            }
        }
    }
}

@Composable
private fun NavButton(
    name: String, icon: ImageVector, modifier: Modifier, active: Boolean, initial: Boolean,
    style: TvBar, expanded: Boolean, onClick: () -> Unit,
) {
    val scale = LocalAppParts.current.barScale / 100f
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val side = style == TvBar.SIDE
    val label = when (style) {
        TvBar.TOP -> true
        TvBar.SIDE -> expanded
        TvBar.FLOATING -> focused
    }
    val ink = if (focused) Color(0xFF071D20) else if (active) highlight else Color.White
    Row(
        modifier.clip(RoundedCornerShape(if (style == TvBar.FLOATING) 24.dp else 10.dp))
            .background(if (focused) highlight else if (active) highlight.copy(alpha = 0.14f) else Color.Transparent)
            .tvFocus(initial = initial, ring = false)
            .selectable(active, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = (if (label) 10.dp else 7.dp) * scale),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp * scale, if (side && expanded) Alignment.Start else Alignment.CenterHorizontally),
    ) {
        if (style != TvBar.TOP) Icon(icon, if (label) null else name, Modifier.size(20.dp * scale), tint = ink)
        if (label) Text(name, color = ink, fontSize = 14.sp * scale, lineHeight = 18.sp * scale,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The heading of a page that was opened from another: its name, the way back when there is one, and at its [end] what turns the whole page. */
@Composable
internal fun PageHeading(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, end: (@Composable () -> Unit)? = null) {
    val tv = television()
    Row(
        modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = if (onBack != null) 6.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The remote has its own Back key; an arrow on screen would only be one more stop.
        if (onBack != null && !tv) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).tvFocus().clickable(role = Role.Button, onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(PlayerIcons.Back, stringResource(R.string.back), tint = Color.White, modifier = Modifier.size(25.dp))
            }
        } else if (onBack != null) Spacer(Modifier.width(6.dp))
        Text(title, if (end != null) Modifier.weight(1f) else Modifier, style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        end?.invoke()
    }
}
