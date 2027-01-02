package com.medram.aurelplayer.player

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the viewer sets while a film runs: four pages of one panel, and the rest behind its icon. */
internal val MENU = listOf(Panel.SUBTITLES to R.string.player_subtitles, Panel.AUDIO to R.string.player_audio, Panel.QUALITY to R.string.player_quality, Panel.SPEED to R.string.player_speed)

/** The pages a panel is one of, and the way to the others. Null where a panel stands alone and has a title instead. */
internal class Tabs(val now: Panel, val shown: List<Panel>, val onOpen: (Panel) -> Unit)

internal val LocalTabs = staticCompositionLocalOf<Tabs?> { null }

@Composable
internal fun speedName(speed: Float): String = if (speed == 1f) stringResource(R.string.player_speed_normal) else "\u2066${if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()}×\u2069"

@Composable
internal fun RowScope.TabRow(tabs: Tabs) {
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        MENU.filter { it.first in tabs.shown }.forEach { (panel, name) ->
            val on = panel == tabs.now
            Box(
                Modifier.heightIn(min = 48.dp).tvFocus().selectable(on, role = Role.Tab) { tabs.onOpen(panel) }.padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(name), color = if (on) Color.White else Muted, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
    IconButton(onClick = { tabs.onOpen(Panel.OPTIONS) }, modifier = Modifier.tvFocus().semantics { selected = tabs.now == Panel.OPTIONS }) {
        Icon(PlayerIcons.Options, stringResource(R.string.player_options), tint = if (tabs.now == Panel.OPTIONS) Color.White else Muted, modifier = Modifier.size(20.dp))
    }
}

/** One choice in the look's own large letters. The one in use grows; what it is stands at the other end. */
@Composable
internal fun BigRow(title: String, detail: String?, selected: Boolean, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val grown by animateFloatAsState(if (selected) 1f else 0f, spring(Spring.DampingRatioNoBouncy, 400f), label = "choice")
    val right = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        Modifier.padding(vertical = 2.dp).fillMaxWidth().heightIn(min = 48.dp).tvFocus(initial = selected).clickable(role = Role.RadioButton, onClick = onClick).semantics { this.selected = selected }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            title,
            Modifier.weight(1f).graphicsLayer {
                scaleX = 0.76f + 0.24f * grown; scaleY = scaleX
                alpha = 0.7f + 0.3f * grown
                transformOrigin = TransformOrigin(if (right) 1f else 0f, 0.5f)
            },
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp, lineHeight = 42.sp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (!detail.isNullOrBlank()) Text(detail, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing?.invoke()
    }
}
