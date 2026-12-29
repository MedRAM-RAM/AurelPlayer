package com.medram.aurelplayer.ui.looks

import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.medram.aurelplayer.player.tvFocus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import com.medram.aurelplayer.player.PlayerIcons
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import com.medram.aurelplayer.player.DesignOption
import com.medram.aurelplayer.core.AppParts.TvBar
import androidx.compose.ui.focus.FocusRequester
import com.medram.aurelplayer.update.LocalTopTaken
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.AppParts.Bar
import com.medram.aurelplayer.core.AppParts.Titles
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.PlayerParts.Size
import com.medram.aurelplayer.player.LocalLineSize
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.ownRow
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.BesidePlaces
import com.medram.aurelplayer.ui.Footed
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.HomeContent
import com.medram.aurelplayer.ui.screens.LibraryGrid
import com.medram.aurelplayer.ui.screens.LibraryResults
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.AurelTheme
import com.medram.aurelplayer.ui.theme.LocalAppParts

internal val Look.title: Int
    get() = when (this) {
        Look.WALL -> R.string.look_wall
        Look.INDEX -> R.string.look_index
        Look.CLASSIC -> R.string.look_classic
    }


/** The arrangements of the home page, the usual one first. */
private val looks = listOf(
    Glyph(Look.CLASSIC, R.string.look_classic, classicSketch), Glyph(Look.WALL, R.string.look_wall, wallSketch), Glyph(Look.INDEX, R.string.look_index, indexSketch),
)
private val titleForms = listOf(
    Glyph(Titles.POSTERS, R.string.lib_posters, postersSketch), Glyph(Titles.STILLS, R.string.lib_stills, stillsSketch), Glyph(Titles.LIST, R.string.lib_list, listSketch),
)
private val cardSizes = listOf(
    Glyph(Size.SMALL, R.string.size_small, smallSketch), Glyph(Size.MEDIUM, R.string.size_medium, mediumSketch), Glyph(Size.LARGE, R.string.size_large, largeSketch),
)
private val bars = listOf(Glyph(Bar.WORDS, R.string.bar_words, wordsSketch), Glyph(Bar.LIGHT, R.string.bar_light, lightSketch), Glyph(Bar.NOW, R.string.bar_now, nowSketch))
private val indexes = listOf(
    Glyph(AppParts.Index.LOGOS, R.string.index_logos, logosSketch), Glyph(AppParts.Index.SLICES, R.string.index_slices, slicesSketch), Glyph(AppParts.Index.REELS, R.string.index_reels, reelsSketch),
)
private val tvBars = listOf(
    Glyph(TvBar.WORDS, R.string.bar_words, tvWordsSketch), Glyph(TvBar.PICTURES, R.string.tv_bar_pictures, tvPicturesSketch),
    Glyph(TvBar.TOP, R.string.tv_bar_top, tvTopSketch), Glyph(TvBar.SIDE, R.string.tv_bar_side, tvSideSketch), Glyph(TvBar.FLOATING, R.string.tv_bar_floating, tvFloatSketch),
)

internal fun Home.pictures(): List<Item> = (unfinished(resume, nextUp) + featured).filter { it.backdropUrl != null }.distinctBy { it.seriesId ?: it.id }.take(12)

private val arts = listOf(Color(0xFF2F6F8F), Color(0xFF7A4C9A), Color(0xFFB4574F), Color(0xFFC39A4A), Color(0xFF3F7F5B), Color(0xFF2F6F8F))
private val grounds = listOf<Pair<Long?, Int>>(
    null to R.string.pages_own, 0xFF000000 to R.string.ground_black, 0xFF17181B to R.string.ground_graphite, 0xFF0B1424 to R.string.ground_blue, 0xFF0A1B16 to R.string.ground_green,
    0xFF1B0F22 to R.string.ground_plum, 0xFF211018 to R.string.ground_wine, 0xFF1D140C to R.string.ground_brown,
)

/** The design of the app and the few choices that hold in all three of them, on one page. */
@Composable
internal fun PagesDesignScreen(onBack: (() -> Unit)?, stack: BackStack? = null) = DesignDraft(R.string.set_look, onBack, stack) { ui, change ->
    val parts = ui.app
    val tv = television()
    val set = { v: (AppParts) -> AppParts -> change { it.copy(app = v(it.app)) } }
    val plain = AppParts(layout = parts.layout, living = parts.living)
    Designing({ set { plain } }.takeIf { plain != parts }, { modifier ->
        AurelTheme(ui.look, parts) { Screens(modifier, stringResource(R.string.sample_pages), { HomeSample() }, { InsideSample() }) }
    }) {
        GlyphRow(R.string.pages_order, ui.look, looks, first = true) { v -> change { it.copy(look = v) } }
        DesignOption(ui.look == Look.INDEX, stringResource(R.string.look_index)) { GlyphRow(R.string.index_form, parts.index, indexes) { v -> set { it.copy(index = v) } } }
        GlyphRow(R.string.lib_titles, parts.titles, titleForms) { v -> set { it.copy(titles = v) } }
        GlyphRow(R.string.pages_card_size, parts.cards, cardSizes) { v -> set { it.copy(cards = v) } }
        if (tv) GlyphRow(R.string.tv_bar_style, parts.tvBar, tvBars) { v -> set { it.copy(tvBar = v) } }
        else GlyphRow(R.string.set_bar, parts.bar, bars) { v -> set { it.copy(bar = v) } }
        Grounds(parts.ground) { v -> set { it.copy(ground = v) } }
    }
}

/** The colour of the pages: first the one every picture brings along, then the ones that stay. */
@Composable
private fun Grounds(now: Long?, onPick: (Long?) -> Unit) = Row(
    Modifier.ownRow().fillMaxWidth().padding(vertical = 6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp),
) {
    grounds.forEach { (color, name) ->
        val chosen = now == color
        val label = stringResource(name)
        Box(
            Modifier.weight(1f).height(48.dp).tvFocus(frame = true, corner = 12.dp)
                .selectable(chosen, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { onPick(color) }.semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            val disc = if (color == null) Modifier.background(Brush.sweepGradient(arts), CircleShape)
                // Lighter than on the page, or no one could tell the dark ones apart.
                else Modifier.background(Color(color).run { copy(red = red * 2.4f, green = green * 2.4f, blue = blue * 2.4f) }, CircleShape)
            Box(Modifier.size(34.dp).border(2.dp, if (chosen) Color.White else Color.Transparent, CircleShape).padding(5.dp).then(disc).border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape))
        }
    }
}

/** What is changed stays in sight while the choices below it, or beside it on a wide screen, change it. [onReset] is null while nothing was chosen. */
@Composable
internal fun Designing(onReset: (() -> Unit)?, sample: @Composable (Modifier) -> Unit, pieces: @Composable () -> Unit) {
    val choices = @Composable { modifier: Modifier ->
        Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            CompositionLocalProvider(LocalLineSize provides 16.sp) { pieces() }
            DesignOption(onReset != null) {
                Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(52.dp).tvFocus(frame = true, corner = 26.dp).clip(CircleShape).background(Aurel.line).clickable(role = Role.Button) { onReset?.invoke() }, contentAlignment = Alignment.Center) {
                        Icon(PlayerIcons.Reset, stringResource(R.string.player_look_reset), tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
    if (wideLook()) Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        choices(Modifier.weight(1f))
        sample(Modifier.padding(top = 14.dp).weight(1.15f))
    } else Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.38f), contentAlignment = Alignment.Center) { sample(Modifier.fillMaxWidth()) }
        choices(Modifier.weight(1f))
    }
}

/** Two pages of the app as they are on this screen: side by side on a phone, one above the other beside the choices. */
@Composable
private fun Screens(modifier: Modifier, words: String, first: @Composable () -> Unit, second: @Composable () -> Unit) {
    val said = modifier.clearAndSetSemantics { contentDescription = words }
    if (wideLook()) Column(said.fillMaxHeight().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Screen(Modifier.weight(1f), content = first)
        Screen(Modifier.weight(1f), content = second)
    } else Row(said.height((LocalConfiguration.current.screenHeightDp * 0.38f).dp), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
        Screen(Modifier.fillMaxHeight(), content = first)
        Screen(Modifier.fillMaxHeight(), content = second)
    }
}

/** A page laid out for the whole screen and made as small as the place for it. Nothing here can be pressed or reached. */
@Composable
internal fun Screen(modifier: Modifier, upright: Boolean = false, onPreviewTap: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val real = LocalConfiguration.current
    val screen = remember(real, upright) {
        if (!upright || real.screenHeightDp >= real.screenWidthDp) real
        else Configuration(real).apply { screenWidthDp = real.screenHeightDp; screenHeightDp = real.screenWidthDp; orientation = Configuration.ORIENTATION_PORTRAIT }
    }
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(modifier.aspectRatio(screen.screenWidthDp.toFloat() / screen.screenHeightDp, matchHeightConstraintsFirst = !upright).clip(shape).background(Aurel.bg)) {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density.density * (maxWidth.value / screen.screenWidthDp), density.fontScale), LocalConfiguration provides screen,
            LocalSample provides true, LocalTopTaken provides true, LocalScene provides remember { Scene() }, LocalPageScope provides null,
        ) {
            Box(Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.systemBars).focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()) { content() }
        }
        // Lies over the page and takes every touch.
        Box(Modifier.fillMaxSize().border(1.dp, Aurel.line2, shape).pointerInput(onPreviewTap) { detectTapGestures { onPreviewTap?.invoke() } })
    }
}

private val still = Actions({}, { _, _ -> }, { _, _ -> })

@Composable
private fun rememberHome(): Home? = remember { ScreenCache.get("home")?.value as? Home }

/** The home page in its arrangement, with the bar below it or the places beside it. */
@Composable
private fun HomeSample() {
    val look = LocalLook.current
    val home = rememberHome()
    val load = remember(home) { Loaded(home?.let { Load.Ok(it) } ?: Load.Loading) {} }
    SampleFrame(Route.Home) {
        if (look == Look.CLASSIC) HomeContent(load, still) else LookHome(load, still)
    }
}

@Composable
private fun SampleFrame(route: Route, content: @Composable () -> Unit) {
    val stack = remember(route) { BackStack(mutableStateListOf(route)) }
    val tv = television()
    if (LocalLook.current == Look.CLASSIC) {
        val page = Aurel.bg
        Footed(stack, { page }, bar = !tv) {
            BesidePlaces(stack, tv, remember { FocusRequester() }, {}, content)
        }
    } else LookFrame(stack, LocalScene.current, content = content)
}

@Composable
private fun Page(title: String, content: @Composable () -> Unit) = SampleFrame(Route.Libraries) {
    val inset = television() && LocalLook.current != Look.CLASSIC
    Column(Modifier.fillMaxSize().background(Aurel.bg).then(if (inset) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier)) {
        PageHeading(title, null)
        content()
    }
}

/** The library with the most new titles, opened. */
@Composable
private fun InsideSample() {
    val shelf = rememberHome()?.latest?.maxByOrNull { it.second.size }
    val results = remember(shelf) { LibraryResults().apply { shelf?.second?.let { items.addAll(it.distinctBy(Item::id)); total = items.size } } }
    Page(shelf?.first?.name ?: stringResource(R.string.tab_library)) {
        LibraryGrid(results, LocalAppParts.current.titles == Titles.LIST, still, "", onRetry = {})
    }
}
