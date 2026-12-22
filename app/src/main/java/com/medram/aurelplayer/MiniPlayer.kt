package com.medram.aurelplayer

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.R as PlayerR
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private class MiniState(val title: String, val playing: Boolean, val progress: Float)

/**
 * The strip shown above the tab bar while a title plays and the player screen is behind the app: sound goes on,
 * tapping brings the player back, the cross stops it.
 */
@Composable
fun MiniPlayer() {
    val ctx = LocalContext.current
    var st by remember { mutableStateOf<MiniState?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            val live = PlayerActivity.live?.get()
            val p = live?.takeIf { it.minimized && !it.isFinishing }?.miniPlayer
            st = if (p == null) null else {
                val d = p.duration
                MiniState(p.mediaMetadata.title?.toString().orEmpty(), p.isPlaying, if (d > 0) (p.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f)
            }
            delay(500)
        }
    }
    val s = st ?: return
    Strip(
        s.title, null, s.playing, s.progress, stringResource(PlayerR.string.tools_stopped),
        onOpen = { ctx.startActivity(Intent(ctx, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) },
        onToggle = { PlayerActivity.live?.get()?.miniPlayer?.let { if (it.isPlaying) it.pause() else it.play() } },
    ) { PlayerActivity.live?.get()?.finish() }
}

/** The song that is heard while another page is open; tapping opens its page, the cross ends the music. */
@Composable
internal fun MusicBar(top: Route, open: (Route) -> Unit) {
    val box = LocalContext.current.app.jukebox
    val tune by box.now.collectAsState()
    val t = tune ?: return
    if (top == Route.Listening) return
    val at by produceState(box.positionMs, t.song.id, t.on) {
        while (true) {
            value = box.positionMs
            delay(1_000)
        }
    }
    Strip(
        t.song.name, t.song.track?.artist, t.on, t.song.runtimeMs?.takeIf { it > 0 }?.let { (at.toFloat() / it).coerceIn(0f, 1f) } ?: 0f, stringResource(R.string.music_stop),
        onOpen = { open(Route.Listening) }, onToggle = box::toggle, cover = t.song.posterUrl, onClose = { box.stop() },
    )
}

/** The same strip for what plays on another device; tapping opens its remote control, the cross only hides the strip. */
@Composable
internal fun ElsewhereBar(top: Route, open: (Route) -> Unit) {
    val far = LocalContext.current.app.elsewhere
    val seen by far.seen.collectAsState()
    val s = seen ?: return
    val playing = s.device.playing ?: return
    if (top is Route.Remote) return
    val item = playing.item
    val words = timeWords()
    val now by produceState(s.positionMs(), s) {
        while (true) {
            value = s.positionMs()
            delay(1_000)
        }
    }
    val opening = s.contact == Contact.WAITING
    Strip(
        item.seriesName ?: item.name, stringResource(if (opening) R.string.elsewhere_opening else R.string.elsewhere_on, words.name(s.device.name)), playing = !playing.paused || opening,
        item.runtimeMs?.takeIf { it > 0 }?.let { (now.toFloat() / it).coerceIn(0f, 1f) } ?: 0f, stringResource(R.string.elsewhere_hide),
        onOpen = { open(Route.Remote(s.device.id, s.device.name)) }, onToggle = { far.send(if (playing.paused) Order.Resume else Order.Pause) }, onClose = far::leave,
    )
}

/** The group this device is in while no player is open here; tapping opens its page, the cross leaves it. */
@Composable
internal fun GroupBar(top: Route, open: (Route) -> Unit) {
    val app = LocalContext.current.app
    val party by app.together.party.collectAsState()
    val aside by app.together.aside.collectAsState()
    val programme by app.together.programme.collectAsState()
    val scope = rememberCoroutineScope()
    val group = party ?: return
    if (top is Route.Together || programme?.now != null && !aside) return
    val words = timeWords()
    Strip(
        words.name(group.name), group.people.map(words::name).joinToString(stringResource(PlayerR.string.player_names)), playing = false, progress = 0f, stringResource(R.string.together_leave),
        onOpen = { open(Route.Together) }, onToggle = null,
    ) { scope.launch { attempt { app.together.leave() } } }
}

/** Tells why only the titles on this device are to be seen. */
@Composable
internal fun AwayBar() {
    val client = LocalContext.current.app.client
    val online by client.online.collectAsState()
    val kept by client.downloads.list.collectAsState()
    // A server that is found again at once was never worth a word.
    val away by produceState(false, online) {
        value = false
        if (online) return@produceState
        delay(3_000)
        value = true
    }
    if (!away || kept.none { it.step == Step.READY }) return
    Text(
        stringResource(R.string.away), Modifier.fillMaxWidth().padding(horizontal = if (television()) 48.dp else 16.dp, vertical = 9.dp),
        style = MaterialTheme.typography.bodySmall, color = Aurel.muted,
    )
}

@Composable
private fun Strip(title: String, detail: String?, playing: Boolean, progress: Float, close: String, onOpen: () -> Unit, onToggle: (() -> Unit)?, cover: String? = null, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Aurel.card2).padding(if (television()) 16.dp else 0.dp).tvFocus().clickable(onClick = onOpen)) {
        Row(Modifier.fillMaxWidth().padding(start = if (cover != null) 8.dp else 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cover != null) AsyncImage(cover, null, Modifier.padding(end = 12.dp).size(40.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f).padding(vertical = if (detail != null) 6.dp else 0.dp)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = Aurel.text)
                if (detail != null) Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Aurel.muted)
            }
            if (onToggle != null) IconButton(modifier = Modifier.tvFocus(), onClick = onToggle) {
                Icon(if (playing) AurelIcons.Pause else AurelIcons.Play, stringResource(if (playing) PlayerR.string.player_pause else PlayerR.string.player_play), Modifier.size(26.dp), tint = Aurel.text)
            }
            IconButton(modifier = Modifier.tvFocus(), onClick = onClose) { Icon(AurelIcons.Close, close, Modifier.size(22.dp), tint = Aurel.muted) }
        }
        val done = if (LocalLook.current == Look.CLASSIC) Aurel.accent else Color.White
        Box(Modifier.fillMaxWidth().height(2.dp).background(Color(0x33FFFFFF))) { Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(done)) }
    }
}
