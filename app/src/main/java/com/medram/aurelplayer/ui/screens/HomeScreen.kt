package com.medram.aurelplayer.ui.screens

import androidx.compose.runtime.remember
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.keptBegun
import com.medram.aurelplayer.core.keptTitles
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.CardRow
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.MediaMeta
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.PrimaryButton
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.SkeletonRow
import com.medram.aurelplayer.ui.components.WideCard
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.components.photoShade
import com.medram.aurelplayer.ui.components.pressable
import com.medram.aurelplayer.ui.looks.LookHome
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.theme.Aurel
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jellyfin.sdk.model.api.BaseItemKind

internal data class Home(
    val resume: List<Item>,
    val nextUp: List<Item>,
    val libraries: List<Library>,
    val latest: List<Pair<Library, List<Item>>>,
    val favorites: List<Item> = emptyList(),
    /** Made of the titles on this device, because the server cannot be reached. */
    val offline: Boolean = false,
) {
    // Give each library a turn before taking its next title. No separate catalogue request.
    val featured = latest.flatMap { (_, items) -> items.filter { it.backdropUrl != null || it.thumbUrl != null }.take(5).withIndex() }
        .sortedBy { it.index }.map { it.value }.distinctBy { it.seriesId ?: it.id }.take(5)
}

private val ahead = Mutex()

/** Fetches the home page while the opening still runs. The page waits for this instead of asking again. */
internal suspend fun JellyfinClient.homeAhead() = ahead.withLock {
    if (session != null && ScreenCache.get("home") == null) runCatching { home() }.getOrNull()?.let { ScreenCache.put("home", it) }
}

private suspend fun JellyfinClient.homeNow(): Home {
    val coming = ahead.isLocked
    return ahead.withLock { ScreenCache.get("home")?.takeIf { coming }?.value as? Home } ?: home()
}

/** Stands for the titles on this device where the home page has its libraries. */
internal val HERE = UUID(0, 0)

private suspend fun JellyfinClient.home(): Home = coroutineScope {
    val resume = async { runCatching { this@home.resume() }.getOrDefault(emptyList()) }
    val next = async { runCatching { nextUp() }.getOrDefault(emptyList()) }
    val favorites = async { runCatching { items(null, filter = ItemFilter.FAVORITES, limit = 40, kinds = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES)).items }.getOrDefault(emptyList()) }
    val libs = libraries()
    val latest = libs.filter { it.hasTitles }
        .map { lib -> async { lib to runCatching { latest(lib.id) }.getOrDefault(emptyList()) } }
    Home(resume.await(), next.await().filter { n -> resume.await().none { it.id == n.id } }, libs, latest.map { it.await() }, favorites.await())
}

/** The home page of what is on this device, called [name] there. Null when that is nothing. */
private suspend fun JellyfinClient.homeHere(name: String): Home? {
    val titles = keptTitles().ifEmpty { return null }
    val here = Library(HERE, name, null, null)
    return Home(keptBegun(), emptyList(), listOf(here), listOf(here to titles), offline = true)
}

@Composable
fun HomeScreen(actions: Actions) {
    val client = LocalContext.current.app.client
    val here = stringResource(R.string.downloads)
    val load = rememberLoad(cacheKey = "home") {
        try {
            client.homeNow()
        } catch (e: Exception) {
            if (e is CancellationException || client.online.value) throw e
            client.homeHere(here) ?: throw e
        }
    }
    val waiting = load.state is Load.Loading
    // It takes a while to give up on a server. What is here does not have to wait for that.
    val early by produceState<Home?>(null, waiting) {
        value = null
        if (!waiting) return@produceState
        delay(2_500)
        value = client.homeHere(here)
    }
    ReloadOnReturn(load.reload)
    ReloadOnChange(load.reload)
    if ((load.state as? Load.Ok)?.value?.offline == true) ReloadOnline(load.reload)
    val shown = early?.takeIf { waiting }?.let { Loaded(Load.Ok(it), load.reload) } ?: load
    if (LocalLook.current == Look.CLASSIC) HomeContent(shown, actions) else LookHome(shown, actions)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(load: Loaded<Home>, actions: Actions) {
    val list = rememberLazyListState()
    PullToRefreshBox(isRefreshing = false, onRefresh = load.reload, modifier = Modifier.fillMaxSize().background(Aurel.bg)) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 28.dp)) {
            when (val s = load.state) {
                Load.Loading -> item(key = "loading", contentType = "loading") {
                    Column {
                        Skeleton(Modifier.fillMaxWidth().aspectRatio(16f / 10f))
                        SkeletonRow(wide = true)
                        SkeletonRow(wide = false)
                    }
                }
                is Load.Fail -> item(key = "error") {
                    Column(Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                        Brand()
                        ErrorBox(s.message, load.reload)
                    }
                }
                is Load.Ok -> {
                    val h = s.value
                    item(key = "hero", contentType = "hero") {
                        if (h.featured.isNotEmpty()) Spotlight(h.featured, actions, list)
                        else Box(Modifier.windowInsetsPadding(WindowInsets.statusBars)) { Brand() }
                    }
                    if (h.libraries.isNotEmpty()) item(key = "libraries", contentType = "libraries") {
                        SectionTitle(stringResource(R.string.home_libraries))
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(h.libraries, key = { it.id }, contentType = { "library" }) { lib ->
                                LibraryTile(lib) { actions.library(lib.id.toString(), lib.name) }
                            }
                        }
                    }
                    if (h.resume.isNotEmpty()) item(key = "resume", contentType = "wide") {
                        CardRow(stringResource(R.string.home_continue), h.resume, key = { it.id }) { WideCard(it, { actions.open(it) }) }
                    }
                    if (h.nextUp.isNotEmpty()) item(key = "next", contentType = "wide") {
                        CardRow(stringResource(R.string.home_next_up), h.nextUp, key = { it.id }) { WideCard(it, { actions.open(it) }) }
                    }
                    h.latest.forEach { (lib, items) ->
                        if (items.isNotEmpty()) item(key = lib.id, contentType = "posters") {
                            CardRow(stringResource(R.string.home_latest_in, lib.name), items, key = { it.id }) { Poster(it, { actions.open(it) }) }
                        }
                    }
                    if (h.libraries.isEmpty()) item(key = "empty") { EmptyBox(stringResource(R.string.home_empty)) }
                }
            }
        }
    }
}

@Composable
private fun Brand(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
        color = Color.White, modifier = modifier.padding(horizontal = 16.dp, vertical = 14.dp),
    )
}

private val heroTop = Brush.verticalGradient(0f to Color(0x99000000), 1f to Color.Transparent)
private fun heroBottom(ground: Color) = Brush.verticalGradient(0f to ground.copy(alpha = 0f), 0.55f to ground.copy(alpha = 0.55f), 1f to ground)

/** Edge-to-edge featured titles behind the status bar, with a slow parallax while the page scrolls. */
@Composable
private fun Spotlight(titles: List<Item>, actions: Actions, list: LazyListState) {
    val tv = television()
    val ground = Aurel.bg
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val pager = rememberPagerState { titles.size }
    val scope = rememberCoroutineScope()
    Box(
        Modifier.fillMaxWidth().graphicsLayer {
            // Read in the draw phase: scrolling never recomposes the hero.
            if (!tv && list.firstVisibleItemIndex == 0) {
                val offset = list.firstVisibleItemScrollOffset.toFloat()
                translationY = offset * 0.4f
                alpha = (1f - offset / (size.height.coerceAtLeast(1f) * 1.1f)).coerceIn(0f, 1f)
            }
        },
    ) {
        // The remote would find the buttons of a page that waits out of sight.
        HorizontalPager(state = pager, key = { titles[it].id }, beyondViewportPageCount = if (tv) 0 else 1) { page ->
            val item = titles[page]
            Box(Modifier.fillMaxWidth().then(
                if (tv) Modifier.height((androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.54f).coerceIn(240.dp, 440.dp))
                else Modifier.aspectRatio(4f / 5f).heightIn(max = 560.dp)
            ).clipToBounds().then(
                // The remote stops at the buttons, not at the picture around them as well.
                if (tv) Modifier.onFocusChanged { if (it.hasFocus) scope.launch { list.animateScrollToItem(0) } } else Modifier.pressable({ actions.open(item) }, scaleTo = 0.99f)
            )) {
                Artwork(
                    item.backdropUrl ?: item.thumbUrl,
                    Modifier.matchParentSize().graphicsLayer {
                        val distance = pager.getOffsetDistanceInPages(page).coerceIn(-1f, 1f)
                        translationX = -direction * distance * size.width * 0.25f
                    },
                )
                Box(Modifier.fillMaxWidth().height(120.dp).background(heroTop))
                Box(Modifier.matchParentSize().background(remember(ground) { heroBottom(ground) }))
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val logo = item.logoUrl
                    if (logo != null) {
                        AsyncImage(
                            logo, item.seriesName ?: item.name, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
                            modifier = Modifier.height(72.dp).fillMaxWidth(0.7f),
                        )
                    } else {
                        Text(
                            item.seriesName ?: item.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                            color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    MediaMeta(item, extra = item.genres.take(2).joinToString(" · "), color = Color(0xFFD4D4D8))
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(
                            stringResource(if (item.isPlayable) R.string.play else R.string.details),
                            onClick = { if (item.isPlayable) actions.play(item, false) else actions.open(item) },
                            icon = if (item.isPlayable) PlayerIcons.Play else PlayerIcons.Details,
                        )
                        if (tv && item.isPlayable) TextAction(stringResource(R.string.details), { actions.open(item) }, icon = PlayerIcons.Details, height = 44.dp)
                    }
                }
            }
        }
        if (!tv) Box(Modifier.windowInsetsPadding(WindowInsets.statusBars)) { Brand() }
        if (titles.size > 1) PageDots(pager, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
    }
}

@Composable
private fun PageDots(pager: PagerState, modifier: Modifier) {
    Canvas(modifier.width(96.dp).height(8.dp)) {
        val position = pager.currentPage + pager.currentPageOffsetFraction
        val step = 10.dp.toPx()
        val direction = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
        val start = center.x - direction * (pager.pageCount - 1) * step / 2f
        fun point(index: Float) = Offset(start + direction * index * step, center.y)
        repeat(pager.pageCount) { drawCircle(Color(0x52FFFFFF), 2.5.dp.toPx(), point(it.toFloat())) }
        drawLine(Color.White, point(position - 0.3f), point(position + 0.3f), 5.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun LibraryTile(lib: Library, onClick: () -> Unit) {
    Box(Modifier.width(if (television()) 194.dp else 168.dp).aspectRatio(16f / 9f).clip(artworkShape).pressable(onClick)) {
        Box(Modifier.matchParentSize().background(Aurel.card))
        AsyncImage(lib.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(photoShade))
        Text(
            lib.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}
