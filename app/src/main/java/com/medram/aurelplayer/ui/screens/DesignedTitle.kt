package com.medram.aurelplayer.ui.screens

import com.medram.aurelplayer.ui.StandsOn
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.SideEffect
import com.medram.aurelplayer.ui.looks.LocalScene
import com.medram.aurelplayer.ui.looks.pageShown
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.looks.*
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.LocalAppParts
import java.util.Locale
import kotlin.math.roundToInt

/** A movie, series or episode in every design of the app; the previews in the settings draw the same page. */
@Composable
internal fun DesignedTitle(page: TitlePage, layout: TitleLayout, actions: Actions, onBack: () -> Unit) {
    val sample = LocalSample.current
    val tv = television()
    val item = page.item
    // Every title stands on the colour of its own picture.
    val ground = groundOf(item)
    StandsOn { ground }
    val scene = LocalScene.current
    // The bar along the edge takes its colour from there.
    if (!sample && pageShown()) SideEffect { scene.show(item, "") }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val foot = if (sample) 0.dp else LocalFoot.current
    val living = LocalAppParts.current.living && !tv && !sample
    val entrance = if (living) rememberTitleEntrance(item.id) else null

    BoxWithConstraints(Modifier.fillMaxSize().background(ground).testTag("layout-${layout.name}")) {
        val height = layout.coverHeight(maxWidth, maxHeight - foot)
        LazyColumn(
            Modifier.fillMaxSize().revealSections(list, entrance, ground), state = list,
            contentPadding = PaddingValues(bottom = 28.dp + foot),
        ) {
            item(key = "title") {
                // Coming back up to the buttons, the remote sees the whole head again and not only their line.
                Box(if (!tv) Modifier else Modifier.onFocusChanged {
                    if (it.hasFocus && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) scope.launch { list.animateScrollToItem(0) }
                }) { DesignedHeader(page, layout, height, ground, entrance, actions, onBack) }
            }
            titleSections(page, actions, wide = tv, castFirst = layout == TitleLayout.PANORAMA)
        }
        if (!tv && !sample) FloatingTitle(item, list, ground, onBack, Modifier.align(Alignment.TopCenter))
    }
}

private val TitlePage.hasPlay get() = item.isPlayable || item.kind == ItemKind.SERIES || inside != null

internal fun TitleLayout.coverHeight(width: Dp, room: Dp): Dp {
    val ratio = when (this) {
        TitleLayout.CINEMA -> 1.25f
        TitleLayout.PANORAMA -> 0.62f
    }
    return minOf(width * ratio, room * (if (this == TitleLayout.CINEMA) 0.6f else 0.44f)).coerceIn(90.dp, (room - 172.dp).coerceAtLeast(90.dp))
}

@Composable
private fun DesignedHeader(
    page: TitlePage, layout: TitleLayout, height: Dp, ground: Color, entrance: State<Float>?, actions: Actions, onBack: () -> Unit,
) {
    val item = page.item
    val cinema = layout == TitleLayout.CINEMA
    val tv = television()
    val images = remember(item) {
        listOfNotNull(item.backdropUrl, item.thumbUrl, item.posterUrl).filter(String::isNotBlank).distinct()
    }
    var index by remember(images) { mutableIntStateOf(0) }
    val image = images.getOrNull(index)
    val frame = if (image == null && !LocalSample.current) 0.dp else height
    // In line with the rows below and the television's bar above.
    val inset = 16.dp
    Box(Modifier.fillMaxWidth()) {
        if (frame > 0.dp) {
            Box(Modifier.fillMaxWidth().height(frame)) {
                if (image != null) AsyncImage(
                    sized(image, 1920), null, contentScale = ContentScale.Crop, alignment = PhotoTop,
                    modifier = Modifier.matchParentSize().reveal(entrance, TitleStage.Artwork),
                    onError = { if (images.getOrNull(index) == image) index++ },
                ) else Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Aurel.accent, Aurel.card))))
                Box(Modifier.matchParentSize().background(remember(ground) { coverShade(ground) }))
            }
        }
        val space = if (frame == 0.dp) Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = if (tv) 24.dp else 62.dp)
            else Modifier.padding(top = (frame - if (cinema) 128.dp else 10.dp).coerceAtLeast(42.dp))
        val line = Modifier.reveal(entrance, TitleStage.Actions)
        val facts = Modifier.reveal(entrance, TitleStage.Details)
        val title = Modifier.reveal(entrance, TitleStage.Logo)
        Column(
            Modifier.widthIn(max = 920.dp).fillMaxWidth().then(space),
        ) {
            Box(Modifier.padding(horizontal = inset).then(title)) { TitleLogo(item, height, actions, large = cinema) }
            Info(page, facts.padding(horizontal = inset, vertical = 9.dp))
            if (cinema) Controls(page, actions, line.padding(horizontal = inset))
            else {
                page.sets.firstOrNull { (_, titles) -> titles.any { it.id == item.id } }?.let { (set, _) ->
                    Row(facts.padding(horizontal = inset).clip(RoundedCornerShape(12.dp)).tvFocus()
                        .clickable(role = Role.Button) { actions.open(set) }.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(LibraryIcons.Layers, null, Modifier.size(18.dp), tint = Aurel.text)
                        Text(set.name, color = Aurel.text, style = MaterialTheme.typography.titleSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                PanoramaActions(page, actions, inset, line)
            }
            Synopsis(item, facts.padding(horizontal = inset - 16.dp))
        }
        DetailBack(onBack)
    }
}

/** Play across the whole width, starting over beside it, and the named choices below. */
@Composable
private fun Controls(page: TitlePage, actions: Actions, modifier: Modifier) {
    val size = modifier.widthIn(max = 480.dp).fillMaxWidth()
    if (!television()) return TouchChoices(page, actions, size)
    Column(size) {
        if (page.hasPlay) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlayButton(page, actions, Modifier.weight(1f))
                Restart(page, actions)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ChoicesFor(page)
        }
    }
}

@Composable
private fun Info(page: TitlePage, modifier: Modifier) {
    val item = page.item
    val words = timeWords()
    val tech = item.tech ?: page.target?.tech
    val facts = listOfNotNull(
        item.episodeLabel, item.year?.toString(), item.runtimeMs?.takeIf { it > 0 }?.let(words::duration),
        item.officialRating?.takeIf { it.isNotBlank() }, tech?.quality ?: item.resolution,
        item.critics?.takeIf { it > 0 }?.let { stringResource(R.string.facts_critics, it.roundToInt().toString()) },
    )
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            item.rating?.takeIf { it > 0 }?.let { rating ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(PlayerIcons.Star, stringResource(R.string.sort_rating), Modifier.size(14.dp), tint = Color(0xFFFFD16A))
                    Text("%.1f".format(Locale.ROOT, rating), color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
            facts.forEach { Text(it, color = Aurel.text, style = MaterialTheme.typography.labelMedium) }
        }
        val sub = listOfNotNull(
            item.genres.filter(String::isNotBlank).distinct().take(3).joinToString(DOT) { words.name(it) }.ifBlank { null },
            listOfNotNull(tech?.range, tech?.sound, subtitleFacts(tech)).joinToString(DOT) { words.name(it) }.ifBlank { null },
        )
        sub.forEach {
            Text(it, color = Color.White.copy(alpha = 0.74f), style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlayButton(page: TitlePage, actions: Actions, modifier: Modifier = Modifier, compact: Boolean = false) {
    TextAction(playLabel(page.item, page.target), { page.play(actions) }, modifier,
        icon = PlayerIcons.Play, padding = if (compact) 18.dp else 10.dp, corner = if (compact) 28.dp else 16.dp,
        solid = true, initial = true, ready = page.target != null, style = MaterialTheme.typography.titleMedium,
        progress = page.target?.progress?.takeIf { page.resumable })
}

@Composable
private fun Restart(page: TitlePage, actions: Actions) {
    if (page.resumable) page.target?.let { target ->
        RoundAction(PlayerIcons.Reset, stringResource(R.string.play_from_start)) { actions.play(target, true) }
    }
}

@Composable
private fun PanoramaActions(page: TitlePage, actions: Actions, inset: Dp, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = inset, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page.hasPlay) {
                PlayButton(page, actions, Modifier.widthIn(max = 250.dp), compact = true)
                Restart(page, actions)
            }
            ChoicesFor(page, actions)
        }
    }
}

@Composable
private fun ChoicesFor(page: TitlePage, trailers: Actions? = null) {
    val favorite = page.favorite
    val watched = page.watched
    KeepChoice(page) { icon, name, onClick -> RoundAction(icon, name, onClick = onClick) }
    if (trailers != null && (page.item.localTrailers > 0 || page.item.trailers.isNotEmpty())) {
        var show by remember(page.item.id) { mutableStateOf(false) }
        RoundAction(LibraryIcons.Film, stringResource(R.string.menu_trailer)) { show = true }
        if (show) TrailerChoices(page, trailers) { show = false }
    }
    RoundAction(if (watched.checked) PlayerIcons.Check else PlayerIcons.Eye, stringResource(R.string.choice_watched), watched)
    RoundAction(if (favorite.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, stringResource(R.string.favorite), favorite)
    RoundAction(LibraryIcons.More, stringResource(R.string.more)) { page.menu.value = true }
}

@Composable
private fun RoundAction(icon: ImageVector, name: String, state: TitleToggleState? = null, onClick: () -> Unit = {}) {
    val action = if (state == null) Modifier.clickable(role = Role.Button, onClick = onClick)
    else Modifier.toggleable(state.checked, role = Role.Checkbox, onValueChange = state.change)
    Box(Modifier.size(50.dp).tvFocus(frame = true, corner = 25.dp).clip(CircleShape)
        .background(if (state?.checked == true) Color.White else Aurel.line).then(action), contentAlignment = Alignment.Center) {
        Icon(icon, name, Modifier.size(22.dp), tint = if (state?.checked == true) Color.Black else Aurel.text)
    }
}
