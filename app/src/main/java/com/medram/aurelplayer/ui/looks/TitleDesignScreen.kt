package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.player.television
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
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
    TitleLayout.PANORAMA -> R.string.detail_panorama
}

/** The three layouts beside each other, as large as the page allows; there is nothing to set but which one. */
@Composable
internal fun TitleDesignScreen(back: (() -> Unit)?, stack: BackStack? = null) {
    DesignDraft(R.string.set_title_design, back, stack) { ui, change ->
        AurelTheme(ui.look, ui.app) {
            Previews(Modifier.fillMaxSize().padding(horizontal = 12.dp), ui.app.layout) { layout -> change { it.copy(app = it.app.copy(layout = layout)) } }
        }
    }
}

/** Use the same cached library title for each preview without fetching its details again. */
@Composable
private fun Previews(modifier: Modifier, selected: TitleLayout, pick: (TitleLayout) -> Unit) {
    val appName = stringResource(R.string.app_name)
    val tv = television()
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
    // Upright pages side by side: on a phone their width decides how high they are.
    Box(modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TitleLayout.entries.forEach { layout ->
                val active = layout == selected
                val shape = RoundedCornerShape(15.dp)
                val name = stringResource(layout.label)
                Column(
                    Modifier.weight(1f).tvFocus(initial = active, frame = true, corner = 15.dp)
                        .clip(shape).background(if (active) Aurel.text else Aurel.card2)
                        .border(1.dp, if (active) Aurel.text else Aurel.line, shape)
                        .selectable(active, role = Role.RadioButton) { pick(layout) }
                        .semantics { contentDescription = name }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                        Screen(Modifier, upright = !tv, onPreviewTap = { pick(layout) }) {
                            CompositionLocalProvider(LocalFootBack provides true) {
                                DesignedTitle(sample, layout, previewActions) {}
                            }
                        }
                    }
                }
            }
        }
    }
}

private val previewActions = Actions({}, { _, _ -> }, { _, _ -> })
