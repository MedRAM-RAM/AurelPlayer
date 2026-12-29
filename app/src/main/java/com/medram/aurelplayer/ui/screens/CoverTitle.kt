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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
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

/**
 * The magazine cover: the picture with a hard edge and its year in the corner as an issue has its date, the logo across
 * that edge, and on the solid colour under or beside it the ratings as big numbers, the choices with Play first, the
 * story, the details of the file and the faces.
 */
@Composable
internal fun CoverHead(page: TitlePage, actions: Actions, width: Dp, room: Dp, wide: Boolean, lowest: Dp, faces: Boolean, entrance: State<Float>?) {
    if (wide) WideCover(page, actions, width, room, lowest, faces, entrance) else TallCover(page, actions, width, room, faces, entrance)
}

@Composable
private fun TallCover(page: TitlePage, actions: Actions, width: Dp, room: Dp, faces: Boolean, entrance: State<Float>?) {
    val item = page.item
    val (image, failed) = rememberHeadPicture(item)
    val logo = min(min(width * 0.3f, room * 0.16f), 130.dp)
    val picture = if (image == null && !LocalSample.current) 96.dp else TitleLayout.COVER.coverHeight(width, room)
    Column(Modifier.fillMaxWidth()) {
        // The logo starts on the picture and ends on the colour.
        Box(Modifier.fillMaxWidth().height(picture + logo * 0.55f)) {
            Box(Modifier.fillMaxWidth().height(picture).reveal(entrance, TitleStage.Artwork)) {
                CoverPicture(image, failed, Modifier.matchParentSize())
                Year(item, Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 20.dp, vertical = 8.dp))
            }
            CoverLogo(item, actions, min(width * 0.78f, 340.dp), logo, Alignment.BottomStart,
                Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp).reveal(entrance, TitleStage.Logo))
        }
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
            Ratings(page, 34.sp, Modifier.padding(top = 10.dp).reveal(entrance, TitleStage.Details))
            CoverChoices(page, actions, Modifier.padding(top = 10.dp).offset(x = (-9).dp).reveal(entrance, TitleStage.Actions))
            EpisodeLine(item, Modifier.padding(top = 6.dp))
            Kinds(page, Modifier.padding(top = 6.dp))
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
    val logo = min((room - places) * 0.22f, 124.dp)
    val top = logo + 24.dp
    var focused by remember(page.people) { mutableStateOf<Person?>(null) }
    Box(Modifier.fillMaxWidth().heightIn(min = lowest)) {
        Row(Modifier.matchParentSize()) {
            Spacer(Modifier.width(column))
            Box(Modifier.weight(1f).fillMaxHeight().reveal(entrance, TitleStage.Artwork)) {
                CoverPicture(image, failed, Modifier.matchParentSize())
                Year(item, Modifier.align(Alignment.BottomEnd).padding(horizontal = 24.dp, vertical = 10.dp))
            }
        }
        Column(Modifier.width(column).padding(top = places + top, bottom = 10.dp)) {
            Column(Modifier.padding(start = 32.dp, end = 24.dp)) {
                Ratings(page, 34.sp, Modifier.padding(top = 6.dp).reveal(entrance, TitleStage.Details))
                CoverChoices(page, actions, Modifier.padding(top = 4.dp).offset(x = (-9).dp).reveal(entrance, TitleStage.Actions))
                EpisodeLine(item, Modifier)
                Kinds(page, Modifier.padding(top = 4.dp))
                Box(Modifier.reveal(entrance, TitleStage.Details)) {
                    val actor = focused
                    val story: @Composable () -> Unit = { Synopsis(item, Modifier, lines = 2, inset = 0.dp) }
                    if (actor == null) story() else key(actor.id) { ActorStory(actor, story) }
                }
                SmallPrint(page, Modifier)
            }
            if (faces) Box(Modifier.onFocusChanged { if (!it.hasFocus) focused = null }) {
                CoverCast(page.people, 84.dp, 62.dp, named = false, start = 32.dp, { focused = it }) { actions.go(Route.Person(it.id.toString(), it.name)) }
            }
        }
        // Across the edge of the two halves.
        val span = min(column * 0.9f, 400.dp)
        CoverLogo(item, actions, span, logo, Alignment.BottomCenter,
            Modifier.padding(start = column + 20.dp - span / 2, top = places + 12.dp).reveal(entrance, TitleStage.Logo))
    }
}

@Composable
private fun CoverLogo(item: Item, actions: Actions, width: Dp, height: Dp, align: Alignment, modifier: Modifier) {
    TitleArt(item, width, height, modifier.toSeries(item, actions), align,
        style = MaterialTheme.typography.displayLarge.copy(fontFamily = lalezar, fontWeight = FontWeight.Normal))
}

/** The year in the picture's corner, readable on a bright picture too. */
@Composable
private fun Year(item: Item, modifier: Modifier) {
    val year = item.year ?: return
    Text(year.toString(), modifier, color = Color.White,
        style = TextStyle(fontFamily = lalezar, fontSize = 26.sp, shadow = Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 12f)))
}

/** Play first, the other choices after it. */
@Composable
private fun CoverChoices(page: TitlePage, actions: Actions, modifier: Modifier) {
    val play = remember { FocusRequester() }
    FlowRow(modifier.entersAtPlay(play, page.hasPlay), itemVerticalAlignment = Alignment.CenterVertically) {
        if (page.hasPlay) PlayMark(page, actions, Modifier.padding(end = 8.dp).focusRequester(play))
        FavoriteIcon(page)
        WatchedIcon(page)
        RestIcons(page, actions)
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

@Composable
private fun EpisodeLine(item: Item, modifier: Modifier) {
    if (item.seriesName == null) return
    val words = timeWords()
    Text(listOfNotNull(item.episodeLabel?.let(words::name), item.name).joinToString(DOT), modifier, color = Color.White,
        style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** Each site's rating as a large number with the site's mark under it. */
@Composable
private fun Ratings(page: TitlePage, size: TextUnit, modifier: Modifier) {
    val all = ratingsOf(page)
    if (all.isEmpty()) return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        all.forEach { rating ->
            Column(Modifier.rating(rating)) {
                RatingNumber(rating.value, size)
                SiteMark(rating, 18.dp)
            }
        }
    }
}

@Composable
private fun Kinds(page: TitlePage, modifier: Modifier) {
    val words = timeWords()
    val item = page.item
    val line = (item.genres.filter(String::isNotBlank).distinct().take(2).map(words::name) + listOfNotNull(
        item.runtimeMs?.takeIf { it > 0 }?.let(words::duration), item.officialRating?.takeIf(String::isNotBlank))).joinToString(DOT)
    if (line.isNotEmpty()) Text(line, modifier, color = Color.White, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** What the file is, below the story. */
@Composable
private fun SmallPrint(page: TitlePage, modifier: Modifier) {
    val line = videoDetails(page)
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
