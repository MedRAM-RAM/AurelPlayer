package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts.TitleDesign
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.PlayerParts.Size
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.looks.*
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.LocalAppParts
import dev.chrisbanes.haze.hazeSource
import java.util.Locale
import kotlin.math.roundToInt

/** The same title, season state and permissions feed every layout, including the live previews. */
@Composable
internal fun DesignedTitle(page: TitlePage, design: TitleDesign, actions: Actions, onBack: () -> Unit) {
    val sample = LocalSample.current
    val tv = television()
    val item = page.item
    val glass = design.layout == TitleLayout.GLASS
    val ground = if (glass) groundOf(item) else Aurel.bg
    val list = rememberLazyListState()
    val pin = design.pin && !tv && page.hasPlay
    val foot = if (sample) 0.dp else LocalFoot.current
    val living = LocalLook.current != com.medram.aurelplayer.core.Look.CLASSIC || LocalAppParts.current.living
    val entrance = if (!tv && !sample && living) rememberTitleEntrance(item.id) else null
    val backdrop = rememberBackdrop(enabled = !sample && living)
    val source = if (backdrop == null) Modifier else Modifier.hazeSource(backdrop)

    BoxWithConstraints(Modifier.fillMaxSize().background(ground).testTag("layout-${design.layout.name}")) {
        val height = design.coverHeight(maxWidth, maxHeight - foot)
        Column(Modifier.fillMaxSize().padding(bottom = if (pin) foot else 0.dp)) {
            Box(Modifier.weight(1f)) {
                LazyColumn(
                    Modifier.fillMaxSize().then(source).revealSections(list, entrance), state = list,
                    contentPadding = PaddingValues(bottom = 28.dp + if (pin) 0.dp else foot),
                ) {
                    item(key = "title") {
                        DesignedHeader(page, design, height, ground, pin, entrance, actions, onBack)
                    }
                    titleSections(page, actions, wide = design.cards, castFirst = design.layout == TitleLayout.PANORAMA)
                }
                if (!tv && living && !sample) CompositionLocalProvider(LocalBackdrop provides backdrop) {
                    FloatingTitle(item, list, Modifier.align(Alignment.TopCenter))
                }
            }
            // Only one Play control is composed. The dock reserves its full height above the navigation bar.
            if (pin) Column(Modifier.fillMaxWidth().background(lerp(ground, Color.White, 0.07f)).testTag("play-dock"),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Progress(page)
                Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlayButton(page, actions, Modifier.weight(1f))
                    Restart(page, actions)
                }
            }
        }
    }
}

private val TitlePage.hasPlay get() = item.isPlayable || item.kind == ItemKind.SERIES || inside != null

internal fun TitleDesign.coverHeight(width: Dp, room: Dp): Dp {
    val ratio = when (layout) {
        TitleLayout.CINEMA -> 1.00f
        TitleLayout.GLASS -> 0.76f
        TitleLayout.PANORAMA -> 0.68f
    }
    val scale = when (cover) {
        Size.SMALL -> 0.76f
        Size.MEDIUM -> 1f
        Size.LARGE -> 1.19f
    }
    return (minOf(width * ratio, room * 0.52f) * scale)
        .coerceIn(90.dp, (room - 172.dp).coerceAtLeast(90.dp))
}

@Composable
private fun DesignedHeader(
    page: TitlePage, design: TitleDesign, height: Dp, ground: Color, pin: Boolean, entrance: State<Float>?,
    actions: Actions, onBack: () -> Unit,
) {
    val item = page.item
    val cinema = design.layout == TitleLayout.CINEMA
    val glass = design.layout == TitleLayout.GLASS
    val tv = television()
    val images = remember(item) {
        listOfNotNull(item.backdropUrl, item.thumbUrl, item.posterUrl).filter(String::isNotBlank).distinct()
    }
    var index by remember(images) { mutableIntStateOf(0) }
    val image = images.getOrNull(index)
    val frame = if (image == null && !LocalSample.current) 0.dp else height
    val inset = if (tv) 36.dp else 16.dp
    val glow = rememberBackdrop(enabled = glass && image != null && !LocalSample.current)
    Box(Modifier.fillMaxWidth()) {
        if (frame > 0.dp) {
            val extra = if (glass) 116.dp else 0.dp
            Box(Modifier.fillMaxWidth().height(frame + extra)
                .then(if (glow == null) Modifier else Modifier.hazeSource(glow))) {
                if (image != null) AsyncImage(
                    sized(image, 1920), null, contentScale = ContentScale.Crop, alignment = PhotoTop,
                    modifier = Modifier.matchParentSize().reveal(entrance, TitleStage.Artwork),
                    onError = { if (images.getOrNull(index) == image) index++ },
                ) else Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Aurel.accent, Aurel.card))))
                Box(Modifier.matchParentSize().background(remember(ground) { coverShade(ground) }))
            }
        }
        val space = if (frame == 0.dp) Modifier.windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = if (tv) 24.dp else 62.dp) else Modifier.padding(
                top = if (glass && page.hasPlay && !pin) frame - 32.dp else frame,
            )
        val line = Modifier.reveal(entrance, TitleStage.Actions)
        val facts = Modifier.reveal(entrance, TitleStage.Details)
        val title = Modifier.reveal(entrance, TitleStage.Logo)
        if (glass) {
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = 760.dp).fillMaxWidth().then(space)
                .padding(horizontal = inset, vertical = 8.dp)) {
                CompositionLocalProvider(LocalBackdrop provides glow) {
                    GlassPanel(page, design, actions, pin, ground, height, title, line, facts)
                }
            }
        } else {
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = 920.dp).fillMaxWidth()
                .then(if (frame == 0.dp) space else Modifier.padding(top = (frame - if (cinema) 85.dp else 10.dp).coerceAtLeast(42.dp))),
                horizontalAlignment = if (cinema) Alignment.CenterHorizontally else Alignment.Start) {
                Column(Modifier.padding(horizontal = inset).fillMaxWidth().then(title),
                    horizontalAlignment = if (cinema) Alignment.CenterHorizontally else Alignment.Start) {
                    TitleLogo(item, height, actions, start = !cinema, showArtwork = design.logo)
                }
                Info(page, cinema, facts.padding(horizontal = inset, vertical = 9.dp))
                if (cinema) {
                    val controls = line.padding(horizontal = inset).widthIn(max = 480.dp).fillMaxWidth()
                    if (tv) {
                        Column(controls) {
                            if (page.hasPlay) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PlayButton(page, actions, Modifier.weight(1f))
                                    Restart(page, actions)
                                }
                                Progress(page)
                            }
                            Tools(page, Modifier.fillMaxWidth().padding(top = 6.dp))
                        }
                    } else TouchChoices(page, actions, false, controls, pinned = pin)
                } else {
                    page.sets.firstOrNull { (_, titles) -> titles.any { it.id == item.id } }?.let { (set, _) ->
                        Row(facts.padding(horizontal = inset).clip(RoundedCornerShape(12.dp)).tvFocus()
                            .clickable(role = Role.Button) { actions.open(set) }.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(LibraryIcons.Layers, null, Modifier.size(18.dp), tint = Aurel.text)
                            Text(set.name, color = Aurel.text, style = MaterialTheme.typography.titleSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    PanoramaActions(page, actions, pin, inset, line)
                }
                Synopsis(item, facts.padding(horizontal = inset - 16.dp))
            }
        }
        DetailBack(onBack)
    }
}

/** Keep the logo, resumption point and episode controls on one coloured surface. */
@Composable
private fun GlassPanel(
    page: TitlePage, design: TitleDesign, actions: Actions, pin: Boolean, ground: Color, height: Dp,
    title: Modifier, line: Modifier, facts: Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    val tint = lerp(ground, Color.White, 0.09f)
    val play = page.hasPlay && !pin
    val item = page.item
    Box(Modifier.fillMaxWidth()) {
        // Put the whole button inside its parent so both halves receive touch events.
        Column(Modifier.fillMaxWidth().padding(top = if (play) 32.dp else 0.dp).glass(shape, tint, opacity = 0.68f)
            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.11f), Color.Transparent, ground.copy(alpha = 0.36f))))
            .padding(top = if (play) 34.dp else 18.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val poster = item.posterUrl?.takeIf { it.isNotBlank() && it != item.backdropUrl && item.backdropUrl != null }
                if (poster != null) {
                    AsyncImage(poster, null, contentScale = ContentScale.Crop,
                        modifier = title.width(69.dp).height(102.dp).clip(RoundedCornerShape(11.dp)))
                }
                Column(Modifier.weight(1f)) {
                    Column(title) { TitleLogo(item, height, actions, start = true, showArtwork = design.logo) }
                    Info(page, false, facts.padding(top = 7.dp))
                }
            }
            if (play && (page.resumable || page.item.kind == ItemKind.SERIES)) {
                Column(line.padding(horizontal = 17.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(playLabel(item, page.target), Modifier.weight(1f), color = Aurel.text,
                            style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Restart(page, actions)
                    }
                    Progress(page)
                }
            }
            Tools(page, line.padding(horizontal = 14.dp).padding(top = 10.dp)
                .fillMaxWidth().background(Color.Black.copy(alpha = 0.22f), RoundedCornerShape(18.dp)))
            Synopsis(item, facts)
        }
        if (play) Box(
            line.align(Alignment.TopEnd).padding(end = 18.dp).size(64.dp)
                .tvFocus(initial = true, frame = true, corner = 32.dp).clip(CircleShape)
                .background(if (page.target != null) Color.White else Aurel.muted)
                .clickable(role = Role.Button) { page.play(actions) }
                .semantics { if (page.target == null) disabled() },
            contentAlignment = Alignment.Center,
        ) { Icon(PlayerIcons.Play, playLabel(item, page.target), tint = Color.Black, modifier = Modifier.size(28.dp)) }
    }
}

@Composable
private fun Info(page: TitlePage, center: Boolean, modifier: Modifier) {
    val item = page.item
    val words = timeWords()
    val tech = item.tech ?: page.target?.tech
    val align = if (center) Alignment.CenterHorizontally else Alignment.Start
    val facts = listOfNotNull(
        item.episodeLabel, item.year?.toString(), item.runtimeMs?.takeIf { it > 0 }?.let(words::duration),
        item.officialRating?.takeIf { it.isNotBlank() }, tech?.quality ?: item.resolution,
        item.critics?.takeIf { it > 0 }?.let { stringResource(R.string.facts_critics, it.roundToInt().toString()) },
    )
    Column(modifier.fillMaxWidth(), horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp, align),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            item.rating?.takeIf { it > 0 }?.let { rating ->
                val gold = Color(0xFFFFD16A)
                Row(Modifier.background(gold, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(PlayerIcons.Star, stringResource(R.string.sort_rating), Modifier.size(13.dp), tint = Color.Black)
                    Text("%.1f".format(Locale.ROOT, rating), color = Color.Black, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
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
                textAlign = if (center) TextAlign.Center else TextAlign.Start, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Progress(page: TitlePage) {
    if (page.resumable) page.target?.progress?.let { Watched(it, height = 3.dp) }
}

@Composable
private fun PlayButton(page: TitlePage, actions: Actions, modifier: Modifier = Modifier, compact: Boolean = false) {
    TextAction(playLabel(page.item, page.target), { page.play(actions) }, modifier,
        icon = PlayerIcons.Play, padding = if (compact) 18.dp else 10.dp, corner = if (compact) 28.dp else 16.dp,
        solid = true, initial = true, ready = page.target != null, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Restart(page: TitlePage, actions: Actions) {
    if (page.resumable) page.target?.let { target ->
        RoundAction(PlayerIcons.Reset, stringResource(R.string.play_from_start)) { actions.play(target, true) }
    }
}

@Composable
private fun PanoramaActions(page: TitlePage, actions: Actions, pin: Boolean, inset: Dp, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = inset, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!pin && page.hasPlay) {
                PlayButton(page, actions, Modifier.widthIn(max = 250.dp), compact = true)
                Restart(page, actions)
            }
            ChoicesFor(page, actions)
        }
        if (!pin) Box(Modifier.padding(horizontal = inset)) { Progress(page) }
    }
}

@Composable
private fun Tools(page: TitlePage, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        ChoicesFor(page)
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
        .background(if (state?.checked == true) Color.White else Aurel.line)
        .border(1.dp, Aurel.line2, CircleShape).then(action), contentAlignment = Alignment.Center) {
        Icon(icon, name, Modifier.size(22.dp), tint = if (state?.checked == true) Color.Black else Aurel.text)
    }
}
