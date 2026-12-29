package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.ui.theme.lalezar
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.Ground
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.StandsOn
import com.medram.aurelplayer.ui.looks.*
import com.medram.aurelplayer.ui.theme.LocalAppParts
import kotlinx.coroutines.launch

/** A movie, series or episode in every design of the app; the previews in the settings draw the same page. */
@Composable
internal fun DesignedTitle(page: TitlePage, layout: TitleLayout, actions: Actions, onBack: () -> Unit) {
    val sample = LocalSample.current
    val tv = television()
    val item = page.item
    // Every title stands on the colour of its own picture: a solid field under a cover, a deep one under a one-sheet.
    val dark = groundOf(item)
    val field = if (LocalAppParts.current.ground != null) dark else remember(item.hash, dark) { Ground.strong(item.hash)?.let(::Color) ?: dark }
    val deep = remember(dark) { lerp(dark, Color.Black, 0.45f) }
    val head = if (layout == TitleLayout.COVER) field else deep
    val below = if (layout == TitleLayout.COVER) dark else deep
    val scene = LocalScene.current
    // The bar along the edge takes its colour from there.
    if (!sample && pageShown()) SideEffect { scene.show(item, "") }
    val list = rememberLazyListState()
    StandsOn { if (list.firstVisibleItemIndex == 0) head else below }
    val scope = rememberCoroutineScope()
    val foot = if (sample) 0.dp else LocalFoot.current
    // The television's places at the top lie over the page's own picture.
    val places = if (sample) 0.dp else LocalHead.current
    val living = LocalAppParts.current.living && !tv && !sample
    val entrance = if (living) rememberTitleEntrance(item.id) else null

    BoxWithConstraints(Modifier.fillMaxSize().background(below).testTag("layout-${layout.name}")) {
        val wide = tv || maxWidth > maxHeight && maxWidth >= 560.dp
        val width = maxWidth
        val room = maxHeight - foot
        // Where there are episodes they are what the page is opened for: they show under the head, ahead of the faces.
        val episodic = item.kind == ItemKind.SERIES || item.kind == ItemKind.EPISODE && page.seasons != null
        val lowest = if (episodic) room * 0.8f else room
        ClearOfPlaces(places) { LazyColumn(
            Modifier.fillMaxSize().revealSections(list, entrance, below), state = list,
            contentPadding = PaddingValues(bottom = 28.dp + foot),
        ) {
            item(key = "title") {
                // Coming back up to the buttons, the remote sees the whole head again and not only their line.
                Box(Modifier.fillMaxWidth().background(head).then(if (!tv) Modifier else Modifier.onFocusChanged {
                    if (it.hasFocus && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) scope.launch { list.animateScrollToItem(0) }
                })) {
                    if (layout == TitleLayout.COVER) CoverHead(page, actions, width, room, wide, if (episodic) lowest else room, !episodic, entrance)
                    else SheetHead(page, actions, width, room, wide, lowest, head, entrance)
                    DetailBack(onBack)
                }
            }
            // A one-sheet keeps its story for after the poster; a cover has it on itself, and a film's cast too.
            if (layout == TitleLayout.SHEET) item(key = "story") { Synopsis(item, Modifier.padding(top = 8.dp)) }
            titleSections(page, actions, wide = tv, cast = layout == TitleLayout.SHEET || episodic)
        } }
        // Once the page has moved up, its own ground stands behind the places again, so no row shows through their names.
        if (places > 0.dp) Box(Modifier.fillMaxWidth().height(places + 14.dp).drawBehind {
            val gone = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / places.toPx()).coerceIn(0f, 1f)
            drawRect(Brush.verticalGradient(0f to below, 0.76f to below, 1f to below.copy(alpha = 0f)), alpha = gone)
        })
        if (!tv && !sample) FloatingTitle(item, list, below, onBack, Modifier.align(Alignment.TopCenter))
    }
}

/** What the remote moves to is not left behind the places at the top of the screen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClearOfPlaces(places: Dp, content: @Composable () -> Unit) {
    if (places <= 0.dp) return content()
    val usual = LocalBringIntoViewSpec.current
    val top = with(LocalDensity.current) { places.toPx() }
    val spec = remember(usual, top) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val move = usual.calculateScrollDistance(offset, size, containerSize)
                return if (offset - move < top) offset - top else move
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** How high the picture stands, also while the title is still on its way. */
internal fun TitleLayout.coverHeight(width: Dp, room: Dp): Dp = when (this) {
    TitleLayout.COVER -> min(width * 1.1f, room * 0.48f)
    TitleLayout.SHEET -> min(width * 1.5f, room * 0.7f)
}.coerceAtLeast(90.dp)

internal val TitlePage.hasPlay get() = item.isPlayable || item.kind == ItemKind.SERIES || inside != null

/** The widest picture the title has, the next one when that cannot be read, and null when none is left. */
@Composable
internal fun rememberHeadPicture(item: Item): Pair<String?, (String) -> Unit> {
    val images = remember(item) { listOfNotNull(item.backdropUrl, item.thumbUrl, item.posterUrl).filter(String::isNotBlank).distinct() }
    var index by remember(images) { mutableIntStateOf(0) }
    return images.getOrNull(index) to { failed: String -> if (images.getOrNull(index) == failed) index++ }
}

/** An episode's name of its series leads to the series. */
@Composable
internal fun Modifier.toSeries(item: Item, actions: Actions): Modifier {
    val series = item.seriesId ?: return this
    return clip(RoundedCornerShape(8.dp)).tvFocus().clickable { actions.go(Route.Detail(series.toString(), item.seasonId?.toString())) }
}

/**
 * Play as its triangle alone, no word and no frame, a little larger than the choices around it. Its words are still read
 * out. Where the remote stands it is white with black ink, as every chosen thing is.
 */
@Composable
internal fun PlayMark(page: TitlePage, actions: Actions, modifier: Modifier = Modifier) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, tween(120), label = "play")
    val ready = page.target != null
    val label = playLabel(page.item, page.target)
    Box(
        modifier.size(56.dp).tvFocus(initial = true, ring = false).background(if (focused) Color.White else Color.Transparent, CircleShape)
            // Stays focusable while it is not ready, or the remote would lose its place.
            .clickable(touches, indication = null, role = Role.Button) { if (ready) page.play(actions) }
            .semantics(mergeDescendants = true) { if (!ready) disabled() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(PlayerIcons.Play, label, Modifier.size(38.dp).graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (ready) 1f else 0.45f },
            tint = if (focused) Color.Black else Color.White)
    }
}

/** A remote that comes to the row of choices from below or above comes to Play, wherever it was along the way. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Modifier.entersAtPlay(play: FocusRequester, there: Boolean): Modifier = focusProperties {
    onEnter = { if (there && (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down)) play.requestFocus() }
}.focusGroup()

/** Picture, sound, size and subtitles of the file. */
@Composable
internal fun videoDetails(page: TitlePage): String {
    val words = timeWords()
    val tech = page.item.tech ?: page.target?.tech
    val bytes = (page.item.versions.firstOrNull() ?: page.target?.versions?.firstOrNull())?.bytes
    return listOfNotNull(
        tech?.quality ?: page.item.resolution, tech?.range, tech?.sound, bytes?.takeIf { it > 0 }?.let(::bytes), subtitleFacts(tech),
    ).joinToString(DOT) { words.name(it) }
}

/** A choice as its drawing alone; where the remote stands it is white with black ink, as every chosen thing is. */
@Composable
internal fun PlainIcon(icon: ImageVector, name: String, state: TitleToggleState? = null, onClick: () -> Unit = {}) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, tween(120), label = "icon")
    val action = if (state == null) Modifier.clickable(touches, indication = null, role = Role.Button, onClick = onClick)
    else Modifier.toggleable(state.checked, touches, indication = null, role = Role.Checkbox, onValueChange = state.change)
    Box(Modifier.size(44.dp).tvFocus(ring = false).background(if (focused) Color.White else Color.Transparent, CircleShape).then(action),
        contentAlignment = Alignment.Center) {
        Icon(icon, name, Modifier.size(23.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = if (focused) Color.Black else Color.White)
    }
}

@Composable
internal fun FavoriteIcon(page: TitlePage) = PlainIcon(
    if (page.favorite.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, stringResource(R.string.favorite), page.favorite)

@Composable
internal fun WatchedIcon(page: TitlePage) = PlainIcon(
    if (page.watched.checked) PlayerIcons.Check else PlayerIcons.Eye, stringResource(R.string.choice_watched), page.watched)

/** Keeping the title, its trailer, starting over and everything else. */
@Composable
internal fun RestIcons(page: TitlePage, actions: Actions) {
    KeepChoice(page) { icon, name, onClick -> PlainIcon(icon, name, onClick = onClick) }
    if (page.item.localTrailers > 0 || page.item.trailers.isNotEmpty()) {
        var show by remember(page.item.id) { mutableStateOf(false) }
        PlainIcon(LibraryIcons.Film, stringResource(R.string.menu_trailer)) { show = true }
        if (show) TrailerChoices(page, actions) { show = false }
    }
    if (page.resumable) page.target?.let { target ->
        PlainIcon(PlayerIcons.Reset, stringResource(R.string.play_from_start)) { actions.play(target, true) }
    }
    PlainIcon(LibraryIcons.More, stringResource(R.string.more)) { page.menu.value = true }
}
