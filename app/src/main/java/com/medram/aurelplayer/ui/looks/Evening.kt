package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Bedtime
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.SettingsStore
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.player.clock
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.screens.rememberLoad
import com.medram.aurelplayer.ui.theme.figures
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val MINUTE = 60_000L

/** A title as a stretch of the evening. A series counts as many of its episodes as are meant for tonight. */
internal class Lane(val item: Item, val parts: List<Item> = listOf(item)) {
    val id: String get() = item.id.toString()

    /** What is left of it, in whole minutes, so that the time now, the length and the end always add up on screen. */
    val ms: Long = (parts.sumOf { it.leftMs ?: 0 } + MINUTE / 2) / MINUTE * MINUTE
    val minutes: Float get() = ms / MINUTE.toFloat()
}

/** The titles that can be watched tonight, the unfinished ones first. A title of unknown length has no end to show. */
internal fun evening(home: Home, firsts: List<Item> = emptyList()): List<Item> =
    (unfinished(home.resume, home.nextUp) + recent(home.latest.map { it.second }, 24) + firsts + home.favorites.take(20))
        .filter { it.isPlayable && (it.leftMs ?: 0) >= MINUTE }.distinctBy { it.id }

/** What ends before [bed], the longest first, then what runs past it, the shortest first. */
internal fun inOrder(lanes: List<Lane>, now: Long, bed: Long?): List<Lane> {
    val (fit, late) = lanes.partition { bed != null && now + it.ms <= bed }
    return fit.sortedByDescending { it.ms } + late.sortedBy { it.ms }
}

/** How many episodes of a series are meant for tonight. Kept under the first of them, so a new evening starts with one. */
@Stable
internal class Plans {
    private val after = mutableStateMapOf<UUID, List<Item>>()
    private val counts = mutableStateMapOf<UUID, Int>()

    fun learn(item: Item, following: List<Item>) { if (after[item.id] != following) after[item.id] = following }

    fun of(item: Item): List<Item> = listOf(item) + after[item.id].orEmpty().take((counts[item.id] ?: 1) - 1)

    fun change(item: Item, by: Int) { counts[item.id] = (of(item).size + by).coerceIn(1, after[item.id].orEmpty().size + 1) }

    fun hasMore(item: Item): Boolean = after[item.id].orEmpty().size >= of(item).size

    companion object { const val MOST = 6 }
}

/** Fetches the episodes that could follow [item], once. */
@Composable
internal fun LearnFollowing(item: Item, plans: Plans) {
    if (item.kind != ItemKind.EPISODE) return
    val client = LocalContext.current.app.client
    key(item.id) {
        val load = rememberLoad(cacheKey = "following:${item.id}", freshMs = 600_000) { client.following(item, Plans.MOST - 1) }
        val next = (load.state as? Load.Ok)?.value
        if (next != null) SideEffect { plans.learn(item, next) }
    }
}

/** Playing keeps to the plan: an evening of two episodes stops after the second. */
@Composable
internal fun Actions.planned(plans: Plans): Actions = remember(this, plans) {
    Actions(open, { item, fromStart ->
        val count = plans.of(item).size
        if (count > 1 && !fromStart) playSeveral(item, count) else play(item, fromStart)
    }, library, go, playSeveral, playPicked, playAll)
}

/** The first episodes of new series nobody has begun: a series by itself has no end. */
@Composable
internal fun rememberFirsts(home: Home): List<Item> {
    val client = LocalContext.current.app.client
    val series = remember(home) {
        val begun = (home.resume + home.nextUp).mapNotNullTo(hashSetOf()) { it.seriesId }
        home.latest.flatMap { it.second }.filter { it.kind == ItemKind.SERIES && !it.played && it.id !in begun }.map { it.id }.distinct().take(6)
    }
    if (series.isEmpty()) return emptyList()
    val load = rememberLoad(series, cacheKey = "firsts:${series.joinToString()}", freshMs = 600_000) {
        coroutineScope { series.map { id -> async { ScreenCache.get("next:$id")?.value as? Item ?: runCatching { client.nextIn(id) }.getOrNull() } }.awaitAll().filterNotNull() }
    }
    return (load.state as? Load.Ok)?.value.orEmpty()
}

/** The bedtime ahead and the ways to move it. The screen follows at once, the settings are written behind it. */
@Stable
internal class Bed(private val settings: SettingsStore, private val scope: CoroutineScope, clock: State<Long>, private val kept: State<UiSettings>) {
    /** The current minute. */
    val now by clock
    private var moved by mutableLongStateOf(0L)

    /** Null once it has passed: then nothing ends before it any more. */
    val at: Long? get() = moved.takeIf { it > minute } ?: Bedtime.ahead(kept.value, minute)
    val minute: Long get() = now / MINUTE * MINUTE

    /** Nobody has moved it yet, so the way to do it is worth a line. */
    val untouched: Boolean get() = kept.value.bedtimeOnce == 0L && moved == 0L

    fun step(by: Int) { moved = Bedtime.step(at, by, minute); keep() }

    /** Follows a finger; [keep] is called when it lets go. */
    fun drag(to: Long) { moved = Bedtime.near(to, minute) }

    /** Sets the time of day; what has passed today means tomorrow. */
    fun set(to: Long) { moved = to; keep() }

    fun keep() {
        val at = moved
        if (at > 0) scope.launch { settings.updateUi { Bedtime.keep(it, at) } }
    }
}

@Composable
internal fun rememberBed(): Bed {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    val now = rememberNow()
    val ui = app.ui.collectAsState()
    return remember(app) { Bed(app.settings, scope, now, ui) }
}

/** The line with [time] set in the figures of the clock. */
internal fun String.withFigures(time: String?): AnnotatedString = buildAnnotatedString {
    append(this@withFigures)
    val at = if (time == null) -1 else indexOf(time)
    if (at >= 0) addStyle(SpanStyle(fontFamily = figures.fontFamily, fontFeatureSettings = figures.fontFeatureSettings, fontWeight = FontWeight.SemiBold), at, at + time!!.length)
}

/** "7 titles end before your bedtime". */
@Composable
internal fun eveningHeading(lanes: List<Lane>, bed: Bed): String {
    val at = bed.at ?: return stringResource(R.string.tonight_passed)
    val fit = lanes.count { bed.minute + it.ms <= at }
    // English has no plural form of its own for none.
    return if (fit == 0) stringResource(R.string.tonight_none) else pluralStringResource(R.plurals.tonight_fit, fit).format(Locale.ROOT, fit)
}

/** "21 min before bed", "34 min after bed"; null when the bedtime has passed. */
@Composable
internal fun gap(end: Long, bed: Long?, words: TimeWords): String? {
    val spare = (bed ?: return null) - end
    return when {
        abs(spare) < MINUTE -> stringResource(R.string.tonight_just)
        spare > 0 -> stringResource(R.string.tonight_before, words.duration(spare))
        else -> stringResource(R.string.tonight_after, words.duration(-spare))
    }
}

@Composable
internal fun episodesCount(n: Int): String = pluralStringResource(R.plurals.episodes_count, n).format(Locale.ROOT, n)

/** What a lane says under its name: how much of what it is. */
@Composable
internal fun laneFacts(lane: Lane, words: TimeWords, more: String? = null): String {
    val item = lane.item
    val rest = item.leftMs?.takeIf { item.positionMs > 0 }?.let(words::left)
    return if (item.kind == ItemKind.EPISODE) listOfNotNull(
        item.episodeLabel?.let(words::name), if (lane.parts.size > 1 || more != null) episodesCount(lane.parts.size) else item.name.takeIf { it.isNotBlank() }?.let(words::name),
        rest.takeIf { lane.parts.size == 1 && more == null }, more,
    ).joinToString(DOT)
    else listOfNotNull(rest ?: item.genres.firstOrNull()?.let(words::name), if (rest != null) item.genres.firstOrNull()?.let(words::name) else words.duration(lane.ms)).joinToString(DOT)
}

/** When it would end if it began now, in large figures, and what that means for the bedtime. */
@Composable
internal fun EndTime(item: Item, size: Int, modifier: Modifier = Modifier, gap: Boolean = true) {
    val ctx = LocalContext.current
    val bed = rememberBed()
    val words = timeWords()
    val plans = LocalScene.current.plans
    val lane = Lane(item, plans.of(item))
    if (lane.ms == 0L) return
    val end = bed.minute + lane.ms
    val quiet = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 26.sp)
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(stringResource(R.string.tonight_ends), style = quiet, color = Color.White.copy(alpha = 0.86f))
        Text(clock(ctx, end), style = figures.copy(fontSize = size.sp, lineHeight = (size * 1.08f).sp), color = Color.White, maxLines = 1)
        val line = listOfNotNull(if (lane.parts.size > 1) episodesCount(lane.parts.size) else null, gap(end, bed.at, words)).joinToString(DOT)
        if (gap && line.isNotEmpty()) Text(line, style = quiet, color = Color.White.copy(alpha = 0.86f))
    }
}
