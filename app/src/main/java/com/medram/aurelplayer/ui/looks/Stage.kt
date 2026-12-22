package com.medram.aurelplayer.ui.looks

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.TitlePage

/**
 * What stands behind the pages of the wide stage: one picture, one logo, one line of facts. The pages only say whose they
 * are, so going from the rows to a title moves the same logo instead of drawing a second one.
 */
@Stable
internal class Scene {
    var item by mutableStateOf<Item?>(null)
        private set

    /** Written in place of the logo where the row stands on something that is not a title. */
    var name by mutableStateOf<String?>(null)
        private set
    var facts by mutableStateOf("")
        private set

    /** A title page is open: the logo stands higher and larger. */
    var raised by mutableStateOf(false)
        private set

    fun show(item: Item?, facts: String, raised: Boolean = false, name: String? = null) {
        this.item = item
        this.facts = facts
        this.raised = raised
        this.name = name
    }
}

internal val LocalScene = staticCompositionLocalOf { Scene() }

private val rowsTop = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.66f), 0.26f to Color.Transparent)
private val rowsBottom = Brush.verticalGradient(
    0.26f to Color.Transparent, 0.54f to Color.Black.copy(alpha = 0.5f), 0.76f to Color.Black.copy(alpha = 0.84f), 1f to Color.Black.copy(alpha = 0.95f),
)
private val titleShade = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.2f), 0.45f to Color.Black.copy(alpha = 0.62f), 1f to Color.Black.copy(alpha = 0.9f))

@Composable
internal fun StageScene(scene: Scene, modifier: Modifier = Modifier) {
    val item = rememberSettled(scene.item)
    val raised = animateFloatAsState(if (scene.raised) 1f else 0f, tween(500, easing = Settle), label = "raised")
    WideFrame(modifier.background(Color.Black)) {
        Backdrop(
            item?.picture,
            Modifier.fillMaxSize().graphicsLayer { val z = 1f + 0.03f * raised.value; scaleX = z; scaleY = z },
        )
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(rowsTop, alpha = 1f - raised.value)
                drawRect(rowsBottom, alpha = 1f - raised.value)
                drawRect(titleShade, alpha = raised.value)
            },
        )
        AnimatedContent(
            targetState = scene.name to item, contentKey = { (name, of) -> name ?: of?.logoUrl ?: of?.seriesName ?: of?.name },
            transitionSpec = { fadeIn(tween(320, easing = Settle)) togetherWith fadeOut(tween(320, easing = Settle)) },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 224.dp).graphicsLayer {
                translationY = -104.dp.toPx() * raised.value
                val z = 1f + 0.18f * raised.value
                scaleX = z; scaleY = z
            }, label = "logo",
        ) { (name, of) ->
            Box(Modifier.size(620.dp, 112.dp), contentAlignment = Alignment.BottomCenter) {
                if (name != null) Text(name, style = MaterialTheme.typography.headlineLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else if (of != null) TitleArt(of, if (of.logoUrl.isNullOrBlank()) 620.dp else 340.dp, 108.dp, style = MaterialTheme.typography.headlineLarge)
            }
        }
        Text(
            scene.facts, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp), color = Color.White.copy(alpha = 0.86f),
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 188.dp).widthIn(max = 760.dp).graphicsLayer { translationY = -94.dp.toPx() * raised.value },
        )
    }
}

/** Rows of frames under one logo. The frames slide beneath a ring that never moves; Up and Down change the row. */
@Composable
internal fun BoxScope.StageRows(
    rows: List<Shelf>, places: Places, focus: FocusRequester, onOpen: (Slot) -> Unit,
    onHold: ((Item) -> Unit)? = null, onPlay: ((Item) -> Unit)? = null, up: FocusRequester? = null, onUp: (() -> Unit)? = null,
    behind: Item? = null,
) {
    if (rows.isEmpty()) return
    val scene = LocalScene.current
    val shown = pageShown()
    val words = timeWords()
    var focused by remember { mutableStateOf(false) }
    val index = rows.indexOfFirst { it.key == places.row }.coerceAtLeast(0)
    val shelf = rows[index]
    val slots = shelf.slots()
    val ids = slots.map { it.id }
    val at = places.at(shelf.key, ids)
    val slot = slots.getOrNull(if (slots.isEmpty()) 0 else at.mod(slots.size))
    val title = (slot as? Slot.Title)?.item
    val name = when (slot) {
        is Slot.All -> stringResource(R.string.library_all, slot.library.name)
        is Slot.Who -> slot.person.name
        else -> null
    }
    val line = when (slot) {
        is Slot.Title -> facts(slot.item, words)
        is Slot.All -> stringResource(R.string.library_all_hint)
        is Slot.Who -> slot.person.role.orEmpty()
        null -> ""
    }
    if (shown) SideEffect { scene.show(title ?: behind ?: scene.item, line, name = name) }
    if (slots.isNotEmpty()) Prefetch(listOf(at + 1, at - 1, at + 2).mapNotNull { (slots[it.mod(slots.size)] as? Slot.Title)?.item }.distinct())
    fun walk(by: Int): Boolean {
        val next = Strip.step(at, by, slots.size)
        if (next != at) places.put(shelf.key, ids, next)
        return true
    }
    fun turn(by: Int): Boolean {
        val next = rows.getOrNull(index + by)
        if (next != null) places.row = next.key
        return next != null
    }
    val described = listOf(shelf.name, name ?: title?.let { it.seriesName ?: it.name }, line).filter { !it.isNullOrBlank() }.joinToString(", ")
    Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(182.dp).testTag("rows")
            .part(fadeIn(tween(300, 80)) + slideInVertically(tween(500, easing = Settle)) { it / 2 }, fadeOut(tween(220)) + slideOutVertically(tween(420, easing = Settle)) { it / 2 })
            .focusRequester(focus).tvFocus(initial = true, ring = false).onFocusChanged { focused = it.isFocused }
            .focusProperties { if (up != null) this.up = up }
            .semantics { contentDescription = described; role = Role.Button }
            .remote(
                onMove = { move ->
                    when (move) {
                        Move.NEXT -> walk(1)
                        Move.BACK -> walk(-1)
                        Move.DOWN -> { turn(1); true }
                        Move.UP -> turn(-1) || (onUp?.let { it(); true } ?: (up == null))
                    }
                },
                onOk = { slot?.let(onOpen) },
                onHold = onHold?.let { hold -> { title?.let(hold) } },
                onPlay = onPlay?.let { play -> { title?.let(play) } },
            ).focusable(),
    ) {
        val travel = with(LocalDensity.current) { 70.dp.roundToPx() }
        AnimatedContent(
            targetState = index, label = "row", contentKey = { rows.getOrNull(it)?.key }, modifier = Modifier.align(Alignment.TopCenter),
            transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                (fadeIn(tween(300)) + slideInVertically(tween(420, easing = Settle)) { way * travel }) togetherWith
                    (fadeOut(tween(220)) + slideOutVertically(tween(420, easing = Settle)) { -way * travel })
            },
        ) { i ->
            val row = rows.getOrNull(i) ?: return@AnimatedContent
            val own = row.slots()
            val keys = own.map { it.id }
            val faces = own.firstOrNull() is Slot.Who
            if (own.isEmpty()) WaitingFrames()
            else FrameStrip(
                size = own.size, at = places.at(row.key, keys), onAt = { places.put(row.key, keys, it) },
                onOpen = { own.getOrNull(places.at(row.key, keys).mod(own.size))?.let(onOpen) },
                strip = if (faces) faceStrip else frameStrip, frame = if (faces) DpSize(84.dp, 84.dp) else DpSize(150.dp, 84.dp), focused = focused && i == index,
                label = { n -> own.getOrNull(n)?.let { (it as? Slot.Title)?.item?.name ?: (it as? Slot.Who)?.person?.name }.orEmpty() },
            ) { n -> own.getOrNull(n)?.let { FramePicture(it) } }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).height(32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Step(PlayerIcons.Up, index > 0 || onUp != null) { if (!turn(-1)) onUp?.invoke() }
            Text(
                shelf.name, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium), color = Color.White,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(min = 150.dp, max = 320.dp),
            )
            Step(PlayerIcons.Chevron, index < rows.lastIndex) { turn(1) }
        }
    }
}

private val frameStrip = Strip()
private val faceStrip = Strip(pitch = 100f, gap = 16f, zoom = 1.25f)

/** The chevrons say that more rows wait above or below; on touch screens they also go there. */
@Composable
private fun Step(icon: ImageVector, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp, 32.dp).focusProperties { canFocus = false }.clickable(remember { MutableInteractionSource() }, indication = null, enabled = on, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp).graphicsLayer { alpha = if (on) 1f else 0.35f }) }
}

@Composable
private fun WaitingFrames() {
    Row(Modifier.fillMaxWidth().height(121.dp), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        repeat(5) { Box(Modifier.requiredSize(150.dp, 84.dp).background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))) }
    }
}

/** What fills a frame: the title's still with what was watched of it, a face, or the door to a whole library. */
@Composable
internal fun FramePicture(slot: Slot, ground: Color = Color(0xFF1C1C1F)) {
    Box(Modifier.fillMaxSize().background(ground), contentAlignment = Alignment.Center) {
        when (slot) {
            is Slot.Title -> {
                val item = slot.item
                val still = item.thumbUrl ?: item.backdropUrl ?: item.posterUrl
                if (still != null) AsyncImage(sized(still, 400), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = PhotoTop)
                else Text(item.name, style = MaterialTheme.typography.labelMedium, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(8.dp))
                item.progress?.let { Watched(it, Modifier.align(Alignment.BottomStart)) }
            }
            is Slot.Who -> {
                if (slot.person.imageUrl != null) AsyncImage(slot.person.imageUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = PhotoTop)
                else Text(slot.person.name.take(1), style = MaterialTheme.typography.headlineSmall, color = Color.White.copy(alpha = 0.7f))
            }
            is Slot.All -> Icon(PlayerIcons.Shelves, null, tint = Color.White.copy(alpha = 0.86f), modifier = Modifier.size(28.dp))
        }
    }
}

/** How much of a title was watched; fills in the reading direction, like the rest of the page. */
@Composable
internal fun Watched(progress: Float, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Color.Black.copy(alpha = 0.45f))) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color.White))
    }
}

/** Home on a wide screen. */
@Composable
internal fun StageHome(rows: List<Shelf>, actions: Actions, onHold: (Item) -> Unit) {
    val places = rememberPlaces()
    val strip = remember { FocusRequester() }
    val top = remember { FocusRequester() }
    WideFrame {
        TopBar(actions, below = strip, modifier = Modifier.align(Alignment.TopCenter).part(fadeIn(tween(300)), fadeOut(tween(200))), enter = top)
        StageRows(
            rows, places, strip, up = top, onHold = onHold,
            onOpen = { slot ->
                when (slot) {
                    is Slot.Title -> actions.open(slot.item)
                    is Slot.All -> actions.library(slot.library.id.toString(), slot.library.name)
                    is Slot.Who -> Unit
                }
            },
            onPlay = { if (it.isPlayable) actions.play(it, false) else actions.open(it) },
        )
    }
}

/** A title on a wide screen: what it is and what to do with it. Its episodes, similar titles and cast are the rows below. */
@Composable
internal fun StageTitle(page: TitlePage, actions: Actions, onHold: (Item) -> Unit) {
    val scene = LocalScene.current
    val shown = pageShown()
    val words = timeWords()
    val rows = page.rows()
    val places = rememberPlaces()
    // The episodes open at the one that is next, not at the first.
    page.target?.id?.toString()?.let { next -> if (page.item.kind == ItemKind.SERIES && "episodes" !in places) places.start("episodes", next) }
    var below by rememberSaveable { mutableStateOf(false) }
    val under = below && rows.isNotEmpty()
    val strip = remember { FocusRequester() }
    BackHandler(enabled = under && shown) { below = false }
    val line = facts(page.item, words)
    if (shown && !under) SideEffect { scene.show(page.item, line, raised = true) }
    WideFrame { height ->
        AnimatedVisibility(
            !under, Modifier.align(Alignment.TopCenter).padding(top = height - 254.dp),
            enter = fadeIn(tween(300, 60)) + slideInVertically(tween(500, easing = Settle)) { it / 6 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(420, easing = Settle)) { -it / 6 },
        ) {
            Column(
                Modifier.fillMaxWidth().part(
                    fadeIn(tween(300, 60)) + slideInVertically(tween(500, easing = Settle)) { it / 6 },
                    fadeOut(tween(200)) + slideOutVertically(tween(420, easing = Settle)) { it / 6 },
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Synopsis(page.item.overview)
                TitleButtons(page, actions, Modifier.padding(top = 22.dp), onDown = { if (rows.isNotEmpty()) { below = true; true } else false })
                val file = fileFacts(page.item, page.item.tech ?: page.target?.tech)
                if (file.isNotEmpty()) Text(
                    file, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp), color = Color.White.copy(alpha = 0.74f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 18.dp),
                )
            }
        }
        if (!under && rows.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).height(32.dp).part(fadeIn(tween(300, 200)), fadeOut(tween(160)))
                    .focusProperties { canFocus = false }.clickable(remember { MutableInteractionSource() }, indication = null) { below = true },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(rows.first().name, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.74f))
                Icon(PlayerIcons.Chevron, null, tint = Color.White.copy(alpha = 0.74f), modifier = Modifier.size(18.dp))
            }
        }
        if (under) StageRows(
            rows, places, strip, onUp = { below = false }, behind = page.item, onHold = onHold,
            onOpen = { slot -> (slot as? Slot.Title)?.item?.let { if (it.kind == ItemKind.EPISODE) actions.play(it, false) else actions.open(it) } },
            onPlay = { if (it.isPlayable) actions.play(it, false) else actions.open(it) },
        )
    }
}

/** Three lines of the story; the remote can open the rest when it does not fit. */
@Composable
private fun Synopsis(text: String?) {
    if (text.isNullOrBlank()) return
    var cut by remember(text) { mutableStateOf(false) }
    var open by remember(text) { mutableStateOf(false) }
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 30.sp, lineBreak = LineBreak.Paragraph)
    Text(
        text, style = style, color = Color.White, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
        onTextLayout = { cut = it.hasVisualOverflow },
        modifier = Modifier.widthIn(max = 600.dp).then(
            if (cut) Modifier.clip(RoundedCornerShape(10.dp)).tvFocus().clickable(remember { MutableInteractionSource() }, indication = null) { open = true } else Modifier,
        ).padding(horizontal = 12.dp),
    )
    if (open) FullText(text) { open = false }
}

/** Play or continue, start over, favourite, watched. */
@Composable
internal fun TitleButtons(page: TitlePage, actions: Actions, modifier: Modifier = Modifier, onDown: () -> Boolean = { false }) {
    val target = page.target
    val resume = target?.takeIf { it.positionMs > 0 && !it.played }
    Row(modifier.remote(onMove = { it == Move.DOWN && onDown() }, consumeOk = false), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (page.item.isPlayable || page.item.kind == ItemKind.SERIES) {
            TextAction(playLabel(page.item, target), { target?.let { actions.play(it, false) } }, solid = true, initial = true, ready = target != null)
        }
        if (resume != null) TextAction(stringResource(R.string.from_start), { actions.play(resume, true) })
        TextAction(stringResource(if (page.favorite.checked) R.string.favorite_in else R.string.favorite_add), { page.favorite.change(!page.favorite.checked) })
        TextAction(stringResource(if (page.watched.checked) R.string.watched else R.string.watched_mark), { page.watched.change(!page.watched.checked) })
    }
}

/** "Resume from 1:04:29", "Resume S1:E3 from 14:00", "Play S1:E3" or just "Play". */
@Composable
internal fun playLabel(item: Item, target: Item?): String {
    val words = timeWords()
    val resume = target?.takeIf { it.positionMs > 0 && !it.played }
    val episode = target?.episodeLabel?.takeIf { item.kind == ItemKind.SERIES }?.let(words::name)
    return when {
        resume != null && episode != null -> stringResource(R.string.resume_episode_at, episode, PlaybackRules.formatTime(resume.positionMs))
        resume != null -> stringResource(R.string.resume_at, PlaybackRules.formatTime(resume.positionMs))
        else -> listOfNotNull(stringResource(R.string.play), episode).joinToString(" ")
    }
}
