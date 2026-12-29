package com.medram.aurelplayer.ui.looks

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import com.medram.aurelplayer.ui.LocalFoot
import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.asPainter
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowRgb565
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The one movement curve of the looks: off at once, then a long settle. */
internal val Settle = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Dark text on a focused control. */
internal val Ink = Color(0xFF111113)

/** Pictures keep their upper part when cropped: faces and skies sit there. */
internal val PhotoTop: Alignment = BiasAlignment(0f, -0.4f)

/** The wide composition: televisions, landscape tablets, open foldables and phones on their side. */
@Composable
internal fun wideLook(): Boolean {
    if (television()) return true
    val c = LocalConfiguration.current
    return c.screenWidthDp > c.screenHeightDp && c.screenWidthDp >= 560
}

/**
 * Draws [content] on a frame at least 960 x 540 dp large whatever the screen reports, so every television shows the same
 * composition. Touch screens never shrink it below 85 %, where the controls would become too small for a finger.
 */
@Composable
internal fun WideFrame(modifier: Modifier = Modifier, content: @Composable BoxScope.(height: Dp) -> Unit) {
    val tv = television()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val fit = min(maxWidth / 960.dp, maxHeight / 540.dp)
        val scale = if (tv) fit.coerceAtLeast(0.3f) else max(fit, 0.85f)
        val base = LocalDensity.current
        val height = maxHeight / scale
        CompositionLocalProvider(LocalDensity provides Density(base.density * scale, base.fontScale.coerceAtMost(1.2f))) {
            content(height)
        }
    }
}

/** The same for an upright screen, laid out for a 390 x 844 dp phone and enlarged a little on tablets. */
@Composable
internal fun TallFrame(modifier: Modifier = Modifier, content: @Composable BoxScope.(height: Dp) -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val scale = min(maxWidth / 390.dp, maxHeight / 760.dp).coerceIn(1f, 1.35f)
        val base = LocalDensity.current
        val height = maxHeight / scale
        CompositionLocalProvider(LocalDensity provides Density(base.density * scale, base.fontScale), LocalFoot provides LocalFoot.current / scale) { content(height) }
    }
}

/** The page's part in a change of pages; null where a page stands alone. */
internal val LocalPageScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** False for a page that is on its way out: it may still draw, but no longer decides what stands behind the pages. */
@Composable
internal fun pageShown(): Boolean = LocalPageScope.current?.let { it.transition.targetState == EnterExitState.Visible } ?: true

/** Moves one element of a page while the pages change; the rest of the page stays. */
@Composable
internal fun Modifier.part(enter: EnterTransition, exit: ExitTransition): Modifier {
    val scope = LocalPageScope.current ?: return this
    return with(scope) { this@part.animateEnterExit(enter, exit) }
}

/** [value], but while it changes quickly (a held arrow key) only once it rests. A single step passes at once. */
@Composable
internal fun <T> rememberSettled(value: T, quietMs: Long = 160): T {
    var shown by remember { mutableStateOf(value) }
    val last = remember { longArrayOf(0L) }
    LaunchedEffect(value) {
        val now = SystemClock.uptimeMillis()
        val busy = now - last[0] < quietMs * 2
        last[0] = now
        if (busy) delay(quietMs)
        shown = value
    }
    return shown
}

private fun Context.lowMemory() = (getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true

/** Width in pixels a full-screen picture is fetched and decoded at. */
private fun Context.pictureWidth(): Int = if (lowMemory() || max(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) < 1600) 1280 else 1920

/** A request for [url] at [width] pixels that finds what [Prefetch] or a [Backdrop] has already decoded, in the same frame. */
@Composable
internal fun rememberPicture(url: String?, width: Int): ImageRequest? {
    val ctx = LocalContext.current
    val address = sized(url, width) ?: return null
    return remember(address) { ImageRequest.Builder(ctx).data(address).memoryCacheKey(address).build() }
}

/**
 * A full-screen picture that changes without a dark moment: the next one is decoded first and then fades in over the last,
 * easing down to rest unless it is [still]. Two pictures are in memory only while the fade runs. [first] is a smaller
 * version that another page has already decoded; it stands in from the first frame. [width] is for pictures that do not
 * fill the screen.
 */
@Composable
internal fun Backdrop(url: String?, modifier: Modifier = Modifier, alignment: Alignment = PhotoTop, fadeMs: Int = 500, still: Boolean = false, first: String? = null, width: Int? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val light = remember(ctx) { still || ctx.lowMemory() }
    var below by remember { mutableStateOf<Painter?>(null) }
    var above by remember { mutableStateOf(first?.let { SingletonImageLoader.get(ctx).memoryCache?.get(MemoryCache.Key(it))?.image?.asPainter(ctx) }) }
    val fade = remember { Animatable(1f) }
    val ease = remember { Animatable(1f) }
    LaunchedEffect(url, width) {
        val next = if (url == null) null else {
            val address = sized(url, width ?: ctx.pictureWidth())
            val request = ImageRequest.Builder(ctx).data(address).memoryCacheKey(address).allowRgb565(light).build()
            (SingletonImageLoader.get(ctx).execute(request) as? SuccessResult)?.image?.asPainter(ctx) ?: return@LaunchedEffect
        }
        below = above
        above = next
        fade.snapTo(0f)
        scope.launch { fade.animateTo(1f, tween(fadeMs, easing = Settle)); below = null }
        if (!light) {
            ease.snapTo(0f)
            scope.launch { ease.animateTo(1f, tween(1100, easing = Settle)) }
        }
    }
    Box(modifier.clipToBounds()) {
        below?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alignment = alignment) }
        above?.let {
            Image(
                it, null, contentScale = ContentScale.Crop, alignment = alignment,
                modifier = Modifier.matchParentSize().graphicsLayer {
                    // One picture, nothing overlaps: blend it directly instead of through a buffer of its own.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = fade.value
                    val z = if (still) 1f else 1.06f - 0.04f * ease.value
                    scaleX = z; scaleY = z
                },
            )
        }
    }
}

/**
 * Fetches what the next step will show. Full-screen pictures reach the disk cache only; smaller ones, [width] pixels wide,
 * and the logos are kept decoded.
 */
@Composable
internal fun Prefetch(items: List<Item>, width: Int? = null) {
    val ctx = LocalContext.current
    LaunchedEffect(items.map { it.id }) {
        delay(if (width != null) 200 else 350)
        val loader = SingletonImageLoader.get(ctx)
        items.forEach { item ->
            item.picture?.let {
                val address = sized(it, width ?: ctx.pictureWidth())
                val request = ImageRequest.Builder(ctx).data(address).memoryCacheKey(address)
                loader.enqueue((if (width != null) request else request.size(64).memoryCachePolicy(CachePolicy.DISABLED)).build())
            }
            item.logoUrl?.let { loader.enqueue(ImageRequest.Builder(ctx).data(it).build()) }
        }
    }
}

/** The widest picture a title has. */
internal val Item.picture: String? get() = backdropUrl ?: thumbUrl ?: posterUrl

/** The title's own logo inside a fixed box, or its name in the look's title face when the library has no logo. */
@Composable
internal fun TitleArt(item: Item, width: Dp, height: Dp, modifier: Modifier = Modifier, align: Alignment = Alignment.BottomCenter, style: TextStyle = MaterialTheme.typography.headlineMedium) {
    val name = item.seriesName ?: item.name
    val logo = item.logoUrl?.takeIf { it.isNotBlank() }
    var written by remember(logo) { mutableStateOf(logo == null) }
    Box(modifier.width(width).height(height), contentAlignment = align) {
        if (written) {
            // A long name is set smaller, so that it fills the logo's box instead of losing its end.
            Text(
                name, style = style.copy(lineHeight = (style.lineHeight.value / style.fontSize.value).em), color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(style.fontSize * 0.55f, style.fontSize, 1.sp),
                textAlign = if (align == Alignment.BottomCenter || align == Alignment.Center) TextAlign.Center else TextAlign.Start,
            )
        } else {
            AsyncImage(logo, name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, alignment = align, onError = { written = true })
        }
    }
}

/**
 * A control that is plain text until the remote reaches it, then a white plate with dark text. On touch screens, where
 * nothing has focus, [solid] marks the main action. While [ready] is false it is dimmed and does nothing.
 */
@Composable
internal fun TextAction(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, height: Dp = 52.dp, corner: Dp = 12.dp,
    solid: Boolean = false, initial: Boolean = false, ready: Boolean = true, padding: Dp = 20.dp, start: Boolean = false,
    style: TextStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
    progress: Float? = null,
) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    val on = focused || (solid && !television())
    val plate by animateColorAsState(if (on) Color.White else Color.White.copy(alpha = if (pressed) 0.2f else if (solid) 0.12f else 0f), tween(200), label = "plate")
    val ink by animateColorAsState(if (on) Ink else Color.White, tween(200), label = "ink")
    Row(
        modifier.height(height).clip(RoundedCornerShape(corner)).background(plate)
            // What is still to be watched lies in the shade, so the button is its own timeline.
            .drawBehind {
                val seen = size.width * (progress ?: return@drawBehind)
                val rtl = layoutDirection == LayoutDirection.Rtl
                if (on) drawRect(Color.Black.copy(alpha = 0.12f), Offset(if (rtl) 0f else seen, 0f), Size(size.width - seen, size.height))
                else drawRect(Color.White.copy(alpha = 0.16f), Offset(if (rtl) size.width - seen else 0f, 0f), Size(seen, size.height))
            }.tvFocus(initial = initial, ring = false)
            // Stays focusable while it is not ready, or the remote would lose its place.
            .clickable(interactionSource = touches, indication = null, role = Role.Button) { if (ready) onClick() }
            .semantics { if (!ready) disabled() }
            .graphicsLayer { alpha = if (ready) 1f else 0.45f }
            .padding(horizontal = padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (start) Arrangement.spacedBy(9.dp) else Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
        Text(text, style = style, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Tap and hold without a ripple over the picture. */
@Composable
internal fun Modifier.combined(onClick: () -> Unit, onHold: (() -> Unit)? = null): Modifier =
    combinedClickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onLongClick = onHold, onClick = onClick)

internal enum class Move { BACK, NEXT, UP, DOWN }

/**
 * Drives a surface that keeps its own position (a strip, a wall, a list) from the arrow keys. Left and right follow the
 * reading direction. OK acts on release, so the page it opens never receives the same press; holding it calls [onHold].
 * When [onMove] returns false the focus is free to leave in that direction. Around ordinary buttons [consumeOk] is false.
 */
@Composable
internal fun Modifier.remote(
    onMove: (Move) -> Boolean, onOk: () -> Unit = {}, onHold: (() -> Unit)? = null, onPlay: (() -> Unit)? = null, consumeOk: Boolean = true,
): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val press = remember { object { var armed = false; var movedAt = 0L } }
    return onKeyEvent { event ->
        val down = event.type == KeyEventType.KeyDown
        val native = event.nativeKeyEvent
        fun move(to: Move): Boolean {
            if (!down) return false
            // A held key repeats faster than the row can follow; keep an even walking pace.
            if (native.repeatCount > 0 && native.eventTime - press.movedAt < 85) return true
            press.movedAt = native.eventTime
            return onMove(to)
        }
        when (event.key) {
            Key.DirectionLeft -> move(if (rtl) Move.NEXT else Move.BACK)
            Key.DirectionRight -> move(if (rtl) Move.BACK else Move.NEXT)
            Key.DirectionUp -> move(Move.UP)
            Key.DirectionDown -> move(Move.DOWN)
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA -> if (!consumeOk) false else {
                if (down) {
                    if (native.repeatCount == 0) press.armed = true
                    else if (press.armed && onHold != null) { press.armed = false; onHold() }
                } else if (press.armed) {
                    press.armed = false
                    onOk()
                }
                true
            }
            Key.Menu -> if (onHold != null) { if (!down) onHold(); true } else false
            Key.MediaPlay, Key.MediaPlayPause -> if (onPlay != null) { if (down && native.repeatCount == 0) onPlay(); true } else false
            else -> false
        }
    }
}
