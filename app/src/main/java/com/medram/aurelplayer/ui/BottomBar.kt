package com.medram.aurelplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.AppParts.Bar
import com.medram.aurelplayer.core.AppParts.BarGround
import com.medram.aurelplayer.core.AppParts.Mark
import com.medram.aurelplayer.core.AppParts.Names
import com.medram.aurelplayer.core.AppParts.Places
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.PlayerParts.Size
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.LocalAppParts

/** The pieces of the bar as they are drawn: what was not chosen goes along with the design. */
internal fun AppParts.names(look: Look): Names = barNames ?: if (look == Look.CLASSIC) Names.ALL else Names.NONE

internal fun AppParts.places(look: Look): Places = places ?: if (look == Look.CLASSIC) Places.FAVORITES else Places.LIBRARY

internal fun AppParts.under(): BarGround = barGround ?: if (bar == Bar.EDGE) BarGround.PAGE else BarGround.RAISED

/** The app's places at the foot of an upright screen. [page] is the colour of the page above it. */
@Composable
internal fun BottomBar(stack: BackStack, page: () -> Color) {
    val parts = LocalAppParts.current
    val look = LocalLook.current
    val edge = parts.bar == Bar.EDGE
    val under = parts.under()
    val ground = when (under) { BarGround.PAGE -> null; BarGround.RAISED -> Aurel.card2; BarGround.WHITE -> Color.White }
    val tall = when (parts.barSize) { Size.SMALL -> 52.dp; Size.MEDIUM -> 60.dp; Size.LARGE -> 70.dp }
    val between = parts.places(look)
    val count = if (between == Places.BOTH) 5 else 4
    val shape = RoundedCornerShape(if (parts.barRound) tall / 2 else 14.dp)
    Column(
        Modifier.fillMaxWidth().drawBehind { drawRect(ground.takeIf { edge } ?: page()) }.windowInsetsPadding(WindowInsets.navigationBars),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (edge && look == Look.CLASSIC) Box(Modifier.fillMaxWidth().height(1.dp).background(Aurel.line))
        Row(
            (if (edge) Modifier.fillMaxWidth().padding(horizontal = if (look == Look.CLASSIC) 0.dp else 16.dp)
            else Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp).widthIn(max = if (parts.bar == Bar.FLOAT) Dp.Unspecified else 66.dp * count + 16.dp).fillMaxWidth()
                .clip(shape).then(if (ground != null) Modifier.background(ground) else Modifier.border(1.5.dp, Aurel.line2, shape)).padding(horizontal = 8.dp)).height(tall).testTag("bar"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable
            fun item(route: Route, own: ImageVector, classic: ImageVector, label: Int) =
                Place(stack, route, if (look == Look.CLASSIC) classic else own, label, parts, look, dark = under == BarGround.WHITE, modifier = Modifier.weight(1f))
            item(Route.Home, PlayerIcons.Home, AurelIcons.Home, R.string.tab_home)
            item(Route.Search, PlayerIcons.Search, AurelIcons.Search, R.string.tab_search)
            if (between != Places.FAVORITES) item(Route.Libraries, PlayerIcons.Shelves, AurelIcons.Library, R.string.tab_library)
            if (between != Places.LIBRARY) item(Route.Favorites, PlayerIcons.Heart, AurelIcons.Favorite, R.string.tab_favorites)
            item(Route.Settings, PlayerIcons.Options, AurelIcons.Settings, R.string.tab_settings)
        }
    }
}

/** One place. Tapping the open one goes back to its top. */
@Composable
private fun Place(stack: BackStack, route: Route, icon: ImageVector, label: Int, parts: AppParts, look: Look, dark: Boolean, modifier: Modifier) {
    val open = stack.tab == route
    val ink = if (dark) Color.Black else Color.White
    val tint by animateColorAsState(if (open) ink else ink.copy(alpha = if (dark) 0.6f else 0.62f), tween(200), label = "place")
    val name = stringResource(label)
    val names = parts.names(look)
    val named = names == Names.ALL || names == Names.OPEN && open
    Box(
        modifier.fillMaxHeight().selectable(open, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) {
            if (open) { while (stack.pop()) Unit } else stack.selectTab(route)
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            (if (parts.barMark == Mark.FILL) Modifier.clip(RoundedCornerShape(50)).background(if (open) ink.copy(alpha = 0.14f) else Color.Transparent) else Modifier)
                .padding(horizontal = if (parts.barMark == Mark.FILL) (if (named) 5.dp else 12.dp) else 0.dp, vertical = if (parts.barMark == Mark.FILL) 5.dp else 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, if (named) null else name, tint = tint, modifier = Modifier.size(when (parts.barSize) { Size.SMALL -> 22.dp; Size.MEDIUM -> 25.dp; Size.LARGE -> 29.dp }))
            if (named) Text(
                name, Modifier.padding(top = 2.dp), color = tint, style = if (parts.barSize == Size.LARGE) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                fontWeight = if (open) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                // Five names side by side have little room, less still in large letters.
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = (if (parts.barSize == Size.LARGE) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall).fontSize, stepSize = 0.5.sp),
            )
        }
        val sign = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
        if (open && parts.barMark == Mark.DOT) Spacer(sign.size(5.dp).background(ink, RoundedCornerShape(50)))
        if (open && parts.barMark == Mark.LINE) Spacer(sign.size(24.dp, 3.dp).background(ink, RoundedCornerShape(50)))
    }
}
