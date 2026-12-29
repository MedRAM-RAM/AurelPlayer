package com.medram.aurelplayer.player

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.disabled
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.core.Face
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.PlayMethod
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.PlayerParts.Ends
import com.medram.aurelplayer.core.PlayerParts.Form
import com.medram.aurelplayer.core.PlayerParts.Knob
import com.medram.aurelplayer.core.PlayerParts.Menu
import com.medram.aurelplayer.core.Chapter
import com.medram.aurelplayer.core.Trickplay
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.medram.aurelplayer.core.PlayerParts.Shade
import com.medram.aurelplayer.core.PlayerParts.Sign
import com.medram.aurelplayer.core.PlayerParts.Size
import com.medram.aurelplayer.core.PlayerParts.Time
import com.medram.aurelplayer.core.PlayerParts.Title
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.SourceSupport
import com.medram.aurelplayer.core.StreamInfo
import kotlinx.coroutines.delay

/**
 * The player as it will be: its own controls over a picture of [item], laid out for this screen held sideways and made as
 * small as the place for it. The time runs, but nothing here can be pressed.
 */
@Composable
fun PlayerSample(item: Item?, settings: PlayerSettings, parts: PlayerParts, modifier: Modifier = Modifier, next: List<Item> = emptyList()) {
    val (long, short) = LocalConfiguration.current.let { maxOf(it.screenWidthDp, it.screenHeightDp).toFloat() to minOf(it.screenWidthDp, it.screenHeightDp).toFloat() }
    // A screen that is nearly square would leave no room for the choices.
    val wide = (long / short).coerceIn(16f / 9f, 21f / 9f)
    val words = stringResource(R.string.design_sample)
    val length = item?.runtimeMs?.takeIf { it > 60_000 } ?: 6_240_000L
    var at by remember(item?.id) { mutableLongStateOf(item?.positionMs?.takeIf { it in 1 until length } ?: (length * 2 / 5)) }
    LaunchedEffect(item?.id) { while (true) { delay(1000); at = if (at + 1000 < length) at + 1000 else 0 } }
    // Without a library to show there is still a title to place.
    val name = item?.let { it.seriesName ?: it.name } ?: stringResource(R.string.design_title)
    // A sample shows what a form is about, even over a title that has neither chapters nor pictures of its own.
    val names = (1..7).map { Chapter(stringResource(R.string.player_chapter_n, it), (it - 1) * length / 7) }
    val state = remember(item, settings, name) { sampleState(item, name, settings, names, length) }
    val context = LocalContext.current
    BoxWithConstraints(modifier.aspectRatio(wide).background(Color(0xFF26262B)).clearAndSetSemantics { contentDescription = words }) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density * (maxWidth.value / long), density.fontScale), LocalPlayerParts provides parts, LocalSample provides true) {
            AsyncImage(item?.backdropUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()) {
                Controls(
                    state = state, playing = true, position = at, buffered = at + length / 12, duration = length, pip = true, info = null, onInfo = {}, onBack = {}, onPlayPause = {},
                    onSeekBack = {}, onSeekForward = {}, onSeek = {}, onAudio = {}, onSubtitles = {}, onOptions = {}, onLock = {}, onPip = {}, onNext = {}, onFit = {},
                    drawingInsets = WindowInsets(0), audio = (Languages.displayName(settings.audioLanguage.ifEmpty { "eng" }) ?: "") + " 5.1", next = next.filter { it.id != item?.id }.take(3),
                    preview = {
                        val picture = item?.backdropUrl?.let { url -> SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(480, 270).allowHardware(false).build()) }
                        picture?.image?.toBitmap()
                    },
                )
            }
        }
        // Lies over the controls and takes every touch.
        Box(Modifier.fillMaxSize().pointerInput(Unit) {})
    }
}

private fun sampleState(item: Item?, name: String, settings: PlayerSettings, names: List<Chapter>, length: Long): PlayerUiState {
    val episode = item?.kind == ItemKind.EPISODE
    return PlayerUiState(
        title = name, subtitle = if (episode) listOfNotNull(item.episodeLabel, item.name).joinToString(" · ") else item?.year?.toString(),
        logoUrl = item?.logoUrl, loading = false, settings = settings, nextEpisode = item.takeIf { episode },
        stream = item?.let { StreamInfo(if (it.chapters.isEmpty()) it.copy(chapters = names) else it, "", PlayMethod.DIRECT_PLAY, "", null, null, null, null, null, null, null, emptyList(), emptyList(), emptyList(), SourceSupport(true, true, null), trickplay = Trickplay(320, 180, 1, 1, 100, length / 100)) },
        // A picture subtitle by its number: it is named beside its button and asks for no room of its own.
        subtitles = listOf(SubtitleOption("s", "", settings.subtitleLanguage.ifEmpty { "ara" }, codec = "", imageOrdinal = 0)), subtitleKey = "s",
    )
}

/** Every piece of the player by itself. Choices that change nothing as things stand are left out. [group] draws the ground of those that belong together. */
@Composable
fun PlayerPartsEditor(p: PlayerParts, onChange: ((PlayerParts) -> PlayerParts) -> Unit, group: @Composable (title: String, content: @Composable () -> Unit) -> Unit) {
    val tv = television()
    val sizes = listOf(Size.SMALL to R.string.design_small, Size.MEDIUM to R.string.design_medium, Size.LARGE to R.string.design_large)
    val spots = listOf(true to R.string.design_above, false to R.string.design_below)
    group(stringResource(R.string.design_form)) {
        // Each form brings the pieces that suit it. What does not belong to it stays as the viewer has it.
        Drawn(forms, p.form, first = true) { form -> onChange { PlayerParts.of(form).copy(menu = it.menu, barColor = it.barColor, titleFace = it.titleFace, shade = it.shade) } }
        PanelNote(stringResource(R.string.design_form_note))
    }
    group(stringResource(R.string.design_menu)) { Drawn(menus, p.menu) { menu -> onChange { it.copy(menu = menu) } } }
    group(stringResource(R.string.design_title)) {
        val none = p.title == Title.NONE
        val both = p.sign == Sign.BOTH
        val places = listOf(Title.MIDDLE to R.string.design_top_middle, Title.SIDE to R.string.design_top_side, Title.FOOT to R.string.design_above)
        // Hiding it is one of the answers to what is shown, though it is kept as a place.
        Pick(
            R.string.design_shows, p.sign.takeIf { !none }, listOf(Sign.LOGO to R.string.design_sign_logo, Sign.NAME to R.string.design_sign_name, Sign.BOTH to R.string.design_sign_both, null to R.string.design_hidden),
        ) { v -> onChange { if (v == null) it.copy(title = Title.NONE) else it.copy(sign = v, title = it.title.takeIf { at -> at != Title.NONE } ?: Title.MIDDLE) } }
        PanelNote(stringResource(R.string.design_logo_note))
        DesignOption(!none, stringResource(R.string.design_title)) {
            Pick(if (both) R.string.design_logo_place else R.string.design_place, p.title, places) { v -> onChange { it.copy(title = v) } }
            Pick(if (both) R.string.design_logo_size else R.string.design_size, p.titleSize, sizes) { v -> onChange { it.copy(titleSize = v) } }
            DesignOption(both, stringResource(R.string.design_sign_both)) {
                Pick(R.string.design_name_place, p.name, listOf<Pair<Title?, Int>>(null to R.string.design_with_logo) + places) { v -> onChange { it.copy(name = v) } }
                Pick(R.string.design_name_size, p.nameSize, sizes) { v -> onChange { it.copy(nameSize = v) } }
            }
            if (!tv) PanelNote(stringResource(R.string.design_title_note))
            SwitchLine(stringResource(R.string.design_episode), p.episode) { v -> onChange { it.copy(episode = v) } }
            // A logo brings its own letters.
            DesignOption(p.sign != Sign.LOGO, stringResource(R.string.design_sign_name)) { Column(Modifier.ownRow()) {
                Label(stringResource(R.string.design_face))
                Choices {
                    PanelChip(stringResource(R.string.design_face_own), p.titleFace == null, { onChange { it.copy(titleFace = null) } })
                    Face.entries.filter { it != Face.DEVICE }.forEach { f -> PanelChip(faceName(f), p.titleFace == f, { onChange { it.copy(titleFace = f) } }, font = f.family) }
                }
            } }
        }
    }
    group(stringResource(R.string.design_bar)) {
        fun by(step: Int) = onChange { it.copy(bar = (it.bar + step).coerceIn(PlayerParts.BAR)) }
        Stepper(stringResource(R.string.design_thick), p.bar.toString(), { by(-1) }, { by(1) }, Modifier.ownRow(), less = p.bar > PlayerParts.BAR.first, more = p.bar < PlayerParts.BAR.last)
        Pick(R.string.design_ends, p.round, listOf(true to R.string.design_round, false to R.string.design_square)) { v -> onChange { it.copy(round = v) } }
        Column(Modifier.ownRow()) {
            Label(stringResource(R.string.design_knob))
            Choices { knobs.forEach { (knob, name) -> KnobTile(knob, stringResource(name), knob == p.knob, Color(p.barColor)) { onChange { it.copy(knob = knob) } } } }
        }
        DesignOption(p.knob != Knob.NONE, stringResource(R.string.design_knob)) { Pick(R.string.design_knob_size, p.knobSize, sizes) { v -> onChange { it.copy(knobSize = v) } } }
        Label(stringResource(R.string.design_color))
        Row(Modifier.padding(horizontal = 8.dp).ownRow()) { Colors(p.barColor) { v -> onChange { it.copy(barColor = v) } } }
    }
    group(stringResource(R.string.design_time)) {
        Pick(R.string.design_shows, p.time, listOf(Time.TOTAL to R.string.design_time_total, Time.LEFT to R.string.design_time_left, Time.PLAIN to R.string.design_time_plain)) { v -> onChange { it.copy(time = v) } }
        SwitchLine(stringResource(R.string.design_end), p.ends != Ends.NONE) { v -> onChange { it.copy(ends = if (v) Ends.SMALL else Ends.NONE) } }
        Pick(R.string.design_place, p.timeAbove, spots) { v -> onChange { it.copy(timeAbove = v) } }
    }
    group(stringResource(R.string.design_buttons)) {
        if (tv) SwitchLine(stringResource(R.string.design_middle_tv), p.tvButtons) { v -> onChange { it.copy(tvButtons = v) } }
        DesignOption(!tv || p.tvButtons, stringResource(R.string.design_middle_tv)) { Pick(R.string.design_middle, p.largeButtons, listOf(false to R.string.design_small, true to R.string.design_large)) { v -> onChange { it.copy(largeButtons = v) } } }
        Pick(R.string.design_tools, p.toolsAbove, spots) { v -> onChange { it.copy(toolsAbove = v) } }
        if (!tv) PanelNote(stringResource(R.string.design_tools_note))
        SwitchLine(stringResource(R.string.design_words), p.words) { v -> onChange { it.copy(words = v) } }
        Pick(R.string.design_shade, p.shade, listOf(Shade.LIGHT to R.string.design_light, Shade.NORMAL to R.string.design_medium, Shade.DARK to R.string.design_strong)) { v -> onChange { it.copy(shade = v) } }
    }
}

/** Left and right stay among the choices of one piece. Without this a remote at the end of a row jumps to another piece far below. */
fun Modifier.ownRow(): Modifier = focusProperties {
    onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
}.focusGroup()

@Composable
fun faceName(f: Face): String = if (LocalConfiguration.current.locales[0].language == "ar") f.arabic else f.latin

private val knobs = listOf(
    Knob.DOT to R.string.design_dot, Knob.RING to R.string.design_ring, Knob.PILL to R.string.design_pill, Knob.LINE to R.string.design_line, Knob.SQUARE to R.string.design_square_knob,
    Knob.DIAMOND to R.string.design_diamond, Knob.NONE to R.string.design_none,
)

/** A head of the timeline on a piece of it, in its own color: seen, not described. */
@Composable
private fun KnobTile(knob: Knob, name: String, chosen: Boolean, color: Color, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    Box(
        Modifier.tvFocus(ring = false).selectable(chosen, touches, LocalIndication.current, role = Role.RadioButton, onClick = onClick).semantics { contentDescription = name }
            .border(2.dp, if (focused) Color.White else if (chosen) Color.White.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(13.dp)).padding(4.dp)
            .size(72.dp, 48.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x1FFFFFFF))
            .drawBehind {
                val high = 4.dp.toPx()
                val edge = 10.dp.toPx()
                val wide = size.width - edge * 2
                fun bar(share: Float, ink: Color) = drawRoundRect(ink, Offset(edge, center.y - high / 2), GeometrySize(wide * share, high), CornerRadius(high / 2))
                bar(1f, Color(0x52FFFFFF))
                bar(0.5f, color)
                if (knob != Knob.NONE) drawKnob(knob, color, center, 14.dp.toPx())
            },
    )
}

private val forms = listOf(
    Form.PLAIN to R.string.design_form_plain, Form.POSTERS to R.string.design_form_posters, Form.LOGOS to R.string.design_form_logos,
    Form.FILM to R.string.design_form_film, Form.CHAPTERS to R.string.design_form_chapters,
)
private val menus = listOf(Menu.PANEL to R.string.design_menu_panel, Menu.REELS to R.string.design_menu_reels)

/** Whole designs, each as a small drawing of the screen: seen, and only named for a screen reader. */
@Composable
private fun <T> Drawn(choices: List<Pair<T, Int>>, now: T, first: Boolean = false, onPick: (T) -> Unit) = Box(Modifier.padding(vertical = 8.dp).ownRow()) {
    val start = remember { now }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Choices {
        choices.forEach { (value, name) ->
            val said = stringResource(name)
            val touches = remember { MutableInteractionSource() }
            val focused by touches.collectIsFocusedAsState()
            val chosen = value == now
            Box(
                Modifier.tvFocus(initial = first && value == start, ring = false).selectable(chosen, touches, LocalIndication.current, role = Role.RadioButton) { onPick(value) }.semantics { contentDescription = said }
                    .border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(13.dp)).padding(4.dp)
                    .size(96.dp, 56.dp).clip(RoundedCornerShape(10.dp)).background(if (chosen) Color.White else Color(0x1FFFFFFF))
                    .drawBehind { sketch(value as Any, if (chosen) Ink else Color.White, rtl) },
            )
        }
    }
}

/** Drawn on a field of 96 by 56, from the side where reading starts. */
private fun DrawScope.sketch(what: Any, ink: Color, rtl: Boolean) {
    fun box(x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f, round: Float = 1f) {
        val k = size.width / 96f
        drawRoundRect(ink, Offset((if (rtl) 96f - x - w else x) * k, y * k), GeometrySize(w * k, h * k), CornerRadius(round * k), alpha = alpha)
    }
    fun pause(x: Float) { box(x, 20f, 3f, 11f); box(x + 6, 20f, 3f, 11f) }
    // The timeline runs from the left in every language.
    fun line(y: Float, h: Float, w: Float = 80f) { box(8f, y, w, h, 0.35f); box(if (rtl) 8f + w * 0.6f else 8f, y, w * 0.4f, h) }
    when (what) {
        Form.PLAIN -> { box(8f, 8f, 26f, 4f); pause(43f); line(44f, 2.4f) }
        Form.POSTERS -> { for (n in 0..2) box(76f, 5f + n * 16f, 14f, 14f, 0.55f); pause(34f); box(8f, 34f, 28f, 6f); line(44f, 2.4f, 62f) }
        Form.LOGOS -> { pause(43f); box(8f, 33f, 34f, 7f); box(72f, 35f, 16f, 4f, 0.45f); line(44f, 2f) }
        Form.FILM -> { box(8f, 8f, 26f, 4f); pause(43f); listOf(8f to 9f, 18f to 11f, 30f to 30f, 61f to 14f, 76f to 12f).forEach { (x, w) -> box(x, 37f, w, 13f, if (w == 30f) 1f else 0.4f) } }
        Form.CHAPTERS -> { pause(70f); box(8f, 12f, 20f, 4f, 0.45f); box(8f, 21f, 36f, 8f); box(8f, 34f, 24f, 4f, 0.45f); for (n in 0..3) box(8f + n * 20.5f, 45f, 18.5f, 4f, if (n == (if (rtl) 3 else 0)) 1f else 0.4f) }
        Menu.PANEL -> { box(58f, 5f, 33f, 46f, 0.25f, 0f); box(63f, 15f, 14f, 3f, 0.5f); box(63f, 23f, 22f, 6f); box(63f, 34f, 14f, 3f, 0.5f) }
        Menu.REELS -> for (n in 0..3) { val x = 8f + n * 21f; box(x, 20f, 10f, 3f, 0.45f); box(x, 28f, 16f, 6f); box(x, 39f, 10f, 3f, 0.45f) }
    }
}

@Composable
fun Label(text: String) = Text(text, Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp), color = Color.White, fontSize = LocalLineSize.current)

/** A piece and what it can be. first: a remote starts at the choice in use. */
@Composable
fun <T> Pick(title: Int, now: T, choices: List<Pair<T, Int>>, first: Boolean = false, onPick: (T) -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = 4.dp).ownRow()) {
    val start = remember { now }
    Label(stringResource(title))
    Choices { choices.forEach { (value, name) -> PanelChip(stringResource(name), value == now, { onPick(value) }, initial = first && value == start) } }
}

/** Keep the controls measured even when a different choice makes them unavailable. */
@Composable
fun DesignOption(enabled: Boolean, requirement: String = "", content: @Composable () -> Unit) {
    Column {
        Box(if (enabled) Modifier else Modifier.alpha(0.38f).clearAndSetSemantics { disabled() }
            .focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()) {
            Column { content() }
            if (!enabled) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
        }
        if (requirement.isNotEmpty()) {
            Text(stringResource(R.string.design_requires, requirement),
                Modifier.padding(horizontal = 12.dp).alpha(if (enabled) 0f else 1f)
                    .then(if (enabled) Modifier.clearAndSetSemantics {} else Modifier),
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}
