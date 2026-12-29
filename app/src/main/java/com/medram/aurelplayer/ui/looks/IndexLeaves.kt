package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Item
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Decoded width of the large pictures: sharp enough behind a gradient, and three of them fit a small device. */
private const val WIDE = 1280

/** One picture that is fetched small enough to stay decoded while its neighbours come and go. */
@Composable
private fun Shot(url: String?, item: Item?, modifier: Modifier, width: Int = WIDE, alignment: Alignment = PhotoTop) =
    AsyncImage(rememberPicture(url, width), null, modifier.absent(item), contentScale = ContentScale.Crop, alignment = alignment)

/**
 * How names stand below each other: the current one [top] from the upper edge, the others [pitch] apart, and [room] below the
 * current one for what is said about it. Away from the current place a name is [rest] as large. So many names are seen
 * [above] it and [below] it.
 */
internal class Gear(val top: Float, val pitch: Float, val room: Float, val rest: Float, val above: Float, val below: Float) {
    fun y(d: Float) = top + d * pitch + d.coerceIn(0f, 1f) * room
    fun scale(d: Float) = 1f - (1f - rest) * min(1f, abs(d))
    fun seen(d: Float) = (1f - max(0f, max(-d - above, d - below)) * 1.6f).coerceIn(0f, 1f)
}

/** The names of a leaf in their [gear]. [face] draws a name and [about] what is said below the current one. */
@Composable
private fun Names(leaf: Leaf, gear: Gear, start: Float, width: Float, line: Float, face: @Composable (Slot, () -> Float) -> Unit, about: @Composable (Slot) -> Unit) {
    val reel = leaf.reel
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    for (n in reel.window(leaf.slots.size, 3, 8)) {
        val slot = leaf.slots[n]
        val name = slot.title()
        key(slot.id) {
            Box(
                Modifier.padding(start = start.dp).size(width.dp, line.dp).graphicsLayer {
                    val d = n - reel.at
                    translationY = gear.y(d).dp.toPx()
                    alpha = gear.seen(d)
                }.focusProperties { canFocus = false }.combined({ leaf.onTap(n) }) { leaf.onHold(n) }.semantics { contentDescription = name },
            ) {
                Box(Modifier.graphicsLayer {
                    val z = gear.scale(n - reel.at)
                    scaleX = z; scaleY = z
                    transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
                }) { face(slot) { reel.nearness(n) } }
                // Below the name and outside its button, so a long story does not make the button larger.
                if (abs(n - reel.near) <= 1) Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset(y = (line + 4).dp).width(width.dp).graphicsLayer { alpha = (1f - (n - reel.at).let(::abs) * 2.2f).coerceAtLeast(0f) }) { about(slot) }
            }
        }
    }
}

@Composable
private fun Fact(text: String, size: Int, line: Int, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Medium, lines: Int = 1) = Text(
    // On the whole width: measured to fit exactly, a line with isolated parts loses its last letters.
    text, modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge.copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, textDirection = TextDirection.Content),
    textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
    color = Color.White, maxLines = lines, overflow = TextOverflow.Ellipsis,
)

/** How much was watched, as a thin line on the page's ground. */
@Composable
private fun Seen(progress: Float?, width: Int, top: Int) {
    if (progress != null) Box(Modifier.padding(top = top.dp).size(width.dp, 3.dp).drawBehind {
        drawRect(Color.White, alpha = 0.3f)
        val done = size.width * progress
        drawRect(Color.White, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - done else 0f, 0f), Size(done, size.height))
    })
}

private val Slot.story: String? get() = item?.overview?.takeIf { it.isNotBlank() }

// ---- Logos: one large picture, and the titles' logos rolling over it.

/** The pictures behind the logos, on the whole screen: the next one comes over the last as the reel turns. */
@Composable
internal fun LogoPictures(leaf: Leaf, list: Int, wide: Boolean) {
    val scene = LocalScene.current
    val reel = leaf.reel
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val living = com.medram.aurelplayer.ui.theme.LocalAppParts.current.living
    androidx.compose.animation.Crossfade(list, animationSpec = androidx.compose.animation.core.tween(420), label = "pictures") { shown ->
        // The one that leaves keeps the leaf it had.
        val held = remember(shown) { arrayOf(leaf) }
        if (shown == list) held[0] = leaf
        val own = held[0]
        Box(Modifier.fillMaxSize().clipToBounds()) {
            for (n in own.reel.window(own.slots.size, 1, 2)) {
                val slot = own.slots[n]
                key(slot.id) {
                    Shot(slot.wide, slot.item, Modifier.align(Alignment.TopStart).fillMaxWidth().fillMaxHeight(if (wide) 1f else 0.6f).graphicsLayer {
                        val d = n - own.reel.at
                        val k = own.reel.near
                        alpha = if (n == k) 1f else if (n == k + 1) (1f + own.reel.at - n).coerceIn(0f, 1f) else 0f
                        if (living) translationY = d * 26.dp.toPx()
                        val z = if (wide) 1.2f else 1.08f
                        scaleX = z; scaleY = z
                        // Clear of the names, which stand at the start side.
                        if (wide) translationX = size.width * 0.094f * if (rtl) -1 else 1
                    })
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().drawBehind {
        val g = scene.color()
        if (wide) {
            val from = if (rtl) size.width else 0f
            drawRect(Brush.horizontalGradient(0.08f to g, 0.36f to g.copy(alpha = 0.8f), 0.68f to g.copy(alpha = 0f), startX = from, endX = size.width - from))
            drawRect(Brush.verticalGradient(0.72f to g.copy(alpha = 0f), 1f to g.copy(alpha = 0.92f)))
        } else {
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.16f to Color.Transparent))
            drawRect(Brush.verticalGradient(0.26f to g.copy(alpha = 0f), 0.46f to g.copy(alpha = 0.72f), 0.58f to g))
        }
    })
}

@Composable
internal fun LogosLeaf(leaf: Leaf, w: Float, h: Float, wide: Boolean) {
    val words = timeWords()
    val gear = if (wide) Gear(h * 0.32f, 78f, 104f, 0.5f, 1f, 2.2f) else Gear(h * 0.5f, 78f, 66f, 0.58f, 0f, 3f)
    val side = if (wide) 48f else 24f
    val width = if (wide) 400f else w - 48f
    Names(leaf, gear, side, width, if (wide) 104f else 88f, { slot, lit ->
        if (wide) Sign(slot, 360.dp, 104.dp, 76f, lit = lit) else Sign(slot, (w - 48f).coerceAtMost(300f).dp, 88.dp, 60f, lit = lit)
    }) { slot ->
        Column {
            Fact(slot.line(words).wholeFacts(), if (wide) 18 else 15, if (wide) 28 else 24)
            val story = slot.story
            if (wide && story != null) Fact(story, 17, 28, weight = FontWeight.Normal, lines = 2)
            else if (!wide) Seen(slot.item?.progress, 200, 9)
        }
    }
}

// ---- Slices: every title is a strip of its own picture, and the current one is open.

/** Strips in a row [view] long: one open and the others shut, the sum always the same. A few of them share the whole length. */
internal class Slices(val view: Float, open: Float, shut: Float, val gap: Float, val count: Int) {
    val shut = if (count < 2) 0f else max(shut, (view - open - gap * (count - 1)) / (count - 1))
    val open = if (count < 2) view else open
    private val total = this.shut * (count - 1) + this.open + gap * (count - 1)

    fun long(n: Int, at: Float) = shut + (open - shut) * (1f - min(1f, abs(n - at)))
    private fun before(n: Int, at: Float) = n * (shut + gap) + (open - shut) * (n - at).coerceIn(0f, 1f)

    /** Where the strip [n] begins. The current one has one shut before it, and neither end leaves a gap. */
    fun from(n: Int, at: Float): Float {
        val k = at.toInt().coerceIn(0, count - 1)
        val here = before(k, at) + (long(k, at) + gap) * (at - k)
        return before(n, at) + (min(1f, at) * (shut + gap) - here).coerceIn(min(0f, view - total), 0f)
    }
}

/** Leaves [long] of a strip's own room to be seen, from its start or its upper edge. */
private class Cut(private val long: Float, private val across: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val px = with(density) { long.dp.toPx() }
        if (!across) return Outline.Rectangle(Rect(0f, 0f, size.width, px))
        return Outline.Rectangle(if (layoutDirection == LayoutDirection.Rtl) Rect(size.width - px, 0f, size.width, size.height) else Rect(0f, 0f, px, size.height))
    }
}

private val sliceFoot = Brush.verticalGradient(0.42f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.84f))

@Composable
internal fun SlicesLeaf(leaf: Leaf, w: Float, h: Float, wide: Boolean, top: androidx.compose.ui.unit.Dp) {
    val reel = leaf.reel
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val words = timeWords()
    val count = leaf.slots.size
    val slices = remember(w, h, wide, count) { if (wide) Slices(w, w * 0.5625f, 62f, 4f, count) else Slices(h, min(352f, h * 0.54f), 84f, 3f, count) }
    val open = slices.open
    // The picture is laid out once and only moved behind its strip.
    val pictureW = if (wide) max(h * 16 / 9, open) else w
    val pictureH = if (wide) h else max(open * 1.08f, w * 9 / 16)
    Box(Modifier.padding(top = top).size(w.dp, h.dp).clipToBounds()) {
        for (n in reel.window(count, 2, (slices.view / (slices.shut + slices.gap)).toInt().coerceAtMost(16) + 1)) {
            val slot = leaf.slots[n]
            val name = slot.title()
            key(slot.id) {
                Box(
                    Modifier.then(if (wide) Modifier.size(open.dp, h.dp) else Modifier.size(w.dp, open.dp)).graphicsLayer {
                        val from = slices.from(n, reel.at).dp.toPx()
                        if (wide) translationX = if (rtl) -from else from else translationY = from
                        clip = true
                        shape = Cut(slices.long(n, reel.at), wide)
                    }.drawWithContent {
                        drawRect(Color.Black, alpha = 0.3f)
                        drawContent()
                    }.focusProperties { canFocus = false }.combined({ leaf.onTap(n) }) { leaf.onHold(n) }.semantics { contentDescription = name },
                ) {
                    Shot(slot.wide, slot.item, Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(pictureW.dp, pictureH.dp).graphicsLayer {
                        val long = slices.long(n, reel.at)
                        // The faces stay in the middle of the strip as far as the picture reaches.
                        if (wide) translationX = (long / 2 - pictureW / 2).coerceIn(long - pictureW, 0f).dp.toPx() * if (rtl) -1 else 1
                        else translationY = (long / 2 - pictureH * 0.36f).coerceIn(long - pictureH, 0f).dp.toPx()
                    })
                    Box(Modifier.fillMaxSize().graphicsLayer { if (!wide) translationY = (slices.long(n, reel.at) - open).dp.toPx() }.drawBehind {
                        val on = reel.nearness(n)
                        if (on < 1f) drawRect(Color.Black, Offset(-size.width, -size.height), Size(size.width * 3, size.height * 3), alpha = 0.42f * (1f - on))
                        if (on > 0f) drawRect(sliceFoot, alpha = on)
                    })
                    // The foot of the strip goes with its lower edge.
                    Box(Modifier.fillMaxSize().graphicsLayer { if (!wide) translationY = (slices.long(n, reel.at) - open).dp.toPx() }) {
                        val side = if (wide) 36f else 24f
                        if (wide) Column(Modifier.align(Alignment.BottomStart).padding(start = side.dp, bottom = 30.dp).width((open - 72f).coerceAtMost(500f).dp).graphicsLayer { alpha = (reel.nearness(n) * 2.4f - 1.4f).coerceAtLeast(0f) }) {
                            Sign(slot, 380.dp, 104.dp, 76f)
                            Fact(slot.line(words).wholeFacts(), 18, 28, Modifier.padding(top = 10.dp), FontWeight.SemiBold)
                            slot.story?.let { Fact(it, 17, 28, weight = FontWeight.Normal, lines = 2) }
                        } else {
                            Box(Modifier.align(Alignment.BottomStart).padding(start = side.dp, bottom = 2.dp).graphicsLayer {
                                val on = reel.nearness(n)
                                val z = 0.62f + 0.38f * on
                                scaleX = z; scaleY = z
                                translationY = -(slices.shut / 2 - 42f + (48f - slices.shut / 2 + 42f) * on).dp.toPx()
                                transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
                            }) { Sign(slot, (w - 48f).coerceAtMost(260f).dp, 80.dp, 56f) }
                            Fact(slot.line(words).wholeFacts(), 15, 24, Modifier.align(Alignment.BottomStart).padding(horizontal = side.dp, vertical = 18.dp).graphicsLayer { alpha = (reel.nearness(n) * 2f - 1f).coerceAtLeast(0f) })
                        }
                        val done = slot.item?.progress
                        if (done != null) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).drawBehind {
                            val room = if (wide) slices.long(n, reel.at).dp.toPx() else size.width
                            drawRect(Color.White, Offset(if (rtl) size.width - room * done else 0f, 0f), Size(room * done, size.height))
                        })
                    }
                }
            }
        }
    }
}

// ---- Reels: the pictures and the names turn together, the pictures four times as fast.

@Composable
internal fun ReelsLeaf(leaf: Leaf, w: Float, h: Float, wide: Boolean) {
    val reel = leaf.reel
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val words = timeWords()
    val names = if (wide) (w * 0.31f).coerceIn(240f, 330f) else w * 0.5f - 22f
    val pictureW = if (wide) w - names - 48f - 24f else w * 0.47f
    val pictureH = if (wide) min(h * 0.8f, pictureW * 0.7f) else pictureW * 1.5f
    val top = if (wide) (h - pictureH) / 2 else h * 0.18f
    val gap = if (wide) 4f else 14f
    // The bar of a television stands on the ground alone, so everything ends above it.
    Box(Modifier.fillMaxSize().then(if (wide) Modifier.clipToBounds() else Modifier)) {
    for (n in reel.window(leaf.slots.size, 2, 3)) {
        val slot = leaf.slots[n]
        key(slot.id) {
            Shot(
                if (wide) slot.wide else slot.item?.posterUrl ?: slot.wide, slot.item, width = if (wide) WIDE else 600,
                modifier = Modifier.align(Alignment.TopEnd).requiredSize(pictureW.dp, pictureH.dp).graphicsLayer {
                    val d = n - reel.at
                    val away = min(1f, abs(d))
                    translationY = (top + d * (pictureH + gap)).dp.toPx()
                    alpha = 1f - 0.5f * away
                    if (!wide) { val z = 1f - 0.1f * away; scaleX = z; scaleY = z; transformOrigin = TransformOrigin(if (rtl) 0f else 1f, 0.5f) }
                },
            )
        }
    }
    val gear = if (wide) Gear(h * 0.33f, 62f, 78f, 0.68f, 1.4f, 9f) else Gear(top + 6f, 58f, 172f, 0.76f, 0.9f, 9f)
    Names(leaf, gear, if (wide) 48f else 22f, names, if (wide) 86f else 64f, { slot, lit ->
        val scene = LocalScene.current
        Box(Modifier.height(if (wide) 86.dp else 64.dp), contentAlignment = Alignment.CenterStart) {
            FitTitle(slot.title(), if (wide) 68f else 50f, names.dp) { mix(scene.color(), 0.62f + 0.38f * lit()) }
        }
    }) { slot ->
        Column {
            Fact(slot.line(words).wholeFacts(), if (wide) 18 else 14, if (wide) 28 else 23, weight = FontWeight.SemiBold, lines = 2)
            if (!wide) {
                Seen(slot.item?.progress, 120, 8)
                slot.story?.let { Fact(it, 14, 24, Modifier.padding(top = 10.dp), FontWeight.Normal, 4) }
            }
        }
    }
    }
}

/** White, [much] of it, on [ground]. Mixed instead of transparent: the joined letters of this face overlap, and that would show. */
private fun mix(ground: Color, much: Float) = androidx.compose.ui.graphics.lerp(ground, Color.White, much)
