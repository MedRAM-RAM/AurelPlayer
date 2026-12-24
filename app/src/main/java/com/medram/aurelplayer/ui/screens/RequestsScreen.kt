package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Arrival
import com.medram.aurelplayer.core.Arrivals
import com.medram.aurelplayer.core.Awaited
import com.medram.aurelplayer.core.AwaitedList
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Stage
import com.medram.aurelplayer.core.Standing
import com.medram.aurelplayer.core.Wish
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.looks.Confirm
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.Entry
import com.medram.aurelplayer.ui.looks.LongEntry
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What was asked for: the downloads on their way, and the titles nothing has come of yet. On phones only. */
@Composable
fun RequestsScreen(actions: Actions, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val aurel = ctx.app.aurel
    val host = rememberHost()
    val coming = rememberArrivals()
    // The server goes through its whole library for these, so they are asked for only where something may have changed.
    val waiting = if ((host as? Host.Aurel)?.asks == true) rememberLoad(cacheKey = "awaited", freshMs = 20_000) { worded(ctx) { aurel.awaited() } } else null
    ReloadOnChange { waiting?.reload?.invoke() }
    val count = (coming.state as? Load.Ok)?.value?.items?.size
    var last by remember { mutableIntStateOf(0) }
    LaunchedEffect(count) {
        if (count != null && count < last) waiting?.reload?.invoke()
        last = count ?: last
    }
    RequestsContent(coming, waiting, host, rememberWishEdits(), actions, onBack)
}

/** [waiting] is null for somebody who may not ask for titles. */
@Composable
internal fun RequestsContent(coming: Loaded<Arrivals>, waiting: Loaded<AwaitedList>?, host: Host, edits: WishEdits, actions: Actions, onBack: () -> Unit) {
    val arrivals = (coming.state as? Load.Ok)?.value
    val awaited = (waiting?.state as? Load.Ok)?.value
    val moving = arrivals?.items.orEmpty()
    // What is on its way already need not be named twice.
    val rest = awaited?.items.orEmpty().filter { a -> moving.none { it.imdb == a.imdb } }.sortedBy { a -> if (a.series) a.next ?: Long.MAX_VALUE else if (a.ready) 0 else a.home ?: a.cinema ?: Long.MAX_VALUE }
    // Films first, then series; one kind alone when it was chosen above.
    val count = listOf(false, true).associateWith { series -> moving.count { it.series == series } + rest.count { it.series == series } }
    var only by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val both = count.values.all { it > 0 }
    val kinds = listOf(false, true).filter { count.getValue(it) > 0 && (!both || only == null || only == it) }
    val rules = (host as? Host.Aurel)?.rules == true
    var held by remember { mutableStateOf<Any?>(null) }
    fun page(imdb: String, series: Boolean, name: String, poster: String?, year: String) {
        if (imdb.isEmpty()) return
        if (known(imdb) == null) know(Wish(imdb, series, name, year, posterUrl = poster, standing = Standing.WANTED))
        actions.go(Route.Wish(imdb, series, name))
    }
    fun open(a: Arrival) = page(a.imdb, a.series, a.name, a.posterUrl, a.year)
    fun open(a: Awaited) = page(a.imdb, a.series, a.name, a.posterUrl, a.year)

    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.requests), onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp + LocalFoot.current)) {
            val failure = coming.state as? Load.Fail
            when {
                failure != null -> item(key = "lost") { ErrorBox(failure.message, coming.reload) }
                arrivals == null || waiting?.state == Load.Loading && moving.isEmpty() -> items(4, contentType = { "loading" }) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).width(260.dp).aspectRatio(3.6f)) }
                moving.isEmpty() && rest.isEmpty() && waiting?.state !is Load.Fail -> item(key = "none") { Nothing(waiting != null) { actions.go(Route.Discover) } }
                moving.isEmpty() -> item(key = "still") { Quiet(R.string.requests_none_coming) }
            }
            if (arrivals?.whole == false || awaited?.whole == false) item(key = "part") { Quiet(R.string.requests_part) }
            if (both) item(key = "kinds") {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(null to R.string.requests_all, false to R.string.wish_films, true to R.string.wish_series).forEach { (kind, name) ->
                        Chip(listOfNotNull(stringResource(name), kind?.let { count[it] }?.toString()).joinToString("  "), only == kind, role = Role.Tab) { only = kind }
                    }
                }
            }
            for (series in kinds) {
                item(key = "kind$series") { SectionTitle(stringResource(if (series) R.string.wish_series else R.string.wish_films)) }
                items(moving.filter { it.series == series }, key = { "${it.service}:${it.id}" }, contentType = { "coming" }) { a ->
                    val menu = { if (rules) held = a else open(a) }
                    PictureRow(
                        { Thumb(a.posterUrl) }, a.name, listOfNotNull(partLine(a), arrivalLine(a)).joinToString("\n"), onClick = menu, onMenu = menu, Modifier.animateItem(),
                        end = { if (rules) RowButton(LibraryIcons.More, stringResource(R.string.more), menu) },
                        below = { Way(a.progress, Modifier.padding(top = 5.dp), lit = a.stage == Stage.MOVING) },
                    )
                }
                items(rest.filter { it.series == series }, key = { it.imdb }, contentType = { "waiting" }) { a ->
                    val left = if (a.series) daysLeftUntil(a.next) else if (a.ready) null else daysLeft(a.home ?: a.cinema)
                    PictureRow(
                        { Thumb(a.posterUrl) }, a.name, awaitedLine(a), onClick = { open(a) }, onMenu = { held = a }, Modifier.animateItem(),
                        below = left?.let { { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Aurel.text) } },
                    )
                }
            }
            (waiting?.state as? Load.Fail)?.let { item(key = "unknown") { ErrorBox(it.message, waiting.reload) } }
        }
    }
    val done: () -> Unit = {
        coming.reload()
        waiting?.reload?.invoke()
    }
    val picks = (host as? Host.Aurel)?.picks == true
    fun pick(imdb: String, series: Boolean, name: String, season: Int? = null): (() -> Unit)? = if (picks && imdb.isNotEmpty()) ({ actions.go(Route.Releases(imdb, series, name, season)) }) else null
    when (val it = held) {
        is Arrival -> Held(it.name, listOfNotNull(partLine(it), arrivalLine(it)).joinToString("\n"), { open(it) }, done, onDismiss = { held = null }, arrival = it, edits = edits, onPick = pick(it.imdb, it.series, it.name, it.season.takeIf { n -> n > 0 }))
        is Awaited -> Held(it.name, awaitedLine(it), { open(it) }, done, onDismiss = { held = null }, awaited = it, mayTakeBack = rules, edits = edits, onPick = pick(it.imdb, it.series, it.name))
    }
}

@Composable
private fun Thumb(url: String?) = Box(Modifier.width(56.dp).aspectRatio(2f / 3f).clip(artworkShape)) { Artwork(url, Modifier.matchParentSize()) }

@Composable
private fun Quiet(text: Int) = Text(stringResource(text), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted)

@Composable
private fun Nothing(asks: Boolean, onDiscover: () -> Unit) = Column(Modifier.padding(horizontal = 16.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(stringResource(if (asks) R.string.requests_none else R.string.requests_none_coming), style = MaterialTheme.typography.titleMedium, color = Aurel.text)
    if (asks) {
        Text(stringResource(R.string.requests_none_hint), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp), color = Aurel.muted)
        TextAction(stringResource(R.string.discover), onDiscover, Modifier.padding(top = 12.dp), icon = LibraryIcons.Compass, solid = true)
    }
}

/** What keeps a title from being here. */
@Composable
private fun awaitedLine(a: Awaited): String {
    val next = a.next?.let { stringResource(R.string.wish_next, dayAt(it)) }
    return when {
        !a.series -> if (a.ready) stringResource(R.string.wish_looking) else homeLine(a.home, a.cinema)
        a.have > 0 -> listOfNotNull(stringResource(R.string.wish_have, a.have.toString(), a.aired.toString()), next).joinToString(DOT)
        a.aired == 0 -> next ?: stringResource(R.string.season_not_out)
        else -> stringResource(R.string.wish_looking)
    }
}

/** What can be done with a download or with a title that is still looked for. */
@Composable
private fun Held(
    name: String, line: String, onOpen: () -> Unit, onDone: () -> Unit, onDismiss: () -> Unit, edits: WishEdits, arrival: Arrival? = null, awaited: Awaited? = null, mayTakeBack: Boolean = false,
    onPick: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var sure by remember { mutableStateOf(false) }
    // The window stays open until the server has answered, and longer when there is something to tell.
    fun run(said: Int? = null, act: suspend () -> Unit) {
        if (busy) return
        busy = true
        note = null
        scope.launch {
            try {
                act()
                onDone()
                if (said == null) onDismiss() else note = ctx.getString(said)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note = ctx.getString(e.reason)
            }
            busy = false
        }
    }
    PlateDialog(onDismiss, onBack = { if (sure) sure = false else onDismiss() }) {
        if (sure && awaited != null) Confirm(
            stringResource(R.string.request_take_back), stringResource(R.string.request_take_back_text, timeWords().name(name)), note, stringResource(R.string.request_take_back), !busy, out = stringResource(R.string.back), onCancel = { sure = false },
        ) { run { edits.takeBack(awaited.imdb) } }
        else Plate(name, listOfNotNull(line, note).joinToString("\n")) {
            if (awaited != null || arrival?.imdb?.isNotEmpty() == true) Entry(stringResource(R.string.details), PlayerIcons.Details) { onDismiss(); onOpen() }
            if (awaited != null) Entry(stringResource(R.string.request_search), PlayerIcons.Search, ready = !busy) { run(R.string.request_searching) { edits.searchAgain(awaited.imdb) } }
            if (onPick != null) LongEntry(stringResource(R.string.releases), stringResource(R.string.releases_hint), LibraryIcons.List) { onDismiss(); onPick() }
            if (awaited != null && mayTakeBack) Entry(stringResource(R.string.request_take_back), PlayerIcons.Close, ready = !busy) { note = null; sure = true }
            if (arrival != null) {
                if (arrival.stage != Stage.SORTING) LongEntry(stringResource(R.string.request_another), stringResource(R.string.request_another_hint), LibraryIcons.Refresh, ready = !busy) { run { edits.another(arrival) } }
                LongEntry(stringResource(R.string.request_cancel), stringResource(R.string.request_cancel_hint), PlayerIcons.Close, ready = !busy) { run { edits.cancel(arrival) } }
            }
        }
    }
}
