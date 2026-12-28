package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.player.DesignOption
import com.medram.aurelplayer.core.AppParts.TvBar
import com.medram.aurelplayer.core.AppParts.Side
import com.medram.aurelplayer.core.AppParts.TopPlaces
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.ui.barKind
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
import com.medram.aurelplayer.core.AppParts.BarGround
import com.medram.aurelplayer.core.AppParts.Caption
import com.medram.aurelplayer.core.AppParts.Names
import com.medram.aurelplayer.core.AppParts.TileName
import com.medram.aurelplayer.core.AppParts.Tiles
import com.medram.aurelplayer.core.AppParts.Titles
import com.medram.aurelplayer.core.Face
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.PlayerParts.Size
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.player.Choices
import com.medram.aurelplayer.player.Colors
import com.medram.aurelplayer.player.Label
import com.medram.aurelplayer.player.LocalLineSize
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.player.LocalSample
import com.medram.aurelplayer.player.PanelChip
import com.medram.aurelplayer.player.PanelNote
import com.medram.aurelplayer.player.Pick
import com.medram.aurelplayer.player.Stepper
import com.medram.aurelplayer.player.SwitchLine
import com.medram.aurelplayer.player.faceName
import com.medram.aurelplayer.player.family
import com.medram.aurelplayer.player.ownRow
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.BesidePlaces
import com.medram.aurelplayer.ui.Footed
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.names
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.HomeContent
import com.medram.aurelplayer.ui.screens.LibrariesContent
import com.medram.aurelplayer.ui.screens.LibraryGrid
import com.medram.aurelplayer.ui.screens.LibraryResults
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.screens.SetGroup
import com.medram.aurelplayer.ui.screens.SetRow
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.AurelTheme
import com.medram.aurelplayer.ui.theme.LocalAppParts
import com.medram.aurelplayer.ui.under
import kotlinx.coroutines.launch

internal val Look.title: Int
    get() = when (this) {
        Look.WALL -> R.string.look_wall
        Look.INDEX -> R.string.look_index
        Look.CLASSIC -> R.string.look_classic
    }

private val Look.hint: Int
    get() = when (this) {
        Look.WALL -> R.string.look_wall_hint
        Look.INDEX -> R.string.look_index_hint
        Look.CLASSIC -> R.string.look_classic_hint
    }

/** The arrangements of the home page, the usual one first. */
internal val looks: List<Look> = listOf(Look.WALL, Look.INDEX, Look.CLASSIC)

internal fun Home.pictures(): List<Item> = (unfinished(resume, nextUp) + featured).filter { it.backdropUrl != null }.distinctBy { it.seriesId ?: it.id }.take(12)

private val grounds = listOf(
    0xFF000000 to R.string.ground_black, 0xFF17181B to R.string.ground_graphite, 0xFF0B1424 to R.string.ground_blue, 0xFF0A1B16 to R.string.ground_green,
    0xFF1B0F22 to R.string.ground_plum, 0xFF211018 to R.string.ground_wine, 0xFF1D140C to R.string.ground_brown,
)
private val sizes = listOf(Size.SMALL to R.string.size_small, Size.MEDIUM to R.string.size_medium, Size.LARGE to R.string.size_large)

/** The pages of the app: how the home page is arranged, the colours, the corners of pictures and the font. */
@Composable
internal fun PagesDesignScreen(onBack: (() -> Unit)?, stack: com.medram.aurelplayer.ui.BackStack? = null) = AppDesign(R.string.set_look, onBack, stack, { it.app.plainPages(it.look) }, { modifier ->
    Screens(modifier, stringResource(R.string.sample_pages), { HomeSample() }, { InsideSample() })
}) { ui, change ->
    val parts = ui.app
    SetGroup(stringResource(R.string.tab_home)) {
        Pick(R.string.pages_order, ui.look, looks.map { it to it.title }, first = true) { v -> change { it.copy(look = v) } }
        Box { looks.forEach { look -> Box(if (ui.look == look) Modifier else Modifier.alpha(0f).clearAndSetSemantics {}) { PanelNote(stringResource(look.hint)) } } }
    }
    SetGroup(stringResource(R.string.pages_colors)) {
        Label(stringResource(R.string.pages_ground))
        Column(Modifier.ownRow()) {
            // Only the index has a ground that follows the title.
            val blur = ui.look == Look.INDEX && parts.blur
            Choices {
                PanelChip(stringResource(R.string.pages_own), parts.ground == null && !blur, { change { it.copy(app = it.app.copy(ground = null, blur = false)) } })
                DesignOption(ui.look == Look.INDEX) { PanelChip(stringResource(R.string.pages_blur), parts.ground == null && blur, { change { it.copy(app = it.app.copy(ground = null, blur = true)) } }) }
            }
            Colors(parts.ground, grounds, Modifier.padding(horizontal = 8.dp)) { v -> change { it.copy(app = it.app.copy(ground = v)) } }
        }
        DesignOption(ui.look == Look.INDEX, stringResource(R.string.look_index)) {
            fun adjust(step: Int) = change { it.copy(app = it.app.copy(ground = null, blur = true, blurAmount = (it.app.blurAmount + step).coerceIn(0, 100))) }
            Stepper(stringResource(R.string.background_blur), "${parts.blurAmount}%", { adjust(-10) }, { adjust(10) }, Modifier.ownRow(), less = parts.blurAmount > 0, more = parts.blurAmount < 100)
        }
        Label(stringResource(R.string.pages_progress))
        Colors(parts.progress, modifier = Modifier.padding(horizontal = 8.dp).ownRow()) { v -> change { it.copy(app = it.app.copy(progress = v)) } }
    }
    SetGroup(stringResource(R.string.pages_pictures)) {
        val now = parts.cornerFor(ui.look)
        fun by(step: Int) = change { it.copy(app = it.app.copy(corner = ((it.app.corner ?: now) + step).coerceIn(AppParts.CORNER))) }
        Stepper(stringResource(R.string.pages_corner), now.toString(), { by(-2) }, { by(2) }, Modifier.ownRow(), less = now > AppParts.CORNER.first, more = now < AppParts.CORNER.last)
    }
    SetGroup(stringResource(R.string.set_font)) {
        Column(Modifier.ownRow()) {
            Choices {
                PanelChip(stringResource(R.string.font_of_design), ui.face == null, { change { it.copy(face = null) } })
                Face.entries.forEach { f -> PanelChip(faceName(f), ui.face == f, { change { it.copy(face = f) } }, font = f.family) }
            }
        }
    }
    if (ui.look == Look.CLASSIC) {
        SetGroup {
            Pick(R.string.pages_card_size, parts.cardsFor(ui.look), sizes) { size ->
                change { it.copy(app = it.app.withCardSize(it.look, size)) }
            }
        }
    }
}

/** The bar with the app's places: at the foot of a phone, and at the chosen side of a television. */
@Composable
internal fun BarDesignScreen(onBack: (() -> Unit)?, stack: com.medram.aurelplayer.ui.BackStack? = null) {
    val tv = television()
    AppDesign(if (tv) R.string.set_places else R.string.set_bar, onBack, stack, { it.app.plainBar() }, { modifier ->
        val words = stringResource(R.string.sample_bar)
        if (wideLook()) Column(modifier.clearAndSetSemantics { contentDescription = words }) { Screen(Modifier.fillMaxWidth()) { HomeSample() } }
        // As large as it is on the phone, with a piece of the page above it.
        else Box(modifier.height(232.dp).clip(RoundedCornerShape(14.dp)).clipToBounds().clearAndSetSemantics { contentDescription = words }) {
            Screen(Modifier.align(Alignment.BottomCenter).fillMaxWidth().wrapContentHeight(Alignment.Bottom, unbounded = true), upright = true) { HomeSample() }
        }
    }) { ui, change ->
        val parts = ui.app
        val set = { v: (AppParts) -> AppParts -> change { it.copy(app = v(it.app)) } }
        val kind = parts.barKind(ui.look)
        val classic = ui.look == Look.CLASSIC
        val style = parts.tvBar ?: if (classic) null else TvBar.TOP
        if (tv) SetGroup {
            val choices = buildList<Pair<TvBar?, Int>> {
                add(TvBar.TOP to R.string.tv_bar_top)
                add(TvBar.SIDE to R.string.tv_bar_side)
                add(TvBar.FLOATING to R.string.tv_bar_floating)
                if (classic) add(null to R.string.tv_bar_custom)
            }
            Pick(R.string.tv_bar_style, style, choices, first = true) { v -> set { it.copy(tvBar = v) } }
        }
        val scale = @Composable {
            fun by(step: Int) = set { it.copy(barScale = (it.barScale + step).coerceIn(AppParts.SCALE)) }
            Stepper(stringResource(R.string.bar_size), stringResource(R.string.bar_percent, parts.barScale.toString()), { by(-10) }, { by(10) }, Modifier.ownRow(), less = parts.barScale > AppParts.SCALE.first, more = parts.barScale < AppParts.SCALE.last)
        }
        val lift = @Composable {
            fun by(step: Int) = set { it.copy(barLift = (it.barLift + step).coerceIn(AppParts.LIFT)) }
            Stepper(stringResource(R.string.bar_lift), parts.barLift.toString(), { by(-5) }, { by(5) }, Modifier.ownRow(), less = parts.barLift > AppParts.LIFT.first, more = parts.barLift < AppParts.LIFT.last)
        }
        if (tv && style != null) {
            SetGroup {
                scale()
                if (style == TvBar.FLOATING) lift()
                Pick(R.string.bar_places, parts.topPlaces, listOf(TopPlaces.LIBRARY to R.string.tab_library,
                    TopPlaces.FAVORITES to R.string.tab_favorites, TopPlaces.BOTH to R.string.bar_names_all)) { v ->
                    set { it.copy(topPlaces = v) }
                }
            }
            return@AppDesign
        }
        SetGroup(stringResource(R.string.bar_place)) {
            if (tv) {
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                val sides = listOf(Side.START to if (rtl) R.string.side_right else R.string.side_left, Side.END to if (rtl) R.string.side_left else R.string.side_right, Side.TOP to R.string.side_top, Side.BOTTOM to R.string.side_bottom)
                Pick(R.string.bar_side, parts.barSide, sides) { v -> set { it.copy(barSide = v) } }
            }
            scale()
            DesignOption(kind != Bar.EDGE && (!tv || parts.barSide == Side.BOTTOM),
                stringResource(R.string.bar_float) + if (tv) " · " + stringResource(R.string.side_bottom) else "") { lift() }
        }
        SetGroup(stringResource(R.string.bar_form)) {
            Pick(R.string.bar_kind, kind, listOf(Bar.EDGE to if (tv) R.string.bar_beside else R.string.bar_edge, Bar.FLOAT to R.string.bar_float), first = !tv) { v -> set { it.copy(bar = v) } }
            // Beside the page of a television the places have no ground of their own.
            DesignOption(!tv || kind != Bar.EDGE, stringResource(R.string.bar_float)) { Pick(
                R.string.bar_ground, parts.under(kind),
                listOf(BarGround.PAGE to R.string.bar_page, BarGround.RAISED to R.string.bar_raised, BarGround.WHITE to R.string.bar_white),
            ) { v -> set { it.copy(barGround = v) } } }
        }
        SetGroup(stringResource(R.string.bar_places)) {
            Pick(R.string.bar_names, parts.names(ui.look), listOf(Names.NONE to R.string.bar_names_none, Names.OPEN to R.string.bar_names_open, Names.ALL to R.string.bar_names_all)) { v -> set { it.copy(barNames = v) } }
        }
    }
}

/** The page of the libraries, and the titles inside one. */
@Composable
internal fun LibraryDesignScreen(onBack: (() -> Unit)?, stack: com.medram.aurelplayer.ui.BackStack? = null) = AppDesign(R.string.set_libraries, onBack, stack, { it.app.plainLibraries(it.look) }, { modifier ->
    Screens(modifier, stringResource(R.string.sample_libraries), { LibrariesSample() }, { InsideSample() })
}) { ui, change ->
    val parts = ui.app
    val set = { v: (AppParts) -> AppParts -> change { it.copy(app = v(it.app)) } }
    SetGroup(stringResource(R.string.lib_places)) {
        Pick(R.string.lib_form, parts.tiles, listOf(Tiles.WIDE to R.string.lib_wide, Tiles.SQUARE to R.string.lib_square, Tiles.LIST to R.string.lib_list), first = true) { v -> set { it.copy(tiles = v) } }
        Pick(R.string.lib_size, parts.tileSize, sizes) { v -> set { it.copy(tileSize = v) } }
        // In a list the name always stands beside its picture.
        DesignOption(parts.tiles != Tiles.LIST, stringResource(R.string.lib_wide) + " / " + stringResource(R.string.lib_square)) {
            Pick(R.string.lib_name, parts.tileName, listOf(TileName.BELOW to R.string.lib_name_below, TileName.OVER to R.string.lib_name_over, TileName.NONE to R.string.lib_name_none)) { v -> set { it.copy(tileName = v) } }
            PanelNote(stringResource(R.string.lib_name_note))
        }
    }
    SetGroup(stringResource(R.string.lib_titles)) {
        Pick(R.string.lib_form, parts.titles, listOf(Titles.POSTERS to R.string.lib_posters, Titles.STILLS to R.string.lib_stills, Titles.LIST to R.string.lib_list)) { v -> set { it.copy(titles = v) } }
        DesignOption(parts.titles != Titles.LIST, stringResource(R.string.lib_posters) + " / " + stringResource(R.string.lib_stills)) {
            Pick(R.string.lib_size, parts.cardsFor(ui.look), sizes) { v -> set { it.withCardSize(ui.look, v) } }
            Pick(R.string.lib_caption, parts.caption, listOf(Caption.FULL to R.string.lib_caption_full, Caption.NAME to R.string.lib_caption_name, Caption.NONE to R.string.lib_name_none)) { v -> set { it.copy(caption = v) } }
            SwitchLine(stringResource(R.string.lib_marks), parts.marks) { v -> set { it.copy(marks = v) } }
            PanelNote(stringResource(R.string.lib_covers_note))
        }
    }
}

/** A page of choices about the app itself. [plain] takes the choices of this page back. */
@Composable
private fun AppDesign(
    title: Int, onBack: (() -> Unit)?, stack: BackStack?, plain: (UiSettings) -> AppParts, sample: @Composable (Modifier) -> Unit, pieces: @Composable (UiSettings, change: ((UiSettings) -> UiSettings) -> Unit) -> Unit,
) {
    DesignDraft(title, onBack, stack) { ui, change ->
        Designing({ change { it.copy(app = plain(it)) } }.takeIf { plain(ui) != ui.app }, { modifier -> AurelTheme(ui.look, ui.face, ui.app) { sample(modifier) } }) { pieces(ui, change) }
    }
}

/** What is changed stays in sight while the choices below it, or beside it on a wide screen, change it. [onReset] is null while nothing was chosen. */
@Composable
internal fun Designing(onReset: (() -> Unit)?, sample: @Composable (Modifier) -> Unit, pieces: @Composable () -> Unit) {
    val choices = @Composable { modifier: Modifier ->
        Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            CompositionLocalProvider(LocalLineSize provides 16.sp) { pieces() }
            DesignOption(onReset != null) { SetGroup { SetRow(stringResource(R.string.player_look_reset), onClick = { onReset?.invoke() }) } }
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
private fun Screen(modifier: Modifier, upright: Boolean = false, content: @Composable () -> Unit) {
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
        Box(Modifier.fillMaxSize().border(1.dp, Aurel.line2, shape).pointerInput(Unit) { detectTapGestures { } })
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
            BesidePlaces(stack, tv, shown = true, remember { FocusRequester() }, {}, content)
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

@Composable
private fun LibrariesSample() = Page(stringResource(R.string.tab_library)) {
    val home = rememberHome()
    LibrariesContent(remember(home) { Loaded(home?.let { Load.Ok(it.libraries) } ?: Load.Loading) {} }, still)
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
