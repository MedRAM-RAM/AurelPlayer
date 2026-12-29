package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.PlaybackRules
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.LocalFootBack
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.looks.TouchChoices
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val detailBackground: Color @Composable get() = Aurel.bg
internal fun coverShade(ground: Color) = Brush.verticalGradient(
    0f to Color(0x99000000), 0.22f to Color.Transparent, 0.52f to Color.Transparent,
    0.76f to ground.copy(alpha = 0.55f), 1f to ground,
)

@Composable
internal fun DetailBack(onBack: () -> Unit) {
    if (LocalFootBack.current || television()) return
    Box(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 8.dp, vertical = 4.dp)) {
        ActionIcon(PlayerIcons.Back, stringResource(R.string.back), size = 28.dp, onClick = onBack)
    }
}

@Composable
internal fun TitleSkeleton(coverHeight: Dp) {
    val actionSize = if (television()) 62.dp else 48.dp
    Column(Modifier.fillMaxWidth().testTag("title-loading"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(coverHeight), contentAlignment = Alignment.BottomCenter) {
            Skeleton(Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(coverShade(detailBackground)))
            Skeleton(Modifier.padding(bottom = 14.dp).fillMaxWidth(0.5f).height((coverHeight * 0.13f).coerceIn(32.dp, 64.dp)))
        }
        if (!television()) {
            Skeleton(Modifier.padding(horizontal = 16.dp).widthIn(max = 420.dp).fillMaxWidth()
                .height(52.dp).clip(RoundedCornerShape(18.dp)))
        }
        Row {
            repeat(if (television()) 5 else 4) {
                Box(Modifier.size(actionSize), contentAlignment = Alignment.Center) {
                    Skeleton(Modifier.size(if (it == 0) 32.dp else 24.dp).clip(CircleShape))
                }
            }
        }
        Skeleton(Modifier.padding(top = 8.dp).widthIn(max = 250.dp).fillMaxWidth(0.72f).height(14.dp))
        Skeleton(Modifier.padding(top = 8.dp).widthIn(max = 180.dp).fillMaxWidth(0.55f).height(12.dp))
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { Skeleton(Modifier.fillMaxWidth(if (it == 2) 0.68f else 1f).height(13.dp)) }
        }
    }
}

@Composable
internal fun TitleHeader(page: TitlePage, coverHeight: Dp, actions: Actions, onBack: () -> Unit, entrance: State<Float>?) {
    val item = page.item
    val covers = remember(item) {
        listOfNotNull(item.backdropUrl, item.thumbUrl, item.posterUrl).filter(String::isNotBlank).distinct()
    }
    var index by remember(covers) { mutableIntStateOf(0) }
    val cover = covers.getOrNull(index)
    Box(
        Modifier.fillMaxWidth().then(
            if (cover != null) Modifier.height(coverHeight)
            else Modifier.heightIn(min = 144.dp).windowInsetsPadding(WindowInsets.statusBars),
        ),
    ) {
        if (cover != null) {
            AsyncImage(
                model = cover, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().reveal(entrance, TitleStage.Artwork), onError = { index++ },
            )
            Box(Modifier.matchParentSize().background(detailBackground.let { remember(it) { coverShade(it) } }))
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().reveal(entrance, TitleStage.Logo).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TitleLogo(item, coverHeight, actions)
        }
        DetailBack(onBack)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val buttons = Modifier.reveal(entrance, TitleStage.Actions)
        if (entrance != null && !television()) {
            TouchChoices(page, actions, start = false, modifier = buttons.widthIn(max = 420.dp).fillMaxWidth())
        } else TitleActions(page, actions, buttons)
        val details = Modifier.reveal(entrance, TitleStage.Details)
        TitleFacts(item, details)
        if (item.genres.isNotEmpty()) {
            Text(
                item.genres.joinToString("  ·  "), modifier = details.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = Color(0xFFA1A1AA), textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun TitleLogo(item: Item, coverHeight: Dp, actions: Actions, start: Boolean = false, showArtwork: Boolean = true) {
    val align = if (start) Alignment.BottomStart else Alignment.BottomCenter
    val textAlign = if (start) TextAlign.Start else TextAlign.Center
    val logo = item.logoUrl?.takeIf { showArtwork && it.isNotBlank() }
    var showLogo by remember(logo) { mutableStateOf(false) }
    val seriesLink = item.seriesId?.let { id ->
        Modifier.clip(RoundedCornerShape(12.dp)).tvFocus().clickable { actions.go(Route.Detail(id.toString(), item.seasonId?.toString())) }
    } ?: Modifier
    Box(contentAlignment = align) {
        if (logo != null) {
            AsyncImage(
                model = logo, contentDescription = if (showLogo) item.seriesName ?: item.name else null,
                contentScale = ContentScale.Fit, alignment = align,
                modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(0.82f)
                    .height((coverHeight * 0.23f).coerceIn(48.dp, 112.dp))
                    .then(if (showLogo) seriesLink else Modifier),
                onSuccess = { showLogo = true }, onError = { showLogo = false },
            )
        }
        if (!showLogo) {
            Column(horizontalAlignment = if (start) Alignment.Start else Alignment.CenterHorizontally) {
                item.seriesName?.let { name ->
                    Text(name, color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = seriesLink)
                }
                Text(
                    item.name, color = Color.White, fontWeight = FontWeight.Bold, textAlign = textAlign,
                    style = if (start) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (showLogo && item.kind == ItemKind.EPISODE) {
        Text(
            item.name, color = Color.White, style = MaterialTheme.typography.titleMedium,
            textAlign = textAlign, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TitleFacts(item: Item, modifier: Modifier) {
    val critics = item.critics?.takeIf { it > 0 }?.let { stringResource(R.string.facts_critics, it.roundToInt().toString()) }
    val facts = remember(item, critics) {
        listOfNotNull(
            critics, item.episodeLabel, item.year?.toString(),
            item.runtimeMs?.takeIf { it > 0 }?.let(PlaybackRules::formatTime),
            item.officialRating?.takeIf { it.isNotBlank() }, item.resolution,
        )
    }
    if (facts.isEmpty() && item.rating == null) return
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item.rating?.let { rating ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(PlayerIcons.Star, stringResource(R.string.sort_rating), tint = Color.White, modifier = Modifier.size(14.dp))
                Text(remember(rating) { "%.1f".format(Locale.ROOT, rating) }, style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
        }
        facts.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.86f)) }
    }
}

@Composable
private fun TitleActions(page: TitlePage, actions: Actions, modifier: Modifier) {
    val item = page.item
    val target = page.target
    val favorite = page.favorite
    val watched = page.watched
    val resume = target?.takeIf { it.positionMs > 0 && !it.played }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (item.isPlayable || item.kind == ItemKind.SERIES || item.kind == ItemKind.COLLECTION) {
            val label = when {
                item.kind == ItemKind.COLLECTION -> stringResource(R.string.play_all)
                resume != null -> stringResource(R.string.resume_at, PlaybackRules.formatTime(resume.positionMs))
                item.kind == ItemKind.SERIES -> listOfNotNull(stringResource(R.string.play), target?.episodeLabel).joinToString(" ")
                else -> stringResource(R.string.play)
            }
            ActionIcon(PlayerIcons.Play, label, size = 34.dp, enabled = target != null) { page.play(actions) }
        }
        if (resume != null) {
            ActionIcon(AurelIcons.Replay, stringResource(R.string.play_from_start)) { actions.play(resume, true) }
        }
        ActionIcon(
            if (favorite.checked) AurelIcons.Favorite else AurelIcons.FavoriteBorder,
            stringResource(R.string.favorite), toggle = favorite,
        )
        ActionIcon(if (watched.checked) PlayerIcons.Check else PlayerIcons.Eye, stringResource(R.string.watched), toggle = watched)
        KeepChoice(page) { icon, name, onClick -> ActionIcon(icon, name, onClick = onClick) }
        ActionIcon(LibraryIcons.More, stringResource(R.string.more)) { page.menu.value = true }
    }
    resume?.progress?.let { position ->
        LinearProgressIndicator(
            progress = { position }, color = Color.White, trackColor = Color(0x38FFFFFF),
            modifier = modifier.widthIn(max = 320.dp).fillMaxWidth().padding(vertical = 4.dp).height(3.dp),
            drawStopIndicator = {},
        )
    }
}

// Keep a generous invisible target. Touch and D-pad feedback affect the glyph alone.
@Composable
private fun ActionIcon(
    icon: ImageVector, label: String, size: Dp = 23.dp, enabled: Boolean = true,
    toggle: TitleToggleState? = null, onClick: () -> Unit = {},
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        when { pressed -> 0.88f; focused -> 1.22f; else -> 1f },
        animationSpec = tween(120), label = "icon feedback",
    )
    val action = if (toggle == null) {
        Modifier.clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
    } else {
        Modifier.toggleable(
            value = toggle.checked, interactionSource = interactions, indication = null,
            role = Role.Checkbox, onValueChange = toggle.change,
        )
    }
    Box(Modifier.size(if (television()) 62.dp else 48.dp).tvFocus(initial = enabled && icon == PlayerIcons.Play).then(action), contentAlignment = Alignment.Center) {
        Icon(
            icon, label, tint = if (enabled) Color.White else Color(0xFF71717A),
            modifier = Modifier.size(size).graphicsLayer { scaleX = scale; scaleY = scale },
        )
    }
}

internal class TitleToggleState(val checked: Boolean, val change: (Boolean) -> Unit)

@Composable
internal fun rememberTitleToggle(id: UUID, initial: Boolean, update: suspend (Boolean) -> Unit): TitleToggleState {
    val scope = rememberCoroutineScope()
    var checked by remember(id, initial) { mutableStateOf(initial) }
    var saving by remember(id) { mutableStateOf(false) }
    return TitleToggleState(checked) { next ->
        if (!saving) {
            checked = next
            saving = true
            scope.launch {
                try {
                    update(next)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    checked = !next
                } finally {
                    saving = false
                }
            }
        }
    }
}
