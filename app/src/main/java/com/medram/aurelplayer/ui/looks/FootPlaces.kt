package com.medram.aurelplayer.ui.looks

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.AppParts.TvBar
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.calmSpring
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.update.WithUpdate
import com.medram.aurelplayer.update.moving
import kotlin.math.abs

/** How much of a television's height the places at its foot take while nobody is on them. */
internal val FOOT_WORDS = 48.dp
internal val FOOT_PICTURES = 60.dp

/** [key] is its label, or 0 for the update: a place keeps the focus when that comes in before it. */
private class FootPlace(val key: Int, val name: String, val active: Boolean, val open: () -> Unit)

/** A television's places at its foot, written out: over one white mark that slides to the word in focus, or on pictures of the library that open. */
@Composable
internal fun FootPlaces(stack: BackStack, menu: TvMenu, style: TvBar, modifier: Modifier, onOpen: (Boolean) -> Unit) {
    val classic = LocalLook.current == Look.CLASSIC
    val here = if (classic) stack.tab else stack.top
    val start = remember { classic && !stack.returning && stack.entries.size == 1 }
    @Composable
    fun place(route: Route, label: Int) = FootPlace(label, stringResource(label), here == route) {
        when {
            here == route -> menu.below.requestFocus()
            classic || route == Route.Home -> stack.selectTab(route)
            else -> { val open = { stack.push(route) }; stack.beforeTab?.invoke(open) ?: open() }
        }
    }
    val places = buildList {
        add(place(Route.Home, R.string.tab_home))
        add(place(Route.Search, R.string.tab_search))
        add(place(Route.Libraries, R.string.tab_library))
        if (stack.tab == Route.Favorites) add(place(Route.Favorites, R.string.tab_favorites))
        add(place(Route.Settings, R.string.tab_settings))
    }
    val group = modifier.testTag(if (classic) "rail" else "top-bar").onFocusChanged { menu.open = it.hasFocus; onOpen(it.hasFocus) }
        .focusProperties { up = menu.below }.focusGroup()
    // Inside a title or a list none of them is open; the first one then takes the focus.
    val entry = places.indexOfFirst { it.active }.coerceAtLeast(0)
    WithUpdate(LocalContext.current.app.updater) { notice, open ->
        // One step from the open place, on the side where the row begins.
        if (notice == null) Foot(places, entry, start, menu, style, group) else Foot(listOf(FootPlace(0, notice.short, false, open)) + places, entry + 1, start, menu, style, group)
    }
}

@Composable
private fun Foot(places: List<FootPlace>, entry: Int, start: Boolean, menu: TvMenu, style: TvBar, modifier: Modifier) {
    var key by remember { mutableIntStateOf(places[entry].key) }
    val on = places.indexOfFirst { it.key == key }.coerceAtLeast(0)
    fun item(n: Int) = Modifier.focusProperties { up = menu.below }.then(if (n == entry) Modifier.focusRequester(menu.enter) else Modifier)
        .then(if (places[n].key == 0) Modifier.testTag("update") else Modifier).onFocusChanged { if (it.isFocused) key = places[n].key }
    if (style == TvBar.WORDS) Words(places, on, menu.open, entry, start, modifier, ::item) else Pictures(places, on, menu.open, entry, start, modifier, ::item)
}

@Composable
private fun Words(places: List<FootPlace>, on: Int, open: Boolean, entry: Int, start: Boolean, modifier: Modifier, item: (Int) -> Modifier) {
    // Coming from the page the mark is there at once; it slides only from word to word.
    val at by animateFloatAsState((if (open) on else entry).toFloat(), calmSpring, label = "mark")
    val shown by animateFloatAsState(if (open) 1f else 0f, calmSpring, label = "shown")
    Row(modifier.height(FOOT_WORDS).widthIn(max = 148.dp * places.size).fillMaxWidth().drawBehind {
        val cell = size.width / places.size
        val x = (if (layoutDirection == LayoutDirection.Rtl) places.lastIndex - at else at) * cell
        drawRoundRect(Color.White, Offset(x, 0f), Size(cell, size.height), CornerRadius(6.dp.toPx()), alpha = shown.coerceIn(0f, 1f))
    }) {
        places.forEachIndexed { n, place -> key(place.key) {
            Box(
                Modifier.weight(1f).fillMaxHeight().then(item(n)).tvFocus(initial = start && n == entry, ring = false)
                    .selectable(place.active, remember { MutableInteractionSource() }, indication = null, role = Role.Tab, onClick = place.open).padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                val ink = {
                    val under = (1f - abs(n - at)).coerceIn(0f, 1f) * shown.coerceIn(0f, 1f)
                    lerp(Color.White.copy(alpha = if (place.active) 1f else 0.72f), Ink, under)
                }
                val size = 19.sp
                Text(
                    place.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = size, fontWeight = if (place.active) FontWeight.Bold else FontWeight.Medium),
                    color = ink(), maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(12.sp, size, 1.sp),
                )
            }
        } }
    }
}

@Composable
private fun Pictures(places: List<FootPlace>, on: Int, open: Boolean, entry: Int, start: Boolean, modifier: Modifier, item: (Int) -> Modifier) {
    val pictures = (ScreenCache.get("home")?.value as? Home)?.pictures().orEmpty()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        places.forEachIndexed { n, place -> key(place.key) {
            val chosen = open && n == on
            val wide by animateFloatAsState(if (chosen) 2.2f else 1f, calmSpring, label = "wide")
            val tall by animateDpAsState(if (chosen) 120.dp else if (open) 88.dp else FOOT_PICTURES, androidx.compose.animation.core.spring(calmSpring.dampingRatio, calmSpring.stiffness), label = "tall")
            val light by animateFloatAsState(if (chosen) 0.1f else if (place.active) 0.3f else 0.56f, calmSpring, label = "light")
            Box(
                Modifier.weight(wide.coerceAtLeast(0.1f)).height(tall).clipToBounds().background(Color.White.copy(alpha = 0.1f)).then(item(n)).tvFocus(initial = start && n == entry, ring = false)
                    .selectable(place.active, remember { MutableInteractionSource() }, indication = null, role = Role.Tab, onClick = place.open),
            ) {
                pictures.getOrNull(n % pictures.size.coerceAtLeast(1))?.let {
                    AsyncImage(rememberPicture(it.picture, 640), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = PhotoTop)
                }
                Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = light.coerceIn(0f, 1f)); drawRect(nameShade) })
                Text(
                    place.name, Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 10.dp).graphicsLayer { alpha = if (chosen || place.active) 1f else 0.86f },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (chosen) Box(Modifier.fillMaxSize().border(4.dp, Color.White))
            }
        } }
    }
}

private val nameShade = androidx.compose.ui.graphics.Brush.verticalGradient(0.2f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f))
