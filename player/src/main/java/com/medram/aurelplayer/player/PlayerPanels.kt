package com.medram.aurelplayer.player

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.RemoteSubtitle
import java.util.Locale
import kotlin.math.roundToInt

/** The player's popups. Side panels list choices; the subtitle tools float at the top so the picture stays visible. */
internal enum class Panel { AUDIO, SUBTITLES, OPTIONS, SUB_STYLE, SUB_SYNC, SUB_SEARCH, TOOLS, CHAPTERS, EPISODES, SLEEP, SOUND, PICTURE, BUTTONS }

internal val Panel.parent get() = when (this) {
    Panel.SUB_STYLE, Panel.SUB_SYNC, Panel.SUB_SEARCH -> Panel.SUBTITLES
    Panel.TOOLS -> Panel.OPTIONS
    Panel.CHAPTERS, Panel.EPISODES, Panel.SLEEP, Panel.SOUND, Panel.PICTURE, Panel.BUTTONS -> Panel.TOOLS
    else -> null
}

internal val Panel.floating: Boolean get() = this == Panel.SUB_STYLE || this == Panel.SUB_SYNC

internal val Ink = Color(0xFF09090B)

/** Where a panel lies: a card beside the picture, a sheet that comes up from the lower edge, or a card at the top. */
internal enum class PanelEdge { END, BOTTOM, TOP }

internal val LocalPanelEdge = staticCompositionLocalOf { PanelEdge.END }

/** Static brushes keep the film out of the compositing path for backdrop blur. */
private val GlassSheet = Brush.verticalGradient(listOf(Color(0xE52A2B34), Color(0xEA13141B)))
private val GlassRim = Brush.verticalGradient(listOf(Color(0x56FFFFFF), Color(0x1FFFFFFF)))
private val ControlFill = Brush.verticalGradient(listOf(Color(0xAD32333C), Color(0xB912131A)))

/** Inset the rim without shrinking the touch target or moving the remote's focus frame. */
@Composable
internal fun Modifier.controlGlass(inset: Dp = 3.dp, active: Boolean = false): Modifier {
    if (!LocalPlayerGlass.current) return this
    return drawWithCache {
        val pad = inset.toPx()
        val origin = Offset(pad, pad)
        val bounds = Size((size.width - 2 * pad).coerceAtLeast(0f), (size.height - 2 * pad).coerceAtLeast(0f))
        val radius = CornerRadius(bounds.minDimension / 2)
        val rim = Stroke(1.dp.toPx())
        onDrawBehind {
            drawRoundRect(ControlFill, origin, bounds, radius)
            if (active) drawRoundRect(Color(0x33FFFFFF), origin, bounds, radius)
            drawRoundRect(GlassRim, origin, bounds, radius, style = rim)
        }
    }
}

private val Sheet = Brush.verticalGradient(listOf(Color(0xFF212126), Color(0xFF17171A)))
private val Rim = Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x12FFFFFF)))
internal val Muted = Color(0xB3FFFFFF)

/** The size of a line's name: smaller over a film than on a page of its own. */
val LocalLineSize = staticCompositionLocalOf { 14.sp }

private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
/** Bitrate limit in Mbps (0 = original file) and its label. */
private val qualities = listOf(0 to null, 20 to "1080p", 8 to "720p", 3 to "480p")

/** How far a panel stays from the edges of the screen. */
@Composable
internal fun panelGap(): Dp = if (television()) 24.dp else 10.dp

/** The margin inside a panel. */
internal val PanelSide = 12.dp

/** A row that scrolls sideways runs on to the edges of its panel, [by] on each side, instead of being cut before them. */
internal fun Modifier.toTheEdges(by: Dp): Modifier = layout { row, room ->
    val width = room.maxWidth + by.roundToPx() * 2
    val placed = row.measure(room.copy(minWidth = width, maxWidth = width))
    layout(room.maxWidth, placed.height) { placed.place(-by.roundToPx(), 0) }
}

/** Every player panel has this one look: a card with round corners, a title row with an icon and a close button, a scrolling body and an optional footer. */
@Composable
internal fun GlassPanel(
    title: String,
    icon: ImageVector,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    scroll: Boolean = true,
    footer: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val edge = LocalPanelEdge.current
    val gap = panelGap()
    val around = when (edge) {
        PanelEdge.END -> Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)).padding(gap)
        PanelEdge.TOP -> Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).padding(gap)
        // Reaches down to the lower edge, under the system's own bar.
        PanelEdge.BOTTOM -> Modifier
    }
    val shape = if (edge == PanelEdge.BOTTOM) RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp) else RoundedCornerShape(24.dp)
    Column(
        modifier.then(around).clip(shape)
            .background(if (LocalPlayerGlass.current) GlassSheet else Sheet)
            .border(1.dp, if (LocalPlayerGlass.current) GlassRim else Rim, shape)
            // Taps inside the panel never reach the video underneath.
            .then(if (television()) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {})
            .then(if (edge == PanelEdge.BOTTOM) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)) else Modifier)
            .padding(top = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onClose, modifier = Modifier.tvFocus(initial = true).controlGlass(5.dp)) { Icon(PlayerIcons.Close, stringResource(R.string.player_close), tint = Muted, modifier = Modifier.size(20.dp)) }
        }
        // A remote starts at the first line, a list of choices moves it on to the one in use, and an empty panel leaves it on close.
        val lines = remember { FocusRequester() }
        if (television()) LaunchedEffect(lines) {
            withFrameNanos { }
            lines.requestFocus()
        }
        Column(
            // Beside the picture a card keeps its height, whatever is in it.
            Modifier.weight(1f, fill = edge == PanelEdge.END).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .focusRequester(lines).focusGroup().padding(horizontal = PanelSide).padding(bottom = if (footer == null) 14.dp else 6.dp),
            content = content,
        )
        if (footer != null) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x1AFFFFFF)))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, content = footer)
        }
    }
}

@Composable
internal fun PanelSection(title: String) {
    Text(title, color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 6.dp).semantics { heading() })
}

/** A sentence between the lines of a panel. */
@Composable
fun PanelNote(text: String, color: Color = Muted) = Text(text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = color, fontSize = 13.sp, lineHeight = 20.sp)

/** Choices side by side, in as many rows as they need. */
@kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Choices(content: @Composable () -> Unit) = FlowRow(Modifier.padding(horizontal = 8.dp)) { content() }

/** One of a few choices side by side; the chosen one is filled. The remote's ring keeps a gap, so it shows on that one too. */
@Composable
fun PanelChip(text: String, selected: Boolean, onClick: () -> Unit, badge: String? = null, initial: Boolean = false, font: FontFamily? = null) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val ink = if (selected) Ink else Color.White
    Row(
        Modifier.border(2.dp, if (focused && television()) Color.White else Color.Transparent, RoundedCornerShape(13.dp)).padding(4.dp)
            .heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(if (selected) Color.White else Color(0x1FFFFFFF))
            .tvFocus(initial = initial, ring = false).selectable(selected, touches, androidx.compose.foundation.LocalIndication.current, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = font, maxLines = 1)
        if (badge != null) {
            Spacer(Modifier.width(6.dp))
            Text(badge, color = ink.copy(alpha = 0.65f), fontSize = 12.sp)
        }
    }
}

/** An amount between two buttons. Tapping the amount goes back to the usual one where there is a way [onReset]. */
@Composable
fun Stepper(title: String, value: String, onLess: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier, less: Boolean = true, more: Boolean = true, onReset: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), color = Color.White, fontSize = LocalLineSize.current)
        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x1FFFFFFF)), verticalAlignment = Alignment.CenterVertically) {
            StepKey(PlayerIcons.Minus, stringResource(R.string.step_less, title), less, onLess)
            Text(
                value, Modifier.widthIn(min = 56.dp).then(if (onReset != null) Modifier.clip(RoundedCornerShape(8.dp)).tvFocus().clickable(role = Role.Button, onClick = onReset) else Modifier).padding(vertical = 10.dp),
                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1,
            )
            StepKey(PlayerIcons.Plus, stringResource(R.string.step_more, title), more, onMore)
        }
    }
}

@Composable
private fun StepKey(icon: ImageVector, label: String, ready: Boolean, onClick: () -> Unit) {
    // Stays under the remote at the end of its range, or the focus would jump away.
    Box(Modifier.size(48.dp).clip(CircleShape).tvFocus().clickable(role = Role.Button) { if (ready) onClick() }.semantics { contentDescription = label; if (!ready) disabled() }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White.copy(alpha = if (ready) 1f else 0.35f), modifier = Modifier.size(18.dp))
    }
}

/** What leads on from a panel, with its name beside the icon. */
@Composable
internal fun PanelAction(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).tvFocus().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** One line of a panel. first: a remote starts here; in a list of choices that is the choice in use. */
@Composable
internal fun PanelRow(
    title: String, detail: String?, selected: Boolean, onClick: () -> Unit, first: Boolean = selected, lead: ImageVector? = null, detailLines: Int = 1, trailing: (@Composable () -> Unit)? = null,
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0x1FFFFFFF) else Color.Transparent)
            .tvFocus(initial = first).clickable(onClick = onClick).semantics { if (selected) this.selected = true }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lead != null) Icon(lead, null, tint = Color.White, modifier = Modifier.padding(end = 12.dp).size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (selected) accent else Color.White, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) Text(detail, color = Muted, fontSize = 12.sp, lineHeight = 18.sp, maxLines = detailLines, overflow = TextOverflow.Ellipsis)
        }
        when {
            trailing != null -> trailing()
            selected -> Icon(PlayerIcons.Check, null, tint = accent, modifier = Modifier.size(20.dp))
        }
    }
}

/** A tool at the foot of a panel, with its name below it. on: it is changing something right now. */
@Composable
internal fun RowScope.ToolButton(icon: ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
            .then(if (LocalPlayerGlass.current) Modifier.controlGlass(active = on)
                else Modifier.background(if (on) Color(0x1FFFFFFF) else Color.Transparent)).tvFocus().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        Text(label, Modifier.padding(top = 3.dp), color = if (on) Color.White else Muted, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SwitchLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).tvFocus().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), color = Color.White, fontSize = LocalLineSize.current)
        Switch(checked = checked, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary))
    }
}

// ---- Audio ----

/** A sound track as the panel lists it. */
internal class Sound(val name: String, val detail: String?, val channels: String?, val language: String?, val selected: Boolean, val pick: () -> Unit)

/** The sound tracks, how loud they are at most, and which language comes first from now on. */
@Composable
internal fun AudioPanel(
    tracks: List<Sound>, preferred: String, boost: Int, onPick: (Sound) -> Unit, onPrefer: (String) -> Unit, onBoost: (Int) -> Unit, onSound: () -> Unit, onClose: () -> Unit, modifier: Modifier,
) {
    GlassPanel(
        stringResource(R.string.player_audio), PlayerIcons.Audio, onClose, modifier,
        footer = { PanelAction(PlayerIcons.Options, stringResource(R.string.sound_more), onSound) },
    ) {
        if (tracks.isEmpty()) PanelNote(stringResource(R.string.sound_none))
        tracks.forEach { t ->
            PanelRow(t.name, t.detail, t.selected, onClick = { onPick(t) }, trailing = {
                if (t.channels != null) Badge(t.channels)
                if (t.selected) Icon(PlayerIcons.Check, null, tint = Color.White, modifier = Modifier.padding(start = 10.dp).size(20.dp))
            })
        }
        val used = tracks.firstOrNull { it.selected }?.language
        val name = Languages.displayName(used)
        if (used != null && name != null) SwitchLine(stringResource(R.string.sound_prefer, name), Languages.same(preferred, used)) { on -> onPrefer(if (on) Languages.searchCode(used) ?: used else "") }
        Stepper(stringResource(R.string.player_boost), "$boost%", { onBoost((boost - 10).coerceAtLeast(100)) }, { onBoost((boost + 10).coerceAtMost(300)) }, less = boost > 100, more = boost < 300, onReset = { onBoost(100) })
    }
}

@Composable
private fun Badge(text: String) = Text(
    text, Modifier.border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
)

@OptIn(UnstableApi::class)
internal fun Player.sounds(): List<Sound> = currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { g ->
    (0 until g.length).filter(g::isTrackSupported).map { i ->
        val f = g.getTrackFormat(i)
        val language = Languages.displayName(f.language)
        Sound(
            language ?: f.label ?: "#${i + 1}", listOfNotNull(f.label.takeIf { language != null && !it.equals(language, true) }, SoundNames.codec(f.sampleMimeType, f.codecs)).joinToString(" · ").ifEmpty { null },
            SoundNames.channels(f.channelCount), f.language?.takeIf { language != null }, g.isTrackSelected(i),
        ) { trackSelectionParameters = trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build() }
    }
}

internal fun PlaybackEngine.sounds(): List<Sound> = tracks().filter { it.type == TrackType.AUDIO }.map { t ->
    val language = Languages.displayName(t.language)
    Sound(language ?: t.title, listOfNotNull(t.title.takeIf { language != null && !it.equals(language, true) }, SoundNames.codec(t.codec, null)).joinToString(" · ").ifEmpty { null }, null, t.language?.takeIf { language != null }, t.selected) {
        selectTrack(TrackType.AUDIO, t.id)
    }
}

/** The sound track in use, "English 5.1"; null while nothing plays. */
@OptIn(UnstableApi::class)
internal fun Player.currentSound(): String? {
    val group = currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
    val f = (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) ?: return null
    val channels = when (f.channelCount) { 6 -> "5.1"; 8 -> "7.1"; else -> null }
    return listOfNotNull(Languages.displayName(f.language) ?: f.label, channels).joinToString(" ").ifEmpty { null }
}

/** The names that stand on the box of a film, for what the file calls them. */
internal object SoundNames {
    fun channels(count: Int): String? = when (count) {
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        8 -> "7.1"
        in 3..32 -> "${count}ch"
        else -> null
    }

    fun codec(mime: String?, codecs: String?): String? {
        val raw = (mime?.substringAfter('/') ?: codecs)?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
        return when {
            "joc" in raw -> "Dolby Atmos"
            "truehd" in raw || "true-hd" in raw -> "Dolby TrueHD"
            "eac3" in raw || raw == "ec-3" -> "Dolby Digital Plus"
            "ac3" in raw || raw == "ac-3" -> "Dolby Digital"
            "dts" in raw && "hd" in raw -> "DTS-HD"
            "dts" in raw || raw == "dca" -> "DTS"
            "mp4a" in raw || "aac" in raw -> "AAC"
            raw == "mpeg" -> "MP3"
            else -> raw.uppercase(Locale.ROOT)
        }
    }
}

// ---- Subtitles ----

@Composable
internal fun SubtitlesPanel(
    state: PlayerUiState,
    onSelect: (String?) -> Unit,
    onTool: (Panel) -> Unit,
    onAddFile: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val preferred = state.subtitleLanguage
    val groups = remember(state.subtitles, preferred) { SubtitleChoice.groups(state.subtitles, preferred) }
    val selected = state.subtitles.firstOrNull { it.key == state.subtitleKey }
    var language by remember(state.subtitleKey) {
        mutableStateOf(selected?.let { Languages.normalize(it.language) ?: UNKNOWN } ?: groups.firstOrNull()?.first ?: UNKNOWN)
    }
    val other = stringResource(R.string.player_unknown_language)
    GlassPanel(
        stringResource(R.string.player_subtitles), PlayerIcons.Captions, onClose, modifier,
        footer = {
            ToolButton(PlayerIcons.Style, stringResource(R.string.sub_tool_style)) { onTool(Panel.SUB_STYLE) }
            ToolButton(PlayerIcons.Timing, stringResource(R.string.sub_tool_sync), state.subtitleOffsetMs != 0L || state.subtitleStretch != 1.0) { onTool(Panel.SUB_SYNC) }
            ToolButton(PlayerIcons.Search, stringResource(R.string.sub_tool_search)) { onTool(Panel.SUB_SEARCH) }
            ToolButton(PlayerIcons.AddFile, stringResource(R.string.sub_tool_file), onClick = onAddFile)
        },
    ) {
        // Languages first, then the subtitles of the chosen language.
        Row(Modifier.toTheEdges(PanelSide).horizontalScroll(rememberScrollState()).padding(horizontal = PanelSide, vertical = 6.dp)) {
            groups.forEach { (lang, list) ->
                val key = lang ?: UNKNOWN
                PanelChip(
                    Languages.displayName(lang) ?: other,
                    selected = language == key,
                    onClick = { language = key },
                    badge = list.size.toString(),
                )
            }
        }
        if (groups.isEmpty()) PanelNote(stringResource(R.string.player_sub_none))
        PanelRow(stringResource(R.string.player_off), null, state.subtitleKey == null, onClick = { onSelect(null) })
        val shown = groups.firstOrNull { (it.first ?: UNKNOWN) == language }?.second.orEmpty()
        shown.forEach { o ->
            val isSelected = o.key == state.subtitleKey
            PanelRow(
                o.label,
                subtitleTags(o),
                isSelected,
                onClick = { onSelect(o.key) },
                trailing = if (isSelected && state.subtitleLoading) ({ CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary) }) else null,
            )
        }
        if (state.subtitleFailed) PanelNote(stringResource(R.string.player_sub_failed), MaterialTheme.colorScheme.error)
    }
}

private const val UNKNOWN = "?"

@Composable
private fun subtitleTags(o: SubtitleOption): String = listOfNotNull(
    stringResource(R.string.tag_forced).takeIf { o.forced },
    stringResource(R.string.tag_sdh).takeIf { o.hearingImpaired },
    stringResource(R.string.tag_default).takeIf { o.isDefault },
    stringResource(R.string.tag_external).takeIf { o.external },
    stringResource(R.string.tag_image).takeIf { o.imageOrdinal != null },
    o.codec?.uppercase(),
).joinToString(" · ")

/** How the subtitles look. They stay in sight beside or below it, so each change shows at once. */
@Composable
internal fun SubtitleStylePanel(s: PlayerSettings, onChange: ((PlayerSettings) -> PlayerSettings) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    GlassPanel(stringResource(R.string.player_sub_style), PlayerIcons.Style, onBack, modifier) { SubtitleStyleEditor(s, onChange, Modifier.padding(top = 4.dp), takesFocus = true, edge = PanelSide) }
}

/** Brings the subtitles in time with the voices, by itself or by hand, while the video keeps playing. */
@Composable
internal fun SubtitleSyncPanel(state: PlayerUiState, positionMs: () -> Long, onAuto: () -> Unit, onShift: (Long) -> Unit, onReset: () -> Unit, onBack: () -> Unit, modifier: Modifier) {
    val image = state.subtitles.firstOrNull { it.key == state.subtitleKey }?.imageOrdinal != null
    GlassPanel(stringResource(R.string.player_sub_sync), PlayerIcons.Timing, onBack, modifier, scroll = false) {
        if (image || state.subtitleKey == null) {
            PanelNote(stringResource(if (image) R.string.player_sub_sync_image else R.string.sub_sync_none))
            return@GlassPanel
        }
        // Where the subtitles run at another speed than the film, they are moved by more and more. What counts is this moment.
        val moved = remember(state.subtitleOffsetMs, state.subtitleStretch) { positionMs().let { it - SubtitleTiming.within(it, state.subtitleOffsetMs, state.subtitleStretch) } }
        val fits = state.subtitleOffsetMs == 0L && state.subtitleStretch == 1.0
        PanelRow(
            stringResource(R.string.sub_sync_auto),
            when (state.sync) {
                Sync.NONE -> stringResource(R.string.sub_sync_auto_hint)
                Sync.LISTENING -> stringResource(R.string.sub_sync_listening, (state.syncHeard * 100).roundToInt().toString())
                Sync.MOVED -> stringResource(R.string.sub_sync_moved)
                Sync.RIGHT -> stringResource(R.string.sub_sync_right)
                Sync.UNSURE -> stringResource(R.string.sub_sync_unsure)
            },
            selected = false, onClick = onAuto, first = true, lead = PlayerIcons.Listen, detailLines = 2,
            trailing = if (state.sync == Sync.LISTENING) ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary) }) else null,
        )
        // A number keeps its sign in front in every language.
        val figures = TextStyle(textDirection = TextDirection.Ltr, fontFeatureSettings = "tnum")
        val word = stringResource(if (moved == 0L) R.string.sub_on_time else if (moved < 0) R.string.player_sub_earlier else R.string.player_sub_later)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
            // "−12.35 s" does not fit between the buttons of a narrow phone: there it stands above them.
            if (maxWidth >= STEPS_WIDTH + MOVED_WIDTH * LocalDensity.current.fontScale) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    STEPS.take(2).forEach { (ms, text) -> StepButton(text, figures, Modifier.width(56.dp)) { onShift(ms) } }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Moved(moved, figures)
                        Text(word, color = Muted, fontSize = 12.sp, lineHeight = 18.sp, maxLines = 1)
                    }
                    STEPS.drop(2).forEach { (ms, text) -> StepButton(text, figures, Modifier.width(56.dp)) { onShift(ms) } }
                }
            } else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Moved(moved, figures, Modifier.alignByBaseline())
                    Text(word, color = Muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, modifier = Modifier.alignByBaseline())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    STEPS.forEach { (ms, text) -> StepButton(text, figures, Modifier.weight(1f)) { onShift(ms) } }
                }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.player_sub_sync_note), color = Muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
            if (!fits) PanelAction(PlayerIcons.Reset, stringResource(R.string.player_sub_reset), onReset)
        }
    }
}

/** Tells that the subtitles were moved without anybody asking for it. */
@Composable
internal fun SyncNotice(modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color(0xCC101014)).padding(horizontal = 16.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(PlayerIcons.Timing, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.sub_sync_notice), color = Color.White, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

private val STEPS = listOf(-500L to "−0.5", -100L to "−0.1", 100L to "+0.1", 500L to "+0.5")

/** Four buttons of 56 with a gap beside each, and the longest number between them. */
private val STEPS_WIDTH = 256.dp
private val MOVED_WIDTH = 88.dp

@Composable
private fun Moved(ms: Long, style: TextStyle, modifier: Modifier = Modifier) =
    Text(SubtitleTiming.formatOffset(ms), color = Color.White, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = style, modifier = modifier)

@Composable
private fun StepButton(text: String, style: TextStyle, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x1FFFFFFF)).tvFocus().clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "$text s" },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = style) }
}

/** The server's subtitle providers, searched by language. */
@Composable
internal fun SubtitleSearchPanel(state: PlayerUiState, onSearch: (String) -> Unit, onAdd: (RemoteSubtitle) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    val search = state.search
    val languages = remember(state.subtitleLanguage, state.subtitles) {
        (listOf(state.subtitleLanguage, Locale.getDefault().language, "ara", "eng") + state.subtitles.map { it.language.orEmpty() })
            .mapNotNull { Languages.searchCode(it) }.distinct().take(8)
    }
    LaunchedEffect(Unit) { if (!search.searched && !search.loading) languages.firstOrNull()?.let(onSearch) }
    GlassPanel(stringResource(R.string.player_sub_search), PlayerIcons.Search, onBack, modifier) {
        PanelSection(stringResource(R.string.player_search_language))
        Choices {
            languages.forEach { code ->
                PanelChip(Languages.displayName(code) ?: code, Languages.same(search.language, code), onClick = { onSearch(code) })
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            search.loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.5.dp)
            }
            search.failed && search.results.isEmpty() -> PanelNote(stringResource(R.string.player_search_failed), MaterialTheme.colorScheme.error)
            search.searched && search.results.isEmpty() -> PanelNote(stringResource(R.string.player_search_empty))
        }
        search.results.forEach { r ->
            val adding = search.adding == r.id
            PanelRow(
                r.name,
                listOfNotNull(
                    r.provider,
                    r.format?.uppercase(),
                    r.downloads?.let { stringResource(R.string.player_search_downloads, it) },
                    stringResource(R.string.tag_sdh).takeIf { r.hearingImpaired },
                ).joinToString(" · "),
                selected = false,
                onClick = { onAdd(r) },
                trailing = {
                    if (adding) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    else Icon(PlayerIcons.Download, null, tint = Muted, modifier = Modifier.size(20.dp))
                },
            )
        }
        if (search.failed && search.results.isNotEmpty()) PanelNote(stringResource(R.string.player_sub_failed), MaterialTheme.colorScheme.error)
    }
}

// ---- Options ----

@OptIn(UnstableApi::class)
@Composable
internal fun OptionsPanel(
    player: Player,
    vm: PlayerViewModel,
    s: PlayerSettings,
    resize: Int,
    showStats: Boolean,
    externalUrl: String?,
    onResize: (Int) -> Unit,
    onStats: (Boolean) -> Unit,
    onExternal: (String) -> Unit,
    onHandOver: (() -> Unit)?,
    onGather: (() -> Unit)?,
    company: Company?,
    onTools: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    GlassPanel(stringResource(R.string.player_options), PlayerIcons.Options, onClose, modifier) {
        PanelRow(stringResource(R.string.tools_tools), stringResource(R.string.player_engine_active, if (vm.mpv == null) "ExoPlayer" else "MPV"), false, onTools)
        if (onGather != null) PanelRow(stringResource(R.string.player_together), company?.name, false, onClick = onGather)
        if (company == null) {
            PanelSection(stringResource(R.string.player_speed))
            Choices {
                var speed by remember { mutableStateOf(player.playbackParameters.speed) }
                speeds.forEach { v -> PanelChip("${v}×", speed == v, onClick = { player.setPlaybackSpeed(v); speed = v }) }
            }
        }
        PanelSection(stringResource(R.string.player_quality))
        Choices {
            qualities.forEach { (mbps, label) ->
                PanelChip(label ?: stringResource(R.string.player_quality_original), s.maxBitrateMbps == mbps, onClick = { vm.setQuality(mbps) })
            }
        }
        PanelSection(stringResource(R.string.player_display))
        Choices {
            PanelChip(stringResource(R.string.player_fit), resize == AspectRatioFrameLayout.RESIZE_MODE_FIT, onClick = { onResize(AspectRatioFrameLayout.RESIZE_MODE_FIT) })
            PanelChip(stringResource(R.string.player_fill), resize == AspectRatioFrameLayout.RESIZE_MODE_ZOOM, onClick = { onResize(AspectRatioFrameLayout.RESIZE_MODE_ZOOM) })
            PanelChip(stringResource(R.string.player_stretch), resize == AspectRatioFrameLayout.RESIZE_MODE_FILL, onClick = { onResize(AspectRatioFrameLayout.RESIZE_MODE_FILL) })
        }
        Spacer(Modifier.height(8.dp))
        SwitchLine(stringResource(R.string.player_stats), showStats, onStats)
        if (onHandOver != null) PanelRow(stringResource(R.string.player_elsewhere), null, false, onClick = onHandOver)
        if (externalUrl != null) {
            PanelRow(stringResource(R.string.player_external), null, false, onClick = { onExternal(externalUrl) }, trailing = {
                Icon(PlayerIcons.External, null, tint = Muted, modifier = Modifier.size(20.dp))
            })
        }
    }
}

/** A question in the middle, on the same ground as the panels. */
@Composable
internal fun GlassDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, dismiss: String?, onDismiss: () -> Unit, modifier: Modifier) {
    Column(
        modifier.widthIn(max = 388.dp).padding(horizontal = 24.dp).clip(RoundedCornerShape(24.dp)).background(Sheet).border(1.dp, Rim, RoundedCornerShape(24.dp)).padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 16.dp),
    ) {
        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(text, color = Muted, fontSize = 14.sp, lineHeight = 22.sp)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)) {
            if (dismiss != null) PanelChip(dismiss, false, onDismiss)
            DialogKey(confirm, onConfirm)
        }
    }
}

/** What a question leads to. A remote starts on it. */
@Composable
private fun DialogKey(text: String, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    Box(
        Modifier.border(2.dp, if (focused && television()) Color.White else Color.Transparent, RoundedCornerShape(13.dp)).padding(4.dp).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)
            .tvFocus(initial = true, ring = false).clickable(touches, androidx.compose.foundation.LocalIndication.current, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}
