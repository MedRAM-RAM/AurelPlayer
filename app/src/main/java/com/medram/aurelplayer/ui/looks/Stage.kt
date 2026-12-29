package com.medram.aurelplayer.ui.looks

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.theme.LocalAppParts

/** The height the current row and the next one's name take at the foot of the stage. */
private val ROWS = (Wall.NAME * 2 + Wall.HIGH + 34f).dp

/**
 * Home on a television: the focused title's picture fills the screen, its logo and facts stand over it, and the rows of
 * posters run along the foot. Moving along a row changes the picture, so nothing on the screen is left empty.
 */
@Composable
internal fun StageHome(rows: List<Shelf>, actions: Actions, onHold: (Item) -> Unit) {
    val places = rememberPlaces()
    val focus = remember { FocusRequester() }
    val menu = LocalNavigation.current
    val row = rememberWallRow(rows, places)
    val scene = LocalScene.current
    val words = timeWords()
    val shown = pageShown()
    val index = rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0)
    val shelf = rows[index]
    val slots = shelf.slots()
    val ids = slots.map { it.id }
    val at = places.index(shelf.key, ids)
    val slot = slots.getOrNull(at)
    // While an arrow is held down the picture waits for the focus to rest.
    val resting = rememberSettled(slot, 140)
    val line = slot?.line(words).orEmpty()
    if (shown) SideEffect { scene.show(resting?.item ?: scene.item, line, picture = resting?.wide) }
    if (shown) {
        val behind = @Composable { StageBackdrop(resting) }
        SideEffect { scene.behind = behind }
    }
    Prefetch(listOf(at + 1, at - 1, at + 2).mapNotNull { slots.getOrNull(it)?.item }, width = 1280)
    WideFrame { height ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth
            StageWords(slot, line, Modifier.padding(start = Wall.START.dp, top = (height - ROWS - 196.dp).coerceAtLeast(16.dp)).width(470.dp))
            Box(Modifier.align(Alignment.BottomStart).height(ROWS)) {
                WallRows(rows, places, row, focus, width, actions::openSlot, onHold, actions::start, menu = menu)
            }
        }
    }
}

/** The title's logo, its facts and the start of its story. */
@Composable
private fun StageWords(slot: Slot?, line: String, modifier: Modifier) {
    val living = LocalAppParts.current.living
    Crossfade(slot, modifier.height(196.dp), animationSpec = tween(if (living) 220 else 0), label = "words") { own ->
        if (own == null) return@Crossfade
        val item = own.item
        Column {
            if (item != null) TitleArt(item, 380.dp, 104.dp, align = Alignment.BottomStart, style = MaterialTheme.typography.displaySmall)
            else Text(own.title(), Modifier.height(104.dp), style = MaterialTheme.typography.displaySmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (own == slot) line else own.line(timeWords()), Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, textDirection = TextDirection.Content),
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            item?.overview?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp, textDirection = TextDirection.Content),
                    color = Color.White.copy(alpha = 0.82f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The picture across the whole screen, coming up through the last one, with the page's own colour rising from the foot. */
@Composable
private fun StageBackdrop(slot: Slot?) {
    val scene = LocalScene.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val living = LocalAppParts.current.living
    Crossfade(slot, Modifier.fillMaxSize(), animationSpec = tween(if (living) 420 else 0), label = "backdrop") { own ->
        if (own == null) return@Crossfade
        // A slow drift inwards: the picture is never quite still, and never moves enough to be watched.
        val close = remember(own.id) { Animatable(if (living) 1.06f else 1f) }
        LaunchedEffect(own.id) { close.animateTo(1f, tween(1400, easing = LinearOutSlowInEasing)) }
        AsyncImage(
            rememberPicture(own.wide, 1280), null, Modifier.fillMaxSize().absent(own.item).graphicsLayer { scaleX = close.value; scaleY = close.value },
            contentScale = ContentScale.Crop, alignment = PhotoTop,
        )
    }
    Box(Modifier.fillMaxSize().drawBehind {
        val g = scene.color()
        val from = if (rtl) size.width else 0f
        drawRect(Brush.horizontalGradient(0.04f to g.copy(alpha = 0.94f), 0.34f to g.copy(alpha = 0.66f), 0.62f to g.copy(alpha = 0f), startX = from, endX = size.width - from))
        drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.18f to Color.Transparent, 0.4f to g.copy(alpha = 0f), 0.62f to g.copy(alpha = 0.86f), 0.82f to g))
    })
}
