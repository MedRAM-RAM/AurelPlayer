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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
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
import com.medram.aurelplayer.core.ControlsMode
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.SegmentType
import kotlin.math.abs
import kotlin.math.roundToInt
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
    /** Switches between landscape and portrait. */
    fun rotate() {}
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
    var buffered by remember { mutableLongStateOf(0L) }
    var level by remember { mutableStateOf<LevelHud?>(null) }
    var levelStart by remember { mutableFloatStateOf(0f) }
    var levelJob by remember { mutableStateOf<Job?>(null) }
    val haptics = LocalHapticFeedback.current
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
                buffered = p.bufferedPosition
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
                onVerticalStart = { rightSide ->
                    levelJob?.cancel()
                    levelStart = if (rightSide) {
                        audio.getStreamVolume(AudioManager.STREAM_MUSIC) / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1).toFloat()
                    } else {
                        host.brightness().let { if (it < 0) 0.5f else it }
                    }
                    level = LevelHud(volume = rightSide, value = levelStart)
                },
                onVertical = { rightSide, dragUp, height ->
                    val next = PlaybackRules.dragLevel(levelStart, dragUp, height)
                    val before = level?.value
                    if (rightSide) {
                        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val step = PlaybackRules.volumeStep(next, max)
                        if (step != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
                    } else {
                        host.setBrightness(next.coerceAtLeast(0.01f))
                    }
                    if ((next == 0f || next == 1f) && before != next) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    level = LevelHud(volume = rightSide, value = next)
                },
                onVerticalEnd = { levelJob = scope.launch { delay(800); level = null } },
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

        if (!inPip) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                AnimatedVisibility(level?.volume == false, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.CenterStart).safeDrawingPadding().padding(start = 28.dp)) {
                    LevelIndicator(volume = false, value = level?.value ?: 0f)
                }
                AnimatedVisibility(level?.volume == true, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.CenterEnd).safeDrawingPadding().padding(end = 28.dp)) {
                    LevelIndicator(volume = true, value = level?.value ?: 0f)
                }
            }
        }

        if (showStats && !inPip) StatsPanel(state, Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(top = 64.dp, start = 12.dp))

        if (!inPip && !locked) {
            AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Controls(
                    state = state,
                    mode = state.settings.controlsMode,
                    playing = playing,
                    position = seekPreview ?: position,
                    buffered = buffered,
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
                    onFit = {
                        resize = when (resize) {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                        hint = ctx.getString(
                            when (resize) {
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> R.string.player_fill
                                AspectRatioFrameLayout.RESIZE_MODE_FILL -> R.string.player_stretch
                                else -> R.string.player_fit
                            },
                        )
                        bump()
                    },
                    onStats = { showStats = !showStats; bump() },
                    onRotate = { host.rotate(); bump() },
                )
            }
        }
        if (locked && !inPip) {
            AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
                IconButton(
                    onClick = { locked = false; controls = true },
                    modifier = Modifier.safeDrawingPadding().padding(24.dp).size(56.dp).clip(CircleShape).background(Color(0x66000000)),
                ) {
                    Icon(AurelIcons.LockOpen, stringResource(R.string.player_unlock), tint = Color.White, modifier = Modifier.size(28.dp))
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
    onVerticalStart: (rightSide: Boolean) -> Unit,
    onVertical: (rightSide: Boolean, dragUp: Float, height: Float) -> Unit,
    onVerticalEnd: () -> Unit,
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
                    var dx = 0f
                    var dy = 0f
                    val slop = 12.dp.toPx() // no axis is chosen before the finger has moved this far
                    detectDragGestures(
                        onDragStart = { o -> axis = 0; total = 0f; dx = 0f; dy = 0f; startX = o.x },
                        onDragEnd = { if (axis == 1) onHorizontal(total / size.width, true) else if (axis == 2) onVerticalEnd() },
                        onDragCancel = { if (axis == 1) onHorizontal(0f, true) else if (axis == 2) onVerticalEnd() },
                    ) { change, drag ->
                        change.consume()
                        dx += drag.x
                        dy -= drag.y
                        if (axis == 0) {
                            if (abs(dx) < slop && abs(dy) < slop) return@detectDragGestures
                            axis = if (abs(dx) > abs(dy)) 1 else 2
                            // The slop is not counted, so the value starts moving from where it was.
                            dx = 0f
                            dy = 0f
                            if (axis == 2) onVerticalStart(startX > size.width / 2f)
                            return@detectDragGestures
                        }
                        if (axis == 1) {
                            total = dx
                            onHorizontal(total / size.width, false)
                        } else {
                            onVertical(startX > size.width / 2f, dy, size.height.toFloat())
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

private class Ctl(val icon: ImageVector, val label: String, val onClick: () -> Unit)

private data class LevelHud(val volume: Boolean, val value: Float)

private val Ink = Color(0xFF07081A)
private val TextShadow = Shadow(Color(0xCC000000), blurRadius = 6f)

/**
 * The floating dock: gradient shades at the top and bottom, the seek bar and one row of icons at the bottom.
 * No button sits in a container. [mode] decides which buttons are on screen; the rest stay in the two sheets.
 */
@Composable
private fun Controls(
    state: PlayerUiState,
    mode: ControlsMode,
    playing: Boolean,
    position: Long,
    buffered: Long,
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
    onFit: () -> Unit,
    onStats: () -> Unit,
    onRotate: () -> Unit,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val hasNext = state.nextEpisode != null
    val lock = Ctl(AurelIcons.Lock, stringResource(R.string.player_lock), onLock)
    val pipCtl = Ctl(AurelIcons.Pip, stringResource(R.string.player_pip), onPip)
    val fit = Ctl(AurelIcons.AspectRatio, stringResource(R.string.player_display), onFit)
    val next = Ctl(AurelIcons.SkipNext, stringResource(R.string.player_next), onNext)
    val tracks = Ctl(AurelIcons.Subtitles, stringResource(R.string.player_tracks), onTracks)
    val options = Ctl(AurelIcons.Tune, stringResource(R.string.player_options), onOptions)
    val top = when (mode) {
        ControlsMode.SIMPLE -> listOf(lock)
        ControlsMode.BALANCED -> listOfNotNull(pipCtl.takeIf { pip }, lock)
        ControlsMode.ADVANCED -> listOfNotNull(
            Ctl(AurelIcons.Info, stringResource(R.string.player_stats), onStats),
            Ctl(AurelIcons.Rotate, stringResource(R.string.player_rotate), onRotate),
            pipCtl.takeIf { pip },
            lock,
        )
    }
    val left = when (mode) {
        ControlsMode.SIMPLE -> emptyList()
        ControlsMode.BALANCED -> listOf(fit)
        ControlsMode.ADVANCED -> listOf(Ctl(AurelIcons.Speed, stringResource(R.string.player_speed), onOptions), fit)
    }
    val right = when (mode) {
        ControlsMode.SIMPLE -> listOf(tracks, options)
        ControlsMode.BALANCED -> listOfNotNull(next.takeIf { hasNext }, tracks, options)
        ControlsMode.ADVANCED -> listOfNotNull(
            next.takeIf { hasNext },
            Ctl(AurelIcons.Subtitles, stringResource(R.string.player_subtitles), onTracks),
            Ctl(AurelIcons.Audio, stringResource(R.string.player_audio), onTracks),
            Ctl(AurelIcons.Quality, stringResource(R.string.player_quality), onOptions),
            options,
        )
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(96.dp).align(Alignment.TopCenter).background(Brush.verticalGradient(listOf(Color(0xA8040510), Color.Transparent))))
        Box(Modifier.fillMaxWidth().height(150.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB8040510)))))

        Row(
            Modifier.fillMaxWidth().align(Alignment.TopCenter).safeDrawingPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CtlButton(Ctl(AurelIcons.Back, stringResource(R.string.player_back), onBack))
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(state.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(shadow = TextShadow))
                state.subtitle?.let { Text(it, color = Color(0xCCFFFFFF), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(shadow = TextShadow)) }
            }
            top.forEach { CtlButton(it) }
        }

        // Media controls read left to right in every language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).safeDrawingPadding().padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val shown = dragging?.let { (it * duration).toLong() } ?: position
                Row(Modifier.fillMaxWidth()) {
                    Text(PlaybackRules.formatTime(shown), color = Color.White, fontSize = 12.sp, style = TextStyle(shadow = TextShadow))
                    Spacer(Modifier.weight(1f))
                    Text("−" + PlaybackRules.formatTime(duration - shown), color = Color(0xD9FFFFFF), fontSize = 12.sp, style = TextStyle(shadow = TextShadow))
                }
                SeekBar(
                    fraction = dragging ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                    buffered = if (duration > 0) (buffered.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                    onChange = { dragging = it },
                    onDone = { dragging?.let { onSeek((it * duration).toLong()) }; dragging = null },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    left.forEach { CtlButton(it) }
                    if (left.isNotEmpty()) DockDivider()
                    SeekButton(forward = false, label = stringResource(R.string.player_seek_back), onClick = onSeekBack)
                    IconButton(
                        onClick = onPlayPause,
                        modifier = Modifier.padding(horizontal = 6.dp).size(52.dp).clip(CircleShape).background(Color.White),
                    ) {
                        Icon(
                            if (playing) AurelIcons.Pause else AurelIcons.Play,
                            stringResource(if (playing) R.string.player_pause else R.string.player_play),
                            tint = Ink,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    SeekButton(forward = true, label = stringResource(R.string.player_seek_forward), onClick = onSeekForward)
                    if (right.isNotEmpty()) DockDivider()
                    right.forEach { CtlButton(it) }
                }
            }
        }
    }
}

@Composable
private fun CtlButton(c: Ctl) {
    IconButton(onClick = c.onClick, modifier = Modifier.size(48.dp)) {
        Icon(c.icon, c.label, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

/** The replay arrow with "10" inside; mirrored for forward. */
@Composable
private fun SeekButton(forward: Boolean, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).semantics { contentDescription = label }) {
        Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Icon(AurelIcons.Replay, null, tint = Color.White, modifier = Modifier.size(30.dp).graphicsLayer { scaleX = if (forward) -1f else 1f })
            Text("10", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun DockDivider() {
    Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(24.dp).background(Color(0x2EFFFFFF)))
}

/** A thin seek bar: tap or drag anywhere on it. */
@Composable
private fun SeekBar(fraction: Float, buffered: Float, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    var width by remember { mutableIntStateOf(1) }
    val label = stringResource(R.string.player_seek_bar)
    Box(
        modifier
            .height(28.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress { v -> change(v.coerceIn(0f, 1f)); done(); true }
            }
            .pointerInput(Unit) { detectTapGestures { o -> change((o.x / width).coerceIn(0f, 1f)); done() } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { done() }, onDragCancel = { done() }) { c, _ ->
                    c.consume()
                    change((c.position.x / width).coerceIn(0f, 1f))
                }
            }
            .drawBehind {
                val h = 4.dp.toPx()
                val y = size.height / 2
                val r = CornerRadius(h / 2)
                drawRoundRect(Color(0x3DFFFFFF), Offset(0f, y - h / 2), Size(size.width, h), r)
                drawRoundRect(Color(0x66FFFFFF), Offset(0f, y - h / 2), Size(size.width * buffered, h), r)
                drawRoundRect(accent, Offset(0f, y - h / 2), Size(size.width * fraction, h), r)
                drawCircle(Color.White, 7.dp.toPx(), Offset(size.width * fraction, y))
            },
    )
}

/** Brightness or volume while dragging: a figure, a thin bar and an icon, with no box around them. */
@Composable
private fun LevelIndicator(volume: Boolean, value: Float) {
    val pct = (value * 100).roundToInt()
    Column(
        Modifier.width(48.dp).clearAndSetSemantics {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("$pct%", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(shadow = TextShadow))
        Box(Modifier.width(4.dp).height(160.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x47FFFFFF))) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(value.coerceIn(0f, 1f))
                    .background(if (volume) MaterialTheme.colorScheme.primary else Color.White),
            )
        }
        Icon(
            if (!volume) AurelIcons.Brightness else if (pct == 0) AurelIcons.VolumeOff else AurelIcons.Volume,
            stringResource(if (volume) R.string.player_volume else R.string.player_brightness),
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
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
