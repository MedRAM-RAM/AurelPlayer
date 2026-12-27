package com.medram.aurelplayer.ui.screens

import android.view.HapticFeedbackConstants
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.Contact
import com.medram.aurelplayer.MainActivity
import com.medram.aurelplayer.R
import com.medram.aurelplayer.Seen
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Ability
import com.medram.aurelplayer.core.NowPlaying
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.RemoteKey
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.R as PlayerR
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.medram.aurelplayer.player.SeekButton
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.looks.ChoiceRow
import com.medram.aurelplayer.ui.looks.Ink
import com.medram.aurelplayer.ui.looks.NameField
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.PhoneChoice
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.facts
import com.medram.aurelplayer.ui.looks.picture
import com.medram.aurelplayer.ui.looks.sized
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Window { SOUND, SUBTITLES, TYPE }

/** The remote control for another device: what it plays, and for a television the arrow keys too. */
@Composable
fun RemoteScreen(id: String, name: String, actions: Actions, onBack: () -> Unit) {
    val app = LocalContext.current.app
    val far = app.elsewhere
    LaunchedEffect(id) { far.follow(id, name) }
    DisposableEffect(Unit) {
        far.open()
        onDispose(far::close)
    }
    val seen by far.seen.collectAsState()
    val refused by far.refused.collectAsState()
    val step = app.settings.player.collectAsState(null).value?.seekStepSec ?: 10
    val here = seen?.takeIf { it.device.id == id }
    if (here != null && Ability.VOLUME in here.device.can) VolumeKeys(far::step)
    RemoteContent(name, here, refused, step, far::send, far::step, onBack) { playing, at ->
        far.send(Order.Stop)
        actions.playFrom(playing.item, at, Picks(playing.version, playing.audio, playing.subtitle ?: Picks.NO_SUBTITLE))
    }
}

/** While this is shown the phone's volume keys turn the other device's volume. */
@Composable
private fun VolumeKeys(onStep: (Boolean) -> Unit) {
    val activity = LocalContext.current as? MainActivity ?: return
    val step by rememberUpdatedState(onStep)
    DisposableEffect(activity) {
        activity.onVolumeKey = { step(it) }
        onDispose { activity.onVolumeKey = null }
    }
}

@Composable
internal fun RemoteContent(
    name: String, seen: Seen?, refused: Boolean, step: Int, send: (Order) -> Unit, onVolumeStep: (Boolean) -> Unit, onBack: () -> Unit, onHere: (NowPlaying, Long) -> Unit,
) {
    val device = seen?.device
    val playing = device?.playing
    val keys = device != null && Ability.KEYS in device.can && !television()
    var arrows by rememberSaveable { mutableStateOf(false) }
    var window by remember { mutableStateOf<Window?>(null) }
    // With nothing to look at, a television's arrows are what the page is for.
    val pad = keys && (arrows || playing == null)
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(device?.name ?: name, onBack)
        if (refused) Text(stringResource(R.string.menu_failed), Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted)
        val face: @Composable () -> Unit = {
            Crossfade(pad, animationSpec = tween(200), label = "face") { showsPad ->
                when {
                    showsPad -> Pad(send, onType = if (Ability.TEXT in device?.can.orEmpty()) ({ window = Window.TYPE }) else null)
                    playing != null -> Picture(playing)
                    seen == null || seen.contact == Contact.WAITING -> Skeleton(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    seen.contact == Contact.GONE -> Nothing(R.string.remote_gone, R.string.remote_gone_hint)
                    else -> Nothing(R.string.remote_idle, R.string.remote_idle_hint)
                }
            }
        }
        val panel: @Composable ColumnScope.() -> Unit = {
            if (playing != null) {
                Name(playing)
                Timeline(seen, playing, step, send)
                Transport(playing, step, seen, send)
                playing.segment?.let { part ->
                    val name = when (part.type) {
                        SegmentType.INTRO -> PlayerR.string.player_skip_intro
                        SegmentType.OUTRO -> PlayerR.string.player_skip_credits
                        SegmentType.RECAP -> PlayerR.string.player_skip_recap
                        else -> PlayerR.string.player_skip
                    }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Chip(stringResource(name), !television(), role = Role.Button) { send(Order.Seek(part.endMs)) } }
                }
                if (Ability.VOLUME in device.can) Volume(playing, send, onVolumeStep)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    // Five of them are wider than a phone, and then the last one had no room.
                    val share = Modifier.weight(1f)
                    if (keys) Choice(if (arrows) LibraryIcons.Film else LibraryIcons.Pad, if (arrows) R.string.remote_picture else R.string.remote_arrows, share) { arrows = !arrows }
                    if (Ability.AUDIO in device.can && playing.sounds.size > 1) Choice(PlayerIcons.Audio, R.string.file_audio, share) { window = Window.SOUND }
                    if (Ability.SUBTITLES in device.can && playing.subtitles.isNotEmpty()) Choice(PlayerIcons.Captions, R.string.file_subtitles, share) { window = Window.SUBTITLES }
                    if (playing.item.isPlayable) Choice(LibraryIcons.Phone, R.string.remote_here, share) { onHere(playing, seen.positionMs()) }
                    Choice(PlayerIcons.Close, R.string.remote_stop, share) { send(Order.Stop) }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight && maxWidth >= 560.dp) Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 16.dp + LocalFoot.current)) { face() }
                if (playing != null) Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 16.dp + LocalFoot.current), content = panel)
            } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp + LocalFoot.current), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 560.dp)) {
                    face()
                    panel()
                }
            }
        }
    }
    if (playing != null) when (window) {
        Window.SOUND -> PlateDialog({ window = null }) {
            Plate(stringResource(R.string.file_audio)) {
                playing.sounds.forEach { ChoiceRow(it.title, it.index == playing.audio, initial = it.index == playing.audio) { send(Order.Audio(it.index)); window = null } }
            }
        }
        Window.SUBTITLES -> PlateDialog({ window = null }) {
            Plate(stringResource(R.string.file_subtitles)) {
                ChoiceRow(stringResource(R.string.no_subtitles), playing.subtitle == null, initial = playing.subtitle == null) { send(Order.Subtitle(Picks.NO_SUBTITLE)); window = null }
                playing.subtitles.forEach { ChoiceRow(it.title, it.index == playing.subtitle, initial = it.index == playing.subtitle) { send(Order.Subtitle(it.index)); window = null } }
                val selected = playing.subtitle
                if (Ability.CAPTION_CLOCK in device.can && selected != null &&
                    playing.subtitles.any { it.index == selected && com.medram.aurelplayer.core.SubtitleFormats.isText(it.codec) }) {
                    ChoiceRow(stringResource(PlayerR.string.player_sub_earlier) + " −250 ms", false) { send(Order.Subtitle(selected, shiftMs = -250)) }
                    ChoiceRow(stringResource(PlayerR.string.player_sub_later) + " +250 ms", false) { send(Order.Subtitle(selected, shiftMs = 250)) }
                }
                if (Ability.BURN in device.can && playing.subtitle != null) ChoiceRow(stringResource(R.string.remote_burn), playing.burned, stringResource(R.string.remote_burn_hint), many = true) { send(Order.Burn(!playing.burned)); window = null }
            }
        }
        else -> Unit
    }
    if (window == Window.TYPE) PlateDialog({ window = null }) {
        Plate(stringResource(R.string.remote_type_title, device?.name ?: name)) {
            NameField(stringResource(R.string.tab_search), stringResource(R.string.remote_send)) { send(Order.Text(it)); window = null }
        }
    }
}

@Composable
private fun Picture(playing: NowPlaying) {
    AsyncImage(
        sized(playing.item.picture, 960), null, contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Aurel.card),
    )
}

@Composable
private fun Nothing(title: Int, hint: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = Aurel.text)
        Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp), color = Aurel.muted)
    }
}

@Composable
private fun Name(playing: NowPlaying) {
    val item = playing.item
    Column(Modifier.padding(top = 18.dp, bottom = 6.dp)) {
        Text(item.seriesName ?: item.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = Aurel.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val line = facts(item, timeWords(), left = false)
        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium, color = Aurel.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Time runs from left to right in every language, like on the player itself. */
@Composable
private fun Timeline(seen: Seen, playing: NowPlaying, step: Int, send: (Order) -> Unit) {
    val length = playing.item.runtimeMs?.takeIf { it > 0 } ?: return
    var dragged by remember { mutableStateOf<Float?>(null) }
    val now by produceState(seen.positionMs(), seen) {
        while (true) {
            value = seen.positionMs()
            delay(500)
        }
    }
    var target by remember(playing.item.id) { mutableStateOf<Long?>(null) }
    androidx.compose.runtime.LaunchedEffect(target) {
        if (target != null) { delay(600); target = null }
    }
    val at = target ?: dragged?.let { (it * length).toLong() } ?: now
    val name = stringResource(PlayerR.string.player_seek_bar)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column {
            val keys = if (!television()) Modifier else Modifier.tvFocus(initial = true, frame = true).onPreviewKeyEvent {
                val key = it.nativeKeyEvent
                val code = key.keyCode
                if (code !in listOf(android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                        android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER)) return@onPreviewKeyEvent false
                if (key.action == android.view.KeyEvent.ACTION_DOWN) {
                    if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                        val delta = step * 1000L * com.medram.aurelplayer.player.seekMultiplier(key.repeatCount)
                        val next = ((target ?: now) + if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) -delta else delta).coerceIn(0L, length)
                        target = next
                        send(Order.Seek(next))
                    } else if (key.repeatCount == 0) send(if (playing.paused) Order.Resume else Order.Pause)
                }
                true
            }
            Bar((at.toFloat() / length).coerceIn(0f, 1f), name, 5, { dragged = it }, keys) {
                dragged?.let { send(Order.Seek((it * length).toLong())) }
                dragged = null
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(PlaybackRules.formatTime(at), style = MaterialTheme.typography.labelMedium, color = Aurel.muted)
                Text(PlaybackRules.formatTime(length), style = MaterialTheme.typography.labelMedium, color = Aurel.muted)
            }
        }
    }
}

/** A thin white line with a knob that grows under a finger or the remote. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Bar(value: Float, name: String, thick: Int, onChange: (Float) -> Unit, modifier: Modifier = Modifier, onDone: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val dragged by touches.collectIsDraggedAsState()
    val state = remember { SliderState() }
    state.value = value
    Slider(
        state, onChange, modifier.fillMaxWidth().semantics { contentDescription = name }, onValueChangeFinished = onDone, interactionSource = touches,
        // The knob takes no room, so the line itself reaches the edges of the page.
        thumb = { Box(Modifier.size(1.dp, 20.dp), contentAlignment = Alignment.Center) { Box(Modifier.requiredSize(if (focused || dragged) 20.dp else 13.dp).background(Color.White, CircleShape)) } },
        track = {
            Box(Modifier.fillMaxWidth().height(thick.dp).drawBehind {
                val round = CornerRadius(size.height / 2)
                drawRoundRect(Color(0x40FFFFFF), cornerRadius = round)
                val done = size.width * state.value
                val from = if (layoutDirection == LayoutDirection.Rtl) size.width - done else 0f
                drawRoundRect(Color.White, Offset(from, 0f), Size(done, size.height), round)
            })
        },
    )
}

@Composable
private fun Transport(playing: NowPlaying, step: Int, seen: Seen, send: (Order) -> Unit) {
    fun seek(by: Int) = send(Order.Seek((seen.positionMs() + by * 1000L).coerceIn(0, playing.item.runtimeMs?.takeIf { it > 0 } ?: Long.MAX_VALUE)))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Symbol(PlayerIcons.Next, stringResource(R.string.remote_previous), 26, Modifier.graphicsLayer { scaleX = -1f }) { send(Order.Previous) }
            SeekButton(false, step) { seek(-step) }
            Symbol(
                if (playing.paused) PlayerIcons.Play else PlayerIcons.Pause, stringResource(if (playing.paused) PlayerR.string.player_play else PlayerR.string.player_pause), 46,
                button = 76, initial = television() && (playing.item.runtimeMs ?: 0L) <= 0L,
            ) { send(if (playing.paused) Order.Resume else Order.Pause) }
            SeekButton(true, step) { seek(step) }
            Symbol(PlayerIcons.Next, stringResource(R.string.remote_next), 26) { send(Order.Next) }
        }
    }
}

/** A plain symbol; under a television's remote a white plate with a dark one, like the choices everywhere. */
@Composable
private fun Symbol(icon: ImageVector, name: String, size: Int, modifier: Modifier = Modifier, button: Int = 52, initial: Boolean = false, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    Box(
        Modifier.size(button.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (focused) 1f else if (pressed) 0.14f else 0f))
            .tvFocus(initial = initial, ring = false).clickable(touches, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, name, modifier.size(size.dp), tint = if (focused) Ink else Color.White) }
}

@Composable
private fun Volume(playing: NowPlaying, send: (Order) -> Unit, onStep: (Boolean) -> Unit) {
    val name = stringResource(R.string.remote_volume)
    var dragged by remember { mutableStateOf<Float?>(null) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        // The symbol itself, not the room around it, stands under the start of the timeline.
        Row(Modifier.fillMaxWidth().offset(x = (-14).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Symbol(if (playing.muted) PlayerIcons.VolumeOff else PlayerIcons.Volume, stringResource(if (playing.muted) R.string.remote_unmute else R.string.remote_mute), 24) { send(Order.Mute(!playing.muted)) }
            val volume = playing.volume
            if (volume != null) Bar(dragged ?: if (playing.muted) 0f else volume / 100f, name, 4, { dragged = it }, Modifier.weight(1f).offset(x = 14.dp)) { dragged?.let { send(Order.Volume((it * 100).toInt())) }; dragged = null }
            else {
                Symbol(PlayerIcons.Minus, stringResource(R.string.remote_quieter), 24) { onStep(false) }
                Symbol(PlayerIcons.Plus, stringResource(R.string.remote_louder), 24) { onStep(true) }
            }
        }
    }
}

@Composable
private fun Choice(icon: ImageVector, name: Int, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier, contentAlignment = Alignment.Center) { Box(Modifier.tvFocus()) { PhoneChoice(icon, stringResource(name), Modifier.widthIn(min = 64.dp), onClick = onClick) } }

/** The keys of a television's remote: arrows that repeat while held, OK between them. */
@Composable
private fun Pad(send: (Order) -> Unit, onType: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Arrow(R.string.key_up, 180f) { send(Order.Key(RemoteKey.UP)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arrow(R.string.key_left, 90f) { send(Order.Key(RemoteKey.LEFT)) }
                val ok = stringResource(R.string.key_ok)
                Key(ok, repeats = false, { send(Order.Key(RemoteKey.OK)) }) { Text(ok, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White, textAlign = TextAlign.Center) }
                Arrow(R.string.key_right, -90f) { send(Order.Key(RemoteKey.RIGHT)) }
            }
            Arrow(R.string.key_down, 0f) { send(Order.Key(RemoteKey.DOWN)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Choice(PlayerIcons.Back, R.string.back) { send(Order.Key(RemoteKey.BACK)) }
            Choice(PlayerIcons.Home, R.string.tab_home) { send(Order.Home) }
            Choice(LibraryIcons.More, R.string.key_menu) { send(Order.Key(RemoteKey.MENU)) }
            if (onType != null) Choice(LibraryIcons.Keyboard, R.string.remote_type, onClick = onType)
        }
    }
}

@Composable
private fun Arrow(name: Int, turn: Float, onPress: () -> Unit) {
    Key(stringResource(name), repeats = true, onPress) { Icon(PlayerIcons.Chevron, null, Modifier.size(38.dp).graphicsLayer { rotationZ = turn }, tint = Color.White) }
}

@Composable
private fun Key(name: String, repeats: Boolean, onPress: () -> Unit, content: @Composable () -> Unit) {
    val press by rememberUpdatedState(onPress)
    val view = LocalView.current
    var down by remember { mutableStateOf(false) }
    Box(
        Modifier.size(84.dp).graphicsLayer { val s = if (down) 0.86f else 1f; scaleX = s; scaleY = s; alpha = if (down) 0.7f else 1f }
            .semantics { role = Role.Button; contentDescription = name; onClick { press(); true } }
            .pointerInput(repeats) {
                detectTapGestures(onPress = {
                    down = true
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    press()
                    coroutineScope {
                        val held = launch {
                            if (!repeats) return@launch
                            delay(450)
                            while (true) {
                                press()
                                delay(160)
                            }
                        }
                        tryAwaitRelease()
                        held.cancel()
                    }
                    down = false
                })
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}
