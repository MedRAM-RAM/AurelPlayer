package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.LocalFootBack
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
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

// Keep a generous invisible target. Touch and D-pad feedback affect the glyph alone.
@Composable
private fun ActionIcon(icon: ImageVector, label: String, size: Dp, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, tween(120), label = "icon feedback")
    Box(
        Modifier.size(48.dp).clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Aurel.text, modifier = Modifier.size(size).graphicsLayer { scaleX = scale; scaleY = scale }) }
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
        Skeleton(Modifier.padding(top = 8.dp).widthIn(max = 250.dp).fillMaxWidth(0.72f).height(14.dp))
        Skeleton(Modifier.padding(top = 8.dp).widthIn(max = 180.dp).fillMaxWidth(0.55f).height(12.dp))
        Spacer(Modifier.height(12.dp))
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
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { Skeleton(Modifier.fillMaxWidth(if (it == 2) 0.68f else 1f).height(13.dp)) }
        }
    }
}

@Composable
internal fun TitleLogo(item: Item, coverHeight: Dp, actions: Actions, large: Boolean = false) {
    val logo = item.logoUrl?.takeIf { it.isNotBlank() }
    var showLogo by remember(logo) { mutableStateOf(false) }
    val seriesLink = item.seriesId?.let { id ->
        Modifier.clip(RoundedCornerShape(12.dp)).tvFocus().clickable { actions.go(Route.Detail(id.toString(), item.seasonId?.toString())) }
    } ?: Modifier
    Box(contentAlignment = Alignment.BottomStart) {
        if (logo != null) {
            AsyncImage(
                model = logo, contentDescription = if (showLogo) item.seriesName ?: item.name else null,
                contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
                modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(0.82f)
                    .height((coverHeight * 0.23f).coerceIn(48.dp, 112.dp))
                    .then(if (showLogo) seriesLink else Modifier),
                onSuccess = { showLogo = true }, onError = { showLogo = false },
            )
        }
        if (!showLogo) {
            Column {
                item.seriesName?.let { name ->
                    Text(name, color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = seriesLink)
                }
                Text(
                    item.name, color = Color.White, fontWeight = FontWeight.Bold,
                    style = if (large) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (showLogo && item.kind == ItemKind.EPISODE) {
        Text(
            item.name, color = Color.White, style = MaterialTheme.typography.titleMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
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
