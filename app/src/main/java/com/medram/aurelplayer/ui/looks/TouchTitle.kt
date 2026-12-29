package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.launch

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
internal fun TouchTitle(face: TitleFace, onBack: () -> Unit) {
    val ground = Aurel.bg
    if (wideLook()) {
        TouchTitleWide(face, onBack)
        return
    }
    TallFrame(Modifier.background(ground)) { height ->
        val list = rememberLazyListState()
        val cover = height * 0.5f
        Cover(face.item, cover, list)
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list, contentPadding = PaddingValues(bottom = 32.dp + LocalFoot.current),
        ) {
            item(key = "cover") {
                Box(Modifier.fillMaxWidth().height(cover)) {
                    TitleArt(face.item, 280.dp, 108.dp, Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
                }
            }
            item(key = "about") { About(face) }
            face.sections(this, false)
        }
        // Once the picture has left, the text goes out under a shade instead of running through the back arrow.
        val shade = remember(ground) { Brush.verticalGradient(0.6f to ground, 1f to ground.copy(alpha = 0f)) }
        Box(
            Modifier.fillMaxWidth().drawBehind {
                val gone = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / cover.toPx() - 0.6f) / 0.3f
                if (gone > 0f) drawRect(shade, alpha = gone.coerceAtMost(1f))
            }.windowInsetsPadding(WindowInsets.statusBars).height(72.dp),
        )
        DetailBack(onBack)
    }
}

/** The picture under the page's first item. It leaves with it, a little slower than the text, and is cut where the item ends. */

@Composable
private fun Cover(item: Item, height: Dp, list: LazyListState) {
    val ground = Aurel.bg
    val foot = remember(ground) { Brush.verticalGradient(0.42f to Color.Transparent, 0.8f to ground.copy(alpha = 0.72f), 1f to ground) }
    Box(
        Modifier.fillMaxWidth().height(height).graphicsLayer {
            val gone = if (list.firstVisibleItemIndex > 0) size.height else list.firstVisibleItemScrollOffset.toFloat()
            translationY = -gone
            alpha = if (gone >= size.height) 0f else 1f
            clip = true
        },
    ) {
        val picture = Modifier.fillMaxSize().graphicsLayer {
            if (list.firstVisibleItemIndex == 0) translationY = list.firstVisibleItemScrollOffset * 0.35f
        }
        val alignment = if (item.backdropUrl != null) Alignment.Center else PhotoTop
        AsyncImage(sized(item.picture, 1920), null, picture, contentScale = ContentScale.Crop, alignment = alignment)
        Box(Modifier.fillMaxSize().drawBehind { drawRect(coverTop); drawRect(foot) })
    }
}

@Composable
private fun About(face: TitleFace) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Line(face.facts, Modifier.padding(top = 10.dp), TextAlign.Center)
        SmallLines(face.small, TextAlign.Center)
        face.choices(false, Modifier.padding(top = 18.dp))
        face.item.overview?.takeIf { it.isNotBlank() }?.let { Story(it) }
    }
}

/** The primary action keeps the reading edge. Starting over belongs beside Resume. */
@Composable
internal fun TouchChoices(page: TitlePage, actions: Actions, modifier: Modifier) {
    val target = page.target
    val resume = target?.takeIf { page.resumable }
    val shape = RoundedCornerShape(16.dp)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (page.item.isPlayable || page.item.kind == ItemKind.SERIES || page.inside != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextAction(
                    playLabel(page.item, target), { page.play(actions) }, Modifier.weight(1f),
                    icon = PlayerIcons.Play, padding = 10.dp, corner = 16.dp,
                    solid = true, ready = target != null, style = MaterialTheme.typography.titleMedium, progress = resume?.progress,
                )
                if (resume != null) {
                    IconButton(
                        onClick = { actions.play(resume, true) },
                        modifier = Modifier.size(52.dp).background(Aurel.line, shape),
                    ) {
                        Icon(PlayerIcons.Reset, stringResource(R.string.play_from_start), tint = Aurel.text, modifier = Modifier.size(23.dp))
                    }
                }
            }
        }
        Row(Modifier.padding(top = 10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val part = Modifier.weight(1f)
            PhoneChoice(if (page.favorite.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, stringResource(R.string.favorite), part, page.favorite, named = false)
            PhoneChoice(if (page.watched.checked) PlayerIcons.Check else PlayerIcons.Eye, stringResource(R.string.choice_watched), part, page.watched, named = false)
            KeepChoice(page) { icon, name, onClick -> PhoneChoice(icon, name, part, named = false, onClick = onClick) }
            PhoneChoice(LibraryIcons.More, stringResource(R.string.more), part, named = false) { page.menu.value = true }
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
private fun TouchTitleWide(face: TitleFace, onBack: () -> Unit) {
    val tv = television()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ground = Aurel.bg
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

/** An icon for the choices beside the play button, over its name unless everyone knows it. */
@Composable
internal fun PhoneChoice(icon: ImageVector, label: String, modifier: Modifier = Modifier, toggle: TitleToggleState? = null, named: Boolean = true, onClick: () -> Unit = {}) {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val selected = toggle?.checked == true
    val tone = if (selected) Aurel.text else Aurel.text.copy(alpha = 0.82f)
    Column(
        modifier.heightIn(min = if (named) 60.dp else 52.dp).clip(RoundedCornerShape(16.dp))
            .background(if (selected && !named) Color.White else if (pressed) Aurel.line2 else if (selected || !named) Aurel.line else Color.Transparent)
            .tvFocus().then(
            if (toggle != null) Modifier.toggleable(toggle.checked, touches, indication = null, role = Role.Checkbox, onValueChange = toggle.change)
            else Modifier.clickable(touches, indication = null, role = Role.Button, onClick = onClick),
        ).padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, label.takeUnless { named }, tint = if (selected && !named) Color.Black else Color.White, modifier = Modifier.size(23.dp))
        if (!named) return@Column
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
