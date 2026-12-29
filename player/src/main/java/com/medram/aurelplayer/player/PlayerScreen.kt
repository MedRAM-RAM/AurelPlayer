package com.medram.aurelplayer.player

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.zIndex
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.SegmentType
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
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
    fun minimize() {}
    fun screenshot() {}
    /** Whether another device could go on with what plays here. */
    val canHandOver: Boolean get() = false
    fun handOver() {}
    /** Whether others can watch along, each on a device of their own. */
    val canGather: Boolean get() = false
    fun gather() {}
}

/** The two tabs under the timeline. */
internal enum class InfoTab { DETAILS, CAST }

private val SoftWhite = Color(0xCCFFFFFF)
private val SegmentColor = Color(0xFFFFC857)
private val TextShadow = Shadow(Color(0xCC000000), blurRadius = 6f)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(vm: PlayerViewModel, host: PlayerHost, inPip: Boolean, castConnected: Boolean = false) {
    val tv = television()
    val state by vm.state.collectAsStateWithLifecycle()
    val cues by vm.cues.collectAsStateWithLifecycle()
    val player = vm.player
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var info by remember { mutableStateOf<InfoTab?>(null) }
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
    var signsView by remember { mutableStateOf<SubtitleView?>(null) }
    var subtitleView by remember { mutableStateOf<SubtitleView?>(null) }
    val haptics = LocalHapticFeedback.current
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    // A buffering player still remembers whether the viewer asked it to play.
    fun toggle(p: Player) {
        if (p.playWhenReady || p.isPlaying) p.pause() else p.play()
    }
    var buffering by remember(player) { mutableStateOf(player?.playbackState == Player.STATE_BUFFERING) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    val waiting = state.error == null && (state.loading || buffering || state.company?.waiting == true)

    val direct = !playerParts().tvButtons
    var begun by remember { mutableStateOf(false) }
    var sound by remember { mutableStateOf<String?>(null) }
    var scrub by remember { mutableStateOf<Job?>(null) }
    // Where a finger that moves over the picture started from.
    var from by remember { mutableStateOf<Long?>(null) }
    // A finger only shows a place; what it shows has to be tapped to go there.
    val asks = state.settings.seekPictures && !tv
    var screen by remember { mutableStateOf(IntSize.Zero) }
    var ratio by remember { mutableFloatStateOf(0f) }
    val band = remember { FreeBand() }

    fun bump() {
        hideJob?.cancel()
        hideJob = scope.launch { delay(4000); if (playing && panel == null && info == null && seekPreview == null) controls = false }
    }

    fun openPanel(p: Panel?) {
        panel = p
        // The subtitle tools float over a clean picture; the other panels keep the controls behind them.
        if (p != null) controls = false else {
            if (tv) controls = true
            bump()
        }
    }

    fun commit() {
        scrub?.cancel()
        scrub = null
        seekPreview?.let { player?.seekTo(it); position = it }
        seekPreview = null
    }

    /** Goes to [at], or only shows it until it is tapped. */
    fun aim(at: Long) {
        if (asks) { seekPreview = at; controls = true } else { player?.seekTo(at); position = at }
        bump()
    }

    /** Stays where the title is. */
    fun letGo() {
        seekPreview = null
        bump()
    }

    /** One step of the remote. The time moves at once; the stream is asked for it only when the key rests. */
    fun step(forward: Boolean, repeats: Int = 0) {
        val p = player ?: return
        if (duration <= 0) { if (forward) p.seekForward() else p.seekBack(); return }
        val by = state.settings.seekStepSec * 1000L * seekMultiplier(repeats)
        seekPreview = ((seekPreview ?: p.currentPosition) + if (forward) by else -by).coerceIn(0, duration)
        scrub?.cancel()
        scrub = scope.launch { delay(380); commit() }
    }

    LaunchedEffect(player) {
        while (true) {
            player?.let { p ->
                position = p.currentPosition
                duration = p.duration.coerceAtLeast(0)
                playing = p.isPlaying
                buffering = p.playbackState == Player.STATE_BUFFERING
                buffered = p.bufferedPosition
                val cut = state.picture.crop ?: Crop()
                val shape = p.videoSize.let { if (it.height > 0) it.width * it.pixelWidthHeightRatio / it.height else (state.stream?.width ?: 0) / (state.stream?.height?.takeIf { h -> h > 0 } ?: 1).toFloat() }
                ratio = shape * (1 - cut.left - cut.right) / (1 - cut.top - cut.bottom)
                if (vm.running && p.playbackState == Player.STATE_READY) begun = true
            }
            delay(250)
        }
    }
    val form = playerParts().form
    val coming = remember(form, state.stream?.item?.id, state.episodes, state.nextEpisode) { state.upcoming() }
    if (form == PlayerParts.Form.POSTERS && !tv) LaunchedEffect(state.stream?.item?.id) { vm.loadEpisodes() }
    LaunchedEffect(controls, panel, playing, state.stream) { sound = player?.currentSound() }
    // The app draws text subtitles itself, at the playback position moved by the chosen offset.
    val styling = panel == Panel.SUB_STYLE && !state.mpv
    val sample = stringResource(R.string.sub_sample)
    // With the controls up, subtitles keep to what those leave free.
    var speechCues by remember { mutableStateOf(emptyList<Cue>()) }
    var standing by remember { mutableStateOf(true) }
    val place = SubtitlePlace.of(
        screen.width, screen.height, ratio, resize != AspectRatioFrameLayout.RESIZE_MODE_FIT, subtitleLine(ctx, state.settings), state.settings.subtitleBottomPercent,
        band.range.takeIf { controls && !inPip && standing }, with(LocalDensity.current) { 8.dp.toPx() },
    )
    val middle = place.middle?.takeIf { !inPip }?.div(screen.height)
    val logoEdge = if (controls && !inPip && band.logoBottom > 0f) (band.logoBottom + with(LocalDensity.current) { 8.dp.toPx() }) / screen.height.coerceAtLeast(1) else 0f
    val lineFraction = subtitleLine(ctx, state.settings) / screen.height.coerceAtLeast(1)
    LaunchedEffect(signsView, logoEdge, lineFraction, player, cues, state.subtitleOffsetMs, state.subtitleStretch, subtitleView, styling, middle) {
        val view = subtitleView ?: return@LaunchedEffect
        // While nobody speaks there is nothing to judge a style by.
        val silence = if (styling) listOf(listOf(sampleCue(sample))) else emptyList()
        var last: List<List<Cue>>? = null
        var lastNative: String? = null
        while (true) {
            val p = player
            val now = (if (p == null || cues.isEmpty()) emptyList() else SubtitleTiming.activeAt(cues, SubtitleTiming.within(p.currentPosition, state.subtitleOffsetMs, state.subtitleStretch))).ifEmpty { silence }
            val nativeLine = vm.mpv?.dialogue
            if (now != last || lastNative != nativeLine) {
                val all = now.flatten()
                val (signs, speech) = all.partition(Standing::atTop)
                signsView?.setCues(signs.map { Standing.clearLogo(it, logoEdge, lineFraction) })
                val placed = Standing.place(speech, middle)
                view.setCues(placed)
                speechCues = when {
                    !nativeLine.isNullOrBlank() -> listOf(Cue.Builder().setText(nativeLine).build())
                    speech.any(Standing::stands) -> placed.takeLast(1)
                    else -> emptyList()
                }
                lastNative = nativeLine
                if (all.isNotEmpty()) standing = all.any(Standing::stands)
                last = now
            }
            delay(40)
        }
    }
    LaunchedEffect(hint) { if (hint != null) { delay(900); hint = null } }
    LaunchedEffect(controls, playing, info) { if (controls) bump() }
    // What waits for a tap goes with the controls it is shown in, and with the title it belongs to.
    LaunchedEffect(controls) { if (!tv && !controls) seekPreview = null }
    LaunchedEffect(state.stream?.item?.id) { seekPreview = null }
    LaunchedEffect(state.over) { if (state.over) host.close() }
    BackHandler(enabled = tv && controls && !state.stillWatching && state.error == null) { controls = false }
    BackHandler(enabled = tv && !controls && state.countdown != null && panel == null) { vm.cancelNext() }
    BackHandler(enabled = panel != null || info != null) {
        when {
            panel != null -> openPanel(panel?.parent)
            else -> info = null
        }
    }
    BackHandler(enabled = asks && seekPreview != null) { letGo() }

    val modal = state.stillWatching || state.error != null
    val remote = if (!tv || inPip) Modifier else Modifier.onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (modal || panel != null || key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
        if (controls) bump()
        val p = player ?: return@onPreviewKeyEvent false
        when (key.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> p.play()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> p.pause()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE ->
                if (key.repeatCount == 0) { toggle(p) }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_Y -> { openPanel(Panel.TOOLS); return@onPreviewKeyEvent true }
            KeyEvent.KEYCODE_CAPTIONS -> { openPanel(Panel.SUBTITLES); return@onPreviewKeyEvent true }
            KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> { openPanel(Panel.AUDIO); return@onPreviewKeyEvent true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> vm.previousChapter()
            KeyEvent.KEYCODE_CHANNEL_UP -> vm.nextChapter()
            KeyEvent.KEYCODE_MEDIA_STOP -> host.close()
            KeyEvent.KEYCODE_MEDIA_REWIND -> step(false, key.repeatCount)
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> step(true, key.repeatCount)
            KeyEvent.KEYCODE_MEDIA_NEXT -> if (state.nextEpisode != null && key.repeatCount == 0) vm.playNext()
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (controls) return@onPreviewKeyEvent false
                step(key.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT, key.repeatCount)
                if (!direct) return@onPreviewKeyEvent true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (controls) return@onPreviewKeyEvent false
                if (key.repeatCount > 0) return@onPreviewKeyEvent true
                // With a clean picture OK does what is offered on it.
                if (state.before) { vm.skipIntros(); return@onPreviewKeyEvent true }
                if (state.countdown != null) { vm.playNext(); return@onPreviewKeyEvent true }
                if (state.activeSegment != null && (!state.settings.autoSkipSegments || state.company != null)) { vm.skipSegment(); return@onPreviewKeyEvent true }
                toggle(p)
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (controls) return@onPreviewKeyEvent false
            else -> return@onPreviewKeyEvent false
        }
        controls = true
        bump()
        true
    }
    val transportVisible = controls && !locked && !inPip
    val (width, height) = with(LocalDensity.current) { screen.width.toDp() to screen.height.toDp() }
    val lift = buttonLift(tv, width, height, state)
    val besides = panel.besides(width, height, playerParts().menu == PlayerParts.Menu.REELS)
    Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { screen = it }.then(remote)) {
        val native = vm.mpv
        if (native != null) androidx.compose.runtime.key(native) {
            native.Surface(Modifier.fillMaxSize(), when (resize) {
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> ResizeMode.FILL
                AspectRatioFrameLayout.RESIZE_MODE_FILL -> ResizeMode.STRETCH
                else -> ResizeMode.FIT
            }, state.settings)
        } else AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    useController = false
                    if (tv) {
                        isFocusable = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    }
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setKeepContentOnPlayerReset(true)
                }
            },
            update = { view ->
                view.player = vm.screen
                view.resizeMode = resize
                // Only picture subtitles come through ExoPlayer's own view.
                view.subtitleView?.let { applySubtitleStyle(it, state.settings) }
            },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val crop = state.picture.crop
                if (crop != null && resize == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                    val video = player?.videoSize
                    val layout = crop.layout(video?.width ?: 0, video?.height ?: 0, size.width, size.height)
                    scaleX = layout[0]; scaleY = layout[0]
                    translationX = layout[1]; translationY = layout[2]
                }
            },
        )
        AnimatedVisibility(!begun && state.error == null && !inPip, enter = fadeIn(tween(0)), exit = fadeOut(tween(420))) {
            // The title's own picture stands in until the first frame, so opening a film never shows an empty screen.
            AsyncImage(state.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(0f, -0.4f))
        }

        // The shade of the controls lies under the subtitles, the controls themselves over them.
        AnimatedVisibility(transportVisible && !(tv && modal), enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) { ControlsShade(info != null) }
        SubtitleLayer(state.settings, SubtitlePlace(null, 0f, 1f), if (inPip) 0.dp else besides) { signsView = it }
        SubtitleLayer(state.settings, if (native != null) SubtitlePlace(null, 0f, 1f) else place,
            if (inPip || native != null) 0.dp else besides, band, speechCues) { subtitleView = it }

        if (tv && !inPip && !controls && panel == null && !modal) {
            // Keep a receiver for the D-pad after AnimatedVisibility removes the transport.
            Box(Modifier.fillMaxSize().tvFocus(initial = true, ring = false).focusable())
        }
        if (!inPip && !tv) {
            GestureLayer(
                enabled = state.settings.gestures,
                locked = locked,
                onTap = {
                    when {
                        panel != null -> openPanel(null)
                        info != null -> { info = null; controls = true }
                        asks && seekPreview != null -> letGo()
                        else -> controls = !controls
                    }
                },
                onDoubleTap = { zone ->
                    val p = player ?: return@GestureLayer
                    seekPreview = null
                    when (zone) {
                        -1 -> { p.seekBack(); hint = "−${state.settings.seekStepSec}s" }
                        1 -> { p.seekForward(); hint = "+${state.settings.seekStepSec}s" }
                        else -> toggle(p)
                    }
                },
                onHorizontal = { fraction, done ->
                    val p = player ?: return@GestureLayer
                    val start = from ?: (seekPreview.takeIf { asks } ?: p.currentPosition).also { from = it }
                    val target = PlaybackRules.dragSeek(start, duration, fraction)
                    if (done) from = null
                    if (asks) aim(target) else if (done) { p.seekTo(target); seekPreview = null } else seekPreview = target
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
                    if (state.company != null) return@GestureLayer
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

        if (waiting) CircularProgressIndicator(
            Modifier.zIndex(2f).align(Alignment.Center).offset(y = if (transportVisible) -lift else 0.dp).size(if (tv) 48.dp else 40.dp),
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 3.dp,
        )

        (hint ?: seekPreview?.takeIf { !transportVisible }?.let { PlaybackRules.formatTime(it) } ?: if (speedBoost) "${state.settings.longPressSpeed}×" else null)?.let {
            Text(
                it,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(shadow = TextShadow),
                modifier = Modifier.align(Alignment.Center).offset(y = if (transportVisible) (-72).dp - lift else 0.dp),
            )
        }

        WaitingNote(state.company?.waiting == true && !state.loading && !modal, Modifier.align(Alignment.Center).offset(y = if (transportVisible) 84.dp else 0.dp))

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

        if (showStats && !inPip) StatsPanel(state, Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(top = 72.dp, start = 16.dp))

        CompositionLocalProvider(LocalFreeBand provides band) {
        if (!inPip && !locked && !(tv && modal)) {
            AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Controls(
                    shade = false,
                    state = if (waiting) state.copy(loading = true) else state,
                    playing = playing,
                    position = seekPreview ?: position,
                    buffered = buffered,
                    duration = duration,
                    pip = host.pipSupported,
                    info = info,
                    onInfo = { tab -> info = if (info == tab) null else tab; bump() },
                    onBack = host::close,
                    castConnected = castConnected,
                    onCast = if (host.canHandOver && state.company == null && !state.before) host::handOver else null,
                    onPlayPause = {
                        if (tv && seekPreview != null) commit() else player?.let(::toggle)
                        bump()
                    },
                    onSeekBack = { if (tv) step(false) else { seekPreview = null; player?.seekBack() }; bump() },
                    onSeekForward = { if (tv) step(true) else { seekPreview = null; player?.seekForward() }; bump() },
                    preview = vm::preview, previewAt = seekPreview, audio = sound,
                    onAction = { action ->
                        when (action) {
                            Shortcut.CHAPTERS -> openPanel(Panel.CHAPTERS)
                            Shortcut.EPISODES -> openPanel(Panel.EPISODES)
                            Shortcut.SLEEP -> openPanel(Panel.SLEEP)
                            Shortcut.ROTATE -> host.rotate()
                            Shortcut.MINI -> host.minimize()
                            else -> Unit
                        }
                    },
                    speed = player?.playbackParameters?.speed ?: 1f,
                    onSeek = ::aim, onJump = if (asks) ({ commit(); bump() }) else null,
                    onAudio = { openPanel(Panel.AUDIO) },
                    onSubtitles = { openPanel(Panel.SUBTITLES) },
                    onOptions = { openPanel(Panel.OPTIONS) },
                    onLock = { locked = true; controls = false; info = null },
                    onPip = host::enterPip,
                    onNext = { vm.playNext() },
                    next = coming, onTitle = { vm.playNext(item = it) }, onSpeed = { openPanel(Panel.SPEED) }, onQuality = { openPanel(Panel.QUALITY) },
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
                )
            }
        }
        if (locked && !inPip) {
            AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                LockPlace { UnlockButton(onHold = ::bump) { locked = false; controls = true; bump() } }
            }
        }
        }

        if (!inPip && !(tv && modal)) {
            val raised = when {
                !transportVisible -> 96.dp
                tv -> if (form == PlayerParts.Form.FILM) 220.dp else 190.dp
                screen.height > screen.width -> 150.dp
                form == PlayerParts.Form.FILM -> 190.dp
                // The buttons stand on this side then, and the timeline has the time beside its tools.
                form == PlayerParts.Form.CHAPTERS -> 100.dp
                else -> 150.dp
            }
            val aside = if (transportVisible && !tv && form == PlayerParts.Form.POSTERS && coming.isNotEmpty() && screen.width > screen.height) SHELF + 24.dp else 24.dp
            state.activeSegment?.takeIf { (!state.settings.autoSkipSegments || state.company != null) && panel == null }?.let { seg ->
                SkipButton(
                    stringResource(
                        when (seg.type) {
                            SegmentType.INTRO -> R.string.player_skip_intro
                            SegmentType.OUTRO -> R.string.player_skip_credits
                            SegmentType.RECAP -> R.string.player_skip_recap
                            else -> R.string.player_skip
                        },
                    ),
                    onClick = vm::skipSegment, armed = tv && !controls,
                    modifier = Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(end = aside, bottom = raised),
                )
            }
            if (state.before && !state.loading && panel == null) SkipButton(
                stringResource(R.string.player_skip_intro), onClick = vm::skipIntros, armed = tv && !controls,
                modifier = Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(end = aside, bottom = raised),
            )
            state.countdown?.takeIf { panel == null }?.let { sec ->
                NextCard(
                    item = state.nextEpisode,
                    seconds = sec,
                    onPlay = { vm.playNext() },
                    onCancel = vm::cancelNext, armed = tv && !controls,
                    modifier = Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(end = aside, bottom = raised),
                )
            }
        }

        // Said once, for a moment: the film goes on below it.
        AnimatedVisibility(
            state.syncNotice && panel == null && !inPip, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = if (transportVisible) 76.dp else 20.dp),
        ) { SyncNotice() }

        if (!inPip && !(tv && modal)) PanelHost(
            panel = panel,
            host = host,
            vm = vm,
            state = state,
            resize = resize,
            showStats = showStats,
            externalUrl = host.externalPlayerUrl,
            onPanel = ::openPanel,
            onResize = { resize = it },
            onStats = { showStats = it },
            onAddFile = { openPanel(null); host.pickSubtitleFile() },
            onExternal = { url -> openPanel(null); host.openExternal(url) },
            onHandOver = if (host.canHandOver && state.company == null && !state.before) ({ openPanel(null); host.handOver() }) else null,
            onGather = if (host.canGather && !state.before) ({ openPanel(null); host.gather() }) else null,
        )

        if (state.stillWatching) {
            Scrim {
                PlayerDialog(
                    title = stringResource(R.string.player_still_watching),
                    text = stringResource(R.string.player_still_watching_text),
                    confirm = stringResource(R.string.player_continue),
                    onConfirm = { vm.stillWatchingAnswer(true) },
                    dismiss = stringResource(R.string.player_stop),
                    onDismiss = { vm.stillWatchingAnswer(false); host.close() },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        state.error?.let { err ->
            Scrim {
                PlayerDialog(
                    title = stringResource(R.string.player_error),
                    text = err,
                    confirm = stringResource(if (state.canRetryTranscode) R.string.player_retry_transcode else R.string.player_close),
                    onConfirm = { if (state.canRetryTranscode) { vm.dismissError(); vm.retryWithTranscode() } else host.close() },
                    dismiss = if (state.canRetryTranscode) stringResource(R.string.player_close) else null,
                    onDismiss = host::close,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

@Composable
private fun Scrim(content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).then(if (television()) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {}),
        content = content,
    )
}

private fun sideWidth(screen: Dp): Dp = (screen * 0.44f).coerceIn(320.dp, 420.dp)

/** How large a panel is at each edge of the screen. */
internal fun BoxWithConstraintsScope.panelPlace(edge: PanelEdge): Modifier = when (edge) {
    PanelEdge.END -> Modifier.align(Alignment.CenterEnd).width(sideWidth(maxWidth)).fillMaxHeight()
    PanelEdge.BOTTOM -> Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).fillMaxWidth().heightIn(max = maxHeight * 0.66f)
    PanelEdge.TOP -> Modifier.align(Alignment.TopCenter).widthIn(max = 780.dp).fillMaxWidth()
}

private fun besidesStyle(width: Dp, height: Dp): Boolean = width > height && height < 480.dp

/** How much of the width the open panel takes, so that the subtitles go on beside it. */
private fun Panel?.besides(width: Dp, height: Dp, reels: Boolean): Dp = when {
    this == null || reels && MENU.any { it.first == this } || width <= height || this == Panel.SUB_SYNC || this == Panel.SUB_STYLE && !besidesStyle(width, height) -> 0.dp
    else -> sideWidth(width)
}

/** How far the button in the middle goes up, so that two lines of a subtitle have room below it on a screen held sideways. */
internal fun buttonLift(tv: Boolean, width: Dp, height: Dp, state: PlayerUiState): Dp =
    if (tv || width <= height || state.subtitles.none { it.key == state.subtitleKey && it.imageOrdinal == null }) 0.dp else height * SubtitlePlace.WAY

/** Places the open panel: side panels at the end edge (bottom on a tall screen), subtitle tools at the top. */
@OptIn(UnstableApi::class)
@Composable
private fun PanelHost(
    host: PlayerHost,
    panel: Panel?,
    vm: PlayerViewModel,
    state: PlayerUiState,
    resize: Int,
    showStats: Boolean,
    externalUrl: String?,
    onPanel: (Panel?) -> Unit,
    onResize: (Int) -> Unit,
    onStats: (Boolean) -> Unit,
    onAddFile: () -> Unit,
    onExternal: (String) -> Unit,
    onHandOver: (() -> Unit)?,
    onGather: (() -> Unit)?,
) {
    val player = vm.player ?: return
    // Panels are sheets attached to a screen edge; each one keeps its own content clear of the system bars.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val side = panelPlace(if (wide) PanelEdge.END else PanelEdge.BOTTOM)
        val top = panelPlace(PanelEdge.TOP)
        // A phone held sideways has no room for the style above the subtitles, so it goes beside them.
        val beside = besidesStyle(maxWidth, maxHeight)
        val sideEdge = if (wide) PanelEdge.END else PanelEdge.BOTTOM
        val sideIn = if (wide) slideInHorizontally { it / 3 } + fadeIn() else slideInVertically { it / 3 } + fadeIn()
        val sideOut = if (wide) slideOutHorizontally { it / 3 } + fadeOut() else slideOutVertically { it / 3 } + fadeOut()
        val back = { onPanel(Panel.SUBTITLES) }

        CompositionLocalProvider(LocalPanelEdge provides sideEdge) {
        if (panel != null && (panel == Panel.TOOLS || panel.parent == Panel.TOOLS)) {
            Box(side, propagateMinConstraints = true) {
                androidx.compose.runtime.key(panel) {
                    ToolPanel(panel, vm, state, host, onPanel) { onResize(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
                }
            }
        }
        val menu = MENU.any { it.first == panel }
        val reels = playerParts().menu == PlayerParts.Menu.REELS
        // The page that was open last stays while the panel leaves.
        var page by remember { mutableStateOf(Panel.SUBTITLES) }
        if (menu || panel == Panel.OPTIONS) page = panel!!
        var picked by remember { mutableIntStateOf(0) }
        var speed by remember(panel) { mutableFloatStateOf(player.playbackParameters.speed) }
        val engine = vm.mpv
        val close = { onPanel(null) }
        fun pace(v: Float) { player.setPlaybackSpeed(v); speed = v }
        AnimatedVisibility(if (reels) panel == Panel.OPTIONS else menu || panel == Panel.OPTIONS, modifier = side, enter = sideIn, exit = sideOut) {
            // A group watches at one speed.
            val shown = MENU.map { it.first }.filter { it != Panel.SPEED || state.company == null }
            CompositionLocalProvider(LocalTabs provides if (reels) null else Tabs(page, shown, onPanel)) {
                androidx.compose.runtime.key(page) {
                    when (page) {
                        Panel.AUDIO -> AudioPanel(
                            remember(engine, picked) { engine?.sounds() ?: player.sounds() }, state.settings.audioLanguage, state.boost, onPick = { it.pick(); picked++ },
                            onPrefer = { v -> vm.savePlayer { it.copy(audioLanguage = v) } }, onBoost = vm::boost, onSound = { onPanel(Panel.SOUND) }, onClose = close, modifier = Modifier,
                        )
                        Panel.QUALITY -> QualityPanel(state.settings.maxBitrateMbps, vm::setQuality, close, Modifier)
                        Panel.SPEED -> SpeedPanel(speed, ::pace, close, Modifier)
                        Panel.OPTIONS -> OptionsPanel(
                            player, vm, state.settings, resize, showStats, externalUrl.takeIf { state.company == null }, onResize, onStats, onExternal, onHandOver, onGather, state.company, { onPanel(Panel.TOOLS) }, onClose = close, modifier = Modifier,
                        )
                        else -> SubtitlesPanel(state, onSelect = vm::selectSubtitle, onTool = onPanel, onAddFile = onAddFile, onClose = close, modifier = Modifier, onStyle = vm::savePlayer)
                    }
                }
            }
        }
        if (reels) AnimatedVisibility(menu, enter = fadeIn(), exit = fadeOut()) {
            val sounds = remember(engine, picked) { engine?.sounds() ?: player.sounds() }
            val original = stringResource(R.string.player_quality_original)
            val wheels = listOfNotNull(
                Panel.SUBTITLES to subtitleWheel(state, vm::selectSubtitle),
                (Panel.AUDIO to Wheel(stringResource(R.string.player_audio), sounds.map { s -> Choice(listOfNotNull(s.name, s.channels).joinToString(" ")) { s.pick(); picked++ } }, sounds.indexOfFirst { it.selected }.coerceAtLeast(0))).takeIf { sounds.isNotEmpty() },
                (Panel.SPEED to Wheel(stringResource(R.string.player_speed), speeds.map { v -> Choice(speedName(v)) { pace(v) } }, speeds.indexOf(speed).takeIf { it >= 0 } ?: speeds.indexOf(1f))).takeIf { state.company == null },
                Panel.QUALITY to Wheel(stringResource(R.string.player_quality), qualities.map { (mbps, name) -> Choice(name ?: original) { vm.setQuality(mbps) } }, qualities.indexOfFirst { it.first == state.settings.maxBitrateMbps }.coerceAtLeast(0)),
            )
            Wheels(
                wheels.map { it.second }, wheels.indexOfFirst { it.first == page }.coerceAtLeast(0),
                listOf(
                    Triple(PlayerIcons.Style, stringResource(R.string.sub_tool_style)) { onPanel(Panel.SUB_STYLE) }, Triple(PlayerIcons.Timing, stringResource(R.string.sub_tool_sync)) { onPanel(Panel.SUB_SYNC) },
                    Triple(PlayerIcons.Search, stringResource(R.string.sub_tool_search)) { onPanel(Panel.SUB_SEARCH) }, Triple(PlayerIcons.AddFile, stringResource(R.string.sub_tool_file), onAddFile),
                    Triple(PlayerIcons.Options, stringResource(R.string.player_options)) { onPanel(Panel.OPTIONS) },
                ),
                close,
            )
        }
        AnimatedVisibility(panel == Panel.SUB_SEARCH, modifier = side, enter = sideIn, exit = sideOut) {
            SubtitleSearchPanel(state, onSearch = vm::searchSubtitles, onAdd = vm::addRemoteSubtitle, onBack = back, modifier = Modifier)
        }
        if (beside) AnimatedVisibility(panel == Panel.SUB_STYLE, modifier = side, enter = sideIn, exit = sideOut) {
            SubtitleStylePanel(state.settings, onChange = vm::savePlayer, onBack = back, modifier = Modifier)
        }
        }
        val topIn = slideInVertically { -it / 2 } + fadeIn()
        val topOut = slideOutVertically { -it / 2 } + fadeOut()
        CompositionLocalProvider(LocalPanelEdge provides PanelEdge.TOP) {
        AnimatedVisibility(panel == Panel.SUB_SYNC, modifier = top, enter = topIn, exit = topOut) {
            SubtitleSyncPanel(state, { player.currentPosition }, onAuto = vm::syncSubtitles, onShift = vm::shiftSubtitles, onReset = vm::resetSubtitleOffset, onBack = back, modifier = Modifier)
        }
        if (!beside) AnimatedVisibility(panel == Panel.SUB_STYLE, modifier = top, enter = topIn, exit = topOut) {
            SubtitleStylePanel(state.settings, onChange = vm::savePlayer, onBack = back, modifier = Modifier)
        }
        }
    }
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

/** One tool of the player. [value] is what it is set to now ("English 5.1"), [open] whether its pane is showing. */
internal class Ctl(val icon: ImageVector, val label: String, val value: String? = null, val open: Boolean = false, val onClick: () -> Unit)

private data class LevelHud(val volume: Boolean, val value: Float)

@Composable
internal fun Controls(
    state: PlayerUiState,
    playing: Boolean,
    position: Long,
    buffered: Long,
    duration: Long,
    pip: Boolean,
    info: InfoTab?,
    onInfo: (InfoTab) -> Unit,
    onBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onSeek: (Long) -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onOptions: () -> Unit,
    onLock: () -> Unit,
    onPip: () -> Unit,
    onNext: () -> Unit,
    onFit: () -> Unit,
    drawingInsets: WindowInsets = WindowInsets.safeDrawing,
    onAction: (Shortcut) -> Unit = {},
    preview: suspend (Long) -> android.graphics.Bitmap? = { null },
    previewAt: Long? = null,
    /** Goes to [previewAt] when what is shown of it is tapped; null where nothing waits for that. */
    onJump: (() -> Unit)? = null,
    speed: Float = 1f,
    audio: String? = null,
    /** False where [ControlsShade] is drawn apart, below the subtitles. */
    shade: Boolean = true,
    onCast: (() -> Unit)? = null,
    castConnected: Boolean = false,
    next: List<Item> = emptyList(),
    onTitle: (Item) -> Unit = {},
    onSpeed: () -> Unit = {},
    onQuality: () -> Unit = {},
) {
    if (shade) ControlsShade(info != null)
    var dragging by remember { mutableStateOf<Float?>(null) }
    val item = state.stream?.item
    val chapters = remember(item, duration) { item?.let { SeekMarks.chapters(it.chapters, duration) }.orEmpty() }
    val segments = remember(state.stream, duration) { state.stream?.let { SeekMarks.segments(it.segments, duration) }.orEmpty() }
    val shown = dragging?.let { (it * duration).toLong() } ?: position
    val chapter = item?.let { SeekMarks.chapterAt(it.chapters, duration, shown) }
    val tv = television()
    val top = buildList {
        if (onCast != null) add(Ctl(if (castConnected) PlayerIcons.CastConnected else PlayerIcons.Cast, stringResource(R.string.player_elsewhere), onClick = onCast))
        add(Ctl(PlayerIcons.Aspect, stringResource(R.string.player_display), onClick = onFit))
        if (pip && !tv) add(Ctl(PlayerIcons.Pip, stringResource(R.string.player_pip), onClick = onPip))
    }
    val chosen = if (state.subtitles.isEmpty()) null else state.subtitles.find { it.key == state.subtitleKey }?.let { Languages.displayName(it.language) ?: it.label } ?: stringResource(R.string.player_off)
    val parts = playerParts()
    val actions = Shortcut.resolve(state.settings.buttons).mapNotNull { action ->
        val label = stringResource(if (action == Shortcut.NEXT && state.nextEpisode?.kind != ItemKind.EPISODE) R.string.player_next_title else action.label)
        when (action) {
            Shortcut.AUDIO -> Ctl(PlayerIcons.Audio, label, audio, onClick = onAudio)
            Shortcut.SUBS -> Ctl(PlayerIcons.Captions, label, chosen, onClick = onSubtitles)
            Shortcut.OPTIONS -> Ctl(PlayerIcons.Options, label, onClick = onOptions)
            // It has a place of its own, where the finger finds it again to unlock.
            Shortcut.LOCK -> null
            Shortcut.NEXT -> if (state.nextEpisode != null) Ctl(PlayerIcons.Next, label, onClick = onNext) else null
            Shortcut.CHAPTERS -> if (item?.chapters.isNullOrEmpty()) null else Ctl(AurelIcons.Library, label) { onAction(action) }
            Shortcut.EPISODES -> if (item?.seriesId == null && state.queue.ids.isEmpty()) null else Ctl(PlayerIcons.Details, label) { onAction(action) }
            Shortcut.SLEEP -> Ctl(PlayerIcons.Timing, label) { onAction(action) }
            Shortcut.ROTATE -> if (tv) null else Ctl(AurelIcons.Rotate, label) { onAction(action) }
            Shortcut.MINI -> Ctl(PlayerIcons.Chevron, label) { onAction(action) }
        }
    }
    // Written out beside the languages; where the tools are icons they are in the panel only.
    val written = if (parts.form != PlayerParts.Form.LOGOS || !parts.words || upright()) emptyList() else listOfNotNull(
        Ctl(PlayerIcons.Options, stringResource(R.string.player_speed), speedName(speed), onClick = onSpeed).takeIf { state.company == null },
        Ctl(PlayerIcons.Options, stringResource(R.string.player_quality), qualities.firstOrNull { it.first == state.settings.maxBitrateMbps }?.second ?: stringResource(R.string.player_quality_original), onClick = onQuality),
    )
    val (said, drawn) = actions.partition { it.value != null }
    val marks = item?.chapters.orEmpty().filter { it.startMs < duration }.mapIndexed { n, c -> Mark(c.name.ifBlank { stringResource(R.string.player_chapter_n, n + 1) }, c.startMs) }
    val target = dragging?.let { shown } ?: previewAt
    val film = state.stream?.trickplay
    val sight = target?.takeIf { film != null || onJump != null }?.let { Aim(it, film, preview, onJump.takeIf { dragging == null }, onSeek) }
    val fraction = dragging ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val line = rememberFilmLine(film.takeIf { parts.form == PlayerParts.Form.FILM }, duration, shown, preview)
    val bar = @Composable { style: BarStyle, lit: Boolean, modifier: Modifier ->
        SeekBar(
            fraction = fraction,
            buffered = if (duration > 0) (buffered.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            chapters = chapters,
            segments = segments,
            dragging = dragging != null,
            onChange = { dragging = it },
            onDone = { dragging?.let { onSeek((it * duration).toLong()) }; dragging = null },
            modifier = modifier,
            style = style,
            lit = lit,
            film = line,
        )
    }
    val details = if (item == null) emptyList() else listOfNotNull(
        Ctl(PlayerIcons.Details, stringResource(R.string.player_details), open = info == InfoTab.DETAILS) { onInfo(InfoTab.DETAILS) },
        if (item.people.isEmpty()) null else Ctl(PlayerIcons.People, stringResource(R.string.player_cast), open = info == InfoTab.CAST) { onInfo(InfoTab.CAST) },
    )
    LookControls(
        Transport(
            state, playing, shown, duration, fraction, speed, chapter, top, (if (written.isEmpty()) actions else said + written + drawn) + details, info, sight,
            onBack, onPlayPause, onSeekBack, onSeekForward, { style, lit, modifier -> bar(style, lit, modifier) }, line, marks, next, onTitle, onSeek,
        ),
        drawingInsets,
    )
    if (!tv && info == null && sight == null && Shortcut.LOCK in Shortcut.resolve(state.settings.buttons)) LockPlace {
        IconButton(onClick = onLock, modifier = Modifier.size(UNLOCK)) { Icon(PlayerIcons.Lock, stringResource(R.string.player_lock), tint = Color.White, modifier = Modifier.size(26.dp)) }
    }
}

private val UNLOCK = 60.dp

/** Where the lock is: at the edge, away from the timeline and the tools, and in the same place whether it is open or shut. */
@Composable
internal fun LockPlace(content: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
    // Upright there is no room beside the buttons in the middle, so it goes below them.
    val tall = maxHeight > maxWidth
    Box(Modifier.align(BiasAlignment(-1f, if (tall) 0.4f else 0f)).padding(horizontal = 14.dp)) { content() }
}

/** Unlocks after the finger has rested on it for as long as the ring takes to close. Letting go before leaves the screen locked. */
@Composable
internal fun UnlockButton(onHold: () -> Unit, onUnlock: () -> Unit) {
    val ring = remember { Animatable(0f) }
    val hold by rememberUpdatedState(onHold)
    val unlock by rememberUpdatedState(onUnlock)
    val haptics = LocalHapticFeedback.current
    var told by remember { mutableStateOf(false) }
    val label = stringResource(R.string.player_unlock)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(UNLOCK).semantics {
                contentDescription = label
                role = Role.Button
                // A screen reader asks for a double tap already.
                onClick { unlock(); true }
            }.pointerInput(Unit) {
                coroutineScope {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        hold()
                        val closing = launch {
                            ring.animateTo(1f, tween(((1f - ring.value) * 1_100).toInt(), easing = LinearEasing))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            unlock()
                        }
                        waitForUpOrCancellation()?.consume()
                        if (closing.isActive) {
                            closing.cancel()
                            told = true
                            launch { ring.animateTo(0f, tween(250)) }
                        }
                    }
                }
            }.drawBehind {
                val line = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                val inset = 4.dp.toPx()
                val round = Size(size.width - 2 * inset, size.height - 2 * inset)
                drawCircle(Color(0x73000000), size.minDimension / 2)
                drawArc(Color(0x52FFFFFF), 0f, 360f, false, Offset(inset, inset), round, style = line)
                if (ring.value > 0f) drawArc(Color.White, -90f, 360f * ring.value, false, Offset(inset, inset), round, style = line)
            },
            contentAlignment = Alignment.Center,
        ) { Icon(PlayerIcons.Unlock, null, tint = Color.White, modifier = Modifier.size(26.dp)) }
        if (told) Text(stringResource(R.string.player_unlock_hold), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, style = TextStyle(shadow = TextShadow))
    }
}

@Composable
internal fun DetailsPane(item: Item) {
    Row(Modifier.fillMaxSize().padding(vertical = 8.dp)) {
        AsyncImage(
            item.posterUrl, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxHeight().aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp)).background(Color(0x1FFFFFFF)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                if (item.kind == ItemKind.EPISODE) listOfNotNull(item.episodeLabel, item.name).joinToString(" · ") else item.name,
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                item.year?.let { Meta(it.toString()) }
                item.rating?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(PlayerIcons.Star, null, tint = SegmentColor, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(3.dp))
                        Meta(String.format(java.util.Locale.ROOT, "%.1f", it))
                    }
                }
                item.runtimeMs?.takeIf { it > 0 }?.let { Meta(runtime(it)) }
                item.officialRating?.let {
                    Meta(it)
                }
            }
            if (item.genres.isNotEmpty()) {
                Text(item.genres.take(4).joinToString(" · "), color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(item.overview?.takeIf { it.isNotBlank() } ?: stringResource(R.string.player_no_overview), color = SoftWhite, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun Meta(text: String) = Text(text, color = SoftWhite, fontSize = 12.sp)

/** A sentence with numbers in Western digits, as everywhere in the app; Android would write them in the locale's own. */
@Composable
private fun digits(id: Int, vararg values: Int): String = stringResource(id).format(java.util.Locale.ROOT, *values.toTypedArray())

@Composable
private fun runtime(ms: Long): String {
    val min = (ms / 60_000).toInt()
    return if (min >= 60) digits(R.string.player_hours_minutes, min / 60, min % 60) else digits(R.string.player_minutes, min)
}

@Composable
internal fun CastPane(item: Item) {
    LazyRow(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(item.people) { p ->
            Column(Modifier.width(84.dp).then(if (television()) Modifier.tvFocus().focusable() else Modifier), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0x26FFFFFF)), contentAlignment = Alignment.Center) {
                    Text(p.name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""), color = SoftWhite, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    AsyncImage(p.imageUrl, p.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(6.dp))
                Text(p.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                p.role?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = Color(0x99FFFFFF), fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun SeekButton(forward: Boolean, seconds: Int, onClick: () -> Unit) {
    val label = stringResource(if (forward) R.string.player_seek_forward else R.string.player_seek_back, seconds)
    IconButton(onClick = onClick, modifier = Modifier.size(60.dp).controlEmphasis().tvFocus(ring = false).semantics { contentDescription = label }) {
        Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Icon(PlayerIcons.SeekBack, null, tint = Color.White, modifier = Modifier.size(42.dp).graphicsLayer { scaleX = if (forward) -1f else 1f })
            Text(seconds.toString(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/**
 * The timeline. Gaps split it at named chapters, intro / recap / credits show as lighter stretches, and the bar and its
 * knob grow while they are dragged or the remote is on them. The time counts beside it meanwhile.
 */
@Composable
private fun SeekBar(
    fraction: Float,
    buffered: Float,
    chapters: List<Float>,
    segments: List<Pair<ClosedFloatingPointRange<Float>, SegmentType>>,
    dragging: Boolean,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier,
    style: BarStyle,
    lit: Boolean = false,
    film: FilmLine? = null,
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    var width by remember { mutableIntStateOf(1) }
    val label = stringResource(R.string.player_seek_bar)
    val tv = television()
    val active = dragging || lit
    val barHeight by animateDpAsState(style.height + if (active) 2.dp else 0.dp, label = "bar")
    // However small, it stands out from the bar.
    val rest = maxOf(maxOf(12.dp, style.height + 6.dp) * listOf(0.75f, 1f, 1.45f)[style.knobSize.ordinal], style.height + 3.dp)
    val knob by animateDpAsState(
        when {
            // Without a knob there is one under the finger only: it says that the bar was taken hold of.
            style.knob == PlayerParts.Knob.NONE -> if (dragging) rest else 0.dp
            active -> rest + 6.dp
            tv -> 0.dp
            else -> rest
        },
        label = "knob",
    )
    val tall = upright()
    val strip = if (tv) 90.dp else if (tall) 56.dp else 78.dp
    // A jump is seen as a run of the strip; under the finger it stays with the finger.
    val run by animateFloatAsState(fraction, if (dragging || film == null) snap() else spring(Spring.DampingRatioNoBouncy, 300f, 0.0002f), label = "strip")
    val here by rememberUpdatedState(fraction)
    Box(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (film != null) strip + 10.dp else if (tv) 48.dp else 32.dp).trackBoundary(if (film != null) strip else barHeight)
                .onSizeChanged { width = it.width.coerceAtLeast(1) }
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress { v -> change(v.coerceIn(0f, 1f)); done(); true }
                }
                .pointerInput(film) {
                    // On the strip a tap means the picture under it.
                    detectTapGestures { o -> (o.x / width).coerceIn(0f, 1f).let { change(if (film != null) Lens.moment(it, here) else it) }; done() }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(onDragEnd = { done() }, onDragCancel = { done() }) { c, _ ->
                        c.consume()
                        change((c.position.x / width).coerceIn(0f, 1f))
                    }
                }
                .drawBehind {
                    if (film != null) return@drawBehind drawFilm(film, run, segments, strip.toPx(), style.color)
                    val h = barHeight.toPx()
                    val y = size.height / 2
                    val r = CornerRadius(if (style.round) h / 2 else 0f)
                    val gap = 3.dp.toPx()
                    val w = size.width
                    // The bar is drawn piece by piece between chapter starts.
                    val cuts = listOf(0f) + chapters + 1f
                    for (i in 0 until cuts.size - 1) {
                        val a = cuts[i] * w + if (i == 0) 0f else gap / 2
                        val b = cuts[i + 1] * w - if (i == cuts.size - 2) 0f else gap / 2
                        if (b <= a) continue
                        fun part(from: Float, to: Float, color: Color) {
                            val s = from.coerceIn(a, b)
                            val e = to.coerceIn(a, b)
                            if (e > s) drawRoundRect(color, Offset(s, y - h / 2), Size(e - s, h), r)
                        }
                        part(a, b, Color(0x52FFFFFF))
                        segments.forEach { (range, _) -> part(range.start * w, range.endInclusive * w, Color(0x4DFFFFFF)) }
                        part(a, buffered * w, Color(0x29FFFFFF))
                        part(a, fraction * w, style.color)
                    }
                    val k = knob.toPx()
                    if (k > 0) drawKnob(style.knob, style.color, Offset(fraction * w, y), k)
                },
        )
    }
}

/** Brightness or volume while dragging: a figure, a thin bar and an icon beside the picture. */
@Composable
private fun LevelIndicator(volume: Boolean, value: Float) {
    val pct = (value * 100).roundToInt()
    Column(
        Modifier.width(52.dp).padding(vertical = 14.dp).clearAndSetSemantics {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("$pct", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(shadow = TextShadow))
        Box(Modifier.width(5.dp).height(150.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF))) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(value.coerceIn(0f, 1f))
                    .background(Color.White),
            )
        }
        Icon(
            if (!volume) PlayerIcons.Brightness else if (pct == 0) PlayerIcons.VolumeOff else PlayerIcons.Volume,
            stringResource(if (volume) R.string.player_volume else R.string.player_brightness),
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SkipButton(text: String, onClick: () -> Unit, armed: Boolean, modifier: Modifier) {
    // [armed]: the controls are away and OK on the remote does this, so it looks the part.
    val ink = if (armed) Color(0xFF111113) else Color.White
    Row(
        modifier.height(48.dp).controlEmphasis().tvFocus(ring = false).clip(RoundedCornerShape(8.dp))
            .then(if (armed) Modifier.background(Color.White) else Modifier).clickable(onClick = onClick).padding(horizontal = if (armed) 16.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, style = if (armed) TextStyle.Default else TextStyle(shadow = TextShadow))
        Spacer(Modifier.width(8.dp))
        Icon(PlayerIcons.Next, null, tint = ink, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun NextCard(item: Item?, seconds: Int, onPlay: () -> Unit, onCancel: () -> Unit, armed: Boolean, modifier: Modifier) {
    Row(
        modifier.widthIn(max = 340.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            item?.thumbUrl, null, contentScale = ContentScale.Crop,
            modifier = Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)).background(Color(0x1FFFFFFF)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(digits(if (item?.kind == ItemKind.EPISODE) R.string.player_next_in else R.string.player_next_title_in, seconds), color = SoftWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(shadow = TextShadow))
            Text(item?.let { listOfNotNull(it.episodeLabel, it.name).joinToString(" · ") }.orEmpty(), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(shadow = TextShadow))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.player_play_now), color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.controlEmphasis().tvFocus(ring = false).clip(RoundedCornerShape(8.dp)).background(Color.White).clickable(onClick = onPlay).padding(horizontal = 12.dp, vertical = 7.dp),
                )
                if (!armed) Text(
                    stringResource(R.string.player_cancel), color = Color.White, fontSize = 13.sp, style = TextStyle(shadow = TextShadow),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).controlEmphasis().tvFocus(ring = false).clickable(onClick = onCancel).padding(horizontal = 6.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun StatsPanel(state: PlayerUiState, modifier: Modifier) {
    val s = state.stats
    val method = if (state.stream?.local == true) stringResource(R.string.player_method_local) else when (s.method) {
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
        Column(modifier) {
            lines.forEach { (k, v) ->
                Row {
                    Text("$k  ", color = SoftWhite, fontSize = 12.sp, style = TextStyle(shadow = TextShadow))
                    Text(v, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, style = TextStyle(shadow = TextShadow))
                }
            }
        }
    }
}
