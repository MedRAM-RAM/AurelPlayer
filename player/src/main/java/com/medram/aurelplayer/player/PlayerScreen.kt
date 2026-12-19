package com.medram.aurelplayer.player

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.medram.aurelplayer.core.SegmentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the player needs from its activity. */
interface PlayerHost {
    val pipSupported: Boolean
    fun close()
    fun enterPip()
    /** Leaves the player screen but keeps playing; the app shows a mini player. */
    fun minimize()
    fun pickSubtitleFile()
    /** 0..1, or a negative value for the system brightness. */
    fun setBrightness(value: Float)
    fun brightness(): Float
    /** Null when the stream may not leave the app (its URL would need a credential). */
    val externalPlayerUrl: String?
    fun openExternal(url: String)
    /** Cycles automatic → landscape → portrait. */
    fun toggleOrientation()
}

@Composable
fun PlayerScreen(vm: PlayerViewModel, host: PlayerHost, inPip: Boolean) {
    val state by vm.state.collectAsStateWithLifecycle()
    val engine = vm.engine
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<SheetPage?>(null) }
    var showStats by remember { mutableStateOf(false) }
    var resize by remember { mutableStateOf(ResizeMode.FIT) }
    var head by remember { mutableStateOf(Playhead(false, 0, 0, 0, 1f)) }
    var seekPreview by remember { mutableStateOf<Long?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var speedBoost by remember { mutableStateOf(false) }
    var normalSpeed by remember { mutableFloatStateOf(1f) }
    var hideJob by remember { mutableStateOf<Job?>(null) }
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    fun bump() {
        hideJob?.cancel()
        hideJob = scope.launch { delay(4000); if (head.playing && page == null) controls = false }
    }

    LaunchedEffect(engine) {
        while (true) {
            engine?.snapshot()?.let { head = Playhead(it.isPlaying, it.positionMs, it.durationMs, it.bufferedMs, it.speed) }
            delay(250)
        }
    }
    LaunchedEffect(hint) { if (hint != null) { delay(1200); hint = null } }
    LaunchedEffect(controls, head.playing) { if (controls) bump() }

    val actions = remember(state.settings.buttons, state.caps, state.stream, host.pipSupported, host.externalPlayerUrl) {
        PlayerAction.resolve(state.settings.buttons).filter { a ->
            (a.cap == null || a.cap in state.caps) &&
                (a != PlayerAction.CHAPTERS || state.stream?.item?.chapters.orEmpty().size > 1) &&
                (a != PlayerAction.EPISODES || state.stream?.item?.seriesId != null) &&
                (a != PlayerAction.PIP || host.pipSupported) &&
                (a != PlayerAction.EXTERNAL || host.externalPlayerUrl != null)
        }
    }

    fun onAction(a: PlayerAction) {
        val e = engine ?: return
        when (a) {
            PlayerAction.AUDIO -> page = SheetPage.AUDIO
            PlayerAction.SUBTITLES -> page = SheetPage.SUBTITLES
            PlayerAction.SPEED -> page = SheetPage.SPEED
            PlayerAction.ASPECT -> page = SheetPage.ASPECT
            PlayerAction.REPEAT -> { vm.cycleRepeat(); hint = ctx.getString(if (state.repeat == Repeat.OFF) R.string.player_repeat_one else R.string.player_repeat) + if (state.repeat == Repeat.OFF) "" else ": ✕" }
            PlayerAction.SLEEP -> page = SheetPage.SLEEP
            PlayerAction.AB -> { vm.toggleAb(); bump() }
            PlayerAction.CHAPTERS -> page = SheetPage.CHAPTERS
            PlayerAction.EPISODES -> page = SheetPage.EPISODES
            PlayerAction.SUB_DELAY -> page = SheetPage.SUB_DELAY
            PlayerAction.AUDIO_DELAY -> page = SheetPage.AUDIO_DELAY
            PlayerAction.BOOST -> page = SheetPage.BOOST
            PlayerAction.EQUALIZER -> page = SheetPage.EQUALIZER
            PlayerAction.CROP -> page = SheetPage.CROP
            PlayerAction.PICTURE -> page = SheetPage.PICTURE
            PlayerAction.SHADERS -> page = SheetPage.SHADERS
            PlayerAction.FRAME -> { e.frameStep(true); bump() }
            PlayerAction.ROTATE -> host.toggleOrientation()
            PlayerAction.MINIMIZE -> host.minimize()
            PlayerAction.PIP -> host.enterPip()
            PlayerAction.LOCK -> { locked = true; controls = false }
            PlayerAction.SCREENSHOT -> scope.launch {
                val dir = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES) ?: ctx.cacheDir
                val file = withContext(Dispatchers.IO) { e.screenshot(dir) }
                hint = ctx.getString(if (file != null) R.string.player_screenshot_saved else R.string.player_screenshot_failed)
            }
            PlayerAction.AUDIO_ONLY -> vm.toggleAudioOnly()
            PlayerAction.STATS -> showStats = !showStats
            PlayerAction.ENGINE -> page = SheetPage.ENGINE
            PlayerAction.EXTERNAL -> host.externalPlayerUrl?.let(host::openExternal)
            PlayerAction.SETTINGS -> page = SheetPage.SETTINGS
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // One view per engine: a new engine must not reuse the old engine's surface.
        androidx.compose.runtime.key(engine) { engine?.Surface(Modifier.fillMaxSize(), resize, state.settings) }

        if (!inPip) {
            GestureLayer(
                enabled = state.settings.gestures,
                locked = locked,
                onTap = { controls = !controls },
                onDoubleTap = { zone ->
                    val p = engine ?: return@GestureLayer
                    when (zone) {
                        -1 -> { p.seekBack(); hint = "−${state.settings.seekStepSec}s" }
                        1 -> { p.seekForward(); hint = "+${state.settings.seekStepSec}s" }
                        else -> if (p.snapshot().isPlaying) p.pause() else p.play()
                    }
                },
                onHorizontal = { fraction, done ->
                    val p = engine ?: return@GestureLayer
                    val target = PlaybackRules.dragSeek(p.snapshot().positionMs, head.durationMs, fraction)
                    if (done) { p.seekTo(target); seekPreview = null } else seekPreview = target
                },
                onVertical = { rightSide, delta ->
                    if (rightSide) {
                        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val next = (now + (delta * max).toInt().let { if (it == 0) (if (delta > 0) 1 else -1) else it }).coerceIn(0, max)
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                        hint = "🔊 ${next * 100 / max.coerceAtLeast(1)}%"
                    } else {
                        val cur = host.brightness().let { if (it < 0) 0.5f else it }
                        val next = (cur + delta).coerceIn(0.01f, 1f)
                        host.setBrightness(next)
                        hint = "☀ ${(next * 100).toInt()}%"
                    }
                },
                onPinch = { zoomIn ->
                    resize = if (zoomIn) ResizeMode.FILL else ResizeMode.FIT
                    hint = ctx.getString(if (zoomIn) R.string.player_fill else R.string.player_fit)
                },
                onLongPress = { down ->
                    val p = engine ?: return@GestureLayer
                    if (down && !speedBoost) {
                        normalSpeed = p.snapshot().speed
                        speedBoost = true
                        p.setSpeed(state.settings.longPressSpeed)
                    } else if (!down && speedBoost) {
                        speedBoost = false
                        p.setSpeed(normalSpeed)
                    }
                },
            )
        }

        if (state.audioOnly && !inPip) Icon(AurelIcons.Headphones, null, tint = Color(0x55FFFFFF), modifier = Modifier.align(Alignment.Center).size(96.dp))

        if (state.loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.primary)

        (hint ?: seekPreview?.let { PlaybackRules.formatTime(it) } ?: if (speedBoost) "${state.settings.longPressSpeed}×" else null)?.let {
            Text(
                it,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(Color(0x99000000)).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }

        if (showStats && !inPip) StatsPanel(state, Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(top = 64.dp, start = 12.dp))

        if (!inPip && !locked) {
            AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Controls(
                    state = state,
                    head = head.copy(positionMs = seekPreview ?: head.positionMs),
                    actions = actions,
                    preview = { vm.preview(it) },
                    cb = ControlCallbacks(
                        onBack = host::close,
                        onPlayPause = { engine?.let { if (it.snapshot().isPlaying) it.pause() else it.play() }; bump() },
                        onSeekBack = { engine?.seekBack(); bump() },
                        onSeekForward = { engine?.seekForward(); bump() },
                        onSeek = { engine?.seekTo(it); bump() },
                        onPreviousChapter = { vm.previousChapter(); bump() },
                        onNext = { if (state.nextEpisode != null) vm.playNext() else vm.nextChapter(); bump() },
                        onAction = { a -> onAction(a); bump() },
                    ),
                )
            }
        }
        if (locked && !inPip) {
            AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
                FilledTonalButton(onClick = { locked = false; controls = true }, modifier = Modifier.safeDrawingPadding().padding(24.dp)) {
                    Icon(AurelIcons.LockOpen, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.player_unlock))
                }
            }
        }

        if (!inPip) {
            state.activeSegment?.takeIf { !state.settings.autoSkipSegments }?.let { seg ->
                Button(
                    onClick = vm::skipSegment,
                    modifier = Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(end = 24.dp, bottom = 132.dp),
                ) {
                    Text(
                        stringResource(
                            when (seg.type) {
                                SegmentType.INTRO -> R.string.player_skip_intro
                                SegmentType.OUTRO -> R.string.player_skip_credits
                                SegmentType.RECAP -> R.string.player_skip_recap
                                else -> R.string.player_skip
                            },
                        ),
                    )
                }
            }
            state.countdown?.let { sec ->
                NextCard(
                    title = state.nextEpisode?.let { listOfNotNull(it.episodeLabel, it.name).joinToString(" · ") }.orEmpty(),
                    seconds = sec,
                    onPlay = { vm.playNext() },
                    onCancel = vm::cancelNext,
                    modifier = Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(end = 24.dp, bottom = 132.dp),
                )
            }
        }

        page?.let { p ->
            PlayerSheet(
                page = p,
                vm = vm,
                resize = resize,
                showStats = showStats,
                externalUrl = host.externalPlayerUrl,
                onResize = { resize = it },
                onStats = { showStats = it },
                onAddSubtitle = { page = null; host.pickSubtitleFile() },
                onExternal = { url -> page = null; host.openExternal(url) },
                onPage = { page = it },
                onDismiss = { page = null; bump() },
            )
        }

        if (state.stillWatching) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.player_still_watching)) },
                text = { Text(stringResource(R.string.player_still_watching_text)) },
                confirmButton = { TextButton(onClick = { vm.stillWatchingAnswer(true) }) { Text(stringResource(R.string.player_continue)) } },
                dismissButton = { TextButton(onClick = { vm.stillWatchingAnswer(false); host.close() }) { Text(stringResource(R.string.player_stop)) } },
            )
        }
        state.error?.let { err ->
            AlertDialog(
                onDismissRequest = vm::dismissError,
                title = { Text(stringResource(R.string.player_error)) },
                text = { Text(err) },
                confirmButton = {
                    if (state.canRetryTranscode) {
                        TextButton(onClick = { vm.dismissError(); vm.retryWithTranscode() }) { Text(stringResource(R.string.player_retry_transcode)) }
                    } else {
                        TextButton(onClick = host::close) { Text(stringResource(R.string.player_close)) }
                    }
                },
                dismissButton = if (state.canRetryTranscode) ({ TextButton(onClick = host::close) { Text(stringResource(R.string.player_close)) } }) else null,
            )
        }
    }
}
