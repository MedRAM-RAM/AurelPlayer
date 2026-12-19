package com.medram.aurelplayer.player

import android.content.Context
import android.graphics.Color as AColor
import android.media.AudioManager
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.SegmentType
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the player needs from its activity. */
interface PlayerHost {
    val pipSupported: Boolean
    fun close()
    fun enterPip()
    fun pickSubtitleFile()
    /** 0..1, or a negative value for the system brightness. */
    fun setBrightness(value: Float)
    fun brightness(): Float
    /** Null when the stream may not leave the app (its URL would need a credential). */
    val externalPlayerUrl: String?
    fun openExternal(url: String)
}

private enum class Sheet { TRACKS, OPTIONS }

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(vm: PlayerViewModel, host: PlayerHost, inPip: Boolean) {
    val state by vm.state.collectAsStateWithLifecycle()
    val player = vm.player
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var showStats by remember { mutableStateOf(false) }
    var resize by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var seekPreview by remember { mutableStateOf<Long?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var speedBoost by remember { mutableStateOf(false) }
    var normalSpeed by remember { mutableFloatStateOf(1f) }
    var hideJob by remember { mutableStateOf<Job?>(null) }
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    fun bump() {
        hideJob?.cancel()
        hideJob = scope.launch { delay(4000); if (playing && sheet == null) controls = false }
    }

    LaunchedEffect(player) {
        while (true) {
            player?.let { p ->
                position = p.currentPosition
                duration = p.duration.coerceAtLeast(0)
                playing = p.isPlaying
            }
            delay(250)
        }
    }
    LaunchedEffect(hint) { if (hint != null) { delay(900); hint = null } }
    LaunchedEffect(controls, playing) { if (controls) bump() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setKeepContentOnPlayerReset(true)
                }
            },
            update = { view ->
                view.player = player
                view.resizeMode = resize
                view.subtitleView?.let { applySubtitleStyle(it, state.settings) }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (!inPip) {
            GestureLayer(
                enabled = state.settings.gestures,
                locked = locked,
                onTap = { controls = !controls },
                onDoubleTap = { zone ->
                    val p = player ?: return@GestureLayer
                    when (zone) {
                        -1 -> { p.seekBack(); hint = "−${state.settings.seekStepSec}s" }
                        1 -> { p.seekForward(); hint = "+${state.settings.seekStepSec}s" }
                        else -> if (p.isPlaying) p.pause() else p.play()
                    }
                },
                onHorizontal = { fraction, done ->
                    val p = player ?: return@GestureLayer
                    val target = PlaybackRules.dragSeek(p.currentPosition, duration, fraction)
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
                    resize = if (zoomIn) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    hint = ctx.getString(if (zoomIn) R.string.player_fill else R.string.player_fit)
                },
                onLongPress = { down ->
                    val p = player ?: return@GestureLayer
                    if (down && !speedBoost) {
                        normalSpeed = p.playbackParameters.speed
                        speedBoost = true
                        p.setPlaybackSpeed(state.settings.longPressSpeed)
                    } else if (!down && speedBoost) {
                        speedBoost = false
                        p.setPlaybackSpeed(normalSpeed)
                    }
                },
            )
        }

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
                    playing = playing,
                    position = seekPreview ?: position,
                    duration = duration,
                    pip = host.pipSupported,
                    onBack = host::close,
                    onPlayPause = { player?.let { if (it.isPlaying) it.pause() else it.play() }; bump() },
                    onSeekBack = { player?.seekBack(); bump() },
                    onSeekForward = { player?.seekForward(); bump() },
                    onSeek = { player?.seekTo(it); bump() },
                    onTracks = { sheet = Sheet.TRACKS },
                    onOptions = { sheet = Sheet.OPTIONS },
                    onLock = { locked = true; controls = false },
                    onPip = host::enterPip,
                    onNext = { vm.playNext() },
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
                    modifier = Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(end = 24.dp, bottom = 96.dp),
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
                    modifier = Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(end = 24.dp, bottom = 96.dp),
                )
            }
        }

        sheet?.let { s ->
            PlayerSheet(
                sheet = s.name,
                vm = vm,
                resize = resize,
                showStats = showStats,
                externalUrl = host.externalPlayerUrl,
                onResize = { resize = it },
                onStats = { showStats = it },
                onAddSubtitle = { sheet = null; host.pickSubtitleFile() },
                onExternal = { url -> sheet = null; host.openExternal(url) },
                onDismiss = { sheet = null; bump() },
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

@OptIn(UnstableApi::class)
private fun applySubtitleStyle(view: SubtitleView, s: PlayerSettings) {
    view.setApplyEmbeddedStyles(true)
    view.setStyle(
        CaptionStyleCompat(
            s.subtitleColor.toInt(),
            if (s.subtitleBackground) AColor.argb(170, 0, 0, 0) else AColor.TRANSPARENT,
            AColor.TRANSPARENT,
            if (s.subtitleBackground) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
            AColor.BLACK,
            null,
        ),
    )
    view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * s.subtitleSize)
    view.setBottomPaddingFraction(s.subtitleBottomPercent / 100f)
}

@Composable
private fun GestureLayer(
    enabled: Boolean,
    locked: Boolean,
    onTap: () -> Unit,
    onDoubleTap: (zone: Int) -> Unit,
    onHorizontal: (fraction: Float, done: Boolean) -> Unit,
    onVertical: (rightSide: Boolean, delta: Float) -> Unit,
    onPinch: (zoomIn: Boolean) -> Unit,
    onLongPress: (down: Boolean) -> Unit,
) {
    val gestures = enabled && !locked
    // Player gestures are physical (left = brightness, right = volume) in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(gestures) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = if (gestures) { o ->
                            val third = size.width / 3f
                            onDoubleTap(if (o.x < third) -1 else if (o.x > 2 * third) 1 else 0)
                        } else null,
                        onLongPress = if (gestures) { _ -> onLongPress(true) } else null,
                        onPress = {
                            if (gestures) {
                                tryAwaitRelease()
                                onLongPress(false)
                            }
                        },
                    )
                }
                .pointerInput(gestures) {
                    if (!gestures) return@pointerInput
                    var axis = 0 // 1 horizontal, 2 vertical
                    var total = 0f
                    var startX = 0f
                    detectDragGestures(
                        onDragStart = { o -> axis = 0; total = 0f; startX = o.x },
                        onDragEnd = { if (axis == 1) onHorizontal(total / size.width, true) },
                        onDragCancel = { if (axis == 1) onHorizontal(0f, true) },
                    ) { change, drag ->
                        if (axis == 0) axis = if (abs(drag.x) > abs(drag.y)) 1 else 2
                        change.consume()
                        if (axis == 1) {
                            total += drag.x
                            onHorizontal(total / size.width, false)
                        } else {
                            onVertical(startX > size.width / 2f, -drag.y / size.height)
                        }
                    }
                }
                .pointerInput(gestures) {
                    if (!gestures) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var zoom = 1f
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2) {
                                val a = event.changes[0]
                                val b = event.changes[1]
                                val now = (a.position - b.position).getDistance()
                                val before = (a.previousPosition - b.previousPosition).getDistance()
                                if (before > 0f) zoom *= now / before
                            }
                        } while (event.changes.any { it.pressed })
                        if (zoom > 1.15f) onPinch(true) else if (zoom < 0.87f) onPinch(false)
                    }
                },
        )
    }
}

@Composable
private fun Controls(
    state: PlayerUiState,
    playing: Boolean,
    position: Long,
    duration: Long,
    pip: Boolean,
    onBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onSeek: (Long) -> Unit,
    onTracks: () -> Unit,
    onOptions: () -> Unit,
    onLock: () -> Unit,
    onPip: () -> Unit,
    onNext: () -> Unit,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
        Row(
            Modifier.fillMaxWidth().align(Alignment.TopCenter).safeDrawingPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CtlButton(AurelIcons.Back, stringResource(R.string.player_back), onBack)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(state.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                state.subtitle?.let { Text(it, color = Color(0xCCFFFFFF), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            CtlButton(AurelIcons.Subtitles, stringResource(R.string.player_tracks), onTracks)
            CtlButton(AurelIcons.Tune, stringResource(R.string.player_options), onOptions)
            CtlButton(AurelIcons.Lock, stringResource(R.string.player_lock), onLock)
            if (pip) CtlButton(AurelIcons.Pip, stringResource(R.string.player_pip), onPip)
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                CtlButton(AurelIcons.Rewind, stringResource(R.string.player_seek_back), onSeekBack, big = true)
                IconButton(
                    onClick = onPlayPause,
                    modifier = Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        if (playing) AurelIcons.Pause else AurelIcons.Play,
                        stringResource(if (playing) R.string.player_pause else R.string.player_play),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(40.dp),
                    )
                }
                CtlButton(AurelIcons.Forward, stringResource(R.string.player_seek_forward), onSeekForward, big = true)
            }

            Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val shown = dragging?.let { (it * duration).toLong() } ?: position
                    Text(PlaybackRules.formatTime(shown), color = Color.White, fontSize = 13.sp)
                    Slider(
                        value = dragging ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                        onValueChange = { dragging = it },
                        onValueChangeFinished = { dragging?.let { onSeek((it * duration).toLong()) }; dragging = null },
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color(0x55FFFFFF),
                        ),
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                    Text(PlaybackRules.formatTime(duration), color = Color.White, fontSize = 13.sp)
                    if (state.nextEpisode != null) CtlButton(AurelIcons.SkipNext, stringResource(R.string.player_next), onNext)
                }
            }
        }
    }
}

@Composable
private fun CtlButton(icon: ImageVector, label: String, onClick: () -> Unit, big: Boolean = false) {
    IconButton(onClick = onClick, modifier = Modifier.size(if (big) 56.dp else 48.dp)) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(if (big) 34.dp else 24.dp))
    }
}

@Composable
private fun NextCard(title: String, seconds: Int, onPlay: () -> Unit, onCancel: () -> Unit, modifier: Modifier) {
    Column(
        modifier.width(280.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp),
    ) {
        Text(stringResource(R.string.player_next_in, seconds), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPlay) { Text(stringResource(R.string.player_play_now)) }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.player_cancel)) }
        }
    }
}

@Composable
private fun StatsPanel(state: PlayerUiState, modifier: Modifier) {
    val s = state.stats
    val method = when (s.method) {
        com.medram.aurelplayer.core.PlayMethod.DIRECT_PLAY -> stringResource(R.string.player_method_direct)
        com.medram.aurelplayer.core.PlayMethod.DIRECT_STREAM -> stringResource(R.string.player_method_remux)
        com.medram.aurelplayer.core.PlayMethod.TRANSCODE -> stringResource(R.string.player_method_transcode)
        null -> "—"
    }
    val lines = listOf(
        stringResource(R.string.stats_method) to method,
        stringResource(R.string.stats_video) to listOfNotNull(s.videoCodec, s.range).joinToString(" · ").ifEmpty { "—" },
        stringResource(R.string.stats_resolution) to listOfNotNull(s.resolution, s.frameRate?.let { "%.3g fps".format(java.util.Locale.ROOT, it) }).joinToString(" · ").ifEmpty { "—" },
        stringResource(R.string.stats_bitrate) to (s.bitrateKbps?.let { "$it kbps" } ?: "—"),
        stringResource(R.string.stats_audio) to listOfNotNull(s.audioCodec, s.audioChannels?.let { "${it}ch" }).joinToString(" · ").ifEmpty { "—" },
        stringResource(R.string.stats_container) to (s.container ?: "—"),
        stringResource(R.string.stats_dropped) to s.droppedFrames.toString(),
        stringResource(R.string.stats_buffer) to "${s.bufferedSec}s",
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xB3000000)).padding(12.dp)) {
            lines.forEach { (k, v) ->
                Row { Text("$k  ", color = Color(0xFF9CA1CF), fontSize = 12.sp); Text(v, color = Color.White, fontSize = 12.sp) }
            }
        }
    }
}
