package com.medram.aurelplayer.player

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.FlowRow
import android.content.Context
import android.graphics.Color as AColor
import android.graphics.Typeface
import android.util.TypedValue
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.medram.aurelplayer.core.Face
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.SubtitleEdge

/**
 * Draws the subtitles of [view] as [s] says. Their size is a share of [shortSide], the same held upright and sideways, and
 * the file's own font sizes are ignored so a subtitle never shows oversized.
 */
@OptIn(UnstableApi::class)
internal fun applySubtitleStyle(view: SubtitleView, s: PlayerSettings, shortSide: Int = shortSide(view.context)) {
    view.setApplyEmbeddedStyles(true)
    view.setStyle(
        CaptionStyleCompat(
            s.subtitleColor.toInt(),
            if (s.subtitleBackground) AColor.argb(s.subtitleBoxPercent * 255 / 100, 0, 0, 0) else AColor.TRANSPARENT,
            AColor.TRANSPARENT,
            when {
                s.subtitleBackground || s.subtitleEdge == SubtitleEdge.NONE -> CaptionStyleCompat.EDGE_TYPE_NONE
                s.subtitleEdge == SubtitleEdge.SHADOW -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                else -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
            },
            AColor.BLACK,
            s.subtitleFace.typeface(view.context).let { if (s.subtitleBold) Typeface.create(it, Typeface.BOLD) else it },
        ),
    )
    view.setApplyEmbeddedFontSizes(false)
    view.setFixedTextSize(TypedValue.COMPLEX_UNIT_PX, letters(shortSide, s))
    view.setBottomPaddingFraction(s.subtitleBottomPercent / 100f)
}

private fun shortSide(ctx: Context): Int = ctx.resources.displayMetrics.let { minOf(it.widthPixels, it.heightPixels) }

@OptIn(UnstableApi::class)
private fun letters(shortSide: Int, s: PlayerSettings): Float = shortSide * SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * s.subtitleSize

/** How high one line of the subtitles is, in pixels. */
internal fun subtitleLine(ctx: Context, s: PlayerSettings): Float = letters(shortSide(ctx), s) * SubtitlePlace.LINE

internal fun sampleCue(text: String): Cue = Cue.Builder().setText(SubtitleText.fromTheRight(listOf(text)).single()).build()

/** How much of the screen a sample shows, from its lower edge up: the whole of it would leave the words too small to judge. */
private const val SAMPLE_PART = 0.6f

/** A line of subtitles where the player would draw it, on the lower part of a screen. */
@OptIn(UnstableApi::class)
@Composable
fun SubtitleSample(s: PlayerSettings, modifier: Modifier = Modifier) {
    val text = stringResource(R.string.sub_sample)
    BoxWithConstraints(modifier) {
        val height = with(LocalDensity.current) { maxHeight.roundToPx() }
        AndroidView({ SubtitleView(it) }, Modifier.matchParentSize(), update = {
            applySubtitleStyle(it, s, (height / SAMPLE_PART).toInt())
            it.setBottomPaddingFraction(s.subtitleBottomPercent / 100f / SAMPLE_PART)
            it.setCues(listOf(sampleCue(text)))
        })
    }
}

/** A whole style in one tap; size and place stay as they are. */
internal enum class SubtitlePreset(val title: Int, val color: Long, val edge: SubtitleEdge, val box: Int?, val bold: Boolean) {
    CLEAR(R.string.sub_preset_clear, 0xFFFFFFFF, SubtitleEdge.OUTLINE, null, false),
    CINEMA(R.string.sub_preset_cinema, 0xFFFFE26A, SubtitleEdge.SHADOW, null, false),
    STRONG(R.string.sub_preset_strong, 0xFFFFFFFF, SubtitleEdge.OUTLINE, null, true),
    BOXED(R.string.sub_preset_boxed, 0xFFFFFFFF, SubtitleEdge.NONE, 80, false);

    fun on(s: PlayerSettings) = s.copy(subtitleColor = color, subtitleEdge = edge, subtitleBackground = box != null, subtitleBoxPercent = box ?: s.subtitleBoxPercent, subtitleBold = bold)
}

private val colors = listOf(
    0xFFFFFFFF to R.string.color_white, 0xFFFFE26A to R.string.color_yellow, 0xFF7FE3FF to R.string.color_blue, 0xFF6EE7A8 to R.string.color_green, 0xFFC4B5FF to R.string.color_violet,
)
private val boxes = listOf(0, 25, 50, 65, 80, 100)

/** Everything about how subtitles look, in the player and in the settings alike. takesFocus: a remote starts at the style in use. edge: the margin around it, which the fonts scroll into. */
@Composable
fun SubtitleStyleEditor(s: PlayerSettings, onChange: ((PlayerSettings) -> PlayerSettings) -> Unit, modifier: Modifier = Modifier, takesFocus: Boolean = false, edge: Dp = 0.dp) {
    val start = remember { SubtitlePreset.entries.firstOrNull { it.on(s) == s } ?: SubtitlePreset.CLEAR }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().widthIn(max = 560.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtitlePreset.entries.forEach { p -> PresetTile(p, p.on(s) == s, takesFocus && p == start, Modifier.weight(1f)) { onChange(p::on) } }
        }
        BoxWithConstraints(Modifier.padding(top = 8.dp)) {
            val wide = maxWidth >= 600.dp
            val size: @Composable (Modifier) -> Unit = { m ->
                val now = Math.round(s.subtitleSize * 10)
                fun set(tenths: Int) = onChange { it.copy(subtitleSize = tenths.coerceIn(6, 20) / 10f) }
                Stepper(stringResource(R.string.player_subtitle_size), "${now * 10}%", { set(now - 1) }, { set(now + 1) }, m, less = now > 6, more = now < 20, onReset = { set(10) })
            }
            val place: @Composable (Modifier) -> Unit = { m ->
                fun set(v: Int) = onChange { it.copy(subtitleBottomPercent = v.coerceIn(0, 40)) }
                Stepper(stringResource(R.string.player_subtitle_position), "${s.subtitleBottomPercent}%", { set(s.subtitleBottomPercent - 2) }, { set(s.subtitleBottomPercent + 2) }, m, less = s.subtitleBottomPercent > 0, more = s.subtitleBottomPercent < 40, onReset = { set(8) })
            }
            val box: @Composable (Modifier) -> Unit = { m ->
                val at = if (!s.subtitleBackground) 0 else boxes.indices.minBy { kotlin.math.abs(boxes[it] - s.subtitleBoxPercent) }
                fun set(i: Int) = onChange { it.copy(subtitleBackground = i > 0, subtitleBoxPercent = if (i > 0) boxes[i] else it.subtitleBoxPercent) }
                Stepper(stringResource(R.string.player_subtitle_background), if (at == 0) stringResource(R.string.player_off) else "${boxes[at]}%", { set(at - 1) }, { set(at + 1) }, m, less = at > 0, more = at < boxes.lastIndex)
            }
            val face: @Composable () -> Unit = { FaceTiles(s.subtitleFace, edge) { f -> onChange { it.copy(subtitleFace = f) } } }
            val bold: @Composable (Modifier) -> Unit = { m -> Box(m) { SwitchLine(stringResource(R.string.sub_bold), s.subtitleBold) { v -> onChange { it.copy(subtitleBold = v) } } } }
            val color: @Composable () -> Unit = { Colors(s.subtitleColor) { c -> onChange { it.copy(subtitleColor = c) } } }
            Column {
                face()
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) { size(Modifier.weight(1f)); place(Modifier.weight(1f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) { box(Modifier.weight(1f)); bold(Modifier.weight(1f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f)) { color() }
                        if (!s.subtitleBackground) Row(Modifier.weight(1f)) { Edges(s, onChange) } else Box(Modifier.weight(1f))
                    }
                } else {
                    size(Modifier); place(Modifier); box(Modifier); bold(Modifier)
                    color()
                    if (!s.subtitleBackground) Edges(s, onChange)
                }
            }
        }
    }
}

@Composable
@kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun Colors(now: Long?, choices: List<Pair<Long, Int>> = colors, modifier: Modifier = Modifier, onPick: (Long) -> Unit) = FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    choices.forEach { (color, name) ->
        val touches = remember { MutableInteractionSource() }
        val focused by touches.collectIsFocusedAsState()
        val chosen = now == color
        val label = stringResource(name)
        Box(
            Modifier.size(48.dp).tvFocus(ring = false).selectable(chosen, touches, null, role = Role.RadioButton) { onPick(color) }.semantics { contentDescription = label }
                .padding(5.dp).border(2.dp, if (focused) Color.White else if (chosen) Color.White.copy(alpha = 0.55f) else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(Color(color)).border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (chosen) Icon(PlayerIcons.Check, null, tint = if (Color(color).luminance() < 0.3f) Color.White else Color.Black, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
private fun Edges(s: PlayerSettings, onChange: ((PlayerSettings) -> PlayerSettings) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState())) {
    listOf(SubtitleEdge.OUTLINE to R.string.sub_edge_outline, SubtitleEdge.SHADOW to R.string.sub_edge_shadow, SubtitleEdge.NONE to R.string.sub_edge_none).forEach { (edge, name) ->
        PanelChip(stringResource(name), s.subtitleEdge == edge, { onChange { it.copy(subtitleEdge = edge) } })
    }
}

/** Every font under its own name, written with it in both scripts. */
@Composable
private fun FaceTiles(now: Face, edge: Dp, onPick: (Face) -> Unit) {
    val list = rememberLazyListState(Face.entries.indexOf(now).minus(1).coerceAtLeast(0))
    LazyRow(Modifier.toTheEdges(edge).padding(bottom = 6.dp), list, PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(Face.entries) { f ->
            val touches = remember { MutableInteractionSource() }
            val focused by touches.collectIsFocusedAsState()
            val chosen = f == now
            Column(
                Modifier.tvFocus(ring = false).selectable(chosen, touches, null, role = Role.RadioButton) { onPick(f) }
                    .border(2.dp, if (focused) Color.White else if (chosen) Color.White.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(12.dp)).padding(4.dp)
                    .widthIn(min = 88.dp).height(56.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.07f)).padding(horizontal = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                val ink = if (chosen || focused) Color.White else Color.White.copy(alpha = 0.82f)
                Text(f.arabic, color = ink, maxLines = 1, style = TextStyle(fontFamily = f.family, fontSize = 18.sp, lineHeight = 25.sp))
                Text(f.latin, color = ink, maxLines = 1, style = TextStyle(fontFamily = f.family, fontSize = 13.sp, lineHeight = 18.sp))
            }
        }
    }
}

private val scene = Brush.linearGradient(listOf(Color(0xFF6D7F92), Color(0xFF39424F), Color(0xFF8A7256)))

@Composable
private fun PresetTile(p: SubtitlePreset, chosen: Boolean, first: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    Column(modifier.tvFocus(initial = first, ring = false).selectable(chosen, touches, null, role = Role.RadioButton, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.border(2.dp, if (focused) Color.White else if (chosen) Color.White.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(12.dp)).padding(4.dp)
                .fillMaxWidth().height(50.dp).clip(RoundedCornerShape(8.dp)).background(scene),
            contentAlignment = Alignment.Center,
        ) {
            val shadow = when (p.edge) {
                SubtitleEdge.OUTLINE -> Shadow(Color.Black, Offset.Zero, 6f)
                SubtitleEdge.SHADOW -> Shadow(Color.Black, Offset(3f, 3f), 4f)
                SubtitleEdge.NONE -> null
            }
            Text(
                stringResource(R.string.sub_preset_letters), Modifier.background(Color.Black.copy(alpha = (p.box ?: 0) / 100f)).padding(horizontal = 6.dp),
                style = TextStyle(color = Color(p.color), fontSize = 18.sp, fontWeight = if (p.bold) FontWeight.Bold else FontWeight.Normal, shadow = shadow),
            )
        }
        Text(stringResource(p.title), Modifier.padding(top = 2.dp), color = if (chosen || focused) Color.White else Muted, fontSize = 13.sp, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}
