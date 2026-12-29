package com.medram.aurelplayer.ui.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts.TitleDesign
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.DesignOption
import com.medram.aurelplayer.player.Pick
import com.medram.aurelplayer.player.SwitchLine
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.LocalFootBack
import com.medram.aurelplayer.ui.screens.*
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID

internal val TitleLayout.label get() = when (this) {
    TitleLayout.CINEMA -> R.string.detail_cinema
    TitleLayout.GLASS -> R.string.detail_glass
    TitleLayout.PANORAMA -> R.string.detail_panorama
}

@Composable
internal fun TitleDesignScreen(back: (() -> Unit)?, stack: BackStack? = null) {
    DesignDraft(R.string.set_title_design, back, stack) { ui, change ->
        val selected = ui.app.details
        val part = selected ?: TitleDesign(TitleLayout.CINEMA)
        fun set(value: TitleDesign?) = change { it.copy(app = it.app.copy(details = value)) }
        Designing(onReset = if (selected == null) null else ({ set(null) }), sample = { modifier ->
            AurelTheme(ui.look, ui.face, ui.app) {
                Previews(modifier, selected) { set(part.copy(layout = it)) }
            }
        }) {
            DesignOption(selected != null) {
                SetGroup {
                    Pick(R.string.detail_cover, part.cover, sizes) { set(part.copy(cover = it)) }
                    SwitchLine(stringResource(R.string.detail_logo), part.logo) { set(part.copy(logo = it)) }
                    if (!television()) SwitchLine(stringResource(R.string.detail_pin), part.pin) { set(part.copy(pin = it)) }
                    SwitchLine(stringResource(R.string.detail_cards), part.cards) { set(part.copy(cards = it)) }
                }
            }
        }
    }
}

/** Use the same cached library title for each preview without fetching its details again. */
@Composable
private fun Previews(modifier: Modifier, selected: TitleDesign?, pick: (TitleLayout) -> Unit) {
    val appName = stringResource(R.string.app_name)
    val sample = remember(appName) {
        val home = ScreenCache.get("home")?.value as? Home
        val title = home?.let { (it.pictures() + it.resume + it.featured).firstOrNull { entry -> entry.isPlayable } }
        val item = (title?.let { ScreenCache.get("item:${it.id}")?.value as? Item } ?: title)
            ?: Item(UUID(0, 0), appName, ItemKind.MOVIE)
        TitlePage(
            item, target = item, favorite = TitleToggleState(item.favorite) {}, watched = TitleToggleState(item.played) {},
            seasons = null, browsingSeason = null, pickSeason = {}, episodes = null, inside = null, sets = emptyList(),
            extras = emptyList(), similar = emptyList(), people = item.people, menu = mutableStateOf(false), reload = {},
        )
    }
    val initial = remember { selected?.layout ?: TitleLayout.CINEMA }
    Column(modifier.fillMaxHeight().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.detail_pick), style = MaterialTheme.typography.labelMedium, color = Aurel.muted)
        Row(Modifier.weight(1f).fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TitleLayout.entries.forEach { layout ->
                val active = layout == selected?.layout
                val shape = RoundedCornerShape(15.dp)
                val design = selected?.copy(layout = layout) ?: TitleDesign(layout)
                Column(
                    Modifier.weight(1f).fillMaxHeight().tvFocus(initial = layout == initial, frame = true, corner = 15.dp)
                        .clip(shape).background(if (active) Aurel.text else Aurel.card2)
                        .border(1.dp, if (active) Aurel.text else Aurel.line, shape)
                        .selectable(active, role = Role.RadioButton) { pick(layout) }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth().clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                        Screen(Modifier, upright = true, onPreviewTap = { pick(layout) }) {
                            CompositionLocalProvider(LocalFootBack provides true) {
                                DesignedTitle(sample, design, previewActions) {}
                            }
                        }
                    }
                    Text(stringResource(layout.label), Modifier.padding(vertical = 7.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium,
                        color = if (active) Ink else Aurel.text)
                }
            }
        }
    }
}

private val previewActions = Actions({}, { _, _ -> }, { _, _ -> })
