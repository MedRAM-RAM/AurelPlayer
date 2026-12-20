package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.CardRow
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.MediaMeta
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.PosterBackdrop
import com.medram.aurelplayer.ui.components.PosterLight
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.SkeletonRow
import com.medram.aurelplayer.ui.components.WideCard
import com.medram.aurelplayer.ui.components.glass
import com.medram.aurelplayer.ui.components.glassCard
import com.medram.aurelplayer.ui.components.libraryLight
import com.medram.aurelplayer.ui.components.photoShade
import com.medram.aurelplayer.ui.theme.Aurel
import kotlin.math.abs
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

internal data class Home(
    val resume: List<Item>,
    val nextUp: List<Item>,
    val libraries: List<Library>,
    val latest: List<Pair<Library, List<Item>>>,
) {
    // Give each library a turn before taking its next title. No separate catalogue request.
    val featured = latest.flatMap { (_, items) -> items.filter { it.backdropUrl != null || it.thumbUrl != null }.take(5).withIndex() }
        .sortedBy { it.index }.map { it.value }.distinctBy { it.seriesId ?: it.id }.take(5)
}

@Composable
fun HomeScreen(actions: Actions) {
    val client = LocalContext.current.app.client
    val load = rememberLoad {
        coroutineScope {
            val resume = async { runCatching { client.resume() }.getOrDefault(emptyList()) }
            val next = async { runCatching { client.nextUp() }.getOrDefault(emptyList()) }
            val libs = client.libraries()
            val latest = libs.filter { it.type in setOf("movies", "tvshows", "homevideos", "mixed", null) }
                .map { lib -> async { lib to runCatching { client.latest(lib.id) }.getOrDefault(emptyList()) } }
            Home(resume.await(), next.await().filter { n -> resume.await().none { it.id == n.id } }, libs, latest.map { it.await() })
        }
    }
    HomeContent(load, actions)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(load: Loaded<Home>, actions: Actions) {
    PullToRefreshBox(isRefreshing = false, onRefresh = load.reload, modifier = Modifier.fillMaxSize().libraryLight()) {
        val light = remember(load.state) { PosterLight() }
        PosterBackdrop(light, Modifier.matchParentSize())
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(
                    Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        PlayerIcons.Play, null, tint = Aurel.accentInk,
                        modifier = Modifier.size(32.dp).background(brandLight, CircleShape).padding(6.dp),
                    )
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, color = Aurel.text)
                }
            }
            when (val s = load.state) {
                Load.Loading -> item { Column { SkeletonRow(wide = true); SkeletonRow(wide = false); SkeletonRow(wide = false) } }
                is Load.Fail -> item { ErrorBox(s.message, load.reload) }
                is Load.Ok -> {
                    val h = s.value
                    if (h.featured.isNotEmpty()) item(key = "featured") { Spotlight(h.featured, actions, light) }
                    if (h.libraries.isNotEmpty()) item(key = "libraries") {
                        SectionTitle(stringResource(R.string.home_libraries))
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(h.libraries, key = { it.id }) { lib ->
                                LibraryTile(lib) { actions.library(lib.id.toString(), lib.name) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    item { CardRow(stringResource(R.string.home_continue), h.resume) { WideCard(it, { actions.open(it) }) } }
                    item { CardRow(stringResource(R.string.home_next_up), h.nextUp) { WideCard(it, { actions.open(it) }) } }
                    h.latest.forEach { (lib, items) ->
                        item(key = lib.id) { CardRow(stringResource(R.string.home_latest_in, lib.name), items) { Poster(it, { actions.open(it) }) } }
                    }
                    if (h.libraries.isEmpty()) item { EmptyBox(stringResource(R.string.home_empty)) }
                }
            }
        }
    }
}

private val brandLight = Brush.linearGradient(listOf(Color(0xFFC9E9FF), Aurel.accent, Color(0xFFCBACFF)))

@Composable
private fun Spotlight(titles: List<Item>, actions: Actions, light: PosterLight) {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val pager = rememberPagerState { titles.size }
    HorizontalPager(
        state = pager, key = { titles[it].id },
        contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 10.dp,
    ) { page ->
        val item = titles[page]
        val zoom = remember { Animatable(0.1f) }
        val focused = pager.settledPage == page
        LaunchedEffect(focused) {
            if (focused) zoom.animateTo(0f, tween(2200)) else zoom.snapTo(0.1f)
        }
        Box(
            Modifier.fillMaxWidth().heightIn(min = 210.dp, max = 320.dp).aspectRatio(1.5f)
                .graphicsLayer {
                    val distance = abs(pager.getOffsetDistanceInPages(page)).coerceAtMost(1f)
                    scaleY = 1f - 0.09f * distance
                    alpha = 1f - 0.35f * distance
                }.glassCard({ actions.open(item) }, RoundedCornerShape(19.dp)),
        ) {
            Artwork(
                item.backdropUrl ?: item.thumbUrl, light = if (focused) light else null,
                modifier = Modifier.matchParentSize().graphicsLayer {
                    val distance = pager.getOffsetDistanceInPages(page).coerceIn(-1f, 1f)
                    translationX = -direction * distance * size.width * 0.08f
                    scaleX = 1f + 0.16f * abs(distance) + zoom.value
                    scaleY = scaleX
                },
            )
            Box(Modifier.matchParentSize().background(photoShade))
            Text(
                stringResource(R.string.home_recent), color = Color.White, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(16.dp).background(Aurel.bg.copy(alpha = 0.64f), CircleShape)
                    .glass(CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        item.seriesName ?: item.name, style = MaterialTheme.typography.headlineMedium,
                        color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    MediaMeta(item)
                }
                if (item.isPlayable) {
                    Box(
                        Modifier.size(52.dp).glassCard({ actions.play(item, false) }, CircleShape)
                            .background(brandLight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(PlayerIcons.Play, stringResource(R.string.play), tint = Aurel.accentInk)
                    }
                } else {
                    Icon(PlayerIcons.Details, null, tint = Color.White, modifier = Modifier.size(44.dp).glass(CircleShape).padding(10.dp))
                }
            }
        }
    }
    if (titles.size > 1) PageDots(pager)
}

@Composable
private fun PageDots(pager: PagerState) {
    Canvas(Modifier.fillMaxWidth().height(26.dp)) {
        val position = pager.currentPage + pager.currentPageOffsetFraction
        val step = 12.dp.toPx()
        val direction = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
        val start = center.x - direction * (pager.pageCount - 1) * step / 2f
        fun point(index: Float) = Offset(start + direction * index * step, center.y)
        repeat(pager.pageCount) { drawCircle(Aurel.line2, 2.5.dp.toPx(), point(it.toFloat())) }
        drawLine(Aurel.accent, point(position - 0.4f), point(position + 0.4f), 5.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun LibraryTile(lib: Library, onClick: () -> Unit) {
    val icon = when (lib.type) {
        "movies", "homevideos" -> LibraryIcons.Film
        "tvshows" -> LibraryIcons.TV
        else -> AurelIcons.Library
    }
    Box(Modifier.width(164.dp).aspectRatio(1.65f).glassCard(onClick)) {
        AsyncImage(lib.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.matchParentSize().background(photoShade))
        Icon(
            icon, null, tint = Color.White,
            modifier = Modifier.padding(10.dp).size(32.dp).background(Aurel.bg.copy(alpha = 0.55f), CircleShape).glass(CircleShape).padding(7.dp),
        )
        Text(
            lib.name, style = MaterialTheme.typography.titleMedium, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp),
        )
    }
}
