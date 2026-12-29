package com.medram.aurelplayer.ui.looks

import androidx.compose.animation.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route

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

    /** The colour while a list of the index turns, title by title; null where nothing leads. */
    var lead by mutableStateOf<(() -> Color)?>(null)

    /** What a page draws behind itself and behind the television's places, on the whole screen. */
    var behind by mutableStateOf<(@Composable () -> Unit)?>(null)

    fun color(): Color = lead?.invoke() ?: ground.value

    fun show(item: Item?, facts: String, raised: Boolean = false, name: String? = null, picture: String? = item?.picture) {
        this.item = item
        this.picture = picture
        this.facts = facts
        this.raised = raised
        this.name = name
    }
}

internal val LocalScene = staticCompositionLocalOf { Scene() }

/** Puts the picture of a title in the dark that the library does not have yet. */
internal fun Modifier.absent(item: Item?): Modifier = if (item?.missing != true) this else drawWithContent {
    drawContent()
    drawRect(Color.Black, alpha = 0.55f)
}

/** How much of a title was watched; fills in the reading direction, like the rest of the page. */
@Composable
internal fun Watched(progress: Float, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Color.Black.copy(alpha = 0.45f))) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color.White))
    }
}

/** Opens what a place in a row on the home page stands for. */
internal fun Actions.openSlot(slot: Slot) = when (slot) {
    is Slot.Title -> open(slot.item)
    is Slot.All -> library(slot.library.id.toString(), slot.library.name)
    is Slot.Who -> go(Route.Person(slot.person.id.toString(), slot.person.name))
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

