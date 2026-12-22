package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.components.rememberLanding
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

/** What was asked for: the downloads on their way, and the titles nothing has come of yet. */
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
    val rest = awaited?.items.orEmpty().filter { a -> moving.none { it.imdb == a.imdb } }
    val rules = (host as? Host.Aurel)?.rules == true
    var held by remember { mutableStateOf<Any?>(null) }
    val landing = rememberLanding(moving.isNotEmpty() || rest.isNotEmpty())
    val first: Any? = moving.firstOrNull() ?: rest.firstOrNull()
    fun focus(row: Any) = if (row === first) Modifier.focusRequester(landing) else Modifier
    fun page(imdb: String, series: Boolean, name: String, poster: String?, year: String) {
        if (imdb.isEmpty()) return
        if (known(imdb) == null) know(Wish(imdb, series, name, year, posterUrl = poster, standing = Standing.WANTED))
        actions.go(Route.Wish(imdb, series, name))
    }
    fun open(a: Arrival) = page(a.imdb, a.series, a.name, a.posterUrl, a.year)
    fun open(a: Awaited) = page(a.imdb, a.series, a.name, a.posterUrl, a.year)

    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.requests), onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
            val failure = coming.state as? Load.Fail
            when {
                failure != null -> item(key = "lost") { ErrorBox(failure.message, coming.reload) }
                arrivals == null || waiting?.state == Load.Loading && moving.isEmpty() -> items(4, contentType = { "loading" }) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).width(260.dp).aspectRatio(3.6f)) }
                moving.isEmpty() && rest.isEmpty() && waiting?.state !is Load.Fail -> item(key = "none") { Nothing(waiting != null) { actions.go(Route.Discover) } }
                moving.isEmpty() -> item(key = "still") { Quiet(R.string.requests_none_coming) }
            }
            if (arrivals?.whole == false || awaited?.whole == false) item(key = "part") { Quiet(R.string.requests_part) }
            if (moving.isNotEmpty()) item(key = "coming") { SectionTitle(stringResource(R.string.requests_coming)) }
            items(moving, key = { "${it.service}:${it.id}" }, contentType = { "coming" }) { a ->
                val menu = { if (rules) held = a else open(a) }
                PictureRow(
                    { Thumb(a.posterUrl) }, a.name, listOfNotNull(partLine(a), arrivalLine(a)).joinToString("\n"), onClick = menu, onMenu = menu, Modifier.animateItem(), focus(a),
                    end = { if (rules) RowButton(LibraryIcons.More, stringResource(R.string.more), menu) },
                    below = { Way(a.progress, Modifier.padding(top = 5.dp), lit = a.stage == Stage.MOVING) },
                )
            }
            if (rest.isNotEmpty()) item(key = "waiting") { SectionTitle(stringResource(R.string.requests_waiting)) }
            (waiting?.state as? Load.Fail)?.let { item(key = "unknown") { ErrorBox(it.message, waiting.reload) } }
            items(rest, key = { it.imdb }, contentType = { "waiting" }) { a ->
                PictureRow({ Thumb(a.posterUrl) }, a.name, awaitedLine(a), onClick = { open(a) }, onMenu = { held = a }, Modifier.animateItem(), focus(a))
            }
        }
    }
    val done: () -> Unit = {
        coming.reload()
        waiting?.reload?.invoke()
    }
    when (val it = held) {
        is Arrival -> Held(it.name, listOfNotNull(partLine(it), arrivalLine(it)).joinToString("\n"), { open(it) }, done, onDismiss = { held = null }, arrival = it, edits = edits)
        is Awaited -> Held(it.name, awaitedLine(it), { open(it) }, done, onDismiss = { held = null }, awaited = it, mayTakeBack = rules, edits = edits)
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
        Text(stringResource(if (television()) R.string.requests_none_hint_tv else R.string.requests_none_hint), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp), color = Aurel.muted)
        if (!television()) TextAction(stringResource(R.string.discover), onDiscover, Modifier.padding(top = 12.dp), icon = LibraryIcons.Compass, solid = true)
    }
}

/** What keeps a title from being here. */
@Composable
private fun awaitedLine(a: Awaited): String {
    val next = a.next?.let { stringResource(R.string.wish_next, dayAt(it)) }
    return when {
        !a.series -> if (a.ready) stringResource(R.string.wish_looking) else homeLine(a.home)
        a.have > 0 -> listOfNotNull(stringResource(R.string.wish_have, a.have.toString(), a.aired.toString()), next).joinToString(DOT)
        a.aired == 0 -> next ?: stringResource(R.string.season_not_out)
        else -> stringResource(R.string.wish_looking)
    }
}

/** What can be done with a download or with a title that is still looked for. */
@Composable
private fun Held(
    name: String, line: String, onOpen: () -> Unit, onDone: () -> Unit, onDismiss: () -> Unit, edits: WishEdits, arrival: Arrival? = null, awaited: Awaited? = null, mayTakeBack: Boolean = false,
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
            if (awaited != null || arrival?.imdb?.isNotEmpty() == true) Entry(stringResource(R.string.details), PlayerIcons.Details, initial = television()) { onDismiss(); onOpen() }
            if (awaited != null) Entry(stringResource(R.string.request_search), PlayerIcons.Search, ready = !busy) { run(R.string.request_searching) { edits.searchAgain(awaited.imdb) } }
            if (awaited != null && mayTakeBack) Entry(stringResource(R.string.request_take_back), PlayerIcons.Close, ready = !busy) { note = null; sure = true }
            if (arrival != null) {
                if (arrival.stage != Stage.SORTING) LongEntry(stringResource(R.string.request_another), stringResource(R.string.request_another_hint), LibraryIcons.Refresh, ready = !busy) { run { edits.another(arrival) } }
                LongEntry(stringResource(R.string.request_cancel), stringResource(R.string.request_cancel_hint), PlayerIcons.Close, ready = !busy) { run { edits.cancel(arrival) } }
            }
        }
    }
}
