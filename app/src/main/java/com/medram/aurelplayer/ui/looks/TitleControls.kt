package com.medram.aurelplayer.ui.looks

import androidx.compose.ui.graphics.ImageBitmap
import com.medram.aurelplayer.ui.theme.LocalAppParts
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.TitlePage

/** Shared background and transition state for the home and details pages. */
@Stable
internal class Scene {
    var item by mutableStateOf<Item?>(null)
        private set

    /** Written in place of the logo where the row stands on something that is not a title. */
    var name by mutableStateOf<String?>(null)
        private set
    var facts by mutableStateOf("")
        private set

    /** The picture shown for it, where that is not simply the title's own. */
    var picture by mutableStateOf<String?>(null)
        private set

    /** A title page is open: the logo stands higher and larger. */
    var raised by mutableStateOf(false)
        private set

    /** The colour behind the index's pages. Read it while drawing: it changes on every frame between two titles. */
    val ground = Animatable(Color(0xFF101012))

    /** The last blurred picture and its address, so that a page of the same title has it from its first frame. */
    var soft: Pair<String, ImageBitmap>? = null

    /** Where the card of the title being opened stands: start edge, top, width and height in dp of the frame. */
    private var card: FloatArray? = null

    fun openFrom(start: Float, top: Float, width: Float, height: Float) { card = floatArrayOf(start, top, width, height) }

    /** Hands the card to the page that opens from it, once. */
    fun takeCard(): FloatArray? = card.also { card = null }

    fun show(item: Item?, facts: String, raised: Boolean = false, name: String? = null, picture: String? = item?.picture) {
        this.item = item
        this.picture = picture
        this.facts = facts
        this.raised = raised
        this.name = name
    }
}

internal val LocalScene = staticCompositionLocalOf { Scene() }

/** What fills a frame: the title's still with what was watched of it, a face, or the door to a whole library. */
@Composable
internal fun FramePicture(slot: Slot, ground: Color = Color(0xFF1C1C1F)) {
    Box(Modifier.fillMaxSize().background(ground), contentAlignment = Alignment.Center) {
        when (slot) {
            is Slot.Title -> {
                val item = slot.item
                val still = item.thumbUrl ?: item.backdropUrl ?: item.posterUrl
                if (still != null) AsyncImage(sized(still, 400), null, Modifier.fillMaxSize().absent(item), contentScale = ContentScale.Crop, alignment = PhotoTop)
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

/** Puts the picture of a title in the dark that the library does not have yet. */
internal fun Modifier.absent(item: Item?): Modifier = if (item?.missing != true) this else drawWithContent {
    drawContent()
    drawRect(Color.Black, alpha = 0.55f)
}

/** How much of a title was watched; fills in the reading direction, like the rest of the page. */
@Composable
internal fun Watched(progress: Float, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Color.Black.copy(alpha = 0.45f))) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color(LocalAppParts.current.progress)))
    }
}

/** Opens what a place in a row on the home page stands for. */
internal fun Actions.openSlot(slot: Slot) = when (slot) {
    is Slot.Title -> open(slot.item)
    is Slot.All -> library(slot.library.id.toString(), slot.library.name)
    is Slot.Who -> go(Route.Person(slot.person.id.toString(), slot.person.name))
}

/** In a title's own lists an episode or an extra plays at once: its page would say nothing new. */
internal fun Actions.openListed(slot: Slot) {
    val item = (slot as? Slot.Title)?.item
    when {
        item == null -> openSlot(slot)
        // Its series' page is already open.
        item.missing -> Unit
        item.kind == ItemKind.EPISODE || item.kind == ItemKind.VIDEO -> play(item, false)
        else -> open(item)
    }
}

/** The remote's Play key on a title. */
internal fun Actions.start(item: Item) = if (item.isPlayable) play(item, false) else open(item)

/** Three lines of the story; the remote can open the rest when it does not fit. */
@Composable
internal fun Synopsis(text: String?, modifier: Modifier = Modifier.widthIn(max = 600.dp), align: TextAlign = TextAlign.Center, size: Int = 18, inset: Dp = 12.dp, lines: Int = 3) {
    if (text.isNullOrBlank()) return
    var cut by remember(text) { mutableStateOf(false) }
    var open by remember(text) { mutableStateOf(false) }
    val style = MaterialTheme.typography.bodyLarge.copy(
        fontSize = size.sp, lineHeight = (size * 5 / 3).sp, lineBreak = LineBreak.Paragraph, textDirection = TextDirection.Content,
    )
    Text(
        text, style = style, color = Color.White, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis,
        onTextLayout = { cut = it.hasVisualOverflow },
        modifier = modifier.then(
            if (cut) Modifier.clip(RoundedCornerShape(10.dp)).tvFocus().clickable(remember { MutableInteractionSource() }, indication = null) { open = true } else Modifier,
        ).padding(horizontal = inset),
    )
    if (open) FullText(text) { open = false }
}

/** One thing to do with a title. */
internal class Act(val name: String, val ready: Boolean = true, val run: () -> Unit)

/** Play or continue, start over, favourite, watched, and the menu with the rest. */
@Composable
internal fun titleActs(page: TitlePage, actions: Actions): List<Act> {
    val target = page.target
    val resume = target?.takeIf { it.positionMs > 0 && !it.played }
    return listOfNotNull(
        if (page.item.isPlayable || page.item.kind == ItemKind.SERIES || page.inside != null) Act(playLabel(page.item, target), target != null) { page.play(actions) } else null,
        if (resume != null) Act(stringResource(R.string.from_start)) { actions.play(resume, true) } else null,
        Act(stringResource(if (page.favorite.checked) R.string.favorite_in else R.string.favorite_add)) { page.favorite.change(!page.favorite.checked) },
        Act(stringResource(if (page.watched.checked) R.string.watched else R.string.watched_mark)) { page.watched.change(!page.watched.checked) },
        Act(stringResource(R.string.more)) { page.menu.value = true },
    )
}

/** The title's choices one below the other; Down from the last one goes on to the lists. */
@Composable
internal fun TitleChoices(page: TitlePage, actions: Actions, modifier: Modifier = Modifier, height: Dp = 48.dp, style: TextStyle, onDown: () -> Boolean) {
    val acts = titleActs(page, actions)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        acts.forEachIndexed { i, act ->
            TextAction(
                act.name, act.run, Modifier.fillMaxWidth().then(if (i == acts.lastIndex) Modifier.remote(onMove = { it == Move.DOWN && onDown() }, consumeOk = false) else Modifier),
                height = height, corner = 8.dp, padding = 18.dp, start = true, solid = i == 0, initial = i == 0, ready = act.ready, style = style,
            )
        }
    }
}

/** Says at the foot of a title page that its lists wait below, and goes there when it is tapped. */
@Composable
internal fun BelowHint(name: String, modifier: Modifier, alpha: Float = 0.74f, onClick: () -> Unit) {
    Row(
        modifier.height(32.dp).part(fadeIn(tween(300, 200)), fadeOut(tween(160)))
            .focusProperties { canFocus = false }.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(name, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = alpha))
        Icon(PlayerIcons.Chevron, null, tint = Color.White.copy(alpha = alpha), modifier = Modifier.size(18.dp))
    }
}

/** "Resume from 1:04:29", "Resume S1:E3 from 14:00", "Play S1:E3" or just "Play". */
@Composable
internal fun playLabel(item: Item, target: Item?): String {
    val words = timeWords()
    val resume = target?.takeIf { it.positionMs > 0 && !it.played }
    val episode = target?.episodeLabel?.takeIf { item.kind == ItemKind.SERIES }?.let(words::name)
    return when {
        item.kind == ItemKind.COLLECTION -> stringResource(R.string.play_all)
        resume != null && episode != null -> stringResource(R.string.resume_episode_at, episode, PlaybackRules.formatTime(resume.positionMs))
        resume != null -> stringResource(R.string.resume_at, PlaybackRules.formatTime(resume.positionMs))
        else -> listOfNotNull(stringResource(R.string.play), episode).joinToString(" ")
    }
}

@Composable
internal fun BoxScope.CastShelf(page: TitlePage, actions: Actions, actors: FocusRequester, buttons: FocusRequester) {
    Column(
        Modifier.align(Alignment.BottomEnd).padding(end = 40.dp, bottom = 76.dp).width(420.dp)
            .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(16.dp)).padding(vertical = 8.dp),
    ) {
        com.medram.aurelplayer.ui.screens.CastRow(page.people, actors, buttons) { actions.openSlot(Slot.Who(it)) }
    }
}
