package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.Job
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.*
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.lalezar

/**
 * The cinema one-sheet: the whole picture fading into its own dark, everything on one centred axis. The line that sold
 * the film at the top; then the year, the logo, the ratings, the choices around Play, and at the foot the billing block,
 * whose names lead to their pages, and the fine print.
 */
@Composable
internal fun SheetHead(page: TitlePage, actions: Actions, width: Dp, room: Dp, wide: Boolean, lowest: Dp, ground: Color, entrance: State<Float>?) {
    val item = page.item
    val (image, failed) = rememberHeadPicture(item)
    val bare = image == null && !LocalSample.current
    val picture = if (bare) 0.dp else if (wide) lowest else TitleLayout.SHEET.coverHeight(width, room)
    Box(Modifier.fillMaxWidth().heightIn(min = lowest)) {
        if (!bare) Box(Modifier.fillMaxWidth().height(picture).reveal(entrance, TitleStage.Artwork)) {
            if (image != null) AsyncImage(sized(image, 1920), null, contentScale = ContentScale.Crop, alignment = PhotoTop,
                modifier = Modifier.matchParentSize(), onError = { failed(image) })
            else Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Aurel.accent, Aurel.card))))
            Box(Modifier.matchParentSize().background(remember(ground, wide) {
                Brush.verticalGradient(
                    0f to Color(0xB3000000), 0.22f to Color.Transparent, (if (wide) 0.36f else 0.55f) to Color.Transparent,
                    (if (wide) 0.74f else 0.86f) to ground.copy(alpha = 0.88f), 1f to ground,
                )
            }))
        }
        Column(
            Modifier.fillMaxWidth().heightIn(min = lowest), verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val top = if (wide) Modifier.padding(top = maxOf(20.dp, LocalHead.current + 4.dp)) else Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 52.dp)
            Box(top.padding(horizontal = 40.dp).reveal(entrance, TitleStage.Logo)) {
                item.tagline?.let {
                    Text(it, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = lalezar, fontSize = 25.sp, lineHeight = 1.3.em, textDirection = TextDirection.Content))
                }
            }
            Column(Modifier.widthIn(max = 860.dp).fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                item.year?.let {
                    Text(it.toString(), Modifier.reveal(entrance, TitleStage.Logo), color = Color.White.copy(alpha = 0.86f),
                        style = TextStyle(fontFamily = lalezar, fontSize = 22.sp, letterSpacing = 0.18.em))
                }
                if (item.seriesName != null) {
                    val words = timeWords()
                    Text(listOfNotNull(item.episodeLabel?.let(words::name), item.name).joinToString(DOT), color = Color.White,
                        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val logo = if (wide) min(450.dp, width * 0.5f) else min(340.dp, width - 48.dp)
                TitleArt(item, logo, min(if (wide) 92.dp else 108.dp, room * 0.18f), Modifier.toSeries(item, actions).reveal(entrance, TitleStage.Logo),
                    style = MaterialTheme.typography.displayMedium.copy(fontFamily = lalezar, fontWeight = FontWeight.Normal))
                SheetRatings(page, Modifier.padding(top = 10.dp).reveal(entrance, TitleStage.Details))
                SheetChoices(page, actions, Modifier.padding(top = 6.dp).reveal(entrance, TitleStage.Actions))
                Billing(page.people, actions, Modifier.padding(top = 6.dp).reveal(entrance, TitleStage.Details))
                FinePrint(page, Modifier.padding(top = 4.dp).reveal(entrance, TitleStage.Details))
            }
        }
    }
}

/** Each site's mark with its number beside it, in one centred line. */
@Composable
private fun SheetRatings(page: TitlePage, modifier: Modifier) {
    val all = ratingsOf(page)
    if (all.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
        all.forEach { rating ->
            Row(Modifier.rating(rating), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                SiteMark(rating, 18.dp)
                RatingNumber(rating.value, 22.sp)
            }
        }
    }
}

/** Play in the very middle, the other choices shared out on its two sides. */
@Composable
private fun SheetChoices(page: TitlePage, actions: Actions, modifier: Modifier) {
    val play = remember { FocusRequester() }
    Row(modifier.widthIn(max = 520.dp).fillMaxWidth().entersAtPlay(play, page.hasPlay), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
            FavoriteIcon(page)
            WatchedIcon(page)
        }
        if (page.hasPlay) PlayMark(page, actions, Modifier.padding(horizontal = 6.dp).focusRequester(play))
        FlowRow(Modifier.weight(1f)) { RestIcons(page, actions) }
    }
}

/** The bottom of a poster: what kind of film it is, and what the file is. */
@Composable
private fun FinePrint(page: TitlePage, modifier: Modifier) {
    val item = page.item
    val words = timeWords()
    val kind = listOfNotNull(
        item.genres.firstOrNull(String::isNotBlank)?.let(words::name), item.runtimeMs?.takeIf { it > 0 }?.let(words::duration),
        item.officialRating?.takeIf(String::isNotBlank),
    ).joinToString(DOT)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        listOf(kind to 0.8f, videoDetails(page) to 0.66f).forEach { (line, strength) ->
            if (line.isNotEmpty()) Text(line, color = Color.White.copy(alpha = strength), style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The players on the first lines, then who made it: a small word for the part and the name, as under a film poster. */
@Composable
private fun Billing(people: List<Person>, actions: Actions, modifier: Modifier) {
    val cast = people.filter { it.job == null }.take(if (television()) 4 else 3)
    val crew = listOf(Job.COMPOSER, Job.PRODUCER, Job.WRITER, Job.DIRECTOR).mapNotNull { job -> people.firstOrNull { it.job == job } }
    val open = { person: Person -> actions.go(Route.Person(person.id.toString(), person.name)) }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (cast.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.Center) {
            val starring = stringResource(R.string.billing_cast)
            val and = stringResource(R.string.billing_and)
            cast.forEachIndexed { index, person -> Credit(if (index == 0) starring else and, person.name) { open(person) } }
        }
        if (crew.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.Center) {
            val parts = mapOf(Job.COMPOSER to R.string.job_composer, Job.PRODUCER to R.string.job_producer, Job.WRITER to R.string.job_writer, Job.DIRECTOR to R.string.job_director)
            crew.forEach { person -> Credit(stringResource(parts.getValue(person.job!!)), person.name) { open(person) } }
        }
    }
}

@Composable
private fun Credit(part: String, name: String, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    Row(
        Modifier.padding(horizontal = 3.dp).tvFocus(ring = false)
            .background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
            .clickable(touches, indication = null, role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) {}
            .padding(horizontal = 5.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(part, Modifier.alignByBaseline(), color = if (focused) Color(0xFF555555) else Color.White.copy(alpha = 0.66f),
            style = MaterialTheme.typography.labelSmall)
        Text(name, Modifier.alignByBaseline(), color = if (focused) Color.Black else Color.White,
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
