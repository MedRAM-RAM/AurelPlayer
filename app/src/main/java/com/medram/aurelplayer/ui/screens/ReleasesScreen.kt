package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Codec
import com.medram.aurelplayer.core.Mark
import com.medram.aurelplayer.core.Part
import com.medram.aurelplayer.core.Release
import com.medram.aurelplayer.core.ReleaseOrder
import com.medram.aurelplayer.core.Sift
import com.medram.aurelplayer.core.Wish
import com.medram.aurelplayer.core.WishSeason
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.rememberLanding
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.Entry
import com.medram.aurelplayer.ui.looks.GroupName
import com.medram.aurelplayer.ui.looks.Ink
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.bytes
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import java.io.Serializable
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What is looked for: a film, a whole season, or one episode of it. */
internal data class Hunt(val season: Int? = null, val episode: Int? = null) : Serializable

/** The server forgets what it found after half an hour, and could not download it any more. */
private const val FRESH = 25 * 60_000L

/** Every copy of a title the search sites have, to pick one by hand. */
@Composable
fun ReleasesScreen(route: Route.Releases, actions: Actions, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.app
    val aurel = app.aurel
    val seasons = if (route.series) rememberLoad(cacheKey = "wish:${route.imdb}", freshMs = 60_000) { worded(ctx) { aurel.title(route.imdb, true) } } else null
    // Put on the list once, however often it is looked for.
    val added = remember { mutableSetOf<Int?>() }
    ReleasesContent(
        route.name, route.series, seasons?.let { (it.state as? Load.Ok)?.value?.seasons }, (seasons?.state as? Load.Fail)?.message, route.season, cacheKey = "releases:${route.imdb}",
        search = { hunt ->
            worded(ctx) {
                if (route.add && hunt.season !in added) {
                    app.asks.ask(known(route.imdb) ?: Wish(route.imdb, route.series, route.name), 0, Part.ALL, listOfNotNull(hunt.season), quiet = true)
                    added += hunt.season
                }
                aurel.releases(route.imdb, hunt.season, hunt.episode)
            }
        },
        grab = { aurel.grab(route.imdb, it) }, onRetry = { seasons?.reload?.invoke() }, onFollow = if (television()) null else ({ actions.go(Route.Requests) }), onBack,
    )
}

/** [seasons] are null while they are not known, and for a film. On a television there are no requests to follow: [onFollow] is null. */
@Composable
internal fun ReleasesContent(
    name: String, series: Boolean, seasons: List<WishSeason>?, failure: String?, start: Int?, cacheKey: String?, search: suspend (Hunt) -> List<Release>, grab: suspend (Release) -> Unit,
    onRetry: () -> Unit, onFollow: (() -> Unit)?, onBack: () -> Unit,
) {
    val window = remember { SettingsWindow() }
    var sift by rememberSaveable { mutableStateOf(Sift()) }
    var sifting by remember { mutableStateOf(false) }
    // A search takes a while, so of a series it begins only when it is said for what.
    var hunt by rememberSaveable { mutableStateOf(if (series) null else Hunt()) }
    val out = seasons?.filter { it.aired > 0 }
    var season by rememberSaveable { mutableStateOf(start) }
    var episode by rememberSaveable { mutableStateOf<Int?>(null) }
    val chosen = season?.takeIf { n -> out == null || out.any { it.number == n } } ?: out?.firstOrNull { !it.here }?.number ?: out?.lastOrNull()?.number
    val taken = remember { mutableStateListOf<String>() }
    val load = hunt?.let { h -> rememberLoad(h, cacheKey = cacheKey?.let { "$it:${h.season}:${h.episode}" }, freshMs = FRESH) { search(h) } }
    val all = (load?.state as? Load.Ok)?.value
    val shown = remember(all, sift) { sift.of(all.orEmpty()) }
    val landing = rememberLanding(if (series) out != null else shown.isNotEmpty())
    val inset = Modifier.padding(horizontal = 16.dp)

    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.releases), onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp + LocalFoot.current)) {
            item(key = "name") { Text(timeWords().name(name), inset, style = MaterialTheme.typography.bodyMedium, color = Aurel.muted) }
            if (series) item(key = "part") {
                when {
                    out != null && chosen != null -> Column {
                        Chips(out, { it.number }) { s -> Chip(stringResource(R.string.season_number, s.number.toString()), s.number == chosen, if (s.number == chosen) Modifier.focusRequester(landing) else Modifier, Role.RadioButton) { season = s.number; episode = null } }
                        val count = out.first { it.number == chosen }.aired
                        Chips((0..count).toList(), { it }) { n ->
                            val part = n.takeIf { it > 0 }
                            Chip(if (part == null) stringResource(R.string.releases_season) else "$n", part == episode, role = Role.RadioButton) { episode = part }
                        }
                        val next = Hunt(chosen, episode)
                        if (hunt != next) TextAction(stringResource(R.string.releases_search), { hunt = next }, inset.padding(top = 8.dp, bottom = 4.dp).widthIn(min = 160.dp), icon = PlayerIcons.Search, solid = true)
                    }
                    failure != null -> ErrorBox(failure, onRetry)
                    out == null -> Skeleton(inset.padding(vertical = 8.dp).fillMaxWidth(0.7f).height(40.dp))
                    else -> Text(stringResource(R.string.season_not_out), inset.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted)
                }
            }
            when (val state = load?.state) {
                null -> Unit
                Load.Loading -> {
                    item(key = "asking") { Text(stringResource(R.string.releases_asking), inset.padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.text) }
                    items(5, key = { "wait$it" }, contentType = { "wait" }) { Skeleton(inset.padding(vertical = 6.dp).fillMaxWidth().height(64.dp)) }
                }
                is Load.Fail -> item(key = "lost") { ErrorBox(state.message, load.reload) }
                is Load.Ok -> {
                    item(key = "tools") {
                        val orders = ReleaseOrder.entries.map { it to stringResource(it.label) }
                        val order = stringResource(sift.order.label)
                        val by = stringResource(R.string.order_title)
                        val words = stringResource(R.string.releases_words_title)
                        val hint = stringResource(R.string.releases_words_hint)
                        val tools = remember { FocusRequester() }
                        val some = state.value.isNotEmpty()
                        // From the list the remote comes to the filters, which stand first, and not to what happens to be above it.
                        val enter = Modifier.focusProperties { onEnter = { if (some && (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down)) tools.requestFocus() } }.focusGroup()
                        Chips(listOf(0, 1, 2, 3).filter { it == 3 || some }, { it }, enter) {
                            when (it) {
                                0 -> Chip(listOfNotNull(stringResource(R.string.narrow), sift.count.takeIf { n -> n > 0 }?.toString()).joinToString("  "), sift.count > 0, Modifier.focusRequester(tools), Role.Button, end = LibraryIcons.Filter) { sifting = true }
                                1 -> Chip(stringResource(R.string.order_by, order), sift.order != ReleaseOrder.SERVER, role = Role.Button) { window.pick(by, orders, sift.order) { o -> sift = sift.copy(order = o) } }
                                2 -> Chip(sift.words.ifEmpty { stringResource(R.string.releases_words) }, sift.words.isNotEmpty(), role = Role.Button, end = PlayerIcons.Search) {
                                    window.open { WordsWindow(words, sift.words, hint = hint, onDismiss = window::close) { new -> window.close(); sift = sift.copy(words = new) } }
                                }
                                else -> Chip(stringResource(R.string.releases_again), false, role = Role.Button, end = LibraryIcons.Refresh, onClick = load.reload)
                            }
                        }
                    }
                    if (taken.isNotEmpty()) item(key = "taken") {
                        Column(Modifier.padding(horizontal = 4.dp)) {
                            Note(stringResource(if (onFollow != null) R.string.releases_taken else R.string.releases_taken_tv))
                            if (onFollow != null) TextAction(stringResource(R.string.wish_follow), onFollow, icon = LibraryIcons.Inbox)
                        }
                    }
                    item(key = "count") {
                        val text = if (state.value.isEmpty()) stringResource(R.string.releases_none) else if (shown.isEmpty()) stringResource(R.string.releases_filtered) else stringResource(R.string.releases_of, shown.size.toString(), state.value.size.toString())
                        Text(text, inset.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted)
                    }
                    items(shown, key = { "${it.indexerId}:${it.guid}" }, contentType = { "release" }) { r ->
                        ReleaseRow(r, r.guid in taken, if (!series && r === shown.first()) Modifier.focusRequester(landing) else Modifier) { window.open { Take(r, window::close, grab) { taken += r.guid; window.close() } } }
                    }
                }
            }
        }
    }
    window.Show()
    if (sifting && all != null) SiftSheet(all, sift) { sift = it; sifting = false }
}

@Composable
private fun <T> Chips(all: List<T>, key: (T) -> Any, modifier: Modifier = Modifier, chip: @Composable (T) -> Unit) =
    LazyRow(modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { items(all, key = key) { chip(it) } }

/** Its size and picture at the front, so a list of them can be read down one edge. */
@Composable
private fun ReleaseRow(r: Release, taken: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    val ink = if (focused) Ink else Color.White
    val quiet = if (focused) Ink.copy(alpha = 0.74f) else Aurel.muted
    Row(
        Modifier.padding(horizontal = 6.dp).then(modifier).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (focused) 1f else if (pressed) 0.14f else 0f))
            .tvFocus(ring = false).clickable(touches, indication = null, role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.width(66.dp)) {
            Text(linesName(r.lines), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
            Text(timeWords().name(bytes(r.bytes)), style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(whole(r.title), style = MaterialTheme.typography.bodyMedium, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(releaseFacts(r), style = MaterialTheme.typography.bodySmall, color = quiet)
            if (!r.fits) Text(stringResource(R.string.releases_unfit), style = MaterialTheme.typography.bodySmall, color = quiet)
        }
        if (taken) Icon(PlayerIcons.Check, stringResource(R.string.releases_taken_tv), tint = ink, modifier = Modifier.align(Alignment.CenterVertically).size(20.dp))
    }
}

/** The name of a release has no spaces, only dots: a line may end at each. It is kept in its own direction. */
private fun whole(title: String) = "\u2066" + title.replace(".", ".\u200B") + "\u2069"

@Composable
private fun linesName(lines: Int): String = if (lines == 0) "—" else if (lines == 2160) "4K" else "${lines}p"

@Composable
private fun releaseFacts(r: Release): String {
    val words = timeWords()
    val days = (r.hours / 24).toInt()
    return listOfNotNull(
        r.seeders?.let { stringResource(R.string.releases_seeders, it.toString()) }, r.site.ifEmpty { null }?.let(words::name),
        if (days == 0) stringResource(R.string.releases_today) else pluralStringResource(R.plurals.days_old, days, days.toString()),
        r.languages.map { tongue(it, LocalConfiguration.current.locales[0]) }.joinToString(stringResource(R.string.list_separator)).ifEmpty { null },
    ).joinToString(DOT)
}

/** One release looked at closely, before it is taken. */
@Composable
private fun Take(r: Release, onDismiss: () -> Unit, grab: suspend (Release) -> Unit, onTaken: () -> Unit) = PlateDialog(onDismiss) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val words = timeWords()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val facts = listOfNotNull(r.quality.ifEmpty { null }, bytes(r.bytes), r.codec?.label, *(r.marks - Mark.SURROUND).map { it.label }.toTypedArray()).joinToString(DOT) { words.name(it) }
    val score = if (r.score != 0) stringResource(R.string.releases_score, words.name(r.score.toString())) else null
    Plate(whole(r.title), listOfNotNull(facts, releaseFacts(r), score, if (busy) stringResource(R.string.releases_taking) else note).joinToString("\n"), lines = 5) {
        Entry(stringResource(R.string.releases_take), PlayerIcons.Download, initial = television(), ready = !busy) {
            busy = true
            note = null
            scope.launch {
                try {
                    grab(r)
                    onTaken()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    note = ctx.getString(e.reason)
                }
                busy = false
            }
        }
        if (r.why.isNotEmpty()) {
            GroupName(stringResource(R.string.releases_why))
            // The service words these itself, in English.
            r.why.forEach { Text(whole(it), Modifier.padding(horizontal = 14.dp, vertical = 3.dp), style = MaterialTheme.typography.bodySmall, color = Aurel.muted) }
        }
    }
}

private const val GB = 1_000_000_000L
private val sizes = listOf(GB / 2, GB, 2 * GB, 4 * GB, 8 * GB, 15 * GB, 30 * GB, 60 * GB)
/** Isolated, or the number would change its side in Arabic. */
private fun sizeName(size: Long) = "\u2068" + (if (size < GB) "${size / 1_000_000}\u00A0MB" else "${size / GB}\u00A0GB") + "\u2069"

private val ages = listOf(1 to R.string.sift_day, 7 to R.string.sift_week, 30 to R.string.sift_month, 365 to R.string.sift_year)

/** Everything [all] can be narrowed by. A kind of choice in which they do not differ is left out. */
@Composable
private fun SiftSheet(all: List<Release>, start: Sift, onDone: (Sift) -> Unit) {
    var sift by remember { mutableStateOf(start) }
    val locale = LocalConfiguration.current.locales[0]
    val left = remember(sift) { sift.of(all).size }
    fun <T> List<T>.differ() = distinct().takeIf { it.size > 1 }.orEmpty()
    val lines = remember { all.map { it.lines }.differ().sortedDescending() }
    val sources = remember { all.map { it.source }.differ().filter { it.isNotEmpty() }.sorted() }
    val languages = remember { all.flatMap { it.languages }.distinct().sorted() }
    val sites = remember { all.map { it.site }.differ().filter { it.isNotEmpty() }.sorted() }
    val codecs = remember { Codec.entries.filter { c -> all.any { it.codec == c } } }
    val marks = remember { Mark.entries.filter { m -> all.any { m in it.marks } } }
    val whole = remember { all.map { it.whole }.differ().sortedDescending() }
    val kinds = remember { all.map { it.torrent }.differ().sortedDescending() }
    /** One of several, or none when it is chosen again. */
    fun <T : Any> Set<T>.other(than: T?): T? = firstOrNull { it != than }
    SideSheet(sift.count > 0, { sift = sift.cleared() }, pluralStringResource(R.plurals.releases_show, left, left.toString()), { onDone(sift) }) { modifier ->
        val landing = rememberLanding(true)
        LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
            group(R.string.sift_more, listOf(true), if (sift.fitting) setOf(true) else emptySet(), { stringResource(R.string.sift_fitting) }, Modifier.focusRequester(landing)) { sift = sift.copy(fitting = it.isNotEmpty()) }
            group(R.string.sift_lines, lines, sift.lines, { if (it == 0) stringResource(R.string.sift_unknown) else linesName(it) }) { sift = sift.copy(lines = it) }
            group(R.string.sift_least, sizes, setOfNotNull(sift.least), { sizeName(it) }) { sift = sift.copy(least = it.other(sift.least)) }
            group(R.string.sift_most, sizes, setOfNotNull(sift.most), { sizeName(it) }) { sift = sift.copy(most = it.other(sift.most)) }
            group(R.string.sift_seeders, listOf(1, 5, 10, 50, 100), setOfNotNull(sift.seeders), { "$it" }) { sift = sift.copy(seeders = it.other(sift.seeders)) }
            group(R.string.sift_language, languages, sift.languages, { tongue(it, locale) }) { sift = sift.copy(languages = it) }
            group(R.string.sift_source, sources, sift.sources, { sourceNames[it.lowercase()] ?: it }) { sift = sift.copy(sources = it) }
            group(R.string.sift_codec, codecs, sift.codecs, { it.label }) { sift = sift.copy(codecs = it) }
            group(R.string.sift_marks, marks, sift.marks, { it.label }) { sift = sift.copy(marks = it) }
            group(R.string.sift_age, ages.map { it.first }, setOfNotNull(sift.days), { d -> stringResource(ages.first { it.first == d }.second) }) { sift = sift.copy(days = it.other(sift.days)) }
            group(R.string.sift_parts, whole, setOfNotNull(sift.whole), { stringResource(if (it) R.string.sift_whole else R.string.sift_single) }) { sift = sift.copy(whole = it.other(sift.whole)) }
            group(R.string.sift_site, sites, sift.sites, { it }) { sift = sift.copy(sites = it) }
            group(R.string.sift_kind, kinds, setOfNotNull(sift.torrent), { if (it) "Torrent" else "Usenet" }) { sift = sift.copy(torrent = it.other(sift.torrent)) }
        }
    }
}

private val sourceNames = mapOf(
    "webdl" to "WEB-DL", "web" to "WEB-DL", "webrip" to "WEBRip", "bluray" to "Blu-ray", "blurayraw" to "Blu-ray Remux", "tv" to "HDTV", "television" to "HDTV", "televisionraw" to "HDTV Raw", "dvd" to "DVD",
    "cam" to "CAM", "telesync" to "Telesync", "telecine" to "Telecine", "workprint" to "Workprint", "unknown" to "?",
)

private val tongues: Map<String, Locale> by lazy { Locale.getISOLanguages().associate { code -> Locale.forLanguageTag(code).let { it.getDisplayLanguage(Locale.ENGLISH) to it } } }

/** The services name languages in English. */
internal fun tongue(name: String, locale: Locale): String = tongues[name]?.getDisplayLanguage(locale)?.ifBlank { null }?.replaceFirstChar { it.titlecase(locale) } ?: name

private val ReleaseOrder.label: Int
    get() = when (this) {
        ReleaseOrder.SERVER -> R.string.order_server
        ReleaseOrder.SEEDERS -> R.string.order_seeders
        ReleaseOrder.SMALL -> R.string.order_small
        ReleaseOrder.LARGE -> R.string.order_large
        ReleaseOrder.NEW -> R.string.order_new
        ReleaseOrder.QUALITY -> R.string.order_quality
    }
