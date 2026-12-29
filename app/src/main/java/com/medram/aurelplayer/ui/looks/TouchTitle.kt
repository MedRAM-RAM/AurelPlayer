package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.DetailBack
import com.medram.aurelplayer.ui.screens.KeepChoice
import com.medram.aurelplayer.ui.screens.LibraryIcons
import com.medram.aurelplayer.ui.screens.TitlePage
import com.medram.aurelplayer.ui.screens.TitleToggleState
import com.medram.aurelplayer.ui.screens.titleSections
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.launch

/**
 * How a title page for fingers is set: the colour it stands on, how much of the screen its picture takes, and where its
 * text starts. A [written] title has its name in large letters below a sharp-edged picture instead of the logo on it.
 * [from] is the picture's share of the page this one grows out of.
 * with [blur] the page stands on its picture out of focus.
 */
internal class TitleStyle(val ground: Color, val cover: Float = 0.58f, val start: Boolean = false, val written: Boolean = false, val from: Float? = null, val blur: Boolean = false)

/**
 * What a title page for fingers tells: the title with its pictures and its story, the line of facts, the [small] ones under
 * it, what can be done, and the lists below. [target] is the title whose end some looks tell the time of.
 */
internal class TitleFace(
    val item: Item, val facts: String, val small: List<String>, val target: Item? = null,
    val choices: @Composable (start: Boolean, Modifier) -> Unit,
    val sections: LazyListScope.(wide: Boolean) -> Unit,
)

private val coverTop = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.2f to Color.Transparent)

/** A title for fingers: its picture and logo as on the page it came from, then everything else on one scrolling page. */
@Composable
internal fun TouchTitle(page: TitlePage, actions: Actions, onBack: () -> Unit, style: TitleStyle) {
    val tech = page.item.tech ?: page.target?.tech
    val small = listOfNotNull(fileFacts(page.item, tech, subtitles = false).ifEmpty { null }, subtitleFacts(tech))
    val face = TitleFace(
        page.item, facts(page.item, timeWords()), small, page.target,
        choices = { start, modifier -> TouchChoices(page, actions, start, modifier.then(if (wideLook()) Modifier.width(330.dp) else Modifier.widthIn(max = 420.dp))) },
        sections = { wide -> titleSections(page, actions, wide) },
    )
    TouchTitle(face, onBack, style)
}

@Composable
internal fun TouchTitle(face: TitleFace, onBack: () -> Unit, style: TitleStyle) {
    if (wideLook()) {
        TouchTitleWide(face, onBack, style)
        return
    }
    val opening = if (style.from != null) pageOpening() else null
    val open = { opening?.value ?: 1f }
    TallFrame(Modifier.drawBehind { drawRect(style.ground, alpha = (open() * 2.5f).coerceAtMost(1f)) }) { height ->
        val list = rememberLazyListState()
        val cover = height * style.cover
        if (style.blur) BlurGround(LocalScene.current, Modifier.windowSized().graphicsLayer { alpha = (open() * 2.5f).coerceAtMost(1f) }, face.item.picture)
        Cover(face.item, cover, list, style, open)
        LazyColumn(
            Modifier.fillMaxSize().graphicsLayer { alpha = ((open() - 0.2f) / 0.6f).coerceIn(0f, 1f); translationY = (1f - open()) * 30.dp.toPx() },
            state = list, contentPadding = PaddingValues(bottom = 32.dp + LocalFoot.current),
        ) {
            item(key = "cover") {
                Box(Modifier.fillMaxWidth().height(cover)) {
                    if (style.written) Unit
                    else if (style.start) TitleArt(face.item, 260.dp, 100.dp, Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 6.dp), align = Alignment.BottomStart, style = MaterialTheme.typography.headlineLarge)
                    else TitleArt(face.item, 280.dp, 108.dp, Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
                }
            }
            item(key = "about") { About(face, style) }
            face.sections(this, false)
        }
        // Once the picture has left, the text goes out under a shade instead of running through the back arrow.
        val shade = remember(style.ground) { Brush.verticalGradient(0.6f to style.ground, 1f to style.ground.copy(alpha = 0f)) }
        Box(
            Modifier.fillMaxWidth().drawBehind {
                val gone = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / cover.toPx() - 0.6f) / 0.3f
                if (gone > 0f) drawRect(shade, alpha = gone.coerceAtMost(1f))
            }.windowInsetsPadding(WindowInsets.statusBars).height(72.dp),
        )
        Box(Modifier.graphicsLayer { alpha = open() }) { DetailBack(onBack) }
    }
}

/** The picture under the page's first item. It leaves with it, a little slower than the text, and is cut where the item ends. */

@Composable
private fun Cover(item: Item, height: Dp, list: LazyListState, style: TitleStyle, open: () -> Float) {
    val foot = remember(style) { if (style.written) null else Brush.verticalGradient(0.42f to Color.Transparent, 0.8f to style.ground.copy(alpha = 0.72f), 1f to style.ground) }
    fun small() = lerp((style.from ?: style.cover) / style.cover, 1f, open())
    Box(
        Modifier.fillMaxWidth().height(height).graphicsLayer {
            val gone = if (list.firstVisibleItemIndex > 0) size.height else list.firstVisibleItemScrollOffset.toFloat()
            translationY = -gone
            alpha = if (gone >= size.height) 0f else 1f
            clip = true
            shape = UpperPart(small())
        },
    ) {
        val picture = Modifier.fillMaxSize().graphicsLayer {
            if (list.firstVisibleItemIndex == 0) translationY = list.firstVisibleItemScrollOffset * 0.35f
            transformOrigin = TransformOrigin(0.5f, 0f)
            scaleX = small(); scaleY = small()
        }
        val alignment = if (item.backdropUrl != null) Alignment.Center else PhotoTop
        // The picture of the page below is already decoded, so this one starts from it.
        if (style.from != null) Backdrop(item.picture, picture.requiredWidthIn(min = height * 16 / 9), alignment, still = true, first = shownPicture(item.picture))
        else AsyncImage(sized(item.picture, 1920), null, picture, contentScale = ContentScale.Crop, alignment = alignment)
        Box(Modifier.fillMaxSize().drawBehind { drawRect(coverTop); foot?.let(::drawRect) })
    }
}

/** The upper [part] of a box, across its whole width. */
private class UpperPart(private val part: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Rectangle(Rect(0f, 0f, size.width, size.height * part))
}

@Composable
private fun About(face: TitleFace, style: TitleStyle) {
    val start = style.start
    val item = face.item
    val align = if (start) TextAlign.Start else TextAlign.Center
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = if (start) Alignment.Start else Alignment.CenterHorizontally) {
        if (style.written) FitTitle(item.name, 58f, 342.dp, Modifier.padding(top = 16.dp))
        Line(face.facts, Modifier.padding(top = if (style.written) 2.dp else 10.dp), align)
        SmallLines(face.small, align)
        face.choices(start, Modifier.padding(top = 18.dp))
        item.overview?.takeIf { it.isNotBlank() }?.let { Story(it, align = align) }
    }
}

/** The primary action keeps the reading edge. Starting over belongs beside Resume. */
@Composable
internal fun TouchChoices(page: TitlePage, actions: Actions, start: Boolean, modifier: Modifier, pinned: Boolean = false) {
    val target = page.target
    val resume = target?.takeIf { !pinned && page.resumable }
    val shape = RoundedCornerShape(if (start) 12.dp else 18.dp)
    Column(modifier, horizontalAlignment = if (start) Alignment.Start else Alignment.CenterHorizontally) {
        if (!pinned && (page.item.isPlayable || page.item.kind == ItemKind.SERIES || page.inside != null)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextAction(
                    playLabel(page.item, target), { page.play(actions) }, Modifier.weight(1f),
                    icon = PlayerIcons.Play, padding = 10.dp, corner = if (start) 12.dp else 18.dp,
                    solid = true, ready = target != null, style = MaterialTheme.typography.titleMedium,
                )
                if (resume != null) {
                    IconButton(
                        onClick = { actions.play(resume, true) },
                        modifier = Modifier.size(52.dp).background(Aurel.line, shape).border(1.dp, Aurel.line2, shape),
                    ) {
                        Icon(PlayerIcons.Reset, stringResource(R.string.play_from_start), tint = Aurel.text, modifier = Modifier.size(23.dp))
                    }
                }
            }
        }
        resume?.progress?.let {
            Box(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(2.dp))) { Watched(it, height = 3.dp) }
        }
        Row(Modifier.padding(top = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val part = Modifier.weight(1f)
            PhoneChoice(if (page.favorite.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, stringResource(R.string.favorite), part, page.favorite)
            PhoneChoice(if (page.watched.checked) PlayerIcons.Check else PlayerIcons.Eye, stringResource(R.string.choice_watched), part, page.watched)
            KeepChoice(page) { icon, name, onClick -> PhoneChoice(icon, name, part, onClick = onClick) }
            PhoneChoice(LibraryIcons.More, stringResource(R.string.more), part) { page.menu.value = true }
        }
    }
}

@Composable
private fun SmallLines(all: List<String>, align: TextAlign) {
    all.forEach {
        Text(it, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 21.sp), color = Color.White.copy(alpha = 0.66f), textAlign = align)
    }
}

/** The same on a screen wider than tall: the picture fills the first screen with the words at its start side, the lists follow below. */
@Composable
private fun TouchTitleWide(face: TitleFace, onBack: () -> Unit, style: TitleStyle) {
    val tv = television()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ground = style.ground
    val foot = remember(ground) { Brush.verticalGradient(0.7f to Color.Transparent, 1f to ground) }
    WideFrame(Modifier.background(ground)) { height ->
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        // Coming back up to the buttons, the remote sees the whole picture again and not only their lines.
        val top = if (tv) Modifier.onFocusChanged { if (it.hasFocus && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) scope.launch { list.animateScrollToItem(0) } } else Modifier
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp + LocalFoot.current)) {
            item(key = "cover") {
                Box(Modifier.fillMaxWidth().height(height).clipToBounds()) {
                    AsyncImage(
                        sized(face.item.picture, 1920), null, contentScale = ContentScale.Crop, alignment = PhotoTop,
                        modifier = Modifier.fillMaxSize().graphicsLayer { if (list.firstVisibleItemIndex == 0) translationY = list.firstVisibleItemScrollOffset * 0.35f },
                    )
                    Box(Modifier.fillMaxSize().drawBehind { drawRect(sideShade(ground, size.width, rtl)); drawRect(foot) })
                    Column(Modifier.align(Alignment.CenterStart).padding(start = 48.dp).width(400.dp).then(top)) {
                        TitleArt(face.item, 300.dp, 100.dp, align = Alignment.BottomStart, style = MaterialTheme.typography.displaySmall)
                        Line(face.facts, Modifier.padding(top = 18.dp), TextAlign.Start)
                        SmallLines(face.small, TextAlign.Start)
                        // A phone on its side has little height to spare. The whole story opens over a television's page.
                        if (tv) Synopsis(face.item.overview, Modifier.padding(top = 8.dp), TextAlign.Start, size = 15, inset = 0.dp, lines = 4)
                        else face.item.overview?.takeIf { it.isNotBlank() }?.let { Story(it, lines = if (height < 480.dp) 2 else 4) }
                        face.choices(true, Modifier.padding(top = 14.dp))
                    }
                }
            }
            face.sections(this, true)
        }
        if (!tv) DetailBack(onBack)
    }
}

/** Darkens the start side of a picture for the words on it. */
internal fun sideShade(ground: Color, width: Float, rtl: Boolean): Brush {
    val from = if (rtl) width else 0f
    return Brush.horizontalGradient(0f to ground.copy(alpha = 0.9f), 0.38f to ground.copy(alpha = 0.66f), 0.72f to ground.copy(alpha = 0f), startX = from, endX = width - from)
}

/** An icon over its name, for the choices beside the play button. */
@Composable
internal fun PhoneChoice(icon: ImageVector, label: String, modifier: Modifier = Modifier, toggle: TitleToggleState? = null, onClick: () -> Unit = {}) {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val selected = toggle?.checked == true
    val tone = if (selected) Aurel.text else Aurel.text.copy(alpha = 0.82f)
    Column(
        modifier.heightIn(min = 60.dp).clip(RoundedCornerShape(14.dp))
            .background(if (pressed) Aurel.line2 else if (selected) Aurel.line else Color.Transparent)
            .tvFocus().then(
            if (toggle != null) Modifier.toggleable(toggle.checked, touches, indication = null, role = Role.Checkbox, onValueChange = toggle.change)
            else Modifier.clickable(touches, indication = null, role = Role.Button, onClick = onClick),
        ).padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(23.dp))
        val style = MaterialTheme.typography.labelMedium
        Text(label, style = style, color = tone, maxLines = 2, textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(10.sp, style.fontSize, 0.5.sp))
    }
}

/** The story, a few [lines] until it is opened. */
@Composable
internal fun Story(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start, lines: Int = 4) {
    var open by rememberSaveable(text) { mutableStateOf(false) }
    Text(
        text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 26.sp, textDirection = TextDirection.Content), color = Color.White.copy(alpha = 0.9f),
        maxLines = if (open) Int.MAX_VALUE else lines, overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth().padding(top = 8.dp).tvFocus().clickable(remember { MutableInteractionSource() }, indication = null) { open = !open },
    )
}
