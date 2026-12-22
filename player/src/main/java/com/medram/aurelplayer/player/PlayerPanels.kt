package com.medram.aurelplayer.player

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.RemoteSubtitle
import java.util.Locale

/** The player's popups. Side panels list choices; the subtitle tools float at the top so the picture stays visible. */
internal enum class Panel { AUDIO, SUBTITLES, OPTIONS, SUB_STYLE, SUB_SYNC, SUB_SEARCH, TOOLS, CHAPTERS, EPISODES, SLEEP, SOUND, PICTURE, BUTTONS }

internal val Panel.parent get() = when (this) {
    Panel.SUB_STYLE, Panel.SUB_SYNC, Panel.SUB_SEARCH -> Panel.SUBTITLES
    Panel.TOOLS -> Panel.OPTIONS
    Panel.CHAPTERS, Panel.EPISODES, Panel.SLEEP, Panel.SOUND, Panel.PICTURE, Panel.BUTTONS -> Panel.TOOLS
    else -> null
}

internal val Panel.floating: Boolean get() = this == Panel.SUB_STYLE || this == Panel.SUB_SYNC

private val Ink = Color(0xFF09090B)

/** Which screen edge a panel is attached to: it fades into the video from the opposite side. */
internal enum class PanelEdge { END, BOTTOM, TOP }

internal val LocalPanelEdge = staticCompositionLocalOf { PanelEdge.END }

private val FadeSize = 44.dp
private val Muted = Color(0xB3FFFFFF)

private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
/** Bitrate limit in Mbps (0 = original file) and its label. */
private val qualities = listOf(0 to null, 20 to "1080p", 8 to "720p", 3 to "480p")
private val subtitleColors = listOf(0xFFFFFFFF, 0xFFFFEB3B, 0xFF9D88FF, 0xFF34D399, 0xFF5DD8FF)

/**
 * Every player panel has this one look: a sheet attached to a screen edge that fades into the video (no frame, no
 * floating box), a title row with an icon and a close button, a scrolling body and an optional footer.
 */
@Composable
internal fun GlassPanel(
    title: String,
    icon: ImageVector,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    alpha: Float = 0.9f,
    scroll: Boolean = true,
    footer: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val edge = LocalPanelEdge.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val solid = Ink.copy(alpha = alpha)
    val clear = Ink.copy(alpha = 0f)
    val fill = remember(edge, rtl, alpha) {
        when (edge) {
            PanelEdge.END -> if (rtl) {
                Brush.horizontalGradient(0f to solid, 0.86f to solid, 1f to clear)
            } else {
                Brush.horizontalGradient(0f to clear, 0.14f to solid, 1f to solid)
            }
            PanelEdge.BOTTOM -> Brush.verticalGradient(0f to clear, 0.1f to solid, 1f to solid)
            PanelEdge.TOP -> Brush.verticalGradient(0f to solid, 0.86f to solid, 1f to clear)
        }
    }
    val insets = when (edge) {
        PanelEdge.END -> WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
        PanelEdge.BOTTOM -> WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        PanelEdge.TOP -> WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    }
    Column(
        modifier
            .background(fill)
            // Taps inside the panel never reach the video underneath.
            .then(if (television()) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {})
            .windowInsetsPadding(insets)
            .padding(if (television()) 24.dp else 0.dp)
            .padding(
                start = if (edge == PanelEdge.END) FadeSize else 0.dp,
                top = if (edge == PanelEdge.BOTTOM) FadeSize else 4.dp,
                bottom = if (edge == PanelEdge.TOP) FadeSize else 0.dp,
            ),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onClose, modifier = Modifier.tvFocus(initial = true)) { Icon(PlayerIcons.Close, stringResource(R.string.player_close), tint = Muted, modifier = Modifier.size(20.dp)) }
        }
        Column(
            Modifier.weight(1f, fill = false).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 16.dp).padding(bottom = if (footer == null) 16.dp else 4.dp),
            content = content,
        )
        if (footer != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, content = footer)
        }
    }
}

@Composable
internal fun PanelSection(title: String) {
    Text(title.uppercase(Locale.getDefault()), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
}

@Composable
internal fun PanelChip(text: String, selected: Boolean, onClick: () -> Unit, badge: String? = null) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp))
            .tvFocus().clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = if (selected) accent else Muted, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        if (badge != null) {
            Spacer(Modifier.width(4.dp))
            Text(badge, color = if (selected) accent.copy(alpha = 0.7f) else Color(0x80FFFFFF), fontSize = 11.sp)
        }
    }
}

@Composable
internal fun PanelRow(title: String, detail: String?, selected: Boolean, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(8.dp))
            .background(if (selected) Color(0x14FFFFFF) else Color.Transparent)
            // A remote lands on the choice in use, not on the close button.
            .tvFocus(initial = selected).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (selected) accent else Color.White, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) Text(detail, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            trailing != null -> trailing()
            selected -> Icon(PlayerIcons.Check, null, tint = accent, modifier = Modifier.size(20.dp))
        }
    }
}

/** An icon-only tool button; its name is read out and shown nowhere else. */
@Composable
internal fun ToolButton(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    IconButton(onClick = onClick, modifier = Modifier.size(52.dp).tvFocus().semantics { contentDescription = label }) {
        Icon(icon, null, tint = if (active) accent else Color.White, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun SwitchLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tvFocus().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary))
    }
}

// ---- Audio ----

@OptIn(UnstableApi::class)
@Composable
internal fun AudioPanel(player: Player, onClose: () -> Unit, modifier: Modifier) {
    var tick by remember { mutableIntStateOf(0) }
    val tracks = remember(tick) { player.currentTracks }
    GlassPanel(stringResource(R.string.player_audio), PlayerIcons.Audio, onClose, modifier) {
        val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (groups.isEmpty()) Text("—", color = Muted)
        groups.forEach { g ->
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                PanelRow(audioLabel(f, i), audioDetail(f), g.isTrackSelected(i), onClick = {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                    tick++
                })
            }
        }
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

@OptIn(UnstableApi::class)
private fun audioLabel(f: Format, i: Int): String =
    f.label ?: Languages.displayName(f.language) ?: "#${i + 1}"

@OptIn(UnstableApi::class)
private fun audioDetail(f: Format): String {
    val ch = when (f.channelCount) {
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        8 -> "7.1"
        in 3..32 -> "${f.channelCount}ch"
        else -> null
    }
    val codec = (f.codecs ?: f.sampleMimeType?.substringAfter('/'))?.uppercase()
    return listOfNotNull(Languages.displayName(f.language).takeIf { f.label != null }, ch, codec).joinToString(" · ")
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
    val preferred = state.settings.subtitleLanguage
    val groups = remember(state.subtitles, preferred) { SubtitleChoice.groups(state.subtitles, preferred) }
    val selected = state.subtitles.firstOrNull { it.key == state.subtitleKey }
    var language by remember(state.subtitleKey) {
        mutableStateOf(selected?.let { Languages.normalize(it.language) ?: UNKNOWN } ?: groups.firstOrNull()?.first ?: UNKNOWN)
    }
    val other = stringResource(R.string.player_unknown_language)
    GlassPanel(
        stringResource(R.string.player_subtitles), PlayerIcons.Captions, onClose, modifier,
        footer = {
            ToolButton(PlayerIcons.Timing, stringResource(R.string.player_sub_sync), state.subtitleOffsetMs != 0L) { onTool(Panel.SUB_SYNC) }
            ToolButton(PlayerIcons.Style, stringResource(R.string.player_sub_style)) { onTool(Panel.SUB_STYLE) }
            ToolButton(PlayerIcons.Search, stringResource(R.string.player_sub_search)) { onTool(Panel.SUB_SEARCH) }
            ToolButton(PlayerIcons.AddFile, stringResource(R.string.player_add_subtitle_file), onClick = onAddFile)
        },
    ) {
        // Languages first, then the subtitles of the chosen language.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        if (groups.isEmpty()) {
            Text(stringResource(R.string.player_sub_none), color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
        }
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
        if (state.subtitleFailed) Text(stringResource(R.string.player_sub_failed), color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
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

/** Size, height, colour and box: a light panel at the top, so the subtitle below shows each change at once. */
@Composable
internal fun SubtitleStylePanel(s: PlayerSettings, onChange: ((PlayerSettings) -> PlayerSettings) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    GlassPanel(stringResource(R.string.player_sub_style), PlayerIcons.Style, onBack, modifier, alpha = 0.62f) {
        val slider = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = MaterialTheme.colorScheme.primary, inactiveTrackColor = Color(0x33FFFFFF))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.player_subtitle_size), color = Muted, fontSize = 13.sp, modifier = Modifier.width(96.dp))
            Slider(value = s.subtitleSize, onValueChange = { v -> onChange { it.copy(subtitleSize = v) } }, valueRange = 0.6f..2f, colors = slider, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.player_subtitle_position), color = Muted, fontSize = 13.sp, modifier = Modifier.width(96.dp))
            Slider(value = s.subtitleBottomPercent.toFloat(), onValueChange = { v -> onChange { it.copy(subtitleBottomPercent = v.toInt()) } }, valueRange = 0f..40f, colors = slider, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                subtitleColors.forEach { c ->
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                            .border(2.dp, if (s.subtitleColor == c) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                            .tvFocus().clickable { onChange { it.copy(subtitleColor = c) } },
                        contentAlignment = Alignment.Center,
                    ) { if (s.subtitleColor == c) Icon(PlayerIcons.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp)) }
                }
            }
        }
        SwitchLine(stringResource(R.string.player_subtitle_background), s.subtitleBackground) { v -> onChange { it.copy(subtitleBackground = v) } }
    }
}

/** Shifts the subtitles while the video keeps playing. */
@Composable
internal fun SubtitleSyncPanel(offsetMs: Long, image: Boolean, onShift: (Long) -> Unit, onReset: () -> Unit, onBack: () -> Unit, modifier: Modifier) {
    GlassPanel(stringResource(R.string.player_sub_sync), PlayerIcons.Timing, onBack, modifier, alpha = 0.6f, scroll = false) {
        if (image) {
            Text(stringResource(R.string.player_sub_sync_image), color = Muted, fontSize = 13.sp)
            return@GlassPanel
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepButton("−0.5", PlayerIcons.Minus) { onShift(-500) }
            StepButton("−0.1", PlayerIcons.Minus) { onShift(-100) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(SubtitleTiming.formatOffset(offsetMs), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(if (offsetMs < 0) R.string.player_sub_earlier else R.string.player_sub_later).takeIf { offsetMs != 0L } ?: " ",
                    color = MaterialTheme.colorScheme.primary, fontSize = 12.sp,
                )
            }
            StepButton("+0.1", PlayerIcons.Plus) { onShift(100) }
            StepButton("+0.5", PlayerIcons.Plus) { onShift(500) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.player_sub_sync_note), color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (offsetMs != 0L) {
                Row(
                    Modifier.clip(RoundedCornerShape(16.dp)).tvFocus().clickable(onClick = onReset).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(PlayerIcons.Reset, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.player_sub_reset), color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun StepButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).tvFocus().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics { contentDescription = "$text s" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** The server's subtitle providers, searched by language. */
@kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun SubtitleSearchPanel(state: PlayerUiState, onSearch: (String) -> Unit, onAdd: (RemoteSubtitle) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    val search = state.search
    val languages = remember(state.settings.subtitleLanguage, state.subtitles) {
        (listOf(state.settings.subtitleLanguage, Locale.getDefault().language, "ara", "eng") + state.subtitles.map { it.language.orEmpty() })
            .mapNotNull { Languages.searchCode(it) }.distinct().take(8)
    }
    LaunchedEffect(Unit) { if (!search.searched && !search.loading) languages.firstOrNull()?.let(onSearch) }
    GlassPanel(stringResource(R.string.player_sub_search), PlayerIcons.Search, onBack, modifier) {
        PanelSection(stringResource(R.string.player_search_language))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            languages.forEach { code ->
                PanelChip(Languages.displayName(code) ?: code, Languages.same(search.language, code), onClick = { onSearch(code) })
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            search.loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.5.dp)
            }
            search.failed && search.results.isEmpty() -> Text(stringResource(R.string.player_search_failed), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            search.searched && search.results.isEmpty() -> Text(stringResource(R.string.player_search_empty), color = Muted, fontSize = 13.sp)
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
        if (search.failed && search.results.isNotEmpty()) Text(stringResource(R.string.player_sub_failed), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
    }
}

// ---- Options ----

@kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var speed by remember { mutableStateOf(player.playbackParameters.speed) }
                speeds.forEach { v -> PanelChip("${v}×", speed == v, onClick = { player.setPlaybackSpeed(v); speed = v }) }
            }
        }
        PanelSection(stringResource(R.string.player_quality))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            qualities.forEach { (mbps, label) ->
                PanelChip(label ?: stringResource(R.string.player_quality_original), s.maxBitrateMbps == mbps, onClick = { vm.setQuality(mbps) })
            }
        }
        PanelSection(stringResource(R.string.player_display))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

/** A centred question in the same glass as the panels. */
@Composable
internal fun GlassDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, dismiss: String?, onDismiss: () -> Unit, modifier: Modifier) {
    Column(
        modifier.widthIn(max = 340.dp).padding(horizontal = 24.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF141417)).padding(22.dp),
    ) {
        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(text, color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            if (dismiss != null) {
                Text(dismiss, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).tvFocus().clickable(onClick = onDismiss).padding(horizontal = 12.dp, vertical = 10.dp))
            }
            Text(confirm, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).tvFocus(initial = true).clickable(onClick = onConfirm).padding(horizontal = 12.dp, vertical = 10.dp))
        }
    }
}
