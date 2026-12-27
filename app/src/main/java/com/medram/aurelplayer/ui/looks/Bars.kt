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
import com.medram.aurelplayer.player.LocalSample
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.background
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.theme.figures

internal class TopMenu {
    val enter = FocusRequester()
    val below = FocusRequester()
    var open by mutableStateOf(false)
}

internal val LocalTop = androidx.compose.runtime.compositionLocalOf<TopMenu?> { null }

@Composable
internal fun TopBar(stack: BackStack, menu: TopMenu) {
    val below = menu.below
    val ctx = LocalContext.current
    val now by rememberNow()
    val scale = LocalAppParts.current.barScale / 100f
    Row(
        Modifier.testTag("top-bar").fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).height(40.dp * scale).onFocusChanged { menu.open = it.hasFocus }.focusGroup(),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Aurel", Modifier.weight(1f), style = figures.copy(fontSize = 17.sp, fontFeatureSettings = null), color = Color.White)
        // Beside the item Back leads to, so an update is one step away.
        UpdateEntry(ctx.app.updater) { notice, open ->
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val here = notice.moving()
            TopItem(
                notice.short, Modifier.testTag("update").clip(RoundedCornerShape(10.dp)).drawBehind {
                    drawRect(Color.White.copy(alpha = 0.12f))
                    val wide = size.width * here
                    if (notice.progress != null) drawRect(Color.White.copy(alpha = 0.2f), Offset(if (rtl) size.width - wide else 0f, 0f), Size(wide, size.height))
                }, below, open,
            )
        }
        @Composable
        fun place(route: Route, label: Int, modifier: Modifier = Modifier) {
            val active = stack.top == route
            TopItem(stringResource(label), modifier.semantics { selected = active }
                .background(if (active) Color.White.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(10.dp)), below) {
                if (!active) {
                    val open = { stack.push(route) }
                    stack.beforeTab?.invoke(open) ?: open()
                } else below.requestFocus()
            }
        }
        place(Route.Search, R.string.tab_search, Modifier.focusRequester(menu.enter))
        val places = LocalAppParts.current.topPlaces
        if (places != TopPlaces.FAVORITES) place(Route.Libraries, R.string.tab_library)
        if (places != TopPlaces.LIBRARY) place(Route.Favorites, R.string.tab_favorites)
        place(Route.Settings, R.string.tab_settings)
        Text(clock(ctx, now), style = figures.copy(fontSize = 16.sp * scale, fontWeight = FontWeight.Medium), color = Color.White, modifier = Modifier.padding(start = 14.dp))
    }
}

@Composable
private fun TopItem(text: String, modifier: Modifier, below: FocusRequester, onClick: () -> Unit) {
    val scale = LocalAppParts.current.barScale / 100f
    TextAction(
        text, onClick, modifier.focusProperties { down = below }, height = 40.dp * scale, corner = 10.dp, padding = 14.dp * scale,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp * scale, fontWeight = FontWeight.Medium),
    )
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
