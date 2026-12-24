package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.TrailerActivity
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Arrival
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Part
import com.medram.aurelplayer.core.Standing
import com.medram.aurelplayer.core.Wish
import com.medram.aurelplayer.core.WishDetails
import com.medram.aurelplayer.core.WishSeason
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.looks.ChoiceRow
import com.medram.aurelplayer.ui.looks.Confirm
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.Entry
import com.medram.aurelplayer.ui.looks.LongEntry
import com.medram.aurelplayer.ui.looks.PhoneChoice
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.TitleFace
import com.medram.aurelplayer.ui.looks.TitleStyle
import com.medram.aurelplayer.ui.looks.TouchTitle
import com.medram.aurelplayer.ui.looks.day
import com.medram.aurelplayer.ui.looks.ground
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.looks.wallClock
import com.medram.aurelplayer.ui.looks.wholeFacts
import com.medram.aurelplayer.ui.looks.wideLook
import com.medram.aurelplayer.ui.theme.Aurel
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A title the library lacks, or has only a part of: what it is about, where it stands, and asking for it. */
@Composable
fun WishScreen(route: Route.Wish, actions: Actions, onHere: (UUID) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val aurel = ctx.app.aurel
    val load = rememberLoad(cacheKey = "wish:${route.imdb}", freshMs = 15_000) {
        worded(ctx) { aurel.title(route.imdb, route.series) }.also { know(it.wish) }
    }
    val seed = remember(route) { WishDetails(known(route.imdb) ?: Wish(route.imdb, route.series, route.name)) }
    val whole = (load.state as? Load.Ok)?.value
    val here by rememberUpdatedState(onHere)
    LaunchedEffect(whole?.item) { whole?.item?.takeIf { !route.stay }?.let(here) }
    ReloadOnChange(load.reload)
    val coming = if ((whole ?: seed).wish.standing == Standing.WANTED) (rememberArrivals().state as? Load.Ok)?.value?.items?.filter { it.imdb == route.imdb }.orEmpty() else emptyList()
    // What was on its way and is no longer has come, or was given up.
    val moving = coming.isNotEmpty()
    var moved by remember { mutableStateOf(false) }
    LaunchedEffect(moving) {
        if (moved && !moving) load.reload()
        moved = moving
    }
    WishContent(whole ?: seed, whole != null, (load.state as? Load.Fail)?.message, coming, rememberHost(), route.stay, rememberWishEdits(), actions, load.reload, onBack)
}

/** The page's own windows. */
private sealed interface Open {
    data object Parts : Open
    /** Seasons to tick, with these ticked already. */
    data class Seasons(val picked: List<Int> = emptyList()) : Open
    data class Season(val season: WishSeason) : Open
    data object TakeBack : Open
}

private class Deed(val icon: ImageVector, val name: String, val run: () -> Unit)

/** [whole] is false while only the list it was opened from has told of the title; [failure] is why that stayed so. */
@Composable
internal fun WishContent(
    details: WishDetails, whole: Boolean, failure: String?, coming: List<Arrival>, host: Host, stay: Boolean, edits: WishEdits, actions: Actions, onReload: () -> Unit, onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val look = LocalLook.current
    val scope = rememberCoroutineScope()
    val words = timeWords()
    val wish = details.wish
    val asks = (host as? Host.Aurel)?.asks == true
    val rules = (host as? Host.Aurel)?.rules == true
    val picks = (host as? Host.Aurel)?.picks == true
    val tv = television()
    var window by remember { mutableStateOf<Open?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    fun run(done: Int?, block: suspend () -> Unit) {
        window = null
        if (busy) return
        busy = true
        note = null
        scope.launch {
            note = try {
                block()
                onReload()
                done?.let(ctx::getString)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ctx.getString(e.reason)
            }
            busy = false
        }
    }
    fun ask(part: Part = Part.ALL, seasons: List<Int> = emptyList()) = run(if (tv) R.string.wish_asked_tv else R.string.wish_asked) { edits.ask(wish, details.seasons.sumOf { it.have }, part, seasons) }

    val wanted = wish.standing == Standing.WANTED
    val left = details.seasons.filter { !it.here && !it.wanted }
    val item = details.item
    val trailer = details.trailer
    val watch = item?.let { Deed(PlayerIcons.Play, stringResource(R.string.wish_watch)) { actions.go(Route.Detail(it.toString())) } }
    val more = if (asks && wish.series && left.isNotEmpty() && (stay || wish.standing != Standing.NONE)) Deed(PlayerIcons.Plus, stringResource(R.string.wish_ask_more)) { window = Open.Seasons() } else null
    val again = if (wanted && asks) Deed(PlayerIcons.Search, stringResource(R.string.wish_search_short)) { run(R.string.request_searching) { edits.searchAgain(wish.imdb) } } else null
    // What was asked for is followed on the phone.
    val follow = if (wanted && !tv) Deed(LibraryIcons.Inbox, stringResource(R.string.wish_follow)) { actions.go(Route.Requests) } else null
    val main = when {
        asks && wish.standing == Standing.NONE && !stay -> Deed(PlayerIcons.Plus, stringResource(if (wish.series) R.string.wish_ask_series else R.string.wish_ask_film)) { if (wish.series) window = Open.Parts else ask() }
        stay && more != null -> more
        else -> watch ?: follow ?: more ?: again
    }
    val noApp = stringResource(R.string.menu_no_app)
    val context = LocalContext.current
    val others = listOfNotNull(
        if (failure != null) Deed(LibraryIcons.Refresh, stringResource(R.string.retry), onReload) else null,
        if (trailer != null) Deed(LibraryIcons.Film, stringResource(R.string.wish_trailer_short)) {
            note = if (TrailerActivity.open(context, "https://www.youtube.com/watch?v=$trailer", wish.name)) null else noApp
        } else null,
        more.takeIf { it != main },
        again.takeIf { it != main },
        if (picks && !(stay && wish.series)) Deed(LibraryIcons.List, stringResource(R.string.releases_short)) { actions.go(Route.Releases(wish.imdb, wish.series, wish.name, add = wish.standing == Standing.NONE)) } else null,
        if (wanted && rules) Deed(PlayerIcons.Close, stringResource(R.string.wish_back_short)) { window = Open.TakeBack } else null,
    )
    // The seasons to choose from come with the whole title.
    val ready = !busy && (whole || failure != null || !wish.series || main == follow || main == again)

    val face = TitleFace(
        remember(details) { details.asItem() }, wishFacts(details), wishRating(details),
        choices = { start, modifier ->
            val side = if (start) TextAlign.Start else TextAlign.Center
            Column(modifier.then(if (wideLook()) Modifier.width(330.dp) else Modifier.widthIn(max = 420.dp)), horizontalAlignment = if (start) Alignment.Start else Alignment.CenterHorizontally) {
                val moving = coming.firstOrNull()
                (moving?.let { arrivalLine(it) } ?: standingLine(details))?.let {
                    Text(it.lines().joinToString("\n") { line -> line.wholeFacts() }, Modifier.padding(bottom = if (moving != null) 8.dp else 14.dp), style = MaterialTheme.typography.bodyMedium, color = Color.White, textAlign = side)
                }
                if (moving != null) Way(moving.progress, Modifier.padding(bottom = 16.dp))
                if (main != null) TextAction(
                    main.name, main.run, Modifier.fillMaxWidth(), icon = main.icon, corner = if (start) 8.dp else 14.dp, solid = true, initial = television(), ready = ready,
                    style = MaterialTheme.typography.titleMedium,
                )
                (note ?: failure)?.let {
                    Text(it, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), textAlign = side)
                }
                if (others.isNotEmpty()) Row(Modifier.padding(top = 8.dp).fillMaxWidth()) {
                    others.forEach { PhoneChoice(it.icon, it.name, Modifier.weight(1f)) { if (!busy) it.run() } }
                }
            }
        },
        sections = { wide -> wishSections(details, wide) { window = Open.Season(it) } },
    )
    TouchTitle(
        face, onBack,
        when (look) {
            Look.WALL -> TitleStyle(look.ground, cover = 0.5f, start = true)
            Look.INDEX -> TitleStyle(look.ground, cover = 0.51f, start = true, written = true)
            Look.TONIGHT -> TitleStyle(look.ground, cover = 0.54f, start = true)
            Look.STAGE, Look.CLASSIC -> TitleStyle(look.ground)
        },
    )

    val opened = window ?: return
    PlateDialog({ window = null }) {
        when (opened) {
            Open.Parts -> Parts(details, onPick = { window = Open.Seasons() }) { ask(it) }
            is Open.Seasons -> Seasons(details, opened.picked) { ask(seasons = it) }
            is Open.Season -> Plate(stringResource(R.string.season_number, opened.season.number.toString()), seasonLine(opened.season)) {
                val season = opened.season
                val tv = television()
                if (asks && season in left) Entry(stringResource(R.string.season_ask), PlayerIcons.Plus, initial = tv) { ask(seasons = listOf(season.number)) }
                if (asks && season.wanted) Entry(stringResource(R.string.request_search), PlayerIcons.Search, initial = tv) { run(R.string.request_searching) { edits.searchAgain(wish.imdb) } }
                if (picks && season.aired > 0) Entry(stringResource(R.string.releases), LibraryIcons.List) { window = null; actions.go(Route.Releases(wish.imdb, true, wish.name, season.number, add = !season.here && !season.wanted)) }
                if (watch != null && season.have > 0) Entry(watch.name, watch.icon, initial = tv && !asks) { window = null; watch.run() }
                if (left.size > 1 && asks && season in left) Entry(stringResource(R.string.part_pick), LibraryIcons.ListAdd) { window = Open.Seasons(listOf(season.number)) }
            }
            Open.TakeBack -> Confirm(
                stringResource(R.string.request_take_back), stringResource(R.string.request_take_back_text, words.name(wish.name)), null, stringResource(R.string.request_take_back), ready = true,
                out = stringResource(R.string.back), onCancel = { window = null },
            ) { run(null) { edits.takeBack(wish.imdb) } }
        }
    }
}

/** How much of a series to ask for. */
@Composable
private fun Parts(details: WishDetails, onPick: () -> Unit, onAsk: (Part) -> Unit) {
    val seasons = details.seasons
    val several = seasons.size > 1
    @Composable
    fun size(n: Int): String? = if (n > 0) pluralStringResource(R.plurals.episodes_count, n, n) else null
    Plate(details.wish.name, if (seasons.isEmpty()) null else pluralStringResource(R.plurals.seasons_count, seasons.size, seasons.size.toString())) {
        LongEntry(stringResource(if (several || seasons.isEmpty()) R.string.part_all else R.string.wish_ask_series), size(seasons.sumOf { it.aired }), initial = television()) { onAsk(Part.ALL) }
        if (several || seasons.isEmpty()) {
            LongEntry(stringResource(R.string.part_latest), size(seasons.lastOrNull { it.aired > 0 }?.aired ?: 0)) { onAsk(Part.LATEST) }
            LongEntry(stringResource(R.string.part_first), size(seasons.firstOrNull()?.aired ?: 0)) { onAsk(Part.FIRST) }
        }
        if (!details.ended) LongEntry(stringResource(R.string.part_future), null) { onAsk(Part.FUTURE) }
        if (several) LongEntry(stringResource(R.string.part_pick), null, onClick = onPick)
    }
}

/** Seasons to tick. Those that are here or asked for already are only named. */
@Composable
private fun Seasons(details: WishDetails, picked: List<Int>, onAsk: (List<Int>) -> Unit) {
    val chosen = remember { mutableStateListOf<Int>().apply { addAll(picked) } }
    val first = details.seasons.firstOrNull { !it.here && !it.wanted }
    Plate(
        stringResource(R.string.part_pick), details.wish.name,
        foot = {
            val n = chosen.size
            TextAction(if (n == 0) stringResource(R.string.wish_ask_series) else pluralStringResource(R.plurals.ask_seasons, n, n.toString()), { onAsk(chosen.sorted()) }, Modifier.fillMaxWidth(), solid = true, ready = n > 0)
        },
    ) {
        details.seasons.forEach { s ->
            val free = !s.here && !s.wanted
            ChoiceRow(stringResource(R.string.season_number, s.number.toString()), s.number in chosen, seasonLine(s), initial = television() && s == first, many = true, ready = free) {
                if (!chosen.remove(s.number)) chosen += s.number
            }
        }
    }
}

private fun LazyListScope.wishSections(details: WishDetails, wide: Boolean, onSeason: (WishSeason) -> Unit) {
    val inset = if (wide) 48.dp else 16.dp
    // One item with the heading below: the remote does not look past two in a row that take no focus.
    item(key = "people") {
        val words = timeWords()
        val comma = stringResource(R.string.list_separator)
        fun names(all: List<String>, most: Int) = all.take(most).joinToString(comma, transform = words::name)
        Column(Modifier.widthIn(max = 720.dp).padding(start = inset, end = 16.dp, top = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (details.cast.isNotEmpty()) Text(stringResource(R.string.wish_starring, names(details.cast, 6)), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted)
            if (details.directors.isNotEmpty()) Text(stringResource(R.string.wish_directed, names(details.directors, 3)), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted)
        }
        if (details.seasons.isNotEmpty()) SectionTitle(stringResource(R.string.wish_seasons), Modifier.padding(start = inset - 16.dp))
    }
    items(details.seasons, key = { it.number }, contentType = { "season" }) { s ->
        LongEntry(
            stringResource(R.string.season_number, s.number.toString()), seasonLine(s), modifier = Modifier.padding(start = inset - 14.dp, end = if (wide) 0.dp else 2.dp).widthIn(max = 560.dp),
            end = { ink -> Icon(if (s.here) PlayerIcons.Check else if (s.wanted) LibraryIcons.Clock else PlayerIcons.Plus, null, tint = ink, modifier = Modifier.size(20.dp)) },
        ) { onSeason(s) }
    }
}

/** What there is of a season and what is here of it. */
@Composable
private fun seasonLine(s: WishSeason): String {
    val size = when {
        s.aired == 0 -> stringResource(R.string.season_not_out)
        s.have > 0 && !s.here -> stringResource(R.string.wish_have, s.have.toString(), s.aired.toString())
        else -> pluralStringResource(R.plurals.episodes_count, s.aired, s.aired)
    }
    return listOfNotNull(s.year.ifEmpty { null }, size, if (s.here) stringResource(R.string.wish_here) else if (s.wanted) stringResource(R.string.wish_wanted) else null).joinToString(DOT)
}

/** Where a title stands, or when it comes. Null when there is nothing to tell. */
@Composable
private fun standingLine(details: WishDetails): String? {
    val standing = details.wish.standing
    val have = details.seasons.sumOf { it.have }
    val next = details.next?.let { listOfNotNull(stringResource(R.string.wish_next, dayAt(it)), daysLeftUntil(it)).joinToString(DOT) }
    return when {
        standing == Standing.HERE && details.item == null -> stringResource(R.string.wish_here_soon)
        have > 0 -> listOfNotNull(stringResource(R.string.wish_have, have.toString(), details.seasons.sumOf { it.aired }.toString()), next).joinToString(DOT)
        standing == Standing.HERE -> stringResource(R.string.wish_here)
        !details.wish.series && !details.ready -> listOfNotNull(homeLine(details.home, details.cinema), daysLeft(details.home ?: details.cinema)).joinToString(DOT)
        standing == Standing.WANTED -> if (details.seasons.isNotEmpty() && details.seasons.all { it.aired == 0 }) next ?: stringResource(R.string.season_not_out) else stringResource(R.string.wish_looking)
        else -> next
    }
}

private fun dayOf(at: Long): Long = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

@Composable
private fun dayName(day: Long): String = day(day, LocalConfiguration.current.locales[0], dayOf(wallClock()))

/** When a film that is not out can be had at home, or where it is shown until then. Both in days since 1970. */
@Composable
internal fun homeLine(home: Long?, cinema: Long?): String {
    val today = dayOf(wallClock())
    return when {
        home != null && home >= today -> stringResource(R.string.wish_home_on, dayName(home))
        home != null || cinema == null -> stringResource(R.string.wish_not_out)
        else -> stringResource(if (cinema > today) R.string.wish_cinema_on else R.string.wish_cinema_since, dayName(cinema)) + "\n" + stringResource(R.string.wish_home_unknown)
    }
}

/** "14 days left" until a [day] since 1970. Null when it is over, or not known. */
@Composable
internal fun daysLeft(day: Long?): String? {
    val left = (day ?: return null) - dayOf(wallClock())
    return when {
        left < 0 -> null
        left == 0L -> stringResource(R.string.days_today)
        left == 1L -> stringResource(R.string.days_tomorrow)
        else -> pluralStringResource(R.plurals.days_left, left.toInt(), left.toString())
    }
}

/** The day of a moment in milliseconds since 1970. */
@Composable
internal fun dayAt(at: Long): String = dayName(dayOf(at))

@Composable
internal fun daysLeftUntil(at: Long?): String? = daysLeft(at?.let(::dayOf))

@Composable
private fun wishFacts(details: WishDetails): String {
    val words = timeWords()
    val wish = details.wish
    val seasons = details.seasons.size
    return listOfNotNull(
        wish.year.ifEmpty { null }, if (!wish.series && details.minutes > 0) words.duration(details.minutes * 60_000L) else null,
        if (seasons > 0) pluralStringResource(R.plurals.seasons_count, seasons, seasons.toString()) else null,
    ).plus(wish.genres.take(2).map { genreName(it) }).joinToString(DOT)
}

@Composable
private fun wishRating(details: WishDetails): List<String> {
    val words = timeWords()
    val score = details.wish.rating?.let { stringResource(R.string.facts_rating, "%.1f".format(Locale.ROOT, it)) }
    return listOfNotNull(listOfNotNull(score, details.certification.ifEmpty { null }?.let(words::name)).joinToString(DOT).ifEmpty { null })
}

/** How far a download is. */
@Composable
internal fun Way(progress: Float, modifier: Modifier = Modifier, lit: Boolean = true) {
    Box(modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.16f))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White.copy(alpha = if (lit) 1f else 0.5f)))
    }
}

/** The title as the pages of the library draw one. It has no id there. */
private fun WishDetails.asItem() = Item(
    UUID.nameUUIDFromBytes(wish.imdb.toByteArray()), wish.name, if (wish.series) ItemKind.SERIES else ItemKind.MOVIE, overview = wish.overview.ifBlank { null },
    posterUrl = wish.posterUrl, backdropUrl = wish.backdropUrl, logoUrl = logoUrl,
)
