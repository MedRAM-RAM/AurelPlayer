package com.medram.aurelplayer.ui.screens

import com.medram.aurelplayer.ui.components.said
import com.medram.aurelplayer.core.AppParts.Caption
import com.medram.aurelplayer.ui.theme.LocalAppParts
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Arrival
import com.medram.aurelplayer.core.Arrivals
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Part
import com.medram.aurelplayer.core.Refusal
import com.medram.aurelplayer.core.Refused
import com.medram.aurelplayer.core.Stage
import com.medram.aurelplayer.core.Standing
import com.medram.aurelplayer.core.Wish
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.MediaMeta
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.components.framed
import com.medram.aurelplayer.ui.components.pressable
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.bytes
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** What the pages of asked-for titles share. */

/** What runs the library, followed as it becomes known. */
@Composable
internal fun rememberHost(): Host = LocalContext.current.app.aurel.host.collectAsState().value

/** What can be done with titles that are asked for. A stand-in answers in tests. */
internal class WishEdits(
    /** Asks for a film, or a part of a series of which so many episodes are there already. */
    val ask: suspend (Wish, had: Int, Part, seasons: List<Int>) -> Unit,
    val searchAgain: suspend (String) -> Unit,
    val takeBack: suspend (String) -> Unit,
    val another: suspend (Arrival) -> Unit,
    val cancel: suspend (Arrival) -> Unit,
)

@Composable
internal fun rememberWishEdits(): WishEdits {
    val app = LocalContext.current.app
    return remember(app) { WishEdits({ wish, had, part, seasons -> app.asks.ask(wish, had, part, seasons) }, app.aurel::searchAgain, app.asks::takeBack, app.aurel::another, app.aurel::cancel) }
}

/** Why the server did not do what it was asked, in words. */
internal val Throwable.reason: Int
    get() = when ((this as? Refused)?.why) {
        Refusal.NOT_ALLOWED -> R.string.refused_not_allowed
        Refusal.NOT_ADMIN -> R.string.refused_not_admin
        Refusal.GONE -> R.string.refused_gone
        Refusal.OFF -> R.string.refused_off
        Refusal.NO_FOLDER -> R.string.refused_no_folder
        Refusal.UNKNOWN_TITLE -> R.string.refused_unknown
        Refusal.NO_INTERNET -> R.string.refused_no_internet
        Refusal.SIGNED_OUT -> R.string.refused_signed_out
        Refusal.BAD_NAME, Refusal.TOO_MANY, Refusal.FAILED -> R.string.refused_failed
        null -> R.string.refused_away
    }

/** Lets [block] fail in the viewer's own words. */
internal suspend fun <T> worded(ctx: Context, block: suspend () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    throw IOException(ctx.getString(e.reason), e)
}

private val genres = mapOf(
    "Action" to R.string.genre_action, "Adventure" to R.string.genre_adventure, "Animation" to R.string.genre_animation, "Biography" to R.string.genre_biography,
    "Comedy" to R.string.genre_comedy, "Crime" to R.string.genre_crime, "Documentary" to R.string.genre_documentary, "Drama" to R.string.genre_drama,
    "Family" to R.string.genre_family, "Fantasy" to R.string.genre_fantasy, "History" to R.string.genre_history, "Horror" to R.string.genre_horror,
    "Mystery" to R.string.genre_mystery, "Romance" to R.string.genre_romance, "Sci-Fi" to R.string.genre_scifi, "Science Fiction" to R.string.genre_scifi,
    "Sport" to R.string.genre_sport, "Thriller" to R.string.genre_thriller, "War" to R.string.genre_war, "Western" to R.string.genre_western,
    "Reality-TV" to R.string.genre_reality, "Talk-Show" to R.string.genre_talk, "Game-Show" to R.string.genre_game,
)

/** The genres the lists can be narrowed by, as the lists call them. */
internal fun genresOf(series: Boolean): List<String> =
    genres.keys.filter { it != "Science Fiction" && if (series) it != "Biography" else it != "Reality-TV" && it != "Talk-Show" && it != "Game-Show" }

/** The lists name genres in English. */
@Composable
internal fun genreName(genre: String): String = genres[genre]?.let { stringResource(it) } ?: genre

/** The title's page, drawn at once from what the place it is opened from knows. */
internal fun know(wish: Wish) = ScreenCache.put("wished:${wish.imdb}", wish)

internal fun known(imdb: String): Wish? = ScreenCache.get("wished:$imdb")?.value as? Wish

/** A poster of a title that may not be in the library. A mark says where it stands. */
@Composable
internal fun WishCard(wish: Wish, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val touches = remember { MutableInteractionSource() }
    val words = timeWords()
    Column(modifier.fillMaxWidth().pressable(onClick, touches = touches).said(wish.name)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).framed(touches).clip(artworkShape)) {
            Artwork(wish.posterUrl, Modifier.matchParentSize())
            when (wish.standing) {
                Standing.HERE -> Mark(PlayerIcons.Check, stringResource(R.string.wish_here), Modifier.align(Alignment.TopEnd))
                Standing.WANTED -> Mark(LibraryIcons.Clock, stringResource(R.string.wish_wanted), Modifier.align(Alignment.TopEnd))
                Standing.NONE -> Unit
            }
        }
        val caption = LocalAppParts.current.caption
        if (caption != Caption.NONE) Text(
            words.name(wish.name), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Aurel.text,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (caption == Caption.FULL) MediaMeta(wish.year.ifEmpty { null }, wish.rating)
    }
}

@Composable
private fun Mark(icon: ImageVector, name: String, modifier: Modifier) {
    Box(modifier.padding(6.dp).size(20.dp).background(Color(0xE609090B), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, name, tint = Color.White, modifier = Modifier.size(13.dp))
    }
}

/** What is on its way, asked again every few seconds while someone looks. */
@Composable
internal fun rememberArrivals(): Loaded<Arrivals> {
    val ctx = LocalContext.current
    val aurel = ctx.app.aurel
    val lifecycle = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    val first: Load<Arrivals> = remember { (ScreenCache.get("arrivals")?.value as? Arrivals)?.let { Load.Ok(it) } ?: Load.Loading }
    val state by produceState(first, tick) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val moving = try {
                    val all = aurel.arrivals()
                    ScreenCache.put("arrivals", all)
                    value = Load.Ok(all)
                    all.items.any { it.stage == Stage.MOVING }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One answer that got lost is no reason to take the list away.
                    if (value !is Load.Ok) value = Load.Fail(ctx.getString(e.reason))
                    false
                }
                delay(if (moving) 5_000 else 15_000)
            }
        }
    }
    return Loaded(state) { tick++ }
}

/** How far a download is, or why it stands still. */
@Composable
internal fun arrivalLine(a: Arrival): String {
    val words = timeWords()
    val percent = "${(a.progress * 100).toInt()}%"
    val size = a.bytes.takeIf { it > 0 }?.let { words.name(bytes(it)) }
    return when (a.stage) {
        Stage.MOVING -> listOfNotNull(percent, a.leftMs?.takeIf { it > 0 }?.let(words::left), size)
        Stage.WAITING -> listOfNotNull(stringResource(R.string.download_waiting), size)
        Stage.PAUSED -> listOf(stringResource(R.string.download_paused), percent)
        Stage.STUCK -> listOf(stringResource(R.string.stage_stuck), percent)
        Stage.SORTING -> listOf(stringResource(R.string.stage_sorting))
    }.joinToString(DOT)
}

/** Which part of a series a download brings: "Season 2 · Episodes 1–8". */
@Composable
internal fun partLine(a: Arrival): String? {
    if (!a.series) return a.year.ifEmpty { null }
    val words = timeWords()
    val run = a.episodes.size > 1 && a.episodes.last() - a.episodes.first() == a.episodes.size - 1
    return listOfNotNull(
        a.season.takeIf { it > 0 }?.let { stringResource(R.string.season_number, it.toString()) },
        when {
            a.episodes.isEmpty() -> null
            a.episodes.size == 1 -> stringResource(R.string.episode_number, a.episodes[0].toString())
            run -> stringResource(R.string.episode_range, a.episodes.first().toString(), a.episodes.last().toString())
            else -> pluralStringResource(R.plurals.episodes_count, a.episodes.size, a.episodes.size)
        },
        a.episode?.let(words::name),
    ).joinToString(DOT).ifEmpty { null }
}
