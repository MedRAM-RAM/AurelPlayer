package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Ground
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Verse
import com.medram.aurelplayer.core.Verses
import com.medram.aurelplayer.core.words
import com.medram.aurelplayer.player.Jukebox
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.R as PlayerR
import com.medram.aurelplayer.player.Repeat
import com.medram.aurelplayer.player.Tune
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.looks.ChoiceRow
import com.medram.aurelplayer.ui.looks.Extra
import com.medram.aurelplayer.ui.looks.PhoneChoice
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.TitleMenu
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.delay

private const val HOUR = 3_600_000L
private const val MINUTE = 60_000L

/** What the hands on this page do. */
internal class Knobs(
    val toggle: () -> Unit = {}, val previous: () -> Unit = {}, val next: () -> Unit = {}, val seek: (Long) -> Unit = {}, val shuffle: (Boolean) -> Unit = {}, val repeat: (Repeat) -> Unit = {},
    val jump: (Int) -> Unit = {}, val remove: (Int) -> Unit = {}, val move: (Int, Int) -> Unit = { _, _ -> }, val sleep: (Long?) -> Unit = {},
)

private fun knobs(box: Jukebox) = Knobs(box::toggle, box::previous, box::next, box::seek, box::shuffle, box::repeat, box::jump, box::remove, box::move, box::sleep)

/** The song that is heard: its cover, its words, and what comes after it. */
@Composable
fun ListenScreen(actions: Actions, onBack: () -> Unit) {
    val app = LocalContext.current.app
    val tune by app.jukebox.now.collectAsState()
    val now = tune
    // Nothing left to listen to, as after a stop on the lock screen.
    LaunchedEffect(now == null) { if (now == null) onBack() }
    if (now == null) {
        Box(Modifier.fillMaxSize().background(Aurel.bg))
        return
    }
    val song = now.song
    val verses = if (song.track?.words != true) null else rememberLoad(song.id, cacheKey = "words:${song.id}", freshMs = 24 * HOUR) { app.client.words(song.id) }.state
    ListenContent(now, app.jukebox::positionMs, (verses as? Load.Ok)?.value.orEmpty(), remember(app) { knobs(app.jukebox) }, actions, onBack) { app.client.setFavorite(song.id, it) }
}

private enum class Side { COVER, WORDS, QUEUE }

@Composable
internal fun ListenContent(tune: Tune, positionMs: () -> Long, verses: List<Verse>, knobs: Knobs, actions: Actions, onBack: () -> Unit, onFavorite: suspend (Boolean) -> Unit) {
    val song = tune.song
    var side by rememberSaveable { mutableStateOf(Side.COVER) }
    var sleeping by remember { mutableStateOf(false) }
    var held by remember { mutableIntStateOf(-1) }
    // A song without words gives their place back to its cover, and the next one that has some takes it again.
    val shown = if (side == Side.WORDS && verses.isEmpty()) Side.COVER else side
    val ground by animateColorAsState(Ground.of(song.hash)?.let(::Color) ?: Aurel.bg, tween(500), label = "ground")
    val controls: @Composable (wide: Boolean) -> Unit = { wide ->
        Names(song, actions, onFavorite)
        Line(song, tune, positionMs, knobs.seek)
        Transport(tune, knobs)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (verses.isNotEmpty() && (!wide || shown == Side.QUEUE)) PhoneChoice(
                if (shown == Side.WORDS) LibraryIcons.Note else LibraryIcons.Words, stringResource(if (shown == Side.WORDS) R.string.music_cover else R.string.music_words), Modifier.widthIn(min = 76.dp),
            ) { side = if (shown == Side.WORDS) Side.COVER else Side.WORDS }
            if (!wide || shown != Side.QUEUE && verses.isNotEmpty()) PhoneChoice(
                if (shown == Side.QUEUE) LibraryIcons.Note else LibraryIcons.List, stringResource(if (shown == Side.QUEUE) R.string.music_cover else R.string.music_queue), Modifier.widthIn(min = 76.dp),
            ) { side = if (shown == Side.QUEUE) Side.COVER else Side.QUEUE }
            PhoneChoice(PlayerIcons.Moon, sleepLabel(tune.sleepAt), Modifier.widthIn(min = 76.dp)) { sleeping = true }
            PhoneChoice(LibraryIcons.More, stringResource(R.string.more), Modifier.widthIn(min = 76.dp)) { held = tune.at }
        }
    }
    val queue: @Composable () -> Unit = { Queue(tune, knobs.jump) { held = it } }
    val lines: @Composable (Boolean) -> Unit = { wide -> Words(song, verses, tune.on, positionMs, wide) { knobs.seek(it); if (!tune.on) knobs.toggle() } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Aurel.bg).background(Brush.verticalGradient(0f to ground, 0.85f to ground.copy(alpha = 0.35f), 1f to ground.copy(alpha = 0.2f)))) {
        if (maxWidth > maxHeight && maxWidth >= 560.dp) {
            val tv = television()
            val height = maxHeight
            Row(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = if (tv) 48.dp else 24.dp, vertical = if (tv) 28.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(if (tv) 56.dp else 32.dp),
            ) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                    if (!tv) Fold(onBack)
                    // A phone on its side has no height for a cover above the controls.
                    if (height >= 480.dp) Box(Modifier.weight(1f, fill = false).heightIn(max = height * 0.45f).aspectRatio(1f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(12.dp))) { CoverOf(song, Modifier.fillMaxSize()) }
                    controls(true)
                }
                Box(Modifier.weight(1f).fillMaxHeight()) { if (verses.isNotEmpty() && shown != Side.QUEUE) lines(true) else queue() }
            }
        } else Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Crossfade(shown, animationSpec = tween(220), label = "side") {
                    when (it) {
                        Side.COVER -> CoverOf(song, Modifier.fillMaxWidth().heightIn(max = 560.dp).aspectRatio(1f).melting())
                        Side.WORDS -> Box(Modifier.statusBarsPadding().padding(top = 48.dp)) { lines(false) }
                        Side.QUEUE -> Box(Modifier.statusBarsPadding().padding(top = 48.dp)) { queue() }
                    }
                }
                Box(Modifier.statusBarsPadding().padding(start = 6.dp)) { Fold(onBack) }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 10.dp)) { controls(false) }
        }
    }
    if (sleeping) SleepPlate(tune.sleepAt, { knobs.sleep(it); sleeping = false }) { sleeping = false }
    tune.songs.getOrNull(held)?.let { item ->
        val at = held
        TitleMenu(
            item, actions, onChanged = {},
            extras = listOfNotNull(
                if (at > 0) Extra(stringResource(R.string.playlist_up), PlayerIcons.Up) { knobs.move(at, at - 1) } else null,
                if (at < tune.songs.lastIndex) Extra(stringResource(R.string.playlist_down), PlayerIcons.Chevron) { knobs.move(at, at + 1) } else null,
                Extra(stringResource(R.string.music_remove), PlayerIcons.Close) { knobs.remove(at) },
            ),
        ) { held = -1 }
    }
}

/** Lets the foot of a picture run out into whatever is behind it. */
private fun Modifier.melting() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** Folds the page back into the strip at the foot of the others. */
@Composable
private fun Fold(onBack: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onBack),
        contentAlignment = Alignment.Center,
    ) { Icon(PlayerIcons.Chevron, stringResource(R.string.back), tint = Color.White, modifier = Modifier.size(26.dp)) }
}

@Composable
private fun CoverOf(song: Item, modifier: Modifier) {
    // Between two songs of one album nothing moves.
    Crossfade(song.posterUrl, modifier, animationSpec = tween(300), label = "cover") { url ->
        Box(Modifier.fillMaxSize().background(Color(0x14FFFFFF)), contentAlignment = Alignment.Center) {
            if (url == null) Icon(LibraryIcons.Note, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(72.dp))
            else AsyncImage(url.replace("maxWidth=480", "maxWidth=1080"), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun Names(song: Item, actions: Actions, onFavorite: suspend (Boolean) -> Unit) {
    val favorite = rememberTitleToggle(song.id, song.favorite, onFavorite)
    val track = song.track
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(song.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val by = track?.artist
            if (!by.isNullOrBlank()) Text(
                by,
                Modifier.offset(x = (-8).dp).clip(RoundedCornerShape(8.dp))
                    .then(track.artistId?.let { id -> Modifier.tvFocus().clickable(role = Role.Button) { actions.go(Route.Artist(id.toString(), by)) } } ?: Modifier)
                    .heightIn(min = 36.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.76f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        RowButton(if (favorite.checked) PlayerIcons.HeartFilled else PlayerIcons.Heart, stringResource(if (favorite.checked) R.string.favorite_in else R.string.favorite_add)) { favorite.change(!favorite.checked) }
    }
}

/** Time runs from left to right in every language, like on the player itself. */
@Composable
private fun Line(song: Item, tune: Tune, positionMs: () -> Long, onSeek: (Long) -> Unit) {
    val length = song.runtimeMs?.takeIf { it > 0 } ?: return
    var dragged by remember(song.id) { mutableStateOf<Float?>(null) }
    val now by produceState(positionMs(), song.id, tune.at) {
        while (true) {
            value = positionMs()
            delay(250)
        }
    }
    val at = (dragged?.let { (it * length).toLong() } ?: now).coerceIn(0, length)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.padding(top = 4.dp)) {
            Bar(at.toFloat() / length, stringResource(PlayerR.string.player_seek_bar), 5, { dragged = it }) { dragged?.let { onSeek((it * length).toLong()) }; dragged = null }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(PlaybackRules.formatTime(at), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.72f))
                Text(PlaybackRules.formatTime(length), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.72f))
            }
        }
    }
    if (tune.failed) Text(stringResource(R.string.music_failed), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Color.White)
}

@Composable
private fun Transport(tune: Tune, knobs: Knobs) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Symbol(LibraryIcons.Shuffle, stringResource(if (tune.shuffled) R.string.music_shuffle_off else R.string.shuffle), 23, Modifier.dimmed(!tune.shuffled)) { knobs.shuffle(!tune.shuffled) }
            Symbol(PlayerIcons.Next, stringResource(R.string.remote_previous), 28, Modifier.graphicsLayer { scaleX = -1f }, onClick = knobs.previous)
            Symbol(
                if (tune.on) PlayerIcons.Pause else PlayerIcons.Play, stringResource(if (tune.on) PlayerR.string.player_pause else PlayerR.string.player_play), 46, button = 76, initial = television(),
                onClick = knobs.toggle,
            )
            Symbol(PlayerIcons.Next, stringResource(R.string.remote_next), 28, onClick = knobs.next)
            val (icon, name, then) = when (tune.repeat) {
                Repeat.OFF -> Triple(LibraryIcons.Repeat, R.string.music_repeat, Repeat.ALL)
                Repeat.ALL -> Triple(LibraryIcons.Repeat, R.string.music_repeat_one, Repeat.ONE)
                Repeat.ONE -> Triple(LibraryIcons.RepeatOne, R.string.music_repeat_off, Repeat.OFF)
            }
            Symbol(icon, stringResource(name), 23, Modifier.dimmed(tune.repeat == Repeat.OFF)) { knobs.repeat(then) }
        }
    }
}

private fun Modifier.dimmed(off: Boolean) = graphicsLayer { alpha = if (off) 0.5f else 1f }

/** The songs in the order they play, from the one that is heard. */
@Composable
private fun Queue(tune: Tune, onJump: (Int) -> Unit, onMenu: (Int) -> Unit) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (tune.at - 1).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 16.dp)) {
        // A song can stand in it twice, so only the place tells one from another.
        itemsIndexed(tune.songs, contentType = { _, _ -> "song" }) { i, song -> SongRow(song, song.track?.artist, i == tune.at, { onJump(i) }, { onMenu(i) }) }
    }
}

/** The words of a song. With times the line that is sung stands out and leads the page along; a tap sings on from a line. */
@Composable
private fun Words(song: Item, verses: List<Verse>, on: Boolean, positionMs: () -> Long, wide: Boolean, onSeek: (Long) -> Unit) {
    if (verses.isEmpty()) return EmptyBox(stringResource(R.string.music_no_words))
    val timed = remember(verses) { verses.any { it.atMs != null } }
    val list = rememberLazyListState()
    val now by produceState(Verses.at(verses, positionMs()), verses) {
        while (timed) {
            value = Verses.at(verses, positionMs())
            delay(150)
        }
    }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    // Whoever reads ahead is left alone for a while.
    var reading by remember(song.id) { mutableStateOf(false) }
    LaunchedEffect(dragged) {
        if (dragged) reading = true else if (reading) {
            delay(4_000)
            reading = false
        }
    }
    LaunchedEffect(now, reading) { if (timed && !reading && now >= 0) list.animateScrollToItem(now, -list.layoutInfo.viewportSize.height / 3) }
    val style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (wide) 26.sp else 23.sp, lineHeight = if (wide) 38.sp else 34.sp, fontWeight = FontWeight.SemiBold, textDirection = TextDirection.Content)
    LazyColumn(Modifier.fillMaxSize().then(if (timed && on) Modifier.keepScreenOn() else Modifier), state = list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 160.dp)) {
        itemsIndexed(verses, contentType = { _, _ -> "verse" }) { i, verse ->
            val ink by animateColorAsState(Color.White.copy(alpha = if (!timed || i == now) 1f else 0.55f), tween(220), label = "verse")
            val at = verse.atMs
            Text(
                verse.text,
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .then(if (at != null && verse.text.isNotEmpty()) Modifier.tvFocus().clickable(role = Role.Button) { onSeek(at) } else if (television() && verse.text.isNotEmpty()) Modifier.tvFocus().clickable {} else Modifier)
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                style = style, color = ink,
            )
        }
    }
}

@Composable
private fun sleepLabel(at: Long?): String {
    val left by produceState(at?.minus(System.currentTimeMillis()), at) {
        while (at != null && at > 0) {
            value = at - System.currentTimeMillis()
            delay(1_000)
        }
        value = null
    }
    val rest = left
    return if (at == null || at == 0L || rest == null) stringResource(R.string.music_sleep) else PlaybackRules.formatTime(rest.coerceAtLeast(0))
}

@Composable
private fun SleepPlate(at: Long?, onPick: (Long?) -> Unit, onDismiss: () -> Unit) {
    PlateDialog(onDismiss) {
        Plate(stringResource(R.string.music_sleep), stringResource(R.string.music_sleep_text)) {
            ChoiceRow(stringResource(R.string.music_sleep_song), at == 0L, initial = at == null) { onPick(0) }
            listOf(15, 30, 45, 60, 90).forEach { ChoiceRow(stringResource(R.string.music_minutes, it), false) { onPick(it * MINUTE) } }
            if (at != null) TextAction(stringResource(R.string.music_sleep_off), { onPick(null) }, Modifier.fillMaxWidth(), start = true, padding = 14.dp, initial = true)
            Spacer(Modifier.size(4.dp))
        }
    }
}
