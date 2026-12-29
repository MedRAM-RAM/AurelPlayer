package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.framed
import com.medram.aurelplayer.ui.components.pressable
import com.medram.aurelplayer.ui.looks.*
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.lalezar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The magazine cover: the picture with a hard edge, the title printed huge across that edge, and on the solid colour
 * under or beside it the big numbers, the button, the story and the faces.
 */
@Composable
internal fun CoverHead(page: TitlePage, actions: Actions, width: Dp, room: Dp, wide: Boolean, lowest: Dp, faces: Boolean, entrance: State<Float>?) {
    if (wide) WideCover(page, actions, width, room, lowest, faces, entrance) else TallCover(page, actions, width, room, faces, entrance)
}

@Composable
private fun TallCover(page: TitlePage, actions: Actions, width: Dp, room: Dp, faces: Boolean, entrance: State<Float>?) {
    val item = page.item
    val (image, failed) = rememberHeadPicture(item)
    val size = min(min(width * 0.29f, room * 0.15f), 130.dp)
    val picture = if (image == null && !LocalSample.current) 96.dp else TitleLayout.COVER.coverHeight(width, room)
    Column(Modifier.fillMaxWidth()) {
        // The title starts on the picture and ends on the colour.
        // Arabic letters stand well above the foot of their line, so the box reaches deeper than the eye would think.
        Box(Modifier.fillMaxWidth().height(picture + size * 0.78f)) {
            CoverPicture(image, failed, Modifier.fillMaxWidth().height(picture).reveal(entrance, TitleStage.Artwork))
            Masthead(item, actions, size, Alignment.BottomStart, TextAlign.Start,
                Modifier.align(Alignment.BottomStart).fillMaxWidth().height(size * 2.1f).padding(horizontal = 18.dp).reveal(entrance, TitleStage.Logo))
        }
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
            EpisodeLine(item)
            Figures(page, 34.sp, Modifier.padding(top = 6.dp).reveal(entrance, TitleStage.Details))
            if (page.hasPlay) PlayWord(page, actions, Modifier.padding(top = 6.dp).offset(x = (-10).dp).reveal(entrance, TitleStage.Actions))
            val icons: @Composable RowScope.() -> Unit = { FavoriteIcon(page); WatchedIcon(page); RestIcons(page, actions) }
            val line = Modifier.padding(top = 8.dp).fillMaxWidth().reveal(entrance, TitleStage.Actions)
            // Beside the icons on a wide enough phone, above them on a narrow one.
            if (width >= 380.dp) Row(line, verticalAlignment = Alignment.CenterVertically) {
                Kinds(page, Modifier.weight(1f))
                icons()
            } else Column(line) {
                Kinds(page, Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { icons() }
            }
        }
        Column(Modifier.reveal(entrance, TitleStage.Details)) {
            Synopsis(item, Modifier.widthIn(max = 560.dp).padding(horizontal = 4.dp))
            SmallPrint(page, Modifier.padding(horizontal = 20.dp))
            if (faces) CoverCast(page.people, 108.dp, 84.dp, named = true, start = 20.dp, {}) { actions.go(Route.Person(it.id.toString(), it.name)) }
        }
    }
}

@Composable
private fun WideCover(page: TitlePage, actions: Actions, width: Dp, room: Dp, lowest: Dp, faces: Boolean, entrance: State<Float>?) {
    val item = page.item
    val (image, failed) = rememberHeadPicture(item)
    val column = (width * 0.44f).coerceIn(320.dp, 460.dp)
    // With the bar across the top a television leaves less than 500 dp, and the faces have to stay on it.
    // They lie over the picture; what is written starts under them.
    val places = LocalHead.current
    val size = min((room - places) * 0.22f, 128.dp)
    val top = size * 1.28f
    var focused by remember(page.people) { mutableStateOf<Person?>(null) }
    Box(Modifier.fillMaxWidth().heightIn(min = lowest)) {
        Row(Modifier.matchParentSize()) {
            Spacer(Modifier.width(column))
            CoverPicture(image, failed, Modifier.weight(1f).fillMaxHeight().reveal(entrance, TitleStage.Artwork))
        }
        Column(Modifier.width(column).padding(top = places + top, bottom = 10.dp)) {
            Column(Modifier.padding(start = 32.dp, end = 24.dp)) {
                EpisodeLine(item)
                Figures(page, 36.sp, Modifier.reveal(entrance, TitleStage.Details))
                Kinds(page, Modifier.padding(top = 4.dp))
                Box(Modifier.padding(top = 4.dp).reveal(entrance, TitleStage.Details)) {
                    val actor = focused
                    val story: @Composable () -> Unit = { Synopsis(item, Modifier, lines = 2, inset = 0.dp) }
                    if (actor == null) story() else key(actor.id) { ActorStory(actor, story) }
                }
                if (page.hasPlay) PlayWord(page, actions, Modifier.offset(x = (-10).dp).reveal(entrance, TitleStage.Actions))
                Row(Modifier.padding(top = 6.dp).reveal(entrance, TitleStage.Actions)) { FavoriteIcon(page); WatchedIcon(page); RestIcons(page, actions) }
            }
            if (faces) Box(Modifier.padding(top = 6.dp).onFocusChanged { if (!it.hasFocus) focused = null }) {
                CoverCast(page.people, 84.dp, 62.dp, named = false, start = 32.dp, { focused = it }) { actions.go(Route.Person(it.id.toString(), it.name)) }
            }
        }
        // Across the edge of the two halves.
        val span = min(column + 180.dp, 600.dp)
        Masthead(item, actions, size, Alignment.BottomCenter, TextAlign.Center,
            Modifier.padding(start = (column + 20.dp - span / 2).coerceAtLeast(16.dp), top = places).width(span).height(top).reveal(entrance, TitleStage.Logo))
    }
}

@Composable
private fun CoverPicture(image: String?, failed: (String) -> Unit, modifier: Modifier) {
    Box(modifier) {
        if (image != null) AsyncImage(sized(image, 1920), null, contentScale = ContentScale.Crop, alignment = PhotoTop,
            modifier = Modifier.matchParentSize(), onError = { failed(image) })
        else if (LocalSample.current) Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Aurel.accent, Aurel.card))))
        // Only for the clock and the back arrow.
        if (!television()) Box(Modifier.fillMaxWidth().height(88.dp).background(Brush.verticalGradient(listOf(Color(0x80000000), Color.Transparent))))
    }
}

/** The name as a masthead; a long one is set smaller so that it stays whole. */
@Composable
private fun Masthead(item: Item, actions: Actions, size: Dp, align: Alignment, textAlign: TextAlign, modifier: Modifier) {
    val largest = with(LocalDensity.current) { size.toSp() }
    Box(modifier, contentAlignment = align) {
        Text(
            item.seriesName ?: item.name, modifier = Modifier.toSeries(item, actions), color = Color.White, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = textAlign,
            autoSize = TextAutoSize.StepBased(minOf(30f, largest.value).sp, largest, 2.sp),
            style = TextStyle(fontFamily = lalezar, lineHeight = 1.1.em, textDirection = TextDirection.Content),
        )
    }
}

@Composable
private fun EpisodeLine(item: Item) {
    if (item.seriesName == null) return
    val words = timeWords()
    Text(listOfNotNull(item.episodeLabel?.let(words::name), item.name).joinToString(DOT), color = Color.White,
        style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** What a reader looks for first, as large numbers with their names under them. */
@Composable
private fun Figures(page: TitlePage, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier) {
    val item = page.item
    val all = listOfNotNull(
        item.rating?.takeIf { it > 0 }?.let { "%.1f".format(Locale.ROOT, it) to stringResource(R.string.sort_rating) },
        item.runtimeMs?.takeIf { it > 0 }?.let { ((it + 30_000) / 60_000).toString() to stringResource(R.string.fig_minutes) },
        item.year?.let { it.toString() to stringResource(R.string.fig_year) },
        ((item.tech ?: page.target?.tech)?.quality ?: item.resolution)?.let { it to stringResource(R.string.fig_quality) },
    )
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        all.forEach { (value, name) ->
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(value, color = Color.White, maxLines = 1,
                    style = TextStyle(fontFamily = lalezar, fontSize = size, lineHeight = size, textDirection = TextDirection.Ltr,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                // The numbers' face leaves a deep foot under them, which the name moves into.
                Text(name, Modifier.offset(y = -(size.value * 0.16f).dp), color = Color.White.copy(alpha = 0.84f),
                    style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Kinds(page: TitlePage, modifier: Modifier) {
    val words = timeWords()
    val item = page.item
    val line = (item.genres.filter(String::isNotBlank).distinct().take(2).map(words::name) + listOfNotNull(item.officialRating?.takeIf(String::isNotBlank))).joinToString(DOT)
    Text(line, modifier, color = Color.White, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** Picture, sound and subtitles, and what the critics gave. */
@Composable
private fun SmallPrint(page: TitlePage, modifier: Modifier) {
    val words = timeWords()
    val tech = page.item.tech ?: page.target?.tech
    val line = listOfNotNull(
        tech?.range, tech?.sound, subtitleFacts(tech),
        page.item.critics?.takeIf { it > 0 }?.let { stringResource(R.string.facts_critics, it.roundToInt().toString()) },
    ).joinToString(DOT) { words.name(it) }
    if (line.isNotEmpty()) Text(line, modifier.padding(bottom = 10.dp), color = Color.White.copy(alpha = 0.84f),
        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun CoverCast(
    people: List<Person>, width: Dp, height: Dp, named: Boolean, start: Dp, onFocus: (Person) -> Unit, onOpen: (Person) -> Unit,
) {
    if (people.isEmpty()) return
    LazyRow(contentPadding = PaddingValues(start = start, end = 16.dp, top = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(people, contentType = { "person" }) { person ->
            val touches = remember { MutableInteractionSource() }
            Column(Modifier.width(width).onFocusChanged { if (it.isFocused) onFocus(person) }.pressable({ onOpen(person) }, touches = touches)) {
                Box(Modifier.size(width, height).framed(touches, corner = 0.dp).background(Color.Black.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                    if (person.imageUrl == null) Text(person.name.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) },
                        style = MaterialTheme.typography.headlineSmall, color = Color.White.copy(alpha = 0.84f))
                    else AsyncImage(person.imageUrl, null, contentScale = ContentScale.Crop, alignment = PhotoTop, modifier = Modifier.fillMaxSize())
                }
                Text(person.name, Modifier.padding(top = 4.dp), color = Color.White, style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (named) person.role?.let {
                    Text(it, color = Color.White.copy(alpha = 0.84f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** On a television the story gives way to that of who the remote stands on, when the server knows one. */
@Composable
private fun ActorStory(actor: Person, otherwise: @Composable () -> Unit) {
    val client = LocalContext.current.app.client
    val person = rememberLoad(actor.id, cacheKey = "item:${actor.id}") { client.item(actor.id) }
    val story = (person.state as? Load.Ok)?.value?.overview?.takeIf(String::isNotBlank) ?: return otherwise()
    Text(story, Modifier.padding(top = 10.dp, bottom = 10.dp), color = Color.White, style = MaterialTheme.typography.bodyMedium,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}
